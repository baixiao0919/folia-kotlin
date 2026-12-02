#pragma once

// 双二阶滤波器（RBJ Audio EQ Cookbook）。
// 落实 8C.1 的四条修复：
//   · 零增益 / 超 Nyquist → 直接返回 PASSTHROUGH 结构（不进滤波循环）；
//   · 每声道各持一份状态（调用方按声道存 BiquadState）；
//   · DF-I 结构：系数在历史脚下切换仍稳定，retune 不清历史，无爆音；
//   · 发散保护：非有限输出立刻丢弃并回退原始输入。

#include <cmath>
#include <cstdint>

namespace folia::dsp {

struct BiquadCoeffs {
  float b0{1.0f};
  float b1{0.0f};
  float b2{0.0f};
  float a1{0.0f};
  float a2{0.0f};
  bool passthrough{true};

  friend bool operator==(const BiquadCoeffs&, const BiquadCoeffs&) = default;
};

struct BiquadState {
  double x1{0.0};
  double x2{0.0};
  double y1{0.0};
  double y2{0.0};
};

inline constexpr BiquadCoeffs kPassthrough{};
inline constexpr double kGainEpsilonDb = 1e-4;

BiquadCoeffs peaking_coeffs(double sampleRateHz, double freqHz, double gainDb, double q) noexcept;
BiquadCoeffs low_shelf_coeffs(double sampleRateHz, double freqHz, double gainDb, double q) noexcept;
BiquadCoeffs high_shelf_coeffs(double sampleRateHz, double freqHz, double gainDb, double q) noexcept;
BiquadCoeffs low_pass_coeffs(double sampleRateHz, double freqHz, double q) noexcept;
BiquadCoeffs high_pass_coeffs(double sampleRateHz, double freqHz, double q) noexcept;

// 音频线程：单样本，DF-I + 64-bit 累加
inline float process_sample(const BiquadCoeffs& c, BiquadState& s, float input) noexcept {
  if (c.passthrough) return input;  // 结构性透明：状态一律不碰
  const double y = static_cast<double>(c.b0) * input + static_cast<double>(c.b1) * s.x1 +
                   static_cast<double>(c.b2) * s.x2 - static_cast<double>(c.a1) * s.y1 -
                   static_cast<double>(c.a2) * s.y2;
  s.x2 = s.x1;
  s.x1 = input;
  s.y2 = s.y1;
  s.y1 = y;
  if (!std::isfinite(y)) {  // 发散：清状态、回退原始输入，绝不让 NaN 扩散
    s = BiquadState{};
    return input;
  }
  return static_cast<float>(y);
}

}  // namespace folia::dsp
