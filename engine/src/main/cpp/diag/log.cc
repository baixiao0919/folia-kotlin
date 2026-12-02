#include "diag/log.h"

#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <mutex>

#if defined(__ANDROID__)
#include <android/log.h>
#endif

namespace folia::diag {
namespace {

constexpr const char* kTag = "FoliaEngine";
constexpr int kSlotCount = 192;  // 192 条 ≈ 一次播放从装载到出声的全过程
constexpr int kSlotSize = 192;

std::atomic<int> g_level{static_cast<int>(Level::kDebug)};
std::atomic<std::int64_t> g_origin_ns{-1};

std::mutex g_mutex;
char g_slots[kSlotCount][kSlotSize] = {};
int g_write = 0;  // 下一个写入槽位
int g_count = 0;  // 已写入条数（饱和于 kSlotCount）

std::int64_t now_ns() noexcept {
  return std::chrono::duration_cast<std::chrono::nanoseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

// 相对首次日志的秒数：看时序比看绝对时间有用得多
double seconds_since_origin() noexcept {
  const std::int64_t now = now_ns();
  std::int64_t origin = g_origin_ns.load(std::memory_order_acquire);
  if (origin < 0) {
    g_origin_ns.compare_exchange_strong(origin, now, std::memory_order_acq_rel);
    origin = g_origin_ns.load(std::memory_order_acquire);
    if (origin < 0) origin = now;
  }
  return static_cast<double>(now - origin) / 1'000'000'000.0;
}

char level_char(Level level) noexcept {
  switch (level) {
    case Level::kError:
      return 'E';
    case Level::kWarn:
      return 'W';
    case Level::kInfo:
      return 'I';
    case Level::kDebug:
      return 'D';
    case Level::kOff:
    default:
      return '?';
  }
}

void to_platform(Level level, const char* line) noexcept {
#if defined(__ANDROID__)
  int priority = ANDROID_LOG_INFO;
  switch (level) {
    case Level::kError:
      priority = ANDROID_LOG_ERROR;
      break;
    case Level::kWarn:
      priority = ANDROID_LOG_WARN;
      break;
    case Level::kInfo:
      priority = ANDROID_LOG_INFO;
      break;
    case Level::kDebug:
    default:
      priority = ANDROID_LOG_DEBUG;
      break;
  }
  __android_log_write(priority, kTag, line);
#else
  (void)level;  // 桌面端不区分优先级，前缀里已经带了等级字符
  std::fprintf(stderr, "[%s] %s\n", kTag, line);
#endif
}

}  // namespace

void set_level(Level level) noexcept { g_level.store(static_cast<int>(level), std::memory_order_release); }

Level level() noexcept { return static_cast<Level>(g_level.load(std::memory_order_acquire)); }

bool enabled(Level level) noexcept {
  return static_cast<int>(level) <= g_level.load(std::memory_order_acquire);
}

void write(Level level, const char* format, ...) noexcept {
  if (format == nullptr || !enabled(level)) return;

  char body[160];
  va_list args;
  va_start(args, format);
  std::vsnprintf(body, sizeof(body), format, args);
  va_end(args);

  char line[kSlotSize];
  std::snprintf(line, sizeof(line), "[%8.3f] %c %s", seconds_since_origin(), level_char(level),
                body);

  to_platform(level, line);

  // 音频线程拿不到锁就丢掉这一条：宁可少一条日志，也绝不让回调等锁。
  std::unique_lock<std::mutex> lock(g_mutex, std::try_to_lock);
  if (!lock.owns_lock()) return;

  std::snprintf(g_slots[g_write], kSlotSize, "%s", line);
  g_write = (g_write + 1) % kSlotCount;
  if (g_count < kSlotCount) ++g_count;
}

std::size_t dump(char* out, std::size_t capacity) noexcept {
  if (out == nullptr || capacity == 0) return 0;

  std::lock_guard<std::mutex> lock(g_mutex);
  std::size_t used = 0;
  const int start = (g_count < kSlotCount) ? 0 : g_write;
  for (int i = 0; i < g_count; ++i) {
    const char* slot = g_slots[(start + i) % kSlotCount];
    const std::size_t len = std::strlen(slot);
    if (used + len + 2 > capacity) break;  // 留出换行与结尾 0
    std::memcpy(out + used, slot, len);
    used += len;
    out[used++] = '\n';
  }
  out[used] = '\0';
  return used;
}

}  // namespace folia::diag
