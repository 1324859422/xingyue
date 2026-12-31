package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.bridge.ApiCallTracker
import com.xingyuel.cockpit.bridge.MediaNowPlaying
import com.xingyuel.cockpit.bridge.SteeringKeySlot
import com.xingyuel.cockpit.bridge.SteeringWheelAction
import com.xingyuel.cockpit.car.CarApiProbe
import com.xingyuel.cockpit.car.CarProfileState
import com.xingyuel.cockpit.car.InterfaceDictionaryStore
import androidx.compose.ui.platform.LocalContext
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class MusicAppEntry(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap? = null
)

/**
 * 顶栏一键切换 7 套整车 UI 设计风格（保留全部功能，仅切换视觉风格）
 */
@Composable
fun UiStylePickerButton(
    currentStyle: CockpitUiStyle,
    palette: CockpitPalette,
    onOpenPicker: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.accentSoft)
            .border(1.dp, palette.border, RoundedCornerShape(999.dp))
            .bubbleClickable { onOpenPicker() }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(currentStyle.swatchColors))
        )
        Text(
            text = "${currentStyle.label} ▾",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            maxLines = 1
        )
    }
}

/**
 * V13.0 应用内居中遮罩版「选择整车 UI 主题风格」（绝不使用系统 Dialog，杜绝车机 1920x720 拉成横条）
 */
@Composable
fun UiStylePickerOverlay(
    currentStyle: CockpitUiStyle,
    palette: CockpitPalette,
    onSelectStyle: (CockpitUiStyle) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.84f)
                .widthIn(max = 880.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.modalBg)
                .border(1.5.dp, palette.border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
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
                        text = "选择整车 UI 主题风格",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.modalTextPrimary
                    )
                    Text(
                        text = "点选任意卡片即刻切换并自动保存",
                        fontSize = 11.5.sp,
                        color = palette.modalTextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.danger)
                        .bubbleClickable { onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text("关闭 ✕", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            val isCompactPicker = LocalCompactLayout.current
            val styleRows = if (isCompactPicker) {
                CockpitUiStyle.entries.chunked(2)
            } else {
                listOf(CockpitUiStyle.entries.take(4), CockpitUiStyle.entries.drop(4))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCompactPicker) Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                styleRows.forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!isCompactPicker && rowIdx == 1 && rowItems.size == 3) {
                            Spacer(modifier = Modifier.weight(0.5f))
                        }
                        rowItems.forEach { style ->
                            val selected = style == currentStyle
                            val previewPal = remember(style, palette.isDark) { resolveCockpitPalette(style, palette.isDark) }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(previewPal.cardCornerDp.coerceIn(10, 22).dp))
                                    .background(palette.modalItemBg)
                                    .border(
                                        width = if (selected) 2.2.dp else previewPal.borderWidthDp.dp,
                                        color = if (selected) previewPal.accent else palette.border,
                                        shape = RoundedCornerShape(previewPal.cardCornerDp.coerceIn(10, 22).dp)
                                    )
                                    .bubbleClickable {
                                        onSelectStyle(style)
                                        onDismiss()
                                    }
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .clip(RoundedCornerShape((previewPal.cardCornerDp - 4).coerceIn(6, 18).dp))
                                        .background(previewPal.mediaCardBrush)
                                        .border(1.dp, previewPal.border, RoundedCornerShape((previewPal.cardCornerDp - 4).coerceIn(6, 18).dp))
                                        .padding(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.align(Alignment.BottomStart),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(previewPal.accent).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape))
                                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(previewPal.green).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape))
                                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(previewPal.orange).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape))
                                    }
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White)
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Text("✓ 当前", color = previewPal.accent, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(style.label, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.modalTextPrimary, maxLines = 1)
                                    Text(style.subtitle, fontSize = 10.5.sp, color = palette.modalTextSecondary, maxLines = 1)
                                }
                            }
                        }
                        if (!isCompactPicker && rowIdx == 1 && rowItems.size == 3) {
                            Spacer(modifier = Modifier.weight(0.5f))
                        }
                        if (isCompactPicker && rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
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
    onLaunchUnifiedProbe: (() -> Unit)? = null,
    onProbeSensors: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 接口通道, 1 = 已抓取数据字典
    // 独立多选展开（默认全部收起），点展开/收起任意一项绝不联动折叠上方条目导致列表跳动或最底项消失
    val expandedIds = remember { mutableStateListOf<String>() }
    val channelScrollState = rememberScrollState()
    val uiScope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedDictCat by remember { mutableStateOf("全部") }
    var probeHint by remember { mutableStateOf("") }

    val dictEntries = remember(refreshTick) { InterfaceDictionaryStore.loadAll(context) }
    val dictCats = remember(dictEntries) { listOf("全部") + dictEntries.map { it.category }.distinct() }
    val filteredDict = remember(dictEntries, selectedDictCat) {
        if (selectedDictCat == "全部") dictEntries else dictEntries.filter { it.category == selectedDictCat }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.86f)
                .fillMaxHeight(0.86f)
                .widthIn(max = 920.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.modalBg)
                .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isCompactApi = LocalCompactLayout.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCompactApi) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = if (isCompactApi) Arrangement.spacedBy(8.dp) else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("接口通道 (${ApiCallTracker.channels.size})", "已抓取数据字典 (${dictEntries.size})").forEachIndexed { idx, label ->
                        val sel = activeTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) palette.accent else palette.modalItemBg)
                                .bubbleClickable { activeTab = idx }
                                .padding(horizontal = 13.dp, vertical = 6.dp)
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else palette.modalTextPrimary)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onProbeSensors != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.modalItemBg)
                                .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                .bubbleClickable { onProbeSensors() }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text("扫传感器", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        }
                    }
                    if (onLaunchUnifiedProbe != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.accent)
                                .bubbleClickable { onLaunchUnifiedProbe() }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("一键探测", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.modalItemBg)
                            .bubbleClickable { refreshTick++ }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("刷新", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.modalTextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.danger)
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("关闭 ✕", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            if (probeHint.isNotBlank()) {
                Text(probeHint, fontSize = 11.sp, color = palette.green, fontWeight = FontWeight.SemiBold)
            }

            val currentTick = refreshTick
            if (activeTab == 0) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(channelScrollState)
                        .padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val totalChannels = ApiCallTracker.channels.size
                    ApiCallTracker.channels.forEachIndexed { chIdx, channel ->
                        val isActive = channelActiveMap[channel.id] == true
                        val badgeText = channelStatusTextMap[channel.id] ?: if (isActive) "已就绪" else "未连接"
                        val isExpanded = channel.id in expandedIds
                        val calledCount = channel.apis.count { currentTick >= 0 && ApiCallTracker.isCalled(it.id) }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.modalItemBg)
                                .border(1.dp, if (isActive) palette.green.copy(alpha = 0.45f) else palette.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isExpanded) {
                                            expandedIds.remove(channel.id)
                                        } else {
                                            expandedIds.add(channel.id)
                                            if (chIdx >= totalChannels - 2) {
                                                uiScope.launch {
                                                    delay(60)
                                                    channelScrollState.animateScrollTo(channelScrollState.maxValue)
                                                }
                                            }
                                        }
                                    },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(if (isActive) palette.green else palette.textSecondary.copy(alpha = 0.45f)))
                                    Column {
                                        Text(channel.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.modalTextPrimary)
                                        Text("$badgeText · 已调用 $calledCount/${channel.apis.size} 项", fontSize = 10.5.sp, color = palette.modalTextSecondary)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(palette.accentSoft)
                                            .bubbleClickable { onChannelAction(channel.id) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(channel.actionLabel, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                                    }
                                    Text(if (isExpanded) "▴" else "▾", fontSize = 13.sp, color = palette.modalTextSecondary)
                                }
                            }
                            if (isExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                                    channel.apis.forEach { api ->
                                        val called = currentTick >= 0 && ApiCallTracker.isCalled(api.id)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(palette.bgCard)
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (called) palette.green else palette.textSecondary.copy(alpha = 0.35f)))
                                                Column {
                                                    Text(api.code, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                                    Text(api.desc, fontSize = 10.sp, color = palette.textSecondary)
                                                }
                                            }
                                            Text(
                                                if (called) "已调用" else "待触发",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (called) palette.green else palette.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dictCats.forEach { cat ->
                        val sel = selectedDictCat == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) palette.accent else palette.modalItemBg)
                                .bubbleClickable { selectedDictCat = cat }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(cat, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else palette.modalTextPrimary)
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredDict.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.modalItemBg)
                                .border(1.dp, palette.border, RoundedCornerShape(11.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(entry.idHex, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.accent)
                                    Text(entry.constName, fontSize = 10.5.sp, color = palette.modalTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(entry.zhMeaning, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.modalTextPrimary)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.accentSoft)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(entry.category, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                                }
                                Text("${entry.latestValue} · ${entry.updatedAt}", fontSize = 9.5.sp, color = palette.modalTextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RedesignedMediaCard(
    palette: CockpitPalette,
    nowPlaying: MediaNowPlaying,
    isPlaying: Boolean,
    volumePercent: Int,
    selectedSource: String,
    musicApps: List<MusicAppEntry>,
    onSelectSource: (name: String, pkg: String) -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolumeStep: (deltaPercent: Int) -> Unit,
    onVolumeSet: (targetPercent: Int) -> Unit,
    onPickerOpenChange: (Boolean) -> Unit = {},
    onExpandDetail: () -> Unit = {},
    onSeekTo: (positionMs: Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 纯卡内切换面板（彻底弃用 DropdownMenu，避免车机 Android 9 弹窗无响应）
    var sourcePickerOpen by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableIntStateOf(120) }
    var dragVolumePct by remember { mutableStateOf<Int?>(null) }
    var lastSentVolumePct by remember { mutableIntStateOf(-1) }
    val currentAppEntry = musicApps.firstOrNull { it.label == selectedSource }
        ?: musicApps.firstOrNull { it.packageName.isNotBlank() && it.packageName == nowPlaying.packageName }
        ?: musicApps.firstOrNull()
    val hasLiveLyric = nowPlaying.lastLyricAtMs > 0L
    var cardProgressWidthPx by remember { mutableIntStateOf(240) }
    var cardSeeking by remember { mutableStateOf(false) }
    var cardSeekMs by remember { mutableLongStateOf(0L) }
    var cardSeekHoldUntil by remember { mutableLongStateOf(0L) }
    var cardLivePosMs by remember { mutableLongStateOf(nowPlaying.positionMs) }
    LaunchedEffect(nowPlaying.positionMs, nowPlaying.updatedAtMs, nowPlaying.title) {
        if (!cardSeeking && System.currentTimeMillis() >= cardSeekHoldUntil) {
            cardLivePosMs = nowPlaying.positionMs
        }
    }
    LaunchedEffect(isPlaying, nowPlaying.durationMs, cardSeeking) {
        while (isPlaying && !cardSeeking && nowPlaying.durationMs > 0L) {
            kotlinx.coroutines.delay(500L)
            if (!cardSeeking && cardLivePosMs < nowPlaying.durationMs) {
                cardLivePosMs = (cardLivePosMs + 500L).coerceAtMost(nowPlaying.durationMs)
            }
        }
    }
    val cardDisplayPosMs = if (cardSeeking) cardSeekMs else cardLivePosMs
    val progressFrac = if (nowPlaying.durationMs > 0L) {
        (cardDisplayPosMs.toFloat() / nowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (isPlaying) 0.35f else 0f
    // 针对深色/彩色音乐卡片（白字模式）统一采用深色半透明磨砂底，彻底杜绝白字配浅白底冲突
    val isLightMediaText = palette.mediaTextPrimary == Color.White
    val mediaChipBg = if (isLightMediaText) Color.Black.copy(alpha = 0.28f) else palette.mediaBtnBg
    val mediaPanelBg = if (isLightMediaText) Color.Black.copy(alpha = 0.24f) else palette.mediaBtnBg.copy(alpha = 0.90f)
    val mediaBtnSurface = if (isLightMediaText) Color.Black.copy(alpha = 0.26f) else palette.mediaBtnBg
    val mediaOutline = if (isLightMediaText) Color.White.copy(alpha = 0.28f) else palette.border.copy(alpha = 0.65f)
    val mediaTrackBg = if (isLightMediaText) Color.Black.copy(alpha = 0.28f) else palette.mediaBtnBg

    LaunchedEffect(sourcePickerOpen) {
        onPickerOpenChange(sourcePickerOpen)
    }

    val isCompactMedia = LocalCompactLayout.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (isCompactMedia) 144.dp else 196.dp)
            .clip(RoundedCornerShape(palette.cardCornerDp.dp))
            .background(palette.mediaCardBrush)
            .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
            .padding(horizontal = 12.dp, vertical = if (isCompactMedia) 10.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左侧主体：播放器切换 + 唱片/歌词区 + 现代矢量播控按钮
        Column(
            modifier = Modifier
                .weight(1f)
                .then(if (isCompactMedia) Modifier else Modifier.fillMaxHeight()),
            verticalArrangement = if (isCompactMedia) Arrangement.spacedBy(10.dp) else Arrangement.SpaceBetween
        ) {
            // 顶栏：播放器切换胶囊 + 状态指示
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (sourcePickerOpen) palette.accent
                            else mediaChipBg
                        )
                        .border(
                            1.dp,
                            if (sourcePickerOpen) palette.accent else mediaOutline,
                            RoundedCornerShape(999.dp)
                        )
                        .bubbleClickable { sourcePickerOpen = !sourcePickerOpen }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AppMiniIcon(icon = currentAppEntry?.icon, sizeDp = 16)
                    Text(
                        text = if (sourcePickerOpen) "收起列表 ▴"
                        else "${currentAppEntry?.label ?: selectedSource} ▾",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sourcePickerOpen) Color.White else palette.mediaTextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(mediaChipBg)
                        .border(1.dp, mediaOutline.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) Color(0xFF34C759) else palette.mediaTextSecondary.copy(alpha = 0.5f))
                    )
                    Text(
                        text = when {
                            hasLiveLyric && isPlaying -> "歌词同步中"
                            isPlaying -> "正在播放"
                            else -> "已暂停"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPlaying) palette.mediaLyricActive else palette.mediaTextSecondary
                    )
                }
            }

            if (sourcePickerOpen) {
                // ===== 卡内播放器直选列表（100% 响应，彻底告别无反应的下拉弹窗） =====
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(mediaPanelBg)
                        .border(1.dp, mediaOutline, RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "选择车机音乐播放器（共 ${musicApps.size} 个）",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.mediaTextSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    musicApps.forEach { app ->
                        val isSel = app.label == selectedSource
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (isSel) palette.accent.copy(alpha = 0.24f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (isSel) 1.dp else 0.dp,
                                    color = if (isSel) palette.accent.copy(alpha = 0.7f) else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable {
                                    sourcePickerOpen = false
                                    onSelectSource(app.label, app.packageName)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppMiniIcon(icon = app.icon, sizeDp = 20)
                            Text(
                                text = app.label,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = palette.mediaTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSel) {
                                Text("当前 ✓", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.mediaLyricActive)
                            } else {
                                Text("切换", fontSize = 10.sp, color = palette.mediaTextSecondary)
                            }
                        }
                    }
                }
            } else {
                // ===== 精致唱片封面 + 歌名 + 双行高亮歌词 + 进度条（V15.9.0 修复手机竖屏 weight(1f) 塌陷导致看不到歌名/歌词） =====
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isCompactMedia) Modifier.heightIn(min = 120.dp) else Modifier.weight(1f))
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onExpandDetail() }
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 唱片图标 + 歌名 / 歌手
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.sweepGradient(
                                        listOf(
                                            Color(0xFF1C2333),
                                            palette.accent.copy(alpha = 0.55f),
                                            Color(0xFF121826),
                                            palette.accent.copy(alpha = 0.35f),
                                            Color(0xFF1C2333)
                                        )
                                    )
                                )
                                .border(1.5.dp, palette.accent.copy(alpha = if (isPlaying) 0.85f else 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlaying) palette.accent else palette.mediaTextSecondary.copy(alpha = 0.5f))
                                    .border(2.dp, Color(0xFF0E1420), CircleShape)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = nowPlaying.title,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.mediaTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = nowPlaying.artist.ifBlank { nowPlaying.sourceName },
                                fontSize = 10.5.sp,
                                color = palette.mediaTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // V15.5.0 首页升级版双行动态歌词舞台（大字号高对比 + 切句顺滑滚动，点击展开全屏歌词）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        palette.mediaLyricActive.copy(alpha = 0.14f),
                                        mediaPanelBg
                                    )
                                )
                            )
                            .border(1.dp, palette.mediaLyricActive.copy(alpha = if (hasLiveLyric) 0.34f else 0.16f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(palette.mediaLyricActive, palette.accent)
                                    )
                                )
                        )
                        AnimatedContent(
                            targetState = nowPlaying.lyricCurrent to nowPlaying.lyricNext,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 3 }) togetherWith
                                    (fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 3 })
                            },
                            label = "home_lyric_anim",
                            modifier = Modifier.weight(1f)
                        ) { (curLine, nextLine) ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = curLine.ifBlank { "等待网易云歌词同步..." },
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.mediaLyricActive,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (nextLine.isNotBlank()) {
                                    Text(
                                        text = nextLine,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.mediaTextSecondary.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // V15.2.0 可拖动跟手进度条（22dp 触控热区 + 发光圆珠）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .onSizeChanged { if (it.width > 0) cardProgressWidthPx = it.width }
                            .pointerInput(nowPlaying.durationMs) {
                                detectTapGestures { offset ->
                                    if (nowPlaying.durationMs > 0L) {
                                        val ratio = (offset.x / cardProgressWidthPx.toFloat()).coerceIn(0f, 1f)
                                        val target = (nowPlaying.durationMs * ratio).toLong()
                                        cardLivePosMs = target
                                        cardSeekHoldUntil = System.currentTimeMillis() + 950L
                                        onSeekTo(target)
                                    }
                                }
                            }
                            .pointerInput(nowPlaying.durationMs) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        if (nowPlaying.durationMs > 0L) {
                                            val ratio = (offset.x / cardProgressWidthPx.toFloat()).coerceIn(0f, 1f)
                                            cardSeekMs = (nowPlaying.durationMs * ratio).toLong()
                                            cardSeeking = true
                                        }
                                    },
                                    onDragEnd = {
                                        if (cardSeeking) {
                                            cardLivePosMs = cardSeekMs
                                            cardSeekHoldUntil = System.currentTimeMillis() + 950L
                                            cardSeeking = false
                                            onSeekTo(cardSeekMs)
                                        }
                                    },
                                    onDragCancel = { cardSeeking = false },
                                    onHorizontalDrag = { change, _ ->
                                        if (nowPlaying.durationMs > 0L) {
                                            change.consume()
                                            val ratio = (change.position.x / cardProgressWidthPx.toFloat()).coerceIn(0f, 1f)
                                            cardSeekMs = (nowPlaying.durationMs * ratio).toLong()
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cy = size.height / 2f
                            val pad = 5.dp.toPx()
                            val tw = (size.width - pad * 2f).coerceAtLeast(1f)
                            val th = if (cardSeeking) 6.dp.toPx() else 4.dp.toPx()
                            val tx = pad + tw * progressFrac
                            drawRoundRect(
                                color = mediaTrackBg,
                                topLeft = Offset(pad, cy - th / 2f),
                                size = Size(tw, th),
                                cornerRadius = CornerRadius(th / 2f, th / 2f)
                            )
                            drawRoundRect(
                                brush = Brush.horizontalGradient(listOf(palette.accent, palette.mediaLyricActive)),
                                topLeft = Offset(pad, cy - th / 2f),
                                size = Size((tw * progressFrac).coerceAtLeast(th), th),
                                cornerRadius = CornerRadius(th / 2f, th / 2f)
                            )
                            val r = if (cardSeeking) 6.5.dp.toPx() else 4.5.dp.toPx()
                            drawCircle(palette.mediaLyricActive.copy(alpha = if (cardSeeking) 0.32f else 0.16f), r * 1.65f, Offset(tx, cy))
                            drawCircle(Color.White, r, Offset(tx, cy))
                        }
                    }
                }

                // ===== V15.2.0 旗舰级圆润磨砂播控栏（精致圆形按钮 + 渐变发光播放键） =====
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(mediaBtnSurface.copy(alpha = 0.92f), mediaBtnSurface.copy(alpha = 0.62f)))
                            )
                            .border(1.dp, mediaOutline, CircleShape)
                            .bubbleClickable { onPrev() },
                        contentAlignment = Alignment.Center
                    ) {
                        MediaSkipIcon(isNext = false, color = palette.mediaTextPrimary)
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(palette.mediaPrimaryBtnBg, palette.accent))
                            )
                            .border(
                                width = if (isPlaying) 1.6.dp else 1.dp,
                                color = Color.White.copy(alpha = if (isPlaying) 0.5f else 0.24f),
                                shape = CircleShape
                            )
                            .bubbleClickable { onPlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        MediaPlayPauseIcon(isPlaying = isPlaying, color = palette.mediaPrimaryBtnText)
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(mediaBtnSurface.copy(alpha = 0.92f), mediaBtnSurface.copy(alpha = 0.62f)))
                            )
                            .border(1.dp, mediaOutline, CircleShape)
                            .bubbleClickable { onNext() },
                        contentAlignment = Alignment.Center
                    ) {
                        MediaSkipIcon(isNext = true, color = palette.mediaTextPrimary)
                    }
                }
            }
        }

        // 右侧竖向苹果控制中心音量柱（顶部 + / 中间上下滑动 / 底部 −）
        Column(
            modifier = Modifier
                .width(44.dp)
                .fillMaxHeight()
                .heightIn(min = 152.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(mediaPanelBg)
                .border(1.dp, mediaOutline, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(mediaBtnSurface)
                    .bubbleClickable { onVolumeStep(+7) },
                contentAlignment = Alignment.Center
            ) {
                Text("+", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.mediaTextPrimary)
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
                            val pct = (ratio * 100f).toInt()
                            dragVolumePct = null
                            onVolumeSet(pct)
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val ratio = (1f - offset.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                                val pct = (ratio * 100f).toInt()
                                dragVolumePct = pct
                                lastSentVolumePct = pct
                            },
                            onDragEnd = {
                                dragVolumePct?.let { onVolumeSet(it) }
                                dragVolumePct = null
                                lastSentVolumePct = -1
                            },
                            onDragCancel = {
                                dragVolumePct = null
                                lastSentVolumePct = -1
                            },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val ratio = (1f - change.position.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                                val pct = (ratio * 100f).toInt()
                                dragVolumePct = pct
                                // 仅变化 >= 4% 时才下发系统音量，避免主线程卡顿
                                if (lastSentVolumePct < 0 || kotlin.math.abs(pct - lastSentVolumePct) >= 4) {
                                    lastSentVolumePct = pct
                                    onVolumeSet(pct)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                val displayVolumePct = (dragVolumePct ?: volumePercent).coerceIn(0, 100)
                val frac = displayVolumePct / 100f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(frac.coerceAtLeast(0.06f))
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.volFillBrush)
                )
                Text(
                    text = "$displayVolumePct%",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(mediaBtnSurface)
                    .bubbleClickable { onVolumeStep(-7) },
                contentAlignment = Alignment.Center
            ) {
                Text("−", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.mediaTextPrimary)
            }
        }
    }
}

@Composable
private fun MediaPlayPauseIcon(isPlaying: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val w = size.width
        val h = size.height
        if (isPlaying) {
            val barW = w * 0.23f
            val r = CornerRadius(barW * 0.5f, barW * 0.5f)
            drawRoundRect(color = color, topLeft = Offset(w * 0.20f, h * 0.14f), size = Size(barW, h * 0.72f), cornerRadius = r)
            drawRoundRect(color = color, topLeft = Offset(w * 0.57f, h * 0.14f), size = Size(barW, h * 0.72f), cornerRadius = r)
        } else {
            val path = Path().apply {
                moveTo(w * 0.28f, h * 0.18f)
                lineTo(w * 0.82f, h * 0.50f)
                lineTo(w * 0.28f, h * 0.82f)
                close()
            }
            drawPath(path = path, color = color)
            drawPath(path = path, color = color, style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun MediaSkipIcon(isNext: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val barW = w * 0.14f
        val r = CornerRadius(barW * 0.5f, barW * 0.5f)
        val roundStroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (isNext) {
            val tri = Path().apply {
                moveTo(w * 0.20f, h * 0.22f)
                lineTo(w * 0.64f, h * 0.50f)
                lineTo(w * 0.20f, h * 0.78f)
                close()
            }
            drawPath(tri, color = color)
            drawPath(tri, color = color, style = roundStroke)
            drawRoundRect(color = color, topLeft = Offset(w * 0.72f, h * 0.19f), size = Size(barW, h * 0.62f), cornerRadius = r)
        } else {
            drawRoundRect(color = color, topLeft = Offset(w * 0.14f, h * 0.19f), size = Size(barW, h * 0.62f), cornerRadius = r)
            val tri = Path().apply {
                moveTo(w * 0.80f, h * 0.22f)
                lineTo(w * 0.36f, h * 0.50f)
                lineTo(w * 0.80f, h * 0.78f)
                close()
            }
            drawPath(tri, color = color)
            drawPath(tri, color = color, style = roundStroke)
        }
    }
}

@Composable
fun AppMiniIcon(icon: ImageBitmap?, sizeDp: Int = 20) {
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(5.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Text("♪", fontSize = (sizeDp * 0.58f).sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/**
 * 随 7 套 UI 皮肤自动切换质感的四格实时数据卡（油量 / 转速 / 刹车 / 电压）
 */
@Composable
fun V8TelemetryStrip(
    palette: CockpitPalette,
    snapshot: VehicleSnapshot,
    modifier: Modifier = Modifier
) {
    val safeFuelPct = snapshot.fuelPercent.takeIf { it.isFinite() }?.coerceIn(0f, 100f) ?: 0f
    val safeFuelL = snapshot.fuelLiters.takeIf { it.isFinite() }?.coerceIn(0f, 120f) ?: 0f
    val safeBrakePct = snapshot.brakePercent?.takeIf { it.isFinite() }?.coerceIn(0f, 100f)
    val safeAccelPct = snapshot.accelPercent?.takeIf { it.isFinite() }?.coerceIn(0f, 100f)
    val items = listOf(
        Triple("油量", "${safeFuelPct.toInt()}%", String.format("%.1fL", safeFuelL)),
        Triple("转速", snapshot.rpm?.toString() ?: "--", "RPM"),
        Triple("刹车", safeBrakePct?.let { "${it.toInt()}%" } ?: "--", "踏板"),
        Triple("油门", safeAccelPct?.let { "${it.toInt()}%" } ?: "--", "开合度")
    )
    val fillRatios = listOf(
        (safeFuelPct / 100f).coerceIn(0f, 1f),
        ((snapshot.rpm ?: 0) / 6500f).coerceIn(0f, 1f),
        ((safeBrakePct ?: 0f) / 100f).coerceIn(0f, 1f),
        ((safeAccelPct ?: 0f) / 100f).coerceIn(0f, 1f)
    )
    val liquidColors = listOf(
        if (snapshot.fuelPercent in 0.1f..15f) palette.danger else palette.accent,
        Color(0xFF8B5CF6),
        palette.danger,
        if ((snapshot.accelPercent ?: 0f) > 65f) palette.orange else palette.green
    )
    val accentColors = listOf(palette.accent, palette.textPrimary, palette.danger, palette.green)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, (label, value, unit) ->
            val tileBrush = palette.telemetryTileBrushes.getOrElse(idx) { palette.telemetryTileBrushes.first() }
            val labelCol = if (palette.telemetryTileLightText) Color.White.copy(alpha = 0.84f) else palette.textSecondary
            val valCol = if (palette.telemetryTileLightText) Color.White else accentColors[idx]
            val animatedFill by androidx.compose.animation.core.animateFloatAsState(
                targetValue = fillRatios[idx],
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 320),
                label = "kpi_liquid_$idx"
            )
            val liquidColor = liquidColors[idx]

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(tileBrush)
                    .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
            ) {
                // 液位比例填充层（从底部向上填充 + 顶部水面高光线）
                if (animatedFill > 0.005f) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                        if (size.height < 2f || size.width < 2f) return@Canvas
                        val fillH = (size.height * animatedFill).coerceIn(2f, size.height)
                        val topY = size.height - fillH
                        val isLightText = palette.telemetryTileLightText
                        val fillTop = if (isLightText) Color.White.copy(alpha = 0.34f) else liquidColor.copy(alpha = 0.42f)
                        val fillBot = if (isLightText) Color.White.copy(alpha = 0.16f) else liquidColor.copy(alpha = 0.22f)
                        val lineCol = if (isLightText) Color.White.copy(alpha = 0.90f) else liquidColor.copy(alpha = 0.92f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(fillTop, fillBot),
                                startY = topY,
                                endY = size.height
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, topY),
                            size = androidx.compose.ui.geometry.Size(size.width, fillH)
                        )
                        // 加粗高对比水面线，确保 7 套主题下都一眼可见
                        drawLine(
                            color = lineCol,
                            start = androidx.compose.ui.geometry.Offset(0f, topY),
                            end = androidx.compose.ui.geometry.Offset(size.width, topY),
                            strokeWidth = 4f
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(label, fontSize = 11.sp, color = labelCol)
                    Text(
                        text = value,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = if (palette.style == CockpitUiStyle.AURORA || palette.style == CockpitUiStyle.DARK_KNIGHT) FontFamily.Monospace else FontFamily.Default,
                        color = valCol
                    )
                    Text(unit, fontSize = 10.sp, color = labelCol)
                }
            }
        }
    }
}

/**
 * 方向盘物理按键功能区（内置实车抓码器 + 单击/双击/长按自定义映射 + 第三方播放器方控）
 */
@Composable
fun SteeringWheelSection(
    palette: CockpitPalette,
    a11yEnabled: Boolean,
    thirdPartyMediaEnabled: Boolean,
    learningActive: Boolean,
    capturedKeyCode: Int,
    capturedKeyName: String,
    lastLog: String,
    slots: List<SteeringKeySlot>,
    onOpenA11ySettings: () -> Unit,
    onToggleThirdPartyMedia: (Boolean) -> Unit,
    onStartLearning: () -> Unit,
    onStopLearning: () -> Unit,
    onBindCapturedCode: (slotId: String, keyCode: Int) -> Unit,
    onClearSlotCode: (slotId: String) -> Unit,
    onSelectSlotAction: (slotId: String, pressType: String, action: SteeringWheelAction) -> Unit
) {
    var selectedLearnSlotId by remember { mutableStateOf("wechat") }
    var expandedSlotId by remember { mutableStateOf<String?>("wechat") }
    var expandedConfig by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("方向盘按键功能（实车抓码自定义）", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                Text(
                    if (a11yEnabled) "无障碍按键拦截已就绪" else "请先开启「Binz小助手」无障碍权限",
                    fontSize = 10.sp,
                    color = if (a11yEnabled) palette.green else palette.orange
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (a11yEnabled) palette.greenSoft else palette.accent)
                    .bubbleClickable { onOpenA11ySettings() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    if (a11yEnabled) "无障碍已开" else "去开无障碍",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (a11yEnabled) palette.green else Color.White
                )
            }
        }

        // 第三方播放器方控开关
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("激活第三方播放器方控功能", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("允许方向盘切歌/播放键控制网易云、QQ音乐等", fontSize = 10.sp, color = palette.textSecondary)
            }
            Switch(
                checked = thirdPartyMediaEnabled,
                onCheckedChange = onToggleThirdPartyMedia
            )
        }

        // V13.0 折叠开关：默认收起下方抓码与自定义映射长列表，保持系统设置清爽
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                .bubbleClickable { expandedConfig = !expandedConfig }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (expandedConfig) "收起方向盘抓码与按键自定义" else "展开方向盘抓码与按键自定义（已配置 ${slots.count { it.keyCode > 0 }} 项）",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent
            )
            Text(if (expandedConfig) "▴" else "▾", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
        }

        if (expandedConfig) {
        // 实车抓码学习面板
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.bgPanel)
                .border(1.dp, if (learningActive) palette.accent else palette.border, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("内置实车抓码学习器", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text(
                    if (capturedKeyCode > 0) "已抓到: $capturedKeyCode ($capturedKeyName)" else "未抓码",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (capturedKeyCode > 0) palette.green else palette.textSecondary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                slots.forEach { slot ->
                    val sel = selectedLearnSlotId == slot.slotId
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) palette.accentSoft else palette.bgCard)
                            .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                            .bubbleClickable { selectedLearnSlotId = slot.slotId },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            slot.displayName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) palette.accent else palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (learningActive) palette.danger else palette.accent)
                        .bubbleClickable { if (learningActive) onStopLearning() else onStartLearning() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (learningActive) "停止抓码" else "1. 开始抓码（按方向盘键）",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(0.85f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (capturedKeyCode > 0) palette.green else palette.bgCard)
                        .bubbleClickable(enabled = capturedKeyCode > 0) {
                            onBindCapturedCode(selectedLearnSlotId, capturedKeyCode)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "2. 确认绑定",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (capturedKeyCode > 0) Color.White else palette.textSecondary
                    )
                }
            }
            Text(lastLog, fontSize = 10.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        // 各物理按键槽位展开配置（单击 / 双击 / 长按）
        slots.forEach { slot ->
            val expanded = expandedSlotId == slot.slotId
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bgPanel)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedSlotId = if (expanded) null else slot.slotId }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(slot.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (slot.keyCode > 0) palette.greenSoft else palette.bgCard)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (slot.keyCode > 0) "键值 ${slot.keyCode}" else "未抓码",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (slot.keyCode > 0) palette.green else palette.textSecondary
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (slot.keyCode > 0) {
                            Text(
                                "清除",
                                fontSize = 10.sp,
                                color = palette.danger,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onClearSlotCode(slot.slotId) }
                            )
                        }
                        Text(if (expanded) "▴" else "▾", fontSize = 13.sp, color = palette.textSecondary)
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SteeringActionRow("单击", slot.singleAction, palette) { act ->
                            onSelectSlotAction(slot.slotId, "single", act)
                        }
                        SteeringActionRow("双击", slot.doubleAction, palette) { act ->
                            onSelectSlotAction(slot.slotId, "double", act)
                        }
                        SteeringActionRow("长按", slot.longAction, palette) { act ->
                            onSelectSlotAction(slot.slotId, "long", act)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SteeringActionRow(
    triggerLabel: String,
    currentAction: SteeringWheelAction,
    palette: CockpitPalette,
    onSelect: (SteeringWheelAction) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(triggerLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
        Box {
            Box(
                modifier = Modifier
                    .width(172.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.bgCard)
                    .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                    .bubbleClickable { menuOpen = true }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    currentAction.label,
                    fontSize = 11.sp,
                    fontWeight = if (currentAction == SteeringWheelAction.NONE) FontWeight.Normal else FontWeight.Bold,
                    color = if (currentAction == SteeringWheelAction.NONE) palette.textSecondary else palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.background(palette.bgPanel)
            ) {
                SteeringWheelAction.values().forEach { act ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                act.label,
                                fontSize = 12.sp,
                                fontWeight = if (act == currentAction) FontWeight.Bold else FontWeight.Normal,
                                color = if (act == currentAction) palette.accent else palette.textPrimary
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSelect(act)
                        }
                    )
                }
            }
        }
    }
}

/**
 * 系统自启 & 默认桌面中心 + 新手教程 + 隐藏工程/调试入口
 */
@Composable
fun SystemStartupAndDebugSection(
    palette: CockpitPalette,
    autoWakeEnabled: Boolean,
    autoStartEnabled: Boolean,
    onToggleAutoWake: () -> Unit,
    onToggleAutoStart: () -> Unit,
    onOpenOverlayPerm: () -> Unit,
    onAdbWhitelist: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onRestoreFactoryLauncher: () -> Unit,
    onOpenDebugShortcut: (String) -> Unit,
    onResetHomeLayout: () -> Unit
) {
    var showGuide by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("上车自启 & 默认桌面中心", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.accentSoft)
                    .bubbleClickable { showGuide = !showGuide }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(if (showGuide) "收起教程 ▴" else "新手操作教程 ▾", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
            }
        }

        AnimatedVisibility(visible = showGuide) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bgPanel)
                    .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("星越L 上车自动打开 Binz小助手（1-2-3 步）：", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                Text("第 1 步：打开下方「通电亮屏自动拉起」开关，并点「去开悬浮窗权限」允许后台弹窗。", fontSize = 10.sp, color = palette.textPrimary)
                Text("第 2 步：连上本机 ADB 后点「ADB 防杀白名单」，防止车机浅休眠时清后台。", fontSize = 10.sp, color = palette.textPrimary)
                Text("第 3 步（最稳）：点「设为默认桌面」并在系统弹窗选「Binz小助手 · 始终」，随时可点「恢复原厂桌面」切回！", fontSize = 10.sp, color = palette.textPrimary)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipBtn(
                label = if (autoWakeEnabled) "亮屏自启：开" else "亮屏自启：关",
                active = autoWakeEnabled,
                palette = palette,
                modifier = Modifier.weight(1f),
                onClick = onToggleAutoWake
            )
            QuickChipBtn(
                label = if (autoStartEnabled) "冷启动自启：开" else "冷启动自启：关",
                active = autoStartEnabled,
                palette = palette,
                modifier = Modifier.weight(1f),
                onClick = onToggleAutoStart
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipBtn("去开悬浮窗权限", false, palette, Modifier.weight(1f), onOpenOverlayPerm)
            QuickChipBtn("ADB 防杀白名单", false, palette, Modifier.weight(1f), onAdbWhitelist)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipBtn("设为默认桌面", false, palette, Modifier.weight(1f), onSetDefaultLauncher)
            QuickChipBtn("恢复原厂桌面", false, palette, Modifier.weight(1f), onRestoreFactoryLauncher)
        }

        Text("隐藏工程模式 & 调试快捷入口", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, modifier = Modifier.padding(top = 4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipBtn("原厂工程模式", false, palette, Modifier.weight(1f)) { onOpenDebugShortcut("engineering") }
            QuickChipBtn("开发者选项", false, palette, Modifier.weight(1f)) { onOpenDebugShortcut("developer") }
            QuickChipBtn("原生 Wi-Fi", false, palette, Modifier.weight(1f)) { onOpenDebugShortcut("wifi") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipBtn("应用管理", false, palette, Modifier.weight(1f)) { onOpenDebugShortcut("apps") }
            QuickChipBtn("显示设置", false, palette, Modifier.weight(1f)) { onOpenDebugShortcut("display") }
            QuickChipBtn("恢复首页默认布局", false, palette, Modifier.weight(1f), onResetHomeLayout)
        }

        // V13.4 银河/亿咖通系统实时动态 ADB 拨号口令（自动按当前月/日/12小时制时刻计算）
        val dialCtx = LocalContext.current
        var dialTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                dialTick++
            }
        }
        val (codePlus10, codePlus5, timeHint) = remember(dialTick) {
            val cal = java.util.Calendar.getInstance()
            val mon = cal.get(java.util.Calendar.MONTH) + 1
            val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
            val hr12 = cal.get(java.util.Calendar.HOUR).let { if (it == 0) 12 else it }
            val dayStr = String.format(java.util.Locale.US, "%02d", day)
            val hrStr = String.format(java.util.Locale.US, "%02d", hr12)
            Triple(
                "#*${mon + 10}$dayStr$hrStr",
                "#*${mon + 5}$dayStr$hrStr",
                "${mon}月${day}日 ${cal.get(java.util.Calendar.HOUR_OF_DAY)}时"
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("实时动态工程 / WiFi ADB 拨号口令", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                Text("当前 $timeHint 自动换算", fontSize = 10.sp, color = palette.textSecondary)
            }
            Text("电话拨号键盘输入即可打开 WiFi ADB 开关与 U 盘升级（银河/亿咖通通用）", fontSize = 10.sp, color = palette.textSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("方案 A (+10)" to codePlus10, "方案 B (+5)" to codePlus5).forEach { (tag, code) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bgCard)
                            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                            .bubbleClickable {
                                val opened = runCatching {
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_DIAL,
                                        android.net.Uri.parse("tel:" + android.net.Uri.encode(code))
                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    dialCtx.startActivity(intent)
                                    true
                                }.getOrDefault(false)
                                val cm = dialCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("adb_dial_code", code))
                                CockpitBannerBus.show(
                                    if (opened) "已带入口令 $code 并复制到剪贴板" else "已复制口令 $code，请打开车机拨号盘输入"
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(tag, fontSize = 9.5.sp, color = palette.textSecondary)
                            Text(code, fontSize = 14.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = palette.accent)
                        }
                        Text("去拨号 ↗", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickChipBtn(
    label: String,
    active: Boolean,
    palette: CockpitPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(33.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.accent else palette.bgPanel)
            .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(10.dp))
            .bubbleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) Color.White else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 爱车档案页（自动加油检测 + 保养/年检/保险倒计时 + 车型硬件参数）
 */
@Composable
fun CarProfileScreen(
    palette: CockpitPalette,
    profile: CarProfileState,
    liveOdoKm: Int? = null,
    liveMaintKm: Int? = null,
    liveMaintDays: Int? = null,
    liveOilPct: Int? = null,
    liveAvgFuel: Float? = null,
    liveAccelPct: Float? = null,
    liveAmbientC: Float? = null,
    liveSteeringRaw: Float? = null,
    onAddOdometer: (Int) -> Unit,
    onMarkMaintenanceDone: () -> Unit,
    onEditInspectionDate: () -> Unit,
    onEditInsuranceDate: () -> Unit,
    onEditVin: () -> Unit,
    onRedetectSystem: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    val displayOdo = liveOdoKm ?: profile.odometerKm
    val kmLeft = liveMaintKm ?: if (profile.nextMaintenanceKm > 0) (profile.nextMaintenanceKm - displayOdo).coerceAtLeast(0) else 0
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val vehicleInfoBlock: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(profile.modelName, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.accentSoft)
                            .bubbleClickable { onRedetectSystem() }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("重新检测", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                    }
                }
                Text(profile.hardwareSpec, fontSize = 11.5.sp, color = palette.textSecondary)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.bgCard)
                        .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        .bubbleClickable { onEditVin() }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("车架号 VIN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.textSecondary)
                    Text(
                        if (profile.vinCode.isNotBlank()) profile.vinCode else "未读取到（点此手动填写）",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (profile.vinCode.isNotBlank()) palette.accent else palette.orange
                    )
                }
                Text(
                    text = "自动加油监测：${profile.lastRefuelText}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.green
                )
            }
        }
        val fuelSummaryBlock: @Composable (Modifier) -> Unit = { mod ->
            val fuelVal = liveAvgFuel
            val fuelRatio = ((fuelVal ?: 0f) / 16f).coerceIn(0f, 1f)
            val fuelColor = when {
                fuelVal == null -> palette.textSecondary
                fuelVal <= 8.5f -> palette.green
                fuelVal <= 11.5f -> palette.accent
                else -> palette.orange
            }
            val fuelTag = when {
                fuelVal == null -> "待连接实车"
                fuelVal <= 8.5f -> "经济省油"
                fuelVal <= 11.5f -> "综合正常"
                else -> "市区偏高"
            }
            Column(
                modifier = mod
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.bgCard)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Text("综合平均油耗", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                    Text(fuelTag, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = fuelColor)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            fuelVal?.let { String.format("%.1f", it) } ?: "--",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = fuelColor
                        )
                        Text("L/100km", fontSize = 11.sp, color = palette.textSecondary, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    Text(
                        "机油 ${liveOilPct?.let { "${it}%" } ?: "--"}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.border.copy(alpha = 0.55f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((if (fuelRatio.isFinite()) fuelRatio else 0f).coerceIn(0.03f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(fuelColor)
                    )
                }
            }
        }

        if (isCompact) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(palette.bgPanel)
                    .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                vehicleInfoBlock(Modifier.fillMaxWidth())
                fuelSummaryBlock(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(palette.bgPanel)
                    .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                vehicleInfoBlock(Modifier.weight(1.28f))
                fuelSummaryBlock(Modifier.weight(0.92f))
            }
        }

        if (isCompact) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileMetricBox(
                    title = "当前总里程",
                    value = "$displayOdo km",
                    sub = if (liveOdoKm != null) "实车 ECARX 自动同步" else "默认 0（连实车同步）",
                    accent = palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
                ProfileMetricBox(
                    title = "距下次保养",
                    value = if (kmLeft > 0 || liveMaintKm != null) "$kmLeft km" else "0 km",
                    sub = if (liveMaintDays != null) "剩余 ${liveMaintDays} 天 · 实车直读" else "连实车同步或校准",
                    accent = if (kmLeft in 1..1000) palette.danger else palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileMetricBox(
                    title = "年检倒计时（点此设置）",
                    value = profile.inspectionDaysLeft?.let { "$it 天" } ?: "未设置",
                    sub = if (profile.inspectionDate.isNotBlank()) "上次 ${profile.inspectionDate} · 两年一检" else "点选上牌/年检日期",
                    accent = palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f).bubbleClickable { onEditInspectionDate() }
                )
                ProfileMetricBox(
                    title = "保险到期（点此设置）",
                    value = profile.insuranceDaysLeft?.let { "$it 天" } ?: "未设置",
                    sub = if (profile.insuranceDate.isNotBlank()) "投保 ${profile.insuranceDate} · 一年一保" else "点选投保日期自动算",
                    accent = if ((profile.insuranceDaysLeft ?: 999) <= 30) palette.danger else palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f).bubbleClickable { onEditInsuranceDate() }
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileMetricBox(
                    title = "当前总里程",
                    value = "$displayOdo km",
                    sub = if (liveOdoKm != null) "实车 ECARX 自动同步" else "默认 0（连实车自动同步）",
                    accent = palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
                ProfileMetricBox(
                    title = "距下次保养",
                    value = if (kmLeft > 0 || liveMaintKm != null) "$kmLeft km" else "0 km",
                    sub = if (liveMaintDays != null) "剩余 ${liveMaintDays} 天 · 实车直读" else "连实车同步或点下方校准",
                    accent = if (kmLeft in 1..1000) palette.danger else palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
                ProfileMetricBox(
                    title = "年检倒计时（点此设置）",
                    value = profile.inspectionDaysLeft?.let { "$it 天" } ?: "未设置",
                    sub = if (profile.inspectionDate.isNotBlank()) "上次 ${profile.inspectionDate} · 两年一检" else "点选上牌/年检年月日",
                    accent = palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f).bubbleClickable { onEditInspectionDate() }
                )
                ProfileMetricBox(
                    title = "保险到期（点此设置）",
                    value = profile.insuranceDaysLeft?.let { "$it 天" } ?: "未设置",
                    sub = if (profile.insuranceDate.isNotBlank()) "投保 ${profile.insuranceDate} · 一年一保" else "点选投保年月日自动算",
                    accent = if ((profile.insuranceDaysLeft ?: 999) <= 30) palette.danger else palette.accent,
                    palette = palette,
                    modifier = Modifier.weight(1f).bubbleClickable { onEditInsuranceDate() }
                )
            }
        }

        // V15.38.0 移除鸡肋的「快捷操作与日期设置」，升级为实用「更多爱车档案 + 保养/加油记录本」
        val extraCtx = androidx.compose.ui.platform.LocalContext.current
        val extraPrefs = remember(extraCtx) {
            extraCtx.applicationContext.getSharedPreferences("xyl_extra_car_profile", android.content.Context.MODE_PRIVATE)
        }
        var plateNo by remember { mutableStateOf(extraPrefs.getString("plate_no", "未填写") ?: "未填写") }
        var carColor by remember { mutableStateOf(extraPrefs.getString("car_color", "珍珠白") ?: "珍珠白") }
        var carTrim by remember { mutableStateOf(extraPrefs.getString("car_trim", "星越L 2021 尊贵型") ?: "星越L 2021 尊贵型") }
        var tireNote by remember { mutableStateOf(extraPrefs.getString("tire_note", "未记录") ?: "未记录") }
        var editingFieldKey by remember { mutableStateOf<String?>(null) }
        var editingFieldLabel by remember { mutableStateOf("") }
        var editingFieldValue by remember { mutableStateOf("") }

        var recordsRaw by remember { mutableStateOf(extraPrefs.getString("care_records_v1", "") ?: "") }
        var showAddRecord by remember { mutableStateOf(false) }
        var recType by remember { mutableStateOf("保养") }
        var recCost by remember { mutableStateOf("") }
        var recNote by remember { mutableStateOf("") }

        val recordItems = remember(recordsRaw) {
            recordsRaw.split(";;").mapNotNull { entry ->
                val p = entry.split("|")
                if (p.size >= 4) p else null
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("爱车扩展档案", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("点击任意项即可编辑", fontSize = 10.sp, color = palette.textSecondary)
            }
            val metaItems = listOf(
                Triple("plate_no", "车牌号", plateNo),
                Triple("car_trim", "车型版本", carTrim),
                Triple("car_color", "车身颜色", carColor),
                Triple("tire_note", "轮胎/电瓶", tireNote)
            )
            metaItems.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (k, label, value) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.bgCard)
                                .border(1.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .bubbleClickable {
                                    editingFieldKey = k
                                    editingFieldLabel = label
                                    editingFieldValue = if (value == "未填写" || value == "未记录") "" else value
                                }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(label, fontSize = 10.sp, color = palette.textSecondary)
                            Text(
                                value,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (editingFieldKey != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bgCard)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "正在编辑：$editingFieldLabel",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgPanel)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = editingFieldValue,
                                onValueChange = { editingFieldValue = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = palette.textPrimary, fontSize = 12.5.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (editingFieldValue.isEmpty()) Text("请输入$editingFieldLabel", color = palette.textSecondary.copy(alpha = 0.7f), fontSize = 11.5.sp)
                                    inner()
                                }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .widthIn(min = 66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accent)
                                .bubbleClickable {
                                    val k = editingFieldKey!!
                                    val v = editingFieldValue.trim().ifBlank { if (k == "tire_note") "未记录" else "未填写" }
                                    extraPrefs.edit().putString(k, v).apply()
                                    when (k) {
                                        "plate_no" -> plateNo = v
                                        "car_trim" -> carTrim = v
                                        "car_color" -> carColor = v
                                        "tire_note" -> tireNote = v
                                    }
                                    editingFieldKey = null
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("保存", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .widthIn(min = 66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgPanel)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .bubbleClickable { editingFieldKey = null }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("取消", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                .background(palette.bgPanel)
                .border(1.dp, palette.border, RoundedCornerShape(palette.cardCornerDp.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("养护 / 加油 / 维修记录", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.bgCard)
                            .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                            .bubbleClickable { onMarkMaintenanceDone() }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) { Text("刚保养 +1万km", color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accent)
                            .bubbleClickable { showAddRecord = !showAddRecord }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text(if (showAddRecord) "收起" else "+ 记一笔", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                }
            }

            if (showAddRecord) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bgCard)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("保养", "加油", "维修", "换胎").forEach { t ->
                            val sel = recType == t
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accent else palette.bgPanel)
                                    .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                    .bubbleClickable { recType = t }
                                    .padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) { Text(t, color = if (sel) Color.White else palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.weight(0.7f).clip(RoundedCornerShape(8.dp)).background(palette.bgPanel).border(1.dp, palette.border, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = recCost,
                                onValueChange = { recCost = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = palette.textPrimary, fontSize = 11.5.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (recCost.isEmpty()) Text("金额(元)", color = palette.textSecondary.copy(alpha = 0.7f), fontSize = 10.5.sp)
                                    inner()
                                }
                            )
                        }
                        Box(
                            modifier = Modifier.weight(1.3f).clip(RoundedCornerShape(8.dp)).background(palette.bgPanel).border(1.dp, palette.border, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = recNote,
                                onValueChange = { recNote = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = palette.textPrimary, fontSize = 11.5.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (recNote.isEmpty()) Text("备注（如：换机油机滤）", color = palette.textSecondary.copy(alpha = 0.7f), fontSize = 10.5.sp)
                                    inner()
                                }
                            )
                        }
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(palette.accent).bubbleClickable {
                                val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
                                val safeNote = recNote.replace("|", " ").replace(";", " ").trim().ifBlank { "${displayOdo} km" }
                                val safeCost = recCost.replace("|", "").replace(";", "").trim().ifBlank { "--" }
                                val entry = "$today|$recType|$safeCost|$safeNote"
                                val next = (listOf(entry) + recordsRaw.split(";;").filter { it.isNotBlank() }).take(20).joinToString(";;")
                                recordsRaw = next
                                extraPrefs.edit().putString("care_records_v1", next).apply()
                                recCost = ""
                                recNote = ""
                                showAddRecord = false
                            }.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text("保存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            if (recordItems.isEmpty()) {
                Text("暂无记录，点右上角「+ 记一笔」即可登记每次保养、加油或维修", color = palette.textSecondary, fontSize = 11.sp)
            } else {
                recordItems.forEachIndexed { idx, p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bgCard)
                            .border(1.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${p[1]} · ${p[3]}", color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p[0], color = palette.textSecondary, fontSize = 9.5.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (p[2] == "--") "--" else "¥${p[2]}", color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "删",
                                color = palette.textSecondary,
                                fontSize = 10.sp,
                                modifier = Modifier.bubbleClickable {
                                    val mutable = recordsRaw.split(";;").filter { it.isNotBlank() }.toMutableList()
                                    if (idx in mutable.indices) {
                                        mutable.removeAt(idx)
                                        val next = mutable.joinToString(";;")
                                        recordsRaw = next
                                        extraPrefs.edit().putString("care_records_v1", next).apply()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** V13.0 应用内居中遮罩年月日选择器（绝不用系统 Dialog） */
@Composable
fun ProfileDatePickerOverlay(
    title: String,
    subtitle: String,
    initialDate: String,
    palette: CockpitPalette,
    onConfirm: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val parts = initialDate.split("-")
    var year by remember { mutableIntStateOf(parts.getOrNull(0)?.toIntOrNull() ?: 2026) }
    var month by remember { mutableIntStateOf(parts.getOrNull(1)?.toIntOrNull() ?: 6) }
    var day by remember { mutableIntStateOf(parts.getOrNull(2)?.toIntOrNull() ?: 15) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.56f)
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.modalBg)
                .border(1.5.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.modalTextPrimary)
            Text(subtitle, fontSize = 11.5.sp, color = palette.modalTextSecondary)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateStepperBox("年份", "${year}年", palette, Modifier.weight(1.2f), { year = (year - 1).coerceIn(2020, 2035) }, { year = (year + 1).coerceIn(2020, 2035) })
                DateStepperBox("月份", "${month}月", palette, Modifier.weight(1f), { month = if (month <= 1) 12 else month - 1 }, { month = if (month >= 12) 1 else month + 1 })
                DateStepperBox("日期", "${day}日", palette, Modifier.weight(1f), { day = if (day <= 1) 28 else day - 1 }, { day = if (day >= 28) 1 else day + 1 })
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.modalItemBg)
                        .bubbleClickable { onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text("取消", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.modalTextPrimary)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.accent)
                        .bubbleClickable { onConfirm(year, month, day) }
                        .padding(horizontal = 18.dp, vertical = 7.dp)
                ) {
                    Text("保存日期", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun DateStepperBox(
    label: String,
    valueText: String,
    palette: CockpitPalette,
    modifier: Modifier,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.modalItemBg)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, fontSize = 10.5.sp, color = palette.modalTextSecondary)
        Text(valueText, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.size(30.dp).clip(CircleShape).background(palette.bgCard).bubbleClickable { onMinus() },
                contentAlignment = Alignment.Center
            ) { Text("−", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary) }
            Box(
                modifier = Modifier.size(30.dp).clip(CircleShape).background(palette.accentSoft).bubbleClickable { onPlus() },
                contentAlignment = Alignment.Center
            ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.accent) }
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
            .bubbleClickable { onClick() },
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060A))
            .clickable(enabled = false) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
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
                        .bubbleClickable { onToggleChime() }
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
                        .bubbleClickable { onExit() }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    Text("退出小憩", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

data class PermissionCheckItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val granted: Boolean,
    val adbActionLabel: String = "ADB 一键授权"
)

/**
 * 权限自检中心：针对吉利车机 Android 9 屏蔽原生设置入口的痛点，
 * 直观展示各项权限状态，并支持通过本机 ADB 一键静默授权！
 */
@Composable
fun PermissionCheckCenterDialog(
    palette: CockpitPalette,
    adbConnected: Boolean,
    items: List<PermissionCheckItem>,
    onGrantViaAdb: (String) -> Unit,
    onOpenFallback: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    var autoCloseTick by remember { mutableIntStateOf(0) }
    var remainSec by remember(autoCloseTick) { mutableIntStateOf(5) }
    LaunchedEffect(autoCloseTick) {
        remainSec = 5
        while (remainSec > 0) {
            kotlinx.coroutines.delay(1000L)
            remainSec -= 1
        }
        onDismiss()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.80f)
                .widthIn(max = 840.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.modalBg)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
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
                        text = "权限自检与 ADB 一键授权中心",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.modalTextPrimary
                    )
                    Text(
                        text = if (adbConnected) "本机 ADB 已连接 · 可直接点击右侧按钮静默授权（绕过车机阉割入口）" else "未连接本机 ADB · 请先连接 127.0.0.1:5555 或尝试原生入口",
                        fontSize = 11.sp,
                        color = if (adbConnected) palette.green else palette.orange
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.modalItemBg)
                            .bubbleClickable { autoCloseTick++; onRefresh() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("重新检测", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.modalTextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.danger)
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("关闭 (${remainSec}s) ✕", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.modalItemBg)
                            .border(1.dp, if (item.granted) palette.green.copy(alpha = 0.45f) else palette.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (item.granted) "✅" else "❌",
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = item.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.modalTextPrimary
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (item.granted) palette.greenSoft else palette.dangerSoft)
                                        .padding(horizontal = 7.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = if (item.granted) "已授权" else "未授权",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.granted) palette.green else palette.danger
                                    )
                                }
                            }
                            Text(
                                text = item.subtitle,
                                fontSize = 11.sp,
                                color = palette.modalTextSecondary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (adbConnected && !item.granted && item.id != "adb") {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.accent)
                                        .bubbleClickable { onGrantViaAdb(item.id) }
                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Text(item.adbActionLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                            if (!item.granted) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.bgCard)
                                        .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { onOpenFallback(item.id) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (item.id == "adb") "重连 ADB" else "系统入口",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.modalTextPrimary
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

@Composable
private fun TpmsCornerBadge(
    label: String,
    pressure: String,
    temp: String,
    palette: CockpitPalette
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = palette.textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        Text(pressure, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        Text(temp, color = palette.accent, fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
    }
}

/** 车内/车外温度胶囊（用于空调温控总控台顶栏） */
@Composable
fun CabinTempChip(
    isOutdoor: Boolean,
    tempC: Float?,
    bgCard: Color,
    border: Color,
    textSecondary: Color
) {
    val label = if (isOutdoor) "车外" else "车内"
    val valueText = tempC?.let { String.format(java.util.Locale.US, "%.1f°C", it) } ?: "--"
    val dotCol = if (isOutdoor) Color(0xFF38BDF8) else Color(0xFF22C55E)
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(50))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(50))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotCol)
        )
        Text(
            text = "$label $valueText",
            color = textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
