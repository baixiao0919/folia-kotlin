#pragma once

// 单一主时钟（全局不变量 1）：全工程唯一的时间来源是"音频已播帧数"。
// 任何模块想知道"现在第几秒"，都必须经由这里换算；禁止 SystemClock / 渲染帧另立时钟。
// 采样率变化（切曲、输出设备切换）也在这里统一改，避免各处各算一份。

#include <atomic>
#include <cstdint>

namespace folia::rt {

class AudioClock {
 public:
  void configure(double sampleRateHz, int pipelineLatencyFrames = 0) noexcept {
    sample_rate_.store(sampleRateHz, std::memory_order_release);
    latency_frames_.store(pipelineLatencyFrames, std::memory_order_release);
  }

  void set_pipeline_latency(int frames) noexcept {
    latency_frames_.store(frames, std::memory_order_release);
  }

  double sample_rate() const noexcept { return sample_rate_.load(std::memory_order_acquire); }
  int pipeline_latency() const noexcept { return latency_frames_.load(std::memory_order_acquire); }

  // 音频已播帧 → 可听时刻（扣掉链路延迟，歌词才对得上耳朵）
  int64_t micros_at_frame(std::uint64_t frame) const noexcept {
    const double sr = sample_rate();
    if (sr <= 0.0) return 0;
    const std::int64_t audible = static_cast<std::int64_t>(frame) - pipeline_latency();
    if (audible <= 0) return 0;
    return static_cast<std::int64_t>(static_cast<double>(audible) * 1'000'000.0 / sr);
  }

  double seconds_at_frame(std::uint64_t frame) const noexcept {
    return static_cast<double>(micros_at_frame(frame)) / 1'000'000.0;
  }

 private:
  std::atomic<double> sample_rate_{48000.0};
  std::atomic<int> latency_frames_{0};
};

}  // namespace folia::rt
