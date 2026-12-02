#pragma once

// PlayerCore —— 传输状态机 + 渲染循环，只做三件事：
//   1) 按块从音源取数据（缺则补静音并记 underrun）；
//   2) 交给 DSP 链；
//   3) 推进音频位置（唯一主时钟）。
// 它不认识 UI、不认识 JNI、不认识具体解码器/输出设备——依赖全在接口后面。
//
// 线程模型：
//   控制线程：open_sink / prepare / play / pause / stop / seek / install_source / apply
//   解码线程：AudioPump 内部，负责 seek + 解码 + 填充环形缓冲
//   音频线程：render（由 sink 回调），只从环形缓冲取数据、跑 DSP、推进位置
//   UI 线程 ：poll_event / state / position（只读）

#include <atomic>
#include <cstdint>
#include <memory>

#include "core/audio_pump.h"
#include "decode/audio_source.h"
#include "dsp/chain.h"
#include "model/prescription.h"
#include "rt/audio_clock.h"
#include "rt/spsc_ring.h"
#include "sink/audio_sink.h"

namespace folia::core {

enum class State : std::uint8_t { kIdle = 0, kPreparing, kPlaying, kPaused, kEnded, kError };

struct Event {
  enum class Type : std::uint8_t {
    kStateChanged = 0,
    kTrackEnded,
    kUnderrun,
    kError,
    kSinkDisconnected,  // 输出流被系统断开（设备切换）；value 带平台错误码
  };
  Type type{Type::kStateChanged};
  std::uint8_t arg{0};
  std::int64_t value{0};
};

class PlayerCore {
 public:
  PlayerCore();
  ~PlayerCore();
  PlayerCore(const PlayerCore&) = delete;
  PlayerCore& operator=(const PlayerCore&) = delete;

  // ---- 控制线程 ----
  bool open_sink(std::unique_ptr<sink::AudioSink> sink, const sink::SinkConfig& config);
  void close_sink();
  void prepare(double sampleRateHz, int channels);

  void play();
  void pause();
  void stop();
  void seek_micros(std::int64_t micros);

  // 音源所有权交给引擎；旧源在安全点回收
  void install_source(std::unique_ptr<decode::AudioSource> source);
  void unload_source();
  void apply(const model::Prescription& prescription);

  // 主音量：与配方分开，避免"音量"污染"调音"快照；1.0 时逐位直通不加乘。
  void set_volume(float gain) noexcept;

  // ---- UI 线程 ----
  bool poll_event(Event& out);

  // ---- 任意线程只读 ----
  State state() const noexcept { return state_.load(std::memory_order_acquire); }
  std::int64_t position_micros() const noexcept { return clock_.micros_at_frame(position_frames()); }
  std::uint64_t position_frames() const noexcept {
    return position_frames_.load(std::memory_order_acquire);
  }
  std::uint64_t xruns() const noexcept { return xruns_.load(std::memory_order_acquire); }
  int latency_samples() const noexcept { return chain_.latency_samples(); }
  // 最近一次打开/启动输出的平台错误码（0 = 正常）；只用于诊断
  int last_sink_error() const noexcept { return last_sink_error_.load(std::memory_order_acquire); }
  const rt::AudioClock& clock() const noexcept { return clock_; }
  bool has_source() const noexcept { return !slot_empty_.load(std::memory_order_acquire); }
  // 缓冲健康度：0 表示马上要断（可在设置页/调试层展示）
  int buffered_frames() const noexcept { return pump_.buffered_frames(); }
  std::uint64_t source_position_frames() const noexcept { return pump_.source_position(); }
  bool drained() const noexcept { return pump_.exhausted(); }
  bool priming() const noexcept { return pump_.priming(); }  // 诊断：seek/换源重填中

 private:
  static void render_thunk(void* user, float* const* channels, int frames) noexcept;
  void render(float* const* channels, int frames) noexcept;  // 音频线程
  static void sink_disconnect_thunk(void* user, int error) noexcept;
  void on_sink_disconnect(int error) noexcept;  // 平台音频线程
  void emit_control(Event event) noexcept;
  void emit_audio(Event event) noexcept;

  dsp::Chain chain_;
  rt::AudioClock clock_;
  std::unique_ptr<sink::AudioSink> sink_;

  // 解码泵：解码在它自己的线程上，音频回调只从环形缓冲里取
  AudioPump pump_;
  std::atomic<bool> slot_empty_{true};

  std::atomic<State> state_{State::kIdle};
  std::atomic<std::uint64_t> position_frames_{0};
  std::atomic<std::uint64_t> xruns_{0};
  std::atomic<float> volume_{1.0f};
  std::atomic<int> last_sink_error_{0};

  std::atomic<bool> reset_pending_{false};

  rt::SpscRing<Event, 64> control_events_;  // 生产者：控制线程
  rt::SpscRing<Event, 64> audio_events_;    // 生产者：音频线程
  int channel_count_{2};
  double sample_rate_{48000.0};

  // 诊断计数：只在音频线程读写，仅用于日志限流
  int render_count_{0};
  int zero_pulls_{0};
};

}  // namespace folia::core
