package dev.folia.player.ui.settings

import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.folia.domain.model.AlbumPalette
import dev.folia.domain.model.ThemeMode
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.SettingsRepository
import dev.folia.domain.repository.ThemeRepository
import dev.folia.player.integration.CoverLoader
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 主题的唯一持有者：读偏好、写偏好，UI 只做投影。
 *
 * 除「深/浅模式」外，还负责**按歌曲自动切主题**（契约 23 号外观组）：
 *  - `auto_switch_song_theme` 总开关；
 *  - `auto_generate_song_theme` 允许为本曲生成（我们只有"封面取色"这一种真实生成方式）；
 *  - `theme_generation_source = cover` 时从封面取色（`ai` 来源未接，不伪造）；
 *  - `prefer_custom_theme` + `theme_preset = custom` 时让位给用户自定义主题。
 *
 * 取色结果是 `#RRGGBB`；UI 层把它作为 [dev.folia.domain.model.FoliaTheme.accent] 覆盖，
 * 不写回 DataStore——切歌就该跟着变，不是永久改掉用户的主题。
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val repo: ThemeRepository,
    private val player: PlayerController,
    private val coverLoader: CoverLoader,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val mode: StateFlow<ThemeMode> = repo.mode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ThemeMode.SYSTEM,
    )

    private val _dynamicAccent = MutableStateFlow<String?>(null)

    /** 当前曲目生成的强调色；null = 用内置主题。 */
    val dynamicAccent: StateFlow<String?> = _dynamicAccent.asStateFlow()

    init {
        val albumId = player.snapshot
            .map { it.currentTrack?.albumId ?: -1L }
            .distinctUntilChanged()
        viewModelScope.launch {
            combine(albumId, settings.values) { id, values -> id to values }
                .debounce(SETTINGS_SETTLE_MS)
                .collectLatest { (id, values) ->
                    _dynamicAccent.value = resolveAccent(id, values)
                }
        }
    }

    fun setMode(mode: ThemeMode) = viewModelScope.launch { repo.setMode(mode) }

    private suspend fun resolveAccent(albumId: Long, values: Map<String, String>): String? {
        if (values["auto_switch_song_theme"] != "true") return null
        if (values["auto_generate_song_theme"] != "true") return null
        if (values["theme_generation_source"] != "cover") return null
        if (values["prefer_custom_theme"] == "true" && values["theme_preset"] == "custom") return null
        if (albumId < 0) return null

        // 64px 足够取色：再大只是浪费解码时间，颜色分布不变。
        val bitmap = coverLoader.load(albumId, 64) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return AlbumPalette.extract(pixels, darkTheme = isDarkNow())
    }

    private fun isDarkNow(): Boolean {
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return when (mode.value) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
    }

    private companion object {
        /** 设置与切歌可能同一帧到达，等一拍再算，避免连续滑动设置时反复取色。 */
        const val SETTINGS_SETTLE_MS = 160L
    }
}
