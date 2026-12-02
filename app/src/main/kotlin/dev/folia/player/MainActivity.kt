package dev.folia.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackStatus
import dev.folia.player.service.PlaybackService
import dev.folia.player.ui.PlayerScreen
import dev.folia.player.ui.PlayerViewModel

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
                PlayerScreen(viewModel = viewModel)
            }
        }
    }
}
