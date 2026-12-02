#pragma once

// TPDF 抖动：在链尾（量化前）注入极小幅度的三角分布噪声，打散 PCM16 量化的谐波失真。
// 必须是链最后一节——后面若有增益/滤波会把噪声放大，失去意义。
// 中性：dither_enabled == false（结构性旁路）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_dither();
void dither_configure(Module&, const model::Prescription&);
bool dither_neutral(const model::Prescription&);

}  // namespace folia::dsp
