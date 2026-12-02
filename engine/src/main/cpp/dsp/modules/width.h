#pragma once

// 立体声宽度：M/S 域的一次线性变换，1.0 = 中性。
// 放在独立模块里，是为了让"宽度"这一个旋钮在简单层/高级层共用同一条计算路径——
// 高级层的 mid/side 增益不过是同一条路径上的另一种参数写法（7.1 的窄视图/宽视图）。

#include "dsp/module.h"

namespace folia::dsp {

std::unique_ptr<Module> make_width();
void width_configure(Module&, const model::Prescription&);
bool width_neutral(const model::Prescription&);

}  // namespace folia::dsp
