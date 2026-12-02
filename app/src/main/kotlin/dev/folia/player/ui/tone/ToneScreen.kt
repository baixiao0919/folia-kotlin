package dev.folia.player.ui.tone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.SchemeLibrary
import dev.folia.player.tone.ToneViewModel

/**
 * 调音页外壳：只负责"在哪一层"和把同一个 ViewModel 分发给两个无状态面板。
 * 两个面板之间没有任何引用——共享状态靠同一份 [ToneViewModel.state]，
 * 不是靠互相调用，所以以后加第二、第三个层也不会长成网。
 */
@Composable
fun ToneScreen(
    onBack: () -> Unit,
    viewModel: ToneViewModel = hiltViewModel(),
) {
    val prescription by viewModel.state.collectAsStateWithLifecycle()
    val library by viewModel.schemes.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<SchemeDialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 12.dp, top = 28.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text("←") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "调音",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "多套方案自由切换，参数互不影响",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { confirmReset = true }) { Text("重置") }
            }

            SchemeBar(
                library = library,
                menuOpen = menuOpen,
                onMenuOpenChange = { menuOpen = it },
                onSelect = viewModel::selectScheme,
                onCreate = {
                    dialog = SchemeDialog.Create(
                        suggested = SchemeLibrary.defaultSchemeName(library.schemes.size + 1),
                    )
                },
                onRename = { dialog = SchemeDialog.Rename(library.active.id, library.active.name) },
                onDelete = { dialog = SchemeDialog.Delete(library.active.id, library.active.name) },
            )

            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("简单") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("高级") },
                )
            }

            when (tab) {
                0 -> SimpleTonePanel(
                    prescription = prescription,
                    onEdit = viewModel::dispatch,
                    onOpenAdvanced = { tab = 1 },
                    modifier = Modifier.weight(1f),
                )

                else -> AdvancedTonePanel(
                    prescription = prescription,
                    onEdit = viewModel::dispatch,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    when (val current = dialog) {
        null -> Unit

        is SchemeDialog.Create -> NameDialog(
            title = "新建方案",
            initial = current.suggested,
            confirmLabel = "创建",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                viewModel.createScheme(name)
                dialog = null
            },
        )

        is SchemeDialog.Rename -> NameDialog(
            title = "重命名方案",
            initial = current.currentName,
            confirmLabel = "保存",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                viewModel.renameScheme(current.id, name)
                dialog = null
            },
        )

        is SchemeDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("删除方案？") },
            text = { Text("「${current.name}」及其全部调音参数将被删除，无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteScheme(current.id)
                        dialog = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text("取消") }
            },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("恢复默认？") },
            text = { Text("直通开启、清空所有 EQ 段、宽度回到 100%。只影响当前方案。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.reset()
                        confirmReset = false
                    },
                ) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("取消") }
            },
        )
    }
}

/** 方案条：横向 chip 列表 + 新建 + 当前方案的溢出菜单。 */
@Composable
private fun SchemeBar(
    library: SchemeLibrary,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        library.schemes.forEach { scheme ->
            val active = scheme.id == library.active.id
            Button(
                onClick = { if (!active) onSelect(scheme.id) },
                colors = if (active) {
                    ButtonDefaults.filledTonalButtonColors()
                } else {
                    ButtonDefaults.outlinedButtonColors()
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.padding(end = 8.dp),
            ) {
                Text(
                    text = scheme.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
            }
        }

        TextButton(onClick = onCreate) { Text("＋ 新建") }

        Box {
            TextButton(onClick = { onMenuOpenChange(true) }) { Text("⋯") }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { onMenuOpenChange(false) },
            ) {
                DropdownMenuItem(
                    text = { Text("重命名当前方案") },
                    onClick = {
                        onMenuOpenChange(false)
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("删除当前方案") },
                    enabled = library.schemes.size > 1,
                    onClick = {
                        onMenuOpenChange(false)
                        onDelete()
                    },
                )
            }
        }
    }
}

/** 新建/重命名共用的单行输入框对话框；名称规范化交给 [SchemeLibrary.sanitizeName]。 */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    val cleaned = SchemeLibrary.sanitizeName(text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(SchemeLibrary.MAX_NAME_LENGTH) },
                singleLine = true,
                label = { Text("方案名") },
                supportingText = { Text("最多 ${SchemeLibrary.MAX_NAME_LENGTH} 个字符") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(cleaned) },
                enabled = cleaned.isNotEmpty(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 方案相关的模态框；创建/重命名共用输入框，删除单独确认。 */
private sealed interface SchemeDialog {
    data class Create(val suggested: String) : SchemeDialog
    data class Rename(val id: String, val currentName: String) : SchemeDialog
    data class Delete(val id: String, val name: String) : SchemeDialog
}
