#pragma once

// 把"交织 float32 的通用解码器"适配成"引擎认识的 planar 双声道音源"。
// 这一层只做声道映射，不做重采样——采样率由上层（EnginePlayer）决定是否重启输出流，
// 因为"44.1k 的曲子用什么采样率开设备"是设备策略，不是解码策略。

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "decode/audio_source.h"
#include "decode/decoder.h"

namespace folia::decode {

class FileSource final : public AudioSource {
 public:
  // fd 所有权不转移；内部只 dup。
  static std::unique_ptr<FileSource> open_fd(int fd, const char* debug_name);
  static std::unique_ptr<FileSource> open_path(const std::string& path);

  AudioFormat format() const noexcept override;
  int read(float* const* destination, int max_frames) noexcept override;
  bool at_end() const noexcept override;
  bool seek(std::uint64_t frame) noexcept override;
  std::uint64_t position_frames() const noexcept override;
  std::uint64_t total_frames() const noexcept override;

  std::int64_t duration_micros() const noexcept;
  int source_channels() const noexcept;
  const char* codec_name() const noexcept;

  static constexpr int kOutputChannels = 2;

 private:
  explicit FileSource(std::unique_ptr<Decoder> decoder);

  std::unique_ptr<Decoder> decoder_;
  int source_channels_{2};
  std::vector<float> scratch_;
};

}  // namespace folia::decode
