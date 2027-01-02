package com.xingyuel.cockpit.music

/**
 * 统一音源插槽类型
 */
enum class SourceType(val id: String, val label: String, val shortLabel: String) {
    NETEASE("netease", "网易云音乐", "网易云"),
    BILIBILI("bilibili", "B站音频", "B站"),
    LOCAL("local", "本地音乐", "本地"),
    QQ("qq", "QQ音乐 (预留)", "QQ"),
    EXTERNAL("external", "外部 App", "外部");

    companion object {
        fun fromId(id: String?): SourceType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NETEASE
    }
}

enum class PlayMode(val label: String) {
    ORDER("顺序循环"),
    SHUFFLE("随机播放"),
    SINGLE("单曲循环");

    fun next(): PlayMode = when (this) {
        ORDER -> SHUFFLE
        SHUFFLE -> SINGLE
        SINGLE -> ORDER
    }
}

enum class PlayerOverlayMode {
    HIDDEN,
    FULL,
    MINI
}

enum class PlayerRightTab(val label: String) {
    LYRICS("歌词"),
    DAILY("日推"),
    PLAYLISTS("歌单"),
    SEARCH("搜索"),
    QUEUE("队列")
}

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val sourceType: SourceType,
    val isVip: Boolean = false,
    val extra: Map<String, String> = emptyMap()
) {
    val uniqueKey: String get() = "${sourceType.id}:$id"
}

data class PlayableStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val isTrial: Boolean = false,
    val trialDurationMs: Long = 0L,
    val mimeType: String? = null
)

data class PlaylistItem(
    val id: String,
    val name: String,
    val coverUrl: String = "",
    val trackCount: Int = 0,
    val description: String = "",
    val sourceType: SourceType
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = ""
)

data class NeteaseAccount(
    val uid: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
    val isVip: Boolean = false,
    val cookie: String = ""
) {
    val isLoggedIn: Boolean get() = cookie.contains("MUSIC_U=")
}

enum class QrLoginStage {
    IDLE,
    LOADING,
    WAITING_SCAN,
    WAITING_CONFIRM,
    SUCCESS,
    EXPIRED,
    ERROR
}

data class QrLoginState(
    val stage: QrLoginStage = QrLoginStage.IDLE,
    val unikey: String = "",
    val qrUrl: String = "",
    val message: String = "点击生成二维码，使用网易云音乐 App 扫码登录"
)

data class ChannelCheckResult(
    val sourceType: SourceType,
    val ok: Boolean,
    val latencyMs: Long,
    val detail: String
)

data class SourceTabState(
    val playMode: PlayMode = PlayMode.ORDER,
    val rightTab: PlayerRightTab? = null,
    val recommendations: List<TrackItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val selectedPlaylist: PlaylistItem? = null,
    val playlistTracks: List<TrackItem> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<TrackItem> = emptyList(),
    val queue: List<TrackItem> = emptyList(),
    val queueIndex: Int = -1,
    val lastTrack: TrackItem? = null,
    val lastPositionMs: Long = 0L,
    val lyrics: List<LyricLine> = emptyList()
)

data class ExternalMusicAppInfo(
    val label: String,
    val packageName: String
)

enum class QqLoginMethod(val label: String) {
    QQ_QR("QQ 扫码"),
    WECHAT_QR("微信扫码")
}

data class QqAccount(
    val uin: String = "",
    val nickname: String = "",
    val cookie: String = "",
    val method: QqLoginMethod = QqLoginMethod.QQ_QR
) {
    val isLoggedIn: Boolean
        get() = cookie.isNotBlank() && (
            cookie.contains("qqmusic_key=") ||
                cookie.contains("qm_keyst=") ||
                cookie.contains("p_skey=") ||
                cookie.contains("skey=") ||
                uin.isNotBlank()
            )
}

data class QqQrLoginState(
    val method: QqLoginMethod = QqLoginMethod.QQ_QR,
    val stage: QrLoginStage = QrLoginStage.IDLE,
    val qrPngBytes: ByteArray? = null,
    val message: String = "请选择 QQ 或微信扫码登录"
)

data class UnifiedPlayerState(
    val overlayMode: PlayerOverlayMode = PlayerOverlayMode.HIDDEN,
    val externalSelected: Boolean = false,
    val activeSource: SourceType = SourceType.NETEASE,
    val browsing: SourceType? = null,
    val rightTab: PlayerRightTab = PlayerRightTab.LYRICS,
    val drivingLyricMode: Boolean = false,
    val currentTrack: TrackItem? = null,
    val queue: List<TrackItem> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isTrialStream: Boolean = false,
    val playMode: PlayMode = PlayMode.ORDER,
    val playbackSpeed: Float = 1.0f,
    val sceneDucked: Boolean = false,
    val likedIds: Set<String> = emptySet(),
    val lyrics: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    val coverDominantArgb: Int = 0,
    val statusMessage: String = "",
    val lastError: String = "",
    val neteaseAccount: NeteaseAccount = NeteaseAccount(),
    val qrLoginState: QrLoginState = QrLoginState(),
    val qqAccount: QqAccount = QqAccount(),
    val qqQrLoginState: QqQrLoginState = QqQrLoginState(),
    val recommendations: List<TrackItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val selectedPlaylist: PlaylistItem? = null,
    val playlistTracks: List<TrackItem> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<TrackItem> = emptyList(),
    val sourceStates: Map<SourceType, SourceTabState> = emptyMap(),
    val externalApps: List<ExternalMusicAppInfo> = emptyList(),
    val selectedExternalPkg: String = "",
    val selectedExternalLabel: String = "原车蓝牙音乐",
    val isLoadingList: Boolean = false,
    val connectivityResults: List<ChannelCheckResult> = emptyList(),
    val isCheckingConnectivity: Boolean = false,
    val audioChannel: MusicAudioChannel = MusicAudioChannel.MEDIA
) {
    val librarySource: SourceType get() = browsing ?: activeSource
    val controlsBuiltin: Boolean get() = currentTrack?.sourceType == activeSource && !externalSelected
    val canShowDrivingLyrics: Boolean get() = controlsBuiltin && currentTrack?.sourceType == activeSource
    val effectiveSpeed: Float get() = if (currentTrack?.sourceType == SourceType.BILIBILI) playbackSpeed else 1f

    fun tabStateFor(src: SourceType): SourceTabState = sourceStates[src] ?: SourceTabState()
}

enum class MusicAudioChannel(val id: String, val label: String) {
    MEDIA("media", "媒体"),
    NAVI("navi", "导航"),
    ASSISTANT("assistant", "语音"),
    NOTIFICATION("notification", "提示");

    companion object {
        fun fromId(id: String?): MusicAudioChannel =
            entries.firstOrNull { it.id == id } ?: MEDIA
    }
}

/** 切换到目标音源的暂停快照，过滤旧版本可能写入的跨平台队列。 */
internal fun UnifiedPlayerState.switchTo(
    source: SourceType,
    saved: Map<SourceType, SourceTabState>
): UnifiedPlayerState {
    val tab = saved[source] ?: SourceTabState()
    val track = tab.lastTrack?.takeIf { it.sourceType == source }
    val tracks = tab.queue.filter { it.sourceType == source }
    val playlist = tab.selectedPlaylist?.takeIf { it.sourceType == source }
    val page = tab.rightTab ?: when (source) {
        SourceType.LOCAL -> PlayerRightTab.DAILY
        SourceType.QQ -> if (qqAccount.isLoggedIn) PlayerRightTab.LYRICS else PlayerRightTab.PLAYLISTS
        SourceType.NETEASE -> if (neteaseAccount.isLoggedIn) PlayerRightTab.LYRICS else PlayerRightTab.PLAYLISTS
        else -> PlayerRightTab.PLAYLISTS
    }
    return copy(
        activeSource = source, browsing = null, externalSelected = source == SourceType.EXTERNAL,
        currentTrack = track, isPlaying = false, isBuffering = false, isTrialStream = false,
        positionMs = if (track == null) 0L else tab.lastPositionMs.coerceAtLeast(0L),
        durationMs = track?.durationMs ?: 0L, coverDominantArgb = 0,
        lyrics = if (track == null) emptyList() else tab.lyrics, activeLyricIndex = -1,
        playMode = tab.playMode, drivingLyricMode = false, rightTab = page, sourceStates = saved,
        recommendations = tab.recommendations.filter { it.sourceType == source },
        playlists = tab.playlists.filter { it.sourceType == source },
        selectedPlaylist = playlist,
        playlistTracks = if (playlist == null) emptyList() else tab.playlistTracks.filter { it.sourceType == source },
        searchQuery = tab.searchQuery, searchResults = tab.searchResults.filter { it.sourceType == source },
        queue = tracks, queueIndex = tracks.indexOfFirst { it.uniqueKey == track?.uniqueKey },
        isLoadingList = false, lastError = "", statusMessage = ""
    )
}

// 曲库页面独立于播放器。切页只交换列表，保留播放队列、歌词与进度。
internal fun UnifiedPlayerState.saveLibrary(): Map<SourceType, SourceTabState> =
    sourceStates + (librarySource to tabStateFor(librarySource).copy(
        rightTab = rightTab, recommendations = recommendations, playlists = playlists,
        selectedPlaylist = selectedPlaylist, playlistTracks = playlistTracks,
        searchQuery = searchQuery, searchResults = searchResults
    ))

internal fun UnifiedPlayerState.browse(source: SourceType): UnifiedPlayerState {
    if (source == librarySource) return copy(drivingLyricMode = false)
    val saved = saveLibrary()
    val page = switchTo(source, saved)
    val tab = if (source != activeSource && page.rightTab == PlayerRightTab.LYRICS)
        PlayerRightTab.PLAYLISTS else page.rightTab
    return copy(
        browsing = source.takeIf { it != activeSource }, sourceStates = saved,
        rightTab = tab, recommendations = page.recommendations, playlists = page.playlists,
        selectedPlaylist = page.selectedPlaylist, playlistTracks = page.playlistTracks,
        searchQuery = page.searchQuery, searchResults = page.searchResults,
        drivingLyricMode = false, isLoadingList = false, lastError = ""
    )
}
