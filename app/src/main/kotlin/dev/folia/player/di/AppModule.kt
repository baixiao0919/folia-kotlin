package dev.folia.player.di

import android.content.Context
import android.net.Uri
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.folia.data.DataStorePresetRepository
import dev.folia.data.DataStoreThemeRepository
import dev.folia.data.MediaStoreMusicLibrary
import dev.folia.domain.model.Track
import dev.folia.domain.repository.MusicLibrary
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.PresetRepository
import dev.folia.domain.repository.ThemeRepository
import dev.folia.domain.tone.ToneController
import dev.folia.domain.tone.ToneSession
import dev.folia.engine.EnginePlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * 组装点：整个工程里唯一知道"接口 → 具体实现"的地方。
 * 换引擎实现、换存储实现只改这里，UI 与 domain 不动。
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * URI → 文件描述符，整个工程里唯一需要 ContentResolver 的地方。
     * detachFd 之后 fd 的生命周期交给引擎（NativePlayer 负责关闭）。
     */
    @Provides
    @Singleton
    fun providePlayerController(@ApplicationContext context: Context): PlayerController =
        EnginePlayer(openFd = { track: Track -> openTrackFd(context, track) })

    @Provides
    @Singleton
    fun providePresetRepository(@ApplicationContext context: Context): PresetRepository =
        DataStorePresetRepository(context)

    @Provides
    @Singleton
    fun provideMusicLibrary(@ApplicationContext context: Context): MusicLibrary =
        MediaStoreMusicLibrary(context)

    @Provides
    @Singleton
    fun provideThemeRepository(@ApplicationContext context: Context): ThemeRepository =
        DataStoreThemeRepository(context)

    /**
     * 调音会话是"一份状态、两个视图"的唯一持有者。
     * 用进程级作用域而不是 ViewModel 作用域：离开调音页后状态与落盘都还在。
     */
    @Provides
    @Singleton
    fun provideToneController(
        player: PlayerController,
        presets: PresetRepository,
        @ApplicationScope scope: CoroutineScope,
    ): ToneController = ToneSession(player, presets, scope)

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun openTrackFd(context: Context, track: Track): Int = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(track.uri), "r")?.detachFd() ?: -1
    }.getOrDefault(-1)
}
