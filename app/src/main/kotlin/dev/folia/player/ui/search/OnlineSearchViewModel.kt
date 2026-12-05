package dev.folia.player.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.OnlineProviderError
import dev.folia.domain.model.OnlineSong
import dev.folia.domain.repository.OnlineMusicFacade
import dev.folia.domain.repository.OnlineMusicProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 在线搜索的薄壳：只调 [OnlineMusicFacade]，不 import 任何具体平台。
 *
 * 搜索输入用 300ms 防抖 + 取消上一个任务：在线接口对每个按键都发一次请求，
 * 既慢又容易被限流（`rate-limited` 是契约里真实存在的错误码）。
 */
@HiltViewModel
class OnlineSearchViewModel @Inject constructor(
    private val facade: OnlineMusicFacade,
) : ViewModel() {

    data class UiState(
        val query: String = "",
        val loading: Boolean = false,
        val songs: List<OnlineSong> = emptyList(),
        val error: String? = null,
        /** 当前搜的平台 id，空 = 还没选（用第一个可用平台）。 */
        val providerId: String = "",
        /** 翻页用：平台还有更多时点「加载更多」。 */
        val nextOffset: Int? = null,
        val loadingMore: Boolean = false,
    )

    /** 已注册且支持搜索的平台；空 = 当前没有任何在线音源可用。 */
    val providers: List<OnlineMusicProvider> = facade.providers().filter { it.capabilities.search }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    /** 切平台：同一个关键词在新平台重搜一次。 */
    fun selectProvider(providerId: String) {
        searchJob?.cancel()
        _state.value = _state.value.copy(providerId = providerId, songs = emptyList(), nextOffset = null)
        val query = _state.value.query
        if (query.isNotBlank()) search(query, force = true)
    }

    /** 往下翻一页。 */
    fun loadMore() {
        val current = _state.value
        val offset = current.nextOffset ?: return
        if (current.loading || current.loadingMore) return
        val provider = providers.firstOrNull { it.id == (current.providerId.ifBlank { providers.first().id }) } ?: return
        _state.value = current.copy(loadingMore = true)
        viewModelScope.launch {
            runCatching { facade.searchSongs(provider.id, current.query, limit = PAGE_SIZE, offset = offset) }
                .onSuccess { page ->
                    _state.value = _state.value.copy(
                        loadingMore = false,
                        songs = _state.value.songs + page.items,
                        nextOffset = page.nextOffset.takeIf { page.hasMore },
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        loadingMore = false,
                        error = error.message ?: "加载更多失败",
                    )
                }
        }
    }

    fun search(query: String, force: Boolean = false) {
        val trimmed = query.trim()
        if (!force && trimmed == _state.value.query && searchJob?.isActive == true) return
        searchJob?.cancel()
        if (trimmed.isEmpty()) {
            _state.value = UiState(providerId = _state.value.providerId)
            return
        }
        val provider = providers.firstOrNull { it.id == _state.value.providerId } ?: providers.firstOrNull()
        if (provider == null) {
            _state.value = UiState(query = trimmed, error = "没有可用的在线音源")
            return
        }
        _state.value = _state.value.copy(
            query = trimmed,
            providerId = provider.id,
            loading = true,
            error = null,
            songs = emptyList(),
            nextOffset = null,
        )
        searchJob = viewModelScope.launch {
            delay(300)
            try {
                val page = facade.searchSongs(provider.id, trimmed, limit = PAGE_SIZE, offset = 0)
                _state.value = _state.value.copy(
                    loading = false,
                    songs = page.items,
                    nextOffset = page.nextOffset.takeIf { page.hasMore },
                )
            } catch (error: OnlineProviderError) {
                _state.value = _state.value.copy(loading = false, songs = emptyList(), error = error.message)
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    songs = emptyList(),
                    error = error.message ?: "在线搜索失败",
                )
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 30
    }
}
