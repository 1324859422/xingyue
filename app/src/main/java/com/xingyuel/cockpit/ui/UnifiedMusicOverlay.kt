package com.xingyuel.cockpit.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.music.LyricLine
import com.xingyuel.cockpit.music.NeteaseMusicProvider
import com.xingyuel.cockpit.music.PlayMode
import com.xingyuel.cockpit.music.PlayerOverlayMode
import com.xingyuel.cockpit.music.PlayerRightTab
import com.xingyuel.cockpit.music.PlaylistItem
import com.xingyuel.cockpit.music.QrLoginStage
import com.xingyuel.cockpit.music.SourceType
import com.xingyuel.cockpit.music.TrackItem
import com.xingyuel.cockpit.music.UnifiedMusicController
import com.xingyuel.cockpit.music.UnifiedPlayerState
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Binz 内置统一音乐播放器（三态浮层）
 * - HIDDEN：默认隐藏，不占左侧一级菜单
 * - FULL：居中毛玻璃大弹窗（双栏：左播放控制/动态光晕封面，右歌词/日推/歌单/搜索/队列/扫码登录）
 * - MINI：可自由拖动并智能磁吸到屏幕左/右/下边缘的迷你卡片，位置持久化
 * 全部配色跟随全局 CockpitPalette（日/夜模式 + 全部主题），零硬编码高饱和色
 */
@Composable
fun UnifiedMusicOverlay(
    palette: CockpitPalette,
    externalNowPlayingTitle: String = "",
    externalNowPlayingArtist: String = "",
    externalNowPlayingLyric: String = "",
    externalIsPlaying: Boolean = false,
    externalPositionMs: Long = 0L,
    externalDurationMs: Long = 0L,
    onSelectExternalApp: (label: String, pkg: String) -> Unit = { _, _ -> },
    onExternalPrev: () -> Unit = {},
    onExternalPlayPause: () -> Unit = {},
    onExternalNext: () -> Unit = {},
    onExternalSeekTo: (Long) -> Unit = {}
) {
    val state by UnifiedMusicController.state.collectAsState()

    AnimatedContent(
        targetState = state.overlayMode,
        transitionSpec = {
            (fadeIn(tween(200)) + scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f)
            )) togetherWith (fadeOut(tween(150)) + scaleOut(targetScale = 0.94f))
        },
        label = "unified_music_overlay_mode"
    ) { mode ->
        when (mode) {
            PlayerOverlayMode.HIDDEN -> Unit
            PlayerOverlayMode.FULL -> FullUnifiedPlayerModal(
                palette = palette,
                state = state,
                externalNowPlayingTitle = externalNowPlayingTitle,
                externalNowPlayingArtist = externalNowPlayingArtist,
                externalNowPlayingLyric = externalNowPlayingLyric,
                externalIsPlaying = externalIsPlaying,
                externalPositionMs = externalPositionMs,
                externalDurationMs = externalDurationMs,
                onSelectExternalApp = onSelectExternalApp,
                onExternalPrev = onExternalPrev,
                onExternalPlayPause = onExternalPlayPause,
                onExternalNext = onExternalNext,
                onExternalSeekTo = onExternalSeekTo
            )
            PlayerOverlayMode.MINI -> MagneticMiniMusicCard(
                palette = palette,
                state = state
            )
        }
    }
}

@Composable
private fun FullUnifiedPlayerModal(
    palette: CockpitPalette,
    state: UnifiedPlayerState,
    externalNowPlayingTitle: String,
    externalNowPlayingArtist: String,
    externalNowPlayingLyric: String,
    externalIsPlaying: Boolean,
    externalPositionMs: Long,
    externalDurationMs: Long,
    onSelectExternalApp: (label: String, pkg: String) -> Unit,
    onExternalPrev: () -> Unit,
    onExternalPlayPause: () -> Unit,
    onExternalNext: () -> Unit,
    onExternalSeekTo: (Long) -> Unit
) {
    val accent = remember(state.coverDominantArgb, palette.accent, state.activeSource) {
        if (state.activeSource != SourceType.EXTERNAL && state.activeSource != SourceType.QQ && state.coverDominantArgb != 0) {
            blendColors(Color(state.coverDominantArgb), palette.accent, 0.42f)
        } else {
            palette.accent
        }
    }
    val modalBg = palette.bgCard.copy(alpha = if ((!palette.isDark)) 0.96f else 0.95f)
    val surfaceBg = if ((!palette.isDark)) Color.Black.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.055f)
    val borderColor = palette.border.copy(alpha = 0.72f)

    val qrLoginActive = (state.activeSource == SourceType.QQ && (
        state.qqQrLoginState.stage == QrLoginStage.LOADING ||
            state.qqQrLoginState.stage == QrLoginStage.WAITING_SCAN ||
            state.qqQrLoginState.stage == QrLoginStage.WAITING_CONFIRM
        )) || (state.activeSource == SourceType.NETEASE && (
        state.qrLoginState.stage == QrLoginStage.LOADING ||
            state.qrLoginState.stage == QrLoginStage.WAITING_SCAN ||
            state.qrLoginState.stage == QrLoginStage.WAITING_CONFIRM
        ))
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if ((!palette.isDark)) 0.28f else 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (!qrLoginActive) {
                        UnifiedMusicController.hideOverlay()
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val isLandscape = maxWidth >= maxHeight
        val targetWidth = if (isLandscape) (maxWidth * 0.84f).coerceIn(580.dp, 1280.dp) else (maxWidth * 0.94f).coerceAtMost(620.dp)
        val targetHeight = if (isLandscape) (maxHeight * 0.84f).coerceIn(440.dp, 640.dp) else (maxHeight * 0.82f).coerceAtMost(760.dp)

        Box(
            modifier = Modifier
                .width(targetWidth)
                .height(targetHeight)
                .clip(RoundedCornerShape(28.dp))
                .background(modalBg)
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = if ((!palette.isDark)) 0.10f else 0.18f), Color.Transparent),
                        center = Offset(220f, 180f),
                        radius = 760f
                    )
                )
                .border(1.dp, borderColor, RoundedCornerShape(28.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // 阻止点击穿透关闭
                )
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val ctxOverlay = androidx.compose.ui.platform.LocalContext.current
                val autoCfgMusic by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
                var showMusicSettings by remember { mutableStateOf(false) }

                val sourcePillsRow: @Composable (Modifier) -> Unit = { mod ->
                    Row(
                        modifier = mod.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SourceType.entries.forEach { src ->
                            val selected = state.activeSource == src
                            val pillBg = if (selected) accent.copy(alpha = 0.22f) else surfaceBg
                            val pillBorder = if (selected) accent.copy(alpha = 0.72f) else borderColor.copy(alpha = 0.45f)
                            val pillText = if (selected) accent else palette.textSecondary
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(pillBg)
                                    .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                    .clickable {
                                        showMusicSettings = false
                                        UnifiedMusicController.selectSource(src)
                                    }
                                    .padding(horizontal = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = src.shortLabel,
                                    color = pillText,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                val actionPillsRow: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.activeSource == SourceType.BILIBILI) {
                            HeaderPillButton(
                                text = formatSpeed(state.playbackSpeed),
                                active = state.playbackSpeed != 1.0f,
                                accent = accent,
                                palette = palette,
                                surfaceBg = surfaceBg,
                                onClick = { UnifiedMusicController.cyclePlaybackSpeed() }
                            )
                        }
                        HeaderPillButton(
                            text = if (showMusicSettings) "返回" else "⚙ 设置",
                            active = showMusicSettings,
                            accent = accent,
                            palette = palette,
                            surfaceBg = surfaceBg,
                            onClick = { showMusicSettings = !showMusicSettings }
                        )
                        HeaderPillButton(
                            text = if (state.drivingLyricMode) "退出驾驶词" else "驾驶歌词",
                            active = state.drivingLyricMode,
                            accent = accent,
                            palette = palette,
                            surfaceBg = surfaceBg,
                            onClick = { UnifiedMusicController.toggleDrivingLyricMode() }
                        )
                        HeaderPillButton(
                            text = "↙ 小卡",
                            active = false,
                            accent = accent,
                            palette = palette,
                            surfaceBg = surfaceBg,
                            onClick = { UnifiedMusicController.minimizeToMiniCard() }
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(surfaceBg)
                                .border(1.dp, borderColor.copy(alpha = 0.5f), CircleShape)
                                .clickable { UnifiedMusicController.hideOverlay() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✕", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // 顶部栏：横屏单行舒展，竖屏自动分两行绝不裁切
                if (isLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        sourcePillsRow(Modifier.weight(1f))
                        Spacer(Modifier.width(10.dp))
                        actionPillsRow()
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sourcePillsRow(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            actionPillsRow()
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 主体区
                if (state.drivingLyricMode) {
                    DrivingLyricFocusStage(
                        palette = palette,
                        accent = accent,
                        state = state,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                } else if (isLandscape) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        PlayerControlColumn(
                            palette = palette,
                            accent = accent,
                            surfaceBg = surfaceBg,
                            state = state,
                            externalNowPlayingTitle = externalNowPlayingTitle,
                            externalNowPlayingArtist = externalNowPlayingArtist,
                            externalIsPlaying = externalIsPlaying,
                            externalPositionMs = externalPositionMs,
                            externalDurationMs = externalDurationMs,
                            onExternalPrev = onExternalPrev,
                            onExternalPlayPause = onExternalPlayPause,
                            onExternalNext = onExternalNext,
                            onExternalSeekTo = onExternalSeekTo,
                            modifier = Modifier.weight(0.42f).fillMaxHeight()
                        )
                        PlayerContentColumn(
                            palette = palette,
                            accent = accent,
                            surfaceBg = surfaceBg,
                            borderColor = borderColor,
                            state = state,
                            externalNowPlayingLyric = externalNowPlayingLyric,
                            showSettings = showMusicSettings,
                            onCloseSettings = { showMusicSettings = false },
                            onSelectExternalApp = onSelectExternalApp,
                            modifier = Modifier.weight(0.58f).fillMaxHeight()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlayerControlColumn(
                            palette = palette,
                            accent = accent,
                            surfaceBg = surfaceBg,
                            state = state,
                            externalNowPlayingTitle = externalNowPlayingTitle,
                            externalNowPlayingArtist = externalNowPlayingArtist,
                            externalIsPlaying = externalIsPlaying,
                            externalPositionMs = externalPositionMs,
                            externalDurationMs = externalDurationMs,
                            onExternalPrev = onExternalPrev,
                            onExternalPlayPause = onExternalPlayPause,
                            onExternalNext = onExternalNext,
                            onExternalSeekTo = onExternalSeekTo,
                            compactPortrait = true,
                            modifier = Modifier.fillMaxWidth().weight(0.50f)
                        )
                        PlayerContentColumn(
                            palette = palette,
                            accent = accent,
                            surfaceBg = surfaceBg,
                            borderColor = borderColor,
                            state = state,
                            externalNowPlayingLyric = externalNowPlayingLyric,
                            showSettings = showMusicSettings,
                            onCloseSettings = { showMusicSettings = false },
                            onSelectExternalApp = onSelectExternalApp,
                            modifier = Modifier.fillMaxWidth().weight(0.50f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderPillButton(
    text: String,
    active: Boolean,
    accent: Color,
    palette: CockpitPalette,
    surfaceBg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else surfaceBg)
            .border(
                1.dp,
                if (active) accent.copy(alpha = 0.65f) else palette.border.copy(alpha = 0.45f),
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) accent else palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun PlayerControlColumn(
    palette: CockpitPalette,
    accent: Color,
    surfaceBg: Color,
    state: UnifiedPlayerState,
    externalNowPlayingTitle: String,
    externalNowPlayingArtist: String,
    externalIsPlaying: Boolean,
    externalPositionMs: Long,
    externalDurationMs: Long,
    onExternalPrev: () -> Unit,
    onExternalPlayPause: () -> Unit,
    onExternalNext: () -> Unit,
    onExternalSeekTo: (Long) -> Unit,
    compactPortrait: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isExternalMode = state.activeSource == SourceType.EXTERNAL
    val isSourceTrackMatch = !isExternalMode && state.currentTrack?.sourceType == state.activeSource
    val srcTabState = state.sourceStates[state.activeSource]
    val rememberedTrack = if (!isExternalMode && !isSourceTrackMatch) srcTabState?.lastTrack else null
    val rememberedPosMs = if (!isExternalMode && !isSourceTrackMatch) (srcTabState?.lastPositionMs ?: 0L) else 0L
    val track = when {
        isSourceTrackMatch -> state.currentTrack
        else -> rememberedTrack
    }
    val liked = track != null && state.likedIds.contains(track.uniqueKey)
    val effectiveIsPlaying = when {
        isExternalMode -> externalIsPlaying
        isSourceTrackMatch -> state.isPlaying
        else -> false
    }
    val effectivePosMs = when {
        isExternalMode -> externalPositionMs
        isSourceTrackMatch -> state.positionMs
        rememberedTrack != null -> rememberedPosMs
        else -> 0L
    }
    val effectiveDurMs = when {
        isExternalMode -> externalDurationMs
        isSourceTrackMatch -> state.durationMs
        rememberedTrack != null -> rememberedTrack.durationMs
        else -> 0L
    }
    val displayTitle = when {
        isExternalMode -> externalNowPlayingTitle.ifBlank { "等待同步外部音乐" }
        track != null -> track.title
        state.activeSource == SourceType.QQ -> "QQ 音乐"
        state.activeSource == SourceType.BILIBILI -> "B站音频"
        state.activeSource == SourceType.LOCAL -> "本地音乐"
        else -> "未选择曲目"
    }
    val displaySubtitle = when {
        isExternalMode -> buildString {
            append(state.selectedExternalLabel.ifBlank { "外部 App" })
            if (externalNowPlayingArtist.isNotBlank()) append(" · $externalNowPlayingArtist")
        }
        track != null -> "${track.artist} · ${track.sourceType.shortLabel}"
        state.activeSource == SourceType.QQ -> "从右侧登录或搜索播放"
        state.activeSource == SourceType.BILIBILI -> "从右侧选择分类或搜索 B站 音频"
        state.activeSource == SourceType.LOCAL -> "从右侧点击本机音频开始播放"
        else -> "从右侧选择歌单、日推或搜索歌曲"
    }
    var coverBitmap by remember(track?.coverUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(track?.coverUrl) {
        val url = track?.coverUrl.orEmpty()
        coverBitmap = if (url.isNotBlank()) UnifiedMusicController.fetchCoverBitmap(url) else null
    }

    val infinite = rememberInfiniteTransition(label = "unified_vinyl")
    val spinDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin_deg"
    )
    val effectiveSpin = if (effectiveIsPlaying) spinDeg else 0f

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(surfaceBg)
            .border(1.dp, palette.border.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(if (compactPortrait) 12.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 封面 + 光晕
        Box(
            modifier = Modifier
                .size(if (compactPortrait) 92.dp else 154.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.32f), Color.Transparent)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (compactPortrait) 80.dp else 134.dp)
                    .graphicsLayer { rotationZ = effectiveSpin }
                    .clip(CircleShape)
                    .background(if ((!palette.isDark)) Color(0xFFE5EAF1) else Color(0xFF182230))
                    .border(2.5.dp, accent.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val bmp = coverBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Text(
                        "♪",
                        color = accent,
                        fontSize = if (compactPortrait) 28.sp else 44.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                // 中心唱片孔
                Box(
                    modifier = Modifier
                        .size(if (compactPortrait) 14.dp else 20.dp)
                        .clip(CircleShape)
                        .background(palette.bgCard)
                        .border(1.dp, accent.copy(alpha = 0.5f), CircleShape)
                )
            }
        }

        // 标题与副标题
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = displayTitle,
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!isExternalMode && (state.isTrialStream || track?.isVip == true)) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isTrialStream) "试听" else "VIP",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = displaySubtitle,
                color = palette.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val feedback = if (isExternalMode) {
                if (state.sceneDucked) "360 全景已自动压低音量" else ""
            } else {
                state.lastError.ifBlank { state.statusMessage }.ifBlank {
                    if (state.sceneDucked) "360 全景已自动压低音量" else ""
                }
            }
            if (feedback.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = feedback,
                    color = if (!isExternalMode && state.lastError.isNotBlank()) palette.danger else accent,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val playingTrack = state.currentTrack
            if (!isExternalMode && playingTrack != null && playingTrack.sourceType != state.activeSource) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .clickable {
                            UnifiedMusicController.selectSource(playingTrack.sourceType)
                            UnifiedMusicController.setRightTab(PlayerRightTab.LYRICS)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${if (state.isPlaying) "♪ 正在播放" else "已暂停"}：${playingTrack.sourceType.shortLabel} · ${playingTrack.title}",
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 粗进度条（拖动期间冻结外部回调，松手才 seek）
        UnifiedProgressBar(
            positionMs = effectivePosMs,
            durationMs = effectiveDurMs,
            accent = accent,
            trackColor = palette.border.copy(alpha = 0.45f),
            textColor = palette.textSecondary,
            onSeekTo = { target ->
                if (isExternalMode) onExternalSeekTo(target) else UnifiedMusicController.seekTo(target)
            }
        )

        // 主播控按钮行（纯净 5 键：循环 / 上一首 / 播放暂停 / 下一首 / 红心）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallControlPill(
                label = when (state.playMode) {
                    PlayMode.ORDER -> "↺"
                    PlayMode.SHUFFLE -> "⇄"
                    PlayMode.SINGLE -> "①"
                },
                active = !isExternalMode && state.playMode != PlayMode.ORDER,
                accent = accent,
                palette = palette,
                onClick = { if (!isExternalMode) UnifiedMusicController.cyclePlayMode() }
            )
            SmallControlPill(
                label = "⏮",
                active = false,
                accent = accent,
                palette = palette,
                onClick = { if (isExternalMode) onExternalPrev() else UnifiedMusicController.playPrev() }
            )
            Box(
                modifier = Modifier
                    .requiredSize(if (compactPortrait) 48.dp else 54.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable {
                        when {
                            isExternalMode -> onExternalPlayPause()
                            isSourceTrackMatch -> UnifiedMusicController.togglePlayPause()
                            rememberedTrack != null -> UnifiedMusicController.resumeSourceTrack(rememberedTrack, rememberedPosMs)
                            state.queue.isNotEmpty() -> UnifiedMusicController.playFromList(state.queue, state.queueIndex.coerceIn(0, state.queue.lastIndex))
                            state.recommendations.isNotEmpty() -> UnifiedMusicController.playFromList(state.recommendations, 0)
                            else -> CockpitBannerBus.show("请先在右侧选择「${state.activeSource.shortLabel}」要播放的歌曲")
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (!isExternalMode && isSourceTrackMatch && state.isBuffering) "…" else if (effectiveIsPlaying) "⏸" else "▶",
                    color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                    fontSize = if (compactPortrait) 18.sp else 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            SmallControlPill(
                label = "⏭",
                active = false,
                accent = accent,
                palette = palette,
                onClick = { if (isExternalMode) onExternalNext() else UnifiedMusicController.playNext() }
            )
            SmallControlPill(
                label = if (liked) "♥" else "♡",
                active = liked,
                accent = if (liked) palette.danger else accent,
                palette = palette,
                onClick = { if (!isExternalMode) UnifiedMusicController.toggleLikeCurrent() }
            )
        }
    }
}

@Composable
private fun PlayerContentColumn(
    palette: CockpitPalette,
    accent: Color,
    surfaceBg: Color,
    borderColor: Color,
    state: UnifiedPlayerState,
    externalNowPlayingLyric: String,
    showSettings: Boolean = false,
    onCloseSettings: () -> Unit = {},
    onSelectExternalApp: (label: String, pkg: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isExternal = state.activeSource == SourceType.EXTERNAL
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(surfaceBg)
            .border(1.dp, borderColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        // Tab 胶囊栏 + 右侧可点击状态测速胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isExternal) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val visibleTabs = when (state.activeSource) {
                        SourceType.LOCAL -> listOf(PlayerRightTab.DAILY, PlayerRightTab.SEARCH, PlayerRightTab.QUEUE)
                        SourceType.BILIBILI -> listOf(PlayerRightTab.PLAYLISTS, PlayerRightTab.SEARCH, PlayerRightTab.QUEUE, PlayerRightTab.LYRICS)
                        else -> PlayerRightTab.entries.toList()
                    }
                    visibleTabs.forEach { tab ->
                        val selected = state.rightTab == tab
                        val tabLabel = if (state.activeSource == SourceType.LOCAL && tab == PlayerRightTab.DAILY) {
                            "全部"
                        } else if (state.activeSource == SourceType.BILIBILI && tab == PlayerRightTab.PLAYLISTS) {
                            "分区"
                        } else tab.label
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) accent.copy(alpha = 0.6f) else borderColor.copy(alpha = 0.4f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { UnifiedMusicController.setRightTab(tab) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tabLabel,
                                color = if (selected) accent else palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "已安装外部播放器（当前弹窗内直控）",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
            }

            // 右上角轻巧自检触发胶囊（点击即可重新测速）
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.bgCard.copy(alpha = 0.55f))
                    .border(1.dp, borderColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable { UnifiedMusicController.testAllSourcesConnectivity() }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.isCheckingConnectivity) "测速中…" else "↻ 测速",
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        // 连通性状态小字（点击即可重新触发测速）
        if (state.connectivityResults.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.bgCard.copy(alpha = 0.55f))
                    .clickable { UnifiedMusicController.testAllSourcesConnectivity() }
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.connectivityResults.forEach { res ->
                    Text(
                        text = "${if (res.ok) "✅" else "❌"} ${res.sourceType.shortLabel}: ${res.detail}",
                        color = if (res.ok) palette.textPrimary else palette.danger,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                showSettings -> {
                    val setCtx = androidx.compose.ui.platform.LocalContext.current
                    val autoCfgSet by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("播放器设置", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            HeaderPillButton(
                                text = "完成",
                                active = true,
                                accent = accent,
                                palette = palette,
                                surfaceBg = surfaceBg,
                                onClick = onCloseSettings
                            )
                        }
                        // 1. 播放输出通道
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.bgCard.copy(alpha = 0.65f))
                                .border(1.dp, borderColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("播放输出通道", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("选择内置音乐声音走哪个车机音频通道", color = palette.textSecondary, fontSize = 11.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                com.xingyuel.cockpit.music.MusicAudioChannel.entries.forEach { ch ->
                                    val sel = state.audioChannel == ch
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) accent else palette.bgPanel)
                                            .border(1.dp, if (sel) accent else borderColor, RoundedCornerShape(999.dp))
                                            .clickable {
                                                UnifiedMusicController.setAudioChannel(ch)
                                                CockpitBannerBus.show("已切换播放通道：${ch.label}")
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            ch.label,
                                            color = if (sel) Color.White else palette.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        // 2. 上车自动续播音乐 + 目标选择
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.bgCard.copy(alpha = 0.65f))
                                .border(1.dp, borderColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = !autoCfgSet.autoPlayMusicEnabled
                                        com.xingyuel.cockpit.automation.AutomationPrefs.update(setCtx) {
                                            it.copy(
                                                autoPlayMusicEnabled = next,
                                                autoPlayMusicTarget = if (next && it.autoPlayMusicTarget == com.xingyuel.cockpit.automation.MusicAutoPlayTarget.AUTO) {
                                                    com.xingyuel.cockpit.automation.MusicAutoPlayTarget.BUILTIN
                                                } else it.autoPlayMusicTarget
                                            )
                                        }
                                        com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(setCtx)
                                        CockpitBannerBus.show(
                                            if (next) "已开启：下次进入自动续播音乐" else "已关闭自动续播"
                                        )
                                    },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("上车自动续播音乐", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("打开软件或上电时自动恢复上次播放", color = palette.textSecondary, fontSize = 11.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (autoCfgSet.autoPlayMusicEnabled) accent else palette.bgPanel)
                                        .border(1.dp, if (autoCfgSet.autoPlayMusicEnabled) accent else borderColor, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        if (autoCfgSet.autoPlayMusicEnabled) "开" else "关",
                                        color = if (autoCfgSet.autoPlayMusicEnabled) Color.White else palette.textSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (autoCfgSet.autoPlayMusicEnabled) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    com.xingyuel.cockpit.automation.MusicAutoPlayTarget.entries.forEach { target ->
                                        val isSel = autoCfgSet.autoPlayMusicTarget == target
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (isSel) accent else palette.bgPanel)
                                                .border(1.dp, if (isSel) accent else borderColor, RoundedCornerShape(999.dp))
                                                .clickable {
                                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(setCtx) {
                                                        it.copy(autoPlayMusicTarget = target)
                                                    }
                                                    com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(setCtx)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                target.label,
                                                color = if (isSel) Color.White else palette.textPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        // 3. 驾驶歌词 & 音源自检
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (state.drivingLyricMode) accent.copy(alpha = 0.2f) else palette.bgCard.copy(alpha = 0.65f))
                                    .border(1.dp, if (state.drivingLyricMode) accent else borderColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .clickable { UnifiedMusicController.toggleDrivingLyricMode() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (state.drivingLyricMode) "驾驶歌词：开" else "驾驶歌词：关",
                                    color = if (state.drivingLyricMode) accent else palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.bgCard.copy(alpha = 0.65f))
                                    .border(1.dp, borderColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .clickable { UnifiedMusicController.testAllSourcesConnectivity() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (state.isCheckingConnectivity) "音源自检中…" else "↻ 音源自检测速",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                isExternal -> ExternalAppsInlinePane(
                    palette = palette,
                    accent = accent,
                    state = state,
                    externalLyric = externalNowPlayingLyric,
                    onSelectApp = onSelectExternalApp
                )
                state.activeSource == SourceType.QQ &&
                    !state.qqAccount.isLoggedIn &&
                    state.rightTab == PlayerRightTab.PLAYLISTS -> {
                    QqQrLoginCard(palette = palette, accent = accent, state = state)
                }
                state.activeSource == SourceType.NETEASE &&
                    !state.neteaseAccount.isLoggedIn &&
                    (state.rightTab == PlayerRightTab.DAILY || state.rightTab == PlayerRightTab.PLAYLISTS) -> {
                    NeteaseQrLoginCard(palette = palette, accent = accent, state = state)
                }
                state.rightTab == PlayerRightTab.LYRICS -> LyricsScrollPane(
                    palette = palette,
                    accent = accent,
                    lyrics = if (state.currentTrack?.sourceType == state.activeSource) {
                        state.lyrics
                    } else {
                        state.sourceStates[state.activeSource]?.lyrics.orEmpty()
                    },
                    activeIndex = if (state.currentTrack?.sourceType == state.activeSource) state.activeLyricIndex else -1
                )
                state.rightTab == PlayerRightTab.DAILY -> TrackListPane(
                    palette = palette,
                    accent = accent,
                    tracks = state.recommendations,
                    currentKey = state.currentTrack?.uniqueKey,
                    isLoading = state.isLoadingList,
                    emptyText = when (state.activeSource) {
                        SourceType.LOCAL -> "未扫描到符合条件的本地音乐（已过滤微信录音/短音频）"
                        SourceType.BILIBILI -> "暂无推荐，请切换到「歌单」或「搜索」"
                        else -> "暂无推荐，点击刷新或先登录网易云"
                    },
                    onPick = { idx -> UnifiedMusicController.playFromList(state.recommendations, idx) }
                )
                state.rightTab == PlayerRightTab.PLAYLISTS -> PlaylistsPane(
                    palette = palette,
                    accent = accent,
                    state = state
                )
                state.rightTab == PlayerRightTab.SEARCH -> SearchPane(
                    palette = palette,
                    accent = accent,
                    state = state
                )
                state.rightTab == PlayerRightTab.QUEUE -> TrackListPane(
                    palette = palette,
                    accent = accent,
                    tracks = state.queue,
                    currentKey = state.currentTrack?.uniqueKey,
                    isLoading = false,
                    emptyText = "${state.activeSource.shortLabel} 播放队列为空",
                    onPick = { idx -> UnifiedMusicController.playFromList(state.queue, idx) }
                )
            }
        }
    }
}

@Composable
private fun ExternalAppsInlinePane(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState,
    externalLyric: String,
    onSelectApp: (label: String, pkg: String) -> Unit
) {
    val apps = state.externalApps
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (externalLyric.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "♪ $externalLyric",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (apps.isEmpty()) {
            EmptyHintCard(
                palette = palette,
                accent = accent,
                title = "未检测到其他外部音乐 App",
                subtitle = "请确保车机已安装网易云、QQ音乐、汽水音乐等，或直接使用「原车蓝牙音乐」。"
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(apps.chunked(2)) { _, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { app ->
                            val selected = app.label == state.selectedExternalLabel &&
                                (app.packageName == state.selectedExternalPkg || app.packageName.isBlank())
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) accent.copy(alpha = 0.22f)
                                        else palette.bgCard.copy(alpha = 0.65f)
                                    )
                                    .border(
                                        1.2.dp,
                                        if (selected) accent else palette.border.copy(alpha = 0.5f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable {
                                        UnifiedMusicController.selectExternalApp(app.label, app.packageName)
                                        onSelectApp(app.label, app.packageName)
                                    }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (selected) "●" else "♪",
                                        color = if (selected) accent else palette.textSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = app.label,
                                        color = if (selected) accent else palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun QqQrLoginCard(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState
) {
    val qr = state.qqQrLoginState
    val qrBitmap = remember(qr.qrPngBytes) {
        val bytes = qr.qrPngBytes
        if (bytes != null && bytes.isNotEmpty()) {
            runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        } else null
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "选择 QQ 音乐登录方式",
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            com.xingyuel.cockpit.music.QqLoginMethod.entries.forEach { method ->
                val selected = qr.method == method
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) accent.copy(alpha = 0.22f) else palette.bgCard.copy(alpha = 0.65f))
                        .border(1.dp, if (selected) accent else palette.border.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .clickable {
                            UnifiedMusicController.selectQqLoginMethod(method)
                            UnifiedMusicController.startQqQrLogin(method)
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = method.label,
                        color = if (selected) accent else palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = qr.message,
            color = if (qr.stage == QrLoginStage.ERROR || qr.stage == QrLoginStage.EXPIRED) palette.danger else palette.textSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        if (qrBitmap != null && qr.stage != QrLoginStage.EXPIRED) {
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "QQ音乐登录二维码",
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
                .clickable { UnifiedMusicController.startQqQrLogin(qr.method) }
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (qr.stage) {
                    QrLoginStage.LOADING -> "获取中…"
                    QrLoginStage.WAITING_SCAN, QrLoginStage.WAITING_CONFIRM -> "刷新二维码"
                    else -> "生成${qr.method.label}二维码"
                },
                color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "也可直接点上方「日推 / 搜索」免登录听榜单与公开歌曲",
            color = palette.textSecondary.copy(alpha = 0.78f),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun NeteaseQrLoginCard(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState
) {
    val qr = state.qrLoginState
    val qrBitmap = remember(qr.qrUrl) {
        if (qr.qrUrl.isNotBlank()) NeteaseMusicProvider.generateQrBitmap(qr.qrUrl, 320) else null
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "网易云扫码登录",
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = qr.message,
            color = if (qr.stage == QrLoginStage.ERROR || qr.stage == QrLoginStage.EXPIRED) palette.danger else palette.textSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        if (qrBitmap != null && qr.stage != QrLoginStage.EXPIRED) {
            Box(
                modifier = Modifier
                    .size(168.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "网易云登录二维码",
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
                .clickable { UnifiedMusicController.startQrLogin() }
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (qr.stage) {
                    QrLoginStage.LOADING -> "生成中…"
                    QrLoginStage.WAITING_SCAN, QrLoginStage.WAITING_CONFIRM -> "刷新二维码"
                    else -> "生成登录二维码"
                },
                color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun LyricsScrollPane(
    palette: CockpitPalette,
    accent: Color,
    lyrics: List<LyricLine>,
    activeIndex: Int
) {
    if (lyrics.isEmpty()) {
        EmptyHintCard(
            palette = palette,
            accent = accent,
            title = "暂无滚动歌词",
            subtitle = "播放歌曲后自动拉取 LRC 歌词与翻译"
        )
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            runCatching { listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0)) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(lyrics) { idx, line ->
            val isCurrent = idx == activeIndex
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { UnifiedMusicController.seekTo(line.timeMs) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = line.text,
                    color = if (isCurrent) accent else palette.textSecondary.copy(alpha = 0.72f),
                    fontSize = if (isCurrent) 19.sp else 14.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center
                )
                if (line.translation.isNotBlank()) {
                    Text(
                        text = line.translation,
                        color = if (isCurrent) palette.textPrimary.copy(alpha = 0.85f) else palette.textSecondary.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun DrivingLyricFocusStage(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState,
    modifier: Modifier = Modifier
) {
    val cur = state.lyrics.getOrNull(state.activeLyricIndex)
    val next = state.lyrics.getOrNull(state.activeLyricIndex + 1)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if ((!palette.isDark)) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.04f))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = state.currentTrack?.let { "${it.title} · ${it.artist}" } ?: "等待播放",
            color = palette.textSecondary,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(22.dp))
        Text(
            text = cur?.text ?: "♪ 无干扰驾驶歌词模式",
            color = accent,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 40.sp
        )
        if (!cur?.translation.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = cur!!.translation,
                color = palette.textPrimary.copy(alpha = 0.85f),
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
        }
        if (next != null) {
            Spacer(Modifier.height(24.dp))
            Text(
                text = next.text,
                color = palette.textSecondary.copy(alpha = 0.6f),
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(30.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallControlPill("⏮", false, accent, palette) { UnifiedMusicController.playPrev() }
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable { UnifiedMusicController.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (state.isPlaying) "⏸" else "▶",
                    color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            SmallControlPill("⏭", false, accent, palette) { UnifiedMusicController.playNext() }
        }
    }
}

@Composable
private fun PlaylistsPane(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState
) {
    val selected = state.selectedPlaylist
    if (selected != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniActionChip("← 返回歌单", accent, palette) {
                    UnifiedMusicController.closeSelectedPlaylist()
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = selected.name,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TrackListPane(
                palette = palette,
                accent = accent,
                tracks = state.playlistTracks,
                currentKey = state.currentTrack?.uniqueKey,
                isLoading = state.isLoadingList,
                emptyText = "歌单暂无曲目",
                onPick = { idx -> UnifiedMusicController.playFromList(state.playlistTracks, idx) }
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (state.activeSource == SourceType.NETEASE && state.neteaseAccount.isLoggedIn) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已登录：${state.neteaseAccount.nickname.ifBlank { "网易云用户" }}",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "退出登录",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { UnifiedMusicController.logoutNetease() }.padding(4.dp)
                )
            }
        } else if (state.activeSource == SourceType.QQ && state.qqAccount.isLoggedIn) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已登录(${state.qqAccount.method.label})：${state.qqAccount.nickname.ifBlank { "QQ音乐用户" }}",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "退出登录",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { UnifiedMusicController.logoutQq() }.padding(4.dp)
                )
            }
        }
        if (state.isLoadingList) {
            EmptyHintCard(palette, accent, "正在加载歌单…", "")
        } else if (state.playlists.isEmpty()) {
            EmptyHintCard(palette, accent, "暂无歌单", "可点击搜索或稍后重试")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.playlists) { _, pl ->
                    PlaylistRow(pl, palette, accent) { UnifiedMusicController.openPlaylist(pl) }
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: PlaylistItem,
    palette: CockpitPalette,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgCard.copy(alpha = 0.55f))
            .border(1.dp, palette.border.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text("♫", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = if (playlist.trackCount > 0) "${playlist.trackCount} 首" else playlist.description
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text("›", color = palette.textSecondary, fontSize = 18.sp)
    }
}

@Composable
private fun SearchPane(
    palette: CockpitPalette,
    accent: Color,
    state: UnifiedPlayerState
) {
    var input by remember { mutableStateOf(state.searchQuery) }
    LaunchedEffect(state.searchQuery) {
        if (state.searchQuery.isNotBlank() && input != state.searchQuery) input = state.searchQuery
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.bgCard.copy(alpha = 0.72f))
                .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { UnifiedMusicController.search(input) }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (input.isBlank()) {
                        Text(
                            text = "在${state.activeSource.shortLabel}搜索歌名、歌手、白噪音…",
                            color = palette.textSecondary.copy(alpha = 0.7f),
                            fontSize = 13.sp
                        )
                    }
                    inner()
                }
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent)
                    .clickable { UnifiedMusicController.search(input) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "搜索",
                    color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        TrackListPane(
            palette = palette,
            accent = accent,
            tracks = state.searchResults,
            currentKey = state.currentTrack?.uniqueKey,
            isLoading = state.isLoadingList,
            emptyText = "输入关键词开始搜索",
            onPick = { idx -> UnifiedMusicController.playFromList(state.searchResults, idx) }
        )
    }
}

@Composable
private fun TrackListPane(
    palette: CockpitPalette,
    accent: Color,
    tracks: List<TrackItem>,
    currentKey: String?,
    isLoading: Boolean,
    emptyText: String,
    onPick: (Int) -> Unit
) {
    if (isLoading) {
        EmptyHintCard(palette, accent, "加载中…", "")
        return
    }
    if (tracks.isEmpty()) {
        EmptyHintCard(palette, accent, emptyText, "")
        return
    }
    val listState = rememberLazyListState()
    val listIdentity = tracks.firstOrNull()?.uniqueKey.orEmpty() + ":" + tracks.size
    var didInitialScroll by remember(listIdentity) { mutableStateOf(false) }
    LaunchedEffect(listIdentity) {
        if (!didInitialScroll && !currentKey.isNullOrBlank() && tracks.isNotEmpty()) {
            didInitialScroll = true
            val targetIdx = tracks.indexOfFirst { it.uniqueKey == currentKey }
            if (targetIdx >= 0) {
                runCatching { listState.scrollToItem((targetIdx - 2).coerceAtLeast(0)) }
            }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(tracks) { idx, track ->
            val playing = track.uniqueKey == currentKey
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (playing) accent.copy(alpha = 0.16f)
                        else palette.bgCard.copy(alpha = 0.45f)
                    )
                    .border(
                        1.dp,
                        if (playing) accent.copy(alpha = 0.55f) else Color.Transparent,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onPick(idx) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (playing) "♪" else "${idx + 1}",
                    color = if (playing) accent else palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(24.dp),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.title,
                            color = if (playing) accent else palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (track.isVip) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "VIP",
                                color = accent,
                                fontSize = 9.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = track.artist,
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (track.durationMs > 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatTimeMs(track.durationMs),
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

/**
 * 形态 C：可自由拖动 + 智能磁吸到左/右/下边缘的迷你半屏卡片
 */
@Composable
private fun MagneticMiniMusicCard(
    palette: CockpitPalette,
    state: UnifiedPlayerState
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val marginPx = with(density) { 12.dp.toPx() }
    val accent = remember(state.coverDominantArgb, palette.accent) {
        if (state.coverDominantArgb != 0) blendColors(Color(state.coverDominantArgb), palette.accent, 0.42f)
        else palette.accent
    }
    var coverBitmap by remember(state.currentTrack?.coverUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(state.currentTrack?.coverUrl) {
        val url = state.currentTrack?.coverUrl.orEmpty()
        coverBitmap = if (url.isNotBlank()) UnifiedMusicController.fetchCoverBitmap(url) else null
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val parentW = with(density) { maxWidth.toPx() }
        val parentH = with(density) { maxHeight.toPx() }
        val isLandscape = maxWidth >= maxHeight
        val cardWidthDp = if (isLandscape) (maxWidth * 0.31f).coerceIn(290.dp, 380.dp) else (maxWidth * 0.80f).coerceAtMost(360.dp)
        val cardW = with(density) { cardWidthDp.toPx() }
        var cardH by remember { mutableFloatStateOf(with(density) { 148.dp.toPx() }) }

        val maxX = (parentW - cardW - marginPx).coerceAtLeast(marginPx)
        val maxY = (parentH - cardH - marginPx).coerceAtLeast(marginPx)

        val offsetX = remember { Animatable(maxX) }
        val offsetY = remember { Animatable((parentH - cardH - marginPx * 2f).coerceAtLeast(marginPx)) }

        LaunchedEffect(parentW, parentH) {
            val (sx, sy) = UnifiedMusicController.loadMiniOffset()
            if (!sx.isNaN() && !sy.isNaN()) {
                offsetX.snapTo(sx.coerceIn(marginPx, maxX))
                offsetY.snapTo(sy.coerceIn(marginPx, maxY))
            } else {
                offsetX.snapTo(maxX)
                offsetY.snapTo((maxY - 24f).coerceAtLeast(marginPx))
            }
        }

        val track = state.currentTrack
        val liked = track != null && state.likedIds.contains(track.uniqueKey)
        val curLyric = state.lyrics.getOrNull(state.activeLyricIndex)?.text
            ?: track?.artist
            ?: "点击 ↗ 展开完整播放器"

        Box(
            modifier = Modifier
                .width(cardWidthDp)
                .onSizeChanged { cardH = it.height.toFloat() }
                .graphicsLayer {
                    translationX = offsetX.value
                    translationY = offsetY.value
                }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                offsetX.snapTo((offsetX.value + dragAmount.x).coerceIn(marginPx, maxX))
                                offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(marginPx, maxY))
                            }
                        },
                        onDragEnd = {
                            // 智能磁吸到最近的左 / 右 / 下边缘
                            val distLeft = abs(offsetX.value - marginPx)
                            val distRight = abs(maxX - offsetX.value)
                            val distBottom = abs(maxY - offsetY.value)
                            val targetX: Float
                            val targetY: Float
                            if (distBottom < minOf(distLeft, distRight) && distBottom < with(density) { 96.dp.toPx() }) {
                                targetX = offsetX.value.coerceIn(marginPx, maxX)
                                targetY = maxY
                            } else if (distLeft < distRight) {
                                targetX = marginPx
                                targetY = offsetY.value.coerceIn(marginPx, maxY)
                            } else {
                                targetX = maxX
                                targetY = offsetY.value.coerceIn(marginPx, maxY)
                            }
                            scope.launch {
                                offsetX.animateTo(targetX, spring(dampingRatio = 0.82f, stiffness = 360f))
                            }
                            scope.launch {
                                offsetY.animateTo(targetY, spring(dampingRatio = 0.82f, stiffness = 360f))
                            }
                            UnifiedMusicController.saveMiniOffset(targetX, targetY)
                        }
                    )
                }
                .clip(RoundedCornerShape(22.dp))
                .background(palette.bgCard.copy(alpha = if ((!palette.isDark)) 0.94f else 0.92f))
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = if ((!palette.isDark)) 0.08f else 0.16f), Color.Transparent)
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 顶部拖动手柄 + 展开 / 关闭
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = track?.sourceType?.shortLabel ?: "音乐",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.textSecondary.copy(alpha = 0.35f))
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "↗",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { UnifiedMusicController.openFullPlayer() }
                                .padding(horizontal = 4.dp)
                        )
                        Text(
                            text = "✕",
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { UnifiedMusicController.hideOverlay() }
                                .padding(horizontal = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // 小封面 + 歌名/单行歌词
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.5.dp, accent.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = coverBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            Text("♪", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track?.title ?: "未在播放",
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = curLyric,
                            color = accent,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // 迷你粗进度条
                val frac = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                ) {
                    drawRoundRect(
                        color = palette.border.copy(alpha = 0.45f),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                    )
                    if (frac > 0f) {
                        drawRoundRect(
                            color = accent,
                            size = Size(size.width * frac, size.height),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // 播控按钮行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniCardIconBtn("⏮", palette.textPrimary) { UnifiedMusicController.playPrev() }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .clickable { UnifiedMusicController.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (state.isPlaying) "⏸" else "▶",
                            color = if ((!palette.isDark)) Color.White else Color(0xFF0A121C),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    MiniCardIconBtn("⏭", palette.textPrimary) { UnifiedMusicController.playNext() }
                    MiniCardIconBtn(if (liked) "♥" else "♡", if (liked) palette.danger else palette.textSecondary) {
                        UnifiedMusicController.toggleLikeCurrent()
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCardIconBtn(symbol: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SmallControlPill(
    label: String,
    active: Boolean,
    accent: Color,
    palette: CockpitPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.2f) else palette.bgCard.copy(alpha = 0.65f))
            .border(1.dp, if (active) accent.copy(alpha = 0.6f) else palette.border.copy(alpha = 0.4f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accent else palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MiniActionChip(
    text: String,
    accent: Color,
    palette: CockpitPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(palette.bgCard.copy(alpha = 0.68f))
            .border(1.dp, palette.border.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun UnifiedProgressBar(
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    trackColor: Color,
    textColor: Color,
    onSeekTo: (Long) -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgressMs by remember { mutableLongStateOf(positionMs) }
    var holdUntilMs by remember { mutableLongStateOf(0L) }
    var widthPx by remember { mutableIntStateOf(300) }

    val displayPosMs = if (isDragging || System.currentTimeMillis() < holdUntilMs) dragProgressMs else positionMs
    val safeDur = if (durationMs > 0L) durationMs else 1L
    val frac = (displayPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0L) {
                            val ratio = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                            val target = (ratio * durationMs).toLong()
                            dragProgressMs = target
                            holdUntilMs = System.currentTimeMillis() + 650L
                            onSeekTo(target)
                        }
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0L) {
                                isDragging = true
                                val ratio = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                                dragProgressMs = (ratio * durationMs).toLong()
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (durationMs > 0L) {
                                change.consume()
                                val ratio = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                                dragProgressMs = (ratio * durationMs).toLong()
                            }
                        },
                        onDragEnd = {
                            if (isDragging && durationMs > 0L) {
                                holdUntilMs = System.currentTimeMillis() + 650L
                                onSeekTo(dragProgressMs)
                            }
                            isDragging = false
                        },
                        onDragCancel = {
                            isDragging = false
                        }
                    )
                }
        ) {
            val barH = if (isDragging) 8.dp.toPx() else 6.dp.toPx()
            val y = (size.height - barH) / 2f
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, y),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
            )
            val fillW = size.width * frac
            if (fillW > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, y),
                    size = Size(fillW, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
            }
            val thumbR = if (isDragging) 9.dp.toPx() else 7.dp.toPx()
            drawCircle(
                color = accent,
                radius = thumbR,
                center = Offset(fillW.coerceIn(thumbR, size.width - thumbR), size.height / 2f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatTimeMs(displayPosMs),
                color = if (isDragging) accent else textColor,
                fontSize = 11.sp,
                fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(if (durationMs > 0L) formatTimeMs(durationMs) else "--:--", color = textColor, fontSize = 11.sp)
        }
    }
}

@Composable
private fun EmptyHintCard(
    palette: CockpitPalette,
    accent: Color,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("♪", color = accent.copy(alpha = 0.7f), fontSize = 32.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = palette.textSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

private fun formatSpeed(speed: Float): String {
    val rounded = ((speed * 100).toInt() / 100f)
    return if (rounded == rounded.toInt().toFloat()) "${rounded.toInt()}.0x" else "${rounded}x"
}

private fun blendColors(a: Color, b: Color, ratioA: Float): Color {
    val r = a.red * ratioA + b.red * (1f - ratioA)
    val g = a.green * ratioA + b.green * (1f - ratioA)
    val bl = a.blue * ratioA + b.blue * (1f - ratioA)
    return Color(r, g, bl, 1f)
}
