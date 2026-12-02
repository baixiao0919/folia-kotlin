package dev.folia.player.ui.tone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.tone.ToneLimits
import kotlin.math.roundToInt

/**
 * 简单层：无状态面板。只接收当前配方和"发意图"的函数，
 * 不持有状态、不 import ViewModel/存储/引擎——因此可独立预览与复用。
 */
@Composable
internal fun SimpleTonePanel(
    prescription: Prescription,
    onEdit: (ToneEdit) -> Unit,
    onOpenAdvanced: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        ToneSection(
            title = "原声直通",
            supporting = "开启后整条 DSP 链不参与，输出逐位等于原文件。调整任一参数会自动关闭直通。",
        ) {
            ToneToggleRow(
                title = "直通",
                supporting = if (prescription.passthrough) "当前不处理" else "当前处理中",
                checked = prescription.passthrough,
                onCheckedChange = { onEdit(ToneEdit.SetPassthrough(it)) },
            )
        }

        ToneSection(
            title = "立体声宽度",
            supporting = "100% 为原始声场，200% 更宽，0% 收成单声道。高级层看到的是同一个值。",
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
            title = "前级增益",
            supporting = "整体电平微调；正增益可能削波，建议配合 ReplayGain 使用。",
        ) {
            ToneSliderRow(
                label = "前级",
                valueText = formatDb(prescription.preampDb),
                value = prescription.preampDb,
                valueRange = ToneLimits.PREAMP_DB,
                onChange = { onEdit(ToneEdit.SetPreampDb(it)) },
            )
        }

        ToneSection(title = "高级层") {
            Text(
                text = "PEQ 共 ${prescription.peq.size} 段，其中 ${prescription.peq.count { it.enabled }} 段启用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onOpenAdvanced) { Text("去高级层逐段调整") }
        }
    }
}
