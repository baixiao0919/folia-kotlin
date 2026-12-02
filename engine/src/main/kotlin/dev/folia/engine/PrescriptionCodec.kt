package dev.folia.engine

import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription

/**
 * Prescription → protobuf(proto3) 线格式。
 *
 * 与 C++ 侧 `model/prescription_codec.cc`、契约 `engine/proto/prescription.proto`
 * 三处必须保持同一套字段号。字段号在此写死（1..15），任何重编号都要同时改三方；
 * C++ 单测 `prescription_codec_reads_wire_by_proto_field_numbers` 是这道契约的闸。
 *
 * 只做编码：解码只在引擎侧发生（音频线程永远不解析字节），
 * 避免同一份协议在两端各写一遍解析器而产生分歧。
 */
internal object PrescriptionCodec {

    /** 与 proto 的 schema_version 对应；升级字段语义时递增。 */
    private const val SCHEMA_VERSION = 1L

    /** 与 C++ model::kMaxPeqBands 对齐；超出部分不发送，避免两端对"段数"理解不一致。 */
    private const val MAX_PEQ_BANDS = 10

    fun encode(prescription: Prescription): ByteArray {
        val out = ByteSink()
        out.varintField(FIELD_SCHEMA_VERSION, SCHEMA_VERSION)
        out.varintField(FIELD_PASSTHROUGH, if (prescription.passthrough) 1L else 0L)
        out.fixed32Field(FIELD_REPLAY_GAIN, prescription.replayGainDb)
        out.fixed32Field(FIELD_PREAMP, prescription.preampDb)
        prescription.peq.take(MAX_PEQ_BANDS).forEach { band ->
            out.messageField(FIELD_PEQ, encodeBand(band))
        }
        out.fixed32Field(FIELD_WIDTH, prescription.width)
        out.fixed32Field(FIELD_BASS_DB, prescription.bassDb)
        out.fixed32Field(FIELD_TREBLE_DB, prescription.trebleDb)
        out.fixed32Field(FIELD_CROSSFEED, prescription.crossfeed)
        out.varintField(FIELD_LIMITER_ENABLED, if (prescription.limiterEnabled) 1L else 0L)
        out.fixed32Field(FIELD_LIMITER_THRESHOLD_DB, prescription.limiterThresholdDb)
        out.fixed32Field(FIELD_LOUDNESS_AMOUNT, prescription.loudnessAmount)
        out.varintField(FIELD_MONO_MODE, prescription.monoMode.ordinal.toLong())
        out.fixed32Field(FIELD_BALANCE, prescription.balance)
        out.varintField(FIELD_DITHER_ENABLED, if (prescription.ditherEnabled) 1L else 0L)
        return out.toByteArray()
    }

    private fun encodeBand(band: PeqBand): ByteArray {
        val out = ByteSink()
        out.varintField(BAND_TYPE, band.type.ordinal.toLong())
        out.varintField(BAND_ENABLED, if (band.enabled) 1L else 0L)
        out.fixed32Field(BAND_FREQ_HZ, band.freqHz)
        out.fixed32Field(BAND_GAIN_DB, band.gainDb)
        out.fixed32Field(BAND_Q, band.q)
        return out.toByteArray()
    }

    // ---- prescription.proto 字段号（单一契约，改这里必须同步 proto 与 C++） ----
    private const val FIELD_SCHEMA_VERSION = 1
    private const val FIELD_PASSTHROUGH = 2
    private const val FIELD_REPLAY_GAIN = 3
    private const val FIELD_PREAMP = 4
    private const val FIELD_PEQ = 5
    private const val FIELD_WIDTH = 6
    private const val FIELD_BASS_DB = 7
    private const val FIELD_TREBLE_DB = 8
    private const val FIELD_CROSSFEED = 9
    private const val FIELD_LIMITER_ENABLED = 10
    private const val FIELD_LIMITER_THRESHOLD_DB = 11
    private const val FIELD_LOUDNESS_AMOUNT = 12
    private const val FIELD_MONO_MODE = 13
    private const val FIELD_BALANCE = 14
    private const val FIELD_DITHER_ENABLED = 15

    // PeqBand 内部字段号
    private const val BAND_TYPE = 1
    private const val BAND_ENABLED = 2
    private const val BAND_FREQ_HZ = 3
    private const val BAND_GAIN_DB = 4
    private const val BAND_Q = 5

    private const val WIRE_VARINT = 0
    private const val WIRE_LENGTH_DELIMITED = 2
    private const val WIRE_FIXED32 = 5

    /** 最小字节写入器：只覆盖本协议用到的三种 wire type。 */
    private class ByteSink {
        private val buffer = java.io.ByteArrayOutputStream(64)

        fun varintField(field: Int, value: Long) {
            putTag(field, WIRE_VARINT)
            putVarint(value)
        }

        fun fixed32Field(field: Int, value: Float) {
            putTag(field, WIRE_FIXED32)
            val bits = value.toRawBits()
            buffer.write(bits and 0xFF)
            buffer.write((bits ushr 8) and 0xFF)
            buffer.write((bits ushr 16) and 0xFF)
            buffer.write((bits ushr 24) and 0xFF)
        }

        fun messageField(field: Int, message: ByteArray) {
            putTag(field, WIRE_LENGTH_DELIMITED)
            putVarint(message.size.toLong())
            buffer.write(message)
        }

        private fun putTag(field: Int, wireType: Int) {
            putVarint((field.toLong() shl 3) or wireType.toLong())
        }

        private fun putVarint(input: Long) {
            var value = input
            while (true) {
                val byte = (value and 0x7F).toInt()
                value = value ushr 7
                if (value == 0L) {
                    buffer.write(byte)
                    return
                }
                buffer.write(byte or 0x80)
            }
        }

        fun toByteArray(): ByteArray = buffer.toByteArray()
    }
}
