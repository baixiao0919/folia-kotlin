#pragma once

// rt —— 实时线程纪律的最小工具箱。
// 纪律本身靠工具固化（clang-tidy + -Wall），这里只提供运行期护栏：
//   1) FTZ/DAZ：denormal 不拖慢回调、不产生低频噪声（8C.2 第三条）；
//   2) 编译期标记：`FOLIA_RT` 标明函数允许在音频线程调用。
//
// 音频回调允许做的事：读写本线程栈/成员、原子读写、memcpy。
// 禁止：new/malloc、mutex、文件与日志、JNI、异常。

#include <cstdint>

#if defined(__x86_64__) || defined(__i386__)
#include <xmmintrin.h>
#include <pmmintrin.h>
#elif defined(__aarch64__)
#include <cstdint>
#endif

namespace folia::rt {

#define FOLIA_RT __attribute__((always_inline))

#if defined(__x86_64__) || defined(__i386__)
inline void enable_denormal_flush() noexcept {
  _MM_SET_FLUSH_ZERO_MODE(_MM_FLUSH_ZERO_ON);
  _MM_SET_DENORMALS_ZERO_MODE(_MM_DENORMALS_ZERO_ON);
}
#elif defined(__aarch64__)
inline void enable_denormal_flush() noexcept {
  std::uint64_t fpcr = 0;
  __asm__ __volatile__("mrs %0, fpcr" : "=r"(fpcr));
  fpcr |= (std::uint64_t{1} << 24);  // FZ：flush-to-zero
  __asm__ __volatile__("msr fpcr, %0" : : "r"(fpcr));
}
#else
inline void enable_denormal_flush() noexcept {}
#endif

// 进出实时区时成对使用：进入时开 FTZ，离开时恢复，避免污染控制线程的 denormal 语义。
class ScopedDenormalFlush {
 public:
  ScopedDenormalFlush() noexcept { enable_denormal_flush(); }
  ~ScopedDenormalFlush() = default;
  ScopedDenormalFlush(const ScopedDenormalFlush&) = delete;
  ScopedDenormalFlush& operator=(const ScopedDenormalFlush&) = delete;
};

}  // namespace folia::rt
