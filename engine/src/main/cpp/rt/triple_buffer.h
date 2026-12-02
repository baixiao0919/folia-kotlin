#pragma once

// 三缓冲状态快照：一个写者（控制线程）不断发布，一个读者（音频/渲染线程）随时取最新。
// - 写不阻塞读、读不阻塞写、读者永远拿到完整一致的快照（无撕裂）；
// - 全程无分配、无锁，只有一次原子交换（8F.3「状态快照 triple-buffer」）。
// 语义：read() 只在"有新数据"时返回 true；读者应缓存上次结果继续用。

#include <atomic>
#include <cstdint>
#include <type_traits>

namespace folia::rt {

template <typename T>
class TripleBuffer {
  static_assert(std::is_trivially_copyable_v<T>, "snapshot must be trivially copyable");

 public:
  // 初始：可写槽 0、可读槽 1、无新数据
  TripleBuffer() noexcept : state_(kSlot1) {}

  // 仅写者线程调用。始终写入"当前不可读"的槽，因此不会与读者冲突。
  void publish(const T& value) noexcept {
    const std::uint32_t s = state_.load(std::memory_order_relaxed);
    const std::uint32_t write = s & kSlotMask;
    const std::uint32_t previous_readable = (s >> 2) & kSlotMask;
    buffers_[write] = value;
    state_.store(previous_readable | (write << 2) | kFreshBit, std::memory_order_release);
  }

  // 仅读者线程调用；返回 false 表示"自上次读取后没有新快照"
  bool read(T& out) noexcept {
    const std::uint32_t s = state_.load(std::memory_order_acquire);
    if ((s & kFreshBit) == 0) return false;
    const std::uint32_t readable = (s >> 2) & kSlotMask;
    out = buffers_[readable];
    state_.store((s & kSlotMask) | (readable << 2), std::memory_order_release);
    return true;
  }

 private:
  static constexpr std::uint32_t kSlotMask = 0x3u;
  static constexpr std::uint32_t kFreshBit = 0x10u;
  static constexpr std::uint32_t kSlot1 = 1u << 2;  // 可读槽 = 1

  // 位布局：bit0-1 可写槽，bit2-3 可读槽，bit4 fresh 标志
  std::atomic<std::uint32_t> state_;
  T buffers_[3]{};
};

}  // namespace folia::rt
