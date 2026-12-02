#pragma once

// 信号链 = 注册表顺序 + 逐级 bypass + 延迟求和。
// 线程模型（贯穿全工程）：
//   控制线程 → apply()：算系数、置旁路标志（release）
//   音频线程 → process()：每块读一次 master bypass，跳过中性/旁路模块
// 关键：master bypass 时在触碰 buffer 之前直接 return，逐位一致由"构造"保证，
// 不依赖数值巧合（8C.2 第一条）。

#include <atomic>
#include <cstddef>
#include <memory>
#include <vector>

#include "dsp/module.h"
#include "model/prescription.h"

namespace folia::dsp {

class Chain {
 public:
  Chain();

  // 控制线程；调用期间不得有 process()
  void prepare(double sampleRateHz, int channels);

  // 换曲/seek：清所有模块尾音
  void reset() noexcept;

  // 控制线程；不分配内存（entries_ 在构造时定死）
  void apply(const model::Prescription& prescription) noexcept;

  // 音频线程
  void process(const Block& block) noexcept;

  int latency_samples() const noexcept;
  int active_modules() const noexcept;
  std::size_t size() const noexcept;
  const char* module_id(std::size_t index) const noexcept;

 private:
  struct Entry {
    ModuleSpec spec;
    std::unique_ptr<Module> module;
    std::atomic<bool> bypass{true};
    // 目标是否中性：与 bypass 区分开。bypass 会在渐出期间被临时清掉，
    // 而 target_neutral 记录配方意图，收敛后据此恢复旁路。
    bool target_neutral{true};
  };

  // Entry 内含 atomic（不可移动），故用指针容器：构建后结构不再变化
  std::vector<std::unique_ptr<Entry>> entries_;
  std::atomic<bool> master_bypass_{true};
  std::atomic<int> latency_{0};
};

}  // namespace folia::dsp
