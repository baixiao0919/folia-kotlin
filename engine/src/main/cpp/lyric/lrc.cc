#include "lyric/lrc.h"

#include <algorithm>
#include <cctype>
#include <cstdlib>
#include <limits>

namespace folia::lyric {
namespace {

bool parse_timestamp(std::string_view token, std::int64_t& out_us) noexcept {
  // token 形如 "01:23.45" / "1:23" / "01:23.456"
  const std::size_t colon = token.find(':');
  if (colon == std::string_view::npos) return false;

  int minutes = 0;
  for (std::size_t i = 0; i < colon; ++i) {
    if (!std::isdigit(static_cast<unsigned char>(token[i]))) return false;
    minutes = minutes * 10 + (token[i] - '0');
  }

  const std::string_view rest = token.substr(colon + 1);
  const std::size_t dot = rest.find('.');
  const std::string_view seconds_text = dot == std::string_view::npos ? rest : rest.substr(0, dot);
  if (seconds_text.empty()) return false;

  int seconds = 0;
  for (char c : seconds_text) {
    if (!std::isdigit(static_cast<unsigned char>(c))) return false;
    seconds = seconds * 10 + (c - '0');
  }

  std::int64_t fraction_us = 0;
  if (dot != std::string_view::npos) {
    const std::string_view fraction = rest.substr(dot + 1);
    std::int64_t scale = 100'000;  // 毫秒 → 微秒；不足位数按十进制小数补齐
    for (char c : fraction) {
      if (!std::isdigit(static_cast<unsigned char>(c))) break;
      fraction_us += static_cast<std::int64_t>(c - '0') * scale;
      scale /= 10;
      if (scale == 0) break;
    }
  }

  out_us = (static_cast<std::int64_t>(minutes) * 60 + seconds) * 1'000'000 + fraction_us;
  return true;
}

std::string_view trim(std::string_view text) noexcept {
  while (!text.empty() && (text.front() == ' ' || text.front() == '\t')) text.remove_prefix(1);
  while (!text.empty() && (text.back() == ' ' || text.back() == '\t' || text.back() == '\r')) {
    text.remove_suffix(1);
  }
  return text;
}

}  // namespace

Document parse(std::string_view bytes) {
  Document document;
  if (bytes.size() >= 3 && static_cast<unsigned char>(bytes[0]) == 0xEF &&
      static_cast<unsigned char>(bytes[1]) == 0xBB && static_cast<unsigned char>(bytes[2]) == 0xBF) {
    bytes.remove_prefix(3);  // UTF-8 BOM
  }

  while (!bytes.empty()) {
    const std::size_t newline = bytes.find('\n');
    const std::string_view raw = newline == std::string_view::npos ? bytes : bytes.substr(0, newline);
    bytes = newline == std::string_view::npos ? std::string_view{} : bytes.substr(newline + 1);

    std::string_view line = trim(raw);
    if (line.empty()) continue;

    std::vector<std::int64_t> stamps;
    while (line.size() >= 2 && line.front() == '[') {
      const std::size_t close = line.find(']');
      if (close == std::string_view::npos) break;
      const std::string_view tag = line.substr(1, close - 1);

      if (tag.rfind("offset:", 0) == 0) {
        document.offset_us =
            static_cast<std::int64_t>(std::strtoll(std::string(tag.substr(7)).c_str(), nullptr, 10)) *
            1000;  // LRC 的 offset 单位是毫秒
        line = trim(line.substr(close + 1));
        continue;
      }

      std::int64_t stamp_us = 0;
      if (!parse_timestamp(tag, stamp_us)) break;  // [ti:]/[ar:] 等元信息：结束标签扫描
      stamps.push_back(stamp_us);
      line = trim(line.substr(close + 1));
    }

    if (stamps.empty()) continue;
    const std::string_view text = line;
    for (std::int64_t stamp : stamps) {
      document.lines.push_back(Line{stamp, std::string(text)});
    }
  }

  if (document.offset_us != 0) {
    for (Line& line : document.lines) line.start_us += document.offset_us;
  }
  std::sort(document.lines.begin(), document.lines.end(),
            [](const Line& a, const Line& b) { return a.start_us < b.start_us; });
  return document;
}

int index_at(const Document& document, std::int64_t pos_us, int hint) noexcept {
  const int size = static_cast<int>(document.lines.size());
  if (size == 0 || pos_us < document.lines.front().start_us) return -1;

  // 顺播时 hint 通常就在附近，先做 O(1) 试探，退化时再二分
  if (hint >= 0 && hint < size) {
    const std::int64_t start = document.lines[hint].start_us;
    const std::int64_t next = hint + 1 < size ? document.lines[hint + 1].start_us
                                          : std::numeric_limits<std::int64_t>::max();
    if (pos_us >= start && pos_us < next) return hint;
  }

  int low = 0;
  int high = size - 1;
  int found = -1;
  while (low <= high) {
    const int mid = low + (high - low) / 2;
    if (document.lines[mid].start_us <= pos_us) {
      found = mid;
      low = mid + 1;
    } else {
      high = mid - 1;
    }
  }
  return found;
}

}  // namespace folia::lyric
