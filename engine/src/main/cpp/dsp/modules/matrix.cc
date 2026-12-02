#include "dsp/modules/matrix.h"

#include <cmath>

#include "rt/smoothed_value.h"

namespace folia::dsp {
namespace {

inline void balance_gains(float balance, float& left_gain, float& right_gain) noexcept {
  // 等功率法则：向一侧平移时，另一侧按 cos 衰减、目标侧按 sin 提升前的基准。
  // 这里用更温和的线性方案，避免单侧 +3dB 削波风险：
  //   balance = 0 -> (1, 1); +1 -> (1, 0); -1 -> (0, 1)
  const float b = balance;
  if (b >= 0.0f) {
    left_gain = 1.0f - b;
    right_gain = 1.0f;
  } else {
    left_gain = 1.0f;
    right_gain = 1.0f + b;
  }
}

class MatrixModule final : public Module {
 public:
  void prepare(double, int) override {}
  void reset() noexcept override {}
  int latency_samples() const noexcept override { return 0; }

  bool settled() const noexcept override {
    return mono_mix_.settled() && side_pan_.settled() && balance_.settled();
  }
  void settle() noexcept override {
    mono_mix_.settle_immediate();
    side_pan_.settle_immediate();
    balance_.settle_immediate();
  }

  // 控制线程：把模式映射为"单声道程度"和"仅左/仅右程度"两个平滑标量。
  void configure(model::MonoMode mode, float balance) {
    balance_.set_target(balance);
    switch (mode) {
      case model::MonoMode::kStereo:
        mono_mix_.set_target(0.0f);
        side_pan_.set_target(0.0f);
        break;
      case model::MonoMode::kMono:
        mono_mix_.set_target(1.0f);
        side_pan_.set_target(0.0f);
        break;
      case model::MonoMode::kLeft:
        mono_mix_.set_target(0.0f);
        side_pan_.set_target(-1.0f);
        break;
      case model::MonoMode::kRight:
        mono_mix_.set_target(0.0f);
        side_pan_.set_target(1.0f);
        break;
    }
  }

  void process(const Block& block) noexcept override {
    if (block.channel_count < 2) return;
    float* left = block.channels[0];
    float* right = block.channels[1];

    const bool smooth = !settled();
    for (int i = 0; i < block.frames; ++i) {
      const float mono = smooth ? mono_mix_.advance() : mono_mix_.value();
      const float pan = smooth ? side_pan_.advance() : side_pan_.value();
      const float bal = smooth ? balance_.advance() : balance_.value();

      float l = left[i];
      float r = right[i];

      // 单声道程度：mid = (L+R)/2，向 mid 插值
      if (mono > 0.0f) {
        const float mid = (l + r) * 0.5f;
        l += (mid - l) * mono;
        r += (mid - r) * mono;
      }

      // 侧移：pan=-1 全左（r 静音）、+1 全右（l 静音）
      if (pan < 0.0f) {
        r *= 1.0f + pan;  // pan=-1 -> 0
      } else if (pan > 0.0f) {
        l *= 1.0f - pan;  // pan=+1 -> 0
      }

      // 左右平衡
      float lg = 1.0f, rg = 1.0f;
      balance_gains(bal, lg, rg);
      l *= lg;
      r *= rg;

      left[i] = std::isfinite(l) ? l : 0.0f;
      right[i] = std::isfinite(r) ? r : 0.0f;
    }
  }

 private:
  rt::SmoothedValue mono_mix_{0.0f};
  rt::SmoothedValue side_pan_{0.0f};
  rt::SmoothedValue balance_{0.0f};
};

}  // namespace

std::unique_ptr<Module> make_matrix() { return std::make_unique<MatrixModule>(); }

void matrix_configure(Module& module, const model::Prescription& p) {
  static_cast<MatrixModule&>(module).configure(p.mono_mode, p.balance);
}

bool matrix_neutral(const model::Prescription& p) {
  return p.mono_mode == model::MonoMode::kStereo && p.balance == 0.0f;
}

}  // namespace folia::dsp
