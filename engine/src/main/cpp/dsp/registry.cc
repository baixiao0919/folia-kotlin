#include "dsp/registry.h"

#include "dsp/modules/crossfeed.h"
#include "dsp/modules/gain.h"
#include "dsp/modules/peq.h"
#include "dsp/modules/tone.h"
#include "dsp/modules/width.h"

namespace folia::dsp {

// 信号链顺序（8.3）：源分析 → RG → preamp → FIR → PEQ → Crossfeed → 空间 → 音调 → 响度 …
// 阶段 1 落地的四节用 [x] 标出；其余节按同一方式插入对应位置即可。
const std::vector<ModuleSpec>& registry() {
  static const std::vector<ModuleSpec> kSpecs = {
      // [x] ReplayGain
      {"rg", make_gain, gain_configure_replay_gain, gain_neutral_replay_gain},
      // [x] 前级增益
      {"preamp", make_gain, gain_configure_preamp, gain_neutral_preamp},
      // [ ] FIR 卷积（固有延迟，插入此处）
      // [x] PEQ
      {"peq", make_peq, peq_configure, peq_neutral},
      // [x] Crossfeed（阶段 3）
      {"crossfeed", make_crossfeed, crossfeed_configure, crossfeed_neutral},
      // [x] 空间：宽度（更完整的空间处理后续并入同一节）
      {"width", make_width, width_configure, width_neutral},
      // [x] 音调：低频/高频 shelf（阶段 3）
      {"tone", make_tone, tone_configure, tone_neutral},
      // [ ] 响度 / 矩阵 / 限幅 / dither
  };
  return kSpecs;
}

const ModuleSpec* find_spec(std::string_view id) {
  for (const ModuleSpec& spec : registry()) {
    if (id == spec.id) return &spec;
  }
  return nullptr;
}

}  // namespace folia::dsp
