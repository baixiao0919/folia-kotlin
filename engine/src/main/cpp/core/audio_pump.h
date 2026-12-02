#pragma once

// 解码泵：把"解码 + 磁盘 IO"从音频回调里彻底搬走。
//
// 音频回调只做一件事：从环形缓冲里 memcpy。解码（dr_libs / MediaCodec / FFmpeg）
// 在自己的线程上跑，缓冲不够就等——绝不让一次文件读或一次硬件解码阻塞回调。
// 这是"能播 m4a 而不卡"的前提：MediaCodec 单次出帧可能耗到毫秒级。
//
// 线程：
//   生产者（本类线程）：seek → read → 交织 → 写入环形缓冲
//   消费者（音频线程）：pull()，只碰 ring，不碰 source
//   控制线程：set_source / request_seek / set_running（都不在 RT 上下文）

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>

#include "decode/audio_source.h"
#include "rt/float_ring.h"

namespace folia::core {

class AudioPump {
 public:
  explicit AudioPump(int channels, int capacity_frames = 48'000);
  ~AudioPump();
  AudioPump(const AudioPump&) = delete;
  AudioPump& operator=(const AudioPump&) = delete;

  void start();
  void stop();

  // ---- 控制线程 ----
  void set_source(std::unique_ptr<decode::AudioSource> source);
  void request_seek(std::uint64_t frame);
  void set_running(bool running) noexcept;
  // 换源 / 起播 / seek 都要唤醒泵线程：它平时阻塞在条件变量上，不再轮询。
  void wake() noexcept;

  // ---- 音频线程 ----
  // 从缓冲取数据并拆成 planar；返回实际取到的帧数（不足即欠载，由调用方补静音）
  int pull(float* const* destination, int frames) noexcept;

  // ---- 诊断 ----
  int buffered_frames() const noexcept {
    return static_cast<int>(ring_.available() / static_cast<std::uint32_t>(channels_));
  }
  // 源已读到尾且缓冲已空 —— 这才是真正的"这首放完了"
  bool exhausted() const noexcept { return eof_.load(std::memory_order_acquire) && buffered_frames() == 0; }
  int sample_rate() const noexcept { return sample_rate_.load(std::memory_order_acquire); }
  // 源侧已读到的帧位置（解码进度，不是播放进度）——用于诊断/测试
  std::uint64_t source_position() const;
  // seek 后的重填门：true 表示"已请求 seek，但新位置的第一块还没进缓冲"。
  // 门开期间音频线程继续消费旧缓冲（避免静音），但不推进播放时钟、不计欠载。
  bool priming() const noexcept { return priming_.load(std::memory_order_acquire); }

 private:
  void run();

  static constexpr int kChunkFrames = 1024;   // 单次解码块
  static constexpr int kSeekNone = -1;

  const int channels_;
  rt::FloatRing ring_;
  std::vector<float> scratch_;   // pull 用（音频线程独占）
  std::vector<float> staging_;   // 生产者交织缓冲

  mutable std::mutex source_mutex_;  // 只在"控制线程换源"与"生产者解码"之间
  std::unique_ptr<decode::AudioSource> source_;

  std::atomic<bool> running_{false};
  std::atomic<bool> quit_{false};
  std::atomic<bool> eof_{false};
  // 泵线程空闲时阻塞在这里，而不是每 2ms 醒一次空转。
  // 与 source_mutex_ 配套使用（wait 需要 mutex）；notify 不必持锁。
  std::condition_variable cv_;
  std::atomic<std::uint64_t> pending_seek_{0};
  std::atomic<bool> has_pending_seek_{false};
  std::atomic<bool> priming_{false};
  std::atomic<int> sample_rate_{0};

  // 诊断计数：只在泵线程读写，仅用于日志限流
  int reads_{0};
  int empty_reads_{0};

  std::thread thread_;
};

}  // namespace folia::core
