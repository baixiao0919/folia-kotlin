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

  float replay_gain_db{0.0f};
  float preamp_db{0.0f};

  std::uint8_t peq_count{0};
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
