#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <memory>
#include <string>
#include <thread>

#include "core/player_core.h"
#include "diag/log.h"
#include "harness.h"
#include "sink/null_sink.h"

namespace {

// 可控音源：只为验证传输逻辑，不参与音质判断
class RampSource final : public folia::decode::AudioSource {
 public:
  RampSource(std::uint64_t total_frames, float value = 0.1f, int latency_us = 0,
             int seek_latency_us = 0)
      : total_(total_frames),
        value_(value),
        latency_us_(latency_us),
        seek_latency_us_(seek_latency_us) {}

  folia::decode::AudioFormat format() const noexcept override { return {48000, 2}; }

  int read(float* const* destination, int max_frames) noexcept override {
    if (latency_us_ > 0) {
      std::this_thread::sleep_for(std::chrono::microseconds(latency_us_));
    }
    if (position_ >= total_) return 0;
    const int available = static_cast<int>(
        std::min<std::uint64_t>(static_cast<std::uint64_t>(max_frames), total_ - position_));
    for (int ch = 0; ch < 2; ++ch) {
      std::fill(destination[ch], destination[ch] + available, value_);
    }
    position_ += static_cast<std::uint64_t>(available);
    return available;
  }

  bool seek(std::uint64_t frame) noexcept override {
    if (hold_seek_.load(std::memory_order_acquire)) {
      // 闸门模式：测试放行前一直停在这里，时序完全由测试控制。
      seek_entered_.store(true, std::memory_order_release);
      while (!seek_release_.load(std::memory_order_acquire)) {
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
      }
    } else if (seek_latency_us_ > 0) {
      std::this_thread::sleep_for(std::chrono::microseconds(seek_latency_us_));
    }
    position_ = frame > total_ ? total_ : frame;
    return true;
  }

  // ---- 测试闸门：让"seek 进行中"成为一个可确定观察的状态，而不是 sleep 猜 ----
  void hold_seek() { hold_seek_.store(true, std::memory_order_release); }
  void release_seek() { seek_release_.store(true, std::memory_order_release); }

  bool wait_seek_entered() {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
    while (!seek_entered_.load(std::memory_order_acquire)) {
      if (std::chrono::steady_clock::now() > deadline) return false;
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    return true;
  }

  bool at_end() const noexcept override { return position_ >= total_; }

  std::uint64_t position_frames() const noexcept override { return position_; }
  std::uint64_t total_frames() const noexcept override { return total_; }

 private:
  std::uint64_t total_{0};
  std::uint64_t position_{0};
  float value_{0.0f};
  int latency_us_{0};
  int seek_latency_us_{0};
  std::atomic<bool> hold_seek_{false};
  std::atomic<bool> seek_entered_{false};
  std::atomic<bool> seek_release_{false};
};

struct Fixture {
  folia::core::PlayerCore core;
  folia::sink::NullSink* sink{nullptr};

  bool open() {
    auto owned = std::make_unique<folia::sink::NullSink>();
    sink = owned.get();
    folia::sink::SinkConfig config;
    config.sample_rate = 48000;
    config.channels = 2;
    config.frames_per_burst = 128;
    return core.open_sink(std::move(owned), config);
  }

  // 解码在泵线程上异步进行：等缓冲到位再断言，不用 sleep 猜时序
  bool wait_buffered(int frames) {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
    while (core.buffered_frames() < frames) {
      if (std::chrono::steady_clock::now() > deadline) return false;
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    return true;
  }

  bool wait_source_position(std::uint64_t frames) {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
    while (core.source_position_frames() < frames) {
      if (std::chrono::steady_clock::now() > deadline) return false;
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    return true;
  }

  // seek 后要等"新数据真正接上"（priming 关闭）再渲染：
  // 门开期间播的是旧缓冲且时钟冻结，此时断言位置推进会得到旧值。
  bool wait_priming_done() {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
    while (core.priming()) {
      if (std::chrono::steady_clock::now() > deadline) return false;
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    return true;
  }
};

}  // namespace

TEST(core_advances_position_only_while_playing) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(10000));

  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{0});  // idle：不出声也不走表

  fixture.core.play();
  CHECK(fixture.wait_buffered(256));
  fixture.sink->render_block();
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{256});
  CHECK_EQ(fixture.core.state(), folia::core::State::kPlaying);

  fixture.core.pause();
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{256});
}

TEST(core_reports_state_change_event) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(1000));
  fixture.core.play();

  folia::core::Event event;
  CHECK(fixture.core.poll_event(event));
  CHECK(event.type == folia::core::Event::Type::kStateChanged);
  CHECK_EQ(static_cast<int>(event.arg), static_cast<int>(folia::core::State::kPlaying));
}

TEST(core_ends_track_when_source_and_buffer_run_out) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(128));
  fixture.core.play();

  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();  // 正好读完
  CHECK_EQ(fixture.core.state(), folia::core::State::kPlaying);

  const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(500);
  while (fixture.core.state() == folia::core::State::kPlaying &&
         std::chrono::steady_clock::now() < deadline) {
    fixture.sink->render_block();  // 缓冲空了 → 判定曲终
    std::this_thread::sleep_for(std::chrono::milliseconds(1));
  }
  CHECK_EQ(fixture.core.state(), folia::core::State::kEnded);
  CHECK_EQ(fixture.core.xruns(), std::uint64_t{0});  // 正常放完不算断流
}

TEST(core_counts_underrun_when_decoder_is_not_ready) {
  Fixture fixture;
  CHECK(fixture.open());
  // 每次 read 睡 5ms：保证第一块渲染时缓冲还是空的
  fixture.core.install_source(std::make_unique<RampSource>(100000, 0.1f, 5000));
  fixture.core.play();

  fixture.sink->render_block();
  CHECK_EQ(fixture.core.state(), folia::core::State::kPlaying);
  CHECK_EQ(fixture.core.xruns(), std::uint64_t{1});
}

TEST(core_seek_moves_position_and_decodes_from_new_point) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(48000 * 60));
  fixture.core.play();
  CHECK(fixture.wait_buffered(128));

  fixture.core.seek_micros(500'000);  // 0.5 s
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{24000});

  // 等解码线程真的从新位置读出一块、门控关闭（新数据接上），再渲染
  CHECK(fixture.wait_source_position(24000 + 128));
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{24128});
  CHECK_EQ(fixture.core.position_micros(), std::int64_t{502'666});
}

// seek 期间解码线程要花时间定位（模拟真机 MP3 的 150ms），这段"预期静音"
// 不能再被记成欠载——这正是真机上 xrun 冲到 354 的来源。
TEST(core_seek_refill_does_not_count_as_underrun) {
  Fixture fixture;
  CHECK(fixture.open());

  auto source = std::make_unique<RampSource>(48000 * 60);
  RampSource* raw = source.get();
  fixture.core.install_source(std::move(source));
  fixture.core.play();
  CHECK(fixture.wait_buffered(256));

  const std::uint64_t before = fixture.core.xruns();

  raw->hold_seek();
  fixture.core.seek_micros(10'000'000);  // 拖到 10s
  CHECK(raw->wait_seek_entered());       // 解码线程已进入 seek，门必然开着
  CHECK(fixture.core.priming());
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{480000});

  // 门开期间反复渲染：即便拉不到数据，也不能记欠载；位置必须冻结。
  for (int i = 0; i < 32; ++i) fixture.sink->render_block();
  CHECK(fixture.core.priming());
  CHECK_EQ(fixture.core.xruns(), before);
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{480000});

  // 放行 seek：新数据落地后门关闭，一切恢复。
  raw->release_seek();
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(256));
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.xruns(), before);
}

// 门开期间位置必须冻结在 seek 目标：否则会把拖到的位置越推越远。
TEST(core_seek_gate_freezes_position_until_new_data) {
  Fixture fixture;
  CHECK(fixture.open());

  auto source = std::make_unique<RampSource>(48000 * 60);
  RampSource* raw = source.get();
  fixture.core.install_source(std::move(source));
  fixture.core.play();
  CHECK(fixture.wait_buffered(256));

  raw->hold_seek();
  fixture.core.seek_micros(5'000'000);  // 目标 240000 帧
  CHECK(raw->wait_seek_entered());
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{240000});

  // seek 落地前多渲染几块，位置必须纹丝不动
  for (int i = 0; i < 16; ++i) fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{240000});

  raw->release_seek();
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(256));
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{240128});
}

TEST(core_swaps_source_without_stopping) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(10000, 0.1f));
  fixture.core.play();
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();

  fixture.core.install_source(std::make_unique<RampSource>(10000, 0.9f));
  CHECK(fixture.wait_buffered(128));  // 换源会清空缓冲，必须重等
  fixture.sink->render_block();

  // 新音源立即接管：输出应为新值（无 DSP 介入时逐样本等于源）
  CHECK_NEAR(fixture.sink->channel(0)[0], 0.9f, 1e-6);
  CHECK(fixture.core.has_source());
}

TEST(core_seek_while_paused_takes_effect_on_resume) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(48000 * 60));
  fixture.core.play();
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();

  fixture.core.pause();
  fixture.sink->render_block();
  fixture.core.seek_micros(10'000'000);  // 暂停中拖到 10s
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{480000});

  CHECK(fixture.wait_source_position(480000));  // 暂停中解码线程也会落地 seek（但不预读）

  fixture.core.play();
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();  // 恢复后的第一块必须从新位置继续
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{480128});
}

// 契约：曲终后必须联动停泵。否则解码线程会在 at_end 后疯狂空读
// （真机日志里曾 9.7s / 4200 次 / 21 条 W）。重播时 play() 能把它唤醒。
TEST(core_track_end_stops_pump_and_replay_wakes_it) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(256));
  fixture.core.play();
  CHECK(fixture.wait_buffered(256));

  // 读到曲终：泵读完 256 帧后 at_end，render 判 exhausted → kEnded。
  const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(500);
  while (fixture.core.state() == folia::core::State::kPlaying &&
         std::chrono::steady_clock::now() < deadline) {
    fixture.sink->render_block();
    std::this_thread::sleep_for(std::chrono::milliseconds(1));
  }
  CHECK_EQ(fixture.core.state(), folia::core::State::kEnded);

  // 曲终后源位置停在末尾，且不再增长（泵已停，没有空读漂移）。
  const std::uint64_t end_pos = fixture.core.source_position_frames();
  CHECK_EQ(end_pos, std::uint64_t{256});
  std::this_thread::sleep_for(std::chrono::milliseconds(20));
  CHECK_EQ(fixture.core.source_position_frames(), end_pos);

  // 重播路径（与 EnginePlayer.play() 的 STATE_ENDED 分支一致）：seek(0) + play。
  fixture.core.seek_micros(0);
  fixture.core.play();
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{128});
}

// 契约：快速连续 seek 不能死锁——每次 seek 都重写 pending，泵只认最后一个。
// 条件变量改造后若漏了 notify，wait_priming_done 会超时暴露。
TEST(core_rapid_seeks_converge_without_deadlock) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(48000 * 60));
  fixture.core.play();
  CHECK(fixture.wait_buffered(128));

  for (int i = 1; i <= 12; ++i) {
    fixture.core.seek_micros(static_cast<std::int64_t>(i) * 1'000'000);
  }
  // 目标是最后一次（12s = 576000 帧）；解码线程落地后必须收敛。
  CHECK(fixture.wait_source_position(576000));
  CHECK(fixture.wait_priming_done());
  CHECK(fixture.wait_buffered(128));
  fixture.sink->render_block();
  CHECK_EQ(fixture.core.position_frames(), std::uint64_t{576128});
}

// 契约：kUnderrun 只在欠载突发的第一块发一次（边沿触发），不能每块都发
// 灌满 64 槽事件环、挤掉 kTrackEnded。
TEST(core_underrun_event_is_edge_triggered) {
  Fixture fixture;
  CHECK(fixture.open());
  // 每次 read 睡 5ms：开局连续几块渲染都会拉空。
  fixture.core.install_source(std::make_unique<RampSource>(100000, 0.1f, 5000));
  fixture.core.play();

  // 排掉 play() 自己的状态事件
  folia::core::Event event;
  while (fixture.core.poll_event(event)) {
  }

  // 开局快速渲染若干块：泵还没解出第一块，连续欠载。
  for (int i = 0; i < 5; ++i) fixture.sink->render_block();
  CHECK(fixture.core.xruns() >= 1);

  int underrun_events = 0;
  while (fixture.core.poll_event(event)) {
    if (event.type == folia::core::Event::Type::kUnderrun) {
      ++underrun_events;
      CHECK(event.value >= 1);  // value 带累计欠载计数
    }
  }
  CHECK_EQ(underrun_events, 1);  // 一个突发只报一次
}

TEST(core_volume_unity_is_bit_exact_and_scales_otherwise) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(10000, 0.5f));
  fixture.core.play();
  CHECK(fixture.wait_buffered(256));

  fixture.core.set_volume(1.0f);
  fixture.sink->render_block();
  CHECK_EQ(fixture.sink->channel(0)[0], 0.5f);  // 1.0 时逐位直通，不做无谓乘法

  fixture.core.set_volume(0.5f);
  fixture.sink->render_block();
  CHECK_NEAR(fixture.sink->channel(1)[7], 0.25f, 1e-6);

  fixture.core.set_volume(-3.0f);  // 非法值夹到静音，不能让 NaN/负增益泄漏到输出
  fixture.sink->render_block();
  CHECK_EQ(fixture.sink->channel(0)[0], 0.0f);
}

TEST(core_without_source_does_not_report_track_ended) {
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.play();  // 先播放、后装载：这是真实启动顺序
  folia::core::Event event;
  while (fixture.core.poll_event(event)) {  // 排掉 play() 自己发的状态事件
  }
  fixture.sink->render_block();

  CHECK_EQ(fixture.core.state(), folia::core::State::kPlaying);
  CHECK(!fixture.core.poll_event(event));
  CHECK_EQ(fixture.core.xruns(), std::uint64_t{0});  // "未装载"不计入断流
}

TEST(core_accepts_source_installed_before_output_opens) {
  // 真实启动顺序：Kotlin 侧先 loadFd（装源）→ start（开流）→ seek(0) → play。
  // 锁住"先装源、后开流"不丢数据：曾经这里一旦顺序变化就会静默失声、进度条不动。
  folia::core::PlayerCore core;
  core.install_source(std::make_unique<RampSource>(48000, 0.25f));

  auto owned = std::make_unique<folia::sink::NullSink>();
  auto* sink = owned.get();
  folia::sink::SinkConfig config;
  config.sample_rate = 48000;
  config.channels = 2;
  config.frames_per_burst = 128;
  CHECK(core.open_sink(std::move(owned), config));

  core.seek_micros(0);
  core.play();

  const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
  while (core.buffered_frames() < 128) {
    CHECK(std::chrono::steady_clock::now() < deadline);
    if (std::chrono::steady_clock::now() >= deadline) break;
    std::this_thread::sleep_for(std::chrono::milliseconds(1));
  }

  sink->render_block();
  CHECK_EQ(core.position_frames(), std::uint64_t{128});
  CHECK_EQ(sink->channel(0)[0], 0.25f);
  CHECK_EQ(core.state(), folia::core::State::kPlaying);
}

TEST(diag_log_keeps_recent_lines_and_dumps_in_order) {
  // 日志是"没声音"时唯一的证据链：它必须能被完整取走，且不掺垃圾字节。
  FLOG_I("diag probe %d", 42);
  char buffer[16 * 1024];
  const std::size_t used = folia::diag::dump(buffer, sizeof(buffer));
  CHECK(used > 0);
  const std::string text(buffer, used);
  CHECK(text.find("diag probe 42") != std::string::npos);
  CHECK_EQ(text.back(), '\n');
}

TEST(diag_log_truncates_without_overflow) {
  // 导出缓冲给得太小时，只能少写，不能越界、不能丢结尾 0。
  char tiny[32];
  const std::size_t used = folia::diag::dump(tiny, sizeof(tiny));
  CHECK(used < sizeof(tiny));
  CHECK_EQ(tiny[used], '\0');
}

TEST(core_emits_sink_disconnected_event_without_changing_state) {
  // 接入蓝牙时 Oboe 报 ErrorDisconnected。引擎只投递一条边沿事件给上层，
  // 自己不改状态、不在音频线程重建流 —— 重建由 Kotlin 侧在控制线程完成。
  Fixture fixture;
  CHECK(fixture.open());
  fixture.core.install_source(std::make_unique<RampSource>(100000));
  fixture.core.play();
  CHECK(fixture.wait_buffered(128));
  folia::core::Event event;
  while (fixture.core.poll_event(event)) {  // 排掉 play() 自己发的状态事件
  }

  constexpr int kErrorDisconnected = -899;
  fixture.sink->fire_disconnect(kErrorDisconnected);

  CHECK(fixture.core.poll_event(event));
  CHECK(event.type == folia::core::Event::Type::kSinkDisconnected);
  CHECK_EQ(static_cast<int>(event.arg), 0);
  CHECK_EQ(event.value, static_cast<std::int64_t>(kErrorDisconnected));
  CHECK_EQ(fixture.core.last_sink_error(), kErrorDisconnected);

  // 引擎不自作主张改状态：是否续播由上层重建输出流后决定
  CHECK_EQ(fixture.core.state(), folia::core::State::kPlaying);
  // 边沿事件只发一次，避免上层重复重建
  CHECK(!fixture.core.poll_event(event));
}
