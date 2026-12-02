// Android 平台解码器：MediaExtractor（解容器）+ MediaCodec（硬解）。
// 为什么不用 FFmpeg：m4a/aac 是平台必带能力，走系统解码器体积为零、可硬件加速、
// 也没有分发许可问题。FFmpeg 只在桌面/需要冷门格式时作为兜底。
//
// 与 dr_libs 的分工：wav/flac/mp3 走单文件库（行为完全可测），
// 其余（aac/m4a/ogg/opus/amr…）走这里。

#include <fcntl.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>
#include <media/NdkMediaFormat.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <cstring>
#include <string>
#include <vector>

#include "decode/decoder.h"
#include "diag/log.h"

namespace folia::decode {
namespace {

constexpr int64_t kTimeoutUs = 10'000;  // 单次等待上限：宁可返回"还没数据"，也不阻塞音频线程太久
// 输入还没喂完时解码器内部可能攒着活：多给几轮，别把"刚开始解"误判成"已经结束"
constexpr int kMaxIdleSpins = 50;      // ≈500ms
// 输入已送完，但还没拿到 EOS 标记：再等一会儿把尾巴取干净，然后才收尾
constexpr int kMaxIdleSpinsAfterEos = 200;  // ≈2s

// AMEDIAFORMAT_KEY_PCM_ENCODING 的取值与 Android AudioFormat 一致
constexpr int32_t kEncodingPcm16 = 2;
constexpr int32_t kEncodingPcmFloat = 4;

// 系统常量 AMEDIAFORMAT_KEY_PCM_ENCODING 需要 API 28，而 minSdk 是 26。
// 键名本身是稳定协议，直接写字符串即可：28 以下解码器不会主动设置该键，默认按 16-bit 处理。
constexpr const char* kKeyPcmEncoding = "pcm-encoding";

class MediaCodecDecoder final : public Decoder {
 public:
  explicit MediaCodecDecoder(int fd) : source_fd_(fd) {}
  ~MediaCodecDecoder() override { release(); }

  bool init() {
    // 自己再 dup 一份：上层交进来的 fd 随时可能被关掉，解码器的生命周期必须独立于它
    fd_ = ::dup(source_fd_);
    if (fd_ < 0) {
      FLOG_E("mediacodec: dup(fd=%d) failed", source_fd_);
      return false;
    }
    (void)::lseek(fd_, 0, SEEK_SET);

    struct stat info {};
    if (::fstat(fd_, &info) != 0 || info.st_size <= 0) {
      FLOG_W("mediacodec: not a regular file, skip");
      return false;
    }
    file_size_ = static_cast<int64_t>(info.st_size);

    extractor_ = AMediaExtractor_new();
    if (extractor_ == nullptr) {
      FLOG_E("mediacodec: AMediaExtractor_new failed");
      return false;
    }
    if (AMediaExtractor_setDataSourceFd(extractor_, fd_, 0, file_size_) != AMEDIA_OK) {
      FLOG_E("mediacodec: setDataSourceFd failed (size=%lld)", static_cast<long long>(file_size_));
      return false;
    }

    AMediaFormat* track_format = select_audio_track();
    if (track_format == nullptr) {
      FLOG_W("mediacodec: no audio track");
      return false;
    }

    const char* mime = nullptr;
    if (!AMediaFormat_getString(track_format, AMEDIAFORMAT_KEY_MIME, &mime) || mime == nullptr) {
      AMediaFormat_delete(track_format);
      FLOG_W("mediacodec: track has no mime");
      return false;
    }
    codec_ = AMediaCodec_createDecoderByType(mime);
    if (codec_ == nullptr) {
      FLOG_W("mediacodec: no decoder for %s", mime);
      AMediaFormat_delete(track_format);
      return false;
    }
    // mime 归 track_format 所有：必须在 delete 之前拷走，否则后面读的是已释放内存
    codec_name_ = std::strncmp(mime, "audio/", 6) == 0 ? mime + 6 : mime;
    const media_status_t configured = AMediaCodec_configure(codec_, track_format, nullptr, nullptr, 0);
    AMediaFormat_delete(track_format);
    if (configured != AMEDIA_OK) {
      FLOG_E("mediacodec: configure failed (%d)", static_cast<int>(configured));
      return false;
    }
    if (AMediaCodec_start(codec_) != AMEDIA_OK) {
      FLOG_E("mediacodec: start failed");
      return false;
    }

    info_.codec = codec_name_.c_str();
    FLOG_I("mediacodec.init ok: codec=%s rate=%d ch=%d frames=%llu", codec_name_.c_str(),
           info_.sample_rate, info_.channels,
           static_cast<unsigned long long>(info_.total_frames));
    return true;
  }

  const DecoderInfo& info() const noexcept override { return info_; }

  int read(float* out, int max_frames) noexcept override {
    if (max_frames <= 0 || failed_) return 0;
    int produced = 0;
    while (produced < max_frames) {
      if (pending_read_ >= pending_frames_) {
        pending_read_ = 0;
        pending_frames_ = 0;
        pending_.clear();  // 不清理的话，长曲目里这个缓冲会一直长
        if (!decode_some()) break;
        continue;
      }
      const int available = static_cast<int>(pending_frames_ - pending_read_);
      const int take = (max_frames - produced) < available ? (max_frames - produced) : available;
      const std::size_t channels = static_cast<std::size_t>(info_.channels);
      std::copy_n(pending_.data() + pending_read_ * channels,
                  static_cast<std::size_t>(take) * channels,
                  out + static_cast<std::size_t>(produced) * channels);
      pending_read_ += static_cast<std::size_t>(take);
      produced += take;
      position_ += static_cast<std::uint64_t>(take);
    }
    return produced;
  }

  bool at_end() const noexcept override {
    // 只有"流尾标记已到 + 缓冲里没有待取样本"才算真的结束
    return output_done_ && pending_read_ >= pending_frames_;
  }

  bool seek(std::uint64_t frame) noexcept override {
    if (extractor_ == nullptr || codec_ == nullptr || info_.sample_rate <= 0) return false;
    const int64_t target_us =
        static_cast<int64_t>(frame * 1'000'000ULL / static_cast<std::uint64_t>(info_.sample_rate));
    // CLOSEST_SYNC：落到目标点之前最近的同步帧，宁可从稍早处开始，也不从错误处开始
    const media_status_t status =
        AMediaExtractor_seekTo(extractor_, target_us, AMEDIAEXTRACTOR_SEEK_CLOSEST_SYNC);
    if (status != AMEDIA_OK) {
      FLOG_W("mediacodec: seek to %lldus failed (%d)", static_cast<long long>(target_us),
             static_cast<int>(status));
      return false;
    }
    AMediaCodec_flush(codec_);
    pending_read_ = 0;
    pending_frames_ = 0;
    input_done_ = false;
    output_done_ = false;
    idle_spins_ = 0;
    position_ = frame;
    FLOG_I("mediacodec: seek -> frame=%llu (%lldus)",
           static_cast<unsigned long long>(frame), static_cast<long long>(target_us));
    return true;
  }

  std::uint64_t position() const noexcept override { return position_; }

 private:
  void release() noexcept {
    if (fd_ >= 0) {
      ::close(fd_);
      fd_ = -1;
    }
    if (codec_ != nullptr) {
      AMediaCodec_stop(codec_);
      AMediaCodec_delete(codec_);
      codec_ = nullptr;
    }
    if (extractor_ != nullptr) {
      AMediaExtractor_delete(extractor_);
      extractor_ = nullptr;
    }
  }

  AMediaFormat* select_audio_track() {
    const std::size_t count = AMediaExtractor_getTrackCount(extractor_);
    for (std::size_t i = 0; i < count; ++i) {
      AMediaFormat* format = AMediaExtractor_getTrackFormat(extractor_, i);
      if (format == nullptr) continue;
      const char* mime = nullptr;
      const bool is_audio = AMediaFormat_getString(format, AMEDIAFORMAT_KEY_MIME, &mime) &&
                            mime != nullptr && std::strncmp(mime, "audio/", 6) == 0;
      if (!is_audio) {
        AMediaFormat_delete(format);
        continue;
      }
      if (AMediaExtractor_selectTrack(extractor_, i) != AMEDIA_OK) {
        AMediaFormat_delete(format);
        return nullptr;
      }

      int32_t sample_rate = 0;
      int32_t channels = 0;
      int64_t duration_us = 0;
      AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_SAMPLE_RATE, &sample_rate);
      AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &channels);
      AMediaFormat_getInt64(format, AMEDIAFORMAT_KEY_DURATION, &duration_us);
      info_.sample_rate = sample_rate;
      info_.channels = channels > 0 ? channels : 2;
      info_.bit_depth = 16;  // 具体以输出格式为准，这里只是来源标注
      if (duration_us > 0 && sample_rate > 0) {
        info_.total_frames = static_cast<std::uint64_t>(duration_us) *
                             static_cast<std::uint64_t>(sample_rate) / 1'000'000ULL;
      }
      return format;
    }
    return nullptr;
  }

  void refresh_output_format() noexcept {
    AMediaFormat* format = AMediaCodec_getOutputFormat(codec_);
    if (format == nullptr) return;
    int32_t channels = 0;
    int32_t encoding = kEncodingPcm16;
    AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &channels);
    AMediaFormat_getInt32(format, kKeyPcmEncoding, &encoding);
    if (channels > 0 && channels != info_.channels) info_.channels = channels;
    pcm_encoding_ = encoding;
    AMediaFormat_delete(format);
    FLOG_I("mediacodec: output format ch=%d encoding=%d", info_.channels, pcm_encoding_);
  }

  bool feed_input() noexcept {
    if (input_done_) return false;
    const ssize_t index = AMediaCodec_dequeueInputBuffer(codec_, kTimeoutUs);
    if (index < 0) return false;

    std::size_t capacity = 0;
    uint8_t* buffer = AMediaCodec_getInputBuffer(codec_, static_cast<std::size_t>(index), &capacity);
    const ssize_t sample_size =
        buffer == nullptr ? -1 : AMediaExtractor_readSampleData(extractor_, buffer, capacity);
    if (sample_size < 0) {
      AMediaCodec_queueInputBuffer(codec_, static_cast<std::size_t>(index), 0, 0, 0,
                                   AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
      input_done_ = true;
      return true;
    }
    const int64_t time_us = AMediaExtractor_getSampleTime(extractor_);
    AMediaCodec_queueInputBuffer(codec_, static_cast<std::size_t>(index), 0,
                                 static_cast<std::size_t>(sample_size), time_us, 0);
    AMediaExtractor_advance(extractor_);
    return true;
  }

  void append_pcm(const uint8_t* data, std::size_t bytes) noexcept {
    const std::size_t channels = static_cast<std::size_t>(info_.channels);
    if (channels == 0) return;
    std::size_t frames = 0;
    const std::size_t offset = pending_frames_ * channels;
    if (pcm_encoding_ == kEncodingPcmFloat) {
      frames = bytes / (sizeof(float) * channels);
      if (frames == 0) return;
      pending_.resize(offset + frames * channels);
      std::memcpy(pending_.data() + offset, data, frames * channels * sizeof(float));
    } else {
      // 16-bit PCM：整数→float 只在这里发生一次（8.2/8.3）
      frames = bytes / (sizeof(std::int16_t) * channels);
      if (frames == 0) return;
      pending_.resize(offset + frames * channels);
      const auto* samples = reinterpret_cast<const std::int16_t*>(data);
      for (std::size_t i = 0; i < frames * channels; ++i) {
        pending_[offset + i] = static_cast<float>(samples[i]) / 32768.0f;
      }
    }
    pending_frames_ += frames;
  }

  // 解出一批样本；返回 false 表示确实没有更多数据了
  bool decode_some() noexcept {
    for (;;) {
      if (output_done_) return false;

      AMediaCodecBufferInfo buffer_info{};
      const ssize_t index = AMediaCodec_dequeueOutputBuffer(codec_, &buffer_info, kTimeoutUs);

      if (index >= 0) {
        std::size_t size = 0;
        uint8_t* data =
            AMediaCodec_getOutputBuffer(codec_, static_cast<std::size_t>(index), &size);
        if (data != nullptr && buffer_info.size > 0) {
          const std::size_t offset = std::min(static_cast<std::size_t>(buffer_info.offset), size);
          const std::size_t length =
              std::min(static_cast<std::size_t>(buffer_info.size), size - offset);
          append_pcm(data + offset, length);
        }
        AMediaCodec_releaseOutputBuffer(codec_, static_cast<std::size_t>(index), false);
        if ((buffer_info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) != 0) {
          FLOG_I("mediacodec: EOS at frame=%llu", static_cast<unsigned long long>(position_));
          output_done_ = true;
        }
        if (pending_frames_ > 0 || output_done_) return pending_frames_ > 0;
        idle_spins_ = 0;
        continue;
      }

      if (index == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
        refresh_output_format();
        continue;
      }
      if (index == AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) continue;

      // TRY_AGAIN_LATER：先补输入；喂不动就按阶段计时，绝不无限空转
      if (feed_input()) {
        idle_spins_ = 0;
        continue;
      }
      // 输入还有没送完的（解码器忙）→ 等它出帧；输入都送完了 → 等 EOS 把尾巴取干净
      const int limit = input_done_ ? kMaxIdleSpinsAfterEos : kMaxIdleSpins;
      if (++idle_spins_ > limit) {
        FLOG_W("mediacodec: idle timeout (input_done=%d pos=%llu), treat as end",
               input_done_ ? 1 : 0, static_cast<unsigned long long>(position_));
        output_done_ = true;   // 到这里才允许上层判"放完了"
        return false;
      }
    }
  }

  int source_fd_{-1};
  int fd_{-1};
  int64_t file_size_{0};
  AMediaExtractor* extractor_{nullptr};
  AMediaCodec* codec_{nullptr};
  DecoderInfo info_{};
  std::string codec_name_;
  int32_t pcm_encoding_{kEncodingPcm16};
  std::vector<float> pending_;
  std::size_t pending_read_{0};
  std::size_t pending_frames_{0};
  std::uint64_t position_{0};
  bool input_done_{false};
  bool output_done_{false};
  bool failed_{false};
  int idle_spins_{0};
};

}  // namespace

std::unique_ptr<Decoder> open_mediacodec(int fd, const char*) {
  auto decoder = std::make_unique<MediaCodecDecoder>(fd);
  if (!decoder->init()) return nullptr;
  return decoder;
}

}  // namespace folia::decode
