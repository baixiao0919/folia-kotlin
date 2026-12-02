#include "dsp/modules/width.h"

#include <cmath>

#include "rt/smoothed_value.h"

namespace folia::dsp {
namespace {

constexpr float kNeutralEpsilon = 1e-4f;

class WidthModule final : public Module {
 public:
  void prepare(double, int) override {}
  void reset() noexcept override {}
  int latency_samples() const noexcept override { return 0; }

  void set_width(float width) noexcept { width_.set_target(width); }

  bool settled() const noexcept override { return width_.settled(); }
  void settle() noexcept override { width_.settle_immediate(); }

  void process(const Block& block) noexcept override {
    if (block.channel_count < 2) return;

    float* left = block.channels[0];
    float* right = block.channels[1];
    if (width_.settled()) {
      const float width = width_.value();
      if (width == 1.0f) return;  // M/S 在 width=1 时逐位等价直通
      for (int i = 0; i < block.frames; ++i) {
        const float mid = (left[i] + right[i]) * 0.5f;
        const float side = (left[i] - right[i]) * 0.5f;
        left[i] = mid + side * width;
        right[i] = mid - side * width;
      }
    } else {
      for (int i = 0; i < block.frames; ++i) {
        const float mid = (left[i] + right[i]) * 0.5f;
        const float side = (left[i] - right[i]) * 0.5f;
        const float width = width_.advance();
        left[i] = mid + side * width;
        right[i] = mid - side * width;
      }
    }
  }

 private:
  rt::SmoothedValue width_{1.0f};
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
