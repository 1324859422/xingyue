package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.bridge.MediaNowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * V15.7.0 旗舰暗夜玻璃音乐剧场（彻底修复滑块拖动失灵 + 重塑高颜值播控与布局）：
 * 1. 进度条 & 音量条改用单通道 awaitEachGesture（awaitFirstDown + drag），点击即定位、拖动零死区零冲突
 * 2. 彻底移除丑陋绿黑套娃边框，采用深邃磨砂暗夜渐变 + 呼吸氛围光斑 + 大触控区高质感玻璃圆键
 * 3. 右侧 64% 影院级 36sp 超大动态歌词 + 底部 42dp 高触控热区丝滑进度条
 */
@Composable
fun MusicDetailOverlay(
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
    onSeekTo: (positionMs: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    fun requestDismiss() {
        if (closing) return
        closing = true
        shown = false
        scope.launch {
            delay(170L)
            onDismiss()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "music_overlay_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(180),
        label = "music_overlay_alpha"
    )

    // 唱片匀速旋转
    val infinite = rememberInfiniteTransition(label = "vinyl_spin_v157")
    val spinDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_deg"
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    // ── 进度条状态（带本地预览 + 1.2s 防回弹锁定）──
    val latestDurationMs by rememberUpdatedState(nowPlaying.durationMs)
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    var livePosMs by remember { mutableLongStateOf(nowPlaying.positionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }
    var seekHoldUntilMs by remember { mutableLongStateOf(0L) }
    var progressWidthPx by remember { mutableIntStateOf(600) }

    // ── 音量条状态（带本地即时拖动预览 + 60ms 节流同步）──
    val latestOnVolumeSet by rememberUpdatedState(onVolumeSet)
    var isDraggingVol by remember { mutableStateOf(false) }
    var volPreviewPct by remember { mutableIntStateOf(volumePercent) }
    var volHoldUntilMs by remember { mutableLongStateOf(0L) }
    var volTrackWidthPx by remember { mutableIntStateOf(260) }
    var lastVolEmitMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(volumePercent) {
        if (!isDraggingVol && System.currentTimeMillis() >= volHoldUntilMs) {
            volPreviewPct = volumePercent
        }
    }
    LaunchedEffect(nowPlaying.positionMs, nowPlaying.updatedAtMs, nowPlaying.title) {
        if (!isSeeking && System.currentTimeMillis() >= seekHoldUntilMs) {
            livePosMs = nowPlaying.positionMs
        }
    }
    LaunchedEffect(isPlaying, nowPlaying.durationMs, isSeeking) {
        while (isPlaying && !isSeeking && nowPlaying.durationMs > 0L) {
            delay(400L)
            if (!isSeeking && livePosMs < nowPlaying.durationMs) {
                livePosMs = (livePosMs + 400L).coerceAtMost(nowPlaying.durationMs)
            }
        }
    }

    val displayPosMs = if (isSeeking) seekPreviewMs else livePosMs
    val effectiveDuration = if (nowPlaying.durationMs > 0L) nowPlaying.durationMs else 240_000L
    val progressFrac = (displayPosMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
    val displayVolPct = if (isDraggingVol) volPreviewPct else volumePercent.coerceIn(0, 100)

    val hasLiveLyric = nowPlaying.lastLyricAtMs > 0L ||
        (nowPlaying.lyricCurrent.isNotBlank() && !nowPlaying.lyricCurrent.contains("等待"))

    val accentColor = palette.accent
    val lyricHighlight = Color(0xFFFFFFFF)
    val glassSurface = Color.White.copy(alpha = 0.08f)
    val glassBorder = Color.White.copy(alpha = 0.14f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f * panelAlpha))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!down.isConsumed) {
                        requestDismiss()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val isCompact = LocalCompactLayout.current
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(if (isCompact) 0.90f else 0.92f)
                .widthIn(max = 1680.dp)
                .heightIn(max = if (isCompact) 860.dp else 640.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF0C1220),
                            Color(0xFF131D31),
                            Color(0xFF0A0F1A)
                        )
                    )
                )
                .border(1.dp, glassBorder, RoundedCornerShape(30.dp))
                // 仅在卡片空白处消费 down，绝不抢占子控件的滑动手势
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                    }
                }
        ) {
            // 柔和氛围呼吸光斑背景
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accentColor.copy(alpha = 0.22f * glowPulse), Color.Transparent),
                        center = Offset(size.width * 0.20f, size.height * 0.36f),
                        radius = size.height * 0.68f
                    ),
                    radius = size.height * 0.68f,
                    center = Offset(size.width * 0.20f, size.height * 0.36f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF38BDF8).copy(alpha = 0.14f * glowPulse), Color.Transparent),
                        center = Offset(size.width * 0.80f, size.height * 0.64f),
                        radius = size.height * 0.62f
                    ),
                    radius = size.height * 0.62f,
                    center = Offset(size.width * 0.80f, size.height * 0.64f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isCompact) 18.dp else 30.dp, vertical = if (isCompact) 14.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ── 顶部极简标题栏 ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isPlaying) Color(0xFF34C759) else Color(0xFF94A3B8))
                        )
                        Text(
                            text = if (hasLiveLyric) "沉浸歌词 · ${nowPlaying.sourceName}" else "车机音乐剧场 · ${nowPlaying.sourceName}",
                            color = Color(0xFFE2E8F0),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(glassSurface)
                            .border(1.dp, glassBorder, RoundedCornerShape(999.dp))
                            .bubbleClickable { requestDismiss() }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "收起 ✕",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // ── 左侧：高质感唱片 + 歌名 + 大触控播控键 + 可拖动音量条 + 音源快切 ──
                val leftHubPanel: @Composable (Modifier) -> Unit = { panelMod ->
                    Column(
                        modifier = panelMod,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 高质感黑胶唱片
                            Box(
                                modifier = Modifier
                                    .size(if (isCompact) 118.dp else 142.dp)
                                    .graphicsLayer { rotationZ = if (isPlaying) spinDeg else 0f }
                                    .clip(CircleShape)
                                    .background(
                                        Brush.sweepGradient(
                                            listOf(
                                                Color(0xFF182234),
                                                Color(0xFF2B3A55),
                                                Color(0xFF0E1525),
                                                accentColor.copy(alpha = 0.45f),
                                                Color(0xFF182234)
                                            )
                                        )
                                    )
                                    .border(2.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val c = Offset(size.width / 2f, size.height / 2f)
                                    val r = size.minDimension / 2f
                                    listOf(0.86f, 0.74f, 0.62f, 0.50f).forEach { frac ->
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.11f),
                                            radius = r * frac,
                                            center = c,
                                            style = Stroke(width = 1.2f)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(listOf(accentColor, Color(0xFF38BDF8)))
                                        )
                                        .border(3.dp, Color(0xFF0C1220), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0C1220))
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = nowPlaying.title.ifBlank { "等待播放音乐" },
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = nowPlaying.artist.ifBlank { nowPlaying.sourceName },
                                    color = Color(0xFF94A3B8),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // 大触控区高质感播控圆键
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(glassSurface)
                                    .border(1.dp, glassBorder, CircleShape)
                                    .bubbleClickable { onPrev() },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(20.dp)) {
                                    val w = size.width; val h = size.height
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(w * 0.14f, h * 0.18f),
                                        size = Size(w * 0.14f, h * 0.64f),
                                        cornerRadius = CornerRadius(3f, 3f)
                                    )
                                    val tri = Path().apply {
                                        moveTo(w * 0.84f, h * 0.18f)
                                        lineTo(w * 0.34f, h * 0.50f)
                                        lineTo(w * 0.84f, h * 0.82f)
                                        close()
                                    }
                                    drawPath(tri, color = Color.White)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(Color.White, Color(0xFFE2E8F0)))
                                    )
                                    .bubbleClickable { onPlayPause() },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(26.dp)) {
                                    val w = size.width; val h = size.height
                                    if (isPlaying) {
                                        drawRoundRect(
                                            color = Color(0xFF0F172A),
                                            topLeft = Offset(w * 0.22f, h * 0.16f),
                                            size = Size(w * 0.20f, h * 0.68f),
                                            cornerRadius = CornerRadius(5f, 5f)
                                        )
                                        drawRoundRect(
                                            color = Color(0xFF0F172A),
                                            topLeft = Offset(w * 0.58f, h * 0.16f),
                                            size = Size(w * 0.20f, h * 0.68f),
                                            cornerRadius = CornerRadius(5f, 5f)
                                        )
                                    } else {
                                        val tri = Path().apply {
                                            moveTo(w * 0.28f, h * 0.14f)
                                            lineTo(w * 0.86f, h * 0.50f)
                                            lineTo(w * 0.28f, h * 0.86f)
                                            close()
                                        }
                                        drawPath(tri, color = Color(0xFF0F172A))
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(glassSurface)
                                    .border(1.dp, glassBorder, CircleShape)
                                    .bubbleClickable { onNext() },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(20.dp)) {
                                    val w = size.width; val h = size.height
                                    val tri = Path().apply {
                                        moveTo(w * 0.16f, h * 0.18f)
                                        lineTo(w * 0.66f, h * 0.50f)
                                        lineTo(w * 0.16f, h * 0.82f)
                                        close()
                                    }
                                    drawPath(tri, color = Color.White)
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(w * 0.72f, h * 0.18f),
                                        size = Size(w * 0.14f, h * 0.64f),
                                        cornerRadius = CornerRadius(3f, 3f)
                                    )
                                }
                            }
                        }

                        // ── 单通道丝滑可拖动音量条（点击即定位 + 拖动实时同步）──
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(glassSurface)
                                .border(1.dp, glassBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .bubbleClickable { onVolumeStep(-7) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("−", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.Black.copy(alpha = 0.30f))
                                    .onSizeChanged { if (it.width > 0) volTrackWidthPx = it.width }
                                    .pointerInput(Unit) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            isDraggingVol = true
                                            fun updateVol(x: Float, forceEmit: Boolean) {
                                                val ratio = (x / volTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                                val pct = (ratio * 100f).toInt()
                                                volPreviewPct = pct
                                                val now = System.currentTimeMillis()
                                                if (forceEmit || now - lastVolEmitMs >= 55L) {
                                                    lastVolEmitMs = now
                                                    latestOnVolumeSet(pct)
                                                }
                                            }
                                            updateVol(down.position.x, forceEmit = true)
                                            drag(down.id) { change ->
                                                change.consume()
                                                updateVol(change.position.x, forceEmit = false)
                                            }
                                            volHoldUntilMs = System.currentTimeMillis() + 650L
                                            latestOnVolumeSet(volPreviewPct)
                                            isDraggingVol = false
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val frac = (displayVolPct / 100f).coerceIn(0.06f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(frac)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            Brush.horizontalGradient(listOf(accentColor, Color(0xFF38BDF8)))
                                        )
                                )
                                Text(
                                    text = "音量 $displayVolPct%",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .bubbleClickable { onVolumeStep(+7) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // 底部精简音源切换条
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            musicApps.forEach { app ->
                                val isSel = app.label == selectedSource
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isSel) accentColor else glassSurface)
                                        .border(1.dp, if (isSel) accentColor else glassBorder, RoundedCornerShape(999.dp))
                                        .bubbleClickable { onSelectSource(app.label, app.packageName) }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    AppMiniIcon(icon = app.icon, sizeDp = 15)
                                    Text(
                                        text = app.label,
                                        color = if (isSel) Color.White else Color(0xFFD5E1F2),
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // ── 右侧 64%：影院级 36sp 超大动态歌词 + 42dp 高触控热区丝滑进度条 ──
                val rightCinemaLyricPanel: @Composable (Modifier) -> Unit = { panelMod ->
                    Column(
                        modifier = panelMod,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = if (isCompact) 4.dp else 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = Triple(nowPlaying.lyricPrev, nowPlaying.lyricCurrent, nowPlaying.lyricNext),
                                transitionSpec = {
                                    (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                                        (fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 6 })
                                },
                                label = "cinema_lyric_stage_v157",
                                modifier = Modifier.fillMaxWidth()
                            ) { (prevLine, curLine, nextLine) ->
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = if (isCompact) Alignment.CenterHorizontally else Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    Text(
                                        text = prevLine.ifBlank { " " },
                                        color = Color.White.copy(alpha = 0.34f),
                                        fontSize = if (isCompact) 15.sp else 20.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = if (isCompact) TextAlign.Center else TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = curLine.ifBlank { "等待歌词同步..." },
                                        color = lyricHighlight,
                                        fontSize = if (isCompact) 24.sp else 36.sp,
                                        fontWeight = FontWeight.Black,
                                        lineHeight = if (isCompact) 32.sp else 48.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = if (isCompact) TextAlign.Center else TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = nextLine.ifBlank { " " },
                                        color = Color.White.copy(alpha = 0.56f),
                                        fontSize = if (isCompact) 16.sp else 21.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = if (isCompact) TextAlign.Center else TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        // 单通道丝滑跟手进度条（42dp 高触控区，点击/拖动零死区）
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isCompact) 0.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val knobScale by animateFloatAsState(
                                targetValue = if (isSeeking) 1.5f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                                label = "music_knob_scale_v157"
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .onSizeChanged { if (it.width > 0) progressWidthPx = it.width }
                                    .pointerInput(Unit) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            val dur = latestDurationMs
                                            if (dur <= 0L) return@awaitEachGesture
                                            isSeeking = true
                                            fun calcTarget(x: Float): Long {
                                                val ratio = (x / progressWidthPx.toFloat()).coerceIn(0f, 1f)
                                                return (dur * ratio).toLong()
                                            }
                                            seekPreviewMs = calcTarget(down.position.x)
                                            drag(down.id) { change ->
                                                change.consume()
                                                seekPreviewMs = calcTarget(change.position.x)
                                            }
                                            livePosMs = seekPreviewMs
                                            seekHoldUntilMs = System.currentTimeMillis() + 1200L
                                            latestOnSeekTo(seekPreviewMs)
                                            isSeeking = false
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cy = size.height / 2f
                                    val trackH = if (isSeeking) 9.dp.toPx() else 6.dp.toPx()
                                    val fillW = (size.width * progressFrac).coerceIn(0f, size.width)
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.16f),
                                        topLeft = Offset(0f, cy - trackH / 2f),
                                        size = Size(size.width, trackH),
                                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                    )
                                    if (fillW > 1f) {
                                        drawRoundRect(
                                            brush = Brush.horizontalGradient(listOf(accentColor, Color(0xFF38BDF8))),
                                            topLeft = Offset(0f, cy - trackH / 2f),
                                            size = Size(fillW, trackH),
                                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                        )
                                    }
                                    val knobR = 7.dp.toPx() * knobScale
                                    drawCircle(
                                        color = Color(0xFF38BDF8).copy(alpha = if (isSeeking) 0.36f else 0.18f),
                                        radius = knobR * 1.85f,
                                        center = Offset(fillW, cy)
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = knobR,
                                        center = Offset(fillW, cy)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatDurationMs(displayPosMs),
                                    color = if (isSeeking) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSeeking) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = if (nowPlaying.durationMs > 0L) formatDurationMs(nowPlaying.durationMs) else "--:--",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (isCompact) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        leftHubPanel(Modifier.fillMaxWidth())
                        rightCinemaLyricPanel(Modifier.fillMaxWidth().heightIn(min = 210.dp))
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        leftHubPanel(Modifier.weight(0.36f).fillMaxHeight())
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight(0.76f)
                                .background(glassBorder)
                        )
                        rightCinemaLyricPanel(Modifier.weight(0.64f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format("%02d:%02d", min, sec)
}
