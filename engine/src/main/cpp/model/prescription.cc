#include "model/prescription.h"

#include <algorithm>
#include <cmath>

namespace folia::model {
namespace {

float clamp_finite(float value, float low, float high, float fallback) noexcept {
  if (!std::isfinite(value)) return fallback;
  return std::clamp(value, low, high);
}

}  // namespace

Prescription sanitized(const Prescription& in) noexcept {
  Prescription out = in;

  out.replay_gain_db = clamp_finite(out.replay_gain_db, -30.0f, 30.0f, 0.0f);
  out.preamp_db = clamp_finite(out.preamp_db, -24.0f, 12.0f, 0.0f);
  out.width = clamp_finite(out.width, 0.0f, 2.0f, 1.0f);
  out.bass_db = clamp_finite(out.bass_db, -12.0f, 12.0f, 0.0f);
  out.treble_db = clamp_finite(out.treble_db, -12.0f, 12.0f, 0.0f);
  out.crossfeed = clamp_finite(out.crossfeed, 0.0f, 1.0f, 0.0f);

  // 限幅 / 响度 / 声道矩阵 / 抖动
  out.limiter_threshold_db = clamp_finite(out.limiter_threshold_db, -12.0f, 0.0f, -1.0f);
  out.loudness_amount = clamp_finite(out.loudness_amount, 0.0f, 1.0f, 0.0f);
  out.balance = clamp_finite(out.balance, -1.0f, 1.0f, 0.0f);
  if (static_cast<std::uint8_t>(out.mono_mode) > static_cast<std::uint8_t>(MonoMode::kRight)) {
    out.mono_mode = MonoMode::kStereo;
  }

  if (out.peq_count > kMaxPeqBands) out.peq_count = kMaxPeqBands;
  for (int i = 0; i < out.peq_count; ++i) {
    PeqBand& band = out.peq[i];
    band.freq_hz = clamp_finite(band.freq_hz, 20.0f, 20000.0f, 1000.0f);
    band.gain_db = clamp_finite(band.gain_db, -24.0f, 24.0f, 0.0f);
    band.q = clamp_finite(band.q, 0.1f, 18.0f, 0.707f);
  }
  for (int i = out.peq_count; i < kMaxPeqBands; ++i) out.peq[i] = PeqBand{};

  return out;
}

}  // namespace folia::model
