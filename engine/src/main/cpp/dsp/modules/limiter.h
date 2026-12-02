#pragma once

// 真峰限幅器：检测所有声道的瞬时峰值，超过阈值时用增益衰减把信号压回阈值以下。
// 带 attack/release 包络避免增益突变本身产生抽吸噪声；参数平滑交给 Chain 统一处理。
// 中性：limiter_enabled == false（结构性旁路，完全不碰 buffer）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_limiter();
void limiter_configure(Module&, const model::Prescription&);
bool limiter_neutral(const model::Prescription&);

}  // namespace folia::dsp
