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
    // 先把新系数写好，再放行——音频线程绝不会看到"已放行但系数还是旧的"。
    if (!neutral) entry->spec.configure(*entry->module, prescription);
    entry->bypass.store(neutral, std::memory_order_release);
  }
  master_bypass_.store(prescription.passthrough, std::memory_order_release);

  int total_latency = 0;
  if (!prescription.passthrough) {
    for (auto& entry : entries_) {
      if (!entry->bypass.load(std::memory_order_acquire)) {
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
