package dev.folia.engine

import dev.folia.domain.model.FilterType
import dev.folia.domain.model.MonoMode
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kotlin 侧 protobuf 编码的契约测试。
 *
 * 与 C++ `test_prescription_codec.cc` 用同一套字段号（1..9）。这里用一个独立的
 * 最小解析器按字段号读回，锁住 Kotlin 编码器的字段号与字节序——防止有人改了
 * Kotlin 的字段号，而 C++ 那侧金标测试因为不经过 Kotlin 而发现不了。
 */
class PrescriptionCodecTest {

    @Test
    fun encodes_all_new_fields_by_proto_number() {
        val p = Prescription(
            passthrough = false,
            replayGainDb = 1.5f,
            preampDb = -2f,
            width = 1.25f,
            bassDb = -4f,
            trebleDb = 3f,
            crossfeed = 0.5f,
            limiterEnabled = true,
            limiterThresholdDb = -3.5f,
            loudnessAmount = 0.7f,
            monoMode = MonoMode.LEFT,
            balance = -0.4f,
            ditherEnabled = true,
        )
        val fields = parse(PrescriptionCodec.encode(p))

        assertEquals(1.5f, fields.fixed32(3)!!, 1e-6f)   // replay_gain_db
        assertEquals(-2f, fields.fixed32(4)!!, 1e-6f)    // preamp_db
        assertEquals(1.25f, fields.fixed32(6)!!, 1e-6f)  // width
        assertEquals(-4f, fields.fixed32(7)!!, 1e-6f)    // bass_db
        assertEquals(3f, fields.fixed32(8)!!, 1e-6f)     // treble_db
        assertEquals(0.5f, fields.fixed32(9)!!, 1e-6f)   // crossfeed
        assertEquals(1L, fields.varint(10)!!)            // limiter_enabled
        assertEquals(-3.5f, fields.fixed32(11)!!, 1e-6f) // limiter_threshold_db
        assertEquals(0.7f, fields.fixed32(12)!!, 1e-6f)  // loudness_amount
        assertEquals(MonoMode.LEFT.ordinal.toLong(), fields.varint(13)!!) // mono_mode
        assertEquals(-0.4f, fields.fixed32(14)!!, 1e-6f) // balance
        assertEquals(1L, fields.varint(15)!!)            // dither_enabled
        assertEquals(0L, fields.varint(2)!!)             // passthrough = false
    }

    @Test
    fun encodes_peq_band_fields() {
        val p = Prescription(
            peq = listOf(
                PeqBand(type = FilterType.HIGH_SHELF, enabled = true, freqHz = 8000f, gainDb = 3f, q = 0.5f),
            ),
        )
        val fields = parse(PrescriptionCodec.encode(p))
        val band = parse(fields.lengthDelimited(5)!!)

        assertEquals(FilterType.HIGH_SHELF.ordinal.toLong(), band.varint(1)!!)
        assertEquals(1L, band.varint(2)!!)
        assertEquals(8000f, band.fixed32(3)!!, 1e-3f)
        assertEquals(3f, band.fixed32(4)!!, 1e-6f)
        assertEquals(0.5f, band.fixed32(5)!!, 1e-6f)
    }

    @Test
    fun schema_version_and_passthrough_are_varints() {
        val p = Prescription(passthrough = true)
        val fields = parse(PrescriptionCodec.encode(p))
        assertEquals(1L, fields.varint(1)!!)  // schema_version = 1
        assertEquals(1L, fields.varint(2)!!)  // passthrough = true
    }

    // ---- 独立最小 proto 解析器：不复用生产代码，才能当契约的第三方锚点 ----

    private class Fields {
        private val byNumber = mutableMapOf<Int, Pair<Int, Any>>()

        fun put(number: Int, wire: Int, value: Any) {
            byNumber[number] = wire to value
        }

        fun varint(number: Int): Long? =
            byNumber[number]?.takeIf { it.first == WIRE_VARINT }?.second as? Long

        fun fixed32(number: Int): Float? =
            byNumber[number]?.takeIf { it.first == WIRE_FIXED32 }?.second as? Float

        fun lengthDelimited(number: Int): ByteArray? =
            byNumber[number]?.takeIf { it.first == WIRE_LEN }?.second as? ByteArray
    }

    private fun parse(bytes: ByteArray): Fields {
        val fields = Fields()
        var pos = 0
        while (pos < bytes.size) {
            val key = readVarint(bytes, pos)
            pos = key.second
            val number = (key.first ushr 3).toInt()
            when (val wire = (key.first and 0x7).toInt()) {
                WIRE_VARINT -> {
                    val v = readVarint(bytes, pos)
                    pos = v.second
                    fields.put(number, wire, v.first)
                }
                WIRE_FIXED32 -> {
                    assertTrue(pos + 4 <= bytes.size)
                    val bits = (bytes[pos].toInt() and 0xFF) or
                        ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                        ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                        ((bytes[pos + 3].toInt() and 0xFF) shl 24)
                    pos += 4
                    fields.put(number, wire, java.lang.Float.intBitsToFloat(bits))
                }
                WIRE_LEN -> {
                    val len = readVarint(bytes, pos)
                    pos = len.second
                    val size = len.first.toInt()
                    assertTrue(pos + size <= bytes.size)
                    val payload = bytes.copyOfRange(pos, pos + size)
                    pos += size
                    fields.put(number, wire, payload)
                }
                else -> throw AssertionError("unexpected wire type $wire")
            }
        }
        return fields
    }

    private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
        var value = 0L
        var shift = 0
        var pos = start
        while (pos < bytes.size && shift < 64) {
            val b = bytes[pos++].toInt() and 0xFF
            value = value or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return value to pos
            shift += 7
        }
        throw AssertionError("truncated varint")
    }

    private companion object {
        const val WIRE_VARINT = 0
        const val WIRE_FIXED32 = 5
        const val WIRE_LEN = 2
    }
}
