package dev.folia.player.di

import android.content.Context
import android.net.Uri
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.folia.data.DataStorePresetRepository
import dev.folia.data.MediaStoreMusicLibrary
import dev.folia.domain.model.Track
import dev.folia.domain.repository.MusicLibrary
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.PresetRepository
import dev.folia.engine.EnginePlayer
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

    private fun openTrackFd(context: Context, track: Track): Int = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(track.uri), "r")?.detachFd() ?: -1
    }.getOrDefault(-1)
}
