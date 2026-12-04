package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约 01 号 command-palette：命令搜索的过滤与排序。 */
class AppCommandTest {

    private val commands = listOf(
        AppCommand("play", "播放 / 暂停", "播放", "切换当前曲目的播放状态", listOf("pause", "toggle")),
        AppCommand("next", "下一首", "播放", "跳到队列里的下一首", listOf("skip", "next")),
        AppCommand("lattice", "打开队列拼贴", "导航", "把当前队列铺成海报墙", listOf("lattice", "wall", "拼贴")),
        AppCommand("theme-dark", "切换到深色", "外观", "强制深色主题", listOf("dark", "midnight")),
        AppCommand("scan", "重新扫描曲库", "资料库", "重新读取设备上的音频文件", listOf("refresh", "rescan")),
    )

    @Test
    fun `空查询按原顺序返回全部`() {
        assertEquals(commands, CommandSearch.filter(commands, ""))
        assertEquals(commands, CommandSearch.filter(commands, "   "))
    }

    @Test
    fun `标题前缀排在标题包含之前`() {
        val result = CommandSearch.filter(commands, "播放")
        assertEquals("play", result.first().id)
    }

    @Test
    fun `关键词与英文别名都能命中`() {
        assertEquals("lattice", CommandSearch.filter(commands, "wall").first().id)
        assertEquals("play", CommandSearch.filter(commands, "toggle").first().id)
    }

    @Test
    fun `多词必须同时命中`() {
        assertEquals(listOf("lattice"), CommandSearch.filter(commands, "队列 海报").map { it.id })
        assertTrue(CommandSearch.filter(commands, "队列 深色").isEmpty())
    }

    @Test
    fun `说明文字也能搜到`() {
        assertEquals("scan", CommandSearch.filter(commands, "音频文件").first().id)
    }

    @Test
    fun `不匹配返回空表`() {
        assertTrue(CommandSearch.filter(commands, "量子力学").isEmpty())
    }
}
