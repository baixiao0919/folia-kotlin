package dev.folia.player.ui.theme

import androidx.compose.runtime.compositionLocalOf

/**
 * 「降低动态效果」开关（契约 18 号 §4.4 / 23 号动画性能组）。
 *
 * 由 `MainActivity` 依据设置注入：翻牌波次改 0.18s 淡化、磁贴不再错峰、整层不倾斜。
 * 组件用默认参数读它，避免每个调用点都往上穿一层参数。
 */
val LocalReducedMotion = compositionLocalOf { false }
