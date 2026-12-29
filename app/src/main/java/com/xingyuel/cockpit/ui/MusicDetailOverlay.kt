package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
 * V15.6.0 旗舰宽屏无边框沉浸音乐剧场（1920×720 超宽屏专属优化，纯应用内渲染）：
 * - 铺满 95% 宽屏（最大 1680dp），彻底消除左右大黑边
 * - 去除繁杂“框套框”，无边框玻璃氛围渐变底
 * - 左侧 35%：旋转黑胶唱片 + 歌名/歌手 + 播控 + 实时同步音量条 + 音源快切
 * - 右侧 65%：Apple Music / 小米车机风格 36sp 超大影院级动态歌词 + 丝滑进度条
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
            delay(180L)
            onDismiss()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "music_overlay_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 190),
        label = "music_overlay_alpha"
    )

    // 唱片旋转动画
    val infinite = rememberInfiniteTransition(label = "vinyl_spin")
    val spinDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_deg"
    )

    // 进度条跟手拖动 + 防回弹锁定（950ms）
    var livePosMs by remember { mutableLongStateOf(nowPlaying.positionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }
    var seekHoldUntilMs by remember { mutableLongStateOf(0L) }
    var progressWidthPx by remember { mutableIntStateOf(400) }
    var volTrackWidthPx by remember { mutableIntStateOf(240) }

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
    val progressFrac = if (nowPlaying.durationMs > 0L) {
        (displayPosMs.toFloat() / nowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (isPlaying) 0.35f else 0f

    // 修复「等待歌词」误判：只要拿到真实歌词文本即视为实时歌词同步中
    val hasLiveLyric = nowPlaying.lastLyricAtMs > 0L ||
        (nowPlaying.lyricCurrent.isNotBlank() && !nowPlaying.lyricCurrent.contains("等待"))

    val isLightMediaText = palette.mediaTextPrimary == Color.White
    val mediaChipBg = if (isLightMediaText) Color.White.copy(alpha = 0.10f) else palette.mediaBtnBg
    val mediaBtnSurface = if (isLightMediaText) Color.White.copy(alpha = 0.12f) else palette.mediaBtnBg
    val mediaOutline = if (isLightMediaText) Color.White.copy(alpha = 0.20f) else palette.border.copy(alpha = 0.6f)
    val mediaTrackBg = if (isLightMediaText) Color.White.copy(alpha = 0.16f) else palette.mediaBtnBg

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        val isCompact = LocalCompactLayout.current
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.95f else 0.95f)
                .fillMaxHeight(if (isCompact) 0.90f else 0.92f)
                .widthIn(max = 1680.dp)
                .heightIn(max = if (isCompact) 840.dp else 640.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(28.dp))
                .background(palette.mediaCardBrush)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (isLightMediaText) 0.22f else 0.03f),
                            Color.Black.copy(alpha = if (isLightMediaText) 0.36f else 0.06f)
                        )
                    )
                )
                .border(1.dp, mediaOutline, RoundedCornerShape(28.dp))
                .noRippleClickable {}
                .padding(horizontal = if (isCompact) 18.dp else 28.dp, vertical = if (isCompact) 14.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 12.dp)
        ) {
            // 顶部极简栏：来源状态 + 收起按钮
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
                            .background(if (isPlaying) Color(0xFF34C759) else palette.mediaTextSecondary)
                    )
                    Text(
                        text = if (hasLiveLyric) "沉浸歌词 · ${nowPlaying.sourceName}" else "车机音乐中心 · ${nowPlaying.sourceName}",
                        color = palette.mediaTextPrimary.copy(alpha = 0.90f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(mediaChipBg)
                        .border(1.dp, mediaOutline, RoundedCornerShape(999.dp))
                        .bubbleClickable { requestDismiss() }
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "收起 ✕",
                        color = palette.mediaTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 左侧：极简无框唱片 + 歌名歌手 + 播控 + 音量条 + 音源快切
            val leftHubPanel: @Composable (Modifier) -> Unit = { panelMod ->
                Column(
                    modifier = panelMod,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 黑胶唱片 + 歌名歌手
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isCompact) 116.dp else 136.dp)
                                .graphicsLayer { rotationZ = if (isPlaying) spinDeg else 0f }
                                .clip(CircleShape)
                                .background(
                                    Brush.sweepGradient(
                                        listOf(
                                            Color(0xFF141B29),
                                            palette.accent.copy(alpha = 0.55f),
                                            Color(0xFF0B101B),
                                            palette.accent.copy(alpha = 0.35f),
                                            Color(0xFF141B29)
                                        )
                                    )
                                )
                                .border(2.dp, palette.accent.copy(alpha = if (isPlaying) 0.85f else 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val c = Offset(size.width / 2f, size.height / 2f)
                                val r = size.minDimension / 2f
                                listOf(0.84f, 0.72f, 0.60f, 0.48f).forEach { frac ->
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.12f),
                                        radius = r * frac,
                                        center = c,
                                        style = Stroke(width = 1.2f)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                                    .border(3.dp, Color(0xFF0C1220), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0C1220))
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = nowPlaying.title,
                                color = palette.mediaTextPrimary,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = nowPlaying.artist.ifBlank { nowPlaying.sourceName },
                                color = palette.mediaTextSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // 精致圆形播控按钮（上一首 / 播放暂停 / 下一首）
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(mediaBtnSurface)
                                .border(1.dp, mediaOutline, CircleShape)
                                .bubbleClickable { onPrev() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(19.dp)) {
                                val w = size.width; val h = size.height
                                drawRoundRect(
                                    color = palette.mediaTextPrimary,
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
                                drawPath(tri, color = palette.mediaTextPrimary)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(palette.accent, palette.mediaLyricActive)
                                    )
                                )
                                .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                .bubbleClickable { onPlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(24.dp)) {
                                val w = size.width; val h = size.height
                                if (isPlaying) {
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(w * 0.22f, h * 0.16f),
                                        size = Size(w * 0.20f, h * 0.68f),
                                        cornerRadius = CornerRadius(5f, 5f)
                                    )
                                    drawRoundRect(
                                        color = Color.White,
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
                                    drawPath(tri, color = Color.White)
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(mediaBtnSurface)
                                .border(1.dp, mediaOutline, CircleShape)
                                .bubbleClickable { onNext() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(19.dp)) {
                                val w = size.width; val h = size.height
                                val tri = Path().apply {
                                    moveTo(w * 0.16f, h * 0.18f)
                                    lineTo(w * 0.66f, h * 0.50f)
                                    lineTo(w * 0.16f, h * 0.82f)
                                    close()
                                }
                                drawPath(tri, color = palette.mediaTextPrimary)
                                drawRoundRect(
                                    color = palette.mediaTextPrimary,
                                    topLeft = Offset(w * 0.72f, h * 0.18f),
                                    size = Size(w * 0.14f, h * 0.64f),
                                    cornerRadius = CornerRadius(3f, 3f)
                                )
                            }
                        }
                    }

                    // 实时同步音量胶囊条
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(mediaChipBg)
                            .border(1.dp, mediaOutline, RoundedCornerShape(999.dp))
                            .padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(mediaBtnSurface)
                                .bubbleClickable { onVolumeStep(-7) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("−", color = palette.mediaTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black.copy(alpha = 0.22f))
                                .onSizeChanged { if (it.width > 0) volTrackWidthPx = it.width }
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        val ratio = (offset.x / volTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                        onVolumeSet((ratio * 100f).toInt())
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        val ratio = (change.position.x / volTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                        onVolumeSet((ratio * 100f).toInt())
                                    }
                                },
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val frac = (volumePercent.coerceIn(0, 100)) / 100f
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(frac.coerceAtLeast(0.05f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.volFillBrush)
                            )
                            Text(
                                text = "音量 $volumePercent%",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(mediaBtnSurface)
                                .bubbleClickable { onVolumeStep(+7) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", color = palette.mediaTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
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
                                    .background(if (isSel) palette.accent else mediaChipBg)
                                    .border(1.dp, if (isSel) palette.accent else mediaOutline, RoundedCornerShape(999.dp))
                                    .bubbleClickable { onSelectSource(app.label, app.packageName) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                AppMiniIcon(icon = app.icon, sizeDp = 15)
                                Text(
                                    text = app.label,
                                    color = if (isSel) Color.White else palette.mediaTextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 右侧 65%：纯无边框超大影院级动态歌词舞台 + 底部丝滑进度条
            val rightCinemaLyricPanel: @Composable (Modifier) -> Unit = { panelMod ->
                Column(
                    modifier = panelMod,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 无边框影院级三行动态歌词（36sp 超大高亮，完全舒展绝不裁切）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = if (isCompact) 4.dp else 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = Triple(nowPlaying.lyricPrev, nowPlaying.lyricCurrent, nowPlaying.lyricNext),
                            transitionSpec = {
                                (fadeIn(tween(260)) + slideInVertically(tween(280)) { it / 5 }) togetherWith
                                    (fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 5 })
                            },
                            label = "cinema_lyric_stage",
                            modifier = Modifier.fillMaxWidth()
                        ) { (prevLine, curLine, nextLine) ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (isCompact) Alignment.CenterHorizontally else Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                Text(
                                    text = prevLine.ifBlank { " " },
                                    color = palette.mediaTextSecondary.copy(alpha = 0.42f),
                                    fontSize = if (isCompact) 15.sp else 20.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = if (isCompact) TextAlign.Center else TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text(
                                    text = curLine.ifBlank { "等待歌词同步..." },
                                    color = palette.mediaLyricActive,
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
                                    color = palette.mediaTextSecondary.copy(alpha = 0.68f),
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

                    // 底部丝滑跟手进度条（32dp 触控热区 + 拖动锁定防回弹 + 发光圆珠）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isCompact) 0.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val knobScale by animateFloatAsState(
                            targetValue = if (isSeeking) 1.45f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            label = "music_knob_scale"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .onSizeChanged { if (it.width > 0) progressWidthPx = it.width }
                                .pointerInput(nowPlaying.durationMs) {
                                    detectTapGestures { offset ->
                                        if (nowPlaying.durationMs > 0L) {
                                            val ratio = (offset.x / progressWidthPx.toFloat()).coerceIn(0f, 1f)
                                            val target = (nowPlaying.durationMs * ratio).toLong()
                                            livePosMs = target
                                            seekHoldUntilMs = System.currentTimeMillis() + 950L
                                            onSeekTo(target)
                                        }
                                    }
                                }
                                .pointerInput(nowPlaying.durationMs) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            if (nowPlaying.durationMs > 0L) {
                                                isSeeking = true
                                                val ratio = (startOffset.x / progressWidthPx.toFloat()).coerceIn(0f, 1f)
                                                seekPreviewMs = (nowPlaying.durationMs * ratio).toLong()
                                            }
                                        },
                                        onDragEnd = {
                                            if (isSeeking && nowPlaying.durationMs > 0L) {
                                                livePosMs = seekPreviewMs
                                                seekHoldUntilMs = System.currentTimeMillis() + 950L
                                                onSeekTo(seekPreviewMs)
                                            }
                                            isSeeking = false
                                        },
                                        onDragCancel = { isSeeking = false },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            if (nowPlaying.durationMs > 0L) {
                                                val ratio = (change.position.x / progressWidthPx.toFloat()).coerceIn(0f, 1f)
                                                seekPreviewMs = (nowPlaying.durationMs * ratio).toLong()
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cy = size.height / 2f
                                val trackH = if (isSeeking) 8.dp.toPx() else 5.5.dp.toPx()
                                val fillW = (size.width * progressFrac).coerceIn(0f, size.width)
                                drawRoundRect(
                                    color = mediaTrackBg,
                                    topLeft = Offset(0f, cy - trackH / 2f),
                                    size = Size(size.width, trackH),
                                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                )
                                if (fillW > 1f) {
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            listOf(palette.accent, palette.mediaLyricActive)
                                        ),
                                        topLeft = Offset(0f, cy - trackH / 2f),
                                        size = Size(fillW, trackH),
                                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                    )
                                }
                                val knobR = 6.5.dp.toPx() * knobScale
                                drawCircle(
                                    color = palette.mediaLyricActive.copy(alpha = if (isSeeking) 0.34f else 0.18f),
                                    radius = knobR * 1.75f,
                                    center = Offset(fillW, cy)
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = knobR,
                                    center = Offset(fillW, cy)
                                )
                                drawCircle(
                                    color = palette.accent,
                                    radius = knobR * 0.45f,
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
                                color = if (isSeeking) palette.mediaLyricActive else palette.mediaTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSeeking) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = if (nowPlaying.durationMs > 0L) formatDurationMs(nowPlaying.durationMs) else "--:--",
                                color = palette.mediaTextSecondary,
                                fontSize = 11.5.sp,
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
                    rightCinemaLyricPanel(Modifier.fillMaxWidth().heightIn(min = 200.dp))
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    leftHubPanel(Modifier.weight(0.35f).fillMaxHeight())
                    // 极细竖向微光分割线（取代繁杂框线）
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight(0.76f)
                            .background(mediaOutline.copy(alpha = 0.55f))
                    )
                    rightCinemaLyricPanel(Modifier.weight(0.65f).fillMaxHeight())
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
