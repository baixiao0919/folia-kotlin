package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 主题数据的契约闸：守住"一套数据 = 一个主题"的单一真源。 */
class FoliaThemeTest {

    @Test
    fun `builtin themes are one dark one light`() {
        assertEquals(2, FoliaTheme.ALL.size)
        assertEquals(1, FoliaTheme.ALL.count { it.isDark })
        assertEquals(1, FoliaTheme.ALL.count { !it.isDark })
    }

    @Test
    fun `theme ids are unique`() {
        val ids = FoliaTheme.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `byId resolves known theme and falls back safely`() {
        assertEquals(FoliaTheme.DAYLIGHT, FoliaTheme.byId("daylight"))
        assertEquals(FoliaTheme.MIDNIGHT, FoliaTheme.byId("midnight"))
        assertEquals(FoliaTheme.MIDNIGHT, FoliaTheme.byId("nonexistent"))
    }

    @Test
    fun `two themes have distinct backgrounds`() {
        assertNotEquals(FoliaTheme.MIDNIGHT.background, FoliaTheme.DAYLIGHT.background)
    }

    @Test
    fun `theme mode parses from stored id with safe fallback`() {
        assertEquals(ThemeMode.DARK, ThemeMode.fromId("DARK"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromId("LIGHT"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromId("SYSTEM"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromId("garbage"))
    }

    @Test
    fun `dark theme uses dark background`() {
        // ARGB 高字节是 alpha，低 24 位是 RGB；深色主题的 RGB 应偏暗
        val rgb = FoliaTheme.MIDNIGHT.background and 0x00FFFFFF
        val brightness = ((rgb shr 16 and 0xFF) + (rgb shr 8 and 0xFF) + (rgb and 0xFF)) / 3
        assertTrue(brightness < 40)
    }
}
