#include "model/prescription_codec.h"

#include <cstring>

namespace folia::model {
namespace {

// ---- proto3 wire types -----------------------------------------------------
enum WireType : std::uint8_t {
  kVarint = 0,
  kFixed64 = 1,
  kLengthDelimited = 2,
  kFixed32 = 5,
};

// ---- 写 -------------------------------------------------------------------

void put_varint(std::vector<std::uint8_t>& out, std::uint64_t value) {
  while (value >= 0x80) {
    out.push_back(static_cast<std::uint8_t>((value & 0x7F) | 0x80));
    value >>= 7;
  }
  out.push_back(static_cast<std::uint8_t>(value));
}

void put_tag(std::vector<std::uint8_t>& out, int field, WireType type) {
  put_varint(out, (static_cast<std::uint64_t>(field) << 3) | static_cast<std::uint8_t>(type));
}

void put_fixed32(std::vector<std::uint8_t>& out, float value) {
  std::uint32_t bits = 0;
  std::memcpy(&bits, &value, sizeof(bits));
  for (int i = 0; i < 4; ++i) {
    out.push_back(static_cast<std::uint8_t>((bits >> (8 * i)) & 0xFF));
  }
}

// ---- 读 -------------------------------------------------------------------

bool read_varint(const std::uint8_t* data, std::size_t size, std::size_t& pos,
                 std::uint64_t& value) {
  value = 0;
  int shift = 0;
  while (pos < size && shift < 64) {
    const std::uint8_t byte = data[pos++];
    value |= static_cast<std::uint64_t>(byte & 0x7F) << shift;
    if ((byte & 0x80) == 0) return true;
    shift += 7;
  }
  return false;  // 截断或超长 varint
}

bool read_fixed32(const std::uint8_t* data, std::size_t size, std::size_t& pos, float& value) {
  if (pos + 4 > size) return false;
  std::uint32_t bits = 0;
  for (int i = 0; i < 4; ++i) {
    bits |= static_cast<std::uint32_t>(data[pos + i]) << (8 * i);
  }
  pos += 4;
  std::memcpy(&value, &bits, sizeof(value));
  return true;
}

// 跳过未知字段：旧版必须能安然越过新版新增的任何字段。
bool skip_field(const std::uint8_t* data, std::size_t size, std::size_t& pos, WireType type) {
  switch (type) {
    case kVarint: {
      std::uint64_t ignored = 0;
      return read_varint(data, size, pos, ignored);
    }
    case kFixed64:
      if (pos + 8 > size) return false;
      pos += 8;
      return true;
    case kLengthDelimited: {
      std::uint64_t length = 0;
      if (!read_varint(data, size, pos, length)) return false;
      if (length > size - pos) return false;
      pos += static_cast<std::size_t>(length);
      return true;
    }
    case kFixed32:
      if (pos + 4 > size) return false;
      pos += 4;
      return true;
    default:
      return false;  // groups 在 proto3 中不会出现
  }
}

// 解析单个 PeqBand 消息体；只覆盖线上字段，缺省字段保留 PeqBand 的默认值。
bool decode_band(const std::uint8_t* data, std::size_t size, PeqBand& band) {
  std::size_t pos = 0;
  while (pos < size) {
    std::uint64_t key = 0;
    if (!read_varint(data, size, pos, key)) return false;
    const int field = static_cast<int>(key >> 3);
    const auto wire = static_cast<WireType>(key & 0x07);
    switch (field) {
      case 1: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        if (value <= static_cast<std::uint64_t>(FilterType::kHighPass)) {
          band.type = static_cast<FilterType>(static_cast<std::uint8_t>(value));
        }
        break;
      }
      case 2: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        band.enabled = value != 0;
        break;
      }
      case 3: {
        if (!read_fixed32(data, size, pos, band.freq_hz)) return false;
        break;
      }
      case 4: {
        if (!read_fixed32(data, size, pos, band.gain_db)) return false;
        break;
      }
      case 5: {
        if (!read_fixed32(data, size, pos, band.q)) return false;
        break;
      }
      default:
        if (!skip_field(data, size, pos, wire)) return false;
        break;
    }
  }
  return true;
}

}  // namespace

std::vector<std::uint8_t> encode_prescription(const Prescription& in) {
  std::vector<std::uint8_t> out;
  const int count = in.peq_count < kMaxPeqBands ? in.peq_count : kMaxPeqBands;
  out.reserve(48 + static_cast<std::size_t>(count) * 24);

  put_tag(out, 1, kVarint);
  put_varint(out, in.schema_version);

  put_tag(out, 2, kVarint);
  put_varint(out, in.passthrough ? 1 : 0);

  put_tag(out, 3, kFixed32);
  put_fixed32(out, in.replay_gain_db);

  put_tag(out, 4, kFixed32);
  put_fixed32(out, in.preamp_db);

  for (int i = 0; i < count; ++i) {
    const PeqBand& band = in.peq[i];
    std::vector<std::uint8_t> message;
    message.reserve(28);

    put_tag(message, 1, kVarint);
    put_varint(message, static_cast<std::uint8_t>(band.type));
    put_tag(message, 2, kVarint);
    put_varint(message, band.enabled ? 1 : 0);
    put_tag(message, 3, kFixed32);
    put_fixed32(message, band.freq_hz);
    put_tag(message, 4, kFixed32);
    put_fixed32(message, band.gain_db);
    put_tag(message, 5, kFixed32);
    put_fixed32(message, band.q);

    put_tag(out, 5, kLengthDelimited);
    put_varint(out, message.size());
    out.insert(out.end(), message.begin(), message.end());
  }

  put_tag(out, 6, kFixed32);
  put_fixed32(out, in.width);

  put_tag(out, 7, kFixed32);
  put_fixed32(out, in.bass_db);

  put_tag(out, 8, kFixed32);
  put_fixed32(out, in.treble_db);

  put_tag(out, 9, kFixed32);
  put_fixed32(out, in.crossfeed);

  put_tag(out, 10, kVarint);
  put_varint(out, in.limiter_enabled ? 1 : 0);

  put_tag(out, 11, kFixed32);
  put_fixed32(out, in.limiter_threshold_db);

  put_tag(out, 12, kFixed32);
  put_fixed32(out, in.loudness_amount);

  put_tag(out, 13, kVarint);
  put_varint(out, static_cast<std::uint8_t>(in.mono_mode));

  put_tag(out, 14, kFixed32);
  put_fixed32(out, in.balance);

  put_tag(out, 15, kVarint);
  put_varint(out, in.dither_enabled ? 1 : 0);

  return out;
}

bool decode_prescription(const std::uint8_t* data, std::size_t size, Prescription& out) {
  if (data == nullptr) return size == 0;

  std::size_t pos = 0;
  int band_count = 0;
  while (pos < size) {
    std::uint64_t key = 0;
    if (!read_varint(data, size, pos, key)) return false;
    const int field = static_cast<int>(key >> 3);
    const auto wire = static_cast<WireType>(key & 0x07);
    switch (field) {
      case 1: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        out.schema_version = static_cast<std::uint32_t>(value);
        break;
      }
      case 2: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        out.passthrough = value != 0;
        break;
      }
      case 3: {
        if (!read_fixed32(data, size, pos, out.replay_gain_db)) return false;
        break;
      }
      case 4: {
        if (!read_fixed32(data, size, pos, out.preamp_db)) return false;
        break;
      }
      case 5: {
        std::uint64_t length = 0;
        if (!read_varint(data, size, pos, length)) return false;
        if (length > size - pos) return false;
        const std::size_t message_size = static_cast<std::size_t>(length);
        // 超出上限的段直接跳过（与 encode 侧夹取一致），不视为错误。
        if (band_count < kMaxPeqBands) {
          PeqBand band;  // 每段从默认值起，保证缺省 q/freq 不被清零
          if (!decode_band(data + pos, message_size, band)) return false;
          out.peq[band_count++] = band;
        }
        pos += message_size;
        break;
      }
      case 6: {
        if (!read_fixed32(data, size, pos, out.width)) return false;
        break;
      }
      case 7: {
        if (!read_fixed32(data, size, pos, out.bass_db)) return false;
        break;
      }
      case 8: {
        if (!read_fixed32(data, size, pos, out.treble_db)) return false;
        break;
      }
      case 9: {
        if (!read_fixed32(data, size, pos, out.crossfeed)) return false;
        break;
      }
      case 10: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        out.limiter_enabled = value != 0;
        break;
      }
      case 11: {
        if (!read_fixed32(data, size, pos, out.limiter_threshold_db)) return false;
        break;
      }
      case 12: {
        if (!read_fixed32(data, size, pos, out.loudness_amount)) return false;
        break;
      }
      case 13: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        if (value <= static_cast<std::uint64_t>(MonoMode::kRight)) {
          out.mono_mode = static_cast<MonoMode>(static_cast<std::uint8_t>(value));
        }
        break;
      }
      case 14: {
        if (!read_fixed32(data, size, pos, out.balance)) return false;
        break;
      }
      case 15: {
        std::uint64_t value = 0;
        if (!read_varint(data, size, pos, value)) return false;
        out.dither_enabled = value != 0;
        break;
      }
      default:
        if (!skip_field(data, size, pos, wire)) return false;
        break;
    }
  }

  // repeated 字段的 proto3 语义：未出现即空表。out 以默认构造为起点时可安全覆盖。
  out.peq_count = static_cast<std::uint8_t>(band_count);
  return true;
}

}  // namespace folia::model
