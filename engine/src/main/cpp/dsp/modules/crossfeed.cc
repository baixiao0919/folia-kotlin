#include "dsp/modules/crossfeed.h"

#include <cmath>

#include "rt/smoothed_value.h"

namespace folia::dsp {
namespace {

constexpr float kNeutralEpsilon = 1e-4f;
constexpr double kPi = 3.14159265358979323846;
// 交叉信号的一阶低通截止：只保留中低频的串扰，高频仍留在原声道，定位不被糊掉。
constexpr double kCrossoverHz = 700.0;
// 最大交叉比例：即便强度拉满也只混一半，避免完全单声道化。
constexpr float kMaxMix = 0.5f;

class CrossfeedModule final : public Module {
 public:
  void prepare(double sampleRateHz, int) override {
    // alpha = 1 - exp(-2π·fc/sr)，一阶 IIR 的常规设计式
    alpha_ = sampleRateHz > 0.0
                 ? 1.0 - std::exp(-2.0 * kPi * kCrossoverHz / sampleRateHz)
                 : 0.0;
    reset();
  }

  void reset() noexcept override {
    lp_l_ = 0.0;
    lp_r_ = 0.0;
  }

  int latency_samples() const noexcept override { return 0; }

  void set_strength(float strength) noexcept { strength_.set_target(strength); }

  bool settled() const noexcept override { return strength_.settled(); }
  void settle() noexcept override { strength_.settle_immediate(); }

  void process(const Block& block) noexcept override {
    if (strength_.settled() && strength_.value() <= 0.0f) return;
    if (block.channel_count < 2) return;

    float* left = block.channels[0];
    float* right = block.channels[1];
    const double alpha = alpha_;
    double lp_l = lp_l_;
    double lp_r = lp_r_;
    bool smooth = !strength_.settled();

    for (int i = 0; i < block.frames; ++i) {
      const float strength = smooth ? strength_.advance() : strength_.value();
      const float mix = strength * kMaxMix;
      const float keep = 1.0f - mix;
      const float l = left[i];
      const float r = right[i];
      // 先更新对侧的低通状态，再用它混音：因果、无额外延迟。
      lp_l += alpha * (static_cast<double>(l) - lp_l);
      lp_r += alpha * (static_cast<double>(r) - lp_r);
      left[i] = keep * l + mix * static_cast<float>(lp_r);
      right[i] = keep * r + mix * static_cast<float>(lp_l);
    }
    lp_l_ = lp_l;
    lp_r_ = lp_r;
  }

 private:
  rt::SmoothedValue strength_{0.0f};
  double alpha_{0.0};
  double lp_l_{0.0};
  double lp_r_{0.0};
};

}  // namespace

std::unique_ptr<Module> make_crossfeed() { return std::make_unique<CrossfeedModule>(); }

void crossfeed_configure(Module& module, const model::Prescription& p) {
  static_cast<CrossfeedModule&>(module).set_strength(p.crossfeed);
}

bool crossfeed_neutral(const model::Prescription& p) { return p.crossfeed < kNeutralEpsilon; }

}  // namespace folia::dsp
