package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
 * V15.8.0 实车级 360° 影棚转盘 + 棕白双拼三联屏全景内饰舞台（2021 款极光白星越L）：
 * 1. 「360° 车外环绕」：8 方位连续影棚转盘（每 45° 一帧，手指拖着跟手 360° 丝滑旋转，像懂车帝 360° 看车一样零黑屏）
 * 2. 「进入车内」：高还原 2021 星越L 棕白双拼三联屏全景座舱视角，支持左右轻滑环视 + 座椅/除雾快捷热区
 * 3. 「俯视全景」：高清顶视 + 四轮胎压/胎温与四门实时浮标
 */
enum class CarZonePopup { NONE, SEAT, TRUNK, AUTOMATION }

private enum class StageViewMode(val label: String) {
    ORBIT_360("360° 外观"),
    TOP_VIEW("俯视全景")
}

private data class OrbitFrame(
    val deg: Int,
    val label: String,
    val resId: Int,
    val mirrorX: Boolean = false
)

private val ORBIT_FRAMES = listOf(
    OrbitFrame(0, "正前", R.drawable.car_xingyuel_front, false),
    OrbitFrame(45, "左前 45°", R.drawable.car_xingyuel_front34, false),
    OrbitFrame(90, "左侧", R.drawable.car_xingyuel_side, false),
    OrbitFrame(135, "左后 45°", R.drawable.car_xingyuel_rear34, false),
    OrbitFrame(180, "正后尾灯", R.drawable.car_xingyuel_rear, false),
    OrbitFrame(225, "右后 45°", R.drawable.car_xingyuel_rear34, true),
    OrbitFrame(270, "右侧", R.drawable.car_xingyuel_side, true),
    OrbitFrame(315, "右前 45°", R.drawable.car_xingyuel_front34, true)
)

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

    var viewMode by remember { mutableStateOf(StageViewMode.ORBIT_360) }
    // 360° 连续角度状态（初始 45° 左前经典展厅视角）
    var orbitAngleDeg by remember { mutableFloatStateOf(45f) }

    val normDeg = ((orbitAngleDeg % 360f) + 360f) % 360f
    val frameIdx = (((normDeg + 22.5f) / 45f).toInt()) % ORBIT_FRAMES.size
    val activeFrame = ORBIT_FRAMES[frameIdx]
    // 帧内微倾角（让手指拖动时产生丝滑 3D 透视过渡）
    val subOffsetDeg = ((normDeg - frameIdx * 45f + 540f) % 360f) - 180f
    val animSubTiltY by animateFloatAsState(
        targetValue = (subOffsetDeg * 0.42f).coerceIn(-12f, 12f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
        label = "orbit_sub_tilt"
    )

    val infinite = rememberInfiniteTransition(label = "studio_fx_v158")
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

    // 背景完全跟随当前系统主题自适应变化，不再锁死深色方框
    val stageBgBrush = Brush.verticalGradient(
        listOf(bgPanel, bgCard)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(stageBgBrush)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 顶部精简视角切换 + 实时挡位/车速徽章
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StageViewMode.values().forEach { mode ->
                    val active = viewMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else bgCard)
                            .border(
                                1.dp,
                                if (active) accent else border,
                                RoundedCornerShape(999.dp)
                            )
                            .bubbleClickable { viewMode = mode }
                            .padding(horizontal = 11.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = if (active) Color.White else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 3.5.dp)
            ) {
                Text(
                    text = "${snapshot.gear}挡 · ${speedKmh.toInt()} km/h · ${rpm} RPM",
                    color = textPrimary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        // 精简紧凑的实车展示台（纯外观 360° 环绕 + 俯视胎压全景）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 174.dp else 198.dp)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(viewMode) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = dragAmount / density
                        if (viewMode == StageViewMode.ORBIT_360) {
                            orbitAngleDeg = (orbitAngleDeg + deltaDp * 0.85f + 360f) % 360f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
                // ── 360° 车外环绕 / 俯视全景 ──
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.73f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.22f),
                                Color(0xFF38BDF8).copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = size.width * 0.44f
                        ),
                        topLeft = Offset(cx - size.width * 0.44f, cy - size.height * 0.24f),
                        size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.48f)
                    )
                    // 360° 旋转展台环轨
                    drawOval(
                        color = accent.copy(alpha = 0.28f),
                        topLeft = Offset(cx - size.width * 0.36f, size.height * 0.76f),
                        size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.16f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f)
                    )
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
                    if (brakeOn && viewMode == StageViewMode.ORBIT_360 && activeFrame.deg in 135..225) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFEF4444).copy(alpha = 0.48f), Color.Transparent),
                                center = Offset(size.width * 0.50f, size.height * 0.48f),
                                radius = size.height * 0.36f
                            ),
                            radius = size.height * 0.36f,
                            center = Offset(size.width * 0.50f, size.height * 0.48f)
                        )
                    }
                }

                if (viewMode == StageViewMode.TOP_VIEW) {
                    Image(
                        painter = painterResource(id = R.drawable.car_xingyuel_top),
                        contentDescription = "2021款极光白吉利星越L 俯视全景",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .fillMaxHeight(0.92f)
                    )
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
                    // 8 方位 360° 影棚连续转盘（V15.9.0 放大 14% + 柔和地面阴影与丝滑过渡）
                    AnimatedContent(
                        targetState = activeFrame,
                        transitionSpec = {
                            fadeIn(tween(140)) togetherWith fadeOut(tween(110))
                        },
                        label = "orbit_360_frame"
                    ) { frame ->
                        Image(
                            painter = painterResource(id = frame.resId),
                            contentDescription = "2021款极光白星越L ${frame.label}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.96f)
                                .fillMaxHeight(0.97f)
                                .graphicsLayer {
                                    val baseScale = 1.08f - abs(animSubTiltY) * 0.003f
                                    scaleX = if (frame.mirrorX) -baseScale else baseScale
                                    scaleY = baseScale
                                    rotationY = animSubTiltY
                                    cameraDistance = 15f * density
                                    translationY = -4f * density
                                }
                        )
                    }
                    // 左下角 360° 角度标尺（下移至阴影外侧，绝不压车轮）
                    Text(
                        text = "360° 展厅 · ${activeFrame.label} (${normDeg.toInt()}°) · 左右拖动旋转",
                        color = textSecondary.copy(alpha = 0.80f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 4.dp)
                    )
                }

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

        // V15.9.0 按用户要求移除 3D 展台下方 4 个快捷按钮，保持视觉纯粹宽阔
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
