package com.xingyuel.cockpit.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 车机/手机本地音频 Provider（基于 MediaStore.Audio.Media，共用 ExoPlayer）
 */
class LocalMusicProvider(private val context: Context) : MusicSourceProvider {
    override val sourceType: SourceType = SourceType.LOCAL
    override val displayName: String = "本地音乐"

    @Volatile
    private var cachedTracks: List<TrackItem> = emptyList()

    private fun scanAllLocalAudio(): List<TrackItem> {
        val list = mutableListOf<TrackItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext() && list.size < 200) {
                    val id = cursor.getLong(idCol)
                    val dur = cursor.getLong(durCol)
                    if (dur < 15_000L) continue
                    val pathLower = if (dataCol >= 0) cursor.getString(dataCol).orEmpty().lowercase() else ""
                    if (pathLower.contains("micromsg") ||
                        pathLower.contains("wechat") ||
                        pathLower.contains("call_rec") ||
                        pathLower.contains("sound_recorder") ||
                        pathLower.contains("voicerecorder") ||
                        pathLower.contains("ringtones") ||
                        pathLower.contains("notifications")
                    ) continue
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    list.add(
                        TrackItem(
                            id = id.toString(),
                            title = cursor.getString(titleCol).orEmpty().ifBlank { "本地音频 $id" },
                            artist = cursor.getString(artistCol).orEmpty().ifBlank { "未知歌手" },
                            album = cursor.getString(albumCol).orEmpty(),
                            coverUrl = "",
                            durationMs = dur,
                            sourceType = SourceType.LOCAL,
                            extra = mapOf("uri" to uri.toString())
                        )
                    )
                }
            }
        }
        cachedTracks = list
        return list
    }

    override suspend fun search(keyword: String, page: Int): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val all = if (cachedTracks.isEmpty()) scanAllLocalAudio() else cachedTracks
            val kw = keyword.trim().lowercase()
            if (kw.isEmpty()) all
            else all.filter {
                it.title.lowercase().contains(kw) ||
                    it.artist.lowercase().contains(kw) ||
                    it.album.lowercase().contains(kw)
            }
        }
    }

    override suspend fun getPlayUrl(track: TrackItem): Result<PlayableStream> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = track.extra["uri"].orEmpty()
            require(uri.isNotBlank()) { "本地文件路径为空" }
            PlayableStream(url = uri)
        }
    }

    override suspend fun getLyrics(track: TrackItem): Result<List<LyricLine>> =
        Result.success(
            listOf(
                LyricLine(0L, "本地音乐直连播放"),
                LyricLine(3000L, "${track.title} · ${track.artist}")
            )
        )

    override suspend fun getRecommendations(): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching { scanAllLocalAudio() }
    }

    override suspend fun getUserPlaylists(): Result<List<PlaylistItem>> = withContext(Dispatchers.IO) {
        val all = scanAllLocalAudio()
        Result.success(
            listOf(
                PlaylistItem(
                    id = "local_all",
                    name = "本机全部音乐",
                    trackCount = all.size,
                    description = "扫描车机/手机存储中的音频文件",
                    sourceType = SourceType.LOCAL
                )
            )
        )
    }

    override suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> =
        getRecommendations()

    override suspend fun pingConnectivity(): ChannelCheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val count = scanAllLocalAudio().size
        val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        ChannelCheckResult(SourceType.LOCAL, true, cost, "正常 · 扫描到 $count 首本地音频")
    }
}
