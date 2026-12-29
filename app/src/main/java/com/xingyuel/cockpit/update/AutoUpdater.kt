package com.xingyuel.cockpit.update

import android.content.Context
import android.content.Intent
import android.util.Base64
import androidx.core.content.FileProvider
import com.xingyuel.cockpit.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class RemoteUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String,
    val fallbackApkUrl: String = ""
)

object AutoUpdater {
    const val VERSION_JSON_URL = "https://gitee.com/byteing/bin/raw/master/version.json"
    private const val VERSION_API_URL = "https://gitee.com/api/v5/repos/byteing/bin/contents/version.json"

    fun localVersionCode(context: Context): Int {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        }.getOrDefault(0)
    }

    fun localVersionName(context: Context): String {
        return runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
        }.getOrDefault("unknown")
    }

    private fun fetchText(urlStr: String): String {
        val url = URL("$urlStr?t=${System.currentTimeMillis()}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 10000
            requestMethod = "GET"
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9) AppleWebKit/537.36")
            setRequestProperty("Connection", "close")
            setRequestProperty("Accept", "application/json,text/plain,*/*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun checkForUpdate(context: Context): Result<RemoteUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val body = runCatching {
                fetchText(VERSION_JSON_URL)
            }.getOrElse {
                val apiRaw = fetchText(VERSION_API_URL)
                val apiJson = JSONObject(apiRaw)
                val b64 = apiJson.optString("content", "").replace("\n", "").replace("\r", "")
                if (b64.isBlank()) throw IllegalStateException("Gitee 尚未上传 version.json")
                String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            }
            val json = JSONObject(body)
            val remoteCode = json.optInt("versionCode", 0)
            val remoteName = json.optString("versionName", "")
            val apkUrl = json.optString("apkUrl", "https://gitee.com/byteing/bin/raw/master/Binz-latest.apk")
            val fallbackUrl = json.optString("fallbackApkUrl", "")
            val changelog = json.optString("changelog", "发现新版本，支持自动更新安装")
            val curCode = localVersionCode(context)
            if (remoteCode > curCode && remoteName.isNotBlank() && apkUrl.isNotBlank()) {
                RemoteUpdateInfo(remoteCode, remoteName, apkUrl, changelog, fallbackUrl)
            } else {
                null
            }
        }
    }

    @Volatile
    private var activeDownloadConn: HttpURLConnection? = null

    fun abortActiveDownload(context: Context) {
        runCatching { activeDownloadConn?.disconnect() }
        activeDownloadConn = null
        runCatching {
            val targetDir = context.getExternalFilesDir(null) ?: context.cacheDir
            val outFile = File(targetDir, "Binz-update.apk")
            if (outFile.exists()) outFile.delete()
        }
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        fallbackApkUrl: String = "",
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val candidates = linkedSetOf<String>()
        val rawInputs = listOf(apkUrl, fallbackApkUrl).map { it.trim() }.filter { it.isNotBlank() }
        val ghRaw = rawInputs
            .firstOrNull { it.contains("https://github.com/") }
            ?.let { it.substring(it.indexOf("https://github.com/")) }
        // V14.0 无 VPN 下载优化：国内 GitHub 镜像优先于直链，避免卡在 1%
        if (!ghRaw.isNullOrBlank()) {
            candidates.add("https://ghproxy.net/$ghRaw")
            candidates.add("https://gh-proxy.org/$ghRaw")
            candidates.add("https://gh-proxy.com/$ghRaw")
        }
        // 非 GitHub 直链（如 Gitee）保持靠前，raw github.com 放到最后兜底
        rawInputs.filterNot { it == ghRaw || it.startsWith("https://github.com/") }.forEach { candidates.add(it) }
        if (!ghRaw.isNullOrBlank()) {
            candidates.add(ghRaw)
        }
        rawInputs.forEach { candidates.add(it) }
        var lastResult: Result<File> = Result.failure(IllegalStateException("无有效下载地址"))
        for (url in candidates) {
            currentCoroutineContext().ensureActive()
            val res = downloadSingleApk(context, url, onProgress)
            if (res.isSuccess) return@withContext res
            if (res.exceptionOrNull() is CancellationException) throw res.exceptionOrNull()!!
            lastResult = res
        }
        lastResult
    }

    private suspend fun downloadSingleApk(
        context: Context,
        apkUrl: String,
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val targetDir = context.getExternalFilesDir(null) ?: context.cacheDir
        val outFile = File(targetDir, "Binz-update.apk")
        try {
            currentCoroutineContext().ensureActive()
            if (outFile.exists()) outFile.delete()

            // 不再给 APK 链接拼 ?t= 时间戳，并手动跟随 301/302/307/308 跨站重定向
            var currentUrl = URL(apkUrl)
            var conn: HttpURLConnection? = null
            var hops = 0
            while (hops < 6) {
                currentCoroutineContext().ensureActive()
                val c = (currentUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 20000
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9) AppleWebKit/537.36")
                    setRequestProperty("Accept", "*/*")
                    setRequestProperty("Connection", "close")
                }
                activeDownloadConn = c
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) throw IllegalStateException("重定向缺少目标地址")
                    currentUrl = URL(currentUrl, loc)
                    hops++
                    continue
                }
                conn = c
                break
            }
            val finalConn = conn ?: throw IllegalStateException("重定向次数过多")
            activeDownloadConn = finalConn
            try {
                val code = finalConn.responseCode
                if (code !in 200..299) throw IllegalStateException("下载失败 HTTP $code")
                val rawTotal = finalConn.contentLengthLong
                val total = if (rawTotal > 0L) rawTotal else 0L
                var downloaded = 0L
                var lastReportMs = 0L
                var lastPct = -1
                val startDownloadMs = System.currentTimeMillis()
                finalConn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            if (System.currentTimeMillis() - startDownloadMs > 120_000L) {
                                throw IllegalStateException("该通道超过 2 分钟未下完，自动切换国内通道")
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                            val nowMs = System.currentTimeMillis()
                            if (pct != lastPct || nowMs - lastReportMs >= 160L) {
                                lastPct = pct
                                lastReportMs = nowMs
                                onProgress(pct, downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(100, downloaded, if (total > 0L) total else downloaded)
                if (outFile.length() < 100 * 1024) {
                    throw IllegalStateException("安装包体积异常（${outFile.length()} 字节）")
                }
                Result.success(outFile)
            } finally {
                finalConn.disconnect()
                if (activeDownloadConn === finalConn) activeDownloadConn = null
            }
        } catch (ce: CancellationException) {
            runCatching { if (outFile.exists()) outFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (outFile.exists()) outFile.delete() }
            Result.failure(t)
        }
    }

    suspend fun installViaAdb(adbClient: LocalAdbClient, apkFile: File): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val path = apkFile.absolutePath
        val cpRes = adbClient.execShell("cp '$path' /data/local/tmp/binz_upd.apk && echo CP_OK")
        if (!cpRes.ok || !cpRes.output.contains("CP_OK")) {
            return@withContext (false to cpRes.output.ifBlank { "复制安装包到临时目录失败" })
        }
        // 使用独立后台子进程执行覆盖安装并在安装完成后自动拉起主界面，避免覆盖瞬间进程被杀导致 am start 中断
        val installCmd = "nohup sh -c 'pm install -r -d /data/local/tmp/binz_upd.apk && rm -f /data/local/tmp/binz_upd.apk && sleep 1 && am start -n com.xingyuel.cockpit/.MainActivity' >/dev/null 2>&1 & echo LAUNCHED"
        val res = adbClient.execShell(installCmd)
        val ok = res.ok && (res.output.contains("LAUNCHED") || res.output.contains("Success", ignoreCase = true))
        ok to if (ok) "已启动静默覆盖安装，完成后将自动重新打开助手" else res.output.ifBlank { "ADB 未返回结果" }
    }

    fun installViaSystemUi(context: Context, apkFile: File): Pair<Boolean, String> {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true to "已拉起系统安装器，请点击「安装」完成更新"
        }.getOrElse { e ->
            false to "拉起系统安装器失败：${e.message ?: "请检查未知来源安装权限"}"
        }
    }
}
