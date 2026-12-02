#include "decode/file_source.h"

#include <algorithm>

namespace folia::decode {
namespace {
constexpr int kChunkFrames = 2048;  // 解码缓冲：2048 帧 ≈ 42ms@48k，一次系统调用不止一块
}  // namespace

FileSource::FileSource(std::unique_ptr<Decoder> decoder)
    : decoder_(std::move(decoder)), source_channels_(decoder_->info().channels) {
  if (source_channels_ < 1) source_channels_ = 1;
  scratch_.resize(static_cast<std::size_t>(kChunkFrames) * static_cast<std::size_t>(source_channels_));
}

std::unique_ptr<FileSource> FileSource::open_fd(int fd, const char* debug_name) {
  std::unique_ptr<Decoder> decoder = open_decoder(fd, debug_name);
  if (!decoder) return nullptr;
  if (decoder->info().channels <= 0 || decoder->info().sample_rate <= 0) return nullptr;
  return std::unique_ptr<FileSource>(new FileSource(std::move(decoder)));
}

std::unique_ptr<FileSource> FileSource::open_path(const std::string& path) {
  std::unique_ptr<Decoder> decoder = open_decoder_path(path);
  if (!decoder) return nullptr;
  if (decoder->info().channels <= 0 || decoder->info().sample_rate <= 0) return nullptr;
  return std::unique_ptr<FileSource>(new FileSource(std::move(decoder)));
}

AudioFormat FileSource::format() const noexcept {
  return AudioFormat{decoder_->info().sample_rate, kOutputChannels};
}

int FileSource::read(float* const* destination, int max_frames) noexcept {
  if (destination == nullptr || max_frames <= 0) return 0;
  int produced = 0;
  while (produced < max_frames) {
    const int want = std::min(max_frames - produced, kChunkFrames);
    const int got = decoder_->read(scratch_.data(), want);
    if (got <= 0) break;  // 0=本块暂空（非结束）；<0=错误。是否真的到尾由 at_end() 回答

    const float* source = scratch_.data();
    if (source_channels_ == 1) {
      for (int i = 0; i < got; ++i) {
        const float sample = source[i];
        destination[0][produced + i] = sample;
        destination[1][produced + i] = sample;
      }
    } else {
      // >=2 声道：取前两路。5.1/7.1 的正确下混是独立课题，宁可先不假装做到。
      for (int i = 0; i < got; ++i) {
        const std::size_t base = static_cast<std::size_t>(i) * static_cast<std::size_t>(source_channels_);
        destination[0][produced + i] = source[base];
        destination[1][produced + i] = source[base + 1];
      }
    }
    produced += got;
    if (got < want) break;  // 文件尾
  }
  return produced;
}

bool FileSource::at_end() const noexcept { return decoder_->at_end(); }

bool FileSource::seek(std::uint64_t frame) noexcept { return decoder_->seek(frame); }

std::uint64_t FileSource::position_frames() const noexcept { return decoder_->position(); }

std::uint64_t FileSource::total_frames() const noexcept { return decoder_->info().total_frames; }

std::int64_t FileSource::duration_micros() const noexcept {
  const std::uint64_t total = total_frames();
  const auto rate = static_cast<std::uint64_t>(decoder_->info().sample_rate);
  if (total == 0 || rate == 0) return 0;
  return static_cast<std::int64_t>((total * 1'000'000ULL) / rate);
}

int FileSource::source_channels() const noexcept { return source_channels_; }

const char* FileSource::codec_name() const noexcept { return decoder_->info().codec; }

}  // namespace folia::decode
