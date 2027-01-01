package com.xingyuel.cockpit.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V16.91 轻量级本地闪退/崩溃日志记录器：
 * - 发生未捕获异常时同步落盘时间、版本、机型、线程名与完整堆栈（零额外权限、零性能损耗）
 * - 同时保存一份到 App 私有目录与 /sdcard/binzxy/崩溃日志（若可写），方便车主直接拷贝或一键复制
 */
object CrashLogStore {
    private const val DIR_NAME = "crash_logs"
    private const val LATEST_NAME = "latest_crash.txt"
    private const val MAX_KEEP_FILES = 10

    fun recordCrash(context: Context, thread: Thread, throwable: Throwable) {
        val now = Date()
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.CHINA)
        val fileFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val ver = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "V${pi.versionName} (${pi.longVersionCode})"
        }.getOrDefault("unknown")

        val report = buildString {
            appendLine("=== Binz小助手 闪退日志 ===")
            appendLine("时间: ${timeFmt.format(now)}")
            appendLine("版本: $ver")
            appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("线程: ${thread.name} (id=${thread.id})")
            appendLine("异常: ${throwable.javaClass.name}: ${throwable.message.orEmpty()}")
            appendLine("--- 堆栈信息 ---")
            append(Log.getStackTraceString(throwable))
        }

        // 1. 写入 App 私有目录（100% 可写，不受 Android 11+ 分区存储限制）
        runCatching {
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            File(dir, LATEST_NAME).writeText(report, Charsets.UTF_8)
            File(dir, "crash_${fileFmt.format(now)}.txt").writeText(report, Charsets.UTF_8)
            // 仅保留最近 MAX_KEEP_FILES 份历史日志
            val olds = dir.listFiles { f -> f.isFile && f.name.startsWith("crash_") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            olds.drop(MAX_KEEP_FILES).forEach { runCatching { it.delete() } }
        }

        // 2. 尝试同步一份到公共目录 binzxy/崩溃日志，方便文件管理器直接导出
        runCatching {
            @Suppress("DEPRECATION")
            val extRoot = Environment.getExternalStorageDirectory()
            val pubDir = File(extRoot, "binzxy/崩溃日志").apply { mkdirs() }
            File(pubDir, LATEST_NAME).writeText(report, Charsets.UTF_8)
            File(pubDir, "crash_${fileFmt.format(now)}.txt").writeText(report, Charsets.UTF_8)
        }
    }

    fun readLatestCrash(context: Context): String? {
        return runCatching {
            val f = File(context.filesDir, "$DIR_NAME/$LATEST_NAME")
            if (f.exists() && f.length() > 0L) f.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    fun clearLogs(context: Context) {
        runCatching {
            val dir = File(context.filesDir, DIR_NAME)
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        runCatching {
            @Suppress("DEPRECATION")
            val pubDir = File(Environment.getExternalStorageDirectory(), "binzxy/崩溃日志")
            pubDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }
}
