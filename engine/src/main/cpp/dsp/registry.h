#pragma once

// DSP 模块注册表 —— 唯一真源（8E.3）。
// 这张表的顺序即信号链顺序；参数映射、结构性透明判定、后续 UI 条目与完整性测试
// 都从这里派生。新增模块只改 registry.cc 一行，不改引擎主代码。

#include <string_view>
#include <vector>

#include "dsp/module.h"

namespace folia::dsp {

const std::vector<ModuleSpec>& registry();
const ModuleSpec* find_spec(std::string_view id);

}  // namespace folia::dsp
