#pragma once

// 引擎诊断日志：一条链路一个 TAG，Android 走 logcat，桌面走 stderr。
//
// 为什么自己做一层而不是直接用 __android_log_print：
//   1) 手机上没有 adb 时也要能取证 —— 同时写进内存环形缓冲，App 内一键导出；
//   2) 音频回调里打日志是禁忌 —— 这里提供限流宏，前 N 次必打、之后每 M 次一条；
//   3) Host 单测与 Android 共用同一份打点代码，不用 #if 满天飞。
//
// 纪律：日志只在"状态变化"和"限流采样点"出现，绝不在每帧路径上无脑打。
// 目标是一次播放产生几十条、而不是几十万条。

#include <cstdarg>
#include <cstddef>

namespace folia::diag {

enum class Level : int {
  kOff = 0,
  kError = 1,
  kWarn = 2,
  kInfo = 3,
  kDebug = 4,
};

void set_level(Level level) noexcept;
Level level() noexcept;
bool enabled(Level level) noexcept;

// printf 风格。超出 160 字节会被截断（诊断信息不追求完整长句）。
void write(Level level, const char* format, ...) noexcept;

// 把最近日志按时间顺序写进 out（含结尾 0）。返回写入字节数，不含结尾 0。
std::size_t dump(char* out, std::size_t capacity) noexcept;

}  // namespace folia::diag

#define FLOG_E(...) ::folia::diag::write(::folia::diag::Level::kError, __VA_ARGS__)
#define FLOG_W(...) ::folia::diag::write(::folia::diag::Level::kWarn, __VA_ARGS__)
#define FLOG_I(...) ::folia::diag::write(::folia::diag::Level::kInfo, __VA_ARGS__)
#define FLOG_D(...) ::folia::diag::write(::folia::diag::Level::kDebug, __VA_ARGS__)

// 限流采样：counter 是调用方自己的计数器；前 first 次全打，之后每 every 次一条。
// 典型用法：音频回调前 3 次必打（确认它真的在跑），之后每 500 帧块一条。
#define FLOG_SAMPLE(counter, first, every, ...)                                  \
  do {                                                                           \
    const auto _folia_n = (counter)++;                                            \
    if (_folia_n < static_cast<decltype(_folia_n)>(first) ||                      \
        (_folia_n % static_cast<decltype(_folia_n)>(every)) == 0) {               \
      ::folia::diag::write(::folia::diag::Level::kDebug, __VA_ARGS__);            \
    }                                                                            \
  } while (false)
