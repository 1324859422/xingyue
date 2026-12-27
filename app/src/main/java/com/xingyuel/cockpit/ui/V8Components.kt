package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingyuel.cockpit.bridge.ApiCallTracker
import com.xingyuel.cockpit.bridge.MediaNowPlaying
import com.xingyuel.cockpit.car.CarProfileState
import com.xingyuel.cockpit.car.VehicleSnapshot

/**
 * 顶栏一键切换 5 套整车 UI 设计风格（保留全部功能，仅切换视觉风格）
 */
@Composable
fun UiStylePickerButton(
    currentStyle: CockpitUiStyle,
    palette: CockpitPalette,
    onSelectStyle: (CockpitUiStyle) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.accentSoft)
                .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(currentStyle.swatchColors))
            )
            Text(
                text = "${currentStyle.label} ▾",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 1
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(palette.bgPanel)
                .width(210.dp)
        ) {
            CockpitUiStyle.entries.forEach { style ->
                val selected = style == currentStyle
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Brush.linearGradient(style.swatchColors))
                                    .border(1.dp, palette.border, RoundedCornerShape(7.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = style.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = style.subtitle,
                                    fontSize = 10.sp,
                                    color = palette.textSecondary
                                )
                            }
                            if (selected) {
                                Text(
                                    text = "✓",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.accent
                                )
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectStyle(style)
                    }
                )
            }
        }
    }
}

/**
 * 顶栏一键打开「接口状态中心」：
 * 8 大接口通道 + 点开每行展开一大列底层 API 与中文功能小字 + 实时「已调用 / 未调用」状态点
 */
@Composable
fun InterfaceStatusCenterDialog(
    palette: CockpitPalette,
    channelActiveMap: Map<String, Boolean>,
    channelStatusTextMap: Map<String, String>,
    onChannelAction: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var expandedId by remember { mutableStateOf<String?>("ecarx") }
    var refreshTick by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.modalBg)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "接口状态中心（点任意一项展开底层 API）",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.modalTextPrimary
                    )
                    Text(
                        text = "绿点 = 已调用/已就绪 · 灰点 = 暂未调用 · 右侧可一键连接或授权",
                        fontSize = 11.sp,
                        color = palette.modalTextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.modalItemBg)
                            .clickable { refreshTick++ }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("刷新状态", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.modalTextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.danger)
                            .clickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("关闭 ✕", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            // 触发重绘以同步最新 ApiCallTracker 状态
            val currentTick = refreshTick
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ApiCallTracker.channels.forEach { channel ->
                    val isActive = channelActiveMap[channel.id] == true
                    val badgeText = channelStatusTextMap[channel.id] ?: if (isActive) "已就绪" else "未连接"
                    val isExpanded = expandedId == channel.id
                    val calledCount = channel.apis.count { currentTick >= 0 && ApiCallTracker.isCalled(it.id) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.modalItemBg)
                            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandedId = if (isExpanded) null else channel.id }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (isActive) palette.green else Color(0xFF9CA3AF))
                                )
                                Column {
                                    Text(
                                        text = channel.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.modalTextPrimary
                                    )
                                    Text(
                                        text = "$badgeText · 已调用 $calledCount/${channel.apis.size} 项",
                                        fontSize = 11.sp,
                                        color = palette.modalTextSecondary
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isActive) palette.greenSoft else palette.accentSoft)
                                        .clickable {
                                            onChannelAction(channel.id)
                                            refreshTick++
                                        }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = channel.actionLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) palette.green else palette.accent
                                    )
                                }
                                Text(
                                    text = if (isExpanded) "▴" else "▾",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.modalTextSecondary
                                )
                            }
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = if (palette.isDark || palette.style == CockpitUiStyle.AURORA) 0.16f else 0.03f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                channel.apis.forEach { api ->
                                    val called = ApiCallTracker.isCalled(api.id)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                            Text(
                                                text = api.code,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = if (palette.style == CockpitUiStyle.AURORA) Color(0xFFFEF08A) else palette.accent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = api.desc,
                                                fontSize = 11.sp,
                                                color = palette.modalTextSecondary
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (called) palette.greenSoft else palette.bgCard.copy(alpha = 0.5f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (called) palette.green else Color(0xFF9CA3AF))
                                            )
                                            Text(
                                                text = if (called) "已调用" else "未调用",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (called) palette.green else palette.modalTextSecondary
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
    }
}

/**
 * 苹果控制中心风媒体播放大卡：
 * - 左上蓝色下拉菜单选择/启动音乐 App（网易云/QQ/酷狗/汽水/酷我/蓝牙）
 * - 中间歌名 + 实时双行滚动歌词
 * - 底部 上一首 / 播放暂停 / 下一首
 * - 最右侧竖向音量控制柱（顶部点 + / 中间上下滑动调音量 / 底部点 −）
 */
@Composable
fun RedesignedMediaCard(
    palette: CockpitPalette,
    nowPlaying: MediaNowPlaying,
    isPlaying: Boolean,
    volumePercent: Int,
    selectedSource: String,
    musicApps: List<Pair<String, String>>,
    onSelectSource: (name: String, pkg: String) -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolumeStep: (deltaPercent: Int) -> Unit,
    onVolumeSet: (targetPercent: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var sourceMenuOpen by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableIntStateOf(120) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(palette.cardCornerDp.dp))
            .background(palette.mediaCardBrush)
            .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左侧主体：蓝色下拉菜单 + 歌词区 + 播放控制
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF007AFF))
                            .clickable { sourceMenuOpen = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$selectedSource ▾",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }

                    DropdownMenu(
                        expanded = sourceMenuOpen,
                        onDismissRequest = { sourceMenuOpen = false },
                        modifier = Modifier.background(palette.bgPanel)
                    ) {
                        musicApps.forEach { (appLabel, pkg) ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = appLabel,
                                            fontSize = 13.sp,
                                            fontWeight = if (appLabel == selectedSource) FontWeight.Bold else FontWeight.Normal,
                                            color = palette.textPrimary
                                        )
                                        if (appLabel == selectedSource) {
                                            Text("✓", color = palette.accent, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                },
                                onClick = {
                                    sourceMenuOpen = false
                                    onSelectSource(appLabel, pkg)
                                }
                            )
                        }
                    }
                }

                Text(
                    text = if (nowPlaying.fromNotification) "歌词实时同步中" else if (isPlaying) "播放中" else "已暂停",
                    fontSize = 11.sp,
                    color = palette.mediaTextSecondary
                )
            }

            // 中间歌词滚动展示区
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.mediaBtnBg.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = nowPlaying.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.mediaTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nowPlaying.lyricCurrent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.mediaLyricActive,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nowPlaying.lyricNext,
                    fontSize = 11.sp,
                    color = palette.mediaTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 底部三个媒体按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.mediaBtnBg)
                        .clickable { onPrev() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("上一首", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.mediaTextPrimary)
                }
                Box(
                    modifier = Modifier
                        .weight(1.25f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.mediaPrimaryBtnBg)
                        .clickable { onPlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isPlaying) "暂停" else "播放",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.mediaPrimaryBtnText
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.mediaBtnBg)
                        .clickable { onNext() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("下一首", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.mediaTextPrimary)
                }
            }
        }

        // 右侧竖向苹果控制中心音量柱（顶部 + / 中间上下滑动 / 底部 −）
        Column(
            modifier = Modifier
                .width(46.dp)
                .height(166.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.mediaBtnBg.copy(alpha = 0.72f))
                .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.mediaBtnBg)
                    .clickable { onVolumeStep(+7) },
                contentAlignment = Alignment.Center
            ) {
                Text("+", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.mediaTextPrimary)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.Black.copy(alpha = 0.14f))
                    .onSizeChanged { if (it.height > 0) trackHeightPx = it.height }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val ratio = (1f - offset.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                            onVolumeSet((ratio * 100f).toInt())
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            val ratio = (1f - change.position.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                            onVolumeSet((ratio * 100f).toInt())
                        }
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                val frac = (volumePercent.coerceIn(0, 100)) / 100f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(frac.coerceAtLeast(0.06f))
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.volFillBrush)
                )
                Text(
                    text = "$volumePercent%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (palette.style == CockpitUiStyle.AURORA && frac > 0.35f) Color(0xFF18181B) else Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.mediaBtnBg)
                    .clickable { onVolumeStep(-7) },
                contentAlignment = Alignment.Center
            ) {
                Text("−", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.mediaTextPrimary)
            }
        }
    }
}

/**
 * 随 5 套 UI 皮肤自动切换质感的四格实时数据卡（油量 / 转速 / 刹车 / 电压）
 */
@Composable
fun V8TelemetryStrip(
    palette: CockpitPalette,
    snapshot: VehicleSnapshot
) {
    val items = listOf(
        Triple("油量", "${snapshot.fuelPercent.toInt()}%", String.format("%.1fL", snapshot.fuelLiters)),
        Triple("转速", snapshot.rpm?.toString() ?: "--", "RPM"),
        Triple("刹车", snapshot.brakePercent?.let { "${it.toInt()}%" } ?: "--", "踏板"),
        Triple("电压", snapshot.voltage?.let { String.format("%.1f", it) } ?: "13.8", "V")
    )
    val accentColors = listOf(palette.accent, palette.textPrimary, palette.danger, palette.green)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, (label, value, unit) ->
            val tileBrush = palette.telemetryTileBrushes.getOrElse(idx) { palette.telemetryTileBrushes.first() }
            val labelCol = if (palette.telemetryTileLightText) Color.White.copy(alpha = 0.84f) else palette.textSecondary
            val valCol = if (palette.telemetryTileLightText) Color.White else accentColors[idx]

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(tileBrush)
                    .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                    .padding(vertical = 11.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(label, fontSize = 11.sp, color = labelCol)
                Text(
                    text = value,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = if (palette.style == CockpitUiStyle.AURORA) FontFamily.Monospace else FontFamily.Default,
                    color = valCol
                )
                Text(unit, fontSize = 10.sp, color = labelCol)
            }
        }
    }
}

/**
 * 爱车档案页（自动加油检测 + 保养/年检/保险倒计时 + 车型硬件参数）
 */
@Composable
fun CarProfileScreen(
    palette: CockpitPalette,
    profile: CarProfileState,
    onAddOdometer: (Int) -> Unit,
    onMarkMaintenanceDone: () -> Unit,
    onResetCountdowns: () -> Unit
) {
    val kmLeft = (profile.nextMaintenanceKm - profile.odometerKm).coerceAtLeast(0)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部车型卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(profile.modelName, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
            Text(profile.hardwareSpec, fontSize = 12.sp, color = palette.textSecondary)
            Text(
                text = "自动加油监测：${profile.lastRefuelText}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.green
            )
        }

        // 四项核心档案指标
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileMetricBox(
                title = "当前总里程",
                value = "${profile.odometerKm} km",
                sub = "行车自动累加",
                accent = palette.accent,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            ProfileMetricBox(
                title = "距下次保养",
                value = "$kmLeft km",
                sub = "目标 ${profile.nextMaintenanceKm} km",
                accent = if (kmLeft <= 1000) palette.orange else palette.green,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            ProfileMetricBox(
                title = "年检倒计时",
                value = "${profile.inspectionDaysLeft} 天",
                sub = "2021款两年一检",
                accent = palette.accent,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            ProfileMetricBox(
                title = "保险到期",
                value = "${profile.insuranceDaysLeft} 天",
                sub = "到期前 30 天提醒",
                accent = palette.orange,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
        }

        // 快速校准按钮行（免打字）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("一键快捷校准（无需键盘输入）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileActionChip("里程 +500km", palette.bgCard, palette.textPrimary, Modifier.weight(1f)) { onAddOdometer(500) }
                ProfileActionChip("里程 -500km", palette.bgCard, palette.textPrimary, Modifier.weight(1f)) { onAddOdometer(-500) }
                ProfileActionChip("刚做完保养 (+1万km)", palette.greenSoft, palette.green, Modifier.weight(1.3f)) { onMarkMaintenanceDone() }
                ProfileActionChip("重置年检/保险天数", palette.accentSoft, palette.accent, Modifier.weight(1.2f)) { onResetCountdowns() }
            }
        }
    }
}

@Composable
private fun ProfileMetricBox(
    title: String,
    value: String,
    sub: String,
    accent: Color,
    palette: CockpitPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(palette.cardCornerDp.dp))
            .background(palette.bgPanel)
            .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, fontSize = 11.sp, color = palette.textSecondary)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = accent)
        Text(sub, fontSize = 10.sp, color = palette.textSecondary)
    }
}

@Composable
private fun ProfileActionChip(
    label: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

/**
 * 午休小憩护眼暗屏全屏弹窗
 */
@Composable
fun NapModeOverlay(
    clockText: String,
    remainSeconds: Int,
    chimeOn: Boolean,
    onToggleChime: () -> Unit,
    onExit: () -> Unit
) {
    val mm = (remainSeconds / 60).toString().padStart(2, '0')
    val ss = (remainSeconds % 60).toString().padStart(2, '0')

    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF04060A)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🌙 午休小憩模式 · 护眼暗屏已开启", fontSize = 14.sp, color = Color(0xFF94A3B8))
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = clockText,
                fontSize = 84.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFE2E8F0)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "倒计时闹钟：$mm:$ss",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF38BDF8)
            )
            Spacer(modifier = Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF1E293B))
                        .clickable { onToggleChime() }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (chimeOn) "🔔 结束提示音：开" else "🔔 结束提示音：关",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFFF3B30))
                        .clickable { onExit() }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    Text("退出小憩", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
