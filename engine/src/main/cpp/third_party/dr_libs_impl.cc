// dr_libs 的唯一实现编译单元。
// 放在独立 TU 且单独关掉警告：第三方代码的问题不该混进我们自己的警告流里。

#define DR_WAV_IMPLEMENTATION
#define DR_FLAC_IMPLEMENTATION
#define DR_MP3_IMPLEMENTATION

#include "dr_flac.h"
#include "dr_mp3.h"
#include "dr_wav.h"
