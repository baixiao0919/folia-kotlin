#pragma once

// 单生产者/单消费者无锁环形队列。
// 用途：控制线程 → 音频线程的命令、音频/控制线程 → Kotlin 的事件。
// 约束：T 必须可平凡拷贝；Capacity 必须 2 的幂；两个线程各占一端，绝不互相调用。

#include <array>
#include <atomic>
#include <cstddef>
#include <type_traits>

namespace folia::rt {

template <typename T, std::size_t Capacity>
class SpscRing {
  static_assert(Capacity >= 2, "capacity too small");
  static_assert((Capacity & (Capacity - 1)) == 0, "capacity must be a power of two");
  static_assert(std::is_trivially_copyable_v<T>, "ring items must be trivially copyable");

 public:
  // 生产者侧 —— 仅生产者线程调用
  bool push(const T& item) noexcept {
    const std::size_t tail = tail_.load(std::memory_order_relaxed);
    const std::size_t next = (tail + 1) & kMask;
    if (next == head_cache_) {  // 满：用缓存值，避免不必要的 acquire
      head_cache_ = head_.load(std::memory_order_acquire);
      if (next == head_cache_) return false;
    }
    buffer_[tail] = item;
    tail_.store(next, std::memory_order_release);
    return true;
  }

  // 消费者侧 —— 仅消费者线程调用
  bool pop(T& out) noexcept {
    const std::size_t head = head_.load(std::memory_order_relaxed);
    if (head == tail_cache_) {
      tail_cache_ = tail_.load(std::memory_order_acquire);
      if (head == tail_cache_) return false;
    }
    out = buffer_[head];
    head_.store((head + 1) & kMask, std::memory_order_release);
    return true;
  }

  // 仅供测试与诊断：非精确快照
  std::size_t size() const noexcept {
    const std::size_t tail = tail_.load(std::memory_order_acquire);
    const std::size_t head = head_.load(std::memory_order_acquire);
    return (tail - head) & kMask;
  }

  static constexpr std::size_t capacity() noexcept { return Capacity - 1; }

 private:
  static constexpr std::size_t kMask = Capacity - 1;

  std::array<T, Capacity> buffer_{};
  alignas(64) std::atomic<std::size_t> head_{0};  // 消费者写
  alignas(64) std::atomic<std::size_t> tail_{0};  // 生产者写
  alignas(64) std::size_t head_cache_{0};         // 生产者私有
  alignas(64) std::size_t tail_cache_{0};         // 消费者私有
};

}  // namespace folia::rt
