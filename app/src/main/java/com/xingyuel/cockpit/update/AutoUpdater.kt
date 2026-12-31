package com.xingyuel.cockpit.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.core.content.FileProvider
import com.xingyuel.cockpit.adb.LocalAdbClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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

    private fun updateDir(context: Context): File =
        com.xingyuel.cockpit.storage.BinzStorage.updateCacheDir(context)

    private fun versionedApkFile(context: Context, versionCode: Int): File =
        File(updateDir(context), "Binz-update-v${versionCode}.apk")

    private fun partApkFile(context: Context, versionCode: Int): File =
        File(updateDir(context), "Binz-update-v${versionCode}.apk.part")

    /**
     * 查找已下载且校验完整的对应版本 APK，避免误点取消或授权返回后重复下载
     */
    fun findCachedApk(context: Context, versionCode: Int): File? {
        if (versionCode <= 0) return null
        val file = versionedApkFile(context, versionCode)
        if (!file.exists() || file.length() < 100 * 1024L) return null
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            }
            if (pkgInfo != null && pkgInfo.packageName == context.packageName) {
                val apkVer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode
                }
                if (apkVer >= versionCode) file else null
            } else {
                null
            }
        }.getOrNull()
    }

    fun clearCachedApk(context: Context, versionCode: Int) {
        runCatching {
            versionedApkFile(context, versionCode).delete()
            partApkFile(context, versionCode).delete()
        }
    }

    private fun cleanupOldApks(context: Context, keepVersionCode: Int) {
        runCatching {
            val keepName = versionedApkFile(context, keepVersionCode).name
            updateDir(context).listFiles()?.forEach { f ->
                if (f.name.startsWith("Binz-update") && f.name != keepName) {
                    f.delete()
                }
            }
        }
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
            val curName = localVersionName(context)
            val hasNewer = remoteCode > curCode || (remoteCode >= curCode && compareVersionNames(remoteName, curName) > 0)
            if (hasNewer && remoteName.isNotBlank() && apkUrl.isNotBlank()) {
                RemoteUpdateInfo(remoteCode, remoteName, apkUrl, changelog, fallbackUrl)
            } else {
                null
            }
        }
    }

    private fun compareVersionNames(a: String, b: String): Int {
        val pa = a.trim().removePrefix("V").removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
        val pb = b.trim().removePrefix("V").removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    @Volatile
    private var activeDownloadConn: HttpURLConnection? = null

    fun abortActiveDownload(context: Context) {
        runCatching { activeDownloadConn?.disconnect() }
        activeDownloadConn = null
        runCatching {
            updateDir(context).listFiles()?.forEach { f ->
                if (f.name.startsWith("Binz-update") && f.name.endsWith(".part")) {
                    f.delete()
                }
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        versionCode: Int,
        apkUrl: String,
        fallbackApkUrl: String = "",
        forceRedownload: Boolean = false,
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!forceRedownload) {
            findCachedApk(context, versionCode)?.let { cached ->
                val len = cached.length()
                onProgress(100, len, len)
                return@withContext Result.success(cached)
            }
        } else {
            clearCachedApk(context, versionCode)
        }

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
            val res = downloadSingleApk(context, versionCode, url, onProgress)
            if (res.isSuccess) return@withContext res
            if (res.exceptionOrNull() is CancellationException) throw res.exceptionOrNull()!!
            lastResult = res
        }
        lastResult
    }

    private suspend fun downloadSingleApk(
        context: Context,
        versionCode: Int,
        apkUrl: String,
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val partFile = partApkFile(context, versionCode)
        val outFile = versionedApkFile(context, versionCode)
        try {
            currentCoroutineContext().ensureActive()
            if (partFile.exists()) partFile.delete()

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
                    FileOutputStream(partFile).use { output ->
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
                if (partFile.length() < 100 * 1024) {
                    throw IllegalStateException("安装包体积异常（${partFile.length()} 字节）")
                }
                if (outFile.exists()) outFile.delete()
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }
                cleanupOldApks(context, versionCode)
                onProgress(100, downloaded, if (total > 0L) total else downloaded)
                Result.success(outFile)
            } finally {
                finalConn.disconnect()
                if (activeDownloadConn === finalConn) activeDownloadConn = null
            }
        } catch (ce: CancellationException) {
            runCatching { if (partFile.exists()) partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (partFile.exists()) partFile.delete() }
            Result.failure(t)
        }
    }

    suspend fun installViaAdb(
        adbClient: LocalAdbClient,
        apkFile: File,
        onStatus: ((String) -> Unit)? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val path = apkFile.absolutePath
        val tmpApk = "/data/local/tmp/binz_upd.apk"
        val logFile = "/data/local/tmp/binz_upd.log"
        onStatus?.invoke("正在拷贝安装包到车机临时目录…")
        val cpRes = adbClient.execShell("rm -f $logFile && cp '$path' $tmpApk && echo CP_OK")
        val targetApk = if (cpRes.ok && cpRes.output.contains("CP_OK")) tmpApk else path
        onStatus?.invoke("正在静默安装 APK，请勿重复点击…")
        // V16.76 链式自动拉起新进程并落盘结果，防止误报成功
        val installCmd = "nohup sh -c 'pm install -r $targetApk > $logFile 2>&1 && (sleep 1 && am start -n com.xingyuel.cockpit/.MainActivity >/dev/null 2>&1)' >/dev/null 2>&1 & echo LAUNCHED"
        val res = adbClient.execShell(installCmd)
        if (!res.ok || !res.output.contains("LAUNCHED")) {
            return@withContext false to res.output.ifBlank { "ADB 未返回启动结果" }
        }
        // 轮询安装日志，直到出现 Success / Failure（成功时新进程会覆盖并拉起）
        repeat(75) { tick ->
            kotlinx.coroutines.delay(600L)
            val logRes = runCatching { adbClient.execShell("cat $logFile 2>/dev/null || true") }.getOrNull()
            val out = logRes?.output?.trim().orEmpty()
            if (out.contains("Success", ignoreCase = true)) {
                return@withContext true to "安装成功，即将自动重启…"
            }
            if (out.contains("Failure", ignoreCase = true) || out.contains("Error", ignoreCase = true)) {
                return@withContext false to out.lineSequence().lastOrNull().orEmpty().ifBlank { "ADB 安装失败" }
            }
            if (tick > 0 && tick % 5 == 0) {
                val elapsed = ((tick * 600) / 1000).coerceAtLeast(1)
                onStatus?.invoke("正在静默安装 APK（已等待 ${elapsed}s）…")
            }
        }
        false to "安装超时（可能仍在后台写入，请稍候或手动重试）"
    }

    suspend fun relaunchAppNow(context: Context, adbClient: LocalAdbClient? = null, adbConnected: Boolean = false) = withContext(Dispatchers.IO) {
        if (adbConnected && adbClient != null) {
            runCatching {
                adbClient.execShell("am start -n com.xingyuel.cockpit/.MainActivity")
            }
        }
        runCatching {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
            }
        }
    }

    fun installViaSystemUi(context: Context, apkFile: File): Pair<Boolean, String> {
        // Android 8+ / 小米 HyperOS 必须先授权「安装未知应用」，否则直接拉起安装器会被系统静默拦截
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val opened = runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                true
            }.getOrDefault(false)
            return if (opened) {
                false to "请先开启「允许安装未知应用」开关，返回后点「立即安装」即可（安装包已保存，无需重新下载）"
            } else {
                false to "请在系统设置中开启本应用的「安装未知应用」权限，然后点击「立即安装」（无需重新下载）"
            }
        }

        val uri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
        }.getOrElse { e ->
            return false to "读取本地安装包失败：${e.message ?: "请尝试重新下载"}"
        }

        fun grantToHandlers(intent: Intent) {
            runCatching {
                val resList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                }
                resList.forEach { ri ->
                    context.grantUriPermission(
                        ri.activityInfo.packageName,
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }

        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            grantToHandlers(intent)
            context.startActivity(intent)
            true to "已拉起系统安装器（安装包已缓存，如误点取消可随时再点「立即安装」）"
        }.recoverCatching {
            @Suppress("DEPRECATION")
            val fallbackIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            grantToHandlers(fallbackIntent)
            context.startActivity(fallbackIntent)
            true to "已拉起系统安装器（安装包已缓存，如误点取消可随时再点「立即安装」）"
        }.getOrElse { e ->
            false to "拉起系统安装器失败：${e.message ?: "请检查未知来源安装权限"}（安装包已保存，授权后可直接安装）"
        }
    }
}
