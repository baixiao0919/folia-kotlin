package dev.folia.player.ui.screen.command

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.folia.domain.model.AppCommand
import dev.folia.domain.model.CommandSearch
import dev.folia.player.ui.kit.foliaTap
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.theme.LocalReducedMotion

/** 命令 + 它真正要做的事。UI 只发意图，动作由调用方注入（见 `AppNav` 的组装）。 */
@Immutable
data class CommandEntry(
    val command: AppCommand,
    val run: () -> Unit,
)

/**
 * 命令面板（契约 01 号 command-palette）。
 *
 * Android 没有 Cmd+K，入口放在**播放页 Chrome 的「命令」按钮**与**首页标题长按**：
 * 触屏用户不需要记快捷键，但仍需要一个"什么都能找到"的地方。
 *
 * 只显示 [entries] 里真实存在的命令；搜不到就是没有，不做"敬请期待"的占位项。
 */
@Composable
fun CommandPalette(
    entries: List<CommandEntry>,
    onDismiss: () -> Unit,
) {
    val colors = FoliaTheme.colors
    val reducedMotion = LocalReducedMotion.current
    var query by remember { mutableStateOf("") }
    val results = remember(entries, query) {
        CommandSearch.filter(entries.map { it.command }, query)
            .mapNotNull { command -> entries.firstOrNull { it.command.id == command.id } }
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .foliaTap(onClick = onDismiss),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .padding(top = 88.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(FoliaRadius.window))
                    .background(colors.window)
                    .border(1.dp, colors.line2, RoundedCornerShape(FoliaRadius.window))
                    // 吃掉点击，避免点到卡片上时把面板关掉
                    .foliaTap(onClick = {}),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(Modifier.weight(1f).padding(horizontal = FoliaSpacing.md)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索命令、设置、页面…",
                                color = colors.textTertiary,
                                fontSize = FoliaType.rowEmphasis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = colors.primary, fontSize = FoliaType.rowEmphasis),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    results.firstOrNull()?.let {
                                        it.run()
                                        onDismiss()
                                    }
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                    }
                    Text(
                        text = "${results.size}",
                        color = colors.textTertiary,
                        fontSize = FoliaType.tag,
                    )
                }

                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

                if (results.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "没有这条命令",
                            color = colors.textTertiary,
                            fontSize = FoliaType.row,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        contentPadding = PaddingValues(vertical = FoliaSpacing.xs),
                    ) {
                        items(results, key = { it.command.id }) { entry ->
                            val index = results.indexOf(entry)
                            val showSection = index == 0 || results[index - 1].command.section != entry.command.section
                            Column {
                                if (showSection) {
                                    Text(
                                        text = entry.command.section,
                                        color = colors.textTertiary,
                                        fontSize = FoliaType.tag,
                                        modifier = Modifier.padding(
                                            start = FoliaSpacing.lg,
                                            top = FoliaSpacing.sm,
                                            bottom = 2.dp,
                                        ),
                                    )
                                }
                                CommandRow(
                                    command = entry.command,
                                    onClick = {
                                        entry.run()
                                        onDismiss()
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(FoliaSpacing.xs))
                Text(
                    text = if (reducedMotion) "点一条执行" else "点一条执行 · 回车执行第一条",
                    color = colors.textTertiary,
                    fontSize = FoliaType.tag,
                    modifier = Modifier.padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
                )
            }
        }
    }
}

@Composable
private fun CommandRow(command: AppCommand, onClick: () -> Unit) {
    val colors = FoliaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .foliaTap(onClick = onClick)
            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = command.title,
                color = colors.primary,
                fontSize = FoliaType.rowEmphasis,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (command.detail.isNotEmpty()) {
                Text(
                    text = command.detail,
                    color = colors.textTertiary,
                    fontSize = FoliaType.tag,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardReturn,
            contentDescription = null,
            tint = colors.textTertiary.copy(alpha = 0.5f),
            modifier = Modifier.size(14.dp),
        )
    }
}
