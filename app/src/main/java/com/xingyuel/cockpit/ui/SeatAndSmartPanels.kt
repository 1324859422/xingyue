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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.*

/**
 * V16.1 小米澎湃极简风「座椅总控台」：
 * - 无硬边框、大留白、统一胶囊按钮（与上方空调总控台风格一致）
 * - 移除重复的加热/通风开关（仅随上方状态渲染座椅背后柔和光晕）
 * - 座椅侧影本身作为视觉中心，4 个半透明悬浮胶囊贴在对应部位旁，按住实时动画调节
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
    val motorStatus by SeatMotorController.statusText.collectAsState()
    val movingAxis by SeatMotorController.movingAxis.collectAsState()
    val reversedMap by SeatMotorController.reversedMap.collectAsState()

    var calibrateMode by remember { mutableStateOf(false) }
    var activeMemoryIdx by remember { mutableIntStateOf(0) }
    var driverAnimAxis by remember { mutableStateOf<SeatAxis?>(null) }
    var driverAnimDir by remember { mutableIntStateOf(0) }
    var passAnimAxis by remember { mutableStateOf<SeatAxis?>(null) }
    var passAnimDir by remember { mutableIntStateOf(0) }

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
        onAnimChange: (SeatAxis?, Int) -> Unit,
        headerRight: @Composable () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val arrowHint = when (animAxis) {
            SeatAxis.SLIDE -> if (animDir > 0) "◀ 向前" else if (animDir < 0) "向后 ▶" else ""
            SeatAxis.HEIGHT -> if (animDir > 0) "▲ 升高" else if (animDir < 0) "降低 ▼" else ""
            SeatAxis.RECLINE -> if (animDir > 0) "↖ 前倾" else if (animDir < 0) "后仰 ↘" else ""
            SeatAxis.CUSHION -> if (animDir > 0) "↑ 抬垫" else if (animDir < 0) "放垫 ↓" else ""
            null -> ""
        }

        Column(
            modifier = modifier
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            bgPanel.copy(alpha = 0.72f),
                            bgPanel.copy(alpha = 0.34f)
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 简洁标题行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text(sideTag, color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    if (arrowHint.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x284ADE80))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(arrowHint, color = Color(0xFF4ADE80), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
                headerRight()
            }

            // 视觉中心舞台：大号曲面座椅 + 4 组悬浮胶囊按钮贴在对应部位旁
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isPortrait) 198.dp else 196.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.045f),
                                Color.Transparent
                            )
                        )
                    )
            ) {
                // 中央座椅侧影（按住哪项就动哪项，无通风加热开关）
                AnimatedSeatDiagram(
                    heatLevel = heat,
                    ventLevel = vent,
                    activeAxis = animAxis,
                    activeDir = animDir,
                    accent = accent,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 14.dp)
                        .size(width = if (isPortrait) 156.dp else 168.dp, height = 160.dp)
                )

                // 左上悬浮胶囊：高低（升 / 降）
                FloatingCapsulePair(
                    topLabel = "▲ 升",
                    bottomLabel = "降 ▼",
                    topActive = animAxis == SeatAxis.HEIGHT && animDir > 0,
                    bottomActive = animAxis == SeatAxis.HEIGHT && animDir < 0,
                    bgCard = bgCard,
                    border = border,
                    textPrimary = textPrimary,
                    accent = accent,
                    onTopPress = { onAnimChange(SeatAxis.HEIGHT, 1); SeatMotorController.startMove(context, SeatAxis.HEIGHT, true, areaId) },
                    onTopRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId) },
                    onBottomPress = { onAnimChange(SeatAxis.HEIGHT, -1); SeatMotorController.startMove(context, SeatAxis.HEIGHT, false, areaId) },
                    onBottomRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 4.dp, top = 16.dp)
                )

                // 右上悬浮胶囊：靠背（前倾 / 后仰）
                FloatingCapsulePair(
                    topLabel = "↖ 前",
                    bottomLabel = "后 ↘",
                    topActive = animAxis == SeatAxis.RECLINE && animDir > 0,
                    bottomActive = animAxis == SeatAxis.RECLINE && animDir < 0,
                    bgCard = bgCard,
                    border = border,
                    textPrimary = textPrimary,
                    accent = accent,
                    onTopPress = { onAnimChange(SeatAxis.RECLINE, 1); SeatMotorController.startMove(context, SeatAxis.RECLINE, true, areaId) },
                    onTopRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId) },
                    onBottomPress = { onAnimChange(SeatAxis.RECLINE, -1); SeatMotorController.startMove(context, SeatAxis.RECLINE, false, areaId) },
                    onBottomRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp, top = 16.dp)
                )

                // 左下悬浮胶囊：坐垫（抬 / 放）
                FloatingCapsulePair(
                    topLabel = "↑ 抬",
                    bottomLabel = "放 ↓",
                    topActive = animAxis == SeatAxis.CUSHION && animDir > 0,
                    bottomActive = animAxis == SeatAxis.CUSHION && animDir < 0,
                    bgCard = bgCard,
                    border = border,
                    textPrimary = textPrimary,
                    accent = accent,
                    onTopPress = { onAnimChange(SeatAxis.CUSHION, 1); SeatMotorController.startMove(context, SeatAxis.CUSHION, true, areaId) },
                    onTopRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId) },
                    onBottomPress = { onAnimChange(SeatAxis.CUSHION, -1); SeatMotorController.startMove(context, SeatAxis.CUSHION, false, areaId) },
                    onBottomRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId) },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 4.dp, bottom = 44.dp)
                )

                // 底部居中悬浮横胶囊：前后滑动
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard.copy(alpha = 0.78f))
                        .border(
                            1.dp,
                            if (animAxis == SeatAxis.SLIDE) accent.copy(alpha = 0.85f) else border.copy(alpha = 0.45f),
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FloatingCapsuleArrow(
                        label = "◀ 前",
                        active = animAxis == SeatAxis.SLIDE && animDir > 0,
                        textPrimary = textPrimary,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.SLIDE, 1); SeatMotorController.startMove(context, SeatAxis.SLIDE, true, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId) }
                    )
                    Text(
                        "前后",
                        color = textSecondary.copy(alpha = 0.72f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    FloatingCapsuleArrow(
                        label = "后 ▶",
                        active = animAxis == SeatAxis.SLIDE && animDir < 0,
                        textPrimary = textPrimary,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.SLIDE, -1); SeatMotorController.startMove(context, SeatAxis.SLIDE, false, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId) }
                    )
                }
            }

            // 仅在点击顶栏「方向校准」后展开的胶囊条，日常隐藏保持清爽
            if (calibrateMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SeatAxis.values().forEach { axis ->
                        val rev = reversedMap["${areaId}_${axis.key}"] == true
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (rev) Color(0x33F59E0B) else bgCard.copy(alpha = 0.7f))
                                .border(
                                    1.dp,
                                    if (rev) Color(0xFFF59E0B) else border.copy(alpha = 0.4f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { SeatMotorController.toggleReversed(context, axis, areaId) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${axis.label}${if (rev) "·反" else ""}",
                                color = if (rev) Color(0xFFFDE68A) else textSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
                if (movingAxis != null) accent.copy(alpha = 0.7f) else border.copy(alpha = 0.5f),
                RoundedCornerShape(22.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 统一胶囊顶栏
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
                        .background(if (movingAxis != null) Color(0x264ADE80) else bgPanel.copy(alpha = 0.75f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        motorStatus,
                        color = if (movingAxis != null) Color(0xFF4ADE80) else textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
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
                        .height(27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (calibrateMode) Color(0x33F59E0B) else bgPanel.copy(alpha = 0.85f))
                        .border(
                            1.dp,
                            if (calibrateMode) Color(0xFFF59E0B) else border.copy(alpha = 0.45f),
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { calibrateMode = !calibrateMode }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (calibrateMode) "完成校准" else "方向校准",
                        color = if (calibrateMode) Color(0xFFFDE68A) else textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .height(27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFE11D48))
                        .clickable {
                            driverAnimAxis = null; driverAnimDir = 0
                            passAnimAxis = null; passAnimDir = 0
                            SeatMotorController.stopAll(context)
                        }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("急停", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }

        val driverHeaderRight: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                (0..2).forEach { idx ->
                    val selected = activeMemoryIdx == idx
                    Box(
                        modifier = Modifier
                            .size(width = 28.dp, height = 22.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) accent.copy(alpha = 0.25f) else bgCard.copy(alpha = 0.7f))
                            .border(
                                1.dp,
                                if (selected) accent.copy(alpha = 0.75f) else border.copy(alpha = 0.35f),
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                activeMemoryIdx = idx
                                onRecallDriverMemory(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${idx + 1}",
                            color = if (selected) accent else textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        val passHeaderRight: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(bgCard.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text("按住移动 · 松手即停", color = textSecondary, fontSize = 9.5.sp, maxLines = 1, softWrap = false)
            }
        }

        if (isPortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HyperSeatCard(
                    title = "主驾",
                    sideTag = "左",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.fillMaxWidth()
                )
                HyperSeatCard(
                    title = "副驾",
                    sideTag = "右",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HyperSeatCard(
                    title = "主驾",
                    sideTag = "左",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.weight(1f)
                )
                HyperSeatCard(
                    title = "副驾",
                    sideTag = "右",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    headerRight = passHeaderRight,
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
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    accent: Color,
    onTopPress: () -> Unit,
    onTopRelease: () -> Unit,
    onBottomPress: () -> Unit,
    onBottomRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgCard.copy(alpha = 0.78f))
            .border(
                1.dp,
                if (topActive || bottomActive) accent.copy(alpha = 0.85f) else border.copy(alpha = 0.45f),
                RoundedCornerShape(999.dp)
            )
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FloatingCapsuleArrow(topLabel, topActive, textPrimary, accent, onTopPress, onTopRelease)
        FloatingCapsuleArrow(bottomLabel, bottomActive, textPrimary, accent, onBottomPress, onBottomRelease)
    }
}

@Composable
private fun FloatingCapsuleArrow(
    label: String,
    active: Boolean,
    textPrimary: Color,
    accent: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val hi = active || pressed
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (hi) accent.copy(alpha = 0.30f) else Color.Transparent)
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (hi) Color.White else textPrimary.copy(alpha = 0.86f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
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
    accent: Color,
    modifier: Modifier = Modifier
) {
    val slideOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.SLIDE) -activeDir * 12f else 0f,
        animationSpec = tween(240), label = "slide"
    )
    val liftOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.HEIGHT) -activeDir * 10f else 0f,
        animationSpec = tween(240), label = "lift"
    )
    val reclineDeg by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.RECLINE) -activeDir * 16f else 0f,
        animationSpec = tween(240), label = "recline"
    )
    val cushionTilt by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.CUSHION) activeDir * 10f else 0f,
        animationSpec = tween(240), label = "cushion"
    )

    Canvas(modifier = modifier.padding(4.dp)) {
        val w = size.width
        val h = size.height
        val railY = h * 0.88f

        // 柔和阳极氧化滑轨
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0x14FFFFFF), Color(0x40FFFFFF), Color(0x14FFFFFF))
            ),
            topLeft = Offset(w * 0.14f, railY - 3f),
            size = Size(w * 0.72f, 6f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        drawLine(
            if (activeAxis == SeatAxis.SLIDE) accent else Color(0xFF475569),
            Offset(w * 0.24f, railY),
            Offset(w * 0.76f, railY),
            strokeWidth = 2.4f,
            cap = StrokeCap.Round
        )

        val sx = slideOffset * density * 0.45f
        val sy = liftOffset * density * 0.45f
        val pivot = Offset(w * 0.58f + sx, h * 0.69f + sy)

        // 加热/通风柔和环境光晕（无开关，仅与上方空调联动反馈）
        val auraColor = when {
            heatLevel > 0 -> Color(0xFFFF6B4A)
            ventLevel > 0 -> Color(0xFF38BDF8)
            else -> null
        }
        if (auraColor != null) {
            val lvl = if (heatLevel > 0) heatLevel else ventLevel
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(auraColor.copy(alpha = 0.20f + lvl * 0.08f), Color.Transparent),
                    center = Offset(pivot.x - w * 0.10f, pivot.y - h * 0.12f),
                    radius = w * 0.46f
                ),
                center = Offset(pivot.x - w * 0.10f, pivot.y - h * 0.12f),
                radius = w * 0.46f
            )
        }

        val bodyBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFF64748B), Color(0xFF3B475C), Color(0xFF1E293B))
        )
        val seamColor = when {
            activeAxis != null -> accent.copy(alpha = 0.92f)
            auraColor != null -> auraColor.copy(alpha = 0.72f)
            else -> Color(0xFF94A3B8).copy(alpha = 0.55f)
        }

        // 底座隐藏连杆
        val basePath = Path().apply {
            moveTo(w * 0.34f + sx, railY - 1f)
            lineTo(w * 0.40f + sx, pivot.y + 4f)
            lineTo(w * 0.59f + sx, pivot.y + 4f)
            lineTo(w * 0.63f + sx, railY - 1f)
            close()
        }
        drawPath(basePath, color = Color(0xFF273449))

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
            drawPath(backPath, brush = bodyBrush)
            drawPath(backPath, color = if (activeAxis == SeatAxis.RECLINE) accent else seamColor, style = Stroke(width = 1.8f))

            val stitch = Path().apply {
                moveTo(pivot.x + w * 0.02f, pivot.y - h * 0.06f)
                quadraticBezierTo(
                    pivot.x + w * 0.00f, pivot.y - h * 0.22f,
                    pivot.x + w * 0.06f, pivot.y - h * 0.34f
                )
            }
            drawPath(stitch, color = seamColor.copy(alpha = 0.55f), style = Stroke(width = 1.3f, cap = StrokeCap.Round))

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
            drawPath(headPath, color = seamColor.copy(alpha = 0.72f), style = Stroke(width = 1.5f))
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
            drawPath(cushionPath, brush = bodyBrush)
            drawPath(cushionPath, color = if (activeAxis == SeatAxis.CUSHION) accent else seamColor, style = Stroke(width = 1.8f))
        }

        if (activeAxis != null) {
            drawCircle(Color(0xFF4ADE80), radius = 4f, center = pivot)
        }
    }
}

/**
 * V15.97 超紧凑单行胶囊式红绿灯语音播报栏（放入「音效提示」分类栏下方，不占顶部大块高度）。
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
                                SteeringAngle360Controller.startLearning()
                                CockpitBannerBus.show("请转动方向盘到目标角度后再点保存")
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
