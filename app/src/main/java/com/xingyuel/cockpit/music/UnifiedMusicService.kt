package com.xingyuel.cockpit.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xingyuel.cockpit.MainActivity

/**
 * 全局唯一 Media3 / ExoPlayer 后台播放服务
 * - 切后台、息屏、打开高德地图/360 时持续不断播
 * - 开启 WAKE_MODE_NETWORK + 前台媒体通知，彻底防止后台播放一段时间被系统休眠/断流停止
 * - 自动处理车载 AudioFocus（导航播报/语音唤醒压低音量或暂停）
 * - 支持按音源动态注入 Referer / User-Agent 请求头（B站音频不报 403）
 */
class UnifiedMusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var isForegroundActive = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(NeteaseMusicProvider.DESKTOP_UA)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(UnifiedMusicController.currentUsageConst(this))
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttrs, audioAttrs.usage == C.USAGE_MEDIA)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        runCatching {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "binz:music_bg_lock").apply {
                setReferenceCounted(false)
            }
        }

        player = exo
        mediaSession = MediaSession.Builder(this, exo).build()
        UnifiedMusicController.attachServicePlayer(this, exo, httpFactory)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val st = UnifiedMusicController.state.value
        val title = st.currentTrack?.title ?: "Binz 统一音乐播放器"
        val artist = st.currentTrack?.artist ?: "后台播放服务运行中"
        if (!isForegroundActive) {
            promoteForeground(title, artist, st.isPlaying)
        }
        return START_STICKY
    }

    fun updatePlaybackNotification(title: String, artist: String, isPlaying: Boolean) {
        if (isPlaying) {
            runCatching { wakeLock?.takeIf { !it.isHeld }?.acquire(4 * 60 * 60 * 1000L) }
            if (!isForegroundActive) {
                promoteForeground(title, artist, true)
            } else {
                runCatching {
                    val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID, buildNotification(title, artist, true))
                }
            }
        } else {
            runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
            runCatching {
                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildNotification(title, artist, false))
            }
        }
    }

    private fun promoteForeground(title: String, artist: String, isPlaying: Boolean) {
        runCatching {
            startForeground(NOTIF_ID, buildNotification(title, artist, isPlaying))
            isForegroundActive = true
        }
    }

    private fun buildNotification(title: String, artist: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { "Binz 统一音乐播放器" })
            .setContentText(
                if (isPlaying) "${artist.ifBlank { "正在播放" }} · 后台不断播"
                else "${artist.ifBlank { "已暂停" }}"
            )
            .setContentIntent(pi)
            .setOngoing(isPlaying)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Binz 音乐后台播放",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持网易云/B站音频在后台持续播放不中断"
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(ch)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exo = player
        if (exo == null || !exo.playWhenReady || exo.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        UnifiedMusicController.detachServicePlayer()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "binz_music_playback"
        private const val NOTIF_ID = 1707
    }
}
