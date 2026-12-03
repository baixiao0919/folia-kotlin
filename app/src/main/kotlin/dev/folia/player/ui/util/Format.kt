package dev.folia.player.ui.util

/** 时间格式化公共工具（红线 B11：单处实现，全站复用）。 */

/** `mm:ss`，超过 1 小时则 `h:mm:ss`。 */
fun formatClock(millis: Long): String {
    val total = (millis / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/** `m:ss`（原版迷你播放条的单行时间样式）。 */
fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
