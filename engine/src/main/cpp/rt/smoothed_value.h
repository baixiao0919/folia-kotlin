#pragma once

// 参数平滑器：控制线程设目标，音频线程逐样本逼近。无锁、无分配。
//
// 为什么集中在这里（而不是每个增益模块各写一个 ramp）：
//   · 咔哒声的根因是"控制线程一次性发布新系数、音频线程在块边界突然切换"；
//   · 任何标量增益（preamp / width / crossfeed / loudness / balance）都有同样的问题，
//     所以做成一处可复用基础设施，模块只负责"读平滑后的值"，不重复实现推进逻辑。
//
// 线程约定：
//   set_target() —— 仅控制线程（Chain::apply）
//   advance()/value()/settled() —— 仅音频线程（Module::process）
//   settle_immediate() —— 控制线程，仅在模块"首次激活"时调用（见 Chain::apply）
// current_/target_ 用 atomic 是为了让 settle_immediate 与音频线程的 advance 不产生数据竞争。

#include <atomic>
#include <cmath>

namespace folia::rt {

class SmoothedValue {
 public:
  // step：每个样本允许的最大变化量。1/512 ≈ 10ms 从 0 到 1 @48k，
  // 足够消除咔哒又不明显拖沓。归一化量纲（0..1），调用方按自己的范围换算。
  explicit SmoothedValue(float initial = 0.0f, float step = 1.0f / 512.0f) noexcept
      : current_(sanitize(initial)), target_(sanitize(initial)), step_(step > 0.0f ? step : 1.0f / 512.0f) {}

  // 控制线程
  void set_target(float value) noexcept { target_.store(sanitize(value), std::memory_order_release); }

  // 音频线程：朝目标推进一个样本，返回推进后的当前值。
  // current 只由音频线程写（advance），唯一例外是控制线程的 settle_immediate；
  // 用 acquire 读 current 是为了让 settle_immediate(release) 的写入对音频线程可见。
  float advance() noexcept {
    float current = current_.load(std::memory_order_acquire);
    const float target = target_.load(std::memory_order_acquire);
    if (current != target) {
      const float delta = target - current;
      current += (delta > 0.0f ? (delta < step_ ? delta : step_)
                               : (delta > -step_ ? delta : -step_));
      current_.store(current, std::memory_order_release);
    }
    return current;
  }

  // 音频线程：当前值（不推进）
  float value() const noexcept { return current_.load(std::memory_order_acquire); }

  // 音频线程：是否已到达目标
  bool settled() const noexcept {
    return current_.load(std::memory_order_acquire) == target_.load(std::memory_order_acquire);
  }

  // 控制线程：立即对齐到目标（模块从 neutral 首次激活时用，避免启动时的渐变残留）
  void settle_immediate() noexcept {
    current_.store(target_.load(std::memory_order_acquire), std::memory_order_release);
  }

 private:
  static float sanitize(float value) noexcept {
    return std::isfinite(value) ? value : 0.0f;
  }

  std::atomic<float> current_;
  std::atomic<float> target_;
  const float step_;
};

}  // namespace folia::rt
