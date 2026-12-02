#pragma once

// 增益模块：同一份实现服务两个链上位置（ReplayGain / preamp）。
// 刻意不做成"一个模块带一堆模式"——位置差异由 registry 里的两条 spec 表达，
// 模块本身只知道"乘一个线性增益"。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_gain();

// registry 用的适配器（放在本文件，参数映射与模块同生共死）
void gain_configure_replay_gain(Module&, const model::Prescription&);
bool gain_neutral_replay_gain(const model::Prescription&);
void gain_configure_preamp(Module&, const model::Prescription&);
bool gain_neutral_preamp(const model::Prescription&);

}  // namespace folia::dsp
