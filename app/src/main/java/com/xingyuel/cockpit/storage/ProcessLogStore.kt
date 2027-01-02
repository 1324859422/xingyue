package com.xingyuel.cockpit.storage

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V17.28 运行进程诊断日志（类似崩溃日志，专为排查「车上自动播放一下又暂停」、音频焦点抢占、媒体键拦截等疑难问题设计）：
 * - 内存保留最近 160 条，异步/轻量追加到本地文件，支持一键复制发给开发者分析。
 */
object ProcessLogStore {
    private const val MAX_MEMORY_LINES = 160
    private const val MAX_FILE_BYTES = 128 * 1024L
    private const val LOG_FILE_NAME = "binz_process_log.txt"

    private val lock = Any()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Volatile
    private var appCtx: Context? = null
    @Volatile
    private var watchdogStarted = false

    fun init(context: Context) {
        if (appCtx == null) {
            appCtx = context.applicationContext
            loadFromDisk()
        }
        startAnrWatchdog()
    }

    private fun startAnrWatchdog() {
        if (watchdogStarted) return
        watchdogStarted = true
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        Thread({
            var lastReportedFreezeAt = 0L
            while (true) {
                val responded = java.util.concurrent.CountDownLatch(1)
                mainHandler.post { responded.countDown() }
                val ok = runCatching { responded.await(8000L, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrDefault(true)
                if (!ok) {
                    val now = System.currentTimeMillis()
                    if (now - lastReportedFreezeAt > 15_000L) {
                        lastReportedFreezeAt = now
                        val mainThread = android.os.Looper.getMainLooper().thread
                        val stack = mainThread.stackTrace.take(18).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                        log("ANR_8S", "主线程卡死超过8秒! 堆栈: $stack")
                    }
                }
                runCatching { Thread.sleep(2500L) }
            }
        }, "BinzAnrWatchdog").apply { isDaemon = true }.start()
    }

    fun log(tag: String, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        val line = "[$ts] [$tag] $message"
        val updated: List<String>
        synchronized(lock) {
            val next = (_lines.value + line).takeLast(MAX_MEMORY_LINES)
            _lines.value = next
            updated = next
        }
        val ctx = appCtx ?: return
        Thread({
            runCatching {
                val f = File(ctx.filesDir, LOG_FILE_NAME)
                if (f.exists() && f.length() > MAX_FILE_BYTES) {
                    f.writeText(updated.joinToString("\n") + "\n", Charsets.UTF_8)
                } else {
                    f.appendText(line + "\n", Charsets.UTF_8)
                }
            }
        }, "BinzProcLog-Write").start()
    }

    private fun loadFromDisk() {
        val ctx = appCtx ?: return
        Thread({
            runCatching {
                val f = File(ctx.filesDir, LOG_FILE_NAME)
                if (f.exists()) {
                    val all = f.readLines(Charsets.UTF_8).takeLast(MAX_MEMORY_LINES)
                    synchronized(lock) {
                        _lines.value = all
                    }
                }
            }
        }, "BinzProcLog-Load").start()
    }

    fun exportReport(context: Context): String {
        val ctx = context.applicationContext
        val pm = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
        val verName = pm?.versionName ?: "unknown"
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pm?.longVersionCode ?: 0L else 0L
        val header = buildString {
            appendLine("=== Binz小助手 进程诊断日志 ===")
            appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
            appendLine("版本: V$verName ($verCode)")
            appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("--- 最近事件 (${_lines.value.size} 条) ---")
        }
        return header + _lines.value.joinToString("\n")
    }

    fun clear(context: Context) {
        synchronized(lock) {
            _lines.value = emptyList()
        }
        runCatching { File(context.applicationContext.filesDir, LOG_FILE_NAME).delete() }
    }
}
