package dev.folia.domain.model

/**
 * 胶囊右侧两个可定制槽位的动作清单（契约 20 号 §4.1）。
 *
 * 键名、默认值与动作 id 原样沿用 sonnet 的跨层合同：
 * `folia-sonnet/src/types/playerControlSlots.ts`。这里只放「是什么」，不放图标与 handler——
 * 图标属于 UI 层、handler 属于播放页，domain 不依赖它们。
 */
enum class PlayerControlSlotAction(val key: String, val label: String) {
    LOOP("loop", "循环模式"),
    PREV("prev", "上一首"),
    NEXT("next", "下一首"),
    SHUFFLE("shuffle", "随机播放"),
    LIKE("like", "喜爱"),
    LYRICS_TIMELINE("lyrics-timeline", "歌词进度"),
    VOLUME("volume", "音量"),
    QUEUE("queue", "播放队列"),
    SONG_WALL("song-wall", "歌曲墙"),
    SLEEP_TIMER("sleep-timer", "定时关闭"),
    LOCATE("locate", "定位当前歌曲"),
    ;

    companion object {
        /** 默认主槽位：循环模式（契约 20 号 §4.1）。 */
        val DEFAULT_PRIMARY = LOOP

        /** 默认副槽位：歌词时间轴（契约 20 号 §4.1）。 */
        val DEFAULT_SECONDARY = LYRICS_TIMELINE

        /** 持久化键（原样沿用 sonnet）。 */
        const val KEY_PRIMARY = "player_control_slot_primary"
        const val KEY_SECONDARY = "player_control_slot_secondary"

        /** 键 → 动作；非法/空值返回 null（调用方决定回退到哪个默认）。 */
        fun fromKey(value: String?): PlayerControlSlotAction? =
            entries.firstOrNull { it.key == value }

        /** 键 → 动作；非法值回退到 [fallback]。 */
        fun resolve(value: String?, fallback: PlayerControlSlotAction): PlayerControlSlotAction =
            fromKey(value) ?: fallback
    }
}
