#include <string>

#include "harness.h"
#include "lyric/lrc.h"

TEST(lrc_parses_timestamps_and_text) {
  const auto document = folia::lyric::parse(
      "[ti:测试]\n"
      "[00:01.50]第一行\n"
      "[00:03.25][00:10.00]重复行\n"
      "[00:04]无小数\n"
      "噪声行不该出现\n");

  CHECK_EQ(document.lines.size(), std::size_t{4});
  CHECK_EQ(document.lines[0].start_us, std::int64_t{1'500'000});
  CHECK_EQ(document.lines[0].text, std::string("第一行"));
  CHECK_EQ(document.lines[1].start_us, std::int64_t{3'250'000});
  CHECK_EQ(document.lines[1].text, std::string("重复行"));
  CHECK_EQ(document.lines[2].start_us, std::int64_t{4'000'000});
  CHECK_EQ(document.lines[3].start_us, std::int64_t{10'000'000});
}

TEST(lrc_applies_offset_and_sorts) {
  const auto document = folia::lyric::parse(
      "[offset:-500]\n"
      "[00:02.00]后\n"
      "[00:01.00]前\n");
  CHECK_EQ(document.offset_us, std::int64_t{-500'000});
  CHECK_EQ(document.lines[0].text, std::string("前"));
  CHECK_EQ(document.lines[0].start_us, std::int64_t{500'000});
  CHECK_EQ(document.lines[1].start_us, std::int64_t{1'500'000});
}

TEST(lrc_index_at_with_hint) {
  auto document = folia::lyric::parse("[00:00.00]a\n[00:05.00]b\n[00:09.00]c\n");
  CHECK_EQ(folia::lyric::index_at(document, -1000), -1);
  CHECK_EQ(folia::lyric::index_at(document, 0), 0);
  CHECK_EQ(folia::lyric::index_at(document, 4'999'999, 0), 0);
  CHECK_EQ(folia::lyric::index_at(document, 5'000'000, 0), 1);
  CHECK_EQ(folia::lyric::index_at(document, 60'000'000, 1), 2);
}

TEST(lrc_tolerates_garbage) {
  CHECK(folia::lyric::parse("").empty());
  CHECK(folia::lyric::parse("不是歌词").empty());
  CHECK(folia::lyric::parse("[99:99.99]越界但可解析\n").lines.size() == 1);
  CHECK(folia::lyric::parse("[00:61]秒数越界仍解析\n").lines.size() == 1);
}
