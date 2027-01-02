package com.xingyuel.cockpit.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max

/**
 * 网易云音乐纯本地直连 Provider（无中转服务器）
 * - 二维码扫码登录（800/801/802/803 状态机）
 * - weapi: 搜索、日推、歌单、详情、红心喜欢、歌词
 * - eapi: 播放 URL（含 30s 试听检测，失败自动回退 weapi）
 */
class NeteaseMusicProvider(context: Context) : MusicSourceProvider {
    override val sourceType: SourceType = SourceType.NETEASE
    override val displayName: String = "网易云音乐"

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedAccount: NeteaseAccount = loadAccountFromPrefs()

    fun getCachedAccount(): NeteaseAccount = cachedAccount

    private fun loadAccountFromPrefs(): NeteaseAccount {
        val cookie = prefs.getString(KEY_COOKIE, "") ?: ""
        val uid = prefs.getLong(KEY_UID, 0L)
        val nickname = prefs.getString(KEY_NICKNAME, "") ?: ""
        val avatar = prefs.getString(KEY_AVATAR, "") ?: ""
        val isVip = prefs.getBoolean(KEY_VIP, false)
        return NeteaseAccount(uid = uid, nickname = nickname, avatarUrl = avatar, isVip = isVip, cookie = cookie)
    }

    private fun saveAccount(account: NeteaseAccount) {
        cachedAccount = account
        prefs.edit()
            .putString(KEY_COOKIE, account.cookie)
            .putLong(KEY_UID, account.uid)
            .putString(KEY_NICKNAME, account.nickname)
            .putString(KEY_AVATAR, account.avatarUrl)
            .putBoolean(KEY_VIP, account.isVip)
            .apply()
    }

    @Volatile
    var onAuthExpired: ((reason: String) -> Unit)? = null

    fun logout() {
        saveAccount(NeteaseAccount())
    }

    private fun checkAuthExpired(code: Int) {
        if (code == 301 && cachedAccount.isLoggedIn) {
            logout()
            onAuthExpired?.invoke("网易云登录已失效，请重新扫码登录")
        }
    }

    private fun baseCookie(): String {
        val saved = cachedAccount.cookie.trim()
        return if (saved.isNotEmpty()) {
            buildString {
                append(saved)
                if (!saved.contains("os=")) append("; os=pc")
                if (!saved.contains("appver=")) append("; appver=2.10.13")
            }
        } else {
            "os=pc; appver=2.10.13; channel=netease"
        }
    }

    private fun postWeapi(path: String, paramsJson: JSONObject): Pair<String, List<String>> {
        val payload = NeteaseCrypto.encryptWeapi(paramsJson.toString())
        val body = "params=${urlEncode(payload.params)}&encSecKey=${urlEncode(payload.encSecKey)}"
        val conn = (URL("https://music.163.com$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Referer", "https://music.163.com/")
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Cookie", baseCookie())
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val setCookies = conn.headerFields
                .filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }
                .values.flatten()
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: "{}"
            return text to setCookies
        } finally {
            conn.disconnect()
        }
    }

    private fun postEapi(apiPath: String, paramsJson: JSONObject): String {
        val headerObj = JSONObject().apply {
            put("osver", "")
            put("deviceId", "binz_xingyuel")
            put("appver", "8.9.70")
            put("versioncode", "140")
            put("mobilename", "")
            put("buildver", (System.currentTimeMillis() / 1000).toString())
            put("resolution", "1920x720")
            put("os", "android")
            put("channel", "")
            put("requestId", "${System.currentTimeMillis()}_0123")
        }
        paramsJson.put("header", headerObj)
        val encrypted = NeteaseCrypto.encryptEapi(apiPath, paramsJson.toString())
        val realUrl = "https://interface.music.163.com${apiPath.replace("/api/", "/eapi/")}"
        val body = "params=$encrypted"
        val conn = (URL(realUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Referer", "https://music.163.com/")
            setRequestProperty("User-Agent", ANDROID_UA)
            setRequestProperty("Cookie", baseCookie())
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            return stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: "{}"
        } finally {
            conn.disconnect()
        }
    }

    suspend fun createQrKey(): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply {
                put("type", 1)
                put("csrf_token", "")
            }
            val (raw, _) = postWeapi("/weapi/login/qrcode/unikey", req)
            val json = JSONObject(raw)
            val key = json.optString("unikey")
            require(key.isNotBlank()) { "未获取到 unikey (code=${json.optInt("code")})" }
            val url = "https://music.163.com/login?codekey=$key"
            key to url
        }
    }

    suspend fun checkQrLogin(unikey: String): Result<Pair<Int, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply {
                put("key", unikey)
                put("type", 1)
                put("csrf_token", "")
            }
            val (raw, setCookies) = postWeapi("/weapi/login/qrcode/client/login", req)
            val json = JSONObject(raw)
            val code = json.optInt("code", -1)
            val msg = json.optString("message", "")
            if (code == 803) {
                val mergedCookie = extractCookiePairs(setCookies)
                if (mergedCookie.contains("MUSIC_U=")) {
                    saveAccount(cachedAccount.copy(cookie = mergedCookie))
                    refreshAccountInfo()
                }
            }
            code to msg
        }
    }

    suspend fun refreshAccountInfo(): Result<NeteaseAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply { put("csrf_token", "") }
            val (raw, _) = postWeapi("/weapi/nuser/account/get", req)
            val json = JSONObject(raw)
            val profile = json.optJSONObject("profile")
            val accountObj = json.optJSONObject("account")
            val uid = profile?.optLong("userId") ?: accountObj?.optLong("id") ?: cachedAccount.uid
            val nickname = profile?.optString("nickname").orEmpty().ifBlank { cachedAccount.nickname }
            val avatar = profile?.optString("avatarUrl").orEmpty().ifBlank { cachedAccount.avatarUrl }
            val vipType = profile?.optInt("vipType") ?: accountObj?.optInt("vipType") ?: 0
            val updated = cachedAccount.copy(
                uid = uid,
                nickname = nickname,
                avatarUrl = avatar,
                isVip = vipType > 0
            )
            saveAccount(updated)
            updated
        }
    }

    suspend fun toggleLike(trackId: String, like: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply {
                put("alg", "itembased")
                put("trackId", trackId)
                put("like", like)
                put("time", 3)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/radio/like", req)
            JSONObject(raw).optInt("code") == 200
        }
    }

    override suspend fun search(keyword: String, page: Int): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val limit = 25
            val offset = max(0, (page - 1) * limit)
            val req = JSONObject().apply {
                put("s", keyword.trim())
                put("type", 1)
                put("limit", limit)
                put("offset", offset)
                put("total", true)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/cloudsearch/get/web", req)
            val json = JSONObject(raw)
            val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: JSONArray()
            parseSongArray(songs)
        }
    }

    override suspend fun getPlayUrl(track: TrackItem): Result<PlayableStream> = withContext(Dispatchers.IO) {
        runCatching {
            // 优先使用 eapi 获取高音质 / 无损播放 URL
            val eapiParams = JSONObject().apply {
                put("ids", "[${track.id}]")
                put("level", "exhigh")
                put("encodeType", "aac")
            }
            val eapiRaw = runCatching { postEapi("/api/song/enhance/player/url/v1", eapiParams) }.getOrNull()
            val stream = eapiRaw?.let { parsePlayUrlJson(it) }
            if (stream != null && stream.url.isNotBlank()) {
                return@runCatching stream
            }
            // 回退 weapi
            val weapiParams = JSONObject().apply {
                put("ids", "[${track.id}]")
                put("br", 320000)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/song/enhance/player/url", weapiParams)
            val fallback = parsePlayUrlJson(raw)
            if (fallback != null && fallback.url.isNotBlank()) {
                fallback
            } else {
                error("暂无法获取播放链接（可能需要 VIP 或已下架）")
            }
        }
    }

    private fun parsePlayUrlJson(raw: String): PlayableStream? {
        val data = JSONObject(raw).optJSONArray("data") ?: return null
        if (data.length() == 0) return null
        val item = data.optJSONObject(0) ?: return null
        val url = item.optString("url").trim().replace("http://", "https://")
        if (url.isBlank() || url == "null") return null
        val trial = item.optJSONObject("freeTrialInfo")
        val isTrial = trial != null && trial.optLong("end", 0L) > 0L
        val trialMs = if (isTrial) {
            ((trial!!.optLong("end", 30L) - trial.optLong("start", 0L)) * 1000L).coerceAtLeast(1000L)
        } else 0L
        return PlayableStream(
            url = url,
            headers = mapOf(
                "Referer" to "https://music.163.com/",
                "User-Agent" to DESKTOP_UA
            ),
            isTrial = isTrial,
            trialDurationMs = trialMs
        )
    }

    override suspend fun getLyrics(track: TrackItem): Result<List<LyricLine>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply {
                put("id", track.id)
                put("lv", -1)
                put("tv", -1)
                put("kv", -1)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/song/lyric", req)
            val json = JSONObject(raw)
            val lrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
            val tlrc = json.optJSONObject("tlyric")?.optString("lyric").orEmpty()
            parseLrcWithTranslation(lrc, tlrc)
        }
    }

    override suspend fun getRecommendations(): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply { put("csrf_token", extractCsrf()) }
            val (raw, _) = postWeapi("/weapi/v3/discovery/recommend/songs", req)
            val json = JSONObject(raw)
            checkAuthExpired(json.optInt("code", 0))
            val arr = json.optJSONObject("data")?.optJSONArray("dailySongs")
                ?: json.optJSONArray("recommend")
                ?: JSONArray()
            parseSongArray(arr)
        }
    }

    override suspend fun getUserPlaylists(): Result<List<PlaylistItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = cachedAccount.uid
            if (uid <= 0L) return@runCatching emptyList()
            val req = JSONObject().apply {
                put("uid", uid)
                put("limit", 40)
                put("offset", 0)
                put("includeVideo", false)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/user/playlist", req)
            val json = JSONObject(raw)
            checkAuthExpired(json.optInt("code", 0))
            val list = json.optJSONArray("playlist") ?: JSONArray()
            buildList {
                for (i in 0 until list.length()) {
                    val p = list.optJSONObject(i) ?: continue
                    add(
                        PlaylistItem(
                            id = p.optLong("id").toString(),
                            name = p.optString("name", "未命名歌单"),
                            coverUrl = p.optString("coverImgUrl").replace("http://", "https://"),
                            trackCount = p.optInt("trackCount"),
                            description = p.optString("description"),
                            sourceType = SourceType.NETEASE
                        )
                    )
                }
            }
        }
    }

    override suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().apply {
                put("id", playlistId)
                put("n", 1000)
                put("s", 8)
                put("csrf_token", extractCsrf())
            }
            val (raw, _) = postWeapi("/weapi/v6/playlist/detail", req)
            val playlistObj = JSONObject(raw).optJSONObject("playlist")
            val initialArr = playlistObj?.optJSONArray("tracks") ?: JSONArray()
            val result = parseSongArray(initialArr).toMutableList()
            val seenIds = result.mapTo(HashSet()) { it.id }

            // 网易云大歌单（如 300+ 首）tracks 可能只返回前 100 首，按 trackIds 自动分批补齐（最多 500 首）
            val trackIdsArr = playlistObj?.optJSONArray("trackIds") ?: JSONArray()
            val remainingIds = buildList {
                for (i in 0 until trackIdsArr.length()) {
                    val tid = trackIdsArr.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                    if (tid > 0L && seenIds.add(tid.toString())) {
                        add(tid)
                    }
                    if (result.size + size >= 500) break
                }
            }
            remainingIds.chunked(100).forEach { chunk ->
                runCatching {
                    val cArr = JSONArray()
                    chunk.forEach { id -> cArr.put(JSONObject().put("id", id)) }
                    val detailReq = JSONObject().apply {
                        put("c", cArr.toString())
                        put("csrf_token", extractCsrf())
                    }
                    val (dRaw, _) = postWeapi("/weapi/v3/song/detail", detailReq)
                    val songsArr = JSONObject(dRaw).optJSONArray("songs") ?: JSONArray()
                    result.addAll(parseSongArray(songsArr))
                }
            }
            result
        }
    }

    override suspend fun pingConnectivity(): ChannelCheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val res = createQrKey()
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (res.isSuccess) {
                ChannelCheckResult(SourceType.NETEASE, true, cost, "正常 ${cost}ms (weapi 可达)")
            } else {
                ChannelCheckResult(
                    SourceType.NETEASE,
                    false,
                    cost,
                    "失败: ${res.exceptionOrNull()?.message?.take(42) ?: "响应异常"}"
                )
            }
        } catch (t: Throwable) {
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ChannelCheckResult(SourceType.NETEASE, false, cost, "超时/拦截: ${t.message?.take(36)}")
        }
    }

    private fun parseSongArray(arr: JSONArray): List<TrackItem> = buildList {
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optLong("id").toString()
            if (id == "0") continue
            val title = s.optString("name", "未知曲目")
            val arArr = s.optJSONArray("ar") ?: s.optJSONArray("artists") ?: JSONArray()
            val artist = buildString {
                for (j in 0 until arArr.length()) {
                    val a = arArr.optJSONObject(j)?.optString("name").orEmpty()
                    if (a.isNotBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(a)
                    }
                }
            }.ifBlank { "未知歌手" }
            val alObj = s.optJSONObject("al") ?: s.optJSONObject("album")
            val album = alObj?.optString("name").orEmpty()
            val cover = alObj?.optString("picUrl").orEmpty().replace("http://", "https://")
            val duration = s.optLong("dt", s.optLong("duration", 0L))
            val fee = s.optInt("fee", 0)
            add(
                TrackItem(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover,
                    durationMs = duration,
                    sourceType = SourceType.NETEASE,
                    isVip = fee == 1
                )
            )
        }
    }

    private fun extractCookiePairs(setCookies: List<String>): String {
        val map = linkedMapOf<String, String>()
        cachedAccount.cookie.split(";").forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) map[part.substring(0, idx).trim()] = part.substring(idx + 1).trim()
        }
        setCookies.forEach { header ->
            val first = header.substringBefore(';')
            val idx = first.indexOf('=')
            if (idx > 0) {
                val k = first.substring(0, idx).trim()
                val v = first.substring(idx + 1).trim()
                if (v.isNotEmpty()) map[k] = v
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun extractCsrf(): String {
        val match = Regex("__csrf=([^;]+)").find(cachedAccount.cookie)
        return match?.groupValues?.getOrNull(1) ?: ""
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val PREFS_NAME = "binz_netease_auth"
        private const val KEY_COOKIE = "cookie"
        private const val KEY_UID = "uid"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_AVATAR = "avatar"
        private const val KEY_VIP = "vip"

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        const val ANDROID_UA =
            "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        fun generateQrBitmap(content: String, sizePx: Int = 360): Bitmap? {
            if (content.isBlank()) return null
            return runCatching {
                val hints = mapOf(
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                    EncodeHintType.MARGIN to 1
                )
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                for (y in 0 until sizePx) {
                    for (x in 0 until sizePx) {
                        bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                    }
                }
                bmp
            }.getOrNull()
        }

        fun parseLrcWithTranslation(lrc: String, tlrc: String): List<LyricLine> {
            val transMap = hashMapOf<Long, String>()
            val lineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
            tlrc.lines().forEach { line ->
                val matches = lineRegex.findAll(line).toList()
                val text = line.replace(lineRegex, "").trim()
                if (text.isNotEmpty()) {
                    matches.forEach { m ->
                        val time = matchToMs(m)
                        transMap[time / 200L] = text
                    }
                }
            }
            val result = mutableListOf<LyricLine>()
            lrc.lines().forEach { line ->
                val matches = lineRegex.findAll(line).toList()
                val text = line.replace(lineRegex, "").trim()
                if (matches.isNotEmpty() && text.isNotEmpty()) {
                    matches.forEach { m ->
                        val t = matchToMs(m)
                        result.add(LyricLine(t, text, transMap[t / 200L].orEmpty()))
                    }
                }
            }
            return result.sortedBy { it.timeMs }
        }

        private fun matchToMs(m: MatchResult): Long {
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val fracRaw = m.groupValues.getOrNull(3).orEmpty()
            val ms = when (fracRaw.length) {
                0 -> 0L
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                else -> fracRaw.take(3).toLongOrNull() ?: 0L
            }
            return min * 60_000L + sec * 1_000L + ms
        }
    }
}
