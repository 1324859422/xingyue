package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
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
 * V15.96 座椅总控台（仿空调总控台统一大圆角容器）：
 * - 横屏：左主驾 / 竖分隔线 / 右副驾，严格等高且更紧凑
 * - 可视化可动侧面座椅建模：按住前/后/升/降/靠背/坐垫时，建模实时动画位移/倾仰并亮起方向提示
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
    fun SeatSidePanel(
        title: String,
        subtitle: String,
        areaId: Int,
        heat: Int,
        vent: Int,
        onHeat: (Int) -> Unit,
        onVent: (Int) -> Unit,
        animAxis: SeatAxis?,
        animDir: Int,
        onAnimChange: (SeatAxis?, Int) -> Unit,
        footer: @Composable () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val isMovingSeat = movingArea == areaId && movingAxis != null
        val arrowHint = when (animAxis) {
            SeatAxis.SLIDE -> if (animDir > 0) "◀ 向前滑动" else if (animDir < 0) "向后滑动 ▶" else ""
            SeatAxis.HEIGHT -> if (animDir > 0) "▲ 向上升高" else if (animDir < 0) "向下降低 ▼" else ""
            SeatAxis.RECLINE -> if (animDir > 0) "↖ 靠背前倾" else if (animDir < 0) "靠背后仰 ↘" else ""
            SeatAxis.CUSHION -> if (animDir > 0) "↑ 坐垫抬起" else if (animDir < 0) "坐垫放下 ↓" else ""
            null -> ""
        }

        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 标题行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (arrowHint.isNotEmpty()) arrowHint else subtitle,
                        color = if (arrowHint.isNotEmpty() || isMovingSeat) Color(0xFF4ADE80) else textSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = if (arrowHint.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 中部：左可动座椅建模 + 右加热/通风/四轴紧凑控制
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedSeatDiagram(
                    heatLevel = heat,
                    ventLevel = vent,
                    activeAxis = animAxis,
                    activeDir = animDir,
                    accent = accent,
                    modifier = Modifier
                        .size(width = 88.dp, height = 114.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgPanel.copy(alpha = 0.72f))
                        .border(1.dp, if (animAxis != null) accent.copy(alpha = 0.75f) else border, RoundedCornerShape(12.dp))
                )

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    SeatGearRow("加热", heat, Color(0xFFEF4444), bgPanel, border, textSecondary, onHeat)
                    SeatGearRow("通风", vent, Color(0xFF38BDF8), bgPanel, border, textSecondary, onVent)

                    Spacer(modifier = Modifier.height(1.dp))

                    SeatAxis.values().forEach { axis ->
                        val rev = reversedMap["${areaId}_${axis.key}"] == true
                        val isThisMoving = (movingArea == areaId && movingAxis == axis) || animAxis == axis
                        val leftArrow = when (axis) {
                            SeatAxis.SLIDE -> "◀ 前"
                            SeatAxis.HEIGHT -> "▲ 升"
                            SeatAxis.RECLINE -> "↖ 前"
                            SeatAxis.CUSHION -> "↑ 抬"
                        }
                        val rightArrow = when (axis) {
                            SeatAxis.SLIDE -> "后 ▶"
                            SeatAxis.HEIGHT -> "降 ▼"
                            SeatAxis.RECLINE -> "后 ↘"
                            SeatAxis.CUSHION -> "放 ↓"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                axis.label,
                                color = if (isThisMoving) accent else textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(24.dp)
                            )
                            SeatHoldButton(
                                label = leftArrow,
                                accent = accent,
                                bg = bgPanel,
                                border = if (animAxis == axis && animDir > 0) accent else border,
                                onPress = {
                                    onAnimChange(axis, 1)
                                    SeatMotorController.startMove(context, axis, true, areaId)
                                },
                                onRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, axis, areaId)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SeatHoldButton(
                                label = rightArrow,
                                accent = accent,
                                bg = bgPanel,
                                border = if (animAxis == axis && animDir < 0) accent else border,
                                onPress = {
                                    onAnimChange(axis, -1)
                                    SeatMotorController.startMove(context, axis, false, areaId)
                                },
                                onRelease = {
                                    onAnimChange(null, 0)
                                    SeatMotorController.stopAxis(context, axis, areaId)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (rev) Color(0x33F59E0B) else bgPanel)
                                    .border(1.dp, if (rev) Color(0xFFF59E0B) else border, RoundedCornerShape(6.dp))
                                    .clickable { SeatMotorController.toggleReversed(context, axis, areaId) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (rev) "已反" else "反",
                                    color = if (rev) Color(0xFFFDE68A) else textSecondary,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            footer()
        }
    }

    // 统一大圆角「座椅总控台」卡片（与空调总控台风格一致）
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgCard)
            .border(1.dp, if (movingAxis != null) accent.copy(alpha = 0.8f) else border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 总控台顶栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("座椅总控台", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    motorStatus,
                    color = if (movingAxis != null) Color(0xFF4ADE80) else textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFDC2626))
                    .clickable {
                        driverAnimAxis = null; driverAnimDir = 0
                        passAnimAxis = null; passAnimDir = 0
                        SeatMotorController.stopAll(context)
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("全部急停", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
            }
        }

        val driverFooter: @Composable () -> Unit = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..2).forEach { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgPanel)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .clickable { onRecallDriverMemory(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("记忆 ${idx + 1}", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        val passFooter: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgPanel.copy(alpha = 0.6f))
                    .border(1.dp, border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("按住按钮实时调节 · 松手即停 · 15 秒安全保护", color = textSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (isPortrait) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SeatSidePanel(
                    title = "主驾（左）",
                    subtitle = "建议 P 挡实车测试",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    onHeat = onSetDriverHeat,
                    onVent = onSetDriverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    footer = driverFooter,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(border))
                SeatSidePanel(
                    title = "副驾（右）",
                    subtitle = "四轴电动调节",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    onHeat = onSetPassHeat,
                    onVent = onSetPassVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    footer = passFooter,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SeatSidePanel(
                    title = "主驾（左）",
                    subtitle = "建议 P 挡实车测试",
                    areaId = SeatMotorController.AREA_DRIVER,
                    heat = driverHeat,
                    vent = driverVent,
                    onHeat = onSetDriverHeat,
                    onVent = onSetDriverVent,
                    animAxis = driverAnimAxis,
                    animDir = driverAnimDir,
                    onAnimChange = { ax, d -> driverAnimAxis = ax; driverAnimDir = d },
                    footer = driverFooter,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(172.dp)
                        .background(border)
                )
                SeatSidePanel(
                    title = "副驾（右）",
                    subtitle = "四轴电动调节",
                    areaId = SeatMotorController.AREA_PASSENGER,
                    heat = passHeat,
                    vent = passVent,
                    onHeat = onSetPassHeat,
                    onVent = onSetPassVent,
                    animAxis = passAnimAxis,
                    animDir = passAnimDir,
                    onAnimChange = { ax, d -> passAnimAxis = ax; passAnimDir = d },
                    footer = passFooter,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SeatHoldButton(
    label: String,
    accent: Color,
    bg: Color,
    border: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (pressed) accent.copy(alpha = 0.35f) else bg)
            .border(1.dp, if (pressed) accent else border, RoundedCornerShape(6.dp))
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
        Text(label, color = if (pressed) Color.White else Color(0xFFE2E8F0), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SeatGearRow(
    label: String,
    level: Int,
    activeColor: Color,
    bgPanel: Color,
    border: Color,
    textSecondary: Color,
    onSelect: (Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
        listOf("关", "1", "2", "3").forEachIndexed { idx, txt ->
            val sel = level == idx
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) activeColor.copy(alpha = if (idx == 0) 0.25f else 0.9f) else bgPanel)
                    .border(1.dp, if (sel) activeColor else border, RoundedCornerShape(6.dp))
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.Center
            ) {
                Text(txt, color = if (sel) Color.White else textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/**
 * 直观可动侧面座椅建模：按住哪个轴，建模就实时往对应方向滑动/升降/倾仰/抬垫！
 */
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

        // 底座滑轨
        val railY = h * 0.86f
        drawLine(Color(0xFF475569), Offset(w * 0.14f, railY), Offset(w * 0.86f, railY), strokeWidth = 5f, cap = StrokeCap.Round)
        drawLine(
            if (activeAxis == SeatAxis.SLIDE) accent else Color(0xFF64748B),
            Offset(w * 0.22f, railY),
            Offset(w * 0.78f, railY),
            strokeWidth = 2.5f,
            cap = StrokeCap.Round
        )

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

        // 加热/通风光晕
        if (heatLevel > 0 || ventLevel > 0) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(strokeCol.copy(alpha = 0.38f), Color.Transparent),
                    center = Offset(pivot.x - w * 0.1f, pivot.y - h * 0.12f),
                    radius = w * 0.42f
                ),
                center = Offset(pivot.x - w * 0.1f, pivot.y - h * 0.12f),
                radius = w * 0.42f
            )
        }

        // 支撑脚
        drawLine(Color(0xFF64748B), Offset(w * 0.36f + sx, railY), Offset(w * 0.40f + sx, pivot.y + 4f), strokeWidth = 4f, cap = StrokeCap.Round)
        drawLine(Color(0xFF64748B), Offset(w * 0.58f + sx, railY), Offset(w * 0.54f + sx, pivot.y + 4f), strokeWidth = 4f, cap = StrokeCap.Round)

        // 靠背 + 头枕（绕铰链点前后倾仰）
        rotate(degrees = reclineDeg, pivot = pivot) {
            drawRoundRect(
                color = baseFill,
                topLeft = Offset(pivot.x - 5f, pivot.y - h * 0.42f),
                size = Size(w * 0.20f, h * 0.44f),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = if (activeAxis == SeatAxis.RECLINE) accent else strokeCol,
                topLeft = Offset(pivot.x - 5f, pivot.y - h * 0.42f),
                size = Size(w * 0.20f, h * 0.44f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 3f)
            )
            // 头枕
            drawRoundRect(
                color = baseFill,
                topLeft = Offset(pivot.x - 3f, pivot.y - h * 0.55f),
                size = Size(w * 0.17f, h * 0.11f),
                cornerRadius = CornerRadius(8f, 8f)
            )
            drawRoundRect(
                color = strokeCol,
                topLeft = Offset(pivot.x - 3f, pivot.y - h * 0.55f),
                size = Size(w * 0.17f, h * 0.11f),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 2.5f)
            )
        }

        // 坐垫（绕后点前端抬起/放下）
        rotate(degrees = cushionTilt, pivot = pivot) {
            drawRoundRect(
                color = baseFill,
                topLeft = Offset(pivot.x - w * 0.38f, pivot.y - h * 0.05f),
                size = Size(w * 0.46f, h * 0.12f),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = if (activeAxis == SeatAxis.CUSHION) accent else strokeCol,
                topLeft = Offset(pivot.x - w * 0.38f, pivot.y - h * 0.05f),
                size = Size(w * 0.46f, h * 0.12f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 3f)
            )
        }

        // 方向指示亮箭头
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
                SeatAxis.RECLINE, SeatAxis.CUSHION -> {
                    drawCircle(arrowColor.copy(alpha = 0.85f), radius = 5f, center = pivot)
                }
            }
            if (!p.isEmpty) drawPath(p, arrowColor)
        }
    }
}

/**
 * V15.96 独立红绿灯语音播报卡片（位于「音效提示 / 车辆状态语音播报中心」）。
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
    val tlCfg by TrafficLightVoiceNotifier.config.collectAsState()

    LaunchedEffect(context) {
        TrafficLightVoiceNotifier.ensureLoaded(context)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, if (tlCfg.enabled) Color(0xFF22C55E).copy(alpha = 0.55f) else border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("红绿灯语音播报", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text("识别前方红/绿/黄灯及倒计时并语音提醒，6 秒内不重复播报。", color = textSecondary, fontSize = 10.sp)
            }
            SmallTogglePill(if (tlCfg.enabled) "已开启" else "已关闭", tlCfg.enabled, Color(0xFF22C55E)) {
                TrafficLightVoiceNotifier.update(context) { it.copy(enabled = !it.enabled) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallTogglePill("红灯提醒", tlCfg.speakRed, Color(0xFFEF4444)) {
                TrafficLightVoiceNotifier.update(context) { it.copy(speakRed = !it.speakRed) }
            }
            SmallTogglePill("绿灯提醒", tlCfg.speakGreen, Color(0xFF22C55E)) {
                TrafficLightVoiceNotifier.update(context) { it.copy(speakGreen = !it.speakGreen) }
            }
            SmallTogglePill("黄灯提醒", tlCfg.speakYellow, Color(0xFFF59E0B)) {
                TrafficLightVoiceNotifier.update(context) { it.copy(speakYellow = !it.speakYellow) }
            }
        }
    }
}

/**
 * V15.96 智能驾驶辅助双栏（左：方向盘转角 360 + 可视化角度条；右：多功能旋钮可配置项）。
 */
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
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("${stAngle}°", color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                SmallTogglePill(if (stCfg.enabled) "已开启" else "已关闭", stCfg.enabled, accent) {
                    SteeringAngle360Controller.update(context) { it.copy(enabled = !it.enabled) }
                }
            }

            // 可视化转角条（带防抖回正区间 & 触发线）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(bgPanel)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // 防抖带
                    drawRect(
                        color = Color(0x33F59E0B),
                        topLeft = Offset(w * closeFrac, 0f),
                        size = Size((w * (trigFrac - closeFrac)).coerceAtLeast(2f), h)
                    )
                    // 当前转角进度
                    drawRoundRect(
                        color = if (stAngle >= stCfg.triggerAngleDeg) Color(0xFF22C55E) else accent,
                        topLeft = Offset.Zero,
                        size = Size(w * curFrac, h),
                        cornerRadius = CornerRadius(h / 2f, h / 2f)
                    )
                    // 触发线
                    drawLine(Color(0xFF22C55E), Offset(w * trigFrac, 0f), Offset(w * trigFrac, h), strokeWidth = 3f)
                }
            }

            Text(
                "回正 ≤ ${closeDeg}° 关 · 触发 ≥ ${stCfg.triggerAngleDeg}° 开 · 车速 ≤ ${stCfg.maxSpeedKmh}km/h",
                color = textSecondary,
                fontSize = 9.5.sp
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val canSave = !stLearning || stAngle >= 20
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                !stLearning -> accent.copy(alpha = 0.2f)
                                canSave -> Color(0xFF16A34A)
                                else -> bgPanel
                            }
                        )
                        .border(1.dp, when { !stLearning -> accent; canSave -> Color(0xFF16A34A); else -> border }, RoundedCornerShape(8.dp))
                        .clickable {
                            if (stLearning) {
                                if (stAngle < 20) {
                                    CockpitBannerBus.show("请先转动方向盘到至少 20° 再点保存")
                                } else {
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
                        when {
                            !stLearning -> "开始抓取角度"
                            stAngle < 20 -> "等待转动（需 ≥ 20°）"
                            else -> "保存角度 (${stAngle}°)"
                        },
                        color = when { !stLearning -> accent; canSave -> Color.White; else -> textSecondary },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (stLearning) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(8.dp))
                            .clickable { SteeringAngle360Controller.cancelLearning() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = textSecondary, fontSize = 10.sp)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStepper("防抖余量", "${stCfg.hysteresisDeg}°", bgPanel, border, textPrimary, textSecondary,
                    onMinus = { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg - 5) } },
                    onPlus = { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg + 5) } },
                    modifier = Modifier.weight(1f)
                )
                MiniStepper("最高车速", "${stCfg.maxSpeedKmh}", bgPanel, border, textPrimary, textSecondary,
                    onMinus = { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh - 5) } },
                    onPlus = { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh + 5) } },
                    modifier = Modifier.weight(1f)
                )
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

            // 可勾选启用的 4 个模式
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KnobMode.values().forEach { mode ->
                    val on = mode in knobCfg.enabledModes
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) accent.copy(alpha = 0.22f) else bgPanel)
                            .border(1.dp, if (on) accent else border, RoundedCornerShape(8.dp))
                            .clickable { KnobModeController.toggleMode(context, mode) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${mode.shortIcon} ${mode.label}",
                            color = if (on) accent else textSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 可调停留锁定 / 自动隐藏时长
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStepper(
                    "停留锁定",
                    String.format("%.1fs", knobCfg.dwellLockMs / 1000f),
                    bgPanel, border, textPrimary, textSecondary,
                    onMinus = { KnobModeController.adjustDwellMs(context, -200L) },
                    onPlus = { KnobModeController.adjustDwellMs(context, 200L) },
                    modifier = Modifier.weight(1f)
                )
                MiniStepper(
                    "自动隐藏",
                    String.format("%.1fs", knobCfg.autoHideMs / 1000f),
                    bgPanel, border, textPrimary, textSecondary,
                    onMinus = { KnobModeController.adjustHideMs(context, -500L) },
                    onPlus = { KnobModeController.adjustHideMs(context, 500L) },
                    modifier = Modifier.weight(1f)
                )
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
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.18f))
            .clickable { onDismiss() },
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
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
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
