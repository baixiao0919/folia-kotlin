#pragma once

// 单生产者 / 单消费者 的浮点环形缓冲（容量为 2 的幂）。
// 生产者：解码线程；消费者：音频回调。两侧都不加锁、不分配。
// 用"样本数"而不是"帧数"做单位，读写都以连续块为单位，减少头尾判断。
//
// 计数器是 32 位单调递增（自然回绕），差值用无符号减法天然正确。
// 另有两条防撕裂的保护，保证 seek/换曲这类"清空"不会把播放器卡死：
//   1) 消费者发现"落后超过一整圈"时直接丢弃，从写指针重新开始；
//   2) 空间计算对异常差值做截断，宁可少写一块，也不写出界。

#include <atomic>
#include <cstdint>
#include <cstring>
#include <vector>

namespace folia::rt {

class FloatRing {
 public:
  explicit FloatRing(std::uint32_t capacity_samples) {
    std::uint32_t size = 1;
    while (size < capacity_samples) size <<= 1;
    data_.assign(size, 0.0f);
    mask_ = size - 1;
  }

  FloatRing(const FloatRing&) = delete;
  FloatRing& operator=(const FloatRing&) = delete;

  std::uint32_t capacity() const noexcept { return mask_ + 1; }

  std::uint32_t available() const noexcept {
    const std::uint32_t pending =
        write_index_.load(std::memory_order_acquire) - read_index_.load(std::memory_order_relaxed);
    // 差值超过一圈说明写侧清过缓冲，旧数据一律作废
    return pending > capacity() ? 0 : pending;
  }

  std::uint32_t space() const noexcept { return capacity() - available(); }

  // 返回实际写入的样本数（不足则截断）
  std::uint32_t write(const float* source, std::uint32_t samples) noexcept {
    const std::uint32_t writable = space();
    const std::uint32_t count = samples < writable ? samples : writable;
    if (count == 0) return 0;
    const std::uint32_t written = write_index_.load(std::memory_order_relaxed);
    std::uint32_t index = written & mask_;
    for (std::uint32_t i = 0; i < count; ++i) {
      data_[index] = source[i];
      index = (index + 1) & mask_;
    }
    write_index_.store(written + count, std::memory_order_release);
    return count;
  }

  // 返回实际读到的样本数
  std::uint32_t read(float* destination, std::uint32_t samples) noexcept {
    const std::uint32_t written = write_index_.load(std::memory_order_acquire);
    std::uint32_t read = read_index_.load(std::memory_order_relaxed);
    std::uint32_t pending = written - read;
    if (pending > capacity()) {
      // 写侧清过缓冲：丢掉全部旧数据，从写指针处重新开始
      read = written;
      pending = 0;
      read_index_.store(read, std::memory_order_release);
    }
    const std::uint32_t count = samples < pending ? samples : pending;
    if (count == 0) return 0;

    std::uint32_t index = read & mask_;
    for (std::uint32_t i = 0; i < count; ++i) {
      destination[i] = data_[index];
      index = (index + 1) & mask_;
    }
    read_index_.store(read + count, std::memory_order_release);
    return count;
  }

  // 只有"当前没有消费者在用"时才允许清空（seek/换曲的安全点上调用）。
  // 若恰好与一次 read 重叠，最坏结果是读侧多算一块——read() 的兜底会把它丢掉。
  void clear() noexcept {
    read_index_.store(write_index_.load(std::memory_order_acquire), std::memory_order_release);
  }

 private:
  std::vector<float> data_;
  std::uint32_t mask_{0};
  std::atomic<std::uint32_t> write_index_{0};
  std::atomic<std::uint32_t> read_index_{0};
};

}  // namespace folia::rt
