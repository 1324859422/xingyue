package com.xingyuel.cockpit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xingyuel.cockpit.adb.LocalAdbClient
import com.xingyuel.cockpit.wallpaper.EcarxWallpaperBridge
import com.xingyuel.cockpit.wallpaper.MediaScreenController
import com.xingyuel.cockpit.wallpaper.ScreensaverHijackManager
import com.xingyuel.cockpit.wallpaper.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V15.53 壁纸与屏保中心（相册网格版）
 * - 极简顶栏：一键导入（仅存入素材库，不自动应用）/ 立即屏保 / 接管原厂屏保 / 高级设置弹窗
 * - 中央图片/视频缩略图网格：车机横屏 4 列、手机竖屏 2 列，带视频角标与已设目标标签
 * - 点击任意缩略图弹出应用内「设为哪里？」面板（白天/夜晚槽位 + 仪表/副驾/中控/屏保/预览/删除）
 */
@Composable
fun WallpaperCenterScreen(
    appDarkMode: Boolean,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    accent: Color,
    accentSoft: Color,
    textPrimary: Color,
    textSecondary: Color,
    onToast: (String) -> Unit,
    onShowScreensaver: (String) -> Unit,
    onOpenDualWallpaperTransfer: (() -> Unit)? = null,
    externalRefreshTick: Int = 0
) {
    val context = LocalContext.current
    val isCompact = LocalCompactLayout.current
    val coroutineScope = rememberCoroutineScope()

    var tick by remember { mutableIntStateOf(0) }
    var dayNightMode by remember { mutableStateOf(WallpaperStore.getDayNightMode(context)) }
    val effectiveNight = remember(dayNightMode, appDarkMode) {
        WallpaperStore.effectiveIsNight(context, appDarkMode)
    }

    var hijackEnabled by remember { mutableStateOf(ScreensaverHijackManager.isEnabled(context)) }
    var hijackKeywords by remember { mutableStateOf(ScreensaverHijackManager.getKeywordsRaw(context)) }
    var dimOnline by remember { mutableStateOf(EcarxWallpaperBridge.isServiceOnline()) }
    var dimWallVal by remember { mutableStateOf(EcarxWallpaperBridge.readDimWallpaperValue()) }
    var dimFestVal by remember { mutableStateOf(EcarxWallpaperBridge.readFestivalPaperValue()) }
    var wallSyncOn by remember { mutableStateOf(false) }
    var passengerShowing by remember { mutableStateOf(MediaScreenController.isPassengerShowing()) }

    var showImportPicker by remember { mutableStateOf(false) }
    var showAdvancedModal by remember { mutableStateOf(false) }
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var assignIsNight by remember { mutableStateOf(effectiveNight) }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        WallpaperStore.importUriToLibrary(context, uri)
            .onSuccess { f ->
                tick++
                onToast(if (WallpaperStore.isVideoPath(f.absolutePath)) "已导入视频到素材库" else "已导入图片到素材库")
            }
            .onFailure { e ->
                onToast("导入失败：${e.message ?: "无法读取文件"}")
            }
    }

    val libraryFiles = remember(tick, externalRefreshTick) { WallpaperStore.listLibraryMedia(context) }

    // 读取当前各槽位路径，用于缩略图角标
    val clusterDay = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_CLUSTER_DAY) }
    val clusterNight = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_CLUSTER_NIGHT) }
    val passDay = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_PASSENGER_DAY) }
    val passNight = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_PASSENGER_NIGHT) }
    val centerDay = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_CENTER_DAY) }
    val centerNight = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_CENTER_NIGHT) }
    val saverDay = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_SCREENSAVER_DAY) }
    val saverNight = remember(tick) { WallpaperStore.getSlotPath(context, WallpaperStore.SLOT_SCREENSAVER_NIGHT) }

    fun badgesFor(path: String): List<Pair<String, Color>> {
        val out = mutableListOf<Pair<String, Color>>()
        if (path == clusterDay || path == clusterNight) {
            val suffix = if (path == clusterDay && path == clusterNight) "" else if (path == clusterDay) "·昼" else "·夜"
            out.add("仪表$suffix" to Color(0xFF2563EB))
        }
        if (path == passDay || path == passNight) {
            val suffix = if (path == passDay && path == passNight) "" else if (path == passDay) "·昼" else "·夜"
            out.add("副驾$suffix" to Color(0xFF0EA5E9))
        }
        if (path == centerDay || path == centerNight) {
            val suffix = if (path == centerDay && path == centerNight) "" else if (path == centerDay) "·昼" else "·夜"
            out.add("中控$suffix" to Color(0xFF10B981))
        }
        if (path == saverDay || path == saverNight) {
            val suffix = if (path == saverDay && path == saverNight) "" else if (path == saverDay) "·昼" else "·夜"
            out.add("屏保$suffix" to Color(0xFFF59E0B))
        }
        return out
    }

    val openOemScreensaver: () -> Unit = {
        val okDream = runCatching {
            context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        if (!okDream) {
            val okDisp = runCatching {
                context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            onToast(if (okDisp) "已打开系统显示设置（可在里面切换原厂屏保）" else "当前车机未开放原生屏保入口")
        } else {
            onToast("已打开系统原厂屏保设置")
        }
    }

    val cols = if (isCompact) 2 else 4

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(20.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 极简顶栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "壁纸与屏保",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "${libraryFiles.size} 个素材 · ${if (effectiveNight) "夜" else "昼"}",
                            color = textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .bubbleClickable { showImportPicker = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("+ 一键导入", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    if (onOpenDualWallpaperTransfer != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .bubbleClickable { onOpenDualWallpaperTransfer() }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text("双机传壁纸", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                val activeSaver = WallpaperStore.getActiveScreensaverPath(context, appDarkMode)
                                onShowScreensaver(activeSaver)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("立即屏保", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (hijackEnabled) Color(0xFF16A34A).copy(alpha = 0.16f) else bgCard)
                            .border(1.dp, if (hijackEnabled) Color(0xFF16A34A).copy(alpha = 0.6f) else border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                hijackEnabled = !hijackEnabled
                                ScreensaverHijackManager.setEnabled(context, hijackEnabled)
                                onToast(if (hijackEnabled) "已开启接管原厂屏保（需无障碍+悬浮窗）" else "已关闭原厂屏保接管")
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            if (hijackEnabled) "接管中 ●" else "接管屏保",
                            color = if (hijackEnabled) Color(0xFF16A34A) else textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { showAdvancedModal = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("⚙ 高级", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // 中央图库网格
            if (libraryFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgCard.copy(alpha = 0.55f))
                        .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text("素材库还是空的", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "导入图片或 MP4 视频后，点击任意缩略图即可选择设为仪表、副驾、中控或屏保",
                            color = textSecondary,
                            fontSize = 11.5.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                                .bubbleClickable { showImportPicker = true }
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text("+ 一键导入图片 / 视频", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    libraryFiles.chunked(cols).forEach { rowFiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowFiles.forEach { file ->
                                GalleryMediaTile(
                                    file = file,
                                    badges = badgesFor(file.absolutePath),
                                    bgCard = bgCard,
                                    border = border,
                                    accent = accent,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        assignIsNight = effectiveNight
                                        selectedFile = file
                                    }
                                )
                            }
                            repeat(cols - rowFiles.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }

        // 点击缩略图弹出「设为哪里？」应用内遮罩面板
        val targetFile = selectedFile
        if (targetFile != null) {
            val isVid = WallpaperStore.isVideoPath(targetFile.absolutePath)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .noRippleClickable { selectedFile = null },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .widthIn(max = 820.dp)
                        .heightIn(max = if (isCompact) 620.dp else 560.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(22.dp))
                        .noRippleClickable {}
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "设为哪里？",
                                color = textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                targetFile.name + if (isVid) " · 视频" else " · 图片",
                                color = textSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // 白天/夜晚槽位切换
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(false to "白天槽", true to "夜晚槽").forEach { (nightFlag, lbl) ->
                                val sel = assignIsNight == nightFlag
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (sel) accent else bgCard)
                                        .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { assignIsNight = nightFlag }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(lbl, color = if (sel) Color.White else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(bgCard)
                                    .border(1.dp, border, RoundedCornerShape(999.dp))
                                    .bubbleClickable { selectedFile = null }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("关闭", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    val previewBox: @Composable (Modifier) -> Unit = { prevMod ->
                    Box(
                        modifier = prevMod
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                            .border(1.dp, border, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVid) {
                            AndroidView(
                                factory = { ctx ->
                                    FrameLayout(ctx).apply {
                                        val vv = VideoView(ctx).apply {
                                            setVideoPath(targetFile.absolutePath)
                                            setOnPreparedListener { mp ->
                                                mp.isLooping = true
                                                mp.setVolume(0f, 0f)
                                                start()
                                            }
                                            setOnErrorListener { _, _, _ -> true }
                                        }
                                        addView(
                                            vv,
                                            FrameLayout.LayoutParams(
                                                FrameLayout.LayoutParams.MATCH_PARENT,
                                                FrameLayout.LayoutParams.MATCH_PARENT,
                                                Gravity.CENTER
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = targetFile.absolutePath) {
                                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching {
                                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                                        BitmapFactory.decodeFile(targetFile.absolutePath, opts)
                                    }.getOrNull()
                                }
                            }
                            val previewBmp = bmp
                            if (previewBmp != null) {
                                Image(
                                    bitmap = previewBmp.asImageBitmap(),
                                    contentDescription = targetFile.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    }

                    val buttonsBlock: @Composable (Modifier) -> Unit = { btnMod ->
                    Column(modifier = btnMod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 目标按钮行 1
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val clusterSlot = if (assignIsNight) WallpaperStore.SLOT_CLUSTER_NIGHT else WallpaperStore.SLOT_CLUSTER_DAY
                        val passSlot = if (assignIsNight) WallpaperStore.SLOT_PASSENGER_NIGHT else WallpaperStore.SLOT_PASSENGER_DAY
                        ActionAssignBtn("设为仪表背景", accent, Color.White, Modifier.weight(1f)) {
                            WallpaperStore.assignLibraryFileToSlot(context, targetFile, clusterSlot)
                                .onSuccess {
                                    tick++
                                    onToast("已设为${if (assignIsNight) "夜晚" else "白天"}主驾仪表背景")
                                    selectedFile = null
                                }
                                .onFailure { onToast("设置失败：${it.message}") }
                        }
                        ActionAssignBtn("设为副驾屏", Color(0xFF0EA5E9), Color.White, Modifier.weight(1f)) {
                            WallpaperStore.assignLibraryFileToSlot(context, targetFile, passSlot)
                                .onSuccess {
                                    tick++
                                    val (_, msg) = MediaScreenController.showPassengerMedia(context, targetFile.absolutePath, "Binz 副驾屏保")
                                    passengerShowing = MediaScreenController.isPassengerShowing()
                                    onToast("已设副驾${if (assignIsNight) "夜晚" else "白天"}壁纸 · $msg")
                                    selectedFile = null
                                }
                                .onFailure { onToast("设置失败：${it.message}") }
                        }
                    }

                    // 目标按钮行 2
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val centerSlot = if (assignIsNight) WallpaperStore.SLOT_CENTER_NIGHT else WallpaperStore.SLOT_CENTER_DAY
                        val saverSlot = if (assignIsNight) WallpaperStore.SLOT_SCREENSAVER_NIGHT else WallpaperStore.SLOT_SCREENSAVER_DAY
                        ActionAssignBtn(
                            if (isVid) "设为中控(仅图)" else "设为中控桌面",
                            if (isVid) bgCard else Color(0xFF10B981),
                            if (isVid) textSecondary else Color.White,
                            Modifier.weight(1f)
                        ) {
                            if (isVid) {
                                onToast("原生中控桌面仅支持静态图片，请设为仪表/副驾/屏保")
                            } else {
                                WallpaperStore.assignLibraryFileToSlot(context, targetFile, centerSlot)
                                val (_, msg) = WallpaperStore.applyCenterSystemWallpaper(context, targetFile.absolutePath)
                                tick++
                                onToast(msg)
                                selectedFile = null
                            }
                        }
                        ActionAssignBtn("设为原厂屏保", Color(0xFFF59E0B), Color.White, Modifier.weight(1f)) {
                            WallpaperStore.assignLibraryFileToSlot(context, targetFile, saverSlot)
                                .onSuccess {
                                    tick++
                                    onToast("已设为${if (assignIsNight) "夜晚" else "白天"}屏保素材")
                                    selectedFile = null
                                }
                                .onFailure { onToast("设置失败：${it.message}") }
                        }
                    }

                    // 辅助行：预览全屏 / 删除素材
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(10.dp))
                                .bubbleClickable {
                                    val p = targetFile.absolutePath
                                    selectedFile = null
                                    onShowScreensaver(p)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("预览全屏", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x1FEE4444))
                                .border(1.dp, Color(0x66EF4444), RoundedCornerShape(10.dp))
                                .bubbleClickable {
                                    WallpaperStore.deleteLibraryFile(context, targetFile)
                                    tick++
                                    selectedFile = null
                                    onToast("已删除素材")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("删除素材", color = Color(0xFFEF4444), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    }
                    }

                    if (isCompact) {
                        previewBox(Modifier.fillMaxWidth().height(180.dp))
                        buttonsBlock(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            previewBox(Modifier.weight(1.05f).height(220.dp))
                            buttonsBlock(Modifier.weight(1.0f))
                        }
                    }
                }
            }
        }

        // 高级设置弹窗（折叠原车壁纸直控、ADB 屏保替换、探测命令、昼夜策略）
        if (showAdvancedModal) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .noRippleClickable { showAdvancedModal = false },
                contentAlignment = Alignment.Center
            ) {
                val advModalH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 44).coerceIn(300, if (isCompact) 500 else 520).dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .widthIn(max = 680.dp)
                        .height(advModalH)
                        .clip(RoundedCornerShape(22.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(22.dp))
                        .noRippleClickable {}
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("壁纸与屏保高级设置", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable { showAdvancedModal = false }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("关闭", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 昼夜生效策略
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("昼夜壁纸切换策略", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    WallpaperStore.MODE_DAY to "☀ 白天",
                                    WallpaperStore.MODE_NIGHT to "🌙 夜晚",
                                    WallpaperStore.MODE_AUTO to "🔄 跟随主题"
                                ).forEach { (m, label) ->
                                    val sel = dayNightMode == m
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) accent else bgPanel)
                                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(10.dp))
                                            .bubbleClickable {
                                                dayNightMode = m
                                                WallpaperStore.setDayNightMode(context, m)
                                                onToast("已切换为：$label")
                                            }
                                            .padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, color = if (sel) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bgPanel)
                                        .border(1.dp, border, RoundedCornerShape(10.dp))
                                        .bubbleClickable { openOemScreensaver() }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("打开原厂屏保设置", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                if (passengerShowing) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0x1FEE4444))
                                            .border(1.dp, Color(0x66EF4444), RoundedCornerShape(10.dp))
                                            .bubbleClickable {
                                                MediaScreenController.dismissPassenger()
                                                passengerShowing = false
                                                onToast("已关闭副驾屏保")
                                            }
                                            .padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("关闭副驾屏投送", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // 接管原厂屏保关键词 & ADB DreamService
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("原厂屏保接管关键词 & ADB", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgPanel)
                                    .border(1.dp, border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                BasicTextField(
                                    value = hijackKeywords,
                                    onValueChange = {
                                        hijackKeywords = it
                                        ScreensaverHijackManager.setKeywordsRaw(context, it)
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                    cursorBrush = SolidColor(accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent)
                                        .bubbleClickable {
                                            coroutineScope.launch {
                                                val res = runCatching {
                                                    LocalAdbClient(context).execShell(ScreensaverHijackManager.ADB_SET_DREAM_CMD)
                                                }.getOrNull()
                                                if (res != null && res.ok) {
                                                    onToast("已通过 ADB 将系统屏保替换为 Binz 自定义屏保")
                                                } else {
                                                    onToast("ADB 未连接，可先开启「接管屏保」或去 ADB 终端执行")
                                                }
                                            }
                                        }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("ADB 设为系统屏保", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bgPanel)
                                        .border(1.dp, border, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("detect_oem_saver", ScreensaverHijackManager.ADB_DETECT_OEM_CMD))
                                            onToast("已复制探测命令")
                                        }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("复制探测命令", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // 原车壁纸直控（IDIMProtocolService）
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("原车壁纸直控（IDIMProtocolService）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (dimOnline) "在线 · 壁纸=${dimWallVal ?: "--"} / 节日=${dimFestVal ?: "--"}"
                                        else "未检测到原车服务（非实车环境）",
                                        color = textSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bgPanel)
                                        .border(1.dp, border, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            dimOnline = EcarxWallpaperBridge.isServiceOnline()
                                            dimWallVal = EcarxWallpaperBridge.readDimWallpaperValue()
                                            dimFestVal = EcarxWallpaperBridge.readFestivalPaperValue()
                                            onToast(if (dimOnline) "已刷新原车壁纸状态" else "当前未检测到 dimprotocol 服务")
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("读取", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("仪表原车:", color = textSecondary, fontSize = 10.sp)
                                (0..4).forEach { idx ->
                                    val sel = dimWallVal == idx
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) accent else bgPanel)
                                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                val (ok, msg) = EcarxWallpaperBridge.setDimWallpaperValue(idx)
                                                if (ok) dimWallVal = idx
                                                onToast(msg)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("壁纸$idx", color = if (sel) Color.White else textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("节日壁纸:", color = textSecondary, fontSize = 10.sp)
                                listOf(0 to "关闭", 1 to "节日1", 2 to "节日2", 3 to "节日3").forEach { (idx, lbl) ->
                                    val sel = dimFestVal == idx
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) accent else bgPanel)
                                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                val (ok, msg) = EcarxWallpaperBridge.setFestivalPaperValue(idx)
                                                if (ok) dimFestVal = idx
                                                onToast(msg)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(lbl, color = if (sel) Color.White else textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("多屏壁纸联动同步 (0x20210100)", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Switch(
                                    checked = wallSyncOn,
                                    onCheckedChange = {
                                        wallSyncOn = it
                                        val (_, msg) = EcarxWallpaperBridge.setWallpaperSync(context, it)
                                        onToast(msg)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 一键导入文件选择器（仅导入素材库，不自动应用）
        if (showImportPicker) {
            InAppFilePickerOverlay(
                title = "一键导入图片或视频到素材库",
                filter = PickerMediaFilter.IMAGE_AND_VIDEO,
                bgPanel = bgPanel,
                bgCard = bgCard,
                border = border,
                accent = accent,
                accentSoft = accentSoft,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onSelectUri = { uri ->
                    showImportPicker = false
                    WallpaperStore.importUriToLibrary(context, uri)
                        .onSuccess { f ->
                            tick++
                            onToast(if (WallpaperStore.isVideoPath(f.absolutePath)) "已导入视频到素材库" else "已导入图片到素材库")
                        }
                        .onFailure { e ->
                            onToast("导入失败：${e.message ?: "无法读取文件"}")
                        }
                },
                onFallbackSystemPicker = {
                    mediaPicker.launch(arrayOf("image/*", "video/mp4", "video/*"))
                },
                onDismiss = { showImportPicker = false }
            )
        }
    }
}

@Composable
private fun ActionAssignBtn(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .bubbleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun GalleryMediaTile(
    file: File,
    badges: List<Pair<String, Color>>,
    bgCard: Color,
    border: Color,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isVid = WallpaperStore.isVideoPath(file.absolutePath)
    var thumb by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.absolutePath) {
        thumb = withContext(Dispatchers.IO) {
            runCatching {
                if (isVid) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(file.absolutePath)
                        mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally {
                        mmr.release()
                    }
                } else {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, if (badges.isNotEmpty()) accent.copy(alpha = 0.65f) else border, RoundedCornerShape(14.dp))
            .bubbleClickable { onClick() }
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (isVid) "▶ MP4" else "图片",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 视频角标
        if (isVid) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text("▶ 视频", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 底部已应用标签条
        if (badges.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                badges.take(3).forEach { (lbl, col) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(col.copy(alpha = 0.90f))
                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                    ) {
                        Text(lbl, color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** 全屏自定义屏保覆盖层（支持图片 / 循环静音 MP4 视频 / 默认时钟，轻点任意位置退出） */
@Composable
fun CustomScreensaverOverlay(
    mediaPath: String,
    onDismiss: () -> Unit
) {
    val hasMedia = mediaPath.isNotBlank() && File(mediaPath).exists()
    val isVid = hasMedia && WallpaperStore.isVideoPath(mediaPath)
    var nowText by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var dateText by remember { mutableStateOf(SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA).format(Date())) }

    LaunchedEffect(Unit) {
        while (true) {
            val d = Date()
            nowText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(d)
            dateText = SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA).format(d)
            delay(15_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        if (isVid) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        val vv = VideoView(ctx).apply {
                            setVideoPath(mediaPath)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                mp.setVolume(0f, 0f)
                                start()
                            }
                            setOnErrorListener { _, _, _ -> true }
                        }
                        addView(
                            vv,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                Gravity.CENTER
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (hasMedia) {
            val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = mediaPath) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { BitmapFactory.decodeFile(mediaPath) }.getOrNull()
                }
            }
            val saverBmp = bmp
            if (saverBmp != null) {
                Image(
                    bitmap = saverBmp.asImageBitmap(),
                    contentDescription = "屏保",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nowText, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold)
                Text(dateText, color = Color.White.copy(alpha = 0.72f), fontSize = 15.sp)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text("轻点屏幕任意位置退出屏保", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        }
    }
}
