#include "dsp/registry.h"

#include "dsp/modules/crossfeed.h"
#include "dsp/modules/dither.h"
#include "dsp/modules/gain.h"
#include "dsp/modules/limiter.h"
#include "dsp/modules/loudness.h"
#include "dsp/modules/matrix.h"
#include "dsp/modules/peq.h"
#include "dsp/modules/tone.h"
#include "dsp/modules/width.h"

namespace folia::dsp {

// 信号链顺序（报告 §8.3）：
//   RG → preamp → FIR → PEQ → Crossfeed → 空间(width) → 音调(tone) → 响度 → 矩阵 → 限幅 → 抖动
// 每一节都遵循同一注册范式：create / configure / is_neutral 三件事外置在 spec 里，
// 模块本身不知道邻居、不知道 sink、不知道 UI。新增一节 = 加一个 .cc + 这里加一行。
// dither 固定在最后一节（紧贴量化）：后面的模块会放大注入的噪声，故它必须是链尾。
const std::vector<ModuleSpec>& registry() {
  static const std::vector<ModuleSpec> kSpecs = {
      {"rg", make_gain, gain_configure_replay_gain, gain_neutral_replay_gain},
      {"preamp", make_gain, gain_configure_preamp, gain_neutral_preamp},
      // [ ] FIR 卷积（固有延迟，预留插入点）
      {"peq", make_peq, peq_configure, peq_neutral},
      {"crossfeed", make_crossfeed, crossfeed_configure, crossfeed_neutral},
      {"width", make_width, width_configure, width_neutral},
      {"tone", make_tone, tone_configure, tone_neutral},
      // 阶段 4 收口新增的调音链缺口（报告 §9A.3）
      {"loudness", make_loudness, loudness_configure, loudness_neutral},
      {"matrix", make_matrix, matrix_configure, matrix_neutral},
      {"limiter", make_limiter, limiter_configure, limiter_neutral},
      {"dither", make_dither, dither_configure, dither_neutral},  // 必须是链尾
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
