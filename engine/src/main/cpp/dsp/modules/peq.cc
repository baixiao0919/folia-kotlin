#include "dsp/modules/peq.h"

#include <array>
#include <cmath>

#include "dsp/biquad.h"
#include "rt/triple_buffer.h"

namespace folia::dsp {
namespace {

constexpr int kMaxChannels = 2;  // 立体声；多声道在 prepare 时收敛

struct Bank {
  int count{0};                                     // 段数（含旁路段，索引与配方一一对应）
  bool any_active{false};
  BiquadCoeffs coeffs[model::kMaxPeqBands]{};
};

BiquadCoeffs coeffs_for(const model::PeqBand& band, double sampleRateHz) noexcept {
  if (!band.enabled) return kPassthrough;
  switch (band.type) {
    case model::FilterType::kPeak:
      return peaking_coeffs(sampleRateHz, band.freq_hz, band.gain_db, band.q);
    case model::FilterType::kLowShelf:
      return low_shelf_coeffs(sampleRateHz, band.freq_hz, band.gain_db, band.q);
    case model::FilterType::kHighShelf:
      return high_shelf_coeffs(sampleRateHz, band.freq_hz, band.gain_db, band.q);
    case model::FilterType::kLowPass:
      return low_pass_coeffs(sampleRateHz, band.freq_hz, band.q);
    case model::FilterType::kHighPass:
      return high_pass_coeffs(sampleRateHz, band.freq_hz, band.q);
  }
  return kPassthrough;
}

class PeqModule final : public Module {
 public:
  void prepare(double sampleRateHz, int channels) override {
    (void)channels;
    sr_ = sampleRateHz;
    reset();
    republish();
  }

  void reset() noexcept override {
    for (auto& per_channel : states_) {
      for (auto& state : per_channel) state = BiquadState{};
    }
  }

  int latency_samples() const noexcept override { return 0; }

  // 控制线程
  void set_bands(const model::PeqBand* bands, int count) {
    band_count_ = count < model::kMaxPeqBands ? count : model::kMaxPeqBands;
    for (int i = 0; i < band_count_; ++i) bands_[i] = bands[i];
    republish();
  }

  void process(const Block& block) noexcept override {
    Bank next;
    if (pending_.read(next)) active_ = next;  // 每块至多一次快照交换
    if (!active_.any_active) return;

    const int channels = block.channel_count < kMaxChannels ? block.channel_count : kMaxChannels;
    for (int band = 0; band < active_.count; ++band) {
      const BiquadCoeffs coeffs = active_.coeffs[band];
      if (coeffs.passthrough) continue;
      for (int ch = 0; ch < channels; ++ch) {
        float* data = block.channels[ch];
        BiquadState& state = states_[ch][band];
        for (int i = 0; i < block.frames; ++i) data[i] = process_sample(coeffs, state, data[i]);
      }
    }
  }

 private:
  void republish() {
    Bank bank;
    bank.count = band_count_;
    for (int i = 0; i < band_count_; ++i) {
      bank.coeffs[i] = coeffs_for(bands_[i], sr_);
      bank.any_active = bank.any_active || !bank.coeffs[i].passthrough;
    }
    pending_.publish(bank);
  }

  rt::TripleBuffer<Bank> pending_;
  Bank active_{};
  std::array<std::array<BiquadState, model::kMaxPeqBands>, kMaxChannels> states_{};
  model::PeqBand bands_[model::kMaxPeqBands]{};
  int band_count_{0};
  double sr_{48000.0};
};

}  // namespace

std::unique_ptr<Module> make_peq() { return std::make_unique<PeqModule>(); }

void peq_configure(Module& module, const model::Prescription& p) {
  static_cast<PeqModule&>(module).set_bands(p.peq, p.peq_count);
}

bool peq_neutral(const model::Prescription& p) {
  for (int i = 0; i < p.peq_count; ++i) {
    const model::PeqBand& band = p.peq[i];
    if (!band.enabled) continue;
    // 高通/低通即使增益为 0 也在改变频响，不能判为中性
    if (band.type == model::FilterType::kLowPass || band.type == model::FilterType::kHighPass) {
      return false;
    }
    if (std::abs(band.gain_db) >= kGainEpsilonDb) return false;
  }
  return true;
}

}  // namespace folia::dsp
