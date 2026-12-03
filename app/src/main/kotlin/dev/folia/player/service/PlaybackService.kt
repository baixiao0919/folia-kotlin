package dev.folia.player.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.repository.PlayerController
import dev.folia.player.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 前台服务：只做三件"进程被系统降权后仍然要成立"的事
 *  1) 让音频线程在后台继续跑（前台服务是前提）；
 *  2) 把播放状态同步到 MediaSession（通知栏/锁屏/蓝牙/耳机键都走它）；
 *  3) 把系统侧的命令转发给 PlayerController。
 *
 * 它不持有播放逻辑：真正的队列与解码都在 [PlayerController] 里。
 */
@AndroidEntryPoint
class PlaybackService : Service() {

    @Inject
    lateinit var player: PlayerController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSessionCompat
    private lateinit var notifications: NotificationManager
    private lateinit var audioManager: AudioManager
    private var isForeground = false

    // 来电/别的播放器抢焦点时必须让路；短暂丢失（导航播报）结束后再自动续播
    private var resumeOnFocusGain = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                player.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                resumeOnFocusGain = player.snapshot.value.status == PlaybackStatus.PLAYING
                player.pause()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnFocusGain) player.play()
                resumeOnFocusGain = false
            }
        }
    }
    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setOnAudioFocusChangeListener(focusListener)
            .setWillPauseWhenDucked(false)
            .build()
    }

    // 快照每秒变 20 次；只有"真正变了的东西"才值得跨进程同步（省电，也免得通知栏闪烁）
    private var lastTrackId: String? = null
    private var lastStatus: PlaybackStatus? = null
    private var lastSyncedPositionMs: Long = -1
    private var lastRepeatMode: RepeatMode? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)
        createChannel()
        session = MediaSessionCompat(this, SESSION_TAG).apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = player.play()
                override fun onPause() = player.pause()
                override fun onSkipToNext() = player.next()
                override fun onSkipToPrevious() = player.previous()
                override fun onSeekTo(pos: Long) = player.seekTo(pos)
                override fun onStop() = player.pause()
                override fun onSetRepeatMode(repeatMode: Int) = player.setRepeatMode(repeatModeOf(repeatMode))
            })
            setMediaButtonReceiver(
                MediaButtonReceiver.buildMediaButtonPendingIntent(
                    this@PlaybackService,
                    PlaybackStateCompat.ACTION_PLAY_PAUSE,
                ),
            )
            isActive = true
        }
        scope.launch {
            player.snapshot.collectLatest { snapshot -> render(snapshot) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> player.toggle()
            ACTION_NEXT -> player.next()
            ACTION_PREVIOUS -> player.previous()
            // 耳机线控：由系统广播进到这里，再交给当前会话
            else -> if (intent != null) MediaButtonReceiver.handleIntent(session, intent)
        }
        // 前台服务必须在 5s 内挂上通知：用当前快照立刻起，之后由 render() 更新。
        // Android 12+ 对"后台启动前台服务"有硬限制，失败时不能让整个进程跟着崩——
        // 播放在服务里，服务没起来最多是"切后台被回收"，不该反过来杀掉正在放的音乐。
        isForeground = runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(player.snapshot.value))
            true
        }.getOrDefault(false)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        audioManager.abandonAudioFocusRequest(focusRequest)
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    private fun render(snapshot: PlaybackSnapshot) {
        val track = snapshot.currentTrack
        val trackChanged = track?.id != lastTrackId
        if (trackChanged) {
            lastTrackId = track?.id
            session.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track?.title ?: "Folia")
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track?.displaySubtitle.orEmpty())
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, snapshot.durationMs)
                    .build(),
            )
        }

        if (snapshot.repeatMode != lastRepeatMode) {
            lastRepeatMode = snapshot.repeatMode
            session.setRepeatMode(repeatModeCompatOf(snapshot.repeatMode))
        }

        // 锁屏进度需要跟随；但拖动/跳转之外的连续推进每秒同步一次就够了
        val statusChanged = snapshot.status != lastStatus
        val drift = snapshot.positionMs - lastSyncedPositionMs
        if (statusChanged || drift >= POSITION_SYNC_INTERVAL_MS || drift < 0) {
            lastSyncedPositionMs = snapshot.positionMs
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackStateCompat.ACTION_SEEK_TO or
                            PlaybackStateCompat.ACTION_PLAY or
                            PlaybackStateCompat.ACTION_PAUSE,
                    )
                    .setState(playbackStateOf(snapshot.status), snapshot.positionMs, 1f)
                    .build(),
            )
        }

        if (statusChanged) {
            lastStatus = snapshot.status
            syncAudioFocus(snapshot.status)
        }
        if (statusChanged || trackChanged) {
            if (snapshot.status == PlaybackStatus.PLAYING && !isForeground) {
                isForeground = runCatching {
                    startForeground(NOTIFICATION_ID, buildNotification(snapshot))
                    true
                }.getOrDefault(false)
            }
            if (snapshot.status != PlaybackStatus.IDLE) {
                runCatching { notifications.notify(NOTIFICATION_ID, buildNotification(snapshot)) }
            }
        }
    }

    private fun syncAudioFocus(status: PlaybackStatus) {
        if (status == PlaybackStatus.PLAYING) {
            audioManager.requestAudioFocus(focusRequest)
        } else if (status == PlaybackStatus.PAUSED || status == PlaybackStatus.ENDED) {
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    private fun buildNotification(snapshot: PlaybackSnapshot): Notification {
        val track = snapshot.currentTrack
        val playing = snapshot.status == PlaybackStatus.PLAYING
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(track?.title ?: "Folia")
            .setContentText(track?.displaySubtitle ?: "未在播放")
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous,
                "上一首",
                serviceIntent(ACTION_PREVIOUS),
            )
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "暂停" else "播放",
                serviceIntent(ACTION_TOGGLE),
            )
            .addAction(
                android.R.drawable.ic_media_next,
                "下一首",
                serviceIntent(ACTION_NEXT),
            )
            .setStyle(
                MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun serviceIntent(action: String): PendingIntent = PendingIntent.getService(
        this,
        action.hashCode(),
        Intent(this, PlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "播放",
            NotificationManager.IMPORTANCE_LOW,  // LOW：不出提示音、不弹横幅，只常在通知栏
        ).apply { setShowBadge(false) }
        notifications.createNotificationChannel(channel)
    }

    private fun playbackStateOf(status: PlaybackStatus): Int = when (status) {
        PlaybackStatus.PLAYING -> PlaybackStateCompat.STATE_PLAYING
        PlaybackStatus.PAUSED -> PlaybackStateCompat.STATE_PAUSED
        PlaybackStatus.PREPARING -> PlaybackStateCompat.STATE_BUFFERING
        PlaybackStatus.ENDED -> PlaybackStateCompat.STATE_STOPPED
        PlaybackStatus.ERROR -> PlaybackStateCompat.STATE_ERROR
        PlaybackStatus.IDLE -> PlaybackStateCompat.STATE_NONE
    }

    private fun repeatModeOf(mode: Int): RepeatMode = when (mode) {
        PlaybackStateCompat.REPEAT_MODE_ALL -> RepeatMode.ALL
        PlaybackStateCompat.REPEAT_MODE_ONE -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }

    private fun repeatModeCompatOf(mode: RepeatMode): Int = when (mode) {
        RepeatMode.ALL -> PlaybackStateCompat.REPEAT_MODE_ALL
        RepeatMode.ONE -> PlaybackStateCompat.REPEAT_MODE_ONE
        RepeatMode.OFF -> PlaybackStateCompat.REPEAT_MODE_NONE
    }

    companion object {
        private const val CHANNEL_ID = "folia.playback"
        private const val SESSION_TAG = "Folia"
        private const val NOTIFICATION_ID = 1001
        private const val POSITION_SYNC_INTERVAL_MS = 1000L
        const val ACTION_TOGGLE = "dev.folia.player.TOGGLE"
        const val ACTION_NEXT = "dev.folia.player.NEXT"
        const val ACTION_PREVIOUS = "dev.folia.player.PREVIOUS"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
        }
    }
}
