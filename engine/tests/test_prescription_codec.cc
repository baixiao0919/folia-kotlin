// Prescription proto3 编解码测试。
//
// 这组用例的价值有两层：
//   1) 功能正确：往返、缺省、未知字段、越界、截断；
//   2) 契约锁定：用"手写字节 + proto 字段号"直接解码，锁死 prescription.proto 的
//      字段编号。只要有人改了编号（proto 或 codec 任一侧），这里必红 —— 这是防止
//      proto / C++ struct / Kotlin data class 三方漂移的最后一道闸。

#include <cstring>
#include <vector>

#include "harness.h"
#include "model/prescription.h"
#include "model/prescription_codec.h"

namespace {

using folia::model::FilterType;
using folia::model::MonoMode;
using folia::model::PeqBand;
using folia::model::Prescription;

Prescription make_full() {
  Prescription p;
  p.schema_version = 7;
  p.passthrough = false;
  p.replay_gain_db = -7.25f;
  p.preamp_db = 3.5f;
  p.width = 1.4f;
  p.bass_db = -3.5f;
  p.treble_db = 2.25f;
  p.crossfeed = 0.6f;
  p.limiter_enabled = true;
  p.limiter_threshold_db = -3.25f;
  p.loudness_amount = 0.65f;
  p.mono_mode = MonoMode::kLeft;
  p.balance = -0.4f;
  p.dither_enabled = true;
  p.peq_count = 3;
  p.peq[0] = PeqBand{FilterType::kPeak, true, 120.0f, 4.5f, 1.1f};
  p.peq[1] = PeqBand{FilterType::kHighShelf, true, 8000.0f, -2.0f, 0.707f};
  p.peq[2] = PeqBand{FilterType::kLowPass, false, 18000.0f, 0.0f, 0.6f};
  return p;
}

// ---- 独立于 codec 的字节构造器：字段号写死在调用处，作为 proto 契约的锚点 ------

void put_varint(std::vector<std::uint8_t>& out, std::uint64_t value) {
  while (value >= 0x80) {
    out.push_back(static_cast<std::uint8_t>((value & 0x7F) | 0x80));
    value >>= 7;
  }
  out.push_back(static_cast<std::uint8_t>(value));
}

void put_f32(std::vector<std::uint8_t>& out, float value) {
  std::uint32_t bits = 0;
  std::memcpy(&bits, &value, sizeof(bits));
  for (int i = 0; i < 4; ++i) out.push_back(static_cast<std::uint8_t>((bits >> (8 * i)) & 0xFF));
}

void put_tag(std::vector<std::uint8_t>& out, int field, int wire) {
  put_varint(out, (static_cast<std::uint64_t>(field) << 3) | static_cast<std::uint64_t>(wire));
}

constexpr int kVarint = 0;
constexpr int kFixed64 = 1;
constexpr int kLengthDelimited = 2;
constexpr int kFixed32 = 5;

// 依据 prescription.proto 手工拼一段"字段全覆盖"的字节。
std::vector<std::uint8_t> manual_wire() {
  std::vector<std::uint8_t> out;

  put_tag(out, 1, kVarint);  // schema_version = 9
  put_varint(out, 9);

  put_tag(out, 2, kVarint);  // passthrough = true
  put_varint(out, 1);

  put_tag(out, 3, kFixed32);  // replay_gain_db = 1.5
  put_f32(out, 1.5f);

  put_tag(out, 4, kFixed32);  // preamp_db = -2.0
  put_f32(out, -2.0f);

  std::vector<std::uint8_t> band;  // 单个 PeqBand：high-shelf，8000Hz，+3dB，Q=0.5
  put_tag(band, 1, kVarint);
  put_varint(band, static_cast<std::uint64_t>(FilterType::kHighShelf));
  put_tag(band, 2, kVarint);
  put_varint(band, 1);
  put_tag(band, 3, kFixed32);
  put_f32(band, 8000.0f);
  put_tag(band, 4, kFixed32);
  put_f32(band, 3.0f);
  put_tag(band, 5, kFixed32);
  put_f32(band, 0.5f);

  put_tag(out, 5, kLengthDelimited);
  put_varint(out, band.size());
  out.insert(out.end(), band.begin(), band.end());

  put_tag(out, 6, kFixed32);  // width = 1.25
  put_f32(out, 1.25f);

  put_tag(out, 7, kFixed32);  // bass_db = -4.0
  put_f32(out, -4.0f);

  put_tag(out, 8, kFixed32);  // treble_db = 3.0
  put_f32(out, 3.0f);

  put_tag(out, 9, kFixed32);  // crossfeed = 0.5
  put_f32(out, 0.5f);

  put_tag(out, 10, kVarint);  // limiter_enabled = true
  put_varint(out, 1);
  put_tag(out, 11, kFixed32);  // limiter_threshold_db = -2.0
  put_f32(out, -2.0f);
  put_tag(out, 12, kFixed32);  // loudness_amount = 0.75
  put_f32(out, 0.75f);
  put_tag(out, 13, kVarint);  // mono_mode = RIGHT (3)
  put_varint(out, 3);
  put_tag(out, 14, kFixed32);  // balance = 0.5
  put_f32(out, 0.5f);
  put_tag(out, 15, kVarint);  // dither_enabled = true
  put_varint(out, 1);
  return out;
}

}  // namespace

TEST(prescription_codec_roundtrip_preserves_every_field) {
  const Prescription original = make_full();
  const std::vector<std::uint8_t> bytes = folia::model::encode_prescription(original);

  Prescription decoded;  // 默认构造：缺省字段应保留中性默认值
  CHECK(folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));
  CHECK(decoded == original);

  // q 曾经在手写 JNI 里被丢掉；这里显式再确认一次
  CHECK_NEAR(decoded.peq[0].q, 1.1f, 1e-6);
  CHECK_NEAR(decoded.peq[2].q, 0.6f, 1e-6);
}

TEST(prescription_codec_reads_wire_by_proto_field_numbers) {
  const std::vector<std::uint8_t> bytes = manual_wire();
  Prescription decoded;
  CHECK(folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));

  CHECK_EQ(decoded.schema_version, std::uint32_t{9});
  CHECK(decoded.passthrough);
  CHECK_NEAR(decoded.replay_gain_db, 1.5f, 1e-6);
  CHECK_NEAR(decoded.preamp_db, -2.0f, 1e-6);
  CHECK_NEAR(decoded.width, 1.25f, 1e-6);
  CHECK_NEAR(decoded.bass_db, -4.0f, 1e-6);
  CHECK_NEAR(decoded.treble_db, 3.0f, 1e-6);
  CHECK_NEAR(decoded.crossfeed, 0.5f, 1e-6);
  CHECK(decoded.limiter_enabled);
  CHECK_NEAR(decoded.limiter_threshold_db, -2.0f, 1e-6);
  CHECK_NEAR(decoded.loudness_amount, 0.75f, 1e-6);
  CHECK(decoded.mono_mode == MonoMode::kRight);
  CHECK_NEAR(decoded.balance, 0.5f, 1e-6);
  CHECK(decoded.dither_enabled);
  CHECK_EQ(static_cast<int>(decoded.peq_count), 1);
  CHECK(decoded.peq[0].type == FilterType::kHighShelf);
  CHECK(decoded.peq[0].enabled);
  CHECK_NEAR(decoded.peq[0].freq_hz, 8000.0f, 1e-3);
  CHECK_NEAR(decoded.peq[0].gain_db, 3.0f, 1e-6);
  CHECK_NEAR(decoded.peq[0].q, 0.5f, 1e-6);
}

TEST(prescription_codec_absent_fields_keep_neutral_defaults) {
  // 只发一个 schema_version，其余字段全部缺省：必须还原成"中性直通"，
  // 而不是被 proto3 的零值语义冲成 passthrough=false / width=0。
  std::vector<std::uint8_t> bytes;
  put_tag(bytes, 1, kVarint);
  put_varint(bytes, 1);

  Prescription decoded;
  CHECK(folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));
  CHECK(decoded.passthrough);
  CHECK_NEAR(decoded.width, 1.0f, 1e-6);
  CHECK_NEAR(decoded.preamp_db, 0.0f, 1e-6);
  CHECK_EQ(static_cast<int>(decoded.peq_count), 0);
  // 新增字段缺省也必须是中性（向前兼容：旧字节流读出新配方不染色）
  CHECK(!decoded.limiter_enabled);
  CHECK_NEAR(decoded.limiter_threshold_db, -1.0f, 1e-6);
  CHECK_NEAR(decoded.loudness_amount, 0.0f, 1e-6);
  CHECK(decoded.mono_mode == MonoMode::kStereo);
  CHECK_NEAR(decoded.balance, 0.0f, 1e-6);
  CHECK(!decoded.dither_enabled);
}

TEST(prescription_codec_skips_unknown_fields) {
  // 模拟"新版多发了一些字段"：旧解码器必须原样跳过，仍读对已知字段。
  std::vector<std::uint8_t> bytes;
  put_tag(bytes, 99, kVarint);
  put_varint(bytes, 123456);
  put_tag(bytes, 100, kFixed64);
  for (int i = 0; i < 8; ++i) bytes.push_back(0xAB);
  put_tag(bytes, 101, kLengthDelimited);
  put_varint(bytes, 3);
  bytes.push_back('x');
  bytes.push_back('y');
  bytes.push_back('z');
  put_tag(bytes, 6, kFixed32);
  put_f32(bytes, 1.75f);

  Prescription decoded;
  CHECK(folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));
  CHECK_NEAR(decoded.width, 1.75f, 1e-6);
}

TEST(prescription_codec_caps_oversized_band_count) {
  std::vector<std::uint8_t> bytes;

  std::vector<std::uint8_t> band;
  put_tag(band, 1, kVarint);
  put_varint(band, static_cast<std::uint64_t>(FilterType::kPeak));
  put_tag(band, 3, kFixed32);
  put_f32(band, 1000.0f);

  for (int i = 0; i < folia::model::kMaxPeqBands + 3; ++i) {
    put_tag(bytes, 5, kLengthDelimited);
    put_varint(bytes, band.size());
    bytes.insert(bytes.end(), band.begin(), band.end());
  }

  Prescription decoded;
  CHECK(folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));
  CHECK_EQ(static_cast<int>(decoded.peq_count), folia::model::kMaxPeqBands);
}

TEST(prescription_codec_rejects_truncated_payload) {
  // 截在 replay_gain_db（field 3, fixed32）的 4 字节中间：
  // 只发 tag + 2 字节，解码器读 fixed32 时必须判定越界并拒绝。
  std::vector<std::uint8_t> bytes;
  put_tag(bytes, 3, kFixed32);
  bytes.push_back(0x00);
  bytes.push_back(0x00);

  Prescription decoded;
  CHECK(!folia::model::decode_prescription(bytes.data(), bytes.size(), decoded));
}

TEST(prescription_codec_writes_float_little_endian) {
  // crossfeed（field 9, fixed32）的 1.0f IEEE 位是 0x3F800000，小端即 00 00 80 3F。
  // 按字段号扫描定位，而不是假设它在字节流末尾——末尾字段可能随配方扩展而改变。
  Prescription p;
  p.crossfeed = 1.0f;
  const std::vector<std::uint8_t> bytes = folia::model::encode_prescription(p);
  bool found = false;
  for (std::size_t i = 0; i + 4 < bytes.size(); ++i) {
    const std::uint64_t key = bytes[i];
    if (key == ((9u << 3) | kFixed32)) {
      CHECK_EQ(bytes[i + 1], std::uint8_t{0x00});
      CHECK_EQ(bytes[i + 2], std::uint8_t{0x00});
      CHECK_EQ(bytes[i + 3], std::uint8_t{0x80});
      CHECK_EQ(bytes[i + 4], std::uint8_t{0x3F});
      found = true;
      break;
    }
  }
  CHECK(found);
}
