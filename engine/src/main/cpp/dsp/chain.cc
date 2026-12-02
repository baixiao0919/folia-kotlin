#include "dsp/chain.h"

#include "dsp/registry.h"

namespace folia::dsp {

Chain::Chain() {
  const std::vector<ModuleSpec>& specs = registry();
  entries_.reserve(specs.size());
  for (const ModuleSpec& spec : specs) {
    auto entry = std::make_unique<Entry>();
    entry->spec = spec;
    entry->module = spec.create();
    entries_.push_back(std::move(entry));
  }
}

void Chain::prepare(double sampleRateHz, int channels) {
  for (auto& entry : entries_) entry->module->prepare(sampleRateHz, channels);
  reset();
}

void Chain::reset() noexcept {
  for (auto& entry : entries_) entry->module->reset();
}

void Chain::apply(const model::Prescription& prescription) noexcept {
  for (auto& entry : entries_) {
    const bool neutral = entry->spec.is_neutral(prescription);
    const bool was_bypassed = entry->bypass.load(std::memory_order_acquire);
    entry->target_neutral = neutral;

    // 无论中性与否都要 configure：带平滑的模块需要把"目标"设成中性值才能渐出。
    // 对无平滑需求的模块，configure 是幂等且便宜的（写系数/写标量）。
    // 先把新目标写好，再决定是否放行——音频线程绝不会看到"已放行但目标还是旧的"。
    entry->spec.configure(*entry->module, prescription);

    if (neutral) {
      // 目标中性：收敛后立即旁路（逐位透明）；未收敛则保持放行，让 process 跑完渐出。
      if (entry->module->settled()) {
        entry->bypass.store(true, std::memory_order_release);
      }
    } else {
      // 从旁路态首次激活：跳过渐变残留，直接对齐目标（保证启动不拖沓、测试可复现）。
      if (was_bypassed) entry->module->settle();
      entry->bypass.store(false, std::memory_order_release);
    }
  }
  master_bypass_.store(prescription.passthrough, std::memory_order_release);

  int total_latency = 0;
  if (!prescription.passthrough) {
    for (auto& entry : entries_) {
      if (!entry->target_neutral) {
        total_latency += entry->module->latency_samples();
      }
    }
  }
  latency_.store(total_latency, std::memory_order_release);
}

void Chain::process(const Block& block) noexcept {
  if (master_bypass_.load(std::memory_order_acquire)) return;
  for (auto& entry : entries_) {
    if (entry->bypass.load(std::memory_order_acquire)) continue;
    entry->module->process(block);
    // 渐出完成：恢复旁路。之后逐位直通，不再触碰 buffer。
    if (entry->target_neutral && entry->module->settled()) {
      entry->bypass.store(true, std::memory_order_release);
    }
  }
}

int Chain::latency_samples() const noexcept { return latency_.load(std::memory_order_acquire); }

int Chain::active_modules() const noexcept {
  if (master_bypass_.load(std::memory_order_acquire)) return 0;
  int count = 0;
  for (const auto& entry : entries_) {
    if (!entry->bypass.load(std::memory_order_acquire)) ++count;
  }
  return count;
}

std::size_t Chain::size() const noexcept { return entries_.size(); }

const char* Chain::module_id(std::size_t index) const noexcept {
  return index < entries_.size() ? entries_[index]->spec.id : "";
}

}  // namespace folia::dsp
