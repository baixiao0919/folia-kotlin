// FFmpeg 兜底解码器：aac/m4a/ogg/opus/wma/ape 等
// 只在构建时找到 libav* 才会编进来（FOLIA_WITH_FFMPEG）。
// 它排在专用解码器之后：能吃到 dr_libs 的格式永远走轻量路径。
//
// 关键点：FFmpeg 在这里只做"解容器 + 解码 + 重采样到本机原生格式"，
// 不做任何增益/声道矩阵运算——那是 DSP 链的职责。

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}

#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <vector>

#include "decode/decoder.h"
#include "decode/fd_file.h"

namespace folia::decode {
namespace {

constexpr int kAvioBufferBytes = 32 * 1024;

int io_read(void* opaque, std::uint8_t* buffer, int bytes) {
  FILE* file = static_cast<FILE*>(opaque);
  const std::size_t got = std::fread(buffer, 1, static_cast<std::size_t>(bytes), file);
  if (got == 0 && std::feof(file) != 0) return AVERROR_EOF;
  return static_cast<int>(got);
}

int64_t io_seek(void* opaque, int64_t offset, int whence) {
  FILE* file = static_cast<FILE*>(opaque);
  if ((whence & AVSEEK_SIZE) != 0) {
    const long current = std::ftell(file);
    if (current < 0) return AVERROR(errno);
    if (std::fseek(file, 0, SEEK_END) != 0) return AVERROR(errno);
    const long end = std::ftell(file);
    std::fseek(file, current, SEEK_SET);
    return end < 0 ? AVERROR(errno) : static_cast<int64_t>(end);
  }
  if (std::fseek(file, static_cast<long>(offset), whence & ~AVSEEK_FORCE) != 0) return AVERROR(errno);
  return static_cast<int64_t>(std::ftell(file));
}

class FfmpegDecoder final : public Decoder {
 public:
  explicit FfmpegDecoder(FILE* file) : file_(file) {}
  ~FfmpegDecoder() override { release(); }

  bool init() {
    io_buffer_ = static_cast<std::uint8_t*>(av_malloc(kAvioBufferBytes));
    if (io_buffer_ == nullptr) return false;
    avio_ = avio_alloc_context(io_buffer_, kAvioBufferBytes, 0, file_, &io_read, nullptr, &io_seek);
    if (avio_ == nullptr) return false;

    format_ = avformat_alloc_context();
    if (format_ == nullptr) return false;
    format_->pb = avio_;

    if (avformat_open_input(&format_, nullptr, nullptr, nullptr) < 0) return false;
    if (avformat_find_stream_info(format_, nullptr) < 0) return false;

    const AVCodec* codec = nullptr;
    stream_index_ = av_find_best_stream(format_, AVMEDIA_TYPE_AUDIO, -1, -1, &codec, 0);
    if (stream_index_ < 0 || codec == nullptr) return false;
    stream_ = format_->streams[stream_index_];

    codec_context_ = avcodec_alloc_context3(codec);
    if (codec_context_ == nullptr) return false;
    if (avcodec_parameters_to_context(codec_context_, stream_->codecpar) < 0) return false;
    if (avcodec_open2(codec_context_, codec, nullptr) < 0) return false;

    packet_ = av_packet_alloc();
    frame_ = av_frame_alloc();
    if (packet_ == nullptr || frame_ == nullptr) return false;

    if (!setup_resampler()) return false;

    info_.sample_rate = codec_context_->sample_rate;
    info_.channels = codec_context_->ch_layout.nb_channels;
    info_.bit_depth = 32;  // 输出统一 float
    info_.codec = codec->name;
    if (stream_->duration > 0) {
      info_.total_frames = static_cast<std::uint64_t>(av_rescale_q(
          stream_->duration, stream_->time_base, AVRational{1, info_.sample_rate}));
    }
    return true;
  }

  const DecoderInfo& info() const noexcept override { return info_; }

  int read(float* out, int max_frames) noexcept override {
    if (max_frames <= 0 || failed_) return 0;
    int produced = 0;
    while (produced < max_frames) {
      if (pending_read_ >= pending_frames_) {
        if (!decode_into_pending()) break;
        continue;
      }
      const int available = static_cast<int>(pending_frames_ - pending_read_);
      const int take = (max_frames - produced) < available ? (max_frames - produced) : available;
      const std::size_t offset = pending_read_ * static_cast<std::size_t>(info_.channels);
      std::copy_n(pending_.data() + offset, static_cast<std::size_t>(take) * info_.channels,
                  out + static_cast<std::size_t>(produced) * info_.channels);
      pending_read_ += take;
      produced += take;
      position_ += take;
    }
    return produced;
  }

  bool at_end() const noexcept override { return eof_ && pending_read_ >= pending_frames_; }

  bool seek(std::uint64_t frame) noexcept override {
    if (failed_ || format_ == nullptr) return false;
    const int64_t target = static_cast<int64_t>(frame);
    const int64_t timestamp = av_rescale_q(target, AVRational{1, info_.sample_rate}, stream_->time_base);
    if (av_seek_frame(format_, stream_index_, timestamp, AVSEEK_FLAG_BACKWARD) < 0) return false;
    if (codec_context_ != nullptr) avcodec_flush_buffers(codec_context_);
    if (swr_ != nullptr) swr_convert(swr_, nullptr, 0, nullptr, 0);
    pending_frames_ = 0;
    pending_read_ = 0;
    position_ = frame;
    seek_target_ = target;
    resync_ = true;
    eof_ = false;
    eof_sent_ = false;
    return true;
  }

  std::uint64_t position() const noexcept override { return position_; }

 private:
  void release() noexcept {
    if (frame_ != nullptr) av_frame_free(&frame_);
    if (packet_ != nullptr) av_packet_free(&packet_);
    if (codec_context_ != nullptr) avcodec_free_context(&codec_context_);
    if (format_ != nullptr) avformat_close_input(&format_);
    if (swr_ != nullptr) swr_free(&swr_);
    if (avio_ != nullptr) {
      // 只有用户提供的 pb 需要手动释放；关闭 format 时 FFmpeg 不会替我们处理
      av_freep(&avio_->buffer);
      avio_context_free(&avio_);
    }
    io_buffer_ = nullptr;
    if (file_ != nullptr) std::fclose(file_);
    file_ = nullptr;
  }

  bool setup_resampler() {
    AVChannelLayout in_layout{};
    if (codec_context_->ch_layout.nb_channels > 0) {
      av_channel_layout_copy(&in_layout, &codec_context_->ch_layout);
    } else {
      av_channel_layout_default(&in_layout, 2);
    }
    AVChannelLayout out_layout{};
    av_channel_layout_copy(&out_layout, &in_layout);

    const int rc = swr_alloc_set_opts2(&swr_, &out_layout, AV_SAMPLE_FMT_FLT, codec_context_->sample_rate,
                                       &in_layout, codec_context_->sample_fmt, codec_context_->sample_rate,
                                       0, nullptr);
    av_channel_layout_uninit(&in_layout);
    av_channel_layout_uninit(&out_layout);
    if (rc < 0 || swr_ == nullptr) return false;
    return swr_init(swr_) >= 0;
  }

  bool demux_packet() {
    for (;;) {
      const int rc = av_read_frame(format_, packet_);
      if (rc < 0) return false;
      if (packet_->stream_index != stream_index_) {
        av_packet_unref(packet_);
        continue;
      }
      return true;
    }
  }

  bool decode_into_pending() {
    if (failed_ || eof_) return false;
    for (;;) {
      const int rc = avcodec_receive_frame(codec_context_, frame_);
      if (rc == 0) {
        if (!convert_frame()) {
          failed_ = true;
          return false;
        }
        return true;
      }
      if (rc == AVERROR(EAGAIN)) {
        if (!demux_packet()) {
          if (!eof_sent_) {
            avcodec_send_packet(codec_context_, nullptr);
            eof_sent_ = true;
            continue;
          }
          eof_ = true;
          return false;
        }
        const int send = avcodec_send_packet(codec_context_, packet_);
        av_packet_unref(packet_);
        if (send < 0 && send != AVERROR(EAGAIN)) {
          failed_ = true;
          return false;
        }
        continue;
      }
      eof_ = true;  // AVERROR_EOF 或不可恢复错误
      if (rc != AVERROR_EOF) failed_ = true;
      return false;
    }
  }

  bool convert_frame() {
    const int capacity = swr_get_out_samples(swr_, frame_->nb_samples);
    if (capacity <= 0) return false;
    pending_.resize(static_cast<std::size_t>(capacity) * static_cast<std::size_t>(info_.channels));
    std::uint8_t* destination[1] = {reinterpret_cast<std::uint8_t*>(pending_.data())};
    const int got = swr_convert(swr_, destination, capacity,
                                const_cast<const std::uint8_t**>(frame_->extended_data), frame_->nb_samples);
    if (got < 0) return false;
    pending_frames_ = static_cast<std::size_t>(got);
    pending_read_ = 0;

    if (resync_) {
      // seek 落在帧中间：把目标点之前的采样丢掉，位置才和画面/歌词对得上
      const int64_t start_pts = frame_->pts;
      if (start_pts != AV_NOPTS_VALUE) {
        const int64_t start_frame =
            av_rescale_q(start_pts, stream_->time_base, AVRational{1, info_.sample_rate});
        const int64_t skip = seek_target_ - start_frame;
        if (skip >= static_cast<int64_t>(pending_frames_)) {
          pending_frames_ = 0;
        } else if (skip > 0) {
          const std::size_t drop = static_cast<std::size_t>(skip) * info_.channels;
          const std::size_t keep = (pending_frames_ - static_cast<std::size_t>(skip)) * info_.channels;
          std::memmove(pending_.data(), pending_.data() + drop, keep * sizeof(float));
          pending_frames_ -= static_cast<std::size_t>(skip);
        } else {
          resync_ = false;
        }
        if (pending_frames_ > 0) resync_ = false;
      } else {
        resync_ = false;
      }
    }
    return true;
  }

  FILE* file_{nullptr};
  std::uint8_t* io_buffer_{nullptr};
  AVIOContext* avio_{nullptr};
  AVFormatContext* format_{nullptr};
  AVStream* stream_{nullptr};
  AVCodecContext* codec_context_{nullptr};
  SwrContext* swr_{nullptr};
  AVPacket* packet_{nullptr};
  AVFrame* frame_{nullptr};

  int stream_index_{-1};
  DecoderInfo info_{};
  std::vector<float> pending_;
  std::size_t pending_frames_{0};
  std::size_t pending_read_{0};
  std::uint64_t position_{0};
  int64_t seek_target_{0};
  bool resync_{false};
  bool eof_{false};
  bool eof_sent_{false};
  bool failed_{false};
};

}  // namespace

std::unique_ptr<Decoder> open_ffmpeg(int fd, const char*) {
  FILE* file = file_from_fd(fd);
  if (file == nullptr) return nullptr;
  auto decoder = std::make_unique<FfmpegDecoder>(file);
  if (!decoder->init()) return nullptr;
  return decoder;
}

}  // namespace folia::decode
