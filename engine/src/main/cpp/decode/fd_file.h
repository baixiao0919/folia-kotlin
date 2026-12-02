#pragma once

// fd → FILE* 的唯一实现。
// 关键细节：dup() 共享文件偏移量，而解码器探测是"多个解码器依次尝试同一个 fd"。
// 前一个解码器读到哪里，后一个就从哪里开始——不重置就必然把后续解码器全部带崩。
// 所以这里统一 dup + 归零，任何一个解码器实现都不必再关心这事。

#include <unistd.h>

#include <cstdio>

namespace folia::decode {

inline FILE* file_from_fd(int fd) {
  if (fd < 0) return nullptr;
  const int duplicate = ::dup(fd);
  if (duplicate < 0) return nullptr;
  // 管道/字符设备无法定位，lseek 失败属正常：交给解码器自己报错
  (void)::lseek(duplicate, 0, SEEK_SET);
  FILE* file = ::fdopen(duplicate, "rb");
  if (file == nullptr) {
    ::close(duplicate);
    return nullptr;
  }
  return file;
}

// dr_libs 三家的 seek origin 枚举值一致（SET=0 / CUR=1 / END=2），类型各自独立。
inline int stdio_whence(int origin) {
  if (origin == 0) return SEEK_SET;
  if (origin == 1) return SEEK_CUR;
  return SEEK_END;
}

}  // namespace folia::decode
