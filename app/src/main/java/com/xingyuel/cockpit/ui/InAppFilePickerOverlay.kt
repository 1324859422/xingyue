package com.xingyuel.cockpit.ui

import android.content.ContentUris
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class PickerMediaFilter {
    IMAGE_ONLY,
    IMAGE_AND_VIDEO,
    ALL_FILES
}

private data class RecentMediaEntry(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val modifiedSec: Long
)

/**
 * V15.66 内置文件与相册浏览器
 * - 一键切换：最近媒体 / Binz传输 / 下载 / 图片 / 相册 / 视频 / 根目录
 * - 支持逐级浏览文件夹、图片缩略图预览、文件类型识别、← 上一级、右上角 ✕ 随时关闭返回
 * - 右上角与空目录均提供「系统选文件」兜底（直调小米/系统文件管理与相册，免一层层翻目录）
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

    // 从系统设置页开启「所有文件访问」返回后自动刷新，无需手动点刷新
    LaunchedEffect(needsAllFilesGrant) {
        if (needsAllFilesGrant) {
            while (true) {
                delay(1200L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                    permRefreshTick++
                    break
                }
            }
        }
    }

    val rootDir = remember { Environment.getExternalStorageDirectory() }
    val binzRootDir = remember(pickerCtx, permRefreshTick) {
        com.xingyuel.cockpit.storage.BinzStorage.ensureAllDirs(pickerCtx)
        com.xingyuel.cockpit.storage.BinzStorage.rootDir(pickerCtx)
    }
    val quickDirs = remember(rootDir, binzRootDir) {
        listOf(
            "binzxy" to binzRootDir,
            "传输文件" to com.xingyuel.cockpit.storage.BinzStorage.transferDir(pickerCtx),
            "下载" to File(rootDir, Environment.DIRECTORY_DOWNLOADS),
            "图片" to File(rootDir, Environment.DIRECTORY_PICTURES),
            "相册" to File(rootDir, Environment.DIRECTORY_DCIM),
            "视频" to File(rootDir, Environment.DIRECTORY_MOVIES),
            "根目录" to rootDir
        )
    }

    var showRecentMedia by remember { mutableStateOf(false) }

    var currentDir by remember {
        mutableStateOf(
            binzRootDir.takeIf { it.exists() && it.isDirectory }
                ?: File(rootDir, Environment.DIRECTORY_DOWNLOADS).takeIf { it.exists() }
                ?: rootDir
        )
    }

    var recentMediaEntries by remember { mutableStateOf<List<RecentMediaEntry>>(emptyList()) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }

    LaunchedEffect(showRecentMedia, currentDir, filter, permRefreshTick) {
        isScanning = true
        if (showRecentMedia) {
            val loaded = withContext(Dispatchers.IO) {
                val list = mutableListOf<RecentMediaEntry>()
                val cr = pickerCtx.contentResolver
                fun queryMedia(contentUri: Uri, isVideo: Boolean) {
                    runCatching {
                        val projection = arrayOf(
                            MediaStore.MediaColumns._ID,
                            MediaStore.MediaColumns.DISPLAY_NAME,
                            MediaStore.MediaColumns.SIZE,
                            MediaStore.MediaColumns.DATE_MODIFIED
                        )
                        cr.query(
                            contentUri,
                            projection,
                            null,
                            null,
                            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                        )?.use { c ->
                            val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                            val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                            val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                            val modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                            var count = 0
                            while (c.moveToNext() && count < 80) {
                                val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                                val name = if (nameIdx >= 0) c.getString(nameIdx) ?: "media_$id" else "media_$id"
                                val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                                val mod = if (modIdx >= 0) c.getLong(modIdx) else 0L
                                val itemUri = ContentUris.withAppendedId(contentUri, id)
                                list.add(RecentMediaEntry(itemUri, name, size, isVideo, mod))
                                count++
                            }
                        }
                    }
                }
                queryMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
                if (filter != PickerMediaFilter.IMAGE_ONLY) {
                    queryMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                }
                list.sortedByDescending { it.modifiedSec }.take(100)
            }
            recentMediaEntries = loaded
        } else {
            val loaded = withContext(Dispatchers.IO) {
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
            entries = loaded
        }
        isScanning = false
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    fun fileTypeMeta(name: String): Pair<String, String> {
        val lower = name.lowercase(Locale.US)
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") -> "图" to "静态图片"
            lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".mov") -> "视频" to "动态视频"
            lower.endsWith(".apk") -> "APK" to "安装包"
            lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") -> "ZIP" to "压缩包"
            lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".json") || lower.endsWith(".pdf") -> "文档" to "文档/日志"
            lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".flac") -> "音频" to "音频文件"
            else -> "文件" to "普通文件"
        }
    }

    var pickerDismissing by remember { mutableStateOf(false) }
    val safeDismiss: () -> Unit = {
        if (!pickerDismissing) {
            pickerDismissing = true
            onDismiss()
        }
    }

    val _pickerCfg = androidx.compose.ui.platform.LocalConfiguration.current
    val isWideCockpit = _pickerCfg.screenWidthDp >= 1200
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    val innerDensity = remember(baseDensity, isWideCockpit) {
        if (isWideCockpit) {
            androidx.compose.ui.unit.Density(
                density = baseDensity.density * 1.28f,
                fontScale = baseDensity.fontScale * 1.05f
            )
        } else baseDensity
    }
    Dialog(
        onDismissRequest = safeDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .noRippleClickable {},
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides innerDensity
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isWideCockpit) 0.92f else 0.94f)
                .widthIn(max = if (isWideCockpit) 1560.dp else 820.dp)
                .fillMaxHeight(if (isWideCockpit) 0.90f else if (LocalCompactLayout.current) 0.84f else 0.88f)
                .clip(RoundedCornerShape(22.dp))
                .background(bgPanel)
                .border(1.2.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(if (isWideCockpit) 18.dp else 14.dp),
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
                    Text(
                        if (showRecentMedia) "最近照片与视频（按时间倒序）" else currentDir.absolutePath,
                        color = textSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onFallbackSystemPicker != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentSoft)
                                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    onDismiss()
                                    onFallbackSystemPicker()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) { Text("系统选文件", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .bubbleClickable { safeDismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("✕ 返回", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // 2. 常用目录快捷条 + 最近媒体 + 上一级按钮
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val parent = currentDir.parentFile
                if (!showRecentMedia && parent != null && parent.canRead() && currentDir.absolutePath != rootDir.absolutePath) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .bubbleClickable { currentDir = parent }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text("← 上一级", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (showRecentMedia) accent else bgCard)
                        .border(1.dp, if (showRecentMedia) accent else border, RoundedCornerShape(999.dp))
                        .bubbleClickable { showRecentMedia = true }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) { Text("最近媒体", color = if (showRecentMedia) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                quickDirs.forEach { (label, dir) ->
                    val active = !showRecentMedia && currentDir.absolutePath == dir.absolutePath
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else bgCard)
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                showRecentMedia = false
                                if (dir.exists()) currentDir = dir
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) { Text(label, color = if (active) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            if (needsAllFilesGrant && !showRecentMedia) {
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
                        "Android 11+ 需要「所有文件访问」权限才能浏览全部目录，或直接点「最近媒体 / 系统选文件」",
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
                if (isScanning) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("正在读取文件列表…", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (showRecentMedia) {
                    if (recentMediaEntries.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("暂未读取到最近照片或视频", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    if (onFallbackSystemPicker != null) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(accent)
                                                .bubbleClickable {
                                                    onDismiss()
                                                    onFallbackSystemPicker()
                                                }
                                                .padding(horizontal = 16.dp, vertical = 7.dp)
                                        ) { Text("打开系统文件管理选择", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                        }
                    } else {
                        items(recentMediaEntries, key = { it.uri.toString() }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgPanel)
                                    .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                    .bubbleClickable { onSelectUri(item.uri) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(if (item.isVideo) bgCard else accentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (item.isVideo) "视频" else "图", color = if (item.isVideo) textPrimary else accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${if (item.isVideo) "动态视频" else "静态图片"} · ${formatSize(item.sizeBytes)}",
                                        color = textSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                Text("选用", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(end = 4.dp))
                            }
                        }
                    }
                } else if (entries.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (filter == PickerMediaFilter.ALL_FILES) "这个目录里暂时没有可选文件" else "这个目录里暂时没有可选的图片/视频",
                                    color = textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text("可点上方「最近媒体 / 下载 / 相册」，或直接用系统文件管理选择", color = textSecondary.copy(alpha = 0.75f), fontSize = 10.sp)
                                if (onFallbackSystemPicker != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accent)
                                            .bubbleClickable {
                                                onDismiss()
                                                onFallbackSystemPicker()
                                            }
                                            .padding(horizontal = 16.dp, vertical = 7.dp)
                                    ) { Text("打开系统文件管理选择", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                } else {
                    items(entries, key = { it.absolutePath }) { f ->
                        val isDir = f.isDirectory
                        val lower = f.name.lowercase(Locale.US)
                        val isImg = !isDir && (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp"))
                        val (badgeText, typeLabel) = if (isDir) "目录" to "点击进入文件夹" else fileTypeMeta(f.name)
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
                            if (isImg) {
                                val thumb by produceState<Bitmap?>(initialValue = null, key1 = f.absolutePath) {
                                    value = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                                            BitmapFactory.decodeFile(f.absolutePath, opts)
                                        }.getOrNull()
                                    }
                                }
                                val thumbBmp = thumb
                                if (thumbBmp != null) {
                                    Image(
                                        bitmap = thumbBmp.asImageBitmap(),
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
                                    Text(badgeText, color = if (isDir) accent else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (isDir) typeLabel else "$typeLabel · ${formatSize(f.length())}",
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
    }
}
