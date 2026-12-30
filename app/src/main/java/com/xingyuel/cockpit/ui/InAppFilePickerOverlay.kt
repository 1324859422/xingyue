package com.xingyuel.cockpit.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale

enum class PickerMediaFilter {
    IMAGE_ONLY,
    IMAGE_AND_VIDEO,
    ALL_FILES
}

/**
 * V15.41.0 内置文件与相册浏览器（替代车机上丑陋难返回的 Android 9 系统 DocumentsUI）
 * - 一键切换：相册(DCIM) / 图片(Pictures) / 下载(Download) / 视频(Movies) / 根目录
 * - 支持逐级浏览文件夹、图片缩略图预览、文件大小显示、← 上一级、右上角 ✕ 随时关闭返回
 * - 右上角保留「系统选择」兜底（供读取 U 盘等外部路径）
 */
@Composable
fun InAppFilePickerOverlay(
    title: String,
    filter: PickerMediaFilter = PickerMediaFilter.IMAGE_AND_VIDEO,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    accent: Color,
    accentSoft: Color,
    textPrimary: Color,
    textSecondary: Color,
    onSelectUri: (Uri) -> Unit,
    onFallbackSystemPicker: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val pickerCtx = LocalContext.current
    var permRefreshTick by remember { mutableIntStateOf(0) }
    val needsAllFilesGrant = remember(permRefreshTick) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()
    }
    val rootDir = remember { Environment.getExternalStorageDirectory() }
    val quickDirs = remember(rootDir) {
        listOf(
            "下载" to File(rootDir, Environment.DIRECTORY_DOWNLOADS),
            "图片" to File(rootDir, Environment.DIRECTORY_PICTURES),
            "相册" to File(rootDir, Environment.DIRECTORY_DCIM),
            "视频" to File(rootDir, Environment.DIRECTORY_MOVIES),
            "根目录" to rootDir
        )
    }

    var currentDir by remember {
        mutableStateOf(
            quickDirs.firstOrNull { (_, d) -> d.exists() && d.isDirectory && !d.listFiles().isNullOrEmpty() }?.second
                ?: File(rootDir, Environment.DIRECTORY_DOWNLOADS).takeIf { it.exists() }
                ?: rootDir
        )
    }

    val entries = remember(currentDir, filter, permRefreshTick) {
        val raw = runCatching { currentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        val dirs = raw.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase(Locale.US) }
        val files = raw.filter { f ->
            if (!f.isFile || f.name.startsWith(".")) return@filter false
            val lower = f.name.lowercase(Locale.US)
            val isImg = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
            val isVid = lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".mov")
            when (filter) {
                PickerMediaFilter.IMAGE_ONLY -> isImg
                PickerMediaFilter.IMAGE_AND_VIDEO -> isImg || isVid
                PickerMediaFilter.ALL_FILES -> true
            }
        }.sortedByDescending { it.lastModified() }
        dirs + files
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(enabled = true) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.78f)
                .fillMaxHeight(if (LocalCompactLayout.current) 0.84f else 0.88f)
                .clip(RoundedCornerShape(22.dp))
                .background(bgPanel)
                .border(1.2.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. 顶部标题栏 + 系统兜底 + 返回关闭
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(currentDir.absolutePath, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onFallbackSystemPicker != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    onDismiss()
                                    onFallbackSystemPicker()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) { Text("系统选文件", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) { Text("✕ 返回", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // 2. 常用目录快捷条 + 上一级按钮
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val parent = currentDir.parentFile
                if (parent != null && parent.canRead() && currentDir.absolutePath != rootDir.absolutePath) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .bubbleClickable { currentDir = parent }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text("← 上一级", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
                quickDirs.forEach { (label, dir) ->
                    val active = currentDir.absolutePath == dir.absolutePath
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else bgCard)
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable { if (dir.exists()) currentDir = dir }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) { Text(label, color = if (active) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            if (needsAllFilesGrant) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Android 11+ 需要「所有文件访问」权限才能浏览手机里的图片、视频与文件",
                        color = textPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                                .bubbleClickable {
                                    runCatching {
                                        val i = Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${pickerCtx.packageName}")
                                        )
                                        pickerCtx.startActivity(i)
                                    }.onFailure {
                                        runCatching {
                                            pickerCtx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("去授权", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable { permRefreshTick++ }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) { Text("刷新", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            // 3. 文件与文件夹列表
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard.copy(alpha = 0.6f))
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (entries.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("这个目录里暂时没有可选的图片/视频", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("可切换上方「下载 / 图片 / 相册 / 视频」，或点右上角「系统选文件」", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                            }
                        }
                    }
                } else {
                    items(entries, key = { it.absolutePath }) { f ->
                        val isDir = f.isDirectory
                        val lower = f.name.lowercase(Locale.US)
                        val isVid = !isDir && (lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".mov"))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgPanel)
                                .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .bubbleClickable {
                                    if (isDir) {
                                        currentDir = f
                                    } else {
                                        onSelectUri(Uri.fromFile(f))
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isDir && !isVid) {
                                val thumb = remember(f.absolutePath) {
                                    runCatching {
                                        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                                        BitmapFactory.decodeFile(f.absolutePath, opts)
                                    }.getOrNull()
                                }
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = f.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(accentSoft),
                                        contentAlignment = Alignment.Center
                                    ) { Text("图", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                }
                            } else {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(if (isDir) accentSoft else bgCard),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (isDir) "目录" else "MP4", color = if (isDir) accent else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (isDir) "点击进入文件夹" else "${if (isVid) "动态视频" else "静态图片"} · ${formatSize(f.length())}",
                                    color = textSecondary,
                                    fontSize = 10.sp
                                )
                            }
                            Text(
                                if (isDir) "›" else "选用",
                                color = accent,
                                fontSize = if (isDir) 18.sp else 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
