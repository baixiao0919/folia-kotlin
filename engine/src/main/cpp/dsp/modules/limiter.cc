#include "dsp/modules/limiter.h"

#include <algorithm>
#include <cmath>

namespace folia::dsp {
namespace {

// 包络时间常数：attack 快（抓住瞬态峰值），release 慢（避免抽吸感）。
// 用一阶 IIR 的系数 alpha = 1 - exp(-1 / (tau * sr))。
constexpr double kAttackSeconds = 0.001;    // 1 ms
constexpr double kReleaseSeconds = 0.120;   // 120 ms

inline float db_to_linear(float db) noexcept { return std::pow(10.0f, db / 20.0f); }

class LimiterModule final : public Module {
 public:
  void prepare(double sampleRateHz, int) override {
    const double sr = sampleRateHz > 0.0 ? sampleRateHz : 48000.0;
    attack_alpha_ = 1.0 - std::exp(-1.0 / (kAttackSeconds * sr));
    release_alpha_ = 1.0 - std::exp(-1.0 / (kReleaseSeconds * sr));
    reset();
  }

  // 包络初值必须是 1.0（不衰减）。若为 0，启动瞬间会把信号整个压掉，
  // 要等 attack 慢慢爬上来——表现为"开头一小段几乎无声"。
  void reset() noexcept override { envelope_ = 1.0f; }

  int latency_samples() const noexcept override { return 0; }

  // 控制线程：阈值以线性增益形式缓存到原子，音频线程读它。
  void set_threshold(float threshold_db) noexcept {
    const float threshold = db_to_linear(threshold_db);
    threshold_.store(threshold > 0.0f ? threshold : 1.0f, std::memory_order_release);
  }

  void process(const Block& block) noexcept override {
    if (block.channel_count <= 0 || block.frames <= 0) return;
    const float threshold = threshold_.load(std::memory_order_acquire);
    float envelope = envelope_;

    for (int i = 0; i < block.frames; ++i) {
      // 1) 求本帧所有声道的峰值幅度
      float peak = 0.0f;
      for (int ch = 0; ch < block.channel_count; ++ch) {
        const float sample = block.channels[ch][i];
        const float magnitude = std::abs(sample);
        if (magnitude > peak) peak = magnitude;
      }

      // 2) 需要的衰减目标：peak 超过阈值时压到阈值，否则 1.0（不衰减）
      const float desired = peak > threshold ? threshold / peak : 1.0f;

      // 3) 包络跟随：比目标更"紧"时快速收紧（attack），否则缓慢释放（release）
      const float alpha = desired < envelope
                              ? static_cast<float>(attack_alpha_)
                              : static_cast<float>(release_alpha_);
      envelope += alpha * (desired - envelope);
      if (!std::isfinite(envelope)) envelope = desired;

      // 4) 应用增益到所有声道（含 NaN/发散保护）
      const float gain = envelope;
      for (int ch = 0; ch < block.channel_count; ++ch) {
        float& sample = block.channels[ch][i];
        const float out = sample * gain;
        sample = std::isfinite(out) ? out : 0.0f;
      }
    }
    envelope_ = envelope;
  }

 private:
  std::atomic<float> threshold_{db_to_linear(-1.0f)};
  float envelope_{1.0f};       // 当前增益衰减包络（0..1），1 = 不衰减
  double attack_alpha_{0.0};
  double release_alpha_{0.0};
};

}  // namespace

std::unique_ptr<Module> make_limiter() { return std::make_unique<LimiterModule>(); }

void limiter_configure(Module& module, const model::Prescription& p) {
  static_cast<LimiterModule&>(module).set_threshold(p.limiter_threshold_db);
}

bool limiter_neutral(const model::Prescription& p) { return !p.limiter_enabled; }

}  // namespace folia::dsp
