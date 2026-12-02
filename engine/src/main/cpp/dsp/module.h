#pragma once

// DSP 模块的最小契约（8E.3）。三条纪律写在接口里，而不是靠 code review：
//   1) 结构：模块只碰自己的参数与状态，不认识 sink / decoder / UI；
//   2) 透明：参数中性时模块必须"完全不碰 buffer"，由 Chain 依 is_neutral 判定跳过；
//   3) 可验证：每个模块单独置中性后，输出必须与直通逐位一致（tests/test_dsp.cc）。
//
// 新增一个模块 = 新增一个 .cc（实现 Module + spec）+ 在 registry.cc 里加一行。

#include <atomic>
#include <memory>

#include "model/prescription.h"

namespace folia::dsp {

// 一块待处理的音频：planar float，就地修改。声道数随块传入，模块无需自己记。
struct Block {
  float* const* channels{nullptr};
  int channel_count{0};
  int frames{0};
};

class Module {
 public:
  virtual ~Module() = default;

  // 控制线程：采样率/声道数变化时重建内部系数（切曲、输出设备切换）
  virtual void prepare(double sampleRateHz, int channels) = 0;

  // seek / 换曲时清尾音，避免上一段的残响拖进新曲
  virtual void reset() noexcept = 0;

  // 自身固有延迟（FIR/FFT 类模块 > 0），供全链延迟补偿
  virtual int latency_samples() const noexcept = 0;

  // 音频线程：就地处理
  virtual void process(const Block& block) noexcept = 0;
};

struct ModuleSpec {
  const char* id;
  std::unique_ptr<Module> (*create)();
  // 控制线程：把配方映射为本模块参数（含系数计算，禁止在音频线程调用）
  void (*configure)(Module&, const model::Prescription&);
  // 结构性透明判定：true 表示本块完全不进 process
  bool (*is_neutral)(const model::Prescription&);
};

}  // namespace folia::dsp
