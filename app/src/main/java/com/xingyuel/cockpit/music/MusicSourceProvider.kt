package com.xingyuel.cockpit.music

/**
 * 统一音源插槽接口，便于后续扩展 QQ音乐 / 汽水等
 */
interface MusicSourceProvider {
    val sourceType: SourceType
    val displayName: String

    suspend fun search(keyword: String, page: Int = 1): Result<List<TrackItem>>
    suspend fun getPlayUrl(track: TrackItem): Result<PlayableStream>
    suspend fun getLyrics(track: TrackItem): Result<List<LyricLine>>
    suspend fun getRecommendations(): Result<List<TrackItem>>
    suspend fun getUserPlaylists(): Result<List<PlaylistItem>>
    suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> =
        Result.success(emptyList())
    suspend fun pingConnectivity(): ChannelCheckResult
}
