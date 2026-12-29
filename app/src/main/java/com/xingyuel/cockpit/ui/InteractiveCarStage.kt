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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.R
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import java.util.Locale
import kotlin.math.abs

/**
 * V15.7.0 实车级影棚高清 2021 极光白星越L 交互车模舞台：
 * 1. 彻底替换低模多边形，采用三视角实车级透明底极光白星越L 高清影棚渲染图（前45° / 俯视全景 / 后45°）
 * 2. 手指左右滑动触发 3D 视差倾斜，滑过阈值丝滑切换视角，上下滑页面零冲突
 * 3. 俯视全景实时叠加四轮胎压/胎温浮标与四门状态；支持转向灯流光、刹车尾灯呼吸光效
 * 4. 底部直达前除雾、后除雾、座椅控温、电动尾门四大高频车控热区
 */
enum class CarZonePopup { NONE, SEAT, TRUNK, AUTOMATION }

private enum class StudioAngle(val label: String, val resId: Int) {
    FRONT_34("前45° 展厅", R.drawable.car_xingyuel_front34),
    TOP_VIEW("俯视全景", R.drawable.car_xingyuel_top),
    REAR_34("后45° 尾灯", R.drawable.car_xingyuel_rear34)
}

@Composable
fun LiveCar3DStudioStage(
    snapshot: VehicleSnapshot,
    vhal: AdvancedVhalSnapshot,
    frontDefrostOn: Boolean,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onToggleFrontDefrost: () -> Unit,
    onToggleRearDefrost: () -> Unit,
    onOpenSeatPanel: () -> Unit,
    onOpenTrunkPanel: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    var currentAngle by remember { mutableStateOf(StudioAngle.FRONT_34) }
    var studioBright by remember { mutableStateOf(false) }
    var dragAccumDp by remember { mutableFloatStateOf(0f) }

    val animTiltY by animateFloatAsState(
        targetValue = (dragAccumDp * 0.14f).coerceIn(-16f, 16f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
        label = "studio_tilt_y"
    )

    val infinite = rememberInfiniteTransition(label = "studio_fx")
    val pulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "studio_pulse"
    )
    val speedFlow by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "speed_flow"
    )

    val speedKmh = (snapshot.speedKmh ?: 0).toFloat()
    val rpm = vhal.vhalRpm ?: snapshot.rpm ?: 0
    val turnLeft = vhal.turnLeftOn == true
    val turnRight = vhal.turnRightOn == true
    val brakeOn = vhal.brakePedalOn == true || (snapshot.brakePercent ?: 0f) > 5f

    val stageBgBrush = if (studioBright) {
        Brush.verticalGradient(
            listOf(Color(0xFF1F2B3D), Color(0xFF28374E), Color(0xFF151E2B))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFF0A0F1A), Color(0xFF10192A), Color(0xFF070B13))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(stageBgBrush)
            .border(1.dp, border.copy(alpha = 0.75f), RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 顶部视角切换胶囊 + 车况徽章 + 灯光切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioAngle.values().forEach { ang ->
                    val active = currentAngle == ang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else Color.White.copy(alpha = 0.08f))
                            .border(
                                1.dp,
                                if (active) accent else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(999.dp)
                            )
                            .bubbleClickable { currentAngle = ang }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = ang.label,
                            color = if (active) Color.White else Color(0xFFD5E1F2),
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${snapshot.gear}挡 · ${speedKmh.toInt()} km/h · ${rpm} RPM",
                        color = Color(0xFFE2EEFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (studioBright) Color(0xFFF59E0B).copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f))
                        .border(
                            1.dp,
                            if (studioBright) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.14f),
                            RoundedCornerShape(999.dp)
                        )
                        .bubbleClickable { studioBright = !studioBright }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (studioBright) "☀ 展厅亮光" else "☾ 暗夜影棚",
                        color = if (studioBright) Color(0xFFFDE68A) else Color(0xFFBBD0EA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 中央高清实车影棚舞台（左右滑动做 3D 视差 + 切视角）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 220.dp else 264.dp)
                .clip(RoundedCornerShape(18.dp))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val angles = StudioAngle.values()
                            val idx = angles.indexOf(currentAngle)
                            if (dragAccumDp > 65f) {
                                currentAngle = angles[(idx + 1) % angles.size]
                            } else if (dragAccumDp < -65f) {
                                currentAngle = angles[(idx - 1 + angles.size) % angles.size]
                            }
                            dragAccumDp = 0f
                        },
                        onDragCancel = { dragAccumDp = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumDp = (dragAccumDp + dragAmount / density).coerceIn(-120f, 120f)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // 影棚地面柔和径向光晕 + 行驶流光轨
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * 0.72f
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = if (studioBright) 0.28f else 0.20f),
                            Color(0xFF38BDF8).copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = size.width * 0.44f
                    ),
                    topLeft = Offset(cx - size.width * 0.44f, cy - size.height * 0.24f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.48f)
                )
                // 底部地平线微光环
                drawOval(
                    color = accent.copy(alpha = 0.24f),
                    topLeft = Offset(cx - size.width * 0.36f, size.height * 0.76f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.16f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f)
                )
                // 行驶速度动态光轨
                if (speedKmh > 3f) {
                    val lineAlpha = (speedKmh / 100f).coerceIn(0.18f, 0.55f)
                    for (i in 0..3) {
                        val y = size.height * (0.35f + i * 0.15f)
                        val offset = ((speedFlow + i * 0.25f) % 1f) * size.width
                        drawLine(
                            color = Color(0xFF38BDF8).copy(alpha = lineAlpha),
                            start = Offset(offset - 60f, y),
                            end = Offset(offset + 24f, y),
                            strokeWidth = 2f
                        )
                    }
                }
                // 左/右转向灯流光呼吸提示
                if (turnLeft) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFF59E0B).copy(alpha = 0.45f * pulse), Color.Transparent),
                            center = Offset(size.width * 0.16f, size.height * 0.50f),
                            radius = size.height * 0.42f
                        ),
                        radius = size.height * 0.42f,
                        center = Offset(size.width * 0.16f, size.height * 0.50f)
                    )
                }
                if (turnRight) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFF59E0B).copy(alpha = 0.45f * pulse), Color.Transparent),
                            center = Offset(size.width * 0.84f, size.height * 0.50f),
                            radius = size.height * 0.42f
                        ),
                        radius = size.height * 0.42f,
                        center = Offset(size.width * 0.84f, size.height * 0.50f)
                    )
                }
                // 刹车尾灯红光晕
                if (brakeOn && currentAngle == StudioAngle.REAR_34) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFEF4444).copy(alpha = 0.48f), Color.Transparent),
                            center = Offset(size.width * 0.62f, size.height * 0.48f),
                            radius = size.height * 0.36f
                        ),
                        radius = size.height * 0.36f,
                        center = Offset(size.width * 0.62f, size.height * 0.48f)
                    )
                }
            }

            // 高清透明底实车图 + 3D 视差动画
            AnimatedContent(
                targetState = currentAngle,
                transitionSpec = {
                    fadeIn(tween(260)) togetherWith fadeOut(tween(200))
                },
                label = "studio_car_angle"
            ) { angle ->
                Image(
                    painter = painterResource(id = angle.resId),
                    contentDescription = "2021款极光白吉利星越L ${angle.label}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(if (angle == StudioAngle.TOP_VIEW) 0.72f else 0.86f)
                        .fillMaxHeight(0.92f)
                        .graphicsLayer {
                            rotationY = animTiltY
                            cameraDistance = 14f * density
                            val scaleBoost = 1f - abs(animTiltY) * 0.004f
                            scaleX = scaleBoost
                            scaleY = scaleBoost
                        }
                )
            }

            // 俯视全景模式：四轮胎压/胎温浮标 + 四门状态高亮
            if (currentAngle == StudioAngle.TOP_VIEW) {
                TpmsCornerPill(
                    title = "左前 FL",
                    bar = snapshot.tpmsFlBar,
                    tempC = snapshot.tpmsFlTempC,
                    doorOpen = snapshot.doorFlOpen,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp)
                )
                TpmsCornerPill(
                    title = "右前 FR",
                    bar = snapshot.tpmsFrBar,
                    tempC = snapshot.tpmsFrTempC,
                    doorOpen = snapshot.doorFrOpen,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 12.dp, end = 12.dp)
                )
                TpmsCornerPill(
                    title = "左后 RL",
                    bar = snapshot.tpmsRlBar,
                    tempC = snapshot.tpmsRlTempC,
                    doorOpen = snapshot.doorRlOpen,
                    modifier = Modifier.align(Alignment.TopStart).padding(top = 12.dp, start = 12.dp)
                )
                TpmsCornerPill(
                    title = "右后 RR",
                    bar = snapshot.tpmsRrBar,
                    tempC = snapshot.tpmsRrTempC,
                    doorOpen = snapshot.doorRrOpen,
                    modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 12.dp, start = 12.dp)
                )
            } else {
                // 左下角极简车名水印 + 滑动提示
                Text(
                    text = "2021 星越L · 极光白   左右滑动切换视角",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 10.5.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 6.dp)
                )
            }

            // 车门未关/双闪实时告警胶囊
            val anyDoorOpen = snapshot.doorFlOpen || snapshot.doorFrOpen || snapshot.doorRlOpen || snapshot.doorRrOpen || snapshot.trunkOpen
            if (anyDoorOpen || turnLeft || turnRight) {
                val warnText = buildString {
                    if (snapshot.doorFlOpen) append("主驾门开 ")
                    if (snapshot.doorFrOpen) append("副驾门开 ")
                    if (snapshot.doorRlOpen) append("左后门开 ")
                    if (snapshot.doorRrOpen) append("右后门开 ")
                    if (snapshot.trunkOpen) append("尾门开 ")
                    if (turnLeft && turnRight) append("双闪开启")
                    else if (turnLeft) append("左转向灯")
                    else if (turnRight) append("右转向灯")
                }.trim()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFF59E0B).copy(alpha = 0.24f))
                        .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = warnText,
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 底部四大高频车控直达条
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioQuickActionBtn(
                label = if (frontDefrostOn) "前除雾 · 开" else "前风挡除雾",
                active = frontDefrostOn,
                activeColor = Color(0xFFF59E0B),
                modifier = Modifier.weight(1f),
                onClick = onToggleFrontDefrost
            )
            StudioQuickActionBtn(
                label = if (snapshot.rearDefrostOn) "后除雾 · 开" else "后风挡除雾",
                active = snapshot.rearDefrostOn,
                activeColor = Color(0xFFF59E0B),
                modifier = Modifier.weight(1f),
                onClick = onToggleRearDefrost
            )
            StudioQuickActionBtn(
                label = "座椅加热/通风",
                active = snapshot.driverSeatHeat > 0 || snapshot.driverSeatVent > 0,
                activeColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onOpenSeatPanel
            )
            StudioQuickActionBtn(
                label = if (snapshot.trunkOpen) "尾门 · 已开" else "电动尾门",
                active = snapshot.trunkOpen,
                activeColor = Color(0xFF38BDF8),
                modifier = Modifier.weight(1f),
                onClick = onOpenTrunkPanel
            )
        }
    }
}

@Composable
private fun TpmsCornerPill(
    title: String,
    bar: Float?,
    tempC: Int?,
    doorOpen: Boolean,
    modifier: Modifier = Modifier
) {
    val lowOrHigh = bar != null && (bar < 2.0f || bar > 2.9f)
    val accentColor = when {
        lowOrHigh -> Color(0xFFEF4444)
        doorOpen -> Color(0xFFF59E0B)
        else -> Color(0xFF34C759)
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xCC0D1422))
            .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Text(
                text = if (doorOpen) "$title · 门开" else title,
                color = Color(0xFFCBD5E1),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        val barStr = if (bar != null) String.format(Locale.US, "%.2f bar", bar) else "-- bar"
        val tempStr = if (tempC != null) " · ${tempC}°C" else ""
        Text(
            text = "$barStr$tempStr",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun StudioQuickActionBtn(
    label: String,
    active: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) activeColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.07f))
            .border(
                1.dp,
                if (active) activeColor else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(12.dp)
            )
            .bubbleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFD5E1F2),
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun CabinTempChip(
    isOutdoor: Boolean,
    tempC: Float?,
    bgCard: Color,
    border: Color,
    textSecondary: Color
) {
    val label = if (isOutdoor) "车外" else "车内"
    val valueText = if (tempC != null) String.format(Locale.US, "%.1f°C", tempC) else "--°C"
    val dotColor = if (isOutdoor) Color(0xFF38BDF8) else Color(0xFF34C759)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = "$label $valueText",
            color = textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
