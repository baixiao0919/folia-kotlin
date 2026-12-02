#include "dsp/modules/gain.h"

#include <cmath>

namespace folia::dsp {
namespace {

constexpr float kUnityEpsilonDb = 1e-3f;

float db_to_linear(float db) noexcept { return std::pow(10.0f, db / 20.0f); }

class GainModule final : public Module {
 public:
  void prepare(double, int channels) override { channels_ = channels; }
  void reset() noexcept override {}

  int latency_samples() const noexcept override { return 0; }

  void set_db(float db) noexcept {
    linear_.store(db_to_linear(db), std::memory_order_release);
  }

  void process(const Block& block) noexcept override {
    const float g = linear_.load(std::memory_order_acquire);
    if (g == 1.0f) return;  // 等价直通：连乘法都不做
    for (int ch = 0; ch < block.channel_count; ++ch) {
      float* data = block.channels[ch];
      for (int i = 0; i < block.frames; ++i) data[i] *= g;
    }
  }

 private:
  std::atomic<float> linear_{1.0f};
  int channels_{2};
};

void set_gain_db(Module& module, float db) {
  static_cast<GainModule&>(module).set_db(db);
}

}  // namespace

std::unique_ptr<Module> make_gain() { return std::make_unique<GainModule>(); }

void gain_configure_replay_gain(Module& module, const model::Prescription& p) {
  set_gain_db(module, p.replay_gain_db);
}

bool gain_neutral_replay_gain(const model::Prescription& p) {
  return std::abs(p.replay_gain_db) < kUnityEpsilonDb;
}

void gain_configure_preamp(Module& module, const model::Prescription& p) {
  set_gain_db(module, p.preamp_db);
}

bool gain_neutral_preamp(const model::Prescription& p) {
  return std::abs(p.preamp_db) < kUnityEpsilonDb;
}

}  // namespace folia::dsp
