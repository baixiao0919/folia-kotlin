#pragma once

// 交叉馈送模块（阶段 3）：把对侧声道经一阶低通后按强度混入本侧，
// 缓解耳机听感的"头中效应"。强度 0 时结构性旁路（逐位直通）。
// 只处理前两个声道；系数（低通 alpha）在 prepare 时按采样率算好，
// 强度用原子量在控制线程更新，音频线程只读。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_crossfeed();
void crossfeed_configure(Module&, const model::Prescription&);
bool crossfeed_neutral(const model::Prescription&);

}  // namespace folia::dsp
