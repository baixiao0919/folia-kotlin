#pragma once

// 音调模块：低频 shelf + 高频 shelf 两级级联（阶段 3）。
// 频率/Q 固定（bass 200Hz、treble 4000Hz，S=1 斜率），配方只给增益 dB ——
// 这正是"简单层两个旋钮"的后端：不让 UI 暴露频率，避免用户调出病理曲线。
// 系数在控制线程算好经三缓冲交接，音频线程只做定次乘加（与 PEQ 同一并发范式）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_tone();
void tone_configure(Module&, const model::Prescription&);
bool tone_neutral(const model::Prescription&);

}  // namespace folia::dsp
