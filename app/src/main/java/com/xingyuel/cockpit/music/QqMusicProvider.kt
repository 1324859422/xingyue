package com.xingyuel.cockpit.music

import android.content.Context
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

/**
 * QQ 音乐纯本地直连 Provider（无中转服务器）
 * - 支持 QQ 扫码登录（ssl.ptlogin2.qq.com ptqrshow / ptqrlogin）
 * - 支持微信扫码登录（open.weixin.qq.com qrconnect）
 * - 登录态持久化于 SharedPreferences，检测到失效（code=1000/301/401）自动清除并回调重新扫码
 * - 直连 u.y.qq.com/cgi-bin/musicu.fcg 实现搜索、热歌/推荐、歌单、我喜欢、歌词与播放直链
 */
class QqMusicProvider(context: Context) : MusicSourceProvider {
    override val sourceType: SourceType = SourceType.QQ
    override val displayName: String = "QQ音乐"

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedAccount: QqAccount = loadAccountFromPrefs()

    @Volatile
    var onAuthExpired: ((reason: String) -> Unit)? = null

    fun getCachedAccount(): QqAccount = cachedAccount

    private fun loadAccountFromPrefs(): QqAccount {
        val uin = prefs.getString(KEY_UIN, "").orEmpty()
        val nickname = prefs.getString(KEY_NICK, "").orEmpty()
        val cookie = prefs.getString(KEY_COOKIE, "").orEmpty()
        val methodName = prefs.getString(KEY_METHOD, QqLoginMethod.QQ_QR.name).orEmpty()
        val method = QqLoginMethod.entries.firstOrNull { it.name == methodName } ?: QqLoginMethod.QQ_QR
        return QqAccount(uin = uin, nickname = nickname, cookie = cookie, method = method)
    }

    private fun saveAccount(account: QqAccount) {
        cachedAccount = account
        prefs.edit()
            .putString(KEY_UIN, account.uin)
            .putString(KEY_NICK, account.nickname)
            .putString(KEY_COOKIE, account.cookie)
            .putString(KEY_METHOD, account.method.name)
            .apply()
    }

    fun logout() {
        saveAccount(QqAccount())
    }

    private fun expireIfNeeded(code: Int, message: String = "") {
        if (!cachedAccount.isLoggedIn) return
        if (code == 1000 || code == 301 || code == 401 || code == -1310) {
            logout()
            onAuthExpired?.invoke(
                if (message.isNotBlank()) "QQ音乐登录已失效：$message" else "QQ音乐登录已失效，请重新扫码"
            )
        }
    }

    private fun postMusicu(payload: JSONObject): JSONObject {
        val conn = (URL("https://u.y.qq.com/cgi-bin/musicu.fcg").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Referer", REFERER)
            setRequestProperty("Origin", "https://y.qq.com")
            setRequestProperty("User-Agent", DESKTOP_UA)
            if (cachedAccount.cookie.isNotBlank()) {
                setRequestProperty("Cookie", cachedAccount.cookie)
            }
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
            val code = conn.responseCode
            if (code == 401) expireIfNeeded(401)
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: "{}"
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    // ---------- QQ 扫码登录 ----------

    data class QqQrSession(
        val pngBytes: ByteArray,
        val qrsig: String,
        val loginSig: String = "",
        val sessionCookies: Map<String, String> = emptyMap()
    )

    private fun parseSetCookiesInto(conn: HttpURLConnection, jar: MutableMap<String, String>) {
        conn.headerFields
            .filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }
            .values.flatten()
            .forEach { header ->
                val kv = header.substringBefore(';')
                val idx = kv.indexOf('=')
                if (idx > 0) {
                    val k = kv.substring(0, idx).trim()
                    val v = kv.substring(idx + 1).trim()
                    if (v.isNotEmpty()) jar[k] = v
                }
            }
    }

    private fun formatCookieHeader(jar: Map<String, String>): String =
        jar.entries.joinToString("; ") { "${it.key}=${it.value}" }

    suspend fun createQqQrCode(): Result<QqQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val jar = linkedMapOf<String, String>()
            // 1. 先访问 xlogin 获取 pt_login_sig 及完整会话 Cookie（缺此步会导致 ptqrlogin 返回 HTTP 403）
            val xloginUrl = "https://xui.ptlogin2.qq.com/cgi-bin/xlogin?appid=716027609&daid=383&style=33&login_text=%E7%99%BB%E5%BD%95&hide_title_bar=1&hide_border=1&target=self&s_url=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump&pt_3rd_aid=100497308&pt_feedback_link=https%3A%2F%2Fsupport.qq.com%2Fproducts%2F77942"
            val xConn = (URL(xloginUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", DESKTOP_UA)
            }
            try {
                xConn.inputStream.use { it.readBytes() }
                parseSetCookiesInto(xConn, jar)
            } finally {
                xConn.disconnect()
            }
            val loginSig = jar["pt_login_sig"].orEmpty()

            // 2. 拉取二维码图片与 qrsig
            val t = Math.random()
            val url = "https://ssl.ptlogin2.qq.com/ptqrshow?appid=716027609&e=2&l=M&s=3&d=72&v=4&t=$t&daid=383&pt_3rd_aid=100497308"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Referer", "https://xui.ptlogin2.qq.com/")
                setRequestProperty("User-Agent", DESKTOP_UA)
                if (jar.isNotEmpty()) setRequestProperty("Cookie", formatCookieHeader(jar))
            }
            try {
                parseSetCookiesInto(conn, jar)
                val qrsig = jar["qrsig"].orEmpty()
                require(qrsig.isNotBlank()) { "未获取到 QQ 二维码 qrsig" }
                val bytes = conn.inputStream.use { it.readBytes() }
                require(bytes.isNotEmpty()) { "QQ 二维码图片为空" }
                QqQrSession(bytes, qrsig, loginSig, jar)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun pollQqQrCode(session: QqQrSession): Result<Pair<Int, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val ptqrtoken = computePtqrtoken(session.qrsig)
            val url = "https://ssl.ptlogin2.qq.com/ptqrlogin?u1=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump&ptqrtoken=$ptqrtoken&ptredirect=0&h=1&t=1&g=1&from_ui=1&ptlang=2052&action=0-0-${System.currentTimeMillis()}&js_ver=23090115&js_type=1&login_sig=${URLEncoder.encode(session.loginSig, "UTF-8")}&pt_uistyle=40&aid=716027609&daid=383&pt_3rd_aid=100497308"
            val pollCookies = LinkedHashMap(session.sessionCookies).apply {
                put("qrsig", session.qrsig)
            }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Referer", "https://xui.ptlogin2.qq.com/")
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Cookie", formatCookieHeader(pollCookies))
            }
            val text = try {
                val httpCode = conn.responseCode
                val stream = if (httpCode in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                if (httpCode !in 200..299) {
                    throw IllegalStateException("QQ 轮询返回 HTTP $httpCode")
                }
                body
            } finally {
                conn.disconnect()
            }
            // 返回格式：ptuiCB('66','0','','0','二维码未失效。', '')
            val parts = Regex("'([^']*)'").findAll(text).map { it.groupValues[1] }.toList()
            val code = parts.getOrNull(0)?.toIntOrNull() ?: -1
            val redirectUrl = parts.getOrNull(2).orEmpty()
            val msg = parts.getOrNull(4).orEmpty()
            val nickname = parts.getOrNull(5).orEmpty()
            if (code == 0) {
                val cookies = if (redirectUrl.isNotBlank()) {
                    followRedirectForCookies(redirectUrl, session.sessionCookies)
                } else {
                    LinkedHashMap(session.sessionCookies)
                }
                val uin = extractUin(cookies)
                val mergedCookie = formatCookieHeader(cookies)
                saveAccount(
                    QqAccount(
                        uin = uin,
                        nickname = nickname.ifBlank { if (uin.isNotBlank()) "QQ用户 $uin" else "QQ音乐用户" },
                        cookie = mergedCookie,
                        method = QqLoginMethod.QQ_QR
                    )
                )
            }
            code to msg
        }
    }

    private fun followRedirectForCookies(
        startUrl: String,
        initialCookies: Map<String, String> = emptyMap()
    ): Map<String, String> {
        val jar = LinkedHashMap(initialCookies)
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Referer", "https://xui.ptlogin2.qq.com/")
                if (jar.isNotEmpty()) {
                    setRequestProperty("Cookie", formatCookieHeader(jar))
                }
            }
            try {
                conn.responseCode
                parseSetCookiesInto(conn, jar)
                val loc = conn.getHeaderField("Location") ?: return jar
                current = if (loc.startsWith("http")) loc else URL(URL(current), loc).toString()
            } finally {
                conn.disconnect()
            }
        }
        return jar
    }

    // ---------- 微信扫码登录 ----------

    data class WechatQrSession(val uuid: String, val pngBytes: ByteArray)

    suspend fun createWechatQrCode(): Result<WechatQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val pageUrl = "https://open.weixin.qq.com/connect/qrconnect?appid=wx48db31d50e334801&redirect_uri=https%3A%2F%2Fy.qq.com%2Fportal%2Fwx_redirect.html%3Flogin_type%3D2&response_type=code&scope=snsapi_login&state=STATE"
            val conn = (URL(pageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Referer", REFERER)
                setRequestProperty("User-Agent", DESKTOP_UA)
            }
            val html = try {
                conn.inputStream.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
            } finally {
                conn.disconnect()
            }
            val uuid = Regex("""/connect/qrcode/([A-Za-z0-9_-]+)""").find(html)?.groupValues?.getOrNull(1).orEmpty()
            require(uuid.isNotBlank()) { "未获取到微信登录二维码 uuid" }

            val imgConn = (URL("https://open.weixin.qq.com/connect/qrcode/$uuid").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Referer", "https://open.weixin.qq.com/")
                setRequestProperty("User-Agent", DESKTOP_UA)
            }
            val pngBytes = try {
                imgConn.inputStream.use { it.readBytes() }
            } finally {
                imgConn.disconnect()
            }
            require(pngBytes.isNotEmpty()) { "微信二维码图片为空" }
            WechatQrSession(uuid, pngBytes)
        }
    }

    suspend fun pollWechatQrCode(uuid: String): Result<Pair<Int, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://long.open.weixin.qq.com/connect/l/qrconnect?uuid=$uuid&_=${System.currentTimeMillis()}"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 18000
                setRequestProperty("Referer", "https://open.weixin.qq.com/")
                setRequestProperty("User-Agent", DESKTOP_UA)
            }
            val text = try {
                conn.inputStream.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
            } finally {
                conn.disconnect()
            }
            // 返回格式：window.wx_errcode=405;window.wx_code='...';
            val errCode = Regex("""wx_errcode=(\d+)""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
            val wxCode = Regex("""wx_code='([^']*)'""").find(text)?.groupValues?.getOrNull(1).orEmpty()
            if (errCode == 405 && wxCode.isNotBlank()) {
                val exchanged = exchangeWechatCode(wxCode)
                if (exchanged) {
                    return@runCatching 405 to "微信登录成功"
                } else {
                    return@runCatching 405 to "已确认微信授权，正在同步会话（若无歌单请尝试 QQ 扫码）"
                }
            }
            errCode to when (errCode) {
                408 -> "请使用手机微信扫码"
                404 -> "已扫码，请在微信上点击确认登录"
                402, 403 -> "二维码已过期或已取消"
                else -> "等待微信扫码…"
            }
        }
    }

    private fun exchangeWechatCode(code: String): Boolean = runCatching {
        val payload = JSONObject().apply {
            put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
            put("req", JSONObject().apply {
                put("module", "QQConnectLogin.LoginServer")
                put("method", "QQLogin")
                put("param", JSONObject().apply {
                    put("code", code)
                    put("strAppid", "wx48db31d50e334801")
                    put("login_type", 2)
                })
            })
        }
        val res = postMusicu(payload)
        val data = res.optJSONObject("req")?.optJSONObject("data")
        val musicKey = data?.optString("musickey").orEmpty()
        val openId = data?.optString("openid").orEmpty()
        val uin = data?.optString("uin").orEmpty()
        val nick = data?.optString("nick").orEmpty()
        if (musicKey.isNotBlank()) {
            val cookie = "uin=$uin; qqmusic_key=$musicKey; qm_keyst=$musicKey; openid=$openId"
            saveAccount(
                QqAccount(
                    uin = uin.ifBlank { openId },
                    nickname = nick.ifBlank { "微信音乐用户" },
                    cookie = cookie,
                    method = QqLoginMethod.WECHAT_QR
                )
            )
            true
        } else false
    }.getOrDefault(false)

    private fun computePtqrtoken(qrsig: String): Int {
        var e = 0
        for (ch in qrsig) {
            e += (e shl 5) + ch.code
        }
        return e and 0x7fffffff
    }

    private fun extractUin(cookies: Map<String, String>): String {
        val raw = cookies["uin"].orEmpty().ifBlank { cookies["ptui_loginuin"].orEmpty() }
        return raw.removePrefix("o").trimStart('0').ifBlank { raw }
    }

    // ---------- MusicSourceProvider 实现 ----------

    override suspend fun search(keyword: String, page: Int): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
                put("req", JSONObject().apply {
                    put("module", "music.search.SearchCgiService")
                    put("method", "DoSearchForQQMusicDesktop")
                    put("param", JSONObject().apply {
                        put("query", keyword.trim())
                        put("search_type", 0)
                        put("num_per_page", 25)
                        put("page_num", page.coerceAtLeast(1))
                    })
                })
            }
            val res = postMusicu(payload)
            val list = res.optJSONObject("req")
                ?.optJSONObject("data")
                ?.optJSONObject("body")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: JSONArray()
            parseSongList(list)
        }
    }

    override suspend fun getRecommendations(): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        getToplistTracks(26) // 热歌榜
    }

    private fun getToplistTracks(topId: Int): Result<List<TrackItem>> = runCatching {
        val payload = JSONObject().apply {
            put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
            put("req", JSONObject().apply {
                put("module", "musicToplist.ToplistInfoServer")
                put("method", "GetDetail")
                put("param", JSONObject().apply {
                    put("topId", topId)
                    put("offset", 0)
                    put("num", 30)
                })
            })
        }
        val res = postMusicu(payload)
        val arr = res.optJSONObject("req")?.optJSONObject("data")?.optJSONArray("songInfoList") ?: JSONArray()
        parseSongList(arr)
    }

    private fun computeGtk(cookie: String): Int {
        val token = Regex("(?:qm_keyst|qqmusic_key|p_skey|skey)=([^;]+)")
            .find(cookie)?.groupValues?.getOrNull(1).orEmpty()
        var hash = 5381
        for (ch in token) {
            hash += (hash shl 5) + ch.code
        }
        return hash and 0x7fffffff
    }

    private fun cleanNumericUin(raw: String): String =
        raw.filter { it.isDigit() }.trimStart('0').ifBlank { raw.filter { it.isDigit() } }

    private fun httpGetJson(url: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Referer", REFERER)
            setRequestProperty("Origin", "https://y.qq.com")
            setRequestProperty("User-Agent", DESKTOP_UA)
            if (cachedAccount.cookie.isNotBlank()) {
                setRequestProperty("Cookie", cachedAccount.cookie)
            }
        }
        val raw = try {
            conn.inputStream.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
        } finally {
            conn.disconnect()
        }
        val trimmed = raw.trim()
        val jsonStr = if (trimmed.startsWith("{")) trimmed else {
            val l = trimmed.indexOf('(')
            val r = trimmed.lastIndexOf(')')
            if (l in 0 until r) trimmed.substring(l + 1, r) else trimmed
        }
        return JSONObject(jsonStr)
    }

    override suspend fun getUserPlaylists(): Result<List<PlaylistItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val personal = mutableListOf<PlaylistItem>()
            val charts = listOf(
                PlaylistItem("top_26", "🔥 QQ 热歌榜", "", 30, "官方热歌精选", SourceType.QQ),
                PlaylistItem("top_4", "⚡ QQ 流行指数榜", "", 30, "流行实时榜", SourceType.QQ),
                PlaylistItem("top_62", "🚀 QQ 飙升榜", "", 30, "热度飙升曲目", SourceType.QQ)
            )
            if (cachedAccount.isLoggedIn && cachedAccount.uin.isNotBlank()) {
                val uinNum = cleanNumericUin(cachedAccount.uin)
                val gtk = computeGtk(cachedAccount.cookie)
                // 通道 1：用户主页（含「我喜欢的音乐」+ 自建歌单）
                runCatching {
                    val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg" +
                        "?g_tk=$gtk&g_tk_new_20200303=$gtk&loginUin=$uinNum&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&cid=205360838&ct=20&userid=$uinNum&reqfrom=1&reqtype=0"
                    val json = httpGetJson(url)
                    val code = json.optInt("code", 0)
                    if (code == 1000 || code == 301) {
                        expireIfNeeded(code)
                    } else {
                        val data = json.optJSONObject("data")
                        val mymusic = data?.optJSONArray("mymusic")
                        if (mymusic != null && mymusic.length() > 0) {
                            val fav = mymusic.optJSONObject(0)
                            val favId = fav?.optString("id").orEmpty()
                            if (favId.isNotBlank()) {
                                personal.add(
                                    PlaylistItem(
                                        id = "diss_$favId",
                                        name = "❤️ 我喜欢的音乐",
                                        trackCount = fav?.optInt("num0") ?: 0,
                                        description = "QQ音乐红心收藏",
                                        sourceType = SourceType.QQ
                                    )
                                )
                            }
                        }
                        val mydiss = data?.optJSONObject("mydiss")?.optJSONArray("list")
                        if (mydiss != null) {
                            for (i in 0 until mydiss.length()) {
                                val d = mydiss.optJSONObject(i) ?: continue
                                val id = d.optString("dissid")
                                if (id.isBlank()) continue
                                if (personal.none { it.id == "diss_$id" }) {
                                    personal.add(
                                        PlaylistItem(
                                            id = "diss_$id",
                                            name = d.optString("title", "我的歌单"),
                                            coverUrl = d.optString("picurl"),
                                            trackCount = d.optString("subtitle").filter { it.isDigit() }.toIntOrNull() ?: 0,
                                            description = d.optString("subtitle"),
                                            sourceType = SourceType.QQ
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                // 通道 2：备用自建歌单接口（解决部分扫码登录态主页接口返回空 mydiss 的问题）
                if (personal.isEmpty() && cachedAccount.isLoggedIn) {
                    runCatching {
                        val url2 = "https://c.y.qq.com/rsc/fcgi-bin/fcg_get_user_created_diss" +
                            "?hostuin=$uinNum&sin=0&size=40&g_tk=$gtk&loginUin=$uinNum&format=json&inCharset=utf8&outCharset=utf-8&platform=yqq.json&needNewCode=0"
                        val json2 = httpGetJson(url2)
                        val dissList = json2.optJSONObject("data")?.optJSONArray("disslist")
                        if (dissList != null) {
                            for (i in 0 until dissList.length()) {
                                val d = dissList.optJSONObject(i) ?: continue
                                val tid = d.optString("tid")
                                if (tid.isBlank() || tid == "0") continue
                                val title = d.optString("diss_name", "我的歌单")
                                if (personal.none { it.id == "diss_$tid" }) {
                                    personal.add(
                                        PlaylistItem(
                                            id = "diss_$tid",
                                            name = if (title.contains("喜欢")) "❤️ $title" else title,
                                            coverUrl = d.optString("diss_cover"),
                                            trackCount = d.optInt("song_cnt", 0),
                                            description = if (d.optInt("song_cnt", 0) > 0) "${d.optInt("song_cnt")} 首" else "我的 QQ 歌单",
                                            sourceType = SourceType.QQ
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 个人歌单优先排在官方榜单前面
            personal + charts
        }
    }

    override suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> = withContext(Dispatchers.IO) {
        if (playlistId.startsWith("top_")) {
            val topId = playlistId.removePrefix("top_").toIntOrNull() ?: 26
            return@withContext getToplistTracks(topId)
        }
        val dissId = playlistId.removePrefix("diss_").toLongOrNull() ?: return@withContext Result.success(emptyList())
        runCatching {
            val allTracks = mutableListOf<TrackItem>()
            val pageSize = 60
            var begin = 0
            while (begin < 300) {
                val payload = JSONObject().apply {
                    put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
                    put("req", JSONObject().apply {
                        put("module", "music.srfDissInfo.aiDissInfo")
                        put("method", "uniform_get_Dissinfo")
                        put("param", JSONObject().apply {
                            put("disstid", dissId)
                            put("enc_host_uin", "")
                            put("tag", 1)
                            put("userinfo", 1)
                            put("song_begin", begin)
                            put("song_num", pageSize)
                        })
                    })
                }
                val res = postMusicu(payload)
                val songs = res.optJSONObject("req")?.optJSONObject("data")?.optJSONArray("songlist") ?: JSONArray()
                val page = parseSongList(songs)
                if (page.isEmpty()) break
                allTracks.addAll(page)
                if (page.size < pageSize) break
                begin += pageSize
            }
            allTracks
        }
    }

    override suspend fun getPlayUrl(track: TrackItem): Result<PlayableStream> = withContext(Dispatchers.IO) {
        runCatching {
            val uin = cachedAccount.uin.ifBlank { "0" }
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply { put("uin", uin); put("format", "json"); put("ct", 24); put("cv", 0) })
                put("req_0", JSONObject().apply {
                    put("module", "vkey.GetVkeyServer")
                    put("method", "CgiGetVkey")
                    put("param", JSONObject().apply {
                        put("guid", "1000000000")
                        put("songmid", JSONArray().put(track.id))
                        put("songtype", JSONArray().put(0))
                        put("uin", uin)
                        put("loginflag", 1)
                        put("platform", "20")
                    })
                })
            }
            val res = postMusicu(payload)
            val data = res.optJSONObject("req_0")?.optJSONObject("data")
            val purl = data?.optJSONArray("midurlinfo")?.optJSONObject(0)?.optString("purl").orEmpty()
            val sip = data?.optJSONArray("sip")?.optString(0).orEmpty().ifBlank { "https://ws.stream.qqmusic.qq.com/" }
            if (purl.isBlank()) {
                error("暂无法获取播放链接（可能需要登录后或开通 VIP）")
            }
            PlayableStream(
                url = "$sip$purl",
                headers = mapOf(
                    "Referer" to REFERER,
                    "User-Agent" to DESKTOP_UA
                )
            )
        }
    }

    override suspend fun getLyrics(track: TrackItem): Result<List<LyricLine>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${URLEncoder.encode(track.id, "UTF-8")}&format=json&nobase64=1"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Referer", REFERER)
                setRequestProperty("User-Agent", DESKTOP_UA)
            }
            val raw = try {
                conn.inputStream.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
            } finally {
                conn.disconnect()
            }
            val json = JSONObject(raw)
            val lrc = json.optString("lyric")
            val trans = json.optString("trans")
            NeteaseMusicProvider.parseLrcWithTranslation(lrc, trans)
        }
    }

    override suspend fun pingConnectivity(): ChannelCheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val res = getToplistTracks(26)
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (res.isSuccess && res.getOrDefault(emptyList()).isNotEmpty()) {
                ChannelCheckResult(SourceType.QQ, true, cost, "正常 ${cost}ms (musicu 可达)")
            } else {
                ChannelCheckResult(SourceType.QQ, false, cost, "失败: ${res.exceptionOrNull()?.message?.take(36)}")
            }
        } catch (t: Throwable) {
            val cost = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ChannelCheckResult(SourceType.QQ, false, cost, "超时/拦截: ${t.message?.take(36)}")
        }
    }

    private fun parseSongList(arr: JSONArray): List<TrackItem> = buildList {
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val mid = s.optString("mid").ifBlank { s.optString("songmid") }
            if (mid.isBlank()) continue
            val title = s.optString("title").ifBlank { s.optString("name", "未知曲目") }
            val singers = s.optJSONArray("singer") ?: JSONArray()
            val artist = buildString {
                for (j in 0 until singers.length()) {
                    val n = singers.optJSONObject(j)?.optString("name").orEmpty()
                    if (n.isNotBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(n)
                    }
                }
            }.ifBlank { "未知歌手" }
            val albumObj = s.optJSONObject("album")
            val albumName = albumObj?.optString("name").orEmpty()
            val albumMid = albumObj?.optString("mid").orEmpty()
            val cover = if (albumMid.isNotBlank()) {
                "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
            } else ""
            val durationMs = s.optLong("interval", 0L) * 1000L
            val payPlay = s.optJSONObject("pay")?.optInt("pay_play", 0) ?: 0
            add(
                TrackItem(
                    id = mid,
                    title = title,
                    artist = artist,
                    album = albumName,
                    coverUrl = cover,
                    durationMs = durationMs,
                    sourceType = SourceType.QQ,
                    isVip = payPlay == 1
                )
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "binz_qq_auth"
        private const val KEY_UIN = "uin"
        private const val KEY_NICK = "nickname"
        private const val KEY_COOKIE = "cookie"
        private const val KEY_METHOD = "method"
        const val REFERER = "https://y.qq.com/"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
