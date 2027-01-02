package com.xingyuel.cockpit.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.KeyEvent
import com.xingyuel.cockpit.bridge.MediaNotificationStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.random.Random

/**
 * Binz 内置统一音乐中枢（单例）
 * - 共用唯一 ExoPlayer 内核，同时驱动「完整大弹窗 / 迷你磁吸卡片 / 首页卡片 / 悬浮球 / AI 语音」
 * - 支持网易云二维码登录、日推、歌单、搜索、歌词同步、B站纯音频流记忆进度、倍速与 360 压低音量
 */
@OptIn(UnstableApi::class)
object UnifiedMusicController {
    private val failures = CoroutineExceptionHandler { _, error ->
        android.util.Log.e("UnifiedMusic", "音乐任务失败", error)
        _state.update { it.copy(isLoadingList = false, isBuffering = false, lastError = "音乐任务失败，请重试") }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + failures)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun runOnMain(block: () -> Unit) {
        fun execute() {
            try {
                block()
            } catch (error: Exception) {
                android.util.Log.e("UnifiedMusic", "播放器操作失败", error)
                _state.update { it.copy(lastError = "播放器操作失败，请重试") }
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) execute()
        else mainHandler.post { execute() }
    }

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var serviceRef: UnifiedMusicService? = null
    private var neteaseProvider: NeteaseMusicProvider? = null
    private var bilibiliProvider: BilibiliAudioProvider? = null
    private var localProvider: LocalMusicProvider? = null
    private var qqProvider: QqMusicProvider? = null

    private var player: ExoPlayer? = null
    private var httpFactory: DefaultHttpDataSource.Factory? = null
    private var tickerJob: Job? = null
    private var qrPollJob: Job? = null
    private var qqQrPollJob: Job? = null
    private var searchJob: Job? = null
    private var playJob: Job? = null
    private var inVoiceCall = false
    private var wasPlayingBeforeCall = false
    private var retriedCurrentStream = false

    // 车机内存有限，按实际占用而非张数淘汰封面。
    private val coverCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val _state = MutableStateFlow(UnifiedPlayerState())
    val state: StateFlow<UnifiedPlayerState> = _state.asStateFlow()

    // 迷你卡片停靠位置 & 上次播放断点记忆
    private const val PREFS_UI = "binz_music_ui"
    private const val KEY_MINI_X = "mini_offset_x"
    private const val KEY_MINI_Y = "mini_offset_y"
    private const val PREFS_LAST = "binz_music_last_state"
    private const val KEY_LAST_SRC = "last_src"
    private const val KEY_LAST_TRACK = "last_track"
    private const val KEY_LAST_QUEUE = "last_queue"
    private const val KEY_LAST_IDX = "last_idx"
    private const val KEY_LAST_POS = "last_pos_ms"

    @Volatile
    private var lastPersistMs = 0L

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        neteaseProvider = NeteaseMusicProvider(app).also { np ->
            np.onAuthExpired = { reason ->
                runOnMain {
                    _state.update {
                        it.copy(
                            neteaseAccount = NeteaseAccount(),
                            qrLoginState = QrLoginState(stage = QrLoginStage.EXPIRED, message = reason),
                            lastError = reason
                        )
                    }
                }
            }
        }
        bilibiliProvider = BilibiliAudioProvider(app)
        localProvider = LocalMusicProvider(app)
        qqProvider = QqMusicProvider(app).also { qp ->
            qp.onAuthExpired = { reason ->
                runOnMain {
                    _state.update {
                        it.copy(
                            qqAccount = QqAccount(),
                            qqQrLoginState = QqQrLoginState(stage = QrLoginStage.EXPIRED, message = reason),
                            lastError = reason
                        )
                    }
                }
            }
        }
        _state.update {
            it.copy(
                neteaseAccount = neteaseProvider?.getCachedAccount() ?: NeteaseAccount(),
                qqAccount = qqProvider?.getCachedAccount() ?: QqAccount()
            )
        }
        com.xingyuel.cockpit.storage.ProcessLogStore.init(app)
        restoreLastPlaybackState(app)
        ensureServiceStarted(app)
    }

    private fun trackToJson(t: TrackItem): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("album", t.album)
        put("coverUrl", t.coverUrl)
        put("durationMs", t.durationMs)
        put("source", t.sourceType.id)
        put("isVip", t.isVip)
        if (t.extra.isNotEmpty()) {
            val ex = org.json.JSONObject()
            t.extra.forEach { (k, v) -> ex.put(k, v) }
            put("extra", ex)
        }
    }

    private fun jsonToTrack(j: org.json.JSONObject): TrackItem? {
        val id = j.optString("id")
        val title = j.optString("title")
        if (id.isBlank() || title.isBlank()) return null
        val exObj = j.optJSONObject("extra")
        val exMap = buildMap {
            if (exObj != null) {
                val keys = exObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, exObj.optString(k))
                }
            }
        }
        return TrackItem(
            id = id,
            title = title,
            artist = j.optString("artist"),
            album = j.optString("album"),
            coverUrl = j.optString("coverUrl"),
            durationMs = j.optLong("durationMs", 0L),
            sourceType = SourceType.fromId(j.optString("source")),
            isVip = j.optBoolean("isVip", false),
            extra = exMap
        )
    }

    private fun playlistToJson(p: PlaylistItem): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("coverUrl", p.coverUrl)
        put("trackCount", p.trackCount)
        put("description", p.description)
        put("source", p.sourceType.id)
    }

    private fun jsonToPlaylist(j: org.json.JSONObject): PlaylistItem? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        return PlaylistItem(
            id = id,
            name = j.optString("name", "我的歌单"),
            coverUrl = j.optString("coverUrl"),
            trackCount = j.optInt("trackCount", 0),
            description = j.optString("description"),
            sourceType = SourceType.fromId(j.optString("source"))
        )
    }

    private fun encodeQueueWindow(queue: List<TrackItem>, rawIdx: Int, maxKeep: Int = 200): Pair<String, Int> {
        if (queue.isEmpty()) return "[]" to 0
        val safeRaw = rawIdx.coerceIn(0, queue.lastIndex)
        val winStart = if (queue.size <= maxKeep) 0 else (safeRaw - maxKeep / 2).coerceIn(0, queue.size - maxKeep)
        val winEnd = (winStart + maxKeep).coerceAtMost(queue.size)
        val arr = org.json.JSONArray()
        for (i in winStart until winEnd) {
            arr.put(trackToJson(queue[i]))
        }
        return arr.toString() to (safeRaw - winStart).coerceAtLeast(0)
    }

    fun persistLastPlaybackState(force: Boolean = false) = runOnMain { persistOnMain(force) }

    private fun positionFor(st: UnifiedPlayerState): Long {
        val exo = player
        return if (exo != null && exo.currentMediaItem?.mediaId == st.currentTrack?.uniqueKey) {
            exo.currentPosition.coerceAtLeast(0L)
        } else st.positionMs
    }

    private fun persistOnMain(force: Boolean) {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistMs < 4500L) return
        lastPersistMs = now
        val st = _state.value
        val cur = st.currentTrack ?: return
        if (cur.sourceType == SourceType.EXTERNAL) return
        runCatching {
            val background = st.sourceStates[cur.sourceType]?.takeIf { st.activeSource != cur.sourceType }
            val (qJson, qIdx) = encodeQueueWindow(background?.queue ?: st.queue, background?.queueIndex ?: st.queueIndex)
            val pos = positionFor(st)
            val srcId = cur.sourceType.id
            val editor = ctx.getSharedPreferences(PREFS_LAST, Context.MODE_PRIVATE).edit()
                // 全局最后活跃音源（用于上车自动续播）
                .putString(KEY_LAST_SRC, srcId)
                .putString(KEY_LAST_TRACK, trackToJson(cur).toString())
                .putString(KEY_LAST_QUEUE, qJson)
                .putInt(KEY_LAST_IDX, qIdx)
                .putLong(KEY_LAST_POS, pos)
                // 按音源分槽独立持久保存（含队列滑动窗口、精确索引与所属歌单）
                .putString("src_track_$srcId", trackToJson(cur).toString())
                .putString("src_queue_$srcId", qJson)
                .putInt("src_idx_$srcId", qIdx)
                .putLong("src_pos_$srcId", pos)
            val curPl = if (st.activeSource == cur.sourceType) st.selectedPlaylist else st.sourceStates[cur.sourceType]?.selectedPlaylist
            if (curPl != null) {
                editor.putString("src_pl_$srcId", playlistToJson(curPl).toString())
            }
            // 同步落盘内存中其他音源已有的断点记忆（避免未保存的切源断点丢失）
            st.sourceStates.forEach { (sType, tab) ->
                if (sType != SourceType.EXTERNAL && sType != cur.sourceType && tab.lastTrack != null) {
                    val sId = sType.id
                    editor.putString("src_track_$sId", trackToJson(tab.lastTrack).toString())
                    editor.putLong("src_pos_$sId", tab.lastPositionMs.coerceAtLeast(0L))
                    if (tab.selectedPlaylist != null) {
                        editor.putString("src_pl_$sId", playlistToJson(tab.selectedPlaylist).toString())
                    }
                    if (tab.queue.isNotEmpty()) {
                        val (sQJson, sQIdx) = encodeQueueWindow(tab.queue, tab.queueIndex)
                        editor.putString("src_queue_$sId", sQJson)
                        editor.putInt("src_idx_$sId", sQIdx)
                    }
                }
            }
            editor.apply()
        }
    }

    private fun restoreLastPlaybackState(ctx: Context) {
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_LAST, Context.MODE_PRIVATE)
            val srcMap = mutableMapOf<SourceType, SourceTabState>()

            // 1. 先一次性恢复所有音源各自的独立播放记录（含歌单与 200 首窗口队列及精确索引）
            listOf(SourceType.NETEASE, SourceType.QQ, SourceType.BILIBILI, SourceType.LOCAL).forEach { sType ->
                val sId = sType.id
                val tStr = prefs.getString("src_track_$sId", null) ?: return@forEach
                val t = jsonToTrack(org.json.JSONObject(tStr)) ?: return@forEach
                val qStr = prefs.getString("src_queue_$sId", null)
                val q = if (!qStr.isNullOrBlank()) {
                    val arr = org.json.JSONArray(qStr)
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { jsonToTrack(it)?.takeIf { item -> item.sourceType == sType }?.let(::add) }
                        }
                    }
                } else emptyList()
                val plStr = prefs.getString("src_pl_$sId", null)
                val pl = if (!plStr.isNullOrBlank()) runCatching { jsonToPlaylist(org.json.JSONObject(plStr)) }.getOrNull() else null
                val rawIdx = prefs.getInt("src_idx_$sId", 0).coerceIn(0, (q.size - 1).coerceAtLeast(0))
                val exactIdx = q.indexOfFirst { it.uniqueKey == t.uniqueKey }.takeIf { it >= 0 } ?: rawIdx
                val pos = prefs.getLong("src_pos_$sId", 0L).coerceAtLeast(0L)
                srcMap[sType] = SourceTabState(
                    selectedPlaylist = pl,
                    playlistTracks = if (pl != null) q else emptyList(),
                    queue = if (q.isNotEmpty()) q else listOf(t),
                    queueIndex = exactIdx,
                    lastTrack = t,
                    lastPositionMs = pos
                )
            }

            // 2. 再恢复全局最后活跃音源（兼容旧版本仅保存全局 last_* 的情况）
            val trackStr = prefs.getString(KEY_LAST_TRACK, null) ?: return
            val track = jsonToTrack(org.json.JSONObject(trackStr)) ?: return
            val src = SourceType.fromId(prefs.getString(KEY_LAST_SRC, track.sourceType.id))
            val qStr = prefs.getString(KEY_LAST_QUEUE, null)
            val restoredQueue = if (!qStr.isNullOrBlank()) {
                val arr = org.json.JSONArray(qStr)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { jsonToTrack(it)?.takeIf { item -> item.sourceType == src }?.let(::add) }
                    }
                }
            } else emptyList()
            val rawIdx = prefs.getInt(KEY_LAST_IDX, 0).coerceIn(0, (restoredQueue.size - 1).coerceAtLeast(0))
            val idx = restoredQueue.indexOfFirst { it.uniqueKey == track.uniqueKey }.takeIf { it >= 0 } ?: rawIdx
            val pos = prefs.getLong(KEY_LAST_POS, 0L).coerceAtLeast(0L)
            if (!srcMap.containsKey(src)) {
                srcMap[src] = SourceTabState(
                    queue = if (restoredQueue.isNotEmpty()) restoredQueue else listOf(track),
                    queueIndex = idx,
                    lastTrack = track,
                    lastPositionMs = pos
                )
            }
            val srcRestored = srcMap[src]
            _state.update {
                it.copy(
                    activeSource = src,
                    currentTrack = track,
                    selectedPlaylist = srcRestored?.selectedPlaylist,
                    playlistTracks = srcRestored?.playlistTracks ?: emptyList(),
                    queue = srcRestored?.queue?.ifEmpty { listOf(track) } ?: (if (restoredQueue.isNotEmpty()) restoredQueue else listOf(track)),
                    queueIndex = srcRestored?.queueIndex ?: idx,
                    positionMs = pos,
                    durationMs = track.durationMs,
                    sourceStates = it.sourceStates + srcMap
                )
            }
            // 即使未开启自动播放，也在后台预拉取上次曲目的歌词与封面主色调，打开首页和播放器即可看到
            scope.launch(Dispatchers.IO) {
                val prov = providerFor(track.sourceType)
                if (prov != null) {
                    val lrcList = prov.getLyrics(track).getOrDefault(emptyList())
                    if (lrcList.isNotEmpty()) {
                        runOnMain {
                            val cur = _state.value
                            if (cur.currentTrack?.uniqueKey == track.uniqueKey) {
                                val lyricIdx = findLyricIndex(lrcList, cur.positionMs)
                                _state.update {
                                    it.copy(lyrics = lrcList, activeLyricIndex = lyricIdx)
                                }
                            }
                        }
                    }
                }
                if (track.coverUrl.isNotBlank()) {
                    val bmp = fetchCoverBitmap(track.coverUrl)
                    val argb = bmp?.let { extractAccentArgb(it) } ?: 0
                    if (argb != 0) {
                        runOnMain {
                            if (_state.value.currentTrack?.uniqueKey == track.uniqueKey) {
                                _state.update { it.copy(coverDominantArgb = argb) }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 打开软件自动续播：若记忆了上次内置曲目，则从上次断点恢复播放（并在外部调用处暂停原车/外部音乐防双声道）
     */
    fun autoResumeLastTrack() {
        runOnMain {
            val st = _state.value
            val track = st.currentTrack ?: return@runOnMain
            if (track.sourceType == SourceType.EXTERNAL) return@runOnMain
            if (st.isPlaying) return@runOnMain
            val savedPos = st.positionMs.takeIf {
                it > 2_000L && (track.durationMs <= 0L || it < track.durationMs - 5_000L)
            } ?: 0L
            com.xingyuel.cockpit.storage.ProcessLogStore.log(
                "MUSIC",
                "autoResumeLastTrack: [${track.sourceType.id}] ${track.title} @ ${savedPos}ms"
            )
            com.xingyuel.cockpit.automation.AutomationEngine.markBuiltinMediaActive()
            playJob?.cancel()
            playJob = scope.launch {
                playTrackInternal(track, keepQueue = true, isRetry = false, startPositionMs = savedPos)
            }
        }
    }

    /**
     * V17.24 按音源断点续播：切回原音源后点播放直接恢复该音源记忆的歌曲与进度（不跳回第一首）
     */
    fun rememberSourcePosition(track: TrackItem, positionMs: Long) {
        _state.update { st ->
            val tab = st.sourceStates[track.sourceType] ?: return@update st
            if (tab.lastTrack?.uniqueKey != track.uniqueKey) return@update st
            st.copy(sourceStates = st.sourceStates + (track.sourceType to tab.copy(lastPositionMs = positionMs)))
        }
    }

    fun resumeSourceTrack(track: TrackItem, positionMs: Long) {
        runOnMain {
            val safePos = positionMs.takeIf {
                it > 2_000L && (track.durationMs <= 0L || it < track.durationMs - 5_000L)
            } ?: 0L
            com.xingyuel.cockpit.automation.AutomationEngine.markBuiltinMediaActive()
            playJob?.cancel()
            playJob = scope.launch {
                playTrackInternal(track, keepQueue = true, isRetry = false, startPositionMs = safePos)
            }
        }
    }

    private fun ensureServiceStarted(ctx: Context) {
        runCatching {
            val intent = Intent(ctx, UnifiedMusicService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
        }.onFailure {
            runCatching { ctx.startService(Intent(ctx, UnifiedMusicService::class.java)) }
        }
    }

    internal fun attachServicePlayer(
        service: UnifiedMusicService,
        exo: ExoPlayer,
        factory: DefaultHttpDataSource.Factory
    ) = runOnMain {
        serviceRef = service
        val prev = player
        val prevItem = if (prev != null && prev !== exo && prev.mediaItemCount > 0) prev.currentMediaItem else null
        val prevPos = if (prev != null && prev !== exo) prev.currentPosition.coerceAtLeast(0L) else 0L
        val prevShouldPlay = if (prev != null && prev !== exo) (prev.isPlaying || prev.playWhenReady) else false
        if (prev != null && prev !== exo) {
            runCatching { prev.release() }
        }
        player = exo
        httpFactory = factory
        attachPlayerListener(exo)
        if (prevItem != null && exo.mediaItemCount == 0) {
            runCatching {
                exo.setMediaItem(prevItem, prevPos)
                exo.prepare()
                exo.playbackParameters = PlaybackParameters(_state.value.effectiveSpeed)
                exo.volume = if (_state.value.sceneDucked) 0.28f else 1f
                exo.playWhenReady = prevShouldPlay
            }
        }
        startTicker()
    }

    internal fun detachServicePlayer() = runOnMain {
        serviceRef = null
        tickerJob?.cancel()
        tickerJob = null
        player = null
        httpFactory = null
    }

    fun currentUsageConst(ctx: Context? = appContext): Int {
        val prefs = ctx?.applicationContext?.getSharedPreferences("binz_music_audio_prefs", Context.MODE_PRIVATE)
        val ch = MusicAudioChannel.fromId(prefs?.getString("audio_channel", null))
        return usageForChannel(ch)
    }

    private fun usageForChannel(ch: MusicAudioChannel): Int = when (ch) {
        MusicAudioChannel.MEDIA -> C.USAGE_MEDIA
        MusicAudioChannel.NAVI -> C.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
        MusicAudioChannel.ASSISTANT -> C.USAGE_ASSISTANT
        MusicAudioChannel.NOTIFICATION -> C.USAGE_NOTIFICATION
    }

    fun setAudioChannel(ch: MusicAudioChannel) {
        val ctx = appContext
        ctx?.getSharedPreferences("binz_music_audio_prefs", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("audio_channel", ch.id)
            ?.apply()
        _state.update { it.copy(audioChannel = ch, statusMessage = "播放通道已切至：${ch.label}") }
        runOnMain {
            val attrs = AudioAttributes.Builder()
                .setUsage(usageForChannel(ch))
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            player?.setAudioAttributes(attrs, attrs.usage == C.USAGE_MEDIA)
        }
    }

    private fun ensurePlayer(): ExoPlayer? {
        appContext?.let { ensureServiceStarted(it) }
        player?.let { return it }
        val ctx = appContext ?: return null
        val savedCh = MusicAudioChannel.fromId(
            ctx.getSharedPreferences("binz_music_audio_prefs", Context.MODE_PRIVATE)
                .getString("audio_channel", null)
        )
        if (_state.value.audioChannel != savedCh) {
            _state.update { it.copy(audioChannel = savedCh) }
        }
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(NeteaseMusicProvider.DESKTOP_UA)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(usageForChannel(savedCh))
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val exo = ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, factory)))
            .setAudioAttributes(audioAttrs, audioAttrs.usage == C.USAGE_MEDIA)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player = exo
        httpFactory = factory
        attachPlayerListener(exo)
        startTicker()
        return exo
    }

    private fun attachPlayerListener(exo: ExoPlayer) {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying, externalSelected = it.externalSelected && !isPlaying) }
                val cur = _state.value.currentTrack
                com.xingyuel.cockpit.storage.ProcessLogStore.log(
                    "EXO",
                    "isPlaying=$isPlaying pos=${exo.currentPosition}ms track=${cur?.title.orEmpty()}"
                )
                if (isPlaying) {
                    appContext?.let { ensureServiceStarted(it) }
                } else {
                    persistCurrentBiliPosition()
                    persistLastPlaybackState(force = true)
                }
                serviceRef?.updatePlaybackNotification(
                    title = cur?.title.orEmpty(),
                    artist = cur?.artist.orEmpty(),
                    isPlaying = isPlaying
                )
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                val reasonName = when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "BECOMING_NOISY"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
                    else -> "REASON_$reason"
                }
                com.xingyuel.cockpit.storage.ProcessLogStore.log(
                    "EXO",
                    "playWhenReady=$playWhenReady ($reasonName) pos=${exo.currentPosition}ms"
                )
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                    Player.STATE_READY -> _state.update {
                        it.copy(
                            isBuffering = false,
                            durationMs = exo.duration.coerceAtLeast(it.currentTrack?.durationMs ?: 0L)
                        )
                    }
                    Player.STATE_ENDED -> {
                        persistCurrentBiliPosition(resetToZero = true)
                        playNext(autoEnded = true)
                    }
                    else -> _state.update { it.copy(isBuffering = false) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                com.xingyuel.cockpit.storage.ProcessLogStore.log(
                    "EXO_ERR",
                    "${error.errorCodeName}: ${error.localizedMessage?.take(80)}"
                )
                val track = _state.value.currentTrack
                if (track != null && !retriedCurrentStream) {
                    retriedCurrentStream = true
                    _state.update { it.copy(statusMessage = "链接可能已过期，正在重试获取音频流…") }
                    playJob?.cancel()
                    playJob = scope.launch { playTrackInternal(track, keepQueue = true, isRetry = true) }
                } else {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            lastError = "播放失败: ${error.localizedMessage?.take(60) ?: error.errorCodeName}"
                        )
                    }
                }
            }
        })
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val exo = player
                val st = _state.value
                if (exo != null && st.currentTrack != null && exo.currentMediaItem?.mediaId == st.currentTrack.uniqueKey) {
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    val dur = exo.duration.takeIf { it > 0L } ?: st.currentTrack.durationMs
                    val lyricIdx = findLyricIndex(st.lyrics, pos)
                    if (pos != st.positionMs || dur != st.durationMs || lyricIdx != st.activeLyricIndex) {
                        _state.update {
                            it.copy(
                                positionMs = pos,
                                durationMs = dur,
                                activeLyricIndex = lyricIdx
                            )
                        }
                    }
                    if (st.isPlaying) {
                        persistLastPlaybackState(force = false)
                    }
                }
                delay(350L)
            }
        }
    }

    private fun findLyricIndex(lyrics: List<LyricLine>, posMs: Long): Int {
        if (lyrics.isEmpty()) return -1
        var idx = -1
        for (i in lyrics.indices) {
            if (lyrics[i].timeMs <= posMs + 150L) idx = i else break
        }
        return idx
    }

    private fun persistCurrentBiliPosition(resetToZero: Boolean = false) {
        val track = _state.value.currentTrack ?: return
        if (track.sourceType != SourceType.BILIBILI) return
        val pos = if (resetToZero) 0L else positionFor(_state.value)
        val bvid = track.extra["bvid"].orEmpty().ifBlank { track.id }
        bilibiliProvider?.saveResumePosition(bvid, pos)
    }

    fun openFullPlayer(source: SourceType? = null) {
        _state.update { it.copy(overlayMode = PlayerOverlayMode.FULL, lastError = "") }
        if (source != null) selectSource(source) else refreshActiveSourceListsIfNeeded()
    }

    fun minimizeToMiniCard() {
        _state.update { it.copy(overlayMode = PlayerOverlayMode.MINI) }
    }

    fun hideOverlay() {
        _state.update { it.copy(overlayMode = PlayerOverlayMode.HIDDEN) }
    }

    fun setRightTab(tab: PlayerRightTab) {
        _state.update { st ->
            val prev = st.sourceStates[st.activeSource] ?: SourceTabState()
            st.copy(
                rightTab = tab,
                sourceStates = st.sourceStates + (st.activeSource to prev.copy(rightTab = tab, selectedPlaylist = st.selectedPlaylist))
            )
        }
        when (tab) {
            PlayerRightTab.DAILY -> if (_state.value.recommendations.isEmpty()) loadRecommendations()
            PlayerRightTab.PLAYLISTS -> if (_state.value.playlists.isEmpty()) loadPlaylists()
            else -> Unit
        }
    }

    fun toggleDrivingLyricMode() {
        _state.update { it.copy(drivingLyricMode = it.canShowDrivingLyrics && !it.drivingLyricMode) }
    }

    fun setExternalApps(apps: List<ExternalMusicAppInfo>, selectedLabel: String, selectedPkg: String) {
        _state.update {
            it.copy(
                externalApps = apps,
                selectedExternalLabel = selectedLabel,
                selectedExternalPkg = selectedPkg
            )
        }
    }

    /** 仅在显式选定外部播放时接管，浏览外部列表不改变播放目标。 */
    fun routeExternalKey(key: Int): Boolean {
        val st = _state.value
        if (!st.externalSelected) return false
        val ctx = appContext ?: return false
        scope.launch {
            val sent = withContext(Dispatchers.IO) {
                if (st.selectedExternalPkg.isBlank()) {
                    if (!MediaNotificationStore.controlActiveMediaSession(ctx, key)) {
                        com.xingyuel.cockpit.automation.AutomationEngine.sendMediaKey(ctx, key)
                    }
                    true
                } else {
                    MediaNotificationStore.controlMediaSessionForPackage(ctx, st.selectedExternalPkg, key)
                }
            }
            if (!sent) com.xingyuel.cockpit.ui.CockpitBannerBus.show("未连接所选播放器，请先打开并播放")
        }
        return true
    }

    fun selectExternalApp(label: String, pkg: String) = runOnMain {
        pause()
        com.xingyuel.cockpit.automation.AutomationEngine.markExternalMediaActive()
        _state.update {
            it.copy(
                externalSelected = true,
                drivingLyricMode = false,
                selectedExternalLabel = label,
                selectedExternalPkg = pkg,
                statusMessage = "已切换至外部音源：$label"
            )
        }
    }

    private fun saveCurrentIntoSourceMap(st: UnifiedPlayerState): Map<SourceType, SourceTabState> {
        val prev = st.sourceStates[st.activeSource] ?: SourceTabState()
        val ownTrack = st.currentTrack?.takeIf { it.sourceType == st.activeSource }
        val updatedCur = prev.copy(
            rightTab = st.rightTab,
            recommendations = st.recommendations,
            playlists = st.playlists,
            selectedPlaylist = st.selectedPlaylist,
            playlistTracks = st.playlistTracks,
            searchQuery = st.searchQuery,
            searchResults = st.searchResults,
            queue = st.queue,
            queueIndex = st.queueIndex,
            lastTrack = ownTrack ?: prev.lastTrack,
            lastPositionMs = if (ownTrack != null) st.positionMs else prev.lastPositionMs,
            lyrics = if (ownTrack != null) st.lyrics else prev.lyrics
        )
        var map = st.sourceStates + (st.activeSource to updatedCur)
        // 若正在播的歌曲属于另一个音源，也同步刷新它自己的断点进度
        val playing = st.currentTrack
        if (playing != null && playing.sourceType != st.activeSource) {
            val playPrev = map[playing.sourceType] ?: SourceTabState()
            map = map + (playing.sourceType to playPrev.copy(lastTrack = playing, lastPositionMs = st.positionMs))
        }
        return map
    }

    fun selectSource(source: SourceType) {
        val cur = _state.value
        if (cur.activeSource == source) {
            refreshActiveSourceListsIfNeeded()
            return
        }
        searchJob?.cancel()
        val savedMap = saveCurrentIntoSourceMap(cur)
        val restored = savedMap[source] ?: SourceTabState()
        val nextTab = restored.rightTab ?: when {
            source == SourceType.EXTERNAL -> PlayerRightTab.PLAYLISTS
            source == SourceType.LOCAL -> PlayerRightTab.DAILY
            source == SourceType.QQ && !cur.qqAccount.isLoggedIn -> PlayerRightTab.PLAYLISTS
            source == SourceType.BILIBILI -> PlayerRightTab.PLAYLISTS
            source == SourceType.NETEASE && !cur.neteaseAccount.isLoggedIn -> PlayerRightTab.PLAYLISTS
            else -> PlayerRightTab.LYRICS
        }
        _state.update {
            it.copy(
                activeSource = source,
                drivingLyricMode = false,
                rightTab = nextTab,
                sourceStates = savedMap,
                recommendations = restored.recommendations,
                playlists = restored.playlists,
                selectedPlaylist = restored.selectedPlaylist,
                playlistTracks = restored.playlistTracks,
                searchQuery = restored.searchQuery,
                searchResults = restored.searchResults,
                queue = restored.queue,
                queueIndex = restored.queueIndex,
                isLoadingList = false,
                lastError = "",
                statusMessage = ""
            )
        }
        persistLastPlaybackState(force = true)
        refreshActiveSourceListsIfNeeded()
    }

    private fun refreshActiveSourceListsIfNeeded() {
        val src = _state.value.activeSource
        if (src == SourceType.EXTERNAL) return
        if (src == SourceType.NETEASE && _state.value.neteaseAccount.isLoggedIn) {
            scope.launch {
                neteaseProvider?.refreshAccountInfo()?.onSuccess { acc ->
                    _state.update { it.copy(neteaseAccount = acc) }
                }
            }
        }
        when (_state.value.rightTab) {
            PlayerRightTab.DAILY -> loadRecommendations()
            PlayerRightTab.PLAYLISTS -> loadPlaylists()
            else -> if ((src == SourceType.LOCAL || src == SourceType.QQ) && _state.value.recommendations.isEmpty()) {
                loadRecommendations()
            }
        }
    }

    fun providerFor(source: SourceType): MusicSourceProvider? = when (source) {
        SourceType.NETEASE -> neteaseProvider
        SourceType.BILIBILI -> bilibiliProvider
        SourceType.LOCAL -> localProvider
        SourceType.QQ -> qqProvider
        SourceType.EXTERNAL -> null
    }

    fun loadRecommendations() {
        val reqSource = _state.value.activeSource
        val provider = providerFor(reqSource) ?: return
        _state.update { it.copy(isLoadingList = true, lastError = "") }
        scope.launch {
            val res = provider.getRecommendations()
            _state.update { st ->
                val list = res.getOrDefault(emptyList())
                val updatedMap = if (res.isSuccess) {
                    val prev = st.sourceStates[reqSource] ?: SourceTabState()
                    st.sourceStates + (reqSource to prev.copy(recommendations = list))
                } else st.sourceStates
                if (st.activeSource != reqSource) {
                    st.copy(sourceStates = updatedMap)
                } else if (res.isSuccess) {
                    st.copy(recommendations = list, sourceStates = updatedMap, isLoadingList = false)
                } else {
                    st.copy(
                        isLoadingList = false,
                        lastError = res.exceptionOrNull()?.message?.take(60) ?: "加载推荐失败"
                    )
                }
            }
        }
    }

    fun loadPlaylists() {
        val reqSource = _state.value.activeSource
        val provider = providerFor(reqSource) ?: return
        if (reqSource == SourceType.NETEASE && !_state.value.neteaseAccount.isLoggedIn) {
            _state.update { it.copy(playlists = emptyList(), isLoadingList = false) }
            return
        }
        if (reqSource == SourceType.QQ && !_state.value.qqAccount.isLoggedIn) {
            _state.update { it.copy(playlists = emptyList(), isLoadingList = false) }
            return
        }
        _state.update { it.copy(isLoadingList = true, lastError = "") }
        scope.launch {
            val res = provider.getUserPlaylists()
            _state.update { st ->
                val list = res.getOrDefault(emptyList())
                val updatedMap = if (res.isSuccess) {
                    val prev = st.sourceStates[reqSource] ?: SourceTabState()
                    st.sourceStates + (reqSource to prev.copy(playlists = list))
                } else st.sourceStates
                if (st.activeSource != reqSource) {
                    st.copy(sourceStates = updatedMap)
                } else if (res.isSuccess) {
                    st.copy(playlists = list, sourceStates = updatedMap, isLoadingList = false)
                } else {
                    st.copy(
                        isLoadingList = false,
                        lastError = res.exceptionOrNull()?.message?.take(60) ?: "加载歌单失败"
                    )
                }
            }
        }
    }

    fun openPlaylist(playlist: PlaylistItem) {
        val reqSource = playlist.sourceType
        val provider = providerFor(reqSource) ?: return
        if (reqSource != _state.value.activeSource) return
        _state.update { it.copy(selectedPlaylist = playlist, playlistTracks = emptyList(), isLoadingList = true, lastError = "") }
        scope.launch {
            val res = provider.getPlaylistTracks(playlist.id)
            _state.update { st ->
                val selected = if (st.activeSource == reqSource) st.selectedPlaylist else st.sourceStates[reqSource]?.selectedPlaylist
                if (selected != playlist) return@update st
                val list = res.getOrDefault(emptyList())
                val updatedMap = if (res.isSuccess) {
                    val prev = st.sourceStates[reqSource] ?: SourceTabState()
                    st.sourceStates + (reqSource to prev.copy(selectedPlaylist = playlist, playlistTracks = list))
                } else st.sourceStates
                if (st.activeSource != reqSource) {
                    st.copy(sourceStates = updatedMap)
                } else if (res.isSuccess) {
                    st.copy(playlistTracks = list, sourceStates = updatedMap, isLoadingList = false)
                } else {
                    st.copy(
                        isLoadingList = false,
                        lastError = res.exceptionOrNull()?.message?.take(60) ?: "加载曲目失败"
                    )
                }
            }
        }
    }

    fun closeSelectedPlaylist() {
        _state.update { st ->
            val prev = st.sourceStates[st.activeSource] ?: SourceTabState()
            st.copy(
                selectedPlaylist = null,
                playlistTracks = emptyList(),
                sourceStates = st.sourceStates + (st.activeSource to prev.copy(selectedPlaylist = null, playlistTracks = emptyList()))
            )
        }
    }

    fun search(keyword: String, source: SourceType = _state.value.activeSource, autoPlayFirst: Boolean = false) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        val provider = providerFor(source) ?: run {
            _state.update { it.copy(lastError = "${source.label} 暂未接入搜索") }
            return
        }
        if (source != _state.value.activeSource) selectSource(source)
        _state.update {
            it.copy(
                rightTab = PlayerRightTab.SEARCH,
                searchQuery = clean,
                searchResults = emptyList(),
                isLoadingList = true,
                lastError = ""
            )
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            val res = provider.search(clean, 1)
            ensureActive()
            val list = res.getOrDefault(emptyList())
            _state.update { st ->
                val updatedMap = if (res.isSuccess) {
                    val prev = st.sourceStates[source] ?: SourceTabState()
                    st.sourceStates + (source to prev.copy(searchQuery = clean, searchResults = list))
                } else st.sourceStates
                if (st.activeSource != source) {
                    st.copy(sourceStates = updatedMap)
                } else if (res.isSuccess) {
                    st.copy(
                        searchResults = list,
                        sourceStates = updatedMap,
                        isLoadingList = false,
                        statusMessage = if (list.isEmpty()) "未找到相关结果" else "找到 ${list.size} 条结果"
                    )
                } else {
                    st.copy(
                        isLoadingList = false,
                        lastError = res.exceptionOrNull()?.message?.take(60) ?: "搜索失败"
                    )
                }
            }
            if (autoPlayFirst && list.isNotEmpty() && _state.value.activeSource == source) {
                playFromList(list, 0)
            }
        }
    }

    fun playFromList(list: List<TrackItem>, index: Int, backgroundAdvance: Boolean = false) {
        if (list.isEmpty()) return
        runOnMain {
            val safeIdx = index.coerceIn(0, list.lastIndex)
            val track = list[safeIdx]
            if (!backgroundAdvance) {
                searchJob?.cancel()
                if (_state.value.activeSource != track.sourceType) selectSource(track.sourceType)
            }
            _state.update { st ->
                val src = track.sourceType
                val prev = st.sourceStates[src] ?: SourceTabState()
                st.copy(
                    queue = if (backgroundAdvance) st.queue else list,
                    queueIndex = if (backgroundAdvance) st.queueIndex else safeIdx,
                    sourceStates = st.sourceStates + (src to prev.copy(queue = list, queueIndex = safeIdx))
                )
            }
            retriedCurrentStream = false
            playJob?.cancel()
            playJob = scope.launch { playTrackInternal(track, keepQueue = true, isRetry = false) }
        }
    }

    private suspend fun playTrackInternal(
        track: TrackItem,
        keepQueue: Boolean,
        isRetry: Boolean,
        startPositionMs: Long = 0L
    ) {
        persistCurrentBiliPosition()
        com.xingyuel.cockpit.automation.AutomationEngine.markBuiltinMediaActive()
        val provider = providerFor(track.sourceType) ?: run {
            _state.update { it.copy(lastError = "不支持的音源: ${track.sourceType.label}") }
            return
        }
        val outgoingPos = positionFor(_state.value)
        // 解析新地址期间不让旧媒体的完成事件触发下一首或覆盖新进度。
        if (player?.currentMediaItem?.mediaId != track.uniqueKey) {
            player?.pause()
            player?.clearMediaItems()
            wasPlayingBeforeCall = false
        }
        _state.update { st ->
            var updatedMap = st.sourceStates
            // 关键修复：切歌/切音源前先将旧音源正在播放的曲目与实时进度保存进 sourceStates，避免切回来变成 00:00 重播
            val prevCur = st.currentTrack
            if (prevCur != null && prevCur.sourceType != SourceType.EXTERNAL && prevCur.uniqueKey != track.uniqueKey) {
                val prevTab = updatedMap[prevCur.sourceType] ?: SourceTabState()
                updatedMap = updatedMap + (
                    prevCur.sourceType to prevTab.copy(
                        lastTrack = prevCur,
                        lastPositionMs = outgoingPos
                    )
                )
            }
            val srcPrev = updatedMap[track.sourceType] ?: SourceTabState()
            updatedMap = updatedMap + (
                track.sourceType to srcPrev.copy(
                    lastTrack = track,
                    lastPositionMs = if (startPositionMs > 0L) startPositionMs else 0L
                )
            )
            st.copy(
                currentTrack = track,
                externalSelected = false,
                coverDominantArgb = 0,
                isTrialStream = false,
                sourceStates = updatedMap,
                durationMs = track.durationMs,
                positionMs = startPositionMs.coerceAtLeast(0L),
                isBuffering = true,
                lastError = "",
                statusMessage = if (st.activeSource != track.sourceType) st.statusMessage else if (isRetry) "重新获取音频流…" else "正在缓冲 ${track.title}…",
                lyrics = if (keepQueue && isRetry) st.lyrics else emptyList(),
                activeLyricIndex = -1
            )
        }
        persistLastPlaybackState(force = true)

        // 异步加载封面与动态主色调
        if (track.coverUrl.isNotBlank()) {
            scope.launch {
                val bmp = fetchCoverBitmap(track.coverUrl)
                val argb = bmp?.let { extractAccentArgb(it) } ?: 0
                if (argb != 0 && _state.value.currentTrack?.uniqueKey == track.uniqueKey) {
                    _state.update { it.copy(coverDominantArgb = argb) }
                }
            }
        } else {
            _state.update { it.copy(coverDominantArgb = 0) }
        }

        // 异步加载歌词
        scope.launch {
            val lrcRes = provider.getLyrics(track)
            if (_state.value.currentTrack?.uniqueKey == track.uniqueKey) {
                _state.update {
                    it.copy(lyrics = lrcRes.getOrDefault(emptyList()), activeLyricIndex = -1)
                }
            }
        }

        val streamRes = provider.getPlayUrl(track)
        currentCoroutineContext().ensureActive()
        val stream = streamRes.getOrNull()
        if (stream == null || stream.url.isBlank()) {
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    lastError = streamRes.exceptionOrNull()?.message?.take(64) ?: "获取播放地址失败"
                )
            }
            return
        }

        val exo = ensurePlayer() ?: return
        // 动态注入音源专属请求头（B站 Referer / 网易云 Referer+UA）
        httpFactory?.setDefaultRequestProperties(stream.headers)
        if (stream.headers["User-Agent"] != null) {
            httpFactory?.setUserAgent(stream.headers["User-Agent"])
        }

        val mediaMeta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                if (track.coverUrl.isNotBlank()) setArtworkUri(Uri.parse(track.coverUrl))
            }
            .build()

        val mediaItemBuilder = MediaItem.Builder()
            .setMediaId(track.uniqueKey)
            .setUri(stream.url)
            .setMediaMetadata(mediaMeta)
        if (!stream.mimeType.isNullOrBlank()) {
            mediaItemBuilder.setMimeType(stream.mimeType)
        }

        // V17.24 直接在 setMediaItem 中传入初始续播位置（B站若未传 startPositionMs 则读自身断点）
        val initialPos = when {
            startPositionMs > 2_000L -> startPositionMs
            track.sourceType == SourceType.BILIBILI -> {
                val savedPos = bilibiliProvider?.getResumePosition(track.extra["bvid"].orEmpty().ifBlank { track.id }) ?: 0L
                if (savedPos > 3_000L && (track.durationMs <= 0L || savedPos < track.durationMs - 5_000L)) savedPos else 0L
            }
            else -> 0L
        }
        if (initialPos > 0L) {
            exo.setMediaItem(mediaItemBuilder.build(), initialPos)
        } else {
            exo.setMediaItem(mediaItemBuilder.build())
        }
        exo.playbackParameters = PlaybackParameters(_state.value.effectiveSpeed)
        exo.volume = if (_state.value.sceneDucked) 0.28f else 1.0f
        exo.prepare()
        exo.playWhenReady = !inVoiceCall
        wasPlayingBeforeCall = inVoiceCall
        _state.update {
            it.copy(
                isTrialStream = stream.isTrial,
                statusMessage = if (stream.isTrial) "试听片段 (约 ${(stream.trialDurationMs / 1000L).coerceAtLeast(1)}s)" else ""
            )
        }
    }

    fun togglePlayPause() {
        runOnMain {
            val exo = player
            if (playJob?.isActive == true) {
                pause()
                return@runOnMain
            }
            if (exo == null || exo.mediaItemCount == 0) {
                val cur = _state.value.currentTrack
                if (cur != null) {
                    autoResumeLastTrack()
                }
                return@runOnMain
            }
            if (exo.playWhenReady || wasPlayingBeforeCall) pause() else resume()
        }
    }

    fun pause() {
        runOnMain {
            wasPlayingBeforeCall = false
            searchJob?.cancel()
            playJob?.cancel()
            _state.update { it.copy(isBuffering = false, isLoadingList = false, statusMessage = "") }
            player?.pause()
        }
    }

    fun resume() {
        runOnMain {
            when {
                playJob?.isActive == true -> Unit
                player?.currentMediaItem == null -> autoResumeLastTrack()
                inVoiceCall -> wasPlayingBeforeCall = true
                else -> player?.play()
            }
        }
    }

    fun onVoiceCallStarted() {
        runOnMain {
            if (inVoiceCall) return@runOnMain
            inVoiceCall = true
            val exo = player ?: return@runOnMain
            wasPlayingBeforeCall = exo.playWhenReady && exo.playbackState != Player.STATE_ENDED
            if (wasPlayingBeforeCall) {
                exo.pause()
                _state.update { it.copy(statusMessage = "通话中已自动暂停音乐") }
            }
        }
    }

    fun onVoiceCallEnded() {
        runOnMain {
            inVoiceCall = false
            if (wasPlayingBeforeCall) {
                wasPlayingBeforeCall = false
                player?.play()
                _state.update { it.copy(statusMessage = "") }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        runOnMain {
            player?.seekTo(safePos)
            _state.update { it.copy(positionMs = safePos) }
        }
    }

    // 方向盘、语音、首页和小卡跟随正在播放的队列。大窗可主动切换到浏览中的队列。
    fun playNext(autoEnded: Boolean = false, browse: Boolean = false) =
        stepQueue(1, autoEnded, browse)

    fun playPrev(browse: Boolean = false) = stepQueue(-1, false, browse)

    private fun stepQueue(direction: Int, autoEnded: Boolean, browse: Boolean) = runOnMain {
        val st = _state.value
        val playing = st.currentTrack?.sourceType
        val background = !browse && playing != null && playing != st.activeSource
        val tab = if (background) st.sourceStates[playing] ?: return@runOnMain else null
        val queue = tab?.queue ?: st.queue
        if (queue.isEmpty()) return@runOnMain
        val index = tab?.queueIndex ?: st.queueIndex
        val target = when {
            index !in queue.indices -> if (direction > 0) 0 else queue.lastIndex
            autoEnded && st.playMode == PlayMode.SINGLE -> index
            direction > 0 && st.playMode == PlayMode.SHUFFLE && queue.size > 1 ->
                (index + Random.nextInt(1, queue.size)) % queue.size
            else -> (index + direction + queue.size) % queue.size
        }
        playFromList(queue, target, background)
    }

    fun cyclePlayMode() {
        runOnMain { _state.update { it.copy(playMode = it.playMode.next()) } }
    }

    fun setPlayMode(mode: PlayMode) {
        runOnMain { _state.update { it.copy(playMode = mode) } }
    }

    fun cyclePlaybackSpeed() {
        runOnMain {
            val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            val cur = _state.value.playbackSpeed
            val idx = speeds.indexOfFirst { abs(it - cur) < 0.05f }
            val next = speeds[(idx + 1) % speeds.size]
            setPlaybackSpeed(next)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        runOnMain {
            if (_state.value.currentTrack?.sourceType == SourceType.BILIBILI) {
                player?.playbackParameters = PlaybackParameters(clamped)
            }
            _state.update { it.copy(playbackSpeed = clamped) }
        }
    }

    /**
     * 车机场景联动：360 全景 / 倒车时柔和压低音乐音量，切回后平滑恢复
     */
    fun setSceneDuck(ducked: Boolean) {
        runOnMain {
            if (_state.value.sceneDucked == ducked) return@runOnMain
            _state.update { it.copy(sceneDucked = ducked) }
            player?.volume = if (ducked) 0.28f else 1.0f
        }
    }

    fun toggleLikeCurrent() = toggleLike(_state.value.currentTrack)

    fun toggleLike(track: TrackItem?) {
        track ?: return
        val likedNow = _state.value.likedIds.contains(track.uniqueKey)
        val nextLiked = !likedNow
        _state.update {
            val nextSet = if (nextLiked) it.likedIds + track.uniqueKey else it.likedIds - track.uniqueKey
            it.copy(likedIds = nextSet, statusMessage = if (nextLiked) "已加入喜欢" else "已取消喜欢")
        }
        if (track.sourceType == SourceType.NETEASE && _state.value.neteaseAccount.isLoggedIn) {
            scope.launch { neteaseProvider?.toggleLike(track.id, nextLiked) }
        }
    }

    // ---------- 网易云二维码登录 ----------

    fun startQrLogin() {
        val provider = neteaseProvider ?: return
        qrPollJob?.cancel()
        _state.update {
            it.copy(
                qrLoginState = QrLoginState(
                    stage = QrLoginStage.LOADING,
                    message = "正在生成登录二维码…"
                )
            )
        }
        scope.launch {
            val keyRes = provider.createQrKey()
            val pair = keyRes.getOrNull()
            if (pair == null) {
                _state.update {
                    it.copy(
                        qrLoginState = QrLoginState(
                            stage = QrLoginStage.ERROR,
                            message = keyRes.exceptionOrNull()?.message?.take(48) ?: "获取二维码失败"
                        )
                    )
                }
                return@launch
            }
            val (unikey, qrUrl) = pair
            _state.update {
                it.copy(
                    qrLoginState = QrLoginState(
                        stage = QrLoginStage.WAITING_SCAN,
                        unikey = unikey,
                        qrUrl = qrUrl,
                        message = "请使用手机网易云音乐 App 扫码"
                    )
                )
            }
            qrPollJob = scope.launch {
                while (isActive) {
                    delay(2200L)
                    val poll = provider.checkQrLogin(unikey).getOrNull() ?: continue
                    val (code, msg) = poll
                    when (code) {
                        800 -> {
                            _state.update {
                                it.copy(
                                    qrLoginState = QrLoginState(
                                        stage = QrLoginStage.EXPIRED,
                                        message = "二维码已过期，点击重新生成"
                                    )
                                )
                            }
                            break
                        }
                        801 -> Unit // 等待扫码
                        802 -> {
                            _state.update {
                                it.copy(
                                    qrLoginState = it.qrLoginState.copy(
                                        stage = QrLoginStage.WAITING_CONFIRM,
                                        message = "已扫码，请在手机上确认登录"
                                    )
                                )
                            }
                        }
                        803 -> {
                            val acc = provider.getCachedAccount()
                            _state.update {
                                it.copy(
                                    neteaseAccount = acc,
                                    qrLoginState = QrLoginState(
                                        stage = QrLoginStage.SUCCESS,
                                        message = "登录成功：${acc.nickname.ifBlank { "网易云用户" }}"
                                    ),
                                    rightTab = PlayerRightTab.DAILY
                                )
                            }
                            loadRecommendations()
                            loadPlaylists()
                            break
                        }
                        else -> if (msg.isNotBlank()) {
                            _state.update {
                                it.copy(qrLoginState = it.qrLoginState.copy(message = msg.take(36)))
                            }
                        }
                    }
                }
            }
        }
    }

    fun logoutNetease() {
        qrPollJob?.cancel()
        neteaseProvider?.logout()
        _state.update {
            it.copy(
                neteaseAccount = NeteaseAccount(),
                qrLoginState = QrLoginState(),
                playlists = emptyList(),
                recommendations = emptyList()
            )
        }
    }

    // ---------- QQ 音乐扫码登录（支持 QQ 扫码 / 微信扫码） ----------

    fun selectQqLoginMethod(method: QqLoginMethod) {
        qqQrPollJob?.cancel()
        _state.update {
            it.copy(
                qqQrLoginState = QqQrLoginState(
                    method = method,
                    stage = QrLoginStage.IDLE,
                    message = "点击下方按钮生成${method.label}二维码"
                )
            )
        }
    }

    fun startQqQrLogin(
        method: QqLoginMethod = _state.value.qqQrLoginState.method,
        autoRefreshRemaining: Int = 3
    ) {
        val provider = qqProvider ?: return
        qqQrPollJob?.cancel()
        _state.update {
            it.copy(
                qqQrLoginState = QqQrLoginState(
                    method = method,
                    stage = QrLoginStage.LOADING,
                    message = "正在获取${method.label}二维码…"
                )
            )
        }
        qqQrPollJob = scope.launch {
            if (method == QqLoginMethod.QQ_QR) {
                val res = provider.createQqQrCode()
                val session = res.getOrNull()
                if (session == null) {
                    _state.update {
                        it.copy(
                            qqQrLoginState = QqQrLoginState(
                                method = method,
                                stage = QrLoginStage.ERROR,
                                message = res.exceptionOrNull()?.message?.take(48) ?: "获取 QQ 二维码失败"
                            )
                        )
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        qqQrLoginState = QqQrLoginState(
                            method = method,
                            stage = QrLoginStage.WAITING_SCAN,
                            qrPngBytes = session.pngBytes,
                            message = "请使用手机 QQ 扫码登录（过期自动刷新）"
                        )
                    )
                }
                while (isActive) {
                    delay(2000L)
                    val pollRes = provider.pollQqQrCode(session)
                    if (pollRes.isFailure) {
                        val err = pollRes.exceptionOrNull()?.message?.take(40).orEmpty()
                        if (err.isNotBlank()) {
                            _state.update { it.copy(qqQrLoginState = it.qqQrLoginState.copy(message = err)) }
                        }
                        continue
                    }
                    val (code, msg) = pollRes.getOrThrow()
                    when (code) {
                        65 -> {
                            if (autoRefreshRemaining > 0) {
                                _state.update {
                                    it.copy(
                                        qqQrLoginState = it.qqQrLoginState.copy(
                                            stage = QrLoginStage.LOADING,
                                            message = "二维码已过期，正在自动刷新…"
                                        )
                                    )
                                }
                                delay(600L)
                                startQqQrLogin(method, autoRefreshRemaining - 1)
                            } else {
                                _state.update {
                                    it.copy(
                                        qqQrLoginState = QqQrLoginState(
                                            method = method,
                                            stage = QrLoginStage.EXPIRED,
                                            message = "二维码已过期，点击重新生成"
                                        )
                                    )
                                }
                            }
                            break
                        }
                        67 -> _state.update {
                            it.copy(qqQrLoginState = it.qqQrLoginState.copy(stage = QrLoginStage.WAITING_CONFIRM, message = "已扫码，请在手机 QQ 上确认"))
                        }
                        0 -> {
                            val acc = provider.getCachedAccount()
                            _state.update {
                                it.copy(
                                    qqAccount = acc,
                                    qqQrLoginState = QqQrLoginState(
                                        method = method,
                                        stage = QrLoginStage.SUCCESS,
                                        message = "登录成功：${acc.nickname}"
                                    ),
                                    rightTab = PlayerRightTab.PLAYLISTS
                                )
                            }
                            loadPlaylists()
                            loadRecommendations()
                            break
                        }
                        else -> if (msg.isNotBlank() && code != 66) {
                            _state.update { it.copy(qqQrLoginState = it.qqQrLoginState.copy(message = msg.take(40))) }
                        }
                    }
                }
            } else {
                val res = provider.createWechatQrCode()
                val session = res.getOrNull()
                if (session == null) {
                    _state.update {
                        it.copy(
                            qqQrLoginState = QqQrLoginState(
                                method = method,
                                stage = QrLoginStage.ERROR,
                                message = res.exceptionOrNull()?.message?.take(48) ?: "获取微信二维码失败"
                            )
                        )
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        qqQrLoginState = QqQrLoginState(
                            method = method,
                            stage = QrLoginStage.WAITING_SCAN,
                            qrPngBytes = session.pngBytes,
                            message = "请使用手机微信扫码登录（过期自动刷新）"
                        )
                    )
                }
                while (isActive) {
                    val pollRes = provider.pollWechatQrCode(session.uuid)
                    if (pollRes.isFailure) {
                        val err = pollRes.exceptionOrNull()?.message?.take(40).orEmpty()
                        if (err.isNotBlank()) {
                            _state.update { it.copy(qqQrLoginState = it.qqQrLoginState.copy(message = err)) }
                        }
                        delay(1500L)
                        continue
                    }
                    val (code, msg) = pollRes.getOrThrow()
                    when (code) {
                        402, 403 -> {
                            if (autoRefreshRemaining > 0) {
                                _state.update {
                                    it.copy(
                                        qqQrLoginState = it.qqQrLoginState.copy(
                                            stage = QrLoginStage.LOADING,
                                            message = "二维码已过期，正在自动刷新…"
                                        )
                                    )
                                }
                                delay(600L)
                                startQqQrLogin(method, autoRefreshRemaining - 1)
                            } else {
                                _state.update {
                                    it.copy(
                                        qqQrLoginState = QqQrLoginState(
                                            method = method,
                                            stage = QrLoginStage.EXPIRED,
                                            message = msg
                                        )
                                    )
                                }
                            }
                            break
                        }
                        404 -> _state.update {
                            it.copy(qqQrLoginState = it.qqQrLoginState.copy(stage = QrLoginStage.WAITING_CONFIRM, message = msg))
                        }
                        405 -> {
                            val acc = provider.getCachedAccount()
                            _state.update {
                                it.copy(
                                    qqAccount = acc,
                                    qqQrLoginState = QqQrLoginState(
                                        method = method,
                                        stage = if (acc.isLoggedIn) QrLoginStage.SUCCESS else QrLoginStage.ERROR,
                                        message = msg
                                    ),
                                    rightTab = if (acc.isLoggedIn) PlayerRightTab.PLAYLISTS else it.rightTab
                                )
                            }
                            if (acc.isLoggedIn) {
                                loadPlaylists()
                                loadRecommendations()
                            }
                            break
                        }
                        else -> delay(1200L)
                    }
                }
            }
        }
    }

    fun logoutQq() {
        qqQrPollJob?.cancel()
        qqProvider?.logout()
        _state.update {
            it.copy(
                qqAccount = QqAccount(),
                qqQrLoginState = QqQrLoginState(),
                playlists = emptyList()
            )
        }
    }

    // ---------- 连通性一键自检 ----------

    fun testAllSourcesConnectivity() {
        if (_state.value.isCheckingConnectivity) return
        _state.update { it.copy(isCheckingConnectivity = true) }
        scope.launch {
            try {
                val checks = listOf(neteaseProvider, bilibiliProvider, qqProvider, localProvider)
                    .filterNotNull().map { provider ->
                        async {
                            try {
                                provider.pingConnectivity()
                            } catch (error: Exception) {
                                ensureActive()
                                ChannelCheckResult(provider.sourceType, false, 0L, "连接失败")
                            }
                        }
                    }
                val results = checks.map { it.await() }
                _state.update { it.copy(connectivityResults = results) }
            } finally {
                _state.update { it.copy(isCheckingConnectivity = false) }
            }
        }
    }

    // ---------- 封面缓存与主色调提取 ----------

    suspend fun fetchCoverBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        coverCache.get(url)?.let { return@withContext it }
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                if (url.contains("hdslb.com") || url.contains("bilibili")) {
                    setRequestProperty("Referer", BilibiliAudioProvider.REFERER)
                }
                setRequestProperty("User-Agent", NeteaseMusicProvider.DESKTOP_UA)
            }
            try {
                conn.inputStream.use { input ->
                    val limit = 4 * 1024 * 1024
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(chunk)
                        if (count < 0) break
                        if (buffer.size() + count > limit) return@use null
                        buffer.write(chunk, 0, count)
                    }
                    val bytes = buffer.toByteArray()
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    val edge = maxOf(opts.outWidth, opts.outHeight)
                    if (edge !in 1..16384) return@use null
                    while (edge > opts.inSampleSize * 512) opts.inSampleSize *= 2
                    opts.inJustDecodeBounds = false
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { coverCache.put(url, it) }
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun extractAccentArgb(bmp: Bitmap): Int {
        return runCatching {
            val scaled = Bitmap.createScaledBitmap(bmp, 16, 16, true)
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            for (y in 2 until 14) {
                for (x in 2 until 14) {
                    val px = scaled.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    if (maxC - minC >= 20 && maxC in 45..245) {
                        rSum += r; gSum += g; bSum += b; count++
                    }
                }
            }
            if (count == 0L) 0
            else {
                val r = (rSum / count).toInt().coerceIn(0, 255)
                val g = (gSum / count).toInt().coerceIn(0, 255)
                val b = (bSum / count).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }.getOrDefault(0)
    }

    // ---------- 迷你卡片位置持久化 ----------

    fun loadMiniOffset(): Pair<Float, Float> {
        val prefs = appContext?.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE) ?: return 0f to 0f
        return prefs.getFloat(KEY_MINI_X, Float.NaN) to prefs.getFloat(KEY_MINI_Y, Float.NaN)
    }

    fun saveMiniOffset(x: Float, y: Float) {
        appContext?.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
            ?.edit()
            ?.putFloat(KEY_MINI_X, x)
            ?.putFloat(KEY_MINI_Y, y)
            ?.apply()
    }

    // ---------- AI 语音控制统一入口 ----------

    /**
     * 供 AI 助手本地指令或 Tool Calling 调用
     * 返回简短中文反馈，可直接朗读/展示
     */
    fun executeAiAction(action: String, arg: String = ""): String {
        val act = action.lowercase()
        val key = when (act) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> null
        }
        if (key != null && routeExternalKey(key)) return "已发送外部播放指令"
        if (_state.value.externalSelected && act in setOf("like", "mode_single", "mode_order", "mode_shuffle", "open_mini")) {
            return "请在外部播放器中操作"
        }
        val msg = when (act) {
            "next" -> "已切换下一首"
            "prev" -> "已切换上一首"
            "pause" -> "已暂停播放"
            "resume" -> "已继续播放"
            "mode_single" -> "已切换为单曲循环"
            "mode_shuffle" -> "已切换为随机播放"
            "mode_order" -> "已切换为顺序循环"
            "like" -> "已切换红心喜欢状态"
            "daily" -> "已为你打开每日推荐"
            "favorites" -> "已为你打开我的歌单"
            "open_full" -> "已打开内置播放器"
            "open_mini" -> "已缩为迷你音乐卡片"
            "hide" -> "已收起播放器"
            "switch_source" -> "已切换音源到 ${SourceType.fromId(arg).label}"
            "search_play" -> {
                val src = if (arg.startsWith("bili::")) SourceType.BILIBILI else SourceType.NETEASE
                val kw = arg.removePrefix("bili::").trim()
                "正在${src.shortLabel}搜索并播放「$kw」"
            }
            else -> return "未识别的音乐指令: $action"
        }
        runOnMain {
            when (act) {
                "next" -> playNext()
                "prev" -> playPrev()
                "pause" -> pause()
                "resume" -> resume()
                "mode_single" -> setPlayMode(PlayMode.SINGLE)
                "mode_shuffle" -> setPlayMode(PlayMode.SHUFFLE)
                "mode_order" -> setPlayMode(PlayMode.ORDER)
                "like" -> toggleLikeCurrent()
                "daily" -> {
                    openFullPlayer(SourceType.NETEASE)
                    setRightTab(PlayerRightTab.DAILY)
                    loadRecommendations()
                }
                "favorites" -> {
                    openFullPlayer(SourceType.NETEASE)
                    setRightTab(PlayerRightTab.PLAYLISTS)
                    loadPlaylists()
                }
                "open_full" -> {
                    val src = if (arg.isNotBlank()) SourceType.fromId(arg) else null
                    openFullPlayer(src)
                }
                "open_mini" -> minimizeToMiniCard()
                "hide" -> hideOverlay()
                "switch_source" -> openFullPlayer(SourceType.fromId(arg))
                "search_play" -> {
                    val src = if (arg.startsWith("bili::")) SourceType.BILIBILI else SourceType.NETEASE
                    val kw = arg.removePrefix("bili::").trim()
                    openFullPlayer(src)
                    search(kw, src, autoPlayFirst = true)
                }
            }
        }
        return msg
    }
}
