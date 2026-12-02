#include "decode/decoder.h"

#include <fcntl.h>
#include <unistd.h>

#include <cstdio>

#include "diag/log.h"

namespace folia::decode {

// 每个解码器一个 open 函数（定义在各 decoders/*.cc）；未编译进来的不出现在表里。
// 名字必须与 decoders 目录里的定义同命名空间、同签名。
#if FOLIA_WITH_DR_LIBS
std::unique_ptr<Decoder> open_wav(int fd, const char* name);
std::unique_ptr<Decoder> open_flac(int fd, const char* name);
std::unique_ptr<Decoder> open_mp3(int fd, const char* name);
#endif

#if FOLIA_WITH_MEDIACODEC
std::unique_ptr<Decoder> open_mediacodec(int fd, const char* name);
#endif

#if FOLIA_WITH_FFMPEG
std::unique_ptr<Decoder> open_ffmpeg(int fd, const char* name);
#endif

namespace {

// 顺序即优先级：轻量、零依赖的专用解码器在前，万能兜底在后。
// 新增格式：在下面加一行（必要时在上方加一个 open_* 声明），其余不动。
constexpr DecoderFactory kFactories[] = {
#if FOLIA_WITH_DR_LIBS
    {"wav", &open_wav},
    {"flac", &open_flac},
    {"mp3", &open_mp3},
#endif
#if FOLIA_WITH_MEDIACODEC
    {"mediacodec", &open_mediacodec},  // Android 平台解码：aac/m4a/ogg/opus/amr…
#endif
#if FOLIA_WITH_FFMPEG
    {"ffmpeg", &open_ffmpeg},  // 桌面兜底：wma/ape 等冷门格式
#endif
};

constexpr int kFactoryCount = static_cast<int>(sizeof(kFactories) / sizeof(kFactories[0]));

}  // namespace

std::unique_ptr<Decoder> open_decoder(int fd, const char* debug_name) {
  if (fd < 0) return nullptr;
  for (int i = 0; i < kFactoryCount; ++i) {
    std::unique_ptr<Decoder> decoder = kFactories[i].open(fd, debug_name);
    if (decoder) {
      FLOG_I("decoder selected: %s (rate=%d ch=%d)", kFactories[i].name,
             decoder->info().sample_rate, decoder->info().channels);
      return decoder;
    }
    FLOG_D("decoder probe: %s rejected", kFactories[i].name);
  }
  FLOG_E("decoder: no factory accepted this file");
  return nullptr;
}

std::unique_ptr<Decoder> open_decoder_path(const std::string& path) {
  const int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
  if (fd < 0) return nullptr;
  std::unique_ptr<Decoder> decoder = open_decoder(fd, path.c_str());
  ::close(fd);
  return decoder;
}

const char* const* registered_decoder_names(int& count) {
  static const char* names[8] = {};
  static int cached = 0;
  if (cached == 0) {
    for (int i = 0; i < kFactoryCount && i < 8; ++i) names[i] = kFactories[i].name;
    cached = kFactoryCount;
  }
  count = cached;
  return names;
}

}  // namespace folia::decode
