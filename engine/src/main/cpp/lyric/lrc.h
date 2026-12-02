#pragma once

// LRC 解析（阶段 0 的"歌词不漂移"前置条件之一）。
// 只在控制线程解析一次，产物是不可变的时间轴；音频/渲染线程只做二分查找。

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace folia::lyric {

struct Line {
  std::int64_t start_us{0};
  std::string text;
};

struct Document {
  std::vector<Line> lines;   // 按 start_us 升序
  std::int64_t offset_us{0};

  bool empty() const noexcept { return lines.empty(); }
};

// 容错解析：不认识的行直接跳过，不抛异常、不中断（用户歌单里什么格式都有）。
Document parse(std::string_view bytes);

// 在 pos_us 时刻应显示的行；早于第一行返回 -1。
int index_at(const Document& document, std::int64_t pos_us, int hint = -1) noexcept;

}  // namespace folia::lyric
