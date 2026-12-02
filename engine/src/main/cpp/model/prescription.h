#pragma once

// Prescription —— 调音配方的唯一真源（全局不变量 4 / 8E.3）。
// 设计约束：
//   1) 纯数据、可平凡拷贝：跨线程用快照传递，音频线程不解析、不分配；
//   2) 字段带默认值且只增不改语义：向前兼容（proto 同构，见 engine/proto/prescription.proto）；
//   3) 不包含任何"视图"概念：简单层/高级层都是它的窄/宽投影，不是两套结构。
//
// 新增调音功能时，先在这里加字段（带中性默认值），再在对应 DSP 模块里映射——
// 中性默认值必须能通过 dsp::ModuleSpec::is_neutral 判定为"不存在"，否则会悄悄染色。

#include <cstdint>
#include <type_traits>

namespace folia::model {

enum class FilterType : std::uint8_t {
  kPeak = 0,
  kLowShelf = 1,
  kHighShelf = 2,
  kLowPass = 3,
  kHighPass = 4,
};

// 声道矩阵模式（与 proto/Kotlin 的数值一一对应）。
// kStereo 为中性；其余模式把两路重排/合并，用于单声道听音与左右平衡。
enum class MonoMode : std::uint8_t {
  kStereo = 0,
  kMono = 1,
  kLeft = 2,
  kRight = 3,
};

inline constexpr int kMaxPeqBands = 10;

struct PeqBand {
  FilterType type{FilterType::kPeak};
  bool enabled{false};
  float freq_hz{1000.0f};
  float gain_db{0.0f};
  float q{0.707f};

  friend bool operator==(const PeqBand&, const PeqBand&) = default;
};

struct Prescription {
  std::uint32_t schema_version{1};

  // 原声直通：整链不参与，逐位等于输入（8C.2 第一条）
  bool passthrough{true};

  // 开关类字段聚在一起，减少结构体 padding（快照要跨 RT 边界拷贝）
  bool limiter_enabled{false};   // 真峰限幅：关闭为中性
  bool dither_enabled{false};    // TPDF 抖动：关闭为中性

  float replay_gain_db{0.0f};
  float preamp_db{0.0f};

  // 限幅阈值（dBFS）：默认 -1 dB，仅 limiter_enabled 时生效
  float limiter_threshold_db{-1.0f};
  // 响度补偿强度 0..1：0 为中性（等响曲线提升高/低频）
  float loudness_amount{0.0f};
  // 左右平衡 -1(全左)..+1(全右)：0 为中性
  float balance{0.0f};

  std::uint8_t peq_count{0};
  MonoMode mono_mode{MonoMode::kStereo};  // 声道矩阵：kStereo 为中性
  PeqBand peq[kMaxPeqBands]{};

  // 立体声宽度：1.0 为中性（M/S 等价于直通）
  float width{1.0f};

  // 音调（阶段 3）：低频/高频 shelf 增益，0 dB 为中性
  float bass_db{0.0f};
  float treble_db{0.0f};

  // 交叉馈送强度：0 为中性（完全不做交叉），1 为最强
  float crossfeed{0.0f};

  friend bool operator==(const Prescription&, const Prescription&) = default;
};

static_assert(std::is_trivially_copyable_v<Prescription>,
              "Prescription must stay trivially copyable: it crosses the RT boundary");
static_assert(sizeof(Prescription) <= 256, "keep the snapshot small enough to copy per block");

// 控制线程调用：把外部输入（UI/预设/导入文件）夹到合法区间，避免把 NaN/越界值送进音频线程。
Prescription sanitized(const Prescription& in) noexcept;

}  // namespace folia::model
