#pragma once

// 输出抽象（全局不变量 3）：引擎不认识 Oboe / 蓝牙 / USB，只认识 AudioSink。
// 未来 USB DAC 插件 = 新的 AudioSink 实现，DSP 与解码一行不改。

#include <cstdint>

namespace folia::sink {

// 输出类型感知（8A.3）：调音策略与"诚实边界"文案随路由变化
enum class OutputRoute : std::uint8_t { kUnknown = 0, kSpeaker, kWired, kBluetooth };

struct SinkConfig {
  int sample_rate{48000};
  int channels{2};
  int frames_per_burst{192};
};

// 音频时钟锚点：frames 与 nanos 来自同一次硬件时间戳，别处不得另立时钟
struct SinkClock {
  std::uint64_t frames{0};
  std::int64_t nanos{0};
};

class AudioSink {
 public:
  // 用函数指针而非 std::function：注册路径不分配，且能标明 noexcept
  using RenderFn = void (*)(void* user, float* const* channels, int frames) noexcept;

  // 输出流意外断开（设备切换/蓝牙断连）时，由实现方在平台回调线程触发。
  // 上层收到后只记录并投递事件；真正的 open/close 必须回到控制线程执行。
  using DisconnectFn = void (*)(void* user, int error) noexcept;

  virtual ~AudioSink() = default;

  // 默认空实现：不感知设备切换的 sink（如 NullSink 在测试中）无需重写。
  virtual void set_disconnect_listener(DisconnectFn fn, void* user) noexcept {
    (void)fn;
    (void)user;
  }

  virtual bool open(const SinkConfig& config, RenderFn render, void* user) = 0;
  virtual void close() = 0;
  virtual bool start() = 0;
  virtual void stop() = 0;

  virtual SinkClock clock() const noexcept = 0;
  virtual std::int32_t xruns() const noexcept = 0;
  virtual OutputRoute route() const noexcept = 0;

  // 最近一次 open/start 的平台错误码（0 = 成功）。只用于诊断展示，不参与控制流。
  virtual int last_result() const noexcept { return 0; }

  // 设备最终采用的采样率；0 = 与请求一致。若与请求不同，引擎必须按它配 DSP 与时钟，
  // 否则进度条会按错误比例前进（听起来像变速）。
  virtual int sample_rate() const noexcept { return 0; }
};

}  // namespace folia::sink
