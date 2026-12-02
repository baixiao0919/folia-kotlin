#pragma once

// 解码层契约。三件事必须在设计上钉死：
//   1) 输入是"文件描述符"，不是路径 —— Android 的 content:// 根本没有路径，
//      上层（Kotlin）负责把 URI 换成 fd，解码器只认 fd（8F.3）；
//   2) 输出是"交织 float32" —— 整数→float 的换算只在解码边界发生一次，
//      之后全链只在 float 域做 64-bit 累加（8.2 / 8.3）；
//   3) 具体格式藏在实现里 —— 新增一种格式 = 注册表里加一行，上层零改动。

#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>

namespace folia::decode {

struct DecoderInfo {
  int sample_rate{0};
  int channels{0};
  std::uint64_t total_frames{0};  // 0 = 未知（流式/无索引）
  int bit_depth{0};               // 仅用于诊断展示，不参与运算
  const char* codec{""};          // 静态字符串
};

class Decoder {
 public:
  virtual ~Decoder() = default;

  virtual const DecoderInfo& info() const noexcept = 0;

  // 写入交织 float32，最多 max_frames 帧。
  // 返回：>0 实写帧数；0 本块暂时没有数据（不是结束，例如硬件解码器还没吐帧）；<0 致命错误。
  virtual int read(float* interleaved, int max_frames) noexcept = 0;

  // 是否已到流尾。"read 返回 0"不等于结束——这是硬件解码器与单文件库的关键差异，
  // 上层必须问这一句，而不能把 0 当成 EOF（否则 m4a 会在第一块就被判成播放完毕）。
  virtual bool at_end() const noexcept = 0;

  virtual bool seek(std::uint64_t frame) noexcept = 0;
  virtual std::uint64_t position() const noexcept = 0;
};

// 打开器：失败返回 nullptr（探测失败是正常路径，不是错误）。
// fd 所有权不转移：实现内部自行 dup，调用方仍然负责关闭自己的 fd。
using DecoderOpener = std::unique_ptr<Decoder> (*)(int fd, const char* debug_name);

struct DecoderFactory {
  const char* name;
  DecoderOpener open;
};

// 按注册顺序探测，返回第一个成功打开的；全失败返回 nullptr。
std::unique_ptr<Decoder> open_decoder(int fd, const char* debug_name);

// 桌面工具/单测便捷入口：内部 open() 后转 fd，再走 open_decoder。
std::unique_ptr<Decoder> open_decoder_path(const std::string& path);

// 已注册的解码器名（诊断/设置页展示用）
const char* const* registered_decoder_names(int& count);

}  // namespace folia::decode
