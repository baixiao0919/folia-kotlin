#include "dsp/modules/loudness.h"

#include <array>

#include "dsp/biquad.h"
#include "rt/smoothed_value.h"
#include "rt/triple_buffer.h"

namespace folia::dsp {
namespace {

constexpr int kMaxChannels = 2;
constexpr double kBassFreqHz = 120.0;
constexpr double kTrebleFreqHz = 8000.0;
constexpr double kShelfQ = 0.707;
// amount=1 时的提升量（dB）；典型响度曲线在小音量下约 +6~+10 dB 两端。
constexpr float kBassBoostDb = 8.0f;
constexpr float kTrebleBoostDb = 6.0f;

struct LoudnessBank {
  BiquadCoeffs bass{};
  BiquadCoeffs treble{};
  bool any_active{false};
};

class LoudnessModule final : public Module {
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

  bool settled() const noexcept override { return amount_.settled(); }
  void settle() noexcept override { amount_.settle_immediate(); }

  // 控制线程
  void set_amount(float amount) {
    amount_.set_target(amount);
    republish();
  }

  void process(const Block& block) noexcept override {
    LoudnessBank next;
    if (pending_.read(next)) active_ = next;
    if (!active_.any_active) return;

    const int channels = block.channel_count < kMaxChannels ? block.channel_count : kMaxChannels;
    const bool smooth = !amount_.settled();
    for (int ch = 0; ch < channels; ++ch) {
      float* data = block.channels[ch];
      BiquadState& bass_state = states_[ch][0];
      BiquadState& treble_state = states_[ch][1];
      for (int i = 0; i < block.frames; ++i) {
        const float dry = data[i];
        // 满强度系数的完整处理链；state 用 dry 更新，保证滤波器历史连续。
        float wet = dry;
        if (!active_.bass.passthrough) wet = process_sample(active_.bass, bass_state, wet);
        if (!active_.treble.passthrough) wet = process_sample(active_.treble, treble_state, wet);
        // 干湿插值：amount 决定实际补偿强度，渐变时也复用同一公式。
        const float amount = smooth ? amount_.advance() : amount_.value();
        data[i] = dry + (wet - dry) * amount;
      }
    }
  }

 private:
  void republish() {
    // 系数恒定按满强度算（与平滑器当前值无关），渐变完全由 process 里的 amount 插值控制。
    // 这样 Chain::settle() 把平滑器对齐后无需重算系数，首次激活立即生效。
    LoudnessBank bank;
    bank.bass = low_shelf_coeffs(sr_, kBassFreqHz, kBassBoostDb, kShelfQ);
    bank.treble = high_shelf_coeffs(sr_, kTrebleFreqHz, kTrebleBoostDb, kShelfQ);
    bank.any_active = !bank.bass.passthrough || !bank.treble.passthrough;
    pending_.publish(bank);
  }

  rt::TripleBuffer<LoudnessBank> pending_;
  rt::SmoothedValue amount_{0.0f};
  LoudnessBank active_{};
  std::array<std::array<BiquadState, 2>, kMaxChannels> states_{};
  double sr_{48000.0};
};

}  // namespace

std::unique_ptr<Module> make_loudness() { return std::make_unique<LoudnessModule>(); }

void loudness_configure(Module& module, const model::Prescription& p) {
  static_cast<LoudnessModule&>(module).set_amount(p.loudness_amount);
}

bool loudness_neutral(const model::Prescription& p) { return p.loudness_amount <= 0.0f; }

}  // namespace folia::dsp
