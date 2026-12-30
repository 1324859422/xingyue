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
 * V15.97 Apple 极简风「座椅总控台」：
 * - 移除重复的加热/通风（保留在上方空调总控台的胶囊快捷栏）
 * - 每侧采用圆形十字方向手柄（前/后/升/降）+ 可动座椅建模 + 靠背/坐垫竖向摇杆
 * - 方向反转隐藏在顶栏「校准」开关内，日常界面极简干净，左右严格等高，竖屏优雅适配手机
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
    val movingArea by SeatMotorController.movingArea.collectAsState()
    val reversedMap by SeatMotorController.reversedMap.collectAsState()

    var calibrateMode by remember { mutableStateOf(false) }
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
    fun SeatSideConsole(
        title: String,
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
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 简洁标题行 + 记忆位（主驾）或提示（副驾）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    if (arrowHint.isNotEmpty()) {
                        Text(arrowHint, color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                headerRight()
            }

            // 主交互区：Apple 风格十字手柄 + 动态侧面座椅建模 + 靠背/坐垫竖向摇杆
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1) 动态侧面座椅建模（同步显示上方加热/通风光晕）
                AnimatedSeatDiagram(
                    heatLevel = heat,
                    ventLevel = vent,
                    activeAxis = animAxis,
                    activeDir = animDir,
                    accent = accent,
                    modifier = Modifier
                        .size(width = if (isPortrait) 82.dp else 94.dp, height = 106.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgPanel.copy(alpha = 0.65f))
                        .border(1.dp, if (animAxis != null) accent.copy(alpha = 0.8f) else border, RoundedCornerShape(14.dp))
                )

                // 2) 圆形十字手柄（前 / 后 / 升 / 降 + 中心停止圆点）
                Box(
                    modifier = Modifier.size(106.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(bgPanel.copy(alpha = 0.9f))
                            .border(1.dp, border, CircleShape)
                    )
                    // 上：升
                    DPadHoldArrow(
                        label = "▲",
                        sub = "升",
                        active = animAxis == SeatAxis.HEIGHT && animDir > 0,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.HEIGHT, 1); SeatMotorController.startMove(context, SeatAxis.HEIGHT, true, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId) },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 5.dp)
                    )
                    // 下：降
                    DPadHoldArrow(
                        label = "▼",
                        sub = "降",
                        active = animAxis == SeatAxis.HEIGHT && animDir < 0,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.HEIGHT, -1); SeatMotorController.startMove(context, SeatAxis.HEIGHT, false, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.HEIGHT, areaId) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
                    )
                    // 左：前
                    DPadHoldArrow(
                        label = "◀",
                        sub = "前",
                        active = animAxis == SeatAxis.SLIDE && animDir > 0,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.SLIDE, 1); SeatMotorController.startMove(context, SeatAxis.SLIDE, true, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId) },
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
                    )
                    // 右：后
                    DPadHoldArrow(
                        label = "▶",
                        sub = "后",
                        active = animAxis == SeatAxis.SLIDE && animDir < 0,
                        accent = accent,
                        onPress = { onAnimChange(SeatAxis.SLIDE, -1); SeatMotorController.startMove(context, SeatAxis.SLIDE, false, areaId) },
                        onRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.SLIDE, areaId) },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
                    )
                    // 中心圆点：点按停止当前座椅
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (movingArea == areaId && movingAxis != null) Color(0xFFDC2626) else bgCard)
                            .border(1.dp, if (movingArea == areaId && movingAxis != null) Color(0xFFFCA5A5) else border, CircleShape)
                            .clickable {
                                onAnimChange(null, 0)
                                SeatMotorController.stopAll(context)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (movingArea == areaId && movingAxis != null) Color.White else textSecondary.copy(alpha = 0.7f))
                        )
                    }
                }

                // 3) 靠背 + 坐垫 竖向胶囊摇杆
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SeatRockerCapsule(
                        title = "靠背",
                        topLabel = "↖ 前",
                        bottomLabel = "后 ↘",
                        topActive = animAxis == SeatAxis.RECLINE && animDir > 0,
                        bottomActive = animAxis == SeatAxis.RECLINE && animDir < 0,
                        bgPanel = bgPanel,
                        border = border,
                        textSecondary = textSecondary,
                        accent = accent,
                        onTopPress = { onAnimChange(SeatAxis.RECLINE, 1); SeatMotorController.startMove(context, SeatAxis.RECLINE, true, areaId) },
                        onTopRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId) },
                        onBottomPress = { onAnimChange(SeatAxis.RECLINE, -1); SeatMotorController.startMove(context, SeatAxis.RECLINE, false, areaId) },
                        onBottomRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.RECLINE, areaId) },
                        modifier = Modifier.weight(1f)
                    )
                    SeatRockerCapsule(
                        title = "坐垫",
                        topLabel = "↑ 抬",
                        bottomLabel = "放 ↓",
                        topActive = animAxis == SeatAxis.CUSHION && animDir > 0,
                        bottomActive = animAxis == SeatAxis.CUSHION && animDir < 0,
                        bgPanel = bgPanel,
                        border = border,
                        textSecondary = textSecondary,
                        accent = accent,
                        onTopPress = { onAnimChange(SeatAxis.CUSHION, 1); SeatMotorController.startMove(context, SeatAxis.CUSHION, true, areaId) },
                        onTopRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId) },
                        onBottomPress = { onAnimChange(SeatAxis.CUSHION, -1); SeatMotorController.startMove(context, SeatAxis.CUSHION, false, areaId) },
                        onBottomRelease = { onAnimChange(null, 0); SeatMotorController.stopAxis(context, SeatAxis.CUSHION, areaId) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 仅在点击顶栏「方向校准」后展开，日常隐藏保持极致清爽
            if (calibrateMode) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    SeatAxis.values().forEach { axis ->
                        val rev = reversedMap["${areaId}_${axis.key}"] == true
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (rev) Color(0x33F59E0B) else bgPanel)
                                .border(1.dp, if (rev) Color(0xFFF59E0B) else border, RoundedCornerShape(7.dp))
                                .clickable { SeatMotorController.toggleReversed(context, axis, areaId) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${axis.label}${if (rev) "·反" else ""}",
                                color = if (rev) Color(0xFFFDE68A) else textSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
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
            .clip(RoundedCornerShape(18.dp))
            .background(bgCard)
            .border(1.dp, if (movingAxis != null) accent.copy(alpha = 0.8f) else border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 统一顶栏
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
                Text("座椅总控台", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    motorStatus,
                    color = if (movingAxis != null) Color(0xFF4ADE80) else textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .height(25.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (calibrateMode) Color(0x33F59E0B) else bgPanel)
                        .border(1.dp, if (calibrateMode) Color(0xFFF59E0B) else border, RoundedCornerShape(999.dp))
                        .clickable { calibrateMode = !calibrateMode }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (calibrateMode) "完成校准" else "方向校准",
                        color = if (calibrateMode) Color(0xFFFDE68A) else textSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .height(25.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFDC2626))
                        .clickable {
                            driverAnimAxis = null; driverAnimDir = 0
                            passAnimAxis = null; passAnimDir = 0
                            SeatMotorController.stopAll(context)
                        }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("急停", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }

        val driverHeaderRight: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0..2).forEach { idx ->
                    Box(
                        modifier = Modifier
                            .height(22.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgPanel)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .clickable { onRecallDriverMemory(idx) }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("记忆${idx + 1}", color = textPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        val passHeaderRight: @Composable () -> Unit = {
            Text("按住移动 · 松手即停", color = textSecondary, fontSize = 9.5.sp, maxLines = 1)
        }

        if (isPortrait) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SeatSideConsole(
                    title = "主驾（左）",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(border))
                SeatSideConsole(
                    title = "副驾（右）",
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
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SeatSideConsole(
                    title = "主驾（左）",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    headerRight = driverHeaderRight,
                    modifier = Modifier.weight(1f)
                )
                Box(modifier = Modifier.width(1.dp).height(if (calibrateMode) 160.dp else 130.dp).background(border))
                SeatSideConsole(
                    title = "副驾（右）",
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
private fun DPadHoldArrow(
    label: String,
    sub: String,
    active: Boolean,
    accent: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val hi = active || pressed
    Column(
        modifier = modifier
            .size(width = 32.dp, height = 30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (hi) accent.copy(alpha = 0.28f) else Color.Transparent)
            .pointerInput(label, sub) {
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
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = if (hi) Color.White else accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 10.sp)
        Text(sub, color = if (hi) Color.White else Color(0xFF94A3B8), fontSize = 8.sp, fontWeight = FontWeight.Bold, lineHeight = 9.sp)
    }
}

@Composable
private fun SeatRockerCapsule(
    title: String,
    topLabel: String,
    bottomLabel: String,
    topActive: Boolean,
    bottomActive: Boolean,
    bgPanel: Color,
    border: Color,
    textSecondary: Color,
    accent: Color,
    onTopPress: () -> Unit,
    onTopRelease: () -> Unit,
    onBottomPress: () -> Unit,
    onBottomRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.height(106.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(bgPanel)
                .border(1.dp, if (topActive || bottomActive) accent.copy(alpha = 0.7f) else border, RoundedCornerShape(12.dp))
        ) {
            RockerHalf(topLabel, topActive, accent, onTopPress, onTopRelease, Modifier.fillMaxWidth().weight(1f))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(border))
            RockerHalf(bottomLabel, bottomActive, accent, onBottomPress, onBottomRelease, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun RockerHalf(
    label: String,
    active: Boolean,
    accent: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val hi = active || pressed
    Box(
        modifier = modifier
            .background(if (hi) accent.copy(alpha = 0.28f) else Color.Transparent)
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
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (hi) Color.White else Color(0xFFE2E8F0), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
        targetValue = if (activeAxis == SeatAxis.SLIDE) -activeDir * 10f else 0f,
        animationSpec = tween(220), label = "slide"
    )
    val liftOffset by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.HEIGHT) -activeDir * 8f else 0f,
        animationSpec = tween(220), label = "lift"
    )
    val reclineDeg by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.RECLINE) -activeDir * 14f else 0f,
        animationSpec = tween(220), label = "recline"
    )
    val cushionTilt by animateFloatAsState(
        targetValue = if (activeAxis == SeatAxis.CUSHION) activeDir * 10f else 0f,
        animationSpec = tween(220), label = "cushion"
    )

    Canvas(modifier = modifier.padding(6.dp)) {
        val w = size.width
        val h = size.height
        val railY = h * 0.86f
        drawLine(Color(0xFF475569), Offset(w * 0.14f, railY), Offset(w * 0.86f, railY), strokeWidth = 5f, cap = StrokeCap.Round)
        drawLine(if (activeAxis == SeatAxis.SLIDE) accent else Color(0xFF64748B), Offset(w * 0.22f, railY), Offset(w * 0.78f, railY), strokeWidth = 2.5f, cap = StrokeCap.Round)

        val baseFill = when {
            heatLevel > 0 -> Color(0xFFEF4444).copy(alpha = 0.25f + heatLevel * 0.18f)
            ventLevel > 0 -> Color(0xFF38BDF8).copy(alpha = 0.25f + ventLevel * 0.18f)
            else -> Color(0xFF334155)
        }
        val strokeCol = when {
            activeAxis != null -> accent
            heatLevel > 0 -> Color(0xFFF87171)
            ventLevel > 0 -> Color(0xFF7DD3FC)
            else -> Color(0xFF94A3B8)
        }

        val sx = slideOffset * density * 0.55f
        val sy = liftOffset * density * 0.55f
        val pivot = Offset(w * 0.54f + sx, h * 0.68f + sy)

        if (heatLevel > 0 || ventLevel > 0) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(strokeCol.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(pivot.x - w * 0.1f, pivot.y - h * 0.12f),
                    radius = w * 0.42f
                ),
                center = Offset(pivot.x - w * 0.1f, pivot.y - h * 0.12f),
                radius = w * 0.42f
            )
        }

        drawLine(Color(0xFF64748B), Offset(w * 0.36f + sx, railY), Offset(w * 0.40f + sx, pivot.y + 4f), strokeWidth = 4f, cap = StrokeCap.Round)
        drawLine(Color(0xFF64748B), Offset(w * 0.58f + sx, railY), Offset(w * 0.54f + sx, pivot.y + 4f), strokeWidth = 4f, cap = StrokeCap.Round)

        rotate(degrees = reclineDeg, pivot = pivot) {
            drawRoundRect(baseFill, Offset(pivot.x - 5f, pivot.y - h * 0.42f), Size(w * 0.20f, h * 0.44f), CornerRadius(12f, 12f))
            drawRoundRect(if (activeAxis == SeatAxis.RECLINE) accent else strokeCol, Offset(pivot.x - 5f, pivot.y - h * 0.42f), Size(w * 0.20f, h * 0.44f), CornerRadius(12f, 12f), style = Stroke(3f))
            drawRoundRect(baseFill, Offset(pivot.x - 3f, pivot.y - h * 0.55f), Size(w * 0.17f, h * 0.11f), CornerRadius(8f, 8f))
            drawRoundRect(strokeCol, Offset(pivot.x - 3f, pivot.y - h * 0.55f), Size(w * 0.17f, h * 0.11f), CornerRadius(8f, 8f), style = Stroke(2.5f))
        }

        rotate(degrees = cushionTilt, pivot = pivot) {
            drawRoundRect(baseFill, Offset(pivot.x - w * 0.38f, pivot.y - h * 0.05f), Size(w * 0.46f, h * 0.12f), CornerRadius(12f, 12f))
            drawRoundRect(if (activeAxis == SeatAxis.CUSHION) accent else strokeCol, Offset(pivot.x - w * 0.38f, pivot.y - h * 0.05f), Size(w * 0.46f, h * 0.12f), CornerRadius(12f, 12f), style = Stroke(3f))
        }

        if (activeAxis != null) {
            val arrowColor = Color(0xFF4ADE80)
            val p = Path()
            when (activeAxis) {
                SeatAxis.SLIDE -> {
                    val ax = if (activeDir > 0) w * 0.16f else w * 0.84f
                    val ay = h * 0.72f
                    val sign = if (activeDir > 0) -1f else 1f
                    p.moveTo(ax, ay); p.lineTo(ax - sign * 10f, ay - 6f); p.lineTo(ax - sign * 10f, ay + 6f); p.close()
                }
                SeatAxis.HEIGHT -> {
                    val ax = w * 0.50f
                    val ay = if (activeDir > 0) h * 0.12f else h * 0.90f
                    val sign = if (activeDir > 0) -1f else 1f
                    p.moveTo(ax, ay); p.lineTo(ax - 7f, ay - sign * 9f); p.lineTo(ax + 7f, ay - sign * 9f); p.close()
                }
                SeatAxis.RECLINE, SeatAxis.CUSHION -> drawCircle(arrowColor.copy(alpha = 0.85f), 5f, pivot)
            }
            if (!p.isEmpty) drawPath(p, arrowColor)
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
