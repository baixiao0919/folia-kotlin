#include <algorithm>
#include <cmath>
#include <cstring>
#include <string>
#include <vector>

#include "dsp/chain.h"
#include "dsp/registry.h"
#include "harness.h"

namespace {

constexpr int kFrames = 256;
constexpr double kSampleRate = 48000.0;

// Block 不持有指针数组：调用方必须保证指针数组的生命周期覆盖整次 process（与生产代码一致）
struct Stereo {
  std::vector<float> left;
  std::vector<float> right;
  float* pointers[2];

  Stereo() : left(kFrames), right(kFrames) {
    for (int i = 0; i < kFrames; ++i) {
      left[i] = 0.5f * std::sin(0.01f * static_cast<float>(i));
      right[i] = 0.25f * std::cos(0.017f * static_cast<float>(i));
    }
    pointers[0] = left.data();
    pointers[1] = right.data();
  }

  folia::dsp::Block block() { return folia::dsp::Block{pointers, 2, kFrames}; }
};

bool identical(const std::vector<float>& a, const std::vector<float>& b) {
  return std::memcmp(a.data(), b.data(), a.size() * sizeof(float)) == 0;
}

folia::model::Prescription neutral_but_enabled() {
  folia::model::Prescription p;
  p.passthrough = false;  // 明确"链是开着的"，只是所有参数都在中性位
  return p;
}

}  // namespace

TEST(registry_order_is_single_source_of_truth) {
  const auto& specs = folia::dsp::registry();
  CHECK_EQ(specs.size(), std::size_t{10});
  CHECK_EQ(std::string(specs[0].id), std::string("rg"));
  CHECK_EQ(std::string(specs[1].id), std::string("preamp"));
  CHECK_EQ(std::string(specs[2].id), std::string("peq"));
  CHECK_EQ(std::string(specs[3].id), std::string("crossfeed"));
  CHECK_EQ(std::string(specs[4].id), std::string("width"));
  CHECK_EQ(std::string(specs[5].id), std::string("tone"));
  CHECK_EQ(std::string(specs[6].id), std::string("loudness"));
  CHECK_EQ(std::string(specs[7].id), std::string("matrix"));
  CHECK_EQ(std::string(specs[8].id), std::string("limiter"));
  CHECK_EQ(std::string(specs[9].id), std::string("dither"));
  CHECK(folia::dsp::find_spec("peq") != nullptr);
  CHECK(folia::dsp::find_spec("crossfeed") != nullptr);
  CHECK(folia::dsp::find_spec("tone") != nullptr);
  CHECK(folia::dsp::find_spec("loudness") != nullptr);
  CHECK(folia::dsp::find_spec("matrix") != nullptr);
  CHECK(folia::dsp::find_spec("limiter") != nullptr);
  CHECK(folia::dsp::find_spec("dither") != nullptr);
  CHECK(folia::dsp::find_spec("nope") == nullptr);
}

TEST(master_bypass_is_bit_transparent) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);

  folia::model::Prescription p;  // 默认 passthrough = true
  p.preamp_db = 6.0f;            // 即使参数非中性，直通也必须一个样本都不改
  chain.apply(p);

  Stereo test;
  const std::vector<float> before_left = test.left;
  chain.process(test.block());

  CHECK(identical(before_left, test.left));
  CHECK_EQ(chain.active_modules(), 0);
}

TEST(neutral_prescription_is_bit_transparent) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  chain.apply(neutral_but_enabled());

  Stereo test;
  const std::vector<float> before_left = test.left;
  const std::vector<float> before_right = test.right;
  chain.process(test.block());

  CHECK(identical(before_left, test.left));
  CHECK(identical(before_right, test.right));
  CHECK_EQ(chain.active_modules(), 0);
}

TEST(each_module_alone_is_verifiable) {
  // 单独打开某一个模块：必须真的改变信号；其余模块保持中性不介入
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.preamp_db = 6.0f;
    chain.apply(p);
    Stereo test;
    chain.process(test.block());
    CHECK_NEAR(test.left[10], 0.5f * std::sin(0.01f * 10.0f) * 1.9953f, 1e-4);
    CHECK_EQ(chain.active_modules(), 1);
  }
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.peq_count = 1;
    p.peq[0] = folia::model::PeqBand{folia::model::FilterType::kPeak, true, 1000.0f, 6.0f, 0.707f};
    chain.apply(p);
    Stereo test;
    const std::vector<float> before = test.left;
    chain.process(test.block());
    CHECK(!identical(before, test.left));
    CHECK_EQ(chain.active_modules(), 1);
  }
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.width = 0.5f;
    chain.apply(p);
    Stereo test;
    chain.process(test.block());
    // M/S：L' = mid + 0.5*side，R' = mid - 0.5*side
    const float l = 0.5f * std::sin(0.0f);
    const float r = 0.25f * std::cos(0.0f);
    const float mid = (l + r) * 0.5f;
    const float side = (l - r) * 0.5f;
    CHECK_NEAR(test.left[0], mid + 0.5f * side, 1e-6);
    CHECK_NEAR(test.right[0], mid - 0.5f * side, 1e-6);
    CHECK_EQ(chain.active_modules(), 1);
  }
}

TEST(peq_zero_gain_band_stays_transparent) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.peq_count = 2;
  p.peq[0] = folia::model::PeqBand{folia::model::FilterType::kPeak, true, 1000.0f, 0.0f, 0.707f};
  p.peq[1] = folia::model::PeqBand{folia::model::FilterType::kHighShelf, true, 8000.0f, 0.0f, 0.707f};
  chain.apply(p);

  Stereo test;
  const std::vector<float> before = test.left;
  chain.process(test.block());
  CHECK(identical(before, test.left));
  CHECK_EQ(chain.active_modules(), 0);  // 零增益 = 不存在
}

TEST(peq_survives_divergence) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.peq_count = 1;
  p.peq[0] = folia::model::PeqBand{folia::model::FilterType::kPeak, true, 60.0f, 24.0f, 18.0f};
  chain.apply(p);

  Stereo test;
  test.left[0] = 1e30f;  // 极端输入：不允许把 NaN 扩散到后续样本
  test.right[0] = -1e30f;
  chain.process(test.block());

  for (int i = 0; i < kFrames; ++i) {
    CHECK(std::isfinite(test.left[i]));
    CHECK(std::isfinite(test.right[i]));
  }
}

TEST(peq_per_channel_state_is_independent) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.peq_count = 1;
  p.peq[0] = folia::model::PeqBand{folia::model::FilterType::kPeak, true, 2000.0f, 9.0f, 1.2f};
  chain.apply(p);

  // 左声道有信号、右声道全零：右声道输出必须保持全零（共享状态时会被"串"进来）
  Stereo test;
  std::fill(test.right.begin(), test.right.end(), 0.0f);
  chain.process(test.block());

  bool right_silent = true;
  for (float sample : test.right) {
    if (sample != 0.0f) right_silent = false;
  }
  CHECK(right_silent);
}

TEST(chain_reports_zero_latency_for_non_delaying_modules) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.preamp_db = 3.0f;
  p.width = 1.2f;
  p.bass_db = 3.0f;
  p.treble_db = -2.0f;
  p.crossfeed = 0.5f;
  chain.apply(p);
  CHECK_EQ(chain.latency_samples(), 0);
  CHECK_EQ(chain.size(), std::size_t{10});
}

TEST(tone_gains_are_bit_transparent_at_zero) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.bass_db = 0.0f;
  p.treble_db = 0.0f;
  chain.apply(p);

  Stereo test;
  const std::vector<float> before = test.left;
  const std::vector<float> before_right = test.right;
  chain.process(test.block());
  CHECK(identical(before, test.left));
  CHECK(identical(before_right, test.right));
  CHECK_EQ(chain.active_modules(), 0);  // 零增益 shelf 判为中性
}

TEST(tone_bass_and_treble_change_signal) {
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.bass_db = 9.0f;
    chain.apply(p);
    Stereo test;
    const std::vector<float> before = test.left;
    chain.process(test.block());
    CHECK(!identical(before, test.left));
    CHECK_EQ(chain.active_modules(), 1);
  }
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.treble_db = -9.0f;
    chain.apply(p);
    Stereo test;
    const std::vector<float> before = test.right;
    chain.process(test.block());
    CHECK(!identical(before, test.right));
    CHECK_EQ(chain.active_modules(), 1);
  }
}

TEST(crossfeed_is_bit_transparent_at_zero) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.crossfeed = 0.0f;
  chain.apply(p);

  Stereo test;
  const std::vector<float> before = test.left;
  const std::vector<float> before_right = test.right;
  chain.process(test.block());
  CHECK(identical(before, test.left));
  CHECK(identical(before_right, test.right));
  CHECK_EQ(chain.active_modules(), 0);
}

TEST(crossfeed_mixes_opposite_channel) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.crossfeed = 1.0f;  // 最大强度
  chain.apply(p);

  // 右声道全零：开交叉后左声道应被"拉向"自身衰减（keep<1），不再等于原样本；
  // 同时右声道应出现来自左声道的能量。
  Stereo test;
  std::fill(test.right.begin(), test.right.end(), 0.0f);
  const std::vector<float> before = test.left;
  chain.process(test.block());

  bool left_changed = false;
  for (int i = 0; i < kFrames; ++i) {
    if (test.left[i] != before[i]) left_changed = true;
    CHECK(std::isfinite(test.left[i]));
    CHECK(std::isfinite(test.right[i]));
  }
  CHECK(left_changed);
  // 右声道应从 0 变成非零（左声道能量经低通串过来）
  bool right_has_energy = false;
  for (float sample : test.right) {
    if (std::abs(sample) > 1e-6f) right_has_energy = true;
  }
  CHECK(right_has_energy);
  CHECK_EQ(chain.active_modules(), 1);
}

TEST(tone_survives_extreme_gains_without_nan) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.bass_db = 12.0f;
  p.treble_db = 12.0f;
  chain.apply(p);

  Stereo test;
  test.left[0] = 1e30f;
  test.right[0] = -1e30f;
  chain.process(test.block());
  for (int i = 0; i < kFrames; ++i) {
    CHECK(std::isfinite(test.left[i]));
    CHECK(std::isfinite(test.right[i]));
  }
}

// ---------------------------------------------------------------------------
// 阶段 4 收口新增：限幅 / 响度 / 矩阵 / 抖动 / 参数平滑
// ---------------------------------------------------------------------------

TEST(new_modules_are_bit_transparent_when_neutral) {
  // 所有新模块都中性时，整链必须逐位直通（透明确认，防止"悄悄染色"）。
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  chain.apply(p);

  Stereo test;
  const auto before_left = test.left;
  const auto before_right = test.right;
  chain.process(test.block());
  CHECK(identical(before_left, test.left));
  CHECK(identical(before_right, test.right));
  CHECK_EQ(chain.active_modules(), 0);
}

TEST(limiter_clamps_peaks_above_threshold) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.limiter_enabled = true;
  p.limiter_threshold_db = -6.0f;  // 阈值 ≈ 0.501
  chain.apply(p);

  Stereo test;
  std::fill(test.left.begin(), test.left.end(), 2.0f);   // 远超阈值
  std::fill(test.right.begin(), test.right.end(), -2.0f);
  chain.process(test.block());
  chain.process(test.block());  // 第二块包络已收紧

  // 稳态下输出幅度不得超过阈值太多（attack 1ms，256 帧≈5.3ms 已收敛）
  for (int i = 128; i < kFrames; ++i) {
    CHECK(std::abs(test.left[i]) <= 0.55f);
    CHECK(std::abs(test.right[i]) <= 0.55f);
    CHECK(std::isfinite(test.left[i]));
  }
  CHECK_EQ(chain.active_modules(), 1);
}

TEST(limiter_leaves_quiet_signal_untouched) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.limiter_enabled = true;
  p.limiter_threshold_db = -1.0f;
  chain.apply(p);

  Stereo test;  // 原始信号幅度 <= 0.5，低于阈值
  const auto before = test.left;
  chain.process(test.block());
  // 未超阈值时近乎不变：包络快速收敛到 1.0
  CHECK_NEAR(test.left[200], before[200], 0.02);
}

TEST(loudness_changes_signal_and_is_transparent_at_zero) {
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.loudness_amount = 1.0f;
    chain.apply(p);
    Stereo test;
    const auto before = test.left;
    chain.process(test.block());
    CHECK(!identical(before, test.left));
    CHECK_EQ(chain.active_modules(), 1);
  }
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.loudness_amount = 0.0f;
    chain.apply(p);
    Stereo test;
    const auto before = test.left;
    chain.process(test.block());
    CHECK(identical(before, test.left));
    CHECK_EQ(chain.active_modules(), 0);
  }
}

TEST(matrix_mono_merges_channels) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.mono_mode = folia::model::MonoMode::kMono;
  chain.apply(p);

  Stereo test;
  // 构造左右不同的信号：单声道后两路必须相等
  for (int i = 0; i < kFrames; ++i) {
    test.left[i] = 0.8f;
    test.right[i] = 0.2f;
  }
  // 首次激活会 settle 立即对齐目标，无渐变
  chain.process(test.block());
  for (int i = 0; i < kFrames; ++i) {
    CHECK_NEAR(test.left[i], 0.5f, 1e-5);
    CHECK_NEAR(test.right[i], 0.5f, 1e-5);
  }
  CHECK_EQ(chain.active_modules(), 1);
}

TEST(matrix_pan_left_silences_right) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.mono_mode = folia::model::MonoMode::kLeft;
  chain.apply(p);

  Stereo test;
  chain.process(test.block());
  for (int i = 0; i < kFrames; ++i) {
    CHECK_NEAR(test.right[i], 0.0f, 1e-6);  // 仅左：右路静音
    CHECK(std::isfinite(test.left[i]));
  }
}

TEST(matrix_balance_is_transparent_at_zero) {
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.balance = 0.0f;
  chain.apply(p);
  Stereo test;
  const auto before_left = test.left;
  const auto before_right = test.right;
  chain.process(test.block());
  CHECK(identical(before_left, test.left));
  CHECK(identical(before_right, test.right));
  CHECK_EQ(chain.active_modules(), 0);
}

TEST(dither_adds_noise_and_is_transparent_when_off) {
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.dither_enabled = true;
    chain.apply(p);
    Stereo test;
    std::fill(test.left.begin(), test.left.end(), 0.0f);
    std::fill(test.right.begin(), test.right.end(), 0.0f);
    chain.process(test.block());
    bool has_energy = false;
    for (float s : test.left) {
      if (s != 0.0f) has_energy = true;
      CHECK(std::abs(s) <= 2.0f / 32768.0f);  // TPDF 幅度不超过 ±1 LSB
    }
    CHECK(has_energy);
    CHECK_EQ(chain.active_modules(), 1);
  }
  {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    chain.apply(neutral_but_enabled());
    Stereo test;
    const auto before = test.left;
    chain.process(test.block());
    CHECK(identical(before, test.left));
  }
}

TEST(gain_change_ramps_smoothly_no_click) {
  // 验证平滑：激活中的模块改增益时，输出是渐进的，而非块边界突变。
  folia::dsp::Chain chain;
  chain.prepare(kSampleRate, 2);
  auto p = neutral_but_enabled();
  p.preamp_db = 6.0f;
  chain.apply(p);
  // 先让首次激活 settle 到位
  Stereo warm;
  chain.process(warm.block());

  // 现在把增益从 +6dB 拉回中性（目标旁路），观察渐出而非瞬间跳变。
  chain.apply(neutral_but_enabled());
  Stereo test;
  std::fill(test.left.begin(), test.left.end(), 1.0f);
  std::fill(test.right.begin(), test.right.end(), 1.0f);
  chain.process(test.block());

  // 渐出起点应接近旧增益(~2.0)，块内逐步下降，块末仍大于 1（说明是渐变而非瞬切）
  CHECK(test.left[0] > test.left[kFrames - 1]);  // 单调下降
  CHECK(test.left[0] > 1.5f);                    // 起点还没到中性
  CHECK(test.left[kFrames - 1] > 1.0f);          // 一个块内未完全归位
}

TEST(loudness_amount_scales_compensation_proportionally) {
  // 半强度与满强度的输出抬升应不同（防止把 amount 当成布尔开关）。
  float half_peak = 0.0f;
  float full_peak = 0.0f;
  for (float amount : {0.5f, 1.0f}) {
    folia::dsp::Chain chain;
    chain.prepare(kSampleRate, 2);
    auto p = neutral_but_enabled();
    p.loudness_amount = amount;
    chain.apply(p);
    Stereo test;
    chain.process(test.block());
    float peak = 0.0f;
    for (float s : test.left) peak = std::max(peak, std::abs(s));
    if (amount < 1.0f) half_peak = peak; else full_peak = peak;
  }
  CHECK(full_peak > half_peak);  // 满强度抬升更多
  CHECK(half_peak > 0.0f);
}
