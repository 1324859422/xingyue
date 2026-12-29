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
    ORBIT_360("360° 车外"),
    INTERIOR("进入车内"),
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
    var studioBright by remember { mutableStateOf(false) }

    // 360° 连续角度状态（初始 45° 左前经典展厅视角）
    var orbitAngleDeg by remember { mutableFloatStateOf(45f) }
    // 内饰左右环视偏移（-48dp .. +48dp）
    var interiorPanDp by remember { mutableFloatStateOf(0f) }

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
    val animInteriorPan by animateFloatAsState(
        targetValue = interiorPanDp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 280f),
        label = "interior_pan"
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
                StageViewMode.values().forEach { mode ->
                    val active = viewMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else Color.White.copy(alpha = 0.08f))
                            .border(
                                1.dp,
                                if (active) accent else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(999.dp)
                            )
                            .bubbleClickable { viewMode = mode }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = if (active) Color.White else Color(0xFFD5E1F2),
                            fontSize = 11.5.sp,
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
                if (viewMode != StageViewMode.INTERIOR) {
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
        }

        // 中央交互舞台（360° 自由拖动旋转 / 棕白双拼内饰环视 / 俯视胎压全景）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 224.dp else 270.dp)
                .clip(RoundedCornerShape(18.dp))
                .pointerInput(viewMode) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = dragAmount / density
                        when (viewMode) {
                            StageViewMode.ORBIT_360 -> {
                                // 每拖动 1dp 旋转约 0.85°，120Hz 手机和 160dpi 车机手感完全一致
                                orbitAngleDeg = (orbitAngleDeg + deltaDp * 0.85f + 360f) % 360f
                            }
                            StageViewMode.INTERIOR -> {
                                interiorPanDp = (interiorPanDp + deltaDp * 0.45f).coerceIn(-48f, 48f)
                            }
                            StageViewMode.TOP_VIEW -> Unit
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (viewMode == StageViewMode.INTERIOR) {
                // ── 棕白双拼三联屏全景座舱 ──
                Image(
                    painter = painterResource(id = R.drawable.car_xingyuel_interior),
                    contentDescription = "2021款星越L 棕白双拼三联屏座舱",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.14f
                            scaleY = 1.14f
                            translationX = animInteriorPan * density
                        }
                )
                // 顶部柔和暗角渐变，保证文字与热区清晰
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.28f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.45f)
                                )
                            )
                        )
                )
                // 座舱快捷浮标热区：主驾座椅 / 中控前除雾 / 副驾座椅
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = 14.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xCC0D1422))
                        .border(1.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onOpenSeatPanel() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    val heatStr = if (snapshot.driverSeatHeat > 0) "加热${snapshot.driverSeatHeat}档" else if (snapshot.driverSeatVent > 0) "通风${snapshot.driverSeatVent}档" else "座椅控温"
                    Text("主驾 · $heatStr", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xCC0D1422))
                        .border(1.dp, if (frontDefrostOn) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onToggleFrontDefrost() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (frontDefrostOn) "前风挡除雾 · 已开启" else "点击前挡 · 快捷除雾",
                        color = if (frontDefrostOn) Color(0xFFFDE68A) else Color(0xFFE2E8F0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 14.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xCC0D1422))
                        .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onOpenSeatPanel() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    val pStr = if (snapshot.passengerSeatHeat > 0) "加热${snapshot.passengerSeatHeat}档" else "座椅加热"
                    Text("副驾 · $pStr", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "2021 星越L · 棕白双拼三联屏座舱   左右拖动环视内饰",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 10.5.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp)
                )
            } else {
                // ── 360° 车外环绕 / 俯视全景 ──
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.73f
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
                    // 8 方位 360° 影棚连续转盘
                    AnimatedContent(
                        targetState = activeFrame,
                        transitionSpec = {
                            fadeIn(tween(110)) togetherWith fadeOut(tween(90))
                        },
                        label = "orbit_360_frame"
                    ) { frame ->
                        Image(
                            painter = painterResource(id = frame.resId),
                            contentDescription = "2021款极光白星越L ${frame.label}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .fillMaxHeight(0.92f)
                                .graphicsLayer {
                                    scaleX = if (frame.mirrorX) -1f else 1f
                                    rotationY = animSubTiltY
                                    cameraDistance = 15f * density
                                    val s = 1f - abs(animSubTiltY) * 0.003f
                                    scaleY = s
                                }
                        )
                    }
                    // 左下角 360° 角度标尺
                    Text(
                        text = "360° 展厅 · ${activeFrame.label} (${normDeg.toInt()}°)   左右拖动自由旋转",
                        color = Color.White.copy(alpha = 0.52f),
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 6.dp)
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
