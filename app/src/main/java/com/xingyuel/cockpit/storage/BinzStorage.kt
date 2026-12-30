package com.xingyuel.cockpit.storage

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Binz小助手统一文件存储中心（V15.67）
 * 根目录：/storage/emulated/0/binzxy/（若暂无外部存储权限则自动回退至应用专属外部目录/binzxy）
 *
 * 子目录结构：
 * - binzxy/传输文件/     手机↔车机双向互传接收的文件
 * - binzxy/抓取数据/     实车接口探测报告、QNX 仪表扫描与备份数据
 * - binzxy/仪表皮肤/     导入的自定义仪表盘皮肤图片
 * - binzxy/主题壁纸/     导入的屏保壁纸、动态视频壁纸与壁纸库
 * - binzxy/自定义音效/   自定义车机提示音文件
 * - binzxy/更新与缓存/   应用更新 APK 与临时缓存文件
 */
object BinzStorage {

    const val ROOT_DIR_NAME = "binzxy"
    const val SUB_TRANSFER = "传输文件"
    const val SUB_CAPTURE = "抓取数据"
    const val SUB_CLUSTER = "仪表皮肤"
    const val SUB_WALLPAPER = "主题壁纸"
    const val SUB_SOUND = "自定义音效"
    const val SUB_CACHE = "更新与缓存"

    /** 返回统一根目录 /storage/emulated/0/binzxy（不可写时自动回退到应用外部目录/binzxy） */
    fun rootDir(context: Context): File {
        val publicRoot = runCatching {
            val dir = File(Environment.getExternalStorageDirectory(), ROOT_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            if (dir.exists() && dir.isDirectory && dir.canWrite()) dir else null
        }.getOrNull()
        if (publicRoot != null) return publicRoot

        val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, ROOT_DIR_NAME)
        runCatching { if (!fallback.exists()) fallback.mkdirs() }
        return fallback
    }

    /** 仅返回期望的公开路径（用于文件浏览器快捷入口） */
    fun publicRootDir(): File = File(Environment.getExternalStorageDirectory(), ROOT_DIR_NAME)

    private fun subDir(context: Context, name: String): File {
        val dir = File(rootDir(context), name)
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir
    }

    /** 手机↔车机传输接收文件目录：binzxy/传输文件 */
    fun transferDir(context: Context): File = subDir(context, SUB_TRANSFER)

    /** 实车抓取数据与扫描报告目录：binzxy/抓取数据 */
    fun captureDir(context: Context): File = subDir(context, SUB_CAPTURE)

    /** QNX 仪表只读扫描与备份目录：binzxy/抓取数据/qnx_backup */
    fun qnxBackupDir(context: Context): File {
        val dir = File(captureDir(context), "qnx_backup")
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir
    }

    /** 导入的自定义仪表盘皮肤目录：binzxy/仪表皮肤 */
    fun clusterDir(context: Context): File = subDir(context, SUB_CLUSTER)

    /** 主题与壁纸槽位目录：binzxy/主题壁纸 */
    fun wallpaperDir(context: Context): File = subDir(context, SUB_WALLPAPER)

    /** 导入的主题壁纸素材库：binzxy/主题壁纸/壁纸库 */
    fun wallpaperLibraryDir(context: Context): File {
        val dir = File(wallpaperDir(context), "壁纸库")
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir
    }

    /** 自定义提示音目录：binzxy/自定义音效 */
    fun soundDir(context: Context): File = subDir(context, SUB_SOUND)

    /** 更新 APK 与临时缓存目录：binzxy/更新与缓存 */
    fun updateCacheDir(context: Context): File = subDir(context, SUB_CACHE)

    /** 发送外部 URI 文件时的临时中转目录：binzxy/更新与缓存/send_tmp */
    fun sendTempDir(context: Context): File {
        val dir = File(updateCacheDir(context), "send_tmp")
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir
    }

    /** 启动时预建全部统一子目录，方便在文件管理器中直接看到分类 */
    fun ensureAllDirs(context: Context) {
        runCatching {
            transferDir(context)
            captureDir(context)
            clusterDir(context)
            wallpaperLibraryDir(context)
            soundDir(context)
            updateCacheDir(context)
        }
    }
}
