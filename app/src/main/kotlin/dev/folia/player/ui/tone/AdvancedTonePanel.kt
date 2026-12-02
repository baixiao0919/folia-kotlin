package dev.folia.player.ui.tone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.FilterType
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.tone.ToneLimits
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 高级层：同样是无状态面板，与简单层共享 [Prescription]。
 * 宽度在这里再出现一次不是重复，而是"同一份状态的两个投影"的现场证明。
 */
@Composable
internal fun AdvancedTonePanel(
    prescription: Prescription,
    onEdit: (ToneEdit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val widthPercent = prescription.widthPercent.coerceIn(
        ToneLimits.WIDTH_PERCENT.first,
        ToneLimits.WIDTH_PERCENT.last,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ToneSection(
            title = "立体声宽度",
            supporting = "与简单层是同一个字段：在任一层改，另一层立即同步。",
        ) {
            ToneSliderRow(
                label = "宽度",
                valueText = formatPercent(widthPercent),
                value = widthPercent.toFloat(),
                valueRange = ToneLimits.WIDTH_PERCENT.first.toFloat()..ToneLimits.WIDTH_PERCENT.last.toFloat(),
                onChange = { onEdit(ToneEdit.SetWidthPercent(it.roundToInt())) },
            )
        }

        ToneSection(
            title = "频率响应",
            supporting = "曲线即引擎实际频响。拖动圆点改该段的频率与增益；默认 20Hz–20kHz 对数轴，±24dB。",
        ) {
            EqCurveEditor(prescription = prescription, onEdit = onEdit)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "参数均衡 (PEQ)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${prescription.peq.size}/${ToneLimits.MAX_PEQ_BANDS}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = { onEdit(ToneEdit.AddBand()) },
                enabled = prescription.peq.size < ToneLimits.MAX_PEQ_BANDS,
            ) { Text("添加") }
        }

        if (prescription.peq.isEmpty()) {
            Text(
                text = "还没有 EQ 段。添加后拖动频率/增益/Q，改动即时生效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            prescription.peq.forEachIndexed { index, band ->
                BandEditor(index = index, band = band, onEdit = onEdit)
            }
        }
    }
}

@Composable
private fun BandEditor(
    index: Int,
    band: PeqBand,
    onEdit: (ToneEdit) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 ${index + 1} 段",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = band.enabled,
                    onCheckedChange = { onEdit(ToneEdit.SetBandEnabled(index, it)) },
                )
                TextButton(onClick = { onEdit(ToneEdit.RemoveBand(index)) }) { Text("删除") }
            }

            TypePicker(
                current = band.type,
                onSelect = { onEdit(ToneEdit.SetBandType(index, it)) },
            )

            ToneSliderRow(
                label = "频率",
                valueText = formatHz(band.freqHz),
                value = freqToSlider(band.freqHz),
                valueRange = 0f..1f,
                onChange = { onEdit(ToneEdit.SetBandFrequency(index, sliderToFreq(it))) },
            )
            ToneSliderRow(
                label = "增益",
                valueText = formatDb(band.gainDb),
                value = band.gainDb,
                valueRange = ToneLimits.BAND_GAIN_DB,
                onChange = { onEdit(ToneEdit.SetBandGain(index, it)) },
            )
            ToneSliderRow(
                label = "Q",
                valueText = formatQ(band.q),
                value = qToSlider(band.q),
                valueRange = 0f..1f,
                onChange = { onEdit(ToneEdit.SetBandQ(index, sliderToQ(it))) },
            )
        }
    }
}

@Composable
private fun TypePicker(current: FilterType, onSelect: (FilterType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(current.label()) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            FilterType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label()) },
                    onClick = {
                        onSelect(type)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun FilterType.label(): String = when (this) {
    FilterType.PEAK -> "峰值 Peak"
    FilterType.LOW_SHELF -> "低架 Low Shelf"
    FilterType.HIGH_SHELF -> "高架 High Shelf"
    FilterType.LOW_PASS -> "低通 Low Pass"
    FilterType.HIGH_PASS -> "高通 High Pass"
}

// 频率/ Q 用对数滑杆：线性滑杆在 20–20k 上几乎无法精细调低频。
private val FREQ_MIN = ToneLimits.BAND_FREQ_HZ.start
private val FREQ_MAX = ToneLimits.BAND_FREQ_HZ.endInclusive
private val FREQ_RATIO = FREQ_MAX / FREQ_MIN

private fun freqToSlider(hz: Float): Float =
    (ln(hz.coerceIn(FREQ_MIN, FREQ_MAX) / FREQ_MIN) / ln(FREQ_RATIO)).coerceIn(0f, 1f)

private fun sliderToFreq(t: Float): Float = FREQ_MIN * FREQ_RATIO.pow(t.coerceIn(0f, 1f))

private val Q_MIN = ToneLimits.BAND_Q.start
private val Q_MAX = ToneLimits.BAND_Q.endInclusive
private val Q_RATIO = Q_MAX / Q_MIN

private fun qToSlider(q: Float): Float =
    (ln(q.coerceIn(Q_MIN, Q_MAX) / Q_MIN) / ln(Q_RATIO)).coerceIn(0f, 1f)

private fun sliderToQ(t: Float): Float = Q_MIN * Q_RATIO.pow(t.coerceIn(0f, 1f))
