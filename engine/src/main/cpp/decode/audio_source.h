#pragma once

// 音源契约：解码细节（FFmpeg / libFLAC / 流媒体分片）全部藏在实现里，
// 引擎只认识"planar float + 帧"。整数→float 的换算只在解码边界发生一次，
// 之后全链只在 float 域做 64-bit 累加（8.2 / 8.3）。
//
// 线程约定：read()/seek() 只在解码线程（core::AudioPump 的生产者）调用；
// format()/position_frames()/total_frames() 允许跨线程读，实现必须是廉价且无锁的。

#include <cstddef>
#include <cstdint>

namespace folia::decode {

struct AudioFormat {
  int sample_rate{48000};
  int channels{2};
};

class AudioSource {
 public:
  virtual ~AudioSource() = default;

  virtual AudioFormat format() const noexcept = 0;

  // 填充 planar float；返回实际写入帧数。0 = 本块暂无数据（不等于结束），负数保留为错误。
  virtual int read(float* const* destination, int max_frames) noexcept = 0;

  // 是否已经读到流尾。解码泵只在这里为真时才判定"这首放完了"。
  virtual bool at_end() const noexcept = 0;

  virtual bool seek(std::uint64_t frame) noexcept = 0;
  virtual std::uint64_t position_frames() const noexcept = 0;
  virtual std::uint64_t total_frames() const noexcept = 0;  // 0 = 未知（直播/流式）
};

}  // namespace folia::decode
