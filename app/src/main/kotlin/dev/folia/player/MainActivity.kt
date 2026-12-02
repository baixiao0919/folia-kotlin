package dev.folia.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackStatus
import dev.folia.player.service.PlaybackService
import dev.folia.player.ui.PlayerScreen
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.tone.ToneScreen

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()

            // 前台服务只为"后台继续响"而存在：第一次真正播放时才拉起来，
            // 避免一进 App 就挂一条常驻通知。
            LaunchedEffect(snapshot.status) {
                if (snapshot.status == PlaybackStatus.PLAYING) PlaybackService.start(this@MainActivity)
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF7FA6FF),
                    background = Color(0xFF0B0D12),
                    surface = Color(0xFF0B0D12),
                    surfaceVariant = Color(0xFF1A1E27),
                ),
            ) {
                // 只用两个目的地，没必要为此引入导航库；
                // 以后加页面时这里换成一个 route 表即可，页面本身仍互不引用。
                var screen by rememberSaveable { mutableStateOf(Screen.Player) }
                when (screen) {
                    Screen.Player -> PlayerScreen(
                        viewModel = viewModel,
                        onOpenTone = { screen = Screen.Tone },
                    )

                    Screen.Tone -> ToneScreen(onBack = { screen = Screen.Player })
                }
            }
        }
    }
}

/** 顶层目的地；页面之间只通过回调通信，互不持有对方。 */
private enum class Screen { Player, Tone }
