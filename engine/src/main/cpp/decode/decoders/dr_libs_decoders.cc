// 单文件解码器（dr_libs）：WAV / FLAC / MP3。
// 选它的理由：零系统依赖、可在 host 上跑真解码单测、Android 直接编进 .so；
// 缺的格式（aac/m4a/ogg）由 ffmpeg 兜底解码器补，本文件不需要改。

#include <unistd.h>

#include <cstdio>

#include "decode/decoder.h"
#include "decode/fd_file.h"
#include "dr_flac.h"
#include "dr_mp3.h"
#include "dr_wav.h"

namespace folia::decode {
namespace {

std::size_t read_proc(void* user, void* out, std::size_t bytes) {
  return std::fread(out, 1, bytes, static_cast<FILE*>(user));
}

drwav_bool32 wav_seek_proc(void* user, int offset, drwav_seek_origin origin) {
  const int whence = stdio_whence(static_cast<int>(origin));
  return std::fseek(static_cast<FILE*>(user), offset, whence) == 0 ? DRWAV_TRUE : DRWAV_FALSE;
}

drwav_bool32 wav_tell_proc(void* user, drwav_int64* cursor) {
  const long position = std::ftell(static_cast<FILE*>(user));
  if (position < 0) return DRWAV_FALSE;
  *cursor = position;
  return DRWAV_TRUE;
}

drflac_bool32 flac_seek_proc(void* user, int offset, drflac_seek_origin origin) {
  const int whence = stdio_whence(static_cast<int>(origin));
  return std::fseek(static_cast<FILE*>(user), offset, whence) == 0 ? DRFLAC_TRUE : DRFLAC_FALSE;
}

drflac_bool32 flac_tell_proc(void* user, drflac_int64* cursor) {
  const long position = std::ftell(static_cast<FILE*>(user));
  if (position < 0) return DRFLAC_FALSE;
  *cursor = position;
  return DRFLAC_TRUE;
}

drmp3_bool32 mp3_seek_proc(void* user, int offset, drmp3_seek_origin origin) {
  const int whence = stdio_whence(static_cast<int>(origin));
  return std::fseek(static_cast<FILE*>(user), offset, whence) == 0 ? DRMP3_TRUE : DRMP3_FALSE;
}

drmp3_bool32 mp3_tell_proc(void* user, drmp3_int64* cursor) {
  const long position = std::ftell(static_cast<FILE*>(user));
  if (position < 0) return DRMP3_FALSE;
  *cursor = position;
  return DRMP3_TRUE;
}

class WavDecoder final : public Decoder {
 public:
  explicit WavDecoder(FILE* file) : file_(file) {}
  ~WavDecoder() override {
    if (ready_) drwav_uninit(&wav_);
    if (file_ != nullptr) std::fclose(file_);
  }

  bool init() {
    if (!drwav_init(&wav_, &read_proc, &wav_seek_proc, &wav_tell_proc, file_, nullptr)) return false;
    ready_ = true;
    info_.sample_rate = static_cast<int>(wav_.sampleRate);
    info_.channels = static_cast<int>(wav_.channels);
    info_.total_frames = wav_.totalPCMFrameCount;
    info_.bit_depth = static_cast<int>(wav_.bitsPerSample);
    info_.codec = "wav";
    return true;
  }

  const DecoderInfo& info() const noexcept override { return info_; }

  int read(float* out, int max_frames) noexcept override {
    const drwav_uint64 got = drwav_read_pcm_frames_f32(&wav_, static_cast<drwav_uint64>(max_frames), out);
    position_ += got;
    // dr_libs 的 0 就是真到尾（它不会"暂时没数据"）；清除靠 seek
    ended_ = got == 0;
    return static_cast<int>(got);
  }

  bool at_end() const noexcept override { return ended_; }

  bool seek(std::uint64_t frame) noexcept override {
    if (drwav_seek_to_pcm_frame(&wav_, frame) != DRWAV_TRUE) return false;
    position_ = frame;
    ended_ = false;
    return true;
  }

  std::uint64_t position() const noexcept override { return position_; }

 private:
  FILE* file_{nullptr};
  drwav wav_{};
  bool ready_{false};
  bool ended_{false};
  std::uint64_t position_{0};
  DecoderInfo info_{};
};

class FlacDecoder final : public Decoder {
 public:
  explicit FlacDecoder(FILE* file) : file_(file) {}
  ~FlacDecoder() override {
    if (flac_ != nullptr) drflac_close(flac_);
    if (file_ != nullptr) std::fclose(file_);
  }

  bool init() {
    flac_ = drflac_open(&read_proc, &flac_seek_proc, &flac_tell_proc, file_, nullptr);
    if (flac_ == nullptr) return false;
    info_.sample_rate = static_cast<int>(flac_->sampleRate);
    info_.channels = static_cast<int>(flac_->channels);
    info_.total_frames = flac_->totalPCMFrameCount;
    info_.bit_depth = static_cast<int>(flac_->bitsPerSample);
    info_.codec = "flac";
    return true;
  }

  const DecoderInfo& info() const noexcept override { return info_; }

  int read(float* out, int max_frames) noexcept override {
    const drflac_uint64 got =
        drflac_read_pcm_frames_f32(flac_, static_cast<drflac_uint64>(max_frames), out);
    position_ += got;
    ended_ = got == 0;
    return static_cast<int>(got);
  }

  bool at_end() const noexcept override { return ended_; }

  bool seek(std::uint64_t frame) noexcept override {
    if (drflac_seek_to_pcm_frame(flac_, frame) != DRFLAC_TRUE) return false;
    position_ = frame;
    ended_ = false;
    return true;
  }

  std::uint64_t position() const noexcept override { return position_; }

 private:
  FILE* file_{nullptr};
  drflac* flac_{nullptr};
  bool ended_{false};
  std::uint64_t position_{0};
  DecoderInfo info_{};
};

class Mp3Decoder final : public Decoder {
 public:
  explicit Mp3Decoder(FILE* file) : file_(file) {}
  ~Mp3Decoder() override {
    if (ready_) drmp3_uninit(&mp3_);
    if (file_ != nullptr) std::fclose(file_);
  }

  bool init() {
    if (!drmp3_init(&mp3_, &read_proc, &mp3_seek_proc, &mp3_tell_proc, nullptr, file_, nullptr)) return false;
    ready_ = true;
    info_.sample_rate = static_cast<int>(mp3_.sampleRate);
    info_.channels = static_cast<int>(mp3_.channels);
    info_.total_frames = mp3_.totalPCMFrameCount;
    info_.bit_depth = 16;  // 解码输出统一 float，位深仅作来源标注
    info_.codec = "mp3";
    return true;
  }

  const DecoderInfo& info() const noexcept override { return info_; }

  int read(float* out, int max_frames) noexcept override {
    const drmp3_uint64 got =
        drmp3_read_pcm_frames_f32(&mp3_, static_cast<drmp3_uint64>(max_frames), out);
    position_ += got;
    ended_ = got == 0;
    return static_cast<int>(got);
  }

  bool at_end() const noexcept override { return ended_; }

  bool seek(std::uint64_t frame) noexcept override {
    if (drmp3_seek_to_pcm_frame(&mp3_, frame) != DRMP3_TRUE) return false;
    position_ = frame;
    ended_ = false;
    return true;
  }

  std::uint64_t position() const noexcept override { return position_; }

 private:
  FILE* file_{nullptr};
  drmp3 mp3_{};
  bool ready_{false};
  bool ended_{false};
  std::uint64_t position_{0};
  DecoderInfo info_{};
};

}  // namespace

std::unique_ptr<Decoder> open_wav(int fd, const char*) {
  FILE* file = file_from_fd(fd);
  if (file == nullptr) return nullptr;
  auto decoder = std::make_unique<WavDecoder>(file);
  if (!decoder->init()) return nullptr;
  return decoder;
}

std::unique_ptr<Decoder> open_flac(int fd, const char*) {
  FILE* file = file_from_fd(fd);
  if (file == nullptr) return nullptr;
  auto decoder = std::make_unique<FlacDecoder>(file);
  if (!decoder->init()) return nullptr;
  return decoder;
}

std::unique_ptr<Decoder> open_mp3(int fd, const char*) {
  FILE* file = file_from_fd(fd);
  if (file == nullptr) return nullptr;
  auto decoder = std::make_unique<Mp3Decoder>(file);
  if (!decoder->init()) return nullptr;
  return decoder;
}

}  // namespace folia::decode
