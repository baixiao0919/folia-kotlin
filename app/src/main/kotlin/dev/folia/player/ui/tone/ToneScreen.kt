package dev.folia.player.ui.tone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }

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
                        text = "简单与高级共享同一份配方，切换不丢参数",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { confirmReset = true }) { Text("重置") }
            }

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

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("恢复默认？") },
            text = { Text("直通开启、清空所有 EQ 段、宽度回到 100%。") },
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
