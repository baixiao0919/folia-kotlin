#pragma once

// Oboe 输出（仅 Android）。引擎其余部分完全不知道 Oboe 的存在。
// 只做三件事：把交错缓冲拆成 planar 交给引擎、再拼回交错、转发硬件时间戳。

#include <cstdint>
#include <memory>
#include <vector>

#include "sink/audio_sink.h"

namespace folia::sink {

std::unique_ptr<AudioSink> make_oboe_sink();

}  // namespace folia::sink
