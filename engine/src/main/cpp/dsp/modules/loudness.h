#pragma once

// 响度补偿：小音量下 human hearing 对高低频不敏感，用低频/高频 shelf 提升补偿。
// 强度 0..1 映射到两个 shelf 的增益；0 为中性（结构性旁路）。
// 系数在控制线程算好经三缓冲交接；强度变化经 Chain 的平滑包络渐进，无咔哒。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_loudness();
void loudness_configure(Module&, const model::Prescription&);
bool loudness_neutral(const model::Prescription&);

}  // namespace folia::dsp
