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
  CHECK_EQ(specs.size(), std::size_t{6});
  CHECK_EQ(std::string(specs[0].id), std::string("rg"));
  CHECK_EQ(std::string(specs[1].id), std::string("preamp"));
  CHECK_EQ(std::string(specs[2].id), std::string("peq"));
  CHECK_EQ(std::string(specs[3].id), std::string("crossfeed"));
  CHECK_EQ(std::string(specs[4].id), std::string("width"));
  CHECK_EQ(std::string(specs[5].id), std::string("tone"));
  CHECK(folia::dsp::find_spec("peq") != nullptr);
  CHECK(folia::dsp::find_spec("crossfeed") != nullptr);
  CHECK(folia::dsp::find_spec("tone") != nullptr);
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
  CHECK_EQ(chain.size(), std::size_t{6});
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
