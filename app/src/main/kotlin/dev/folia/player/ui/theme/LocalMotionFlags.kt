package dev.folia.player.ui.theme

import androidx.compose.runtime.compositionLocalOf

/**
 * 「降低集合变形动画」开关（契约 23 号动画性能组 `reduce_motion_collection_morph`）。
 *
 * 与全局 [LocalReducedMotion] 分开：这一项只影响 grid 集合页的级联入场与移形换影，
 * 不该连带把控件微动效也停掉。
 */
val LocalReducedMorph = compositionLocalOf { false }

/**
 * 「降低转场覆盖动画」开关（契约 23 号 `reduce_motion_transition_overlay`）。
 *
 * 只影响跨层转场：缝内容翻转、集合页进出层淡入淡出。控件本身的微动效不受它控制。
 */
val LocalReducedTransitionOverlay = compositionLocalOf { false }
