#include "dsp/modules/dither.h"

#include <cstdint>

namespace folia::dsp {
namespace {

// 16-bit PCM 的 1 LSB。TPDF（triangular probability density）由两个独立均匀
// 随机数相减得到三角分布，幅度 ±1 LSB，均值 0，不抬高整体电平。
constexpr float kLsb16 = 1.0f / 32768.0f;

// xorshift32：音频线程无分配、无锁、确定的伪随机源。
class DitherModule final : public Module {
 public:
  void prepare(double, int) override { reset(); }
  void reset() noexcept override { state_ = 0x9E3779B9u; }
  int latency_samples() const noexcept override { return 0; }

  void process(const Block& block) noexcept override {
    std::uint32_t state = state_;
    for (int ch = 0; ch < block.channel_count; ++ch) {
      float* data = block.channels[ch];
      for (int i = 0; i < block.frames; ++i) {
        // 两个独立的均匀样本之差 → 三角分布
        state = next(state);
        const float a = static_cast<float>(static_cast<std::int32_t>(state >> 8)) / 8388608.0f;
        state = next(state);
        const float b = static_cast<float>(static_cast<std::int32_t>(state >> 8)) / 8388608.0f;
        data[i] += (a - b) * kLsb16;
      }
    }
    state_ = state;
  }

 private:
  static std::uint32_t next(std::uint32_t x) noexcept {
    x ^= x << 13;
    x ^= x >> 17;
    x ^= x << 5;
    return x;
  }

  std::uint32_t state_{0x9E3779B9u};
};

}  // namespace

std::unique_ptr<Module> make_dither() { return std::make_unique<DitherModule>(); }

void dither_configure(Module&, const model::Prescription&) {
  // 无参数：开关由 is_neutral 控制，模块本身只管加噪声。
}

bool dither_neutral(const model::Prescription& p) { return !p.dither_enabled; }

}  // namespace folia::dsp
