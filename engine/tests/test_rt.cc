#include <atomic>
#include <cstdint>
#include <thread>

#include "harness.h"
#include "rt/audio_clock.h"
#include "rt/spsc_ring.h"
#include "rt/triple_buffer.h"

TEST(spsc_ring_fifo) {
  folia::rt::SpscRing<int, 8> ring;
  for (int i = 0; i < 7; ++i) CHECK(ring.push(i));
  CHECK(!ring.push(99));  // 满（容量 7）
  for (int i = 0; i < 7; ++i) {
    int value = -1;
    CHECK(ring.pop(value));
    CHECK_EQ(value, i);
  }
  int dummy = 0;
  CHECK(!ring.pop(dummy));
}

TEST(spsc_ring_wraps) {
  folia::rt::SpscRing<std::uint32_t, 4> ring;
  for (std::uint32_t i = 0; i < 1000; ++i) {
    CHECK(ring.push(i));
    std::uint32_t out = 0;
    CHECK(ring.pop(out));
    CHECK_EQ(out, i);
  }
}

TEST(triple_buffer_latest_wins) {
  folia::rt::TripleBuffer<int> buffer;
  int out = -1;
  CHECK(!buffer.read(out));  // 初始无新数据
  buffer.publish(1);
  CHECK(buffer.read(out));
  CHECK_EQ(out, 1);
  CHECK(!buffer.read(out));  // 未发布新值
  buffer.publish(2);
  buffer.publish(3);  // 覆盖：读者只关心最新
  CHECK(buffer.read(out));
  CHECK_EQ(out, 3);
}

TEST(triple_buffer_concurrent_monotonic) {
  folia::rt::TripleBuffer<std::uint64_t> buffer;
  std::atomic<bool> stop{false};
  std::atomic<int> torn{0};
  std::atomic<std::uint64_t> reads{0};

  std::thread writer([&] {
    for (std::uint64_t i = 1; i <= 200000; ++i) buffer.publish(i);
    stop.store(true);
  });

  std::thread reader([&] {
    std::uint64_t last = 0;
    std::uint64_t value = 0;
    while (!stop.load()) {
      if (!buffer.read(value)) continue;
      if (value < last) torn.fetch_add(1);  // 快照必须单调（写者只递增）
      last = value;
      reads.fetch_add(1);
    }
  });

  writer.join();
  reader.join();
  CHECK_EQ(torn.load(), 0);
  CHECK(reads.load() > 0);
}

TEST(audio_clock_latency_compensation) {
  folia::rt::AudioClock clock;
  clock.configure(48000.0, 0);
  CHECK_EQ(clock.micros_at_frame(48000), 1'000'000);
  CHECK_NEAR(clock.seconds_at_frame(24000), 0.5, 1e-6);

  clock.set_pipeline_latency(480);  // 10 ms
  CHECK_EQ(clock.micros_at_frame(48000), 990'000);
  CHECK_EQ(clock.micros_at_frame(100), 0);  // 扣到负数：钳到 0
}
