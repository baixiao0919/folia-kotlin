package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约 17 号 §4.2：颜色算法纯函数单测（JVM 100% 覆盖）。 */
class ThemeColorMathTest {

    @Test
    fun parseAndToHex_roundTrip() {
        assertEquals(0xFF0000, ThemeColorMath.parse("#FF0000"))
        assertEquals(0xFF0000, ThemeColorMath.parse("ff0000"))
        assertEquals(0xFF0000, ThemeColorMath.parse("#F00"))
        assertEquals("#FF0000", ThemeColorMath.toHex(0xFF0000))
        assertEquals(0, ThemeColorMath.parse("nope"))
    }

    @Test
    fun mixHex_endpointsAndMidpoint() {
        assertEquals("#000000", ThemeColorMath.mixHex("#000000", "#FFFFFF", 0f))
        assertEquals("#FFFFFF", ThemeColorMath.mixHex("#000000", "#FFFFFF", 1f))
        assertTrue(ThemeColorMath.approxEquals("#7F7F7F", ThemeColorMath.mixHex("#000000", "#FFFFFF", 0.5f), 1))
    }

    @Test
    fun contrastRatio_blackWhiteIsMax() {
        val ratio = ThemeColorMath.contrastRatio("#000000", "#FFFFFF")
        assertTrue(ratio > 20.9 && ratio < 21.1)
        assertEquals(1.0, ThemeColorMath.contrastRatio("#123456", "#123456"), 0.0001)
    }

    @Test
    fun rgbToHsl_primaryColors() {
        val (h, s, l) = ThemeColorMath.rgbToHsl(0xFF0000)
        assertEquals(0.0, h, 0.001)
        assertEquals(1.0, s, 0.001)
        assertEquals(0.5, l, 0.001)
    }

    @Test
    fun hslToRgb_roundTripPrimary() {
        assertTrue(ThemeColorMath.approxEquals("#FF0000", ThemeColorMath.toHex(ThemeColorMath.hslToRgb(0.0, 1.0, 0.5)), 1))
        assertTrue(ThemeColorMath.approxEquals("#00FF00", ThemeColorMath.toHex(ThemeColorMath.hslToRgb(120.0, 1.0, 0.5)), 1))
        assertTrue(ThemeColorMath.approxEquals("#0000FF", ThemeColorMath.toHex(ThemeColorMath.hslToRgb(240.0, 1.0, 0.5)), 1))
    }

    @Test
    fun adjustLightness_meetsContrastOnLightBackground() {
        // 中灰字压在白底上看不清，调整后应达到 AA（4.5）。
        val adjusted = ThemeColorMath.adjustLightnessForContrast("#888888", "#FFFFFF", 4.5)
        assertTrue(ThemeColorMath.contrastRatio(adjusted, "#FFFFFF") >= 4.5)
        // 已经是深色，保持不变。
        val kept = ThemeColorMath.adjustLightnessForContrast("#111111", "#FFFFFF", 4.5)
        assertEquals("#111111", kept)
    }

    @Test
    fun adjustLightness_meetsContrastOnDarkBackground() {
        val adjusted = ThemeColorMath.adjustLightnessForContrast("#555555", "#000000", 4.5)
        assertTrue(ThemeColorMath.contrastRatio(adjusted, "#000000") >= 4.5)
    }

    @Test
    fun oklchRoundTrip_isApproximatelyStable() {
        val rgb = ThemeColorMath.parse("#3366CC")
        val oklch = ThemeColorMath.rgbToOklch(rgb)
        val back = ThemeColorMath.oklchToRgb(oklch)
        assertTrue(ThemeColorMath.approxEquals("#3366CC", ThemeColorMath.toHex(back), 2))
    }

    @Test
    fun adjustOklch_meetsContrast() {
        val adjusted = ThemeColorMath.adjustOklchLightnessForContrast("#888888", "#FFFFFF", 4.5)
        assertTrue(ThemeColorMath.contrastRatio(adjusted, "#FFFFFF") >= 4.5)
    }
}
