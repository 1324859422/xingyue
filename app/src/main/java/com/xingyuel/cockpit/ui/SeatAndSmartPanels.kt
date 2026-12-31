package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.xingyuel.cockpit.automation.*
import java.util.Locale

/**
 * V16.5 全新对称式「座椅总控台」：
 * - 主/副驾卡片完全等高对称，移除副驾底部防误触栏
 * - 副驾顶部精简为：迎宾开关 + 「迎宾1」「迎宾2」 + 「⚙ 录制」（弹出二级可视化录制弹窗）
 * - 滑轨刻度尺长按实时线性推进 + 归零自检锚定最右端，座椅侧影与刻度点同步跟随
 * - 方向校准悬浮胶囊与顶部状态 Toast 分层独立，0px 位移
 */
@Composable
fun DualSeatModelingSection(
    driverHeat: Int,
    driverVent: Int,
    passHeat: Int,
    passVent: Int,
    onSetDriverHeat: (Int) -> Unit,
    onSetDriverVent: (Int) -> Unit,
    onSetPassHeat: (Int) -> Unit,
    onSetPassVent: (Int) -> Unit,
    onRecallDriverMemory: (Int) -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    val isLightMode = bgPanel.luminance() > 0.48f

    val motorStatus by SeatMotorController.statusText.collectAsState()
    val movingAxis by SeatMotorController.movingAxis.collectAsState()
    val reversedMap by SeatMotorController.reversedMap.collectAsState()
    val welcomeEnabled by SeatMotorController.welcomeEnabled.collectAsState()
    val selectedPassSlot by SeatMotorController.selectedSlotIndex.collectAsState()
    val passSlots by SeatMotorController.slots.collectAsState()
    val passHomed by SeatMotorController.passHomed.collectAsState()
    val isRecording by SeatMotorController.isRecording.collectAsState()
    val isAutoRunning by SeatMotorController.isAutoRunning.collectAsState()
    val recSlideMs by SeatMotorController.recSlideMs.collectAsState()
    val recHeightMs by SeatMotorController.recHeightMs.collectAsState()
    val recReclineMs by SeatMotorController.recReclineMs.collectAsState()
    val driverSlideProg by SeatMotorController.driverSlideProgress.collectAsState()
    val passSlideProg by SeatMotorController.passSlideProgress.collectAsState()

    var activeMemoryIdx by remember { mutableIntStateOf(0) }
    var driverAnimAxis by remember { mutableStateOf<SeatAxis?>(null) }
    var driverAnimDir by remember { mutableIntStateOf(0) }
    var passAnimAxis by remember { mutableStateOf<SeatAxis?>(null) }
    var passAnimDir by remember { mutableIntStateOf(0) }
    var showRecorderDialog by remember { mutableStateOf(false) }

    val capsuleSurface = if (isLightMode) Color(0xFFE6ECF5) else bgCard.copy(alpha = 0.86f)
    val capsuleBorderCol = if (isLightMode) Color(0xFF94A3B8) else border.copy(alpha = 0.65f)
    val capsuleTextCol = if (isLightMode) Color(0xFF0F172A) else textPrimary
    val capsuleShadow = if (isLightMode) 4.dp else 2.dp

    LaunchedEffect(context) {
        SeatMotorController.ensureLoaded(context)
    }
    DisposableEffect(context) {
        onDispose { SeatMotorController.stopAll(context, notify = false) }
    }

    @Composable
    fun HyperSeatCard(
        title: String,
        sideTag: String,
        areaId: Int,
        heat: Int,
        vent: Int,
        animAxis: SeatAxis?,
        animDir: Int,
        slideProgress: Float,
        homedRightAnchor: Boolean,
        showCushionControls: Boolean,
        onAnimChange: (SeatAxis?, Int) -> Unit,
        headerRight: @Composable () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val arrowHint = when (animAxis) {
            SeatAxis.SLIDE -> if (animDir > 0) "◀ 向前" else if (animDir < 0) "向后 ▶" else ""
            SeatAxis.HEIGHT -> if (animDir > 0) "▲ 升高" else if (animDir < 0) "降低 ▼" else ""
            SeatAxis.RECLINE -> if (animDir > 0) "↖ 立起" else if (animDir < 0) "后仰 ↘" else ""
            SeatAxis.CUSHION -> if (animDir > 0) "↑ 抬垫" else if (animDir < 0) "放垫 ↓" else ""
            null -> ""
        }

        Column(
            modifier = modifier
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isLightMode) {
                        Brush.verticalGradient(listOf(Color(0xFFF8FAFC), Color(0xFFEEF3F9)))
                    } else {
                        Brush.verticalGradient(listOf(bgPanel.copy(alpha = 0.78f), bgPanel.copy(alpha = 0.40f)))
                    }
                )
                .border(
                    1.dp,
                    if (isLightMode) Color(0xFFCBD5E1) else border.copy(alpha = 0.45f),
                    RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 标题行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(sideTag, color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    if (arrowHint.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x2822C55E))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(arrowHint, color = Color(0xFF16A34A), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
                headerRight()
            }

            // 视觉中心舞台：自适应车机超宽屏与手机横竖屏高度，默认渲染轻量 3D 座椅并支持矢量兜底
            val screenH = LocalConfiguration.current.screenHeightDp
            val stageH = if (isPortrait) 260.dp else (screenH * 0.41f).coerceIn(208f, 286f).dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(stageH)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            colors = if (isLightMode) {
                                listOf(Color(0xFFFFFFFF), Color(0xFFE9EFF8))
                            } else {
                                listOf(Color.White.copy(alpha = 0.055f), Color.Transparent)
                            }
                        )
                    )
            ) {
                var heightLevel by remember { mutableFloatStateOf(0.42f) }
                var reclineLevel by remember { mutableFloatStateOf(0.35f) }
                var cushionLevel by remember { mutableFloatStateOf(0.30f) }
                LaunchedEffect(animAxis, animDir) {
                    while (animAxis != null && animDir != 0) {
                        when (animAxis) {
                            SeatAxis.HEIGHT -> heightLevel = (heightLevel + animDir * 0.04f).coerceIn(0f, 1f)
                            SeatAxis.RECLINE -> reclineLevel = (reclineLevel - animDir * 0.04f).coerceIn(0f, 1f)
                            SeatAxis.CUSHION -> cushionLevel = (cushionLevel + animDir * 0.04f).coerceIn(0f, 1f)
                            else -> {}
                        }
                        kotlinx.coroutines.delay(50L)
                    }
                }
                var useFallback25D by remember { mutableStateOf(false) }
                var seat3dReady by remember { mutableStateOf(false) }
                LaunchedEffect(useFallback25D) {
                    if (!useFallback25D && !seat3dReady) {
                        kotlinx.coroutines.delay(1600L)
                        if (!seat3dReady) useFallback25D = true
                    }
                }
                if (useFallback25D || !seat3dReady) {
                    AnimatedSeatDiagram(
                        heatLevel = heat,
                        ventLevel = vent,
                        activeAxis = animAxis,
                        activeDir = animDir,
                        slideProgress = slideProgress,
                        accent = accent,
                        isLightMode = isLightMode,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(top = 6.dp, bottom = 52.dp)
                            .size(width = if (isPortrait) 216.dp else 232.dp, height = (stageH - 54.dp).coerceAtLeast(150.dp))
                    )
                }
                if (!useFallback25D) {
                    Seat3DStage(
                        isDark = !isLightMode,
                        bgColor = if (isLightMode) Color(0xFFE9EFF8) else Color(0xFF0B1220),
                        accent = accent,
                        slideProgress = slideProgress,
                        heightProgress = heightLevel,
                        reclineProgress = reclineLevel,
                        cushionProgress = cushionLevel,
                        heatLevel = heat,
                        ventLevel = vent,
                        activeAxis = animAxis?.name ?: "",
                        activeDir = animDir,
                        onReady = { seat3dReady = true },
                        onFallback = { useFallback25D = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 44.dp)
                    )
                }

                // 左侧控制列：▲升/▼降 与 ↑抬/↓放 垂直排列，彻底杜绝重叠
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp, bottom = 44.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. 升降（▲ 升 / ▼ 降）
                    FloatingCapsulePair(
                        topLabel = "▲ 升",
                        bottomLabel = "▼ 降",
                        topActive = animAxis == SeatAxis.HEIGHT && animDir > 0,
                        bottomActive = animAxis == SeatAxis.HEIGHT && animDir < 0,
                        surfaceColor = capsuleSurface,
                        borderColor = capsuleBorderCol,
                        textColor = capsuleTextCol,
                        shadowDp = capsuleShadow,
                        accent = accent,
                        onTopPress = {
                            CockpitBannerBus.setInteractionHold(true)
                            onAnimChange(SeatAxis.HEIGHT, 1)
                            SeatMotorController.startMove(context, SeatAxis.HEIGHT, true, areaId)
                        },
                        onTopRelease = {
                            CockpitBannerBus.setInteractionHold(false)
                            onAnimChange(null, 0)
                            SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId)
                        },
                        onBottomPress = {
                            CockpitBannerBus.setInteractionHold(true)
                            onAnimChange(SeatAxis.HEIGHT, -1)
                            SeatMotorController.startMove(context, SeatAxis.HEIGHT, false, areaId)
                        },
                        onBottomRelease = {
                            CockpitBannerBus.setInteractionHold(false)
                            onAnimChange(null, 0)
                            SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId)
                        }
                    )

                    // 3. 坐垫（↑ 抬 / ↓ 放）：仅主驾保留
                    if (showCushionControls) {
                        FloatingCapsulePair(
                            topLabel = "↑ 抬",
                            bottomLabel = "↓ 放",
                            topActive = animAxis == SeatAxis.CUSHION && animDir > 0,
                            bottomActive = animAxis == SeatAxis.CUSHION && animDir < 0,
                            surfaceColor = capsuleSurface,
                            borderColor = capsuleBorderCol,
                            textColor = capsuleTextCol,
                            shadowDp = capsuleShadow,
                            accent = accent,
                            onTopPress = {
                                CockpitBannerBus.setInteractionHold(true)
                                onAnimChange(SeatAxis.CUSHION, 1)
                                SeatMotorController.startMove(context, SeatAxis.CUSHION, true, areaId)
                            },
                            onTopRelease = {
                                CockpitBannerBus.setInteractionHold(false)
                                onAnimChange(null, 0)
                                SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId)
                            },
                            onBottomPress = {
                                CockpitBannerBus.setInteractionHold(true)
                                onAnimChange(SeatAxis.CUSHION, -1)
                                SeatMotorController.startMove(context, SeatAxis.CUSHION, false, areaId)
                            },
                            onBottomRelease = {
                                CockpitBannerBus.setInteractionHold(false)
                                onAnimChange(null, 0)
                                SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId)
                            }
                        )
                    }
                }

                // 2. 靠背（↖ 立 / ↘ 仰）
                FloatingCapsulePair(
                    topLabel = "↖ 立",
                    bottomLabel = "↘ 仰",
                    topActive = animAxis == SeatAxis.RECLINE && animDir > 0,
                    bottomActive = animAxis == SeatAxis.RECLINE && animDir < 0,
                    surfaceColor = capsuleSurface,
                    borderColor = capsuleBorderCol,
                    textColor = capsuleTextCol,
                    shadowDp = capsuleShadow,
                    accent = accent,
                    onTopPress = {
                        CockpitBannerBus.setInteractionHold(true)
                        onAnimChange(SeatAxis.RECLINE, 1)
                        SeatMotorController.startMove(context, SeatAxis.RECLINE, true, areaId)
                    },
                    onTopRelease = {
                        CockpitBannerBus.setInteractionHold(false)
                        onAnimChange(null, 0)
                        SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId)
                    },
                    onBottomPress = {
                        CockpitBannerBus.setInteractionHold(true)
                        onAnimChange(SeatAxis.RECLINE, -1)
                        SeatMotorController.startMove(context, SeatAxis.RECLINE, false, areaId)
                    },
                    onBottomRelease = {
                        CockpitBannerBus.setInteractionHold(false)
                        onAnimChange(null, 0)
                        SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId)
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp, bottom = 36.dp)
                )

                // 4. 滑轨下方：实时线性刻度尺（前 —— · —— 后）+ 横向实体长胶囊（◀ 前 | 后 ▶）
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    LinearSlideRuler(
                        progress = slideProgress,
                        isActive = animAxis == SeatAxis.SLIDE,
                        homedRightAnchor = homedRightAnchor,
                        accent = accent,
                        textSecondary = textSecondary,
                        isLightMode = isLightMode,
                        modifier = Modifier.fillMaxWidth(0.86f)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .shadow(capsuleShadow, RoundedCornerShape(999.dp))
                            .clip(RoundedCornerShape(999.dp))
                            .background(capsuleSurface)
                            .border(
                                1.3.dp,
                                if (animAxis == SeatAxis.SLIDE) accent else capsuleBorderCol,
                                RoundedCornerShape(999.dp)
                            )
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FloatingCapsuleArrow(
                            label = "◀ 前",
                            active = animAxis == SeatAxis.SLIDE && animDir > 0,
                            textColor = capsuleTextCol,
                            accent = accent,
                            onPress = {
                                CockpitBannerBus.setInteractionHold(true)
                                onAnimChange(SeatAxis.SLIDE, 1)
                                SeatMotorController.startMove(context, SeatAxis.SLIDE, true, areaId)
                            },
                            onRelease = {
                                CockpitBannerBus.setInteractionHold(false)
                                onAnimChange(null, 0)
                                SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.2.dp)
                                .height(16.dp)
                                .background(capsuleBorderCol.copy(alpha = 0.7f))
                        )
                        FloatingCapsuleArrow(
                            label = "后 ▶",
                            active = animAxis == SeatAxis.SLIDE && animDir < 0,
                            textColor = capsuleTextCol,
                            accent = accent,
                            onPress = {
                                CockpitBannerBus.setInteractionHold(true)
                                onAnimChange(SeatAxis.SLIDE, -1)
                                SeatMotorController.startMove(context, SeatAxis.SLIDE, false, areaId)
                            },
                            onRelease = {
                                CockpitBannerBus.setInteractionHold(false)
                                onAnimChange(null, 0)
                                SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bgCard)
            .border(
                1.dp,
                if (movingAxis != null || isAutoRunning) accent.copy(alpha = 0.75f) else border.copy(alpha = 0.5f),
                RoundedCornerShape(22.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶栏：标题 + 状态胶囊 + 方向校准（弹独立层级悬浮胶囊） + 急停
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text("座椅总控台", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (movingAxis != null || isAutoRunning) Color(0x2622C55E) else bgPanel.copy(alpha = 0.85f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        motorStatus,
                        color = if (movingAxis != null || isAutoRunning) Color(0xFF16A34A) else textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(capsuleSurface)
                        .border(1.dp, capsuleBorderCol, RoundedCornerShape(999.dp))
                        .clickable {
                            val dMap = SeatAxis.values().associate { it.key to (reversedMap["${SeatMotorController.AREA_DRIVER}_${it.key}"] == true) }
                            val pMap = listOf(SeatAxis.SLIDE, SeatAxis.HEIGHT, SeatAxis.RECLINE).associate {
                                it.key to (reversedMap["${SeatMotorController.AREA_PASSENGER}_${it.key}"] == true)
                            }
                            FloatingCapsuleBus.show(
                                FloatingCapsuleMenu.SeatCalibrateMenu(
                                    driverReversed = dMap,
                                    passReversed = pMap,
                                    onToggle = { areaId, axisKey ->
                                        val ax = SeatAxis.values().firstOrNull { it.key == axisKey } ?: return@SeatCalibrateMenu
                                        SeatMotorController.toggleReversed(context, ax, areaId)
                                    }
                                )
                            )
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("方向校准", color = capsuleTextCol, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFE11D48))
                        .clickable {
                            driverAnimAxis = null; driverAnimDir = 0
                            passAnimAxis = null; passAnimDir = 0
                            SeatMotorController.stopAll(context)
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("急停", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }

        // 主驾右侧：记忆 1 / 2 / 3
        val driverHeaderRight: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                (0..2).forEach { idx ->
                    val selected = activeMemoryIdx == idx
                    Box(
                        modifier = Modifier
                            .size(width = 30.dp, height = 24.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) accent else capsuleSurface)
                            .border(1.dp, if (selected) accent else capsuleBorderCol, RoundedCornerShape(999.dp))
                            .clickable {
                                activeMemoryIdx = idx
                                onRecallDriverMemory(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${idx + 1}",
                            color = if (selected) Color.White else capsuleTextCol,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 副驾右侧：统一克制的「迎宾1 / 迎宾2」分段胶囊（去掉刺眼荧光绿外框与多余圆点，兼容全部 8 套主题） + ⚙ 设置
        val onAccentText = if (accent.luminance() > 0.56f) Color(0xFF0F172A) else Color.White
        val passHeaderRight: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .height(27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(capsuleSurface)
                        .border(
                            width = 1.dp,
                            color = if (welcomeEnabled) accent.copy(alpha = 0.52f) else capsuleBorderCol,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (welcomeEnabled) {
                        Box(
                            modifier = Modifier
                                .padding(start = 5.dp, end = 3.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34A874))
                        )
                    }
                    passSlots.forEach { slot ->
                        val selected = selectedPassSlot == slot.index
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) accent else Color.Transparent)
                                .bubbleClickable {
                                    SeatMotorController.selectSlot(context, slot.index)
                                    SeatMotorController.recallPassengerSlot(context, slot.index)
                                }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                slot.label,
                                color = if (selected) onAccentText else capsuleTextCol,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .height(27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isRecording) accent.copy(alpha = 0.18f) else capsuleSurface)
                        .border(1.dp, if (isRecording) accent.copy(alpha = 0.65f) else capsuleBorderCol, RoundedCornerShape(999.dp))
                        .bubbleClickable { showRecorderDialog = true }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "⚙ 设置",
                        color = if (isRecording) accent else capsuleTextCol,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (isPortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HyperSeatCard(
                    title = "主驾",
                    sideTag = "左 · 4轴",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    slideProgress = driverSlideProg,
                    homedRightAnchor = false,
                    showCushionControls = true,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.fillMaxWidth()
                )
                HyperSeatCard(
                    title = "副驾",
                    sideTag = "右 · 3轴",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    slideProgress = passSlideProg,
                    homedRightAnchor = passHomed,
                    showCushionControls = false,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                HyperSeatCard(
                    title = "主驾",
                    sideTag = "左 · 4轴",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    slideProgress = driverSlideProg,
                    homedRightAnchor = false,
                    showCushionControls = true,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                HyperSeatCard(
                    title = "副驾",
                    sideTag = "右 · 3轴",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    slideProgress = passSlideProg,
                    homedRightAnchor = passHomed,
                    showCushionControls = false,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }

    // 二级弹窗：副驾迎宾设置与可视化录制
    if (showRecorderDialog) {
        PassengerWelcomeRecorderDialog(
            welcomeEnabled = welcomeEnabled,
            selectedSlotIdx = selectedPassSlot,
            slots = passSlots,
            passHomed = passHomed,
            isRecording = isRecording,
            isAutoRunning = isAutoRunning,
            recSlideMs = recSlideMs,
            recHeightMs = recHeightMs,
            recReclineMs = recReclineMs,
            slideProgress = passSlideProg,
            heat = passHeat,
            vent = passVent,
            animAxis = passAnimAxis,
            animDir = passAnimDir,
            onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
            bgPanel = bgPanel,
            bgCard = bgCard,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accent = accent,
            isLightMode = isLightMode,
            isPortrait = isPortrait,
            onDismiss = {
                if (isRecording) SeatMotorController.cancelRecording()
                showRecorderDialog = false
            }
        )
    }
}

/**
 * 滑轨线性刻度尺（长按平滑跟随 + 归零自检最右端绿色锚点）
 */
@Composable
private fun LinearSlideRuler(
    progress: Float,
    isActive: Boolean,
    homedRightAnchor: Boolean,
    accent: Color,
    textSecondary: Color,
    isLightMode: Boolean,
    modifier: Modifier = Modifier
) {
    val smoothProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 55),
        label = "ruler_prog"
    )
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("前", color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                val trackColor = if (isLightMode) Color(0xFFCBD5E1) else Color(0xFF475569)
                drawLine(
                    color = trackColor,
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = 2.6f,
                    cap = StrokeCap.Round
                )
                // 已归零自检时，在最右端绘制原点高亮段与锚点
                val dotX = (size.width * smoothProgress).coerceIn(5f, size.width - 5f)
                if (homedRightAnchor) {
                    drawLine(
                        color = accent.copy(alpha = 0.55f),
                        start = Offset(dotX, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = 3.2f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = Color(0xFF22C55E),
                        radius = 3.2f,
                        center = Offset(size.width - 3f, cy)
                    )
                }
                listOf(0.25f, 0.5f, 0.75f).forEach { tick ->
                    drawCircle(
                        color = if (isLightMode) Color(0xFF94A3B8) else Color(0xFF64748B),
                        radius = 2f,
                        center = Offset(size.width * tick, cy)
                    )
                }
                if (isActive) {
                    drawCircle(accent.copy(alpha = 0.30f), radius = 8.5f, center = Offset(dotX, cy))
                }
                drawCircle(accent, radius = 4.4f, center = Offset(dotX, cy))
            }
        }
        Text(
            if (homedRightAnchor) "后·零" else "后",
            color = if (homedRightAnchor) Color(0xFF22C55E) else textSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * 副驾迎宾二级可视化录制弹窗：
 * - 左侧（或上方）：实时座椅画面预览 + 线性滑轨刻度 + 录制/已存净秒数轨迹摘要
 * - 右侧（或下方）：迎宾1/迎宾2槽位选择 + 基准归零自检 + 弹窗内直接按住调节录制 + 保存/预览回放
 */
@Composable
private fun PassengerWelcomeRecorderDialog(
    welcomeEnabled: Boolean,
    selectedSlotIdx: Int,
    slots: List<PassengerSeatSlot>,
    passHomed: Boolean,
    isRecording: Boolean,
    isAutoRunning: Boolean,
    recSlideMs: Long,
    recHeightMs: Long,
    recReclineMs: Long,
    slideProgress: Float,
    heat: Int,
    vent: Int,
    animAxis: SeatAxis?,
    animDir: Int,
    onAnimChange: (SeatAxis?, Int) -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    isLightMode: Boolean,
    isPortrait: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentSlot = slots.firstOrNull { it.index == selectedSlotIdx } ?: slots.first()
    val slotName = currentSlot.label
    val capsuleSurface = if (isLightMode) Color(0xFFE6ECF5) else bgPanel.copy(alpha = 0.92f)
    val capsuleBorderCol = if (isLightMode) Color(0xFF94A3B8) else border.copy(alpha = 0.65f)
    val capsuleTextCol = if (isLightMode) Color(0xFF0F172A) else textPrimary
    var showSaveSlotPicker by remember { mutableStateOf(false) }
    LaunchedEffect(isRecording) {
        if (!isRecording) showSaveSlotPicker = false
    }

    val liveSummary = remember(isRecording, recSlideMs, recReclineMs, recHeightMs, currentSlot) {
        if (isRecording) {
            val parts = mutableListOf<String>()
            parts.add(String.format(Locale.US, "前后 %+.1fs", recSlideMs / 1000.0))
            parts.add(String.format(Locale.US, "靠背 %+.1fs", recReclineMs / 1000.0))
            if (recHeightMs != 0L) parts.add(String.format(Locale.US, "高低 %+.1fs", recHeightMs / 1000.0))
            "录制实时净秒数：${parts.joinToString(" · ")}"
        } else {
            "${slotName}已存轨迹：${SeatMotorController.formatSlotSummary(currentSlot)}"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable { onDismiss() }
                .padding(horizontal = if (isPortrait) 14.dp else 44.dp, vertical = if (isPortrait) 24.dp else 22.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (isLightMode) Color(0xFFF8FAFC) else Color(0xFF0C1829))
                    .border(1.3.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .clickable(enabled = false) {}
                    .padding(16.dp)
                    .then(if (isPortrait) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 顶栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("副驾迎宾设置与录制", color = textPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (passHomed) Color(0x2422C55E) else Color(0x24F59E0B))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                if (passHomed) "刻度已归零自检" else "建议先归零自检",
                                color = if (passHomed) Color(0xFF22C55E) else Color(0xFFF59E0B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (welcomeEnabled) Color(0xFF16A34A) else capsuleSurface)
                                .border(1.dp, if (welcomeEnabled) Color(0xFF16A34A) else capsuleBorderCol, RoundedCornerShape(999.dp))
                                .clickable { SeatMotorController.setWelcomeEnabled(context, !welcomeEnabled) }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (welcomeEnabled) "开门迎宾：开" else "开门迎宾：关",
                                color = if (welcomeEnabled) Color.White else capsuleTextCol,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleSurface)
                                .border(1.dp, capsuleBorderCol, RoundedCornerShape(999.dp))
                                .clickable { onDismiss() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("完成", color = capsuleTextCol, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                // 槽位预览切换栏：迎宾1 / 迎宾2（录制时无需提前选，保存时弹窗选择）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    slots.forEach { slot ->
                        val selected = !isRecording && selectedSlotIdx == slot.index
                        val subtitle = if (slot.index == 0) "开副驾门自动执行" else "手动一键切换位置"
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) accent.copy(alpha = 0.18f) else bgCard)
                                .border(1.2.dp, if (selected) accent else border, RoundedCornerShape(14.dp))
                                .clickable(enabled = !isRecording) { SeatMotorController.selectSlot(context, slot.index) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(slot.label, color = if (selected) accent else textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                Text(subtitle, color = textSecondary, fontSize = 10.sp)
                            }
                            Text(
                                if (slot.saved) "已录制" else "未录制",
                                color = if (slot.saved) Color(0xFF22C55E) else textSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // 左侧实时画面预览 + 右侧操作面板
                val previewPane: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod
                            .clip(RoundedCornerShape(18.dp))
                            .background(bgCard)
                            .border(1.dp, if (isRecording) accent else border, RoundedCornerShape(18.dp))
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (isRecording) "● 正在录制副驾位置" else "$slotName 画面预览",
                                color = if (isRecording) Color(0xFFEF4444) else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                "滑轨 ${((1f - slideProgress) * 100).toInt()}% 前移",
                                color = textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        AnimatedSeatDiagram(
                            heatLevel = heat,
                            ventLevel = vent,
                            activeAxis = animAxis,
                            activeDir = animDir,
                            slideProgress = slideProgress,
                            accent = accent,
                            isLightMode = isLightMode,
                            modifier = Modifier.size(width = 210.dp, height = 165.dp)
                        )
                        LinearSlideRuler(
                            progress = slideProgress,
                            isActive = animAxis == SeatAxis.SLIDE || isAutoRunning,
                            homedRightAnchor = passHomed,
                            accent = accent,
                            textSecondary = textSecondary,
                            isLightMode = isLightMode,
                            modifier = Modifier.fillMaxWidth(0.92f)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgPanel)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                liveSummary,
                                color = if (isRecording) accent else textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val controlPane: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod
                            .clip(RoundedCornerShape(18.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(18.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("步骤：先基准归零自检 → 点开始录制 → 按住下方微调 → 保存选迎宾1或2", color = textSecondary, fontSize = 10.5.sp)

                        // 第一行：基准归零 + 开始/保存录制
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(capsuleSurface)
                                    .border(1.dp, capsuleBorderCol, RoundedCornerShape(12.dp))
                                    .clickable { SeatMotorController.startBaselineZero(context) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("① 基准归零自检", color = capsuleTextCol, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            if (!isRecording) {
                                Box(
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(accent.copy(alpha = 0.20f))
                                        .border(1.2.dp, accent, RoundedCornerShape(12.dp))
                                        .clickable { SeatMotorController.startRecording() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("② 开始录制", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF16A34A))
                                        .clickable { showSaveSlotPicker = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("完成录制并保存", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                                Box(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(capsuleSurface)
                                        .border(1.dp, capsuleBorderCol, RoundedCornerShape(12.dp))
                                        .clickable { SeatMotorController.cancelRecording() }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("取消", color = capsuleTextCol, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // 弹窗内直控 3 轴（按住即动，松手即停，实时累计净秒数）
                        Text("按住微调副驾座椅（实时联动左侧预览画面）", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            ModalAxisHoldRow(
                                label = "前后滑轨",
                                leftText = "◀ 向前",
                                rightText = "向后 ▶",
                                leftActive = animAxis == SeatAxis.SLIDE && animDir > 0,
                                rightActive = animAxis == SeatAxis.SLIDE && animDir < 0,
                                surface = capsuleSurface,
                                borderCol = capsuleBorderCol,
                                textCol = capsuleTextCol,
                                textSecondary = textSecondary,
                                accent = accent,
                                onLeftPress = {
                                    onAnimChange(SeatAxis.SLIDE, 1)
                                    SeatMotorController.startMove(context, SeatAxis.SLIDE, true, SeatMotorController.AREA_PASSENGER)
                                },
                                onLeftRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.SLIDE, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightPress = {
                                    onAnimChange(SeatAxis.SLIDE, -1)
                                    SeatMotorController.startMove(context, SeatAxis.SLIDE, false, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.SLIDE, SeatMotorController.AREA_PASSENGER)
                                }
                            )
                            ModalAxisHoldRow(
                                label = "靠背角度",
                                leftText = "↖ 立起",
                                rightText = "后仰 ↘",
                                leftActive = animAxis == SeatAxis.RECLINE && animDir > 0,
                                rightActive = animAxis == SeatAxis.RECLINE && animDir < 0,
                                surface = capsuleSurface,
                                borderCol = capsuleBorderCol,
                                textCol = capsuleTextCol,
                                textSecondary = textSecondary,
                                accent = accent,
                                onLeftPress = {
                                    onAnimChange(SeatAxis.RECLINE, 1)
                                    SeatMotorController.startMove(context, SeatAxis.RECLINE, true, SeatMotorController.AREA_PASSENGER)
                                },
                                onLeftRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.RECLINE, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightPress = {
                                    onAnimChange(SeatAxis.RECLINE, -1)
                                    SeatMotorController.startMove(context, SeatAxis.RECLINE, false, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.RECLINE, SeatMotorController.AREA_PASSENGER)
                                }
                            )
                            ModalAxisHoldRow(
                                label = "座椅高低",
                                leftText = "▲ 升高",
                                rightText = "降低 ▼",
                                leftActive = animAxis == SeatAxis.HEIGHT && animDir > 0,
                                rightActive = animAxis == SeatAxis.HEIGHT && animDir < 0,
                                surface = capsuleSurface,
                                borderCol = capsuleBorderCol,
                                textCol = capsuleTextCol,
                                textSecondary = textSecondary,
                                accent = accent,
                                onLeftPress = {
                                    onAnimChange(SeatAxis.HEIGHT, 1)
                                    SeatMotorController.startMove(context, SeatAxis.HEIGHT, true, SeatMotorController.AREA_PASSENGER)
                                },
                                onLeftRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightPress = {
                                    onAnimChange(SeatAxis.HEIGHT, -1)
                                    SeatMotorController.startMove(context, SeatAxis.HEIGHT, false, SeatMotorController.AREA_PASSENGER)
                                },
                                onRightRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, SeatMotorController.AREA_PASSENGER)
                                }
                            )
                        }

                        // 底部：预览回放 + 急停
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (currentSlot.saved) accent.copy(alpha = 0.16f) else bgPanel)
                                    .border(1.dp, if (currentSlot.saved) accent else border, RoundedCornerShape(12.dp))
                                    .clickable { SeatMotorController.recallPassengerSlot(context, selectedSlotIdx) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "▶ 预览回放 $slotName",
                                    color = if (currentSlot.saved) accent else textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(0.7f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFE11D48))
                                    .clickable {
                                        onAnimChange(null, 0)
                                        SeatMotorController.stopAll(context)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("急停", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                if (isPortrait) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        previewPane(Modifier.fillMaxWidth())
                        controlPane(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        previewPane(Modifier.weight(0.95f).fillMaxHeight())
                        controlPane(Modifier.weight(1.15f).fillMaxHeight())
                    }
                }
            }

            if (showSaveSlotPicker && isRecording) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable { showSaveSlotPicker = false },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .widthIn(max = 420.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (isLightMode) Color(0xFFF8FAFC) else Color(0xFF0F1D32))
                            .border(1.4.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                            .clickable(enabled = false) {}
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "选择保存位置",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            "本次录制：${SeatMotorController.formatRecordingSummary()}",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            slots.forEach { slot ->
                                val subtitle = if (slot.index == 0) "开副驾门自动执行" else "手动一键切换位置"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bgCard)
                                        .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                        .clickable {
                                            SeatMotorController.saveRecordingToSlot(context, slot.index)
                                            SeatMotorController.selectSlot(context, slot.index)
                                            showSaveSlotPicker = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "保存到 ${slot.label}",
                                            color = textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(subtitle, color = textSecondary, fontSize = 10.5.sp)
                                    }
                                    Text(
                                        if (slot.saved) "覆盖原记录" else "未录制",
                                        color = if (slot.saved) Color(0xFFF59E0B) else Color(0xFF22C55E),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(capsuleSurface)
                                    .border(1.dp, capsuleBorderCol, RoundedCornerShape(12.dp))
                                    .clickable { showSaveSlotPicker = false },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("继续微调", color = capsuleTextCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFE11D48).copy(alpha = 0.16f))
                                    .border(1.dp, Color(0xFFE11D48).copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        showSaveSlotPicker = false
                                        SeatMotorController.cancelRecording()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("放弃录制", color = Color(0xFFE11D48), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalAxisHoldRow(
    label: String,
    leftText: String,
    rightText: String,
    leftActive: Boolean,
    rightActive: Boolean,
    surface: Color,
    borderCol: Color,
    textCol: Color,
    textSecondary: Color,
    accent: Color,
    onLeftPress: () -> Unit,
    onLeftRelease: () -> Unit,
    onRightPress: () -> Unit,
    onRightRelease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(surface)
                .border(1.dp, if (leftActive || rightActive) accent else borderCol, RoundedCornerShape(12.dp))
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingCapsuleArrow(leftText, leftActive, textCol, accent, onLeftPress, onLeftRelease, Modifier.weight(1f))
            Box(modifier = Modifier.width(1.dp).height(16.dp).background(borderCol.copy(alpha = 0.6f)))
            FloatingCapsuleArrow(rightText, rightActive, textCol, accent, onRightPress, onRightRelease, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FloatingCapsulePair(
    topLabel: String,
    bottomLabel: String,
    topActive: Boolean,
    bottomActive: Boolean,
    surfaceColor: Color,
    borderColor: Color,
    textColor: Color,
    shadowDp: androidx.compose.ui.unit.Dp,
    accent: Color,
    onTopPress: () -> Unit,
    onTopRelease: () -> Unit,
    onBottomPress: () -> Unit,
    onBottomRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .shadow(shadowDp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(surfaceColor)
            .border(
                1.3.dp,
                if (topActive || bottomActive) accent else borderColor,
                RoundedCornerShape(22.dp)
            )
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        FloatingCapsuleArrow(topLabel, topActive, textColor, accent, onTopPress, onTopRelease)
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(1.dp)
                .background(borderColor.copy(alpha = 0.55f))
        )
        FloatingCapsuleArrow(bottomLabel, bottomActive, textColor, accent, onBottomPress, onBottomRelease)
    }
}

@Composable
private fun FloatingCapsuleArrow(
    label: String,
    active: Boolean,
    textColor: Color,
    accent: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val hi = active || pressed
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (hi) accent else Color.Transparent)
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPress()
                        try {
                            awaitRelease()
                        } finally {
                            pressed = false
                            onRelease()
                        }
                    }
                )
            }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (hi) Color.White else textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AnimatedSeatDiagram(
    heatLevel: Int,
    ventLevel: Int,
    activeAxis: SeatAxis?,
    activeDir: Int,
    slideProgress: Float,
    accent: Color,
    isLightMode: Boolean,
    modifier: Modifier = Modifier
) {
    // 座椅横向位移直接跟随 slideProgress 线性平滑移动，与刻度尺完全同步
    val slideOffset by animateFloatAsState(
        targetValue = (slideProgress.coerceIn(0f, 1f) - 0.5f) * 28f,
        animationSpec = tween(55),
        label = "slide"
    )
    val liftOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.HEIGHT) -activeDir * 11f else 0f,
        animationSpec = tween(220),
        label = "lift"
    )
    val reclineDeg by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.RECLINE) -activeDir * 16f else 0f,
        animationSpec = tween(220),
        label = "recline"
    )
    val cushionTilt by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.CUSHION) activeDir * 11f else 0f,
        animationSpec = tween(220),
        label = "cushion"
    )

    // 部位实时发光强度（松手后 0.3s 柔和消散）
    val slideGlow by animateFloatAsState(if (activeAxis == SeatAxis.SLIDE) 1f else 0f, tween(300), label = "g_slide")
    val heightGlow by animateFloatAsState(if (activeAxis == SeatAxis.HEIGHT) 1f else 0f, tween(300), label = "g_height")
    val reclineGlow by animateFloatAsState(if (activeAxis == SeatAxis.RECLINE) 1f else 0f, tween(300), label = "g_recline")
    val cushionGlow by animateFloatAsState(if (activeAxis == SeatAxis.CUSHION) 1f else 0f, tween(300), label = "g_cushion")

    Canvas(modifier = modifier.padding(4.dp)) {
        val w = size.width
        val h = size.height
        val railY = h * 0.87f

        // 柔和底座阴影
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = if (isLightMode) 0.16f else 0.42f),
                    Color.Transparent
                ),
                center = Offset(w * 0.48f, railY + 7f),
                radius = w * 0.42f
            ),
            topLeft = Offset(w * 0.12f, railY - 1f),
            size = Size(w * 0.76f, 16f)
        )

        // 滑轨
        if (slideGlow > 0.01f) {
            drawRoundRect(
                color = accent.copy(alpha = 0.30f * slideGlow),
                topLeft = Offset(w * 0.12f, railY - 7f),
                size = Size(w * 0.76f, 14f),
                cornerRadius = CornerRadius(7f, 7f)
            )
        }
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = if (isLightMode) {
                    listOf(Color(0x3364748B), Color(0x88475569), Color(0x3364748B))
                } else {
                    listOf(Color(0x18FFFFFF), Color(0x48FFFFFF), Color(0x18FFFFFF))
                }
            ),
            topLeft = Offset(w * 0.14f, railY - 3.5f),
            size = Size(w * 0.72f, 7f),
            cornerRadius = CornerRadius(3.5f, 3.5f)
        )
        drawLine(
            if (slideGlow > 0.05f) accent.copy(alpha = 0.55f + 0.45f * slideGlow) else Color(0xFF475569),
            Offset(w * 0.22f, railY),
            Offset(w * 0.78f, railY),
            strokeWidth = 2.8f + 1.8f * slideGlow,
            cap = StrokeCap.Round
        )

        val sx = slideOffset * density * 0.45f
        val sy = liftOffset * density * 0.45f
        val pivot = Offset(w * 0.58f + sx, h * 0.68f + sy)

        // 空调状态联动柔和环境光晕
        val auraColor = when {
            heatLevel > 0 -> Color(0xFFFF6B4A)
            ventLevel > 0 -> Color(0xFF38BDF8)
            else -> null
        }
        if (auraColor != null) {
            val lvl = if (heatLevel > 0) heatLevel else ventLevel
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(auraColor.copy(alpha = 0.22f + lvl * 0.09f), Color.Transparent),
                    center = Offset(pivot.x - w * 0.08f, pivot.y - h * 0.12f),
                    radius = w * 0.48f
                ),
                center = Offset(pivot.x - w * 0.08f, pivot.y - h * 0.12f),
                radius = w * 0.48f
            )
        }

        val bodyBrush = if (isLightMode) {
            Brush.verticalGradient(listOf(Color(0xFF475569), Color(0xFF334155), Color(0xFF1E293B)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF64748B), Color(0xFF3B475C), Color(0xFF1E293B)))
        }
        val baseSeam = when {
            auraColor != null -> auraColor.copy(alpha = 0.75f)
            isLightMode -> Color(0xFF94A3B8).copy(alpha = 0.75f)
            else -> Color(0xFF94A3B8).copy(alpha = 0.55f)
        }

        // 底座连杆
        val basePath = Path().apply {
            moveTo(w * 0.34f + sx, railY - 1f)
            lineTo(w * 0.40f + sx, pivot.y + 4f)
            lineTo(w * 0.59f + sx, pivot.y + 4f)
            lineTo(w * 0.63f + sx, railY - 1f)
            close()
        }
        drawPath(basePath, color = if (heightGlow > 0.05f) accent.copy(alpha = 0.35f + 0.35f * heightGlow) else Color(0xFF273449))
        if (heightGlow > 0.01f) {
            drawPath(basePath, color = accent.copy(alpha = 0.92f * heightGlow), style = Stroke(width = 3.2f * heightGlow))
        }

        // 曲面靠背 + 流线头枕
        rotate(degrees = reclineDeg, pivot = pivot) {
            val backPath = Path().apply {
                moveTo(pivot.x - w * 0.03f, pivot.y + h * 0.02f)
                cubicTo(
                    pivot.x - w * 0.08f, pivot.y - h * 0.16f,
                    pivot.x - w * 0.02f, pivot.y - h * 0.38f,
                    pivot.x + w * 0.04f, pivot.y - h * 0.41f
                )
                lineTo(pivot.x + w * 0.15f, pivot.y - h * 0.39f)
                cubicTo(
                    pivot.x + w * 0.21f, pivot.y - h * 0.22f,
                    pivot.x + w * 0.18f, pivot.y - h * 0.03f,
                    pivot.x + w * 0.11f, pivot.y + h * 0.04f
                )
                close()
            }
            if (reclineGlow > 0.01f) {
                drawPath(backPath, color = accent.copy(alpha = 0.30f * reclineGlow), style = Stroke(width = 9f * reclineGlow))
            }
            drawPath(backPath, brush = bodyBrush)
            drawPath(
                backPath,
                color = if (reclineGlow > 0.05f) accent else baseSeam,
                style = Stroke(width = 1.9f + 1.6f * reclineGlow)
            )

            val stitch = Path().apply {
                moveTo(pivot.x + w * 0.02f, pivot.y - h * 0.06f)
                quadraticBezierTo(
                    pivot.x + w * 0.00f, pivot.y - h * 0.22f,
                    pivot.x + w * 0.06f, pivot.y - h * 0.34f
                )
            }
            drawPath(stitch, color = baseSeam.copy(alpha = 0.55f), style = Stroke(width = 1.4f, cap = StrokeCap.Round))

            val headPath = Path().apply {
                moveTo(pivot.x + w * 0.02f, pivot.y - h * 0.43f)
                cubicTo(
                    pivot.x - w * 0.02f, pivot.y - h * 0.51f,
                    pivot.x + w * 0.05f, pivot.y - h * 0.56f,
                    pivot.x + w * 0.14f, pivot.y - h * 0.54f
                )
                cubicTo(
                    pivot.x + w * 0.20f, pivot.y - h * 0.51f,
                    pivot.x + w * 0.20f, pivot.y - h * 0.44f,
                    pivot.x + w * 0.13f, pivot.y - h * 0.41f
                )
                close()
            }
            drawPath(headPath, brush = bodyBrush)
            drawPath(
                headPath,
                color = if (reclineGlow > 0.05f || heightGlow > 0.05f) accent else baseSeam.copy(alpha = 0.75f),
                style = Stroke(width = 1.6f + 1.2f * maxOf(reclineGlow, heightGlow))
            )
        }

        // 曲面坐垫
        rotate(degrees = cushionTilt, pivot = pivot) {
            val cushionPath = Path().apply {
                moveTo(pivot.x + w * 0.11f, pivot.y + h * 0.04f)
                cubicTo(
                    pivot.x - w * 0.05f, pivot.y + h * 0.10f,
                    pivot.x - w * 0.27f, pivot.y + h * 0.09f,
                    pivot.x - w * 0.40f, pivot.y + h * 0.04f
                )
                cubicTo(
                    pivot.x - w * 0.45f, pivot.y + h * 0.00f,
                    pivot.x - w * 0.42f, pivot.y - h * 0.07f,
                    pivot.x - w * 0.34f, pivot.y - h * 0.06f
                )
                cubicTo(
                    pivot.x - w * 0.20f, pivot.y - h * 0.03f,
                    pivot.x - w * 0.04f, pivot.y - h * 0.03f,
                    pivot.x + w * 0.07f, pivot.y - h * 0.01f
                )
                close()
            }
            val cGlow = maxOf(cushionGlow, heightGlow * 0.6f)
            if (cGlow > 0.01f) {
                drawPath(cushionPath, color = accent.copy(alpha = 0.30f * cGlow), style = Stroke(width = 9f * cGlow))
            }
            drawPath(cushionPath, brush = bodyBrush)
            drawPath(
                cushionPath,
                color = if (cGlow > 0.05f) accent else baseSeam,
                style = Stroke(width = 1.9f + 1.6f * cGlow)
            )
        }

        val anyGlow = maxOf(slideGlow, heightGlow, reclineGlow, cushionGlow)
        if (anyGlow > 0.02f) {
            drawCircle(Color(0xFF22C55E).copy(alpha = anyGlow), radius = 4.5f, center = pivot)
        }
    }
}

/**
 * 超紧凑单行胶囊式红绿灯语音播报栏
 */
@Composable
fun TrafficLightVoiceCard(
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    val tlCfg by TrafficLightVoiceNotifier.config.collectAsState()

    LaunchedEffect(context) {
        TrafficLightVoiceNotifier.ensureLoaded(context)
    }

    if (isPortrait) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, if (tlCfg.enabled) Color(0xFF22C55E).copy(alpha = 0.45f) else border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("红绿灯语音播报（6 秒防重复）", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                SmallTogglePill(if (tlCfg.enabled) "已开启" else "已关闭", tlCfg.enabled, Color(0xFF22C55E)) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(enabled = !it.enabled) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallTogglePill("红灯", tlCfg.speakRed, Color(0xFFEF4444)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakRed = !it.speakRed) } }
                SmallTogglePill("绿灯", tlCfg.speakGreen, Color(0xFF22C55E)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakGreen = !it.speakGreen) } }
                SmallTogglePill("黄灯", tlCfg.speakYellow, Color(0xFFF59E0B)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakYellow = !it.speakYellow) } }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(bgCard)
                .border(1.dp, if (tlCfg.enabled) Color(0xFF22C55E).copy(alpha = 0.45f) else border, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (tlCfg.enabled) Color(0xFF22C55E) else Color(0xFF64748B)))
                Text("红绿灯语音播报", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                Text("6 秒内不重复提醒", color = textSecondary, fontSize = 10.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallTogglePill("红灯", tlCfg.speakRed, Color(0xFFEF4444)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakRed = !it.speakRed) } }
                SmallTogglePill("绿灯", tlCfg.speakGreen, Color(0xFF22C55E)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakGreen = !it.speakGreen) } }
                SmallTogglePill("黄灯", tlCfg.speakYellow, Color(0xFFF59E0B)) { TrafficLightVoiceNotifier.update(context) { it.copy(speakYellow = !it.speakYellow) } }
                SmallTogglePill(if (tlCfg.enabled) "已开启" else "已关闭", tlCfg.enabled, Color(0xFF22C55E)) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(enabled = !it.enabled) }
                }
            }
        }
    }
}

@Composable
fun SmartDrivingAssistSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    val stCfg by SteeringAngle360Controller.config.collectAsState()
    val stLearning by SteeringAngle360Controller.learning.collectAsState()
    val stAngle by SteeringAngle360Controller.currentAbsAngle.collectAsState()
    val knobCfg by KnobModeController.config.collectAsState()

    LaunchedEffect(context) {
        SteeringAngle360Controller.ensureLoaded(context)
        KnobModeController.ensureLoaded(context)
    }

    val steer360Card: @Composable (Modifier) -> Unit = { mod ->
        val closeDeg = (stCfg.triggerAngleDeg - stCfg.hysteresisDeg).coerceAtLeast(5)
        val maxVisual = (stCfg.triggerAngleDeg * 1.5f).coerceAtLeast(180f)
        val curFrac = (stAngle / maxVisual).coerceIn(0f, 1f)
        val trigFrac = (stCfg.triggerAngleDeg / maxVisual).coerceIn(0.08f, 0.96f)
        val closeFrac = (closeDeg / maxVisual).coerceIn(0.03f, trigFrac)

        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard)
                .border(1.dp, if (stCfg.enabled) accent.copy(alpha = 0.65f) else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("方向盘转角自动弹 360", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text("${stAngle}°", color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    SmallTogglePill(if (stCfg.enabled) "已开启" else "已关闭", stCfg.enabled, accent) {
                        SteeringAngle360Controller.update(context) { it.copy(enabled = !it.enabled) }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(999.dp)).background(bgPanel)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width; val h = size.height
                        drawRect(Color(0x33F59E0B), Offset(w * closeFrac, 0f), Size((w * (trigFrac - closeFrac)).coerceAtLeast(2f), h))
                        drawRoundRect(if (stAngle >= stCfg.triggerAngleDeg) Color(0xFF22C55E) else accent, Offset.Zero, Size(w * curFrac, h), CornerRadius(h / 2f, h / 2f))
                        drawLine(Color(0xFF22C55E), Offset(w * trigFrac, 0f), Offset(w * trigFrac, h), strokeWidth = 3f)
                    }
                }
                Text("回正 ≤ ${closeDeg}° 关 · 触发 ≥ ${stCfg.triggerAngleDeg}° 开 · 车速 ≤ ${stCfg.maxSpeedKmh}km/h", color = textSecondary, fontSize = 9.5.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val canSave = !stLearning || stAngle >= 20
                    Box(
                        modifier = Modifier
                            .weight(1f).height(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(when { !stLearning -> accent.copy(alpha = 0.2f); canSave -> Color(0xFF16A34A); else -> bgPanel })
                            .border(1.dp, when { !stLearning -> accent; canSave -> Color(0xFF16A34A); else -> border }, RoundedCornerShape(8.dp))
                            .clickable {
                                if (stLearning) {
                                    if (stAngle < 20) CockpitBannerBus.show("请先转动方向盘到至少 20° 再点保存")
                                    else {
                                        val saved = SteeringAngle360Controller.saveLearnedAngle(context)
                                        CockpitBannerBus.show("已保存触发角度：${saved}°")
                                    }
                                } else {
                                    SteeringAngle360Controller.startLearning(context)
                                    CockpitBannerBus.show("已开启后台角度抓取，请转动方向盘后点保存")
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            when { !stLearning -> "开始抓取角度"; stAngle < 20 -> "等待转动（需 ≥ 20°）"; else -> "保存角度 (${stAngle}°)" },
                            color = when { !stLearning -> accent; canSave -> Color.White; else -> textSecondary },
                            fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false
                        )
                    }
                    if (stLearning) {
                        Box(
                            modifier = Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(8.dp)).clickable { SteeringAngle360Controller.cancelLearning() }.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) { Text("取消", color = textSecondary, fontSize = 10.sp) }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStepper("防抖余量", "${stCfg.hysteresisDeg}°", bgPanel, border, textPrimary, textSecondary,
                    { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg - 5) } },
                    { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg + 5) } },
                    Modifier.weight(1f))
                MiniStepper("最高车速", "${stCfg.maxSpeedKmh}", bgPanel, border, textPrimary, textSecondary,
                    { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh - 5) } },
                    { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh + 5) } },
                    Modifier.weight(1f))
            }
        }
    }

    val knobCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard)
                .border(1.dp, if (knobCfg.enabled) accent.copy(alpha = 0.65f) else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("多功能旋钮接管", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    SmallTogglePill(if (knobCfg.enabled) "已接管" else "原车默认", knobCfg.enabled, accent) {
                        KnobModeController.setEnabled(context, !knobCfg.enabled)
                    }
                }
                Text("点选启用的旋转模式（至少保留 1 项），停留后自动锁定调节。", color = textSecondary, fontSize = 9.5.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KnobMode.values().forEach { mode ->
                        val on = mode in knobCfg.enabledModes
                        Box(
                            modifier = Modifier
                                .weight(1f).height(30.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (on) accent.copy(alpha = 0.22f) else bgPanel)
                                .border(1.dp, if (on) accent else border, RoundedCornerShape(8.dp))
                                .clickable { KnobModeController.toggleMode(context, mode) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${mode.shortIcon} ${mode.label}", color = if (on) accent else textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStepper("停留锁定", String.format("%.1fs", knobCfg.dwellLockMs / 1000f), bgPanel, border, textPrimary, textSecondary,
                    { KnobModeController.adjustDwellMs(context, -200L) }, { KnobModeController.adjustDwellMs(context, 200L) }, Modifier.weight(1f))
                MiniStepper("自动隐藏", String.format("%.1fs", knobCfg.autoHideMs / 1000f), bgPanel, border, textPrimary, textSecondary,
                    { KnobModeController.adjustHideMs(context, -500L) }, { KnobModeController.adjustHideMs(context, 500L) }, Modifier.weight(1f))
            }
        }
    }

    if (isPortrait) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            steer360Card(Modifier.fillMaxWidth())
            knobCard(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            steer360Card(Modifier.weight(1f).fillMaxHeight())
            knobCard(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
fun KnobModeFloatingOverlay(
    state: KnobOverlayState,
    accent: Color,
    onDismiss: () -> Unit
) {
    if (!state.visible) return
    val shownModes = KnobMode.values().filter { it in state.enabledModes }.ifEmpty { KnobMode.values().toList() }
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)).clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 240.dp, max = 380.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xE60B1D33))
                .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shownModes.forEach { mode ->
                    val active = state.selectedMode == mode
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                            .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(mode.shortIcon, color = if (active) accent else Color.White.copy(alpha = 0.65f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        Text(mode.label, color = if (active) Color.White else Color.White.copy(alpha = 0.65f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                if (state.lockedInMode) "${state.selectedMode.label} · ${state.valueText}" else "选择：${state.selectedMode.label}（${state.valueText}）",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SmallTogglePill(label: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) color.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (on) color else Color.White.copy(alpha = 0.15f), RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (on) color else Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun MiniStepper(
    label: String,
    value: String,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = textSecondary, fontSize = 9.5.sp, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("−", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onMinus() }.padding(horizontal = 3.dp))
            Text(value, color = textPrimary, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            Text("+", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onPlus() }.padding(horizontal = 3.dp))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Seat3DStage(
    isDark: Boolean,
    bgColor: Color,
    accent: Color,
    slideProgress: Float,
    heightProgress: Float,
    reclineProgress: Float,
    cushionProgress: Float,
    heatLevel: Int,
    ventLevel: Int,
    activeAxis: String,
    activeDir: Int,
    onReady: () -> Unit,
    onFallback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentHex = remember(accent) {
        String.format("#%06X", 0xFFFFFF and accent.toArgb())
    }
    val bgHex = remember(bgColor) {
        String.format("#%06X", 0xFFFFFF and bgColor.toArgb())
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }

    val stateJson = remember(
        isDark, bgHex, accentHex, slideProgress, heightProgress, reclineProgress,
        cushionProgress, heatLevel, ventLevel, activeAxis, activeDir
    ) {
        "{\"isDark\":$isDark,\"bgHex\":\"$bgHex\",\"accentHex\":\"$accentHex\",\"slide\":$slideProgress," +
            "\"height\":$heightProgress,\"recline\":$reclineProgress,\"cushion\":$cushionProgress," +
            "\"heat\":$heatLevel,\"vent\":$ventLevel,\"activeAxis\":\"$activeAxis\",\"activeDir\":$activeDir}"
    }

    LaunchedEffect(pageLoaded, stateJson) {
        if (pageLoaded) {
            webViewRef?.evaluateJavascript("window.Seat3D && window.Seat3D.setState($stateJson);", null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.evaluateJavascript("window.Seat3D && window.Seat3D.setActive(false);", null)
                    wv.onPause()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(bgColor.toArgb())
                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onSeat3DReady() {
                        post { onReady() }
                    }

                    @JavascriptInterface
                    fun onWebGLError(@Suppress("UNUSED_PARAMETER") code: String) {
                        post { onFallback() }
                    }
                }, "AndroidSeat3D")
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pageLoaded = true
                        view?.evaluateJavascript("window.Seat3D && window.Seat3D.setState($stateJson);", null)
                    }
                }
                loadUrl("file:///android_asset/seat3d.html")
                webViewRef = this
            }
        },
        modifier = modifier
    )
}

