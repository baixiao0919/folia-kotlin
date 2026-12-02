#include "dsp/modules/gain.h"

#include <cmath>

#include "rt/smoothed_value.h"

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
    // 平滑在线性增益域进行；归一化步长对 0..~4 的线性增益足够。
    gain_.set_target(db_to_linear(db));
  }

  bool settled() const noexcept override { return gain_.settled(); }
  void settle() noexcept override { gain_.settle_immediate(); }

  void process(const Block& block) noexcept override {
    if (gain_.settled()) {
      const float g = gain_.value();
      if (g == 1.0f) return;  // 等价直通：连乘法都不做
      for (int ch = 0; ch < block.channel_count; ++ch) {
        float* data = block.channels[ch];
        for (int i = 0; i < block.frames; ++i) data[i] *= g;
      }
    } else {
      // 渐出/渐入中：逐样本推进
      for (int ch = 0; ch < block.channel_count; ++ch) {
        float* data = block.channels[ch];
        for (int i = 0; i < block.frames; ++i) data[i] *= gain_.advance();
      }
    }
  }

 private:
  rt::SmoothedValue gain_{1.0f};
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
