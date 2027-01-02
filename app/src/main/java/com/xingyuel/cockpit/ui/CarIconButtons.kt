package com.xingyuel.cockpit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

enum class CarQuickIconType {
    POWER,
    SNOWFLAKE,
    AUTO_FAN,
    SYNC,
    FRONT_DEFROST,
    REAR_DEFROST,
    CAMERA_360,
    PASSENGER_SCREEN,
    DAY_NIGHT,
    HDC,
    SEAT_HEAT,
    SEAT_VENT,
    CAR_TRUNK
}

/**
 * 车载触控图标按钮（V14.8.4）：
 * - 激活态：高亮配色 + 顶部微光渐变 + 清晰边框 + 白色矢量图标
 * - 未激活态（暗影凹陷感）：柔和暗影底色 + 低饱和边框与图标，一眼区分开/关或点按动作
 */
@Composable
fun TactileIconButton(
    label: String,
    iconType: CarQuickIconType,
    active: Boolean,
    activeColor: Color,
    bgInactive: Color,
    borderInactive: Color,
    textInactive: Color,
    badge: String? = null,
    isAltIconState: Boolean = false,
    isActionPulse: Boolean = false,
    levelDots: Int = 0,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgBrush = when {
        active -> Brush.verticalGradient(
            listOf(activeColor.copy(alpha = 0.96f), activeColor.copy(alpha = 0.78f))
        )
        isActionPulse -> Brush.verticalGradient(
            listOf(activeColor.copy(alpha = 0.22f), bgInactive)
        )
        else -> Brush.verticalGradient(
            listOf(bgInactive.copy(alpha = 0.82f), bgInactive)
        )
    }
    val borderColor = when {
        active -> activeColor
        isActionPulse -> activeColor.copy(alpha = 0.55f)
        else -> borderInactive
    }
    val contentTint = when {
        active -> Color.White
        isActionPulse -> activeColor
        else -> textInactive.copy(alpha = 0.82f)
    }

    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bgBrush)
            .border(if (active) 1.3.dp else 1.dp, borderColor, RoundedCornerShape(11.dp))
            .bubbleClickable { onClick() }
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        CarQuickVectorIcon(
            type = iconType,
            tint = contentTint,
            isAltState = isAltIconState,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (active) Color.White else textInactive,
            fontSize = 11.sp,
            fontWeight = if (active || isActionPulse) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (levelDots in 1..3) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (dot in 1..3) {
                    Box(
                        modifier = Modifier
                            .size(4.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (dot <= levelDots) Color.White
                                else Color.White.copy(alpha = 0.30f)
                            )
                    )
                }
            }
        }
        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) Color.White.copy(alpha = 0.24f) else borderInactive.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badge,
                    color = if (active) Color.White else textInactive.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun CarQuickVectorIcon(
    type: CarQuickIconType,
    tint: Color,
    isAltState: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = (minOf(w, h) * 0.11f).coerceAtLeast(1.6f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.36f

        when (type) {
            CarQuickIconType.POWER -> {
                drawArc(
                    color = tint,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke
                )
                drawLine(tint, Offset(cx, cy - r * 1.15f), Offset(cx, cy - r * 0.15f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            CarQuickIconType.SNOWFLAKE -> {
                for (i in 0 until 3) {
                    val ang = Math.toRadians(i * 60.0)
                    val dx = (cos(ang) * r * 1.15f).toFloat()
                    val dy = (sin(ang) * r * 1.15f).toFloat()
                    drawLine(tint, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = sw, cap = StrokeCap.Round)
                }
                drawCircle(tint, radius = sw * 0.9f, center = Offset(cx, cy))
            }

            CarQuickIconType.AUTO_FAN -> {
                drawCircle(tint, radius = r * 1.02f, center = Offset(cx, cy), style = stroke)
                for (i in 0 until 3) {
                    val ang = Math.toRadians(i * 120.0 - 90.0)
                    val bx = cx + (cos(ang) * r * 0.62f).toFloat()
                    val by = cy + (sin(ang) * r * 0.62f).toFloat()
                    drawLine(tint, Offset(cx, cy), Offset(bx, by), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
                }
                drawCircle(tint, radius = sw * 0.85f, center = Offset(cx, cy))
            }

            CarQuickIconType.SYNC -> {
                // 上半圆向右箭头 + 下半圆向左箭头
                drawArc(
                    color = tint,
                    startAngle = -155f,
                    sweepAngle = 125f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 25f,
                    sweepAngle = 125f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke
                )
                drawCircle(tint, radius = sw * 0.75f, center = Offset(cx + r * 0.78f, cy - r * 0.45f))
                drawCircle(tint, radius = sw * 0.75f, center = Offset(cx - r * 0.78f, cy + r * 0.45f))
            }

            CarQuickIconType.FRONT_DEFROST -> {
                // 扇形前风挡轮廓
                val glass = Path().apply {
                    moveTo(w * 0.14f, h * 0.72f)
                    lineTo(w * 0.26f, h * 0.24f)
                    quadraticBezierTo(w * 0.50f, h * 0.14f, w * 0.74f, h * 0.24f)
                    lineTo(w * 0.86f, h * 0.72f)
                    quadraticBezierTo(w * 0.50f, h * 0.62f, w * 0.14f, h * 0.72f)
                }
                drawPath(glass, color = tint, style = stroke)
                for (xFrac in listOf(0.36f, 0.50f, 0.64f)) {
                    val wave = Path().apply {
                        moveTo(w * xFrac, h * 0.86f)
                        quadraticBezierTo(w * (xFrac - 0.06f), h * 0.64f, w * xFrac, h * 0.44f)
                    }
                    drawPath(wave, color = tint, style = stroke)
                }
            }

            CarQuickIconType.REAR_DEFROST -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.22f),
                    size = Size(w * 0.68f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                for (xFrac in listOf(0.35f, 0.50f, 0.65f)) {
                    val wave = Path().apply {
                        moveTo(w * xFrac, h * 0.86f)
                        quadraticBezierTo(w * (xFrac - 0.06f), h * 0.64f, w * xFrac, h * 0.40f)
                    }
                    drawPath(wave, color = tint, style = stroke)
                }
            }

            CarQuickIconType.CAMERA_360 -> {
                // 环视圆环 + 中央俯视车身
                drawArc(
                    color = tint,
                    startAngle = 25f,
                    sweepAngle = 310f,
                    useCenter = false,
                    topLeft = Offset(cx - r * 1.15f, cy - r * 1.15f),
                    size = Size(r * 2.3f, r * 2.3f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - r * 0.36f, cy - r * 0.62f),
                    size = Size(r * 0.72f, r * 1.24f),
                    cornerRadius = CornerRadius(r * 0.22f, r * 0.22f),
                    style = stroke
                )
            }

            CarQuickIconType.PASSENGER_SCREEN -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.24f),
                    size = Size(w * 0.76f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.44f, h * 0.26f), Offset(w * 0.44f, h * 0.72f), strokeWidth = sw * 0.85f)
                drawLine(tint, Offset(w * 0.34f, h * 0.84f), Offset(w * 0.66f, h * 0.84f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            CarQuickIconType.DAY_NIGHT -> {
                if (isAltState) {
                    // 黑夜：弯月
                    val moon = Path().apply {
                        moveTo(cx + r * 0.15f, cy - r * 0.95f)
                        cubicTo(cx - r * 0.85f, cy - r * 0.75f, cx - r * 0.85f, cy + r * 0.75f, cx + r * 0.25f, cy + r * 0.92f)
                        cubicTo(cx - r * 0.25f, cy + r * 0.55f, cx - r * 0.25f, cy - r * 0.55f, cx + r * 0.15f, cy - r * 0.95f)
                    }
                    drawPath(moon, color = tint, style = stroke)
                } else {
                    // 白天：太阳
                    drawCircle(tint, radius = r * 0.55f, center = Offset(cx, cy), style = stroke)
                    for (i in 0 until 8) {
                        val ang = Math.toRadians(i * 45.0)
                        val x1 = cx + (cos(ang) * r * 0.82f).toFloat()
                        val y1 = cy + (sin(ang) * r * 0.82f).toFloat()
                        val x2 = cx + (cos(ang) * r * 1.15f).toFloat()
                        val y2 = cy + (sin(ang) * r * 1.15f).toFloat()
                        drawLine(tint, Offset(x1, y1), Offset(x2, y2), strokeWidth = sw, cap = StrokeCap.Round)
                    }
                }
            }

            CarQuickIconType.HDC -> {
                // 斜坡线 + 下坡小车轮廓
                drawLine(tint, Offset(w * 0.14f, h * 0.56f), Offset(w * 0.86f, h * 0.86f), strokeWidth = sw, cap = StrokeCap.Round)
                val car = Path().apply {
                    moveTo(w * 0.24f, h * 0.42f)
                    lineTo(w * 0.42f, h * 0.26f)
                    lineTo(w * 0.66f, h * 0.36f)
                    lineTo(w * 0.74f, h * 0.60f)
                    lineTo(w * 0.22f, h * 0.40f)
                }
                drawPath(car, color = tint, style = stroke)
            }

            CarQuickIconType.SEAT_HEAT -> {
                // 座椅侧面 + 上升热浪
                val seat = Path().apply {
                    moveTo(w * 0.26f, h * 0.22f)
                    lineTo(w * 0.36f, h * 0.68f)
                    lineTo(w * 0.74f, h * 0.68f)
                }
                drawPath(seat, color = tint, style = stroke)
                for (xFrac in listOf(0.46f, 0.62f)) {
                    val heat = Path().apply {
                        moveTo(w * xFrac, h * 0.54f)
                        quadraticBezierTo(w * (xFrac - 0.06f), h * 0.38f, w * xFrac, h * 0.22f)
                    }
                    drawPath(heat, color = tint, style = stroke)
                }
            }

            CarQuickIconType.SEAT_VENT -> {
                // 座椅侧面 + 横向气流风线
                val seat = Path().apply {
                    moveTo(w * 0.26f, h * 0.22f)
                    lineTo(w * 0.36f, h * 0.68f)
                    lineTo(w * 0.74f, h * 0.68f)
                }
                drawPath(seat, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.46f, h * 0.32f), Offset(w * 0.78f, h * 0.32f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.48f), Offset(w * 0.82f, h * 0.48f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            CarQuickIconType.CAR_TRUNK -> {
                // SUV 侧面尾部 + 掀起的电动后备箱尾门
                val body = Path().apply {
                    moveTo(w * 0.14f, h * 0.66f)
                    lineTo(w * 0.78f, h * 0.66f)
                    lineTo(w * 0.78f, h * 0.46f)
                    lineTo(w * 0.54f, h * 0.46f)
                    lineTo(w * 0.40f, h * 0.30f)
                    lineTo(w * 0.14f, h * 0.30f)
                }
                drawPath(body, color = tint, style = stroke)
                // 掀开的尾门
                val lift = if (isAltState) h * 0.16f else h * 0.26f
                drawLine(tint, Offset(w * 0.54f, h * 0.46f), Offset(w * 0.84f, lift), strokeWidth = sw, cap = StrokeCap.Round)
                // 后轮
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.34f, h * 0.70f), style = stroke)
            }
        }
    }
}

/**
 * V15.4.0 小米 SU7 / HyperOS 旗舰丝滑挡位浮条：
 * - 弹簧物理滑动高亮胶囊（在 关/1档/2档/3档 之间丝滑跟手滑移，与顶部按钮双向同步）
 * - 底部内置 3.2 秒细腻呼吸倒计时流光条，无操作自动优雅收起
 */
@Composable
fun XiaomiFloatingLevelBar(
    title: String,
    selectedLevel: Int,
    levelColorProvider: (Int) -> Color,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    resetToken: Int = 0,
    onSelectLevel: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetAccent = if (selectedLevel > 0) levelColorProvider(selectedLevel) else textSecondary
    val activeAccent by animateColorAsState(targetAccent, tween(220), label = "xm_bar_accent")
    val countdownFrac = remember { Animatable(1f) }
    LaunchedEffect(selectedLevel, resetToken) {
        countdownFrac.snapTo(1f)
        countdownFrac.animateTo(0f, animationSpec = tween(durationMillis = 3200, easing = LinearEasing))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(
                Brush.verticalGradient(
                    listOf(bgPanel.copy(alpha = 0.98f), bgCard.copy(alpha = 0.94f))
                )
            )
            .border(1.2.dp, activeAccent.copy(alpha = if (selectedLevel > 0) 0.72f else 0.42f), RoundedCornerShape(15.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.widthIn(min = 78.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (selectedLevel > 0) activeAccent else textSecondary.copy(alpha = 0.45f))
                )
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }

            // 弹簧滑动胶囊轨道（关 | 1档 | 2档 | 3档）
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgCard.copy(alpha = 0.85f))
                    .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(3.dp)
            ) {
                val segW = maxWidth / 4f
                val pillOffset by animateDpAsState(
                    targetValue = segW * selectedLevel.coerceIn(0, 3),
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    label = "xm_pill_offset"
                )
                Box(
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(segW)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selectedLevel > 0) {
                                Brush.horizontalGradient(listOf(activeAccent.copy(alpha = 0.92f), activeAccent))
                            } else {
                                Brush.horizontalGradient(listOf(textSecondary.copy(alpha = 0.28f), textSecondary.copy(alpha = 0.22f)))
                            }
                        )
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    listOf("关", "1档", "2档", "3档").forEachIndexed { lv, lbl ->
                        val isSel = selectedLevel == lv
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .noRippleClickable { onSelectLevel(lv) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (isSel && lv > 0) Color.White else if (isSel) textPrimary else textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(50))
                    .noRippleClickable { onClose() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("收起", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 底部 3.2 秒细腻自动收起流光进度线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(border.copy(alpha = 0.22f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(countdownFrac.value.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(activeAccent.copy(alpha = 0.85f))
            )
        }
    }
}
