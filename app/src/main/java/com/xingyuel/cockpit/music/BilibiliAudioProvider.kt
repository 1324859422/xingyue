package com.xingyuel.cockpit.music

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * B站音频直连 Provider（共用 ExoPlayer 播放引擎）
 * - 公开搜索 + view 获取 cid + playurl fnval=16 提取纯 DASH 音频流
 * - 强制附带 Referer / User-Agent，杜绝 403
 * - 自动记忆每个 bvid 的上次播放进度（适合播客 / 相声 / 白噪音）
 */
class BilibiliAudioProvider(context: Context) : MusicSourceProvider {
    override val sourceType: SourceType = SourceType.BILIBILI
    override val displayName: String = "B站音频"

    private val resumePrefs = context.applicationContext.getSharedPreferences("binz_bili_resume", Context.MODE_PRIVATE)

    fun saveResumePosition(bvid: String, positionMs: Long) {
        if (bvid.isBlank()) return
        resumePrefs.edit().putLong("pos_$bvid", positionMs.coerceAtLeast(0L)).apply()
    }

    fun getResumePosition(bvid: String): Long {
        if (bvid.isBlank()) return 0L
        return resumePrefs.getLong("pos_$bvid", 0L)
    }

    @Volatile
    private var cachedCookie: String = ""

    private fun ensureBuvidCookie(): String {
        if (cachedCookie.isNotBlank()) return cachedCookie
        val conn = runCatching {
            (URL("https://api.bilibili.com/x/frontend/finger/spi").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Referer", REFERER)
                setRequestProperty("User-Agent", USER_AGENT)
            }
        }.getOrNull() ?: return ""
        return try {
            val text = conn.inputStream.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
            val data = JSONObject(text).optJSONObject("data")
            val b3 = data?.optString("b_3").orEmpty()
            val b4 = data?.optString("b_4").orEmpty()
            if (b3.isNotBlank()) {
                cachedCookie = "buvid3=$b3; buvid4=$b4"
            }
            cachedCookie
        } catch (_: Throwable) {
            ""
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(url: String): String {
        val cookie = ensureBuvidCookie()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Referer", REFERER)
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
        }
        try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            return stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: "{}"
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun search(keyword: String, page: Int): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val kw = URLEncoder.encode(keyword.trim(), "UTF-8")
            val url = "https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=$kw&page=$page"
            val raw = httpGet(url)
            val json = JSONObject(raw)
            val arr = json.optJSONObject("data")?.optJSONArray("result") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val bvid = item.optString("bvid")
                    if (bvid.isBlank()) continue
                    val title = stripHtmlTags(item.optString("title", "B站音频"))
                    val author = item.optString("author", "UP主")
                    val picRaw = item.optString("pic")
                    val cover = when {
                        picRaw.startsWith("//") -> "https:$picRaw"
                        picRaw.startsWith("http://") -> picRaw.replace("http://", "https://")
                        else -> picRaw
                    }
                    val durationMs = parseBiliDurationMs(item.optString("duration"))
                    add(
                        TrackItem(
                            id = bvid,
                            title = title,
                            artist = author,
                            album = "B站音频",
                            coverUrl = cover,
                            durationMs = durationMs,
                            sourceType = SourceType.BILIBILI,
                            extra = mapOf("bvid" to bvid)
                        )
                    )
                }
            }
        }
    }

    override suspend fun getPlayUrl(track: TrackItem): Result<PlayableStream> = withContext(Dispatchers.IO) {
        runCatching {
            val bvid = track.extra["bvid"].orEmpty().ifBlank { track.id }
            // 优先使用轻量 pagelist 接口获取 cid，避免 view 接口触发 412 风控
            var cid = runCatching {
                val pageRaw = httpGet("https://api.bilibili.com/x/player/pagelist?bvid=$bvid")
                JSONObject(pageRaw).optJSONArray("data")?.optJSONObject(0)?.optLong("cid", 0L) ?: 0L
            }.getOrDefault(0L)
            if (cid <= 0L) {
                val viewRaw = httpGet("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")
                val viewData = JSONObject(viewRaw).optJSONObject("data")
                cid = viewData?.optLong("cid", 0L)?.let { first ->
                    if (first > 0L) first
                    else viewData.optJSONArray("pages")?.optJSONObject(0)?.optLong("cid", 0L) ?: 0L
                } ?: 0L
            }
            require(cid > 0L) { "未找到可用 cid (bvid=$bvid)" }

            val playRaw = httpGet("https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid&fnval=16")
            val playJson = JSONObject(playRaw)
            val audioArr = playJson.optJSONObject("data")?.optJSONObject("dash")?.optJSONArray("audio")
            val bestAudio = pickBestAudio(audioArr)
            val baseUrl = bestAudio?.optString("baseUrl").orEmpty()
                .ifBlank { bestAudio?.optString("base_url").orEmpty() }
            val finalUrl = if (baseUrl.isNotBlank()) {
                baseUrl
            } else {
                // 兼容部分无 DASH 的 durl 流
                playJson.optJSONObject("data")?.optJSONArray("durl")?.optJSONObject(0)?.optString("url").orEmpty()
            }
            require(finalUrl.isNotBlank()) { "未解析到 B站纯音频流" }
            PlayableStream(
                url = finalUrl,
                headers = mapOf(
                    "Referer" to REFERER,
                    "User-Agent" to USER_AGENT,
                    "Origin" to "https://www.bilibili.com"
                ),
                mimeType = "audio/mp4"
            )
        }
    }

    private fun pickBestAudio(audioArr: JSONArray?): JSONObject? {
        if (audioArr == null || audioArr.length() == 0) return null
        var best: JSONObject? = null
        var bestBandwidth = -1L
        for (i in 0 until audioArr.length()) {
            val obj = audioArr.optJSONObject(i) ?: continue
            val bw = obj.optLong("bandwidth", 0L)
            if (bw > bestBandwidth) {
                bestBandwidth = bw
                best = obj
            }
        }
        return best
    }

    override suspend fun getLyrics(track: TrackItem): Result<List<LyricLine>> =
        Result.success(
            listOf(
                LyricLine(0L, "B站音频 · 支持记住上次播放进度"),
                LyricLine(4000L, "当前内容：${track.title}"),
                LyricLine(8000L, "UP主：${track.artist} · 可点击左下角倍速调节")
            )
        )

    override suspend fun getRecommendations(): Result<List<TrackItem>> =
        search("车载 白噪音 助眠 纯音乐", 1)

    override suspend fun getUserPlaylists(): Result<List<PlaylistItem>> =
        Result.success(
            listOf(
                PlaylistItem("bili_white", "🚗 车载白噪音 / 雨声", "", 0, "一键搜索 B站精选白噪音", SourceType.BILIBILI),
                PlaylistItem("bili_crosstalk", "🎙️ 相声 / 评书 / 播客", "", 0, "长途解压，自动记住进度", SourceType.BILIBILI),
                PlaylistItem("bili_bgm", "🎵 无损纯音乐 / 轻音乐", "", 0, "夜晚高速放松必备", SourceType.BILIBILI),
                PlaylistItem("bili_cover", "🔥 热门车载 DJ / 翻唱", "", 0, "B站高播放车载合集", SourceType.BILIBILI)
            )
        )

    override suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> {
        val kw = when (playlistId) {
            "bili_white" -> "白噪音 雨声 助眠"
            "bili_crosstalk" -> "郭德纲 相声 合集"
            "bili_bgm" -> "纯音乐 轻音乐 车载"
            "bili_cover" -> "车载音乐 翻唱 合集"
            else -> "车载 音乐"
        }
        return search(kw, 1)
    }

    override suspend fun pingConnectivity(): ChannelCheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val res = search("周杰伦", 1)
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (res.isSuccess && res.getOrDefault(emptyList()).isNotEmpty()) {
                val track = res.getOrThrow().first()
                val playRes = getPlayUrl(track)
                val totalCost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (playRes.isSuccess) {
                    ChannelCheckResult(SourceType.BILIBILI, true, totalCost, "正常 ${totalCost}ms (DASH 音频流可用)")
                } else {
                    ChannelCheckResult(SourceType.BILIBILI, false, totalCost, "搜索正常但取流失败: ${playRes.exceptionOrNull()?.message?.take(30)}")
                }
            } else {
                ChannelCheckResult(SourceType.BILIBILI, false, cost, "搜索失败: ${res.exceptionOrNull()?.message?.take(32)}")
            }
        } catch (t: Throwable) {
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ChannelCheckResult(SourceType.BILIBILI, false, cost, "超时/拦截: ${t.message?.take(36)}")
        }
    }

    private fun stripHtmlTags(raw: String): String =
        raw.replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()

    private fun parseBiliDurationMs(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    companion object {
        const val REFERER = "https://www.bilibili.com/"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
