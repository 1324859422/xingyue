package com.xingyuel.cockpit.ui

import android.graphics.BitmapFactory
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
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
import androidx.compose.ui.viewinterop.AndroidView
import com.xingyuel.cockpit.wallpaper.EcarxWallpaperBridge
import com.xingyuel.cockpit.wallpaper.MediaScreenController
import com.xingyuel.cockpit.wallpaper.WallpaperStore
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V15.39.0 壁纸与屏保中心
 * - 顶部昼夜一键切换（白天 / 夜晚 / 跟随主题）
 * - 实车原车壁纸直控（dimprotocol IDIMProtocolService + WALLPAPER_SYNC）
 * - 主驾仪表 / 副驾屏 / 中控桌面 / 屏保 四大独立槽位，白天/夜晚各存一套，支持图片与循环静音 MP4 视频
 * - 内置全屏自定义屏保覆盖层，轻点任意位置即退出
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
    onShowScreensaver: (String) -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }

    var dayNightMode by remember { mutableStateOf(WallpaperStore.getDayNightMode(context)) }
    val effectiveNight = remember(dayNightMode, appDarkMode) {
        WallpaperStore.effectiveIsNight(context, appDarkMode)
    }
    var editIsNight by remember { mutableStateOf(effectiveNight) }

    var dimOnline by remember { mutableStateOf(EcarxWallpaperBridge.isServiceOnline()) }
    var dimWallVal by remember { mutableStateOf(EcarxWallpaperBridge.readDimWallpaperValue()) }
    var dimFestVal by remember { mutableStateOf(EcarxWallpaperBridge.readFestivalPaperValue()) }
    var wallSyncOn by remember { mutableStateOf(false) }
    var passengerShowing by remember { mutableStateOf(MediaScreenController.isPassengerShowing()) }

    var pendingSlot by remember { mutableStateOf<String?>(null) }
    var showInAppPickerForSlot by remember { mutableStateOf<String?>(null) }
    var showInAppPickerFilter by remember { mutableStateOf(PickerMediaFilter.IMAGE_AND_VIDEO) }
    var showInAppPickerTitle by remember { mutableStateOf("选择壁纸素材") }
    var showInAppPickerMimes by remember { mutableStateOf(arrayOf("image/*", "video/mp4", "video/*")) }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val slot = pendingSlot ?: return@rememberLauncherForActivityResult
        pendingSlot = null
        if (uri == null) return@rememberLauncherForActivityResult
        WallpaperStore.copyPickedUriToLocal(context, uri, slot)
            .onSuccess {
                tick++
                onToast(if (WallpaperStore.isVideoPath(it)) "已保存动态视频壁纸" else "已保存静态图片壁纸")
            }
            .onFailure { e ->
                onToast("导入失败：${e.message ?: "无法读取文件"}")
            }
    }

    val clusterSlot = if (editIsNight) WallpaperStore.SLOT_CLUSTER_NIGHT else WallpaperStore.SLOT_CLUSTER_DAY
    val passSlot = if (editIsNight) WallpaperStore.SLOT_PASSENGER_NIGHT else WallpaperStore.SLOT_PASSENGER_DAY
    val centerSlot = if (editIsNight) WallpaperStore.SLOT_CENTER_NIGHT else WallpaperStore.SLOT_CENTER_DAY
    val saverSlot = if (editIsNight) WallpaperStore.SLOT_SCREENSAVER_NIGHT else WallpaperStore.SLOT_SCREENSAVER_DAY

    val clusterPath = remember(clusterSlot, tick) { WallpaperStore.getSlotPath(context, clusterSlot) }
    val passPath = remember(passSlot, tick) { WallpaperStore.getSlotPath(context, passSlot) }
    val centerPath = remember(centerSlot, tick) { WallpaperStore.getSlotPath(context, centerSlot) }
    val saverPath = remember(saverSlot, tick) { WallpaperStore.getSlotPath(context, saverSlot) }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. 昼夜壁纸一键切换条
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("壁纸与屏保中心", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "当前生效：${if (effectiveNight) "夜晚壁纸套" else "白天壁纸套"}（点击下方可独立切换）",
                        color = textSecondary,
                        fontSize = 10.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .bubbleClickable {
                            val activeSaver = WallpaperStore.getActiveScreensaverPath(context, appDarkMode)
                            onShowScreensaver(activeSaver)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("立即开启屏保", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    WallpaperStore.MODE_DAY to "☀ 白天壁纸",
                    WallpaperStore.MODE_NIGHT to "🌙 夜晚壁纸",
                    WallpaperStore.MODE_AUTO to "🔄 跟随主题"
                ).forEach { (m, label) ->
                    val sel = dayNightMode == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) accent else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(12.dp))
                            .bubbleClickable {
                                dayNightMode = m
                                WallpaperStore.setDayNightMode(context, m)
                                editIsNight = WallpaperStore.effectiveIsNight(context, appDarkMode)
                                onToast("已切换为：$label")
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (sel) Color.White else textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 编辑槽位切换（方便白天直接提前配夜晚壁纸）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("正在配置：", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                listOf(false to "白天素材槽", true to "夜晚素材槽").forEach { (nightFlag, lbl) ->
                    val sel = editIsNight == nightFlag
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) accentSoft else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable { editIsNight = nightFlag }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(lbl, color = if (sel) accent else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. 自定义图片 / 动态 MP4 视频壁纸（4 大独立槽位）
        WallpaperSlotCard(
            title = "主驾仪表盘背景（图 / MP4 动态视频）",
            subtitle = "投射仪表时铺在最底层循环静音播放，保留原厂车速与导航卡片",
            path = clusterPath,
            accent = accent,
            accentSoft = accentSoft,
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            primaryBtnText = "选图 / 视频",
            onPick = {
                showInAppPickerTitle = "选择主驾仪表背景（图/视频）"
                showInAppPickerFilter = PickerMediaFilter.IMAGE_AND_VIDEO
                showInAppPickerMimes = arrayOf("image/*", "video/mp4", "video/*")
                showInAppPickerForSlot = clusterSlot
            },
            secondaryBtnText = null,
            onSecondary = null,
            onClear = {
                WallpaperStore.clearSlot(context, clusterSlot)
                tick++
                onToast("已恢复主驾仪表默认背景")
            }
        )

        WallpaperSlotCard(
            title = "副驾屏动态壁纸 / 屏保（图 / MP4 视频）",
            subtitle = "通过副驾独立屏幕 ID 全屏展示，轻点副驾屏任意位置即可退出",
            path = passPath,
            accent = accent,
            accentSoft = accentSoft,
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            primaryBtnText = "选图 / 视频",
            onPick = {
                showInAppPickerTitle = "选择副驾屏壁纸（图/视频）"
                showInAppPickerFilter = PickerMediaFilter.IMAGE_AND_VIDEO
                showInAppPickerMimes = arrayOf("image/*", "video/mp4", "video/*")
                showInAppPickerForSlot = passSlot
            },
            secondaryBtnText = if (passengerShowing) "关闭副驾屏" else "投送到副驾",
            onSecondary = {
                if (passengerShowing) {
                    MediaScreenController.dismissPassenger()
                    passengerShowing = false
                    onToast("已关闭副驾壁纸/屏保")
                } else {
                    val activePath = WallpaperStore.getActivePassengerPath(context, appDarkMode)
                    val (_, msg) = MediaScreenController.showPassengerMedia(context, activePath, "Binz 副驾屏保")
                    passengerShowing = MediaScreenController.isPassengerShowing()
                    onToast(msg)
                }
            },
            onClear = {
                WallpaperStore.clearSlot(context, passSlot)
                tick++
                onToast("已清除副驾自定义素材")
            }
        )

        WallpaperSlotCard(
            title = "中控桌面壁纸（静态图）",
            subtitle = "优先走系统 WallpaperManager，若原车桌面不刷新可用下方屏保模式",
            path = centerPath,
            accent = accent,
            accentSoft = accentSoft,
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            primaryBtnText = "选图片",
            onPick = {
                showInAppPickerTitle = "选择中控桌面壁纸（静态图）"
                showInAppPickerFilter = PickerMediaFilter.IMAGE_ONLY
                showInAppPickerMimes = arrayOf("image/*")
                showInAppPickerForSlot = centerSlot
            },
            secondaryBtnText = "设为桌面",
            onSecondary = {
                val p = WallpaperStore.getActiveCenterPath(context, appDarkMode)
                val (_, msg) = WallpaperStore.applyCenterSystemWallpaper(context, p)
                onToast(msg)
            },
            onClear = {
                WallpaperStore.clearSlot(context, centerSlot)
                tick++
                onToast("已清除中控桌面图片")
            }
        )

        WallpaperSlotCard(
            title = "自定义屏保（图 / MP4 视频 / 默认时钟）",
            subtitle = "不选素材时默认极简大字时钟屏保，点任意位置随时退出",
            path = saverPath,
            accent = accent,
            accentSoft = accentSoft,
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            primaryBtnText = "换屏保图/视频",
            onPick = {
                showInAppPickerTitle = "选择自定义屏保（图/视频）"
                showInAppPickerFilter = PickerMediaFilter.IMAGE_AND_VIDEO
                showInAppPickerMimes = arrayOf("image/*", "video/mp4", "video/*")
                showInAppPickerForSlot = saverSlot
            },
            secondaryBtnText = "预览屏保",
            onSecondary = {
                val p = if (saverPath.isNotBlank()) saverPath else WallpaperStore.getActiveScreensaverPath(context, appDarkMode)
                onShowScreensaver(p)
            },
            onClear = {
                WallpaperStore.clearSlot(context, saverSlot)
                tick++
                onToast("已恢复默认时钟屏保")
            }
        )

        // 3. 原车壁纸直控（dimprotocol IDIMProtocolService）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("原车壁纸直控（IDIMProtocolService）", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (dimOnline) "服务在线 · 当前壁纸=${dimWallVal ?: "--"} / 节日=${dimFestVal ?: "--"}"
                        else "未检测到原车服务（非实车环境，请用上方自定义壁纸/屏保）",
                        color = textSecondary,
                        fontSize = 10.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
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
                Text("仪表原车:", color = textSecondary, fontSize = 10.5.sp)
                (0..4).forEach { idx ->
                    val sel = dimWallVal == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) accent else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                val (ok, msg) = EcarxWallpaperBridge.setDimWallpaperValue(idx)
                                if (ok) dimWallVal = idx
                                onToast(msg)
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) { Text("壁纸$idx", color = if (sel) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("节日壁纸:", color = textSecondary, fontSize = 10.5.sp)
                listOf(0 to "关闭", 1 to "节日1", 2 to "节日2", 3 to "节日3").forEach { (idx, lbl) ->
                    val sel = dimFestVal == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) accent else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                val (ok, msg) = EcarxWallpaperBridge.setFestivalPaperValue(idx)
                                if (ok) dimFestVal = idx
                                onToast(msg)
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) { Text(lbl, color = if (sel) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("多屏壁纸联动同步 (0x20210100)", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("原车不支持时可忽略，直接用上方独立槽位", color = textSecondary, fontSize = 9.5.sp)
                }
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
        Spacer(modifier = Modifier.height(8.dp))
    }

    val activeSlot = showInAppPickerForSlot
    if (activeSlot != null) {
        InAppFilePickerOverlay(
            title = showInAppPickerTitle,
            filter = showInAppPickerFilter,
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            accent = accent,
            accentSoft = accentSoft,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            onSelectUri = { uri ->
                showInAppPickerForSlot = null
                WallpaperStore.copyPickedUriToLocal(context, uri, activeSlot)
                    .onSuccess {
                        tick++
                        onToast(if (WallpaperStore.isVideoPath(it)) "已保存动态视频壁纸" else "已保存静态图片壁纸")
                    }
                    .onFailure { e ->
                        onToast("导入失败：${e.message ?: "无法读取文件"}")
                    }
            },
            onFallbackSystemPicker = {
                pendingSlot = activeSlot
                mediaPicker.launch(showInAppPickerMimes)
            },
            onDismiss = { showInAppPickerForSlot = null }
        )
    }
    }
}

@Composable
private fun WallpaperSlotCard(
    title: String,
    subtitle: String,
    path: String,
    accent: Color,
    accentSoft: Color,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    primaryBtnText: String,
    onPick: () -> Unit,
    secondaryBtnText: String?,
    onSecondary: (() -> Unit)?,
    onClear: () -> Unit
) {
    val hasMedia = path.isNotBlank() && File(path).exists()
    val isVid = hasMedia && WallpaperStore.isVideoPath(path)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = textSecondary, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (hasMedia) accentSoft else bgCard)
                    .border(1.dp, if (hasMedia) accent.copy(alpha = 0.5f) else border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    when {
                        isVid -> "MP4 动态"
                        hasMedia -> "已设图片"
                        else -> "默认"
                    },
                    color = if (hasMedia) accent else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (hasMedia && !isVid) {
            val bmp = remember(path) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeFile(path, opts)
                }.getOrNull()
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .bubbleClickable { onPick() },
                contentAlignment = Alignment.Center
            ) {
                Text(primaryBtnText, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
            if (secondaryBtnText != null && onSecondary != null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .bubbleClickable { onSecondary() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(secondaryBtnText, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (hasMedia) {
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .bubbleClickable { onClear() }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("还原", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
            val bmp = remember(mediaPath) { runCatching { BitmapFactory.decodeFile(mediaPath) }.getOrNull() }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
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
