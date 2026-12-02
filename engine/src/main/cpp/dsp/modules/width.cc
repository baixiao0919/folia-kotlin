#include "dsp/modules/width.h"

#include <cmath>

namespace folia::dsp {
namespace {

constexpr float kNeutralEpsilon = 1e-4f;

class WidthModule final : public Module {
 public:
  void prepare(double, int) override {}
  void reset() noexcept override {}
  int latency_samples() const noexcept override { return 0; }

  void set_width(float width) noexcept { width_.store(width, std::memory_order_release); }

  void process(const Block& block) noexcept override {
    const float width = width_.load(std::memory_order_acquire);
    if (width == 1.0f || block.channel_count < 2) return;

    float* left = block.channels[0];
    float* right = block.channels[1];
    for (int i = 0; i < block.frames; ++i) {
      const float mid = (left[i] + right[i]) * 0.5f;
      const float side = (left[i] - right[i]) * 0.5f;
      left[i] = mid + side * width;
      right[i] = mid - side * width;
    }
  }

 private:
  std::atomic<float> width_{1.0f};
};

}  // namespace

std::unique_ptr<Module> make_width() { return std::make_unique<WidthModule>(); }

void width_configure(Module& module, const model::Prescription& p) {
  static_cast<WidthModule&>(module).set_width(p.width);
}

bool width_neutral(const model::Prescription& p) {
  return std::abs(p.width - 1.0f) < kNeutralEpsilon;
}

}  // namespace folia::dsp
