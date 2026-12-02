#pragma once

// 参量均衡：kMaxPeqBands 段级联，逐段结构性旁路。
// 参数（系数）在控制线程算好，经三缓冲快照交接；音频线程只做固定次数的乘加，
// 因此「切采样率重算系数」与「拖滑块」都不会打断回调，也不需要清历史（8C.1）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_peq();
void peq_configure(Module&, const model::Prescription&);
bool peq_neutral(const model::Prescription&);

}  // namespace folia::dsp
