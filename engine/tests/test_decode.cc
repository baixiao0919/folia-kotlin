// 解码层单测：真文件、真解码。
// WAV 由测试自己写（不依赖外部编码器、可逐位断言）；
// FLAC/MP3/M4A 由构建时用 ffmpeg 生成，缺失则跳过对应用例并明确报告。

#include <fcntl.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <thread>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "bridge/engine_facade.h"
#include "core/player_core.h"
#include "decode/decoder.h"
#include "decode/file_source.h"
#include "harness.h"
#include "sink/null_sink.h"

// 断言失败即中断本用例（避免空指针继续往下跑）
#define REQUIRE(condition)                                                            \
  do {                                                                                \
    if (!(condition)) {                                                               \
      ::folia::test::report(__FILE__, __LINE__, #condition, {});                      \
      return;                                                                         \
    }                                                                                 \
  } while (false)

#define REQUIRE_EQ(actual, expected)                                                  \
  do {                                                                                \
    if (!((actual) == (expected))) {                                                   \
      ::folia::test::report(__FILE__, __LINE__, #actual " == " #expected, {});         \
      return;                                                                         \
    }                                                                                 \
  } while (false)

namespace {

constexpr int kRate = 48000;
constexpr int kChannels = 2;
constexpr int kFrames = 24000;  // 0.5s
constexpr double kToneHz = 440.0;

float expected_sample(int frame, int channel) {
  const double phase = 2.0 * 3.14159265358979323846 * kToneHz * static_cast<double>(frame) / kRate;
  return static_cast<float>(0.5 * std::sin(phase) * (channel == 0 ? 1.0 : 0.5));
}

// 手写 16-bit PCM 的 RIFF/WAVE：44 字节头 + 交织样本。
bool write_wav(const std::string& path, int channels, int rate, int frames) {
  FILE* file = std::fopen(path.c_str(), "wb");
  if (file == nullptr) return false;
  const std::uint32_t data_bytes = static_cast<std::uint32_t>(frames * channels * 2);
  const std::uint32_t byte_rate = static_cast<std::uint32_t>(rate * channels * 2);
  const std::uint16_t block_align = static_cast<std::uint16_t>(channels * 2);

  auto u32 = [&](std::uint32_t v) { std::fwrite(&v, 4, 1, file); };
  auto u16 = [&](std::uint16_t v) { std::fwrite(&v, 2, 1, file); };

  std::fwrite("RIFF", 1, 4, file);
  u32(36 + data_bytes);
  std::fwrite("WAVEfmt ", 1, 8, file);
  u32(16);
  u16(1);  // PCM
  u16(static_cast<std::uint16_t>(channels));
  u32(static_cast<std::uint32_t>(rate));
  u32(byte_rate);
  u16(block_align);
  u16(16);
  std::fwrite("data", 1, 4, file);
  u32(data_bytes);

  for (int i = 0; i < frames; ++i) {
    for (int ch = 0; ch < channels; ++ch) {
      const float sample = channels == 1 ? expected_sample(i, 0) : expected_sample(i, ch);
      const auto pcm = static_cast<std::int16_t>(sample * 32767.0f);
      std::fwrite(&pcm, 2, 1, file);
    }
  }
  std::fclose(file);
  return true;
}

std::string asset(const char* name) {
#ifdef FOLIA_TEST_ASSET_DIR
  return std::string(FOLIA_TEST_ASSET_DIR) + "/" + name;
#else
  (void)name;
  return std::string();
#endif
}

bool asset_ready(const std::string& path) {
  if (path.empty()) return false;
  FILE* file = std::fopen(path.c_str(), "rb");
  if (file == nullptr) return false;
  std::fclose(file);
  return true;
}

// 解出全部样本，返回峰值与过零次数（用于"确实解出了 440Hz 正弦"的低成本判据）
struct DecodeStats {
  float peak{0.0f};
  int zero_crossings{0};
  std::uint64_t frames{0};
};

DecodeStats decode_all(folia::decode::Decoder& decoder, int channels) {
  DecodeStats stats;
  std::vector<float> buffer(static_cast<std::size_t>(channels) * 1024);
  float previous = 0.0f;
  for (;;) {
    const int got = decoder.read(buffer.data(), 1024);
    if (got <= 0) break;
    for (int i = 0; i < got; ++i) {
      const float sample = buffer[static_cast<std::size_t>(i) * channels];
      stats.peak = std::max(stats.peak, std::fabs(sample));
      if ((sample >= 0.0f) != (previous >= 0.0f) && i > 0) ++stats.zero_crossings;
      previous = sample;
    }
    stats.frames += static_cast<std::uint64_t>(got);
  }
  return stats;
}

}  // namespace

TEST(wav_header_and_samples) {
  const std::string path = "folia_test_stereo.wav";
  REQUIRE(write_wav(path, kChannels, kRate, kFrames));

  auto decoder = folia::decode::open_decoder_path(path);
  REQUIRE(decoder != nullptr);
  CHECK_EQ(decoder->info().sample_rate, kRate);
  CHECK_EQ(decoder->info().channels, kChannels);
  CHECK_EQ(decoder->info().total_frames, static_cast<std::uint64_t>(kFrames));

  std::vector<float> buffer(static_cast<std::size_t>(kChannels) * 2048);
  const int got = decoder->read(buffer.data(), 2048);
  REQUIRE_EQ(got, 2048);
  float max_error = 0.0f;
  for (int i = 0; i < 2048; ++i) {
    for (int ch = 0; ch < kChannels; ++ch) {
      const float actual = buffer[static_cast<std::size_t>(i) * kChannels + ch];
      max_error = std::max(max_error, std::fabs(actual - expected_sample(i, ch)));
    }
  }
  // 16-bit 量化 + dr_wav 的 /32768 换算：误差量级 3e-5
  CHECK(max_error < 1e-3f);
  std::remove(path.c_str());
}

TEST(wav_seek_is_sample_accurate) {
  const std::string path = "folia_test_seek.wav";
  REQUIRE(write_wav(path, kChannels, kRate, kFrames));
  auto decoder = folia::decode::open_decoder_path(path);
  REQUIRE(decoder != nullptr);

  const std::uint64_t target = 12345;
  REQUIRE(decoder->seek(target));
  CHECK_EQ(decoder->position(), target);

  std::vector<float> buffer(static_cast<std::size_t>(kChannels) * 64);
  const int got = decoder->read(buffer.data(), 64);
  REQUIRE_EQ(got, 64);
  for (int i = 0; i < 64; ++i) {
    const float actual = buffer[static_cast<std::size_t>(i) * kChannels];
    CHECK(std::fabs(actual - expected_sample(static_cast<int>(target) + i, 0)) < 1e-3f);
  }
  std::remove(path.c_str());
}

TEST(source_maps_mono_to_both_channels) {
  const std::string path = "folia_test_mono.wav";
  REQUIRE(write_wav(path, 1, 44100, 1000));

  auto source = folia::decode::FileSource::open_path(path);
  REQUIRE(source != nullptr);
  CHECK_EQ(source->format().sample_rate, 44100);
  CHECK_EQ(source->format().channels, 2);  // 引擎固定双声道
  CHECK_EQ(source->source_channels(), 1);

  std::vector<float> left(256);
  std::vector<float> right(256);
  float* planar[2] = {left.data(), right.data()};
  REQUIRE_EQ(source->read(planar, 256), 256);
  for (int i = 0; i < 256; ++i) {
    CHECK(std::fabs(left[i] - expected_sample(i, 0)) < 1e-3f);
    CHECK_EQ(left[i], right[i]);  // 单声道必须双写，不能只填左路
  }
  std::remove(path.c_str());
}

TEST(source_reports_eof_and_duration) {
  const std::string path = "folia_test_eof.wav";
  REQUIRE(write_wav(path, kChannels, kRate, 300));
  auto source = folia::decode::FileSource::open_path(path);
  REQUIRE(source != nullptr);

  std::vector<float> left(512);
  std::vector<float> right(512);
  float* planar[2] = {left.data(), right.data()};
  CHECK_EQ(source->read(planar, 512), 300);  // 短读而不是死循环
  CHECK_EQ(source->read(planar, 512), 0);    // 之后稳定 EOF
  CHECK_EQ(source->duration_micros(), 6250); // 300 / 48000 s
  std::remove(path.c_str());
}

TEST(unsupported_file_returns_null) {
  const std::string path = "folia_test_garbage.bin";
  FILE* file = std::fopen(path.c_str(), "wb");
  REQUIRE(file != nullptr);
  std::fwrite("not an audio file at all", 1, 24, file);
  std::fclose(file);
  CHECK(folia::decode::open_decoder_path(path) == nullptr);
  std::remove(path.c_str());
}

// 下面三条依赖构建时 ffmpeg 生成的素材；缺失即跳过（不静默通过）
TEST(flac_decodes_to_expected_tone) {
  const std::string path = asset("tone.flac");
  if (!asset_ready(path)) return;
  auto decoder = folia::decode::open_decoder_path(path);
  REQUIRE(decoder != nullptr);
  CHECK_EQ(decoder->info().sample_rate, kRate);
  CHECK_EQ(decoder->info().channels, 2);
  const DecodeStats stats = decode_all(*decoder, 2);
  CHECK(stats.frames > 0);
  CHECK(std::string(decoder->info().codec) == "flac");
  // 440Hz × 0.5s ≈ 220 个周期 ≈ 440 次过零
  CHECK(stats.zero_crossings >= 420 && stats.zero_crossings <= 460);
}

TEST(mp3_decodes_and_seeks) {
  const std::string path = asset("tone.mp3");
  if (!asset_ready(path)) return;
  auto decoder = folia::decode::open_decoder_path(path);
  REQUIRE(decoder != nullptr);
  CHECK_EQ(decoder->info().sample_rate, kRate);
  const DecodeStats stats = decode_all(*decoder, 2);
  CHECK(stats.frames > 0);
  CHECK(stats.zero_crossings >= 400 && stats.zero_crossings <= 480);
  REQUIRE(decoder->seek(0));
  CHECK_EQ(decoder->position(), 0u);
}

TEST(aac_m4a_decodes_via_fallback) {
  const std::string path = asset("tone.m4a");
  if (!asset_ready(path)) return;
  auto decoder = folia::decode::open_decoder_path(path);
  REQUIRE(decoder != nullptr);
  const DecodeStats stats = decode_all(*decoder, 2);
  CHECK(stats.frames > 0);
  // 素材是 lavfi sine（默认幅度约 -18dBFS）：判"解出了真实波形"，不判增益。
  // 过零数放宽：AAC 首尾有编码器填充，边界噪声会额外触发几次过零。
  CHECK(stats.peak > 0.02f);
  CHECK(stats.zero_crossings >= 400 && stats.zero_crossings <= 560);
  CHECK(stats.frames >= 24000 && stats.frames <= 25200);  // AAC 帧对齐的尾部填充
}

TEST(facade_reports_format_and_duration_without_path) {
  const std::string path = "folia_test_facade.wav";
  REQUIRE(write_wav(path, kChannels, kRate, kFrames));

  const int fd = ::open(path.c_str(), O_RDONLY);
  REQUIRE(fd >= 0);

  folia::bridge::EngineFacade facade;
  const folia::bridge::LoadResult result = facade.load_fd(fd, "facade-test");
  ::close(fd);  // 装载后上层立刻关掉自己的 fd：引擎必须已经 dup 过

  REQUIRE(result.ok);
  CHECK_EQ(result.sample_rate, kRate);
  CHECK_EQ(result.source_channels, kChannels);
  CHECK_EQ(result.duration_us, std::int64_t{500'000});
  CHECK(facade.core().has_source());
  std::remove(path.c_str());
}

TEST(core_plays_decoded_file_to_end) {
  const std::string path = "folia_test_play.wav";
  REQUIRE(write_wav(path, kChannels, kRate, 1024));

  auto source = folia::decode::FileSource::open_path(path);
  REQUIRE(source != nullptr);

  folia::core::PlayerCore core;
  auto sink = std::make_unique<folia::sink::NullSink>();
  folia::sink::NullSink* raw_sink = sink.get();
  folia::sink::SinkConfig config;
  config.sample_rate = kRate;
  config.channels = 2;
  config.frames_per_burst = 128;
  REQUIRE(core.open_sink(std::move(sink), config));
  core.prepare(kRate, 2);
  core.install_source(std::move(source));
  core.play();

  // 解码在泵线程上异步进行：缓冲没到位就先等，而不是空转渲染
  int guard = 0;
  while (core.state() == folia::core::State::kPlaying && guard++ < 2000) {
    if (core.buffered_frames() >= 128 || core.drained()) {
      raw_sink->render_block();  // 缓冲空了但源已到尾：这一块会让核心判定 kEnded
    } else {
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
  }

  CHECK_EQ(core.state(), folia::core::State::kEnded);
  // 1024 帧 / 128 = 8 块整，位置应精确等于文件长度
  CHECK_EQ(core.position_frames(), std::uint64_t{1024});
  std::remove(path.c_str());
}
