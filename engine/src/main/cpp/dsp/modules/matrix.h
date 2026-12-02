#pragma once

// 声道矩阵：单声道（L+R 折半）、仅左、仅右、左右平衡。
// 全部标量参数经 SmoothedValue 平滑，切换模式不会咔哒。
// 中性：mono_mode == kStereo 且 balance == 0（结构性旁路）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_matrix();
void matrix_configure(Module&, const model::Prescription&);
bool matrix_neutral(const model::Prescription&);

}  // namespace folia::dsp
