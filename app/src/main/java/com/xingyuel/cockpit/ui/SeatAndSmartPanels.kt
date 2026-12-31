package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.xingyuel.cockpit.automation.*
import java.util.Locale

/**
 * V16.3 全新「座椅总控台」：
 * - 左右座椅侧影放大 1.4x 居中稳稳摆放 + 柔和底座阴影，底部无冗余加热/通风开关（仅保留空调联动光晕）
 * - 日间浅色模式高对比度实体胶囊（清晰浅灰底色 + 轻微阴影 + 加粗字号与箭头）
 * - 直觉重排放大按钮：升降（头枕上方）、前后（滑轨正下方实体长胶囊）、靠背（靠背弧线后方）、坐垫（仅主驾，移除副驾）
 * - 部位实时发光 + 0.3s 柔和消散 + 滑轨下方极简刻度尺（前 —— · —— 后）
 * - 副驾迎宾总开关 + 迎宾/1/2 槽位 + 基准归零/开始录制/保存（按住净时间录制 + 双层防堵转）
 * - 方向校准改为全局顶部悬浮胶囊，0px 布局位移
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

    val capsuleSurface = if (isLightMode) Color(0xFFE6ECF5) else bgCard.copy(alpha = 0.86f)
    val capsuleBorderCol = if (isLightMode) Color(0xFF94A3B8) else border.copy(alpha = 0.65f)
    val capsuleTextCol = if (isLightMode) Color(0xFF0F172A) else textPrimary
    val capsuleShadow = if (isLightMode) 4.dp else 2.dp

    LaunchedEffect(context) {
        SeatMotorController.ensureLoaded(context)
    }
    DisposableEffect(context) {
        onDispose { SeatMotorController.stopAll(context) }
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
        showCushionControls: Boolean,
        recordingText: String?,
        onAnimChange: (SeatAxis?, Int) -> Unit,
        headerRight: @Composable () -> Unit,
        footerBar: (@Composable () -> Unit)? = null,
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

            // 视觉中心舞台：1.45x 放大曲面座椅侧影 + 按直觉重排的实体大胶囊按钮
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isPortrait) 264.dp else 258.dp)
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
                // 中央放大的座椅侧影（含柔和底座阴影、部位实时发光 + 0.3s 柔和消散）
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
                        .size(width = if (isPortrait) 216.dp else 232.dp, height = 204.dp)
                )

                // 1. 升降（▲ 升 / ▼ 降）：放大放在座椅正上方 / 头枕上方一侧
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
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = 8.dp)
                )

                // 2. 靠背（↖ 立 / ↘ 仰）：放大贴在靠背弧线后方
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

                // 3. 坐垫（↑ 抬 / ↓ 放）：仅主驾保留在坐垫前端下方，副驾直接移除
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
                        },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = 68.dp)
                    )
                }

                // 4. 滑轨下方：极简刻度尺（前 —— · —— 后）+ 拉长加粗的横向实体长胶囊（◀ 前 | 后 ▶）
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // 极简刻度尺 + 录制实时净秒数
                    Row(
                        modifier = Modifier.fillMaxWidth(0.86f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("前", color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cy = size.height / 2f
                                drawLine(
                                    color = if (isLightMode) Color(0xFFCBD5E1) else Color(0xFF475569),
                                    start = Offset(0f, cy),
                                    end = Offset(size.width, cy),
                                    strokeWidth = 2.4f,
                                    cap = StrokeCap.Round
                                )
                                // 刻度小点
                                listOf(0.25f, 0.5f, 0.75f).forEach { tick ->
                                    drawCircle(
                                        color = if (isLightMode) Color(0xFF94A3B8) else Color(0xFF64748B),
                                        radius = 2f,
                                        center = Offset(size.width * tick, cy)
                                    )
                                }
                                val dotX = (size.width * slideProgress).coerceIn(5f, size.width - 5f)
                                if (animAxis == SeatAxis.SLIDE) {
                                    drawCircle(accent.copy(alpha = 0.28f), radius = 8f, center = Offset(dotX, cy))
                                }
                                drawCircle(accent, radius = 4.2f, center = Offset(dotX, cy))
                            }
                        }
                        Text("后", color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }

                    if (!recordingText.isNullOrBlank()) {
                        Text(
                            text = recordingText,
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // 拉长加粗的横向实体长胶囊：◀ 前  |  后 ▶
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

            if (footerBar != null) {
                footerBar()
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
        // 顶栏：标题 + 状态胶囊 + 方向校准（弹悬浮胶囊） + 急停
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

        // 副驾右侧：副驾迎宾总开关 + 极简槽位胶囊「迎宾 / 1 / 2」
        val passHeaderRight: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (welcomeEnabled) Color(0xFF16A34A) else capsuleSurface)
                        .border(1.dp, if (welcomeEnabled) Color(0xFF16A34A) else capsuleBorderCol, RoundedCornerShape(999.dp))
                        .clickable { SeatMotorController.setWelcomeEnabled(context, !welcomeEnabled) }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (welcomeEnabled) "迎宾开" else "迎宾关",
                        color = if (welcomeEnabled) Color.White else capsuleTextCol,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                passSlots.forEach { slot ->
                    val selected = selectedPassSlot == slot.index
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) accent else capsuleSurface)
                            .border(
                                1.dp,
                                if (selected) accent else if (slot.saved) accent.copy(alpha = 0.55f) else capsuleBorderCol,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                SeatMotorController.selectSlot(context, slot.index)
                                if (!isRecording) {
                                    SeatMotorController.recallPassengerSlot(context, slot.index)
                                } else {
                                    CockpitBannerBus.show("已选定保存目标：副驾${if (slot.index == 0) "迎宾位" else "记忆 ${slot.index}"}")
                                }
                            }
                            .padding(horizontal = if (slot.index == 0) 9.dp else 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (slot.saved && !selected) "${slot.label}·" else slot.label,
                            color = if (selected) Color.White else capsuleTextCol,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 副驾底部极简录制条：基准归零 → 开始录制 → 保存（净时间录制）
        val passFooterBar: @Composable () -> Unit = {
            val targetName = if (selectedPassSlot == 0) "迎宾位" else "记忆$selectedPassSlot"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(capsuleSurface)
                        .border(1.dp, capsuleBorderCol, RoundedCornerShape(999.dp))
                        .clickable { SeatMotorController.startBaselineZero(context) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("基准归零", color = capsuleTextCol, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                if (!isRecording) {
                    Box(
                        modifier = Modifier
                            .weight(1.2f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .border(1.2.dp, accent, RoundedCornerShape(999.dp))
                            .clickable { SeatMotorController.startRecording() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("开始录制($targetName)", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1.1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF16A34A))
                            .clickable { SeatMotorController.saveRecordingToSlot(context, selectedPassSlot) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("保存$targetName", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(capsuleSurface)
                            .border(1.dp, capsuleBorderCol, RoundedCornerShape(999.dp))
                            .clickable { SeatMotorController.cancelRecording() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = capsuleTextCol, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        val passRecordingSummary = remember(isRecording, recSlideMs, recReclineMs, recHeightMs) {
            if (!isRecording) null
            else {
                val parts = mutableListOf<String>()
                parts.add(String.format(Locale.US, "前后 %+.1fs", recSlideMs / 1000.0))
                parts.add(String.format(Locale.US, "靠背 %+.1fs", recReclineMs / 1000.0))
                if (recHeightMs != 0L) parts.add(String.format(Locale.US, "高低 %+.1fs", recHeightMs / 1000.0))
                "录制中 · ${parts.joinToString(" · ")}"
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
                    showCushionControls = true,
                    recordingText = null,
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
                    showCushionControls = false,
                    recordingText = passRecordingSummary,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
                    footerBar = passFooterBar,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    showCushionControls = true,
                    recordingText = null,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.weight(1f)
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
                    showCushionControls = false,
                    recordingText = passRecordingSummary,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
                    footerBar = passFooterBar,
                    modifier = Modifier.weight(1f)
                )
            }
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
    val slideOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.SLIDE) -activeDir * 14f else ((slideProgress - 0.5f) * 18f),
        animationSpec = tween(260), label = "slide"
    )
    val liftOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.HEIGHT) -activeDir * 11f else 0f,
        animationSpec = tween(260), label = "lift"
    )
    val reclineDeg by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.RECLINE) -activeDir * 16f else 0f,
        animationSpec = tween(260), label = "recline"
    )
    val cushionTilt by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.CUSHION) activeDir * 11f else 0f,
        animationSpec = tween(260), label = "cushion"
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

        // 柔和底座阴影（让放大后的座椅稳稳落地）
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

        // 滑轨（按前后时高亮发光）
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

        // 空调状态联动柔和环境光晕（仅光晕反馈，无开关）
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

        // 底座连杆（升降时实时高亮发光）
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

        // 曲面靠背 + 流线头枕（调节靠背时高亮发光）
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

        // 曲面坐垫（调节坐垫或高低时高亮发光）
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            steer360Card(Modifier.weight(1f))
            knobCard(Modifier.weight(1f))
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
