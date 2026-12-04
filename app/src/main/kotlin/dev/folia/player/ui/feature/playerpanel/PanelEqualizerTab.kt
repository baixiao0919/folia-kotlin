package dev.folia.player.ui.feature.playerpanel

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.model.TonePreset
import dev.folia.domain.tone.ToneLimits
import dev.folia.player.tone.ToneViewModel
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.kit.FoliaToggle
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.tone.EqCurveEditor
import kotlin.math.roundToInt

/**
 * 均衡器页签：播放页里的「快速 PEQ」。
 *
 * 与调音页共用同一个 [ToneViewModel]（Hilt 的 Activity 作用域），因此面板里拖一个节点，
 * 调音页里看到的就是同一条曲线——不存在第二份 EQ 状态。
 *
 * 这里只放「听感层面最常动的东西」：曲线、预设、逐段启停/删除、增益。
 * 频率与 Q 的精细调整交给曲线拖拽与调音页的高级层，避免在 400dp 的面板里塞满滑条。
 */
@Composable
fun PanelEqualizerTab(
    onOpenTone: () -> Unit,
    modifier: Modifier = Modifier,
    toneViewModel: ToneViewModel = hiltViewModel(),
) {
    val colors = FoliaTheme.colors
    val prescription by toneViewModel.state.collectAsStateWithLifecycle()
    val enabledBands = remember(prescription) { prescription.peq.count { it.enabled } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(FoliaSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "参数均衡",
                color = colors.primary,
                fontSize = FoliaType.row,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$enabledBands/${prescription.peq.size} 段 · 上限 ${ToneLimits.MAX_PEQ_BANDS}",
                color = colors.textTertiary,
                fontSize = FoliaType.tag,
            )
        }

        // 曲线本身就是控件：拖动节点同时改频率与增益（一次原子的 MoveBand）。
        EqCurveEditor(
            prescription = prescription,
            onEdit = toneViewModel::dispatch,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.xs),
        ) {
            TonePreset.entries.forEach { preset ->
                FoliaTextButton(
                    text = preset.label,
                    onClick = { toneViewModel.dispatch(ToneEdit.ApplyPreset(preset)) },
                    color = colors.textSecondary,
                )
            }
        }

        if (prescription.peq.isEmpty()) {
            Text(
                text = "还没有 EQ 段。拖动曲线上的空位或在调音页「添加」一段，改动立即生效。",
                color = colors.textTertiary,
                fontSize = FoliaType.tag,
                lineHeight = FoliaType.tagLineHeight,
            )
        } else {
            prescription.peq.forEachIndexed { index, band ->
                BandRow(
                    index = index,
                    label = bandLabel(index, band.type.name, band.freqHz, band.gainDb),
                    enabled = band.enabled,
                    onEnabled = { toneViewModel.dispatch(ToneEdit.SetBandEnabled(index, it)) },
                    onRemove = { toneViewModel.dispatch(ToneEdit.RemoveBand(index)) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            FoliaTextButton(
                text = if (prescription.peq.size >= ToneLimits.MAX_PEQ_BANDS) "已达上限" else "+ 添加一段",
                onClick = { toneViewModel.dispatch(ToneEdit.AddBand()) },
                enabled = prescription.peq.size < ToneLimits.MAX_PEQ_BANDS,
                color = colors.accent,
            )
            Spacer(Modifier.weight(1f))
            FoliaTextButton(text = "完整调音", onClick = onOpenTone, color = colors.textSecondary)
        }

        Text(
            text = "曲线由 EqResponse 按与引擎相同的 biquad 公式计算：屏幕上看到的就是实际频响。",
            color = colors.textTertiary,
            fontSize = FoliaType.tag,
            lineHeight = FoliaType.tagLineHeight,
        )
    }
}

@Composable
private fun BandRow(
    index: Int,
    label: String,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FoliaRadius.md))
            .background(colors.primary.copy(alpha = if (enabled) 0.07f else 0.03f))
            .padding(start = FoliaSpacing.sm, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (enabled) colors.primary else colors.textTertiary,
            fontSize = FoliaType.tag,
            modifier = Modifier.weight(1f),
        )
        FoliaToggle(checked = enabled, onCheckedChange = onEnabled)
        Spacer(Modifier.width(2.dp))
        FoliaTextButton(text = "删除", onClick = onRemove, color = colors.textTertiary)
    }
}

private fun bandLabel(index: Int, type: String, freqHz: Float, gainDb: Float): String {
    val typeLabel = when (type) {
        "LOW_SHELF" -> "低架"
        "HIGH_SHELF" -> "高架"
        "LOW_PASS" -> "低通"
        "HIGH_PASS" -> "高通"
        else -> "峰值"
    }
    val freq = if (freqHz >= 1000f) {
        "${"%.1f".format(freqHz / 1000f)}k"
    } else {
        "${freqHz.roundToInt()}"
    }
    val sign = if (gainDb > 0f) "+" else ""
    return "${index + 1} · $typeLabel · $freq Hz · $sign${"%.1f".format(gainDb)} dB"
}
