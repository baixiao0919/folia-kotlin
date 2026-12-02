#include "dsp/biquad.h"

#include <algorithm>

namespace folia::dsp {
namespace {

constexpr double kPi = 3.14159265358979323846;

// 统一入口守卫：越界或退化参数一律回落到 PASSTHROUGH，避免浮点误差把"零"变成"一点点"。
bool usable(double sampleRateHz, double freqHz, double q) noexcept {
  return sampleRateHz > 0.0 && freqHz > 0.0 && freqHz < 0.49 * sampleRateHz && q > 0.0;
}

BiquadCoeffs normalized(double b0, double b1, double b2, double a0, double a1,
                        double a2) noexcept {
  if (a0 == 0.0 || !std::isfinite(a0)) return kPassthrough;
  BiquadCoeffs c;
  c.b0 = static_cast<float>(b0 / a0);
  c.b1 = static_cast<float>(b1 / a0);
  c.b2 = static_cast<float>(b2 / a0);
  c.a1 = static_cast<float>(a1 / a0);
  c.a2 = static_cast<float>(a2 / a0);
  c.passthrough = false;
  return c;
}

struct Basis {
  double cos_w{1.0};
  double sin_w{0.0};
};

Basis basis(double sampleRateHz, double freqHz) noexcept {
  const double w0 = 2.0 * kPi * freqHz / sampleRateHz;
  return Basis{std::cos(w0), std::sin(w0)};
}

}  // namespace

BiquadCoeffs peaking_coeffs(double sampleRateHz, double freqHz, double gainDb,
                            double q) noexcept {
  if (!usable(sampleRateHz, freqHz, q) || std::abs(gainDb) < kGainEpsilonDb) return kPassthrough;
  const Basis b = basis(sampleRateHz, freqHz);
  const double a = std::pow(10.0, gainDb / 40.0);
  const double alpha = b.sin_w / (2.0 * q);
  return normalized(1.0 + alpha * a, -2.0 * b.cos_w, 1.0 - alpha * a, 1.0 + alpha / a,
                    -2.0 * b.cos_w, 1.0 - alpha / a);
}

BiquadCoeffs low_shelf_coeffs(double sampleRateHz, double freqHz, double gainDb,
                              double q) noexcept {
  if (!usable(sampleRateHz, freqHz, q) || std::abs(gainDb) < kGainEpsilonDb) return kPassthrough;
  const Basis b = basis(sampleRateHz, freqHz);
  const double a = std::pow(10.0, gainDb / 40.0);
  const double sqrt_a = std::sqrt(a);
  const double alpha = b.sin_w / 2.0 * std::sqrt(2.0);  // S = 1 的固定斜率
  const double two_sqrt_a_alpha = 2.0 * sqrt_a * alpha;
  return normalized(a * ((a + 1.0) - (a - 1.0) * b.cos_w + two_sqrt_a_alpha),
                    2.0 * a * ((a - 1.0) - (a + 1.0) * b.cos_w),
                    a * ((a + 1.0) - (a - 1.0) * b.cos_w - two_sqrt_a_alpha),
                    (a + 1.0) + (a - 1.0) * b.cos_w + two_sqrt_a_alpha,
                    -2.0 * ((a - 1.0) + (a + 1.0) * b.cos_w),
                    (a + 1.0) + (a - 1.0) * b.cos_w - two_sqrt_a_alpha);
}

BiquadCoeffs high_shelf_coeffs(double sampleRateHz, double freqHz, double gainDb,
                               double q) noexcept {
  if (!usable(sampleRateHz, freqHz, q) || std::abs(gainDb) < kGainEpsilonDb) return kPassthrough;
  const Basis b = basis(sampleRateHz, freqHz);
  const double a = std::pow(10.0, gainDb / 40.0);
  const double sqrt_a = std::sqrt(a);
  const double alpha = b.sin_w / 2.0 * std::sqrt(2.0);
  const double two_sqrt_a_alpha = 2.0 * sqrt_a * alpha;
  return normalized(a * ((a + 1.0) + (a - 1.0) * b.cos_w + two_sqrt_a_alpha),
                    -2.0 * a * ((a - 1.0) + (a + 1.0) * b.cos_w),
                    a * ((a + 1.0) + (a - 1.0) * b.cos_w - two_sqrt_a_alpha),
                    (a + 1.0) - (a - 1.0) * b.cos_w + two_sqrt_a_alpha,
                    2.0 * ((a - 1.0) - (a + 1.0) * b.cos_w),
                    (a + 1.0) - (a - 1.0) * b.cos_w - two_sqrt_a_alpha);
}

BiquadCoeffs low_pass_coeffs(double sampleRateHz, double freqHz, double q) noexcept {
  if (!usable(sampleRateHz, freqHz, q)) return kPassthrough;
  const Basis b = basis(sampleRateHz, freqHz);
  const double alpha = b.sin_w / (2.0 * q);
  return normalized((1.0 - b.cos_w) / 2.0, 1.0 - b.cos_w, (1.0 - b.cos_w) / 2.0, 1.0 + alpha,
                    -2.0 * b.cos_w, 1.0 - alpha);
}

BiquadCoeffs high_pass_coeffs(double sampleRateHz, double freqHz, double q) noexcept {
  if (!usable(sampleRateHz, freqHz, q)) return kPassthrough;
  const Basis b = basis(sampleRateHz, freqHz);
  const double alpha = b.sin_w / (2.0 * q);
  return normalized((1.0 + b.cos_w) / 2.0, -(1.0 + b.cos_w), (1.0 + b.cos_w) / 2.0, 1.0 + alpha,
                    -2.0 * b.cos_w, 1.0 - alpha);
}

}  // namespace folia::dsp
