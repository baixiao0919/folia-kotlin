#include "dsp/modules/tone.h"

#include <array>
#include <cmath>

#include "dsp/biquad.h"
#include "rt/triple_buffer.h"

namespace folia::dsp {
namespace {

constexpr int kMaxChannels = 2;
constexpr double kBassFreqHz = 200.0;
constexpr double kTrebleFreqHz = 4000.0;
constexpr double kShelfQ = 0.707;  // shelf 的斜率由算法固定为 S=1，Q 仅作 usable() 守卫

struct ToneBank {
  BiquadCoeffs bass{};
  BiquadCoeffs treble{};
  bool any_active{false};
};

class ToneModule final : public Module {
 public:
  void prepare(double sampleRateHz, int) override {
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
  void set_gains(float bass_db, float treble_db) {
    bass_db_ = bass_db;
    treble_db_ = treble_db;
    republish();
  }

  void process(const Block& block) noexcept override {
    ToneBank next;
    if (pending_.read(next)) active_ = next;  // 每块至多一次快照交换
    if (!active_.any_active) return;

    const int channels = block.channel_count < kMaxChannels ? block.channel_count : kMaxChannels;
    for (int ch = 0; ch < channels; ++ch) {
      float* data = block.channels[ch];
      for (int i = 0; i < block.frames; ++i) {
        float sample = data[i];
        if (!active_.bass.passthrough) sample = process_sample(active_.bass, states_[ch][0], sample);
        if (!active_.treble.passthrough) {
          sample = process_sample(active_.treble, states_[ch][1], sample);
        }
        data[i] = sample;
      }
    }
  }

 private:
  void republish() {
    ToneBank bank;
    bank.bass = low_shelf_coeffs(sr_, kBassFreqHz, bass_db_, kShelfQ);
    bank.treble = high_shelf_coeffs(sr_, kTrebleFreqHz, treble_db_, kShelfQ);
    bank.any_active = !bank.bass.passthrough || !bank.treble.passthrough;
    pending_.publish(bank);
  }

  rt::TripleBuffer<ToneBank> pending_;
  ToneBank active_{};
  std::array<std::array<BiquadState, 2>, kMaxChannels> states_{};
  float bass_db_{0.0f};
  float treble_db_{0.0f};
  double sr_{48000.0};
};

}  // namespace

std::unique_ptr<Module> make_tone() { return std::make_unique<ToneModule>(); }

void tone_configure(Module& module, const model::Prescription& p) {
  static_cast<ToneModule&>(module).set_gains(p.bass_db, p.treble_db);
}

bool tone_neutral(const model::Prescription& p) {
  return std::abs(p.bass_db) < kGainEpsilonDb && std::abs(p.treble_db) < kGainEpsilonDb;
}

}  // namespace folia::dsp
