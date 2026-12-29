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
 * V13.5 沉浸式音乐大屏居中浮层（纯应用内渲染，绝不使用 Android Dialog）：
 * - 点击首页音乐卡片后从中心弹性平滑展开
 * - 左侧：黑胶旋转唱片 + 歌名/歌手 + 播放器快捷切换条
 * - 右侧：大号高亮多行歌词舞台 + 实时进度条 + 大尺寸矢量播控与横向音量条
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
    onSeekTo: (positionMs: Long) -> Unit = {},
    onDismiss: () -> Unit
) {
    var entered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    val animScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { entered = true }

    fun requestDismiss() {
        if (dismissing) return
        dismissing = true
        entered = false
        animScope.launch {
            delay(210L)
            onDismiss()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.86f,
        animationSpec = if (entered) {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(durationMillis = 200)
        },
        label = "music_overlay_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (entered) 220 else 190),
        label = "music_overlay_alpha"
    )

    // 播放中缓慢旋转黑胶唱片
    val inf = rememberInfiniteTransition(label = "vinyl_spin")
    val spinAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_deg"
    )

    var volTrackWidthPx by remember { mutableIntStateOf(240) }
    var progressTrackWidthPx by remember { mutableIntStateOf(360) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekTargetMs by remember { mutableLongStateOf(0L) }
    var seekHoldUntilMs by remember { mutableLongStateOf(0L) }
    var livePosMs by remember { mutableLongStateOf(nowPlaying.positionMs) }

    LaunchedEffect(nowPlaying.positionMs, nowPlaying.updatedAtMs, nowPlaying.title) {
        val nowMs = System.currentTimeMillis()
        if (!isSeeking && nowMs >= seekHoldUntilMs) {
            livePosMs = nowPlaying.positionMs
        }
    }
    LaunchedEffect(isPlaying, nowPlaying.durationMs, isSeeking) {
        while (isPlaying && !isSeeking && nowPlaying.durationMs > 0L) {
            delay(500L)
            if (!isSeeking && livePosMs < nowPlaying.durationMs) {
                livePosMs = (livePosMs + 500L).coerceAtMost(nowPlaying.durationMs)
            }
        }
    }
    val displayPosMs = if (isSeeking) seekTargetMs else livePosMs
    val progressFrac = if (nowPlaying.durationMs > 0L) {
        (displayPosMs.toFloat() / nowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (isPlaying) 0.35f else 0f
    val hasLiveLyric = nowPlaying.lastLyricAtMs > 0L
    // 统一防配色冲突磨砂表面（白字彩色/深色卡片用深色半透明，浅色黑字卡片用主题浅底）
    val isLightMediaText = palette.mediaTextPrimary == Color.White
    val mediaChipBg = if (isLightMediaText) Color.Black.copy(alpha = 0.28f) else palette.mediaBtnBg
    val mediaPanelBg = if (isLightMediaText) Color.Black.copy(alpha = 0.24f) else palette.mediaBtnBg.copy(alpha = 0.90f)
    val mediaBtnSurface = if (isLightMediaText) Color.Black.copy(alpha = 0.26f) else palette.mediaBtnBg
    val mediaOutline = if (isLightMediaText) Color.White.copy(alpha = 0.28f) else palette.border.copy(alpha = 0.65f)
    val mediaTrackBg = if (isLightMediaText) Color.Black.copy(alpha = 0.28f) else palette.mediaBtnBg

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        val isCompact = LocalCompactLayout.current
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.94f else 0.88f)
                .fillMaxHeight(if (isCompact) 0.90f else 0.90f)
                .widthIn(max = 960.dp)
                .heightIn(max = if (isCompact) 820.dp else 580.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(26.dp))
                .background(palette.mediaCardBrush)
                .border(1.5.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(26.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 18.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 顶部栏：当前音源状态 + 收起按钮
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
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) Color(0xFF34C759) else palette.mediaTextSecondary.copy(alpha = 0.5f))
                    )
                    Text(
                        text = if (hasLiveLyric) "沉浸歌词 · ${nowPlaying.sourceName}" else "车机音乐中心 · ${nowPlaying.sourceName}",
                        color = palette.mediaTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(mediaChipBg)
                        .border(1.dp, mediaOutline, RoundedCornerShape(50))
                        .bubbleClickable { requestDismiss() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("收起 ✕", color = palette.mediaTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            val leftVinylPanel: @Composable (Modifier) -> Unit = { panelMod ->
                // ===== 左侧：旋转黑胶唱片 + 歌名/歌手 + 播放器切换条 =====
                Column(
                    modifier = panelMod
                        .clip(RoundedCornerShape(20.dp))
                        .background(mediaPanelBg)
                        .border(1.dp, mediaOutline, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                ) {
                    // 旋转黑胶唱片
                    Box(
                        modifier = Modifier
                            .size(126.dp)
                            .graphicsLayer { rotationZ = if (isPlaying) spinAngle else 0f },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            val c = Offset(size.width / 2f, size.height / 2f)
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color(0xFF141926),
                                        palette.accent.copy(alpha = 0.45f),
                                        Color(0xFF0E131E),
                                        palette.accent.copy(alpha = 0.30f),
                                        Color(0xFF141926)
                                    )
                                ),
                                radius = r,
                                center = c
                            )
                            // 唱片纹路
                            drawCircle(Color.White.copy(alpha = 0.10f), radius = r * 0.84f, center = c, style = Stroke(1.2f))
                            drawCircle(Color.White.copy(alpha = 0.08f), radius = r * 0.68f, center = c, style = Stroke(1.2f))
                            drawCircle(Color.White.copy(alpha = 0.08f), radius = r * 0.52f, center = c, style = Stroke(1.2f))
                            // 外圈高光环
                            drawCircle(palette.accent.copy(alpha = if (isPlaying) 0.85f else 0.35f), radius = r - 1.5f, center = c, style = Stroke(3f))
                            // 唱片内芯
                            drawCircle(palette.accent, radius = r * 0.30f, center = c)
                            drawCircle(Color(0xFF0E1420), radius = r * 0.10f, center = c)
                        }
                    }

                    // 歌名 + 歌手
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = nowPlaying.title,
                            color = palette.mediaTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = nowPlaying.artist.ifBlank { nowPlaying.sourceName },
                            color = palette.mediaTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    // 播放器直选胶囊条（横向滑动，绝不弹窗卡死）
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "一键切换播放器",
                            color = palette.mediaTextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            musicApps.forEach { app ->
                                val isSel = app.label == selectedSource
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isSel) palette.accent else mediaChipBg)
                                        .border(1.dp, if (isSel) palette.accent else mediaOutline, RoundedCornerShape(999.dp))
                                        .bubbleClickable { onSelectSource(app.label, app.packageName) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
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

            }
            val rightLyricsPanel: @Composable (Modifier) -> Unit = { panelMod ->
                // ===== 右侧：V15.5.0 沉浸式三行动态歌词剧场 + 进度条 + 播控 + 实时音量条 =====
                Column(
                    modifier = panelMod,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // V15.5.0 大号多行动态歌词剧场（绝不裁切，切句带顺滑上浮淡入）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isCompact) Modifier.heightIn(min = 152.dp) else Modifier.weight(1f).heightIn(min = 148.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        mediaPanelBg.copy(alpha = 0.88f),
                                        Color.Black.copy(alpha = if (isLightMediaText) 0.34f else 0.08f),
                                        mediaPanelBg.copy(alpha = 0.88f)
                                    )
                                )
                            )
                            .border(1.dp, mediaOutline, RoundedCornerShape(20.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // 右上角微标：实时歌词同步状态
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.mediaLyricActive.copy(alpha = if (hasLiveLyric) 0.16f else 0.08f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (hasLiveLyric) palette.mediaLyricActive else palette.mediaTextSecondary.copy(alpha = 0.5f))
                            )
                            Text(
                                text = if (hasLiveLyric) "♪ 实时歌词" else "等待歌词",
                                color = if (hasLiveLyric) palette.mediaLyricActive else palette.mediaTextSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AnimatedContent(
                            targetState = Triple(nowPlaying.lyricPrev, nowPlaying.lyricCurrent, nowPlaying.lyricNext),
                            transitionSpec = {
                                (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 5 }) togetherWith
                                    (fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 5 })
                            },
                            label = "overlay_lyric_stage",
                            modifier = Modifier.fillMaxWidth()
                        ) { (prevLine, curLine, nextLine) ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (prevLine.isNotBlank()) {
                                    Text(
                                        text = prevLine,
                                        color = palette.mediaTextSecondary.copy(alpha = 0.52f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.mediaLyricActive.copy(alpha = 0.13f))
                                        .border(1.dp, palette.mediaLyricActive.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = curLine.ifBlank { "等待网易云歌词同步..." },
                                        color = palette.mediaLyricActive,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.Black,
                                        lineHeight = 28.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                if (nextLine.isNotBlank()) {
                                    Text(
                                        text = nextLine,
                                        color = palette.mediaTextSecondary.copy(alpha = 0.80f),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    // V15.2.0 丝滑跟手播放进度条（32dp 大热区 + 拖动锁定防网易云回弹 + 发光滑块圆珠）
                    Column(
                        modifier = Modifier.fillMaxWidth(),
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
                                .onSizeChanged { if (it.width > 0) progressTrackWidthPx = it.width }
                                .pointerInput(nowPlaying.durationMs) {
                                    detectTapGestures { offset ->
                                        if (nowPlaying.durationMs > 0L) {
                                            val ratio = (offset.x / progressTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                            val target = (nowPlaying.durationMs * ratio).toLong()
                                            livePosMs = target
                                            seekHoldUntilMs = System.currentTimeMillis() + 950L
                                            onSeekTo(target)
                                        }
                                    }
                                }
                                .pointerInput(nowPlaying.durationMs) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { offset ->
                                            if (nowPlaying.durationMs > 0L) {
                                                val ratio = (offset.x / progressTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                                seekTargetMs = (nowPlaying.durationMs * ratio).toLong()
                                                isSeeking = true
                                            }
                                        },
                                        onDragEnd = {
                                            if (isSeeking) {
                                                livePosMs = seekTargetMs
                                                seekHoldUntilMs = System.currentTimeMillis() + 950L
                                                isSeeking = false
                                                onSeekTo(seekTargetMs)
                                            }
                                        },
                                        onDragCancel = {
                                            isSeeking = false
                                        },
                                        onHorizontalDrag = { change, _ ->
                                            if (nowPlaying.durationMs > 0L) {
                                                change.consume()
                                                val ratio = (change.position.x / progressTrackWidthPx.toFloat()).coerceIn(0f, 1f)
                                                seekTargetMs = (nowPlaying.durationMs * ratio).toLong()
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cy = size.height / 2f
                                val pad = 8.dp.toPx()
                                val trackW = (size.width - pad * 2f).coerceAtLeast(1f)
                                val trackH = if (isSeeking) 7.dp.toPx() else 5.dp.toPx()
                                val thumbX = pad + trackW * progressFrac
                                // 底轨
                                drawRoundRect(
                                    color = mediaTrackBg,
                                    topLeft = Offset(pad, cy - trackH / 2f),
                                    size = Size(trackW, trackH),
                                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                )
                                // 已播高亮轨
                                val fillW = (trackW * progressFrac).coerceAtLeast(trackH)
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(palette.accent, palette.mediaLyricActive)
                                    ),
                                    topLeft = Offset(pad, cy - trackH / 2f),
                                    size = Size(fillW, trackH),
                                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                                )
                                // 滑块光晕 + 圆珠
                                val baseR = 5.5.dp.toPx() * knobScale
                                drawCircle(
                                    color = palette.mediaLyricActive.copy(alpha = if (isSeeking) 0.34f else 0.18f),
                                    radius = baseR * 1.7f,
                                    center = Offset(thumbX, cy)
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = baseR,
                                    center = Offset(thumbX, cy)
                                )
                                drawCircle(
                                    color = palette.accent,
                                    radius = baseR * 0.45f,
                                    center = Offset(thumbX, cy)
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (isSeeking) "松手定位 ${formatDurationMs(displayPosMs)}" else formatDurationMs(displayPosMs),
                                color = if (isSeeking) palette.mediaLyricActive else palette.mediaTextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSeeking) FontWeight.ExtraBold else FontWeight.Normal
                            )
                            Text(
                                if (nowPlaying.durationMs > 0L) formatDurationMs(nowPlaying.durationMs) else if (isPlaying) "播放中" else "已暂停",
                                color = palette.mediaTextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // V15.2.0 旗舰级圆润质感播控栏（磨砂圆钮 + 发光渐变主控圆钮）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(mediaBtnSurface.copy(alpha = 0.92f), mediaBtnSurface.copy(alpha = 0.65f))
                                    )
                                )
                                .border(1.dp, mediaOutline, CircleShape)
                                .bubbleClickable { onPrev() },
                            contentAlignment = Alignment.Center
                        ) {
                            OverlaySkipIcon(isNext = false, color = palette.mediaTextPrimary)
                        }
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(palette.mediaPrimaryBtnBg, palette.accent)
                                    )
                                )
                                .border(
                                    width = if (isPlaying) 2.dp else 1.dp,
                                    color = Color.White.copy(alpha = if (isPlaying) 0.52f else 0.25f),
                                    shape = CircleShape
                                )
                                .bubbleClickable { onPlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            OverlayPlayPauseIcon(isPlaying = isPlaying, color = palette.mediaPrimaryBtnText)
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(mediaBtnSurface.copy(alpha = 0.92f), mediaBtnSurface.copy(alpha = 0.65f))
                                    )
                                )
                                .border(1.dp, mediaOutline, CircleShape)
                                .bubbleClickable { onNext() },
                            contentAlignment = Alignment.Center
                        ) {
                            OverlaySkipIcon(isNext = true, color = palette.mediaTextPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 横向精致音量调节条
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(mediaPanelBg)
                            .border(1.dp, mediaOutline, RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                .background(Color.Black.copy(alpha = 0.16f))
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
                                    .fillMaxWidth(frac.coerceAtLeast(0.06f))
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
                }
            }

            if (isCompact) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    leftVinylPanel(Modifier.fillMaxWidth())
                    rightLyricsPanel(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    leftVinylPanel(Modifier.weight(0.39f).fillMaxHeight())
                    rightLyricsPanel(Modifier.weight(0.61f).fillMaxHeight())
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d", m, s)
}

@Composable
private fun OverlayPlayPauseIcon(isPlaying: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(24.dp)) {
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
private fun OverlaySkipIcon(isNext: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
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
