package com.xingyuel.cockpit.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.R
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

enum class CarZonePopup {
    NONE,
    SEAT,
    TRUNK,
    AUTOMATION
}

/**
 * 温度区间配色：冷(<12°C 冰蓝) / 舒适(12~26°C 翠绿) / 偏热(>26°C 暖橙红)
 */
fun tempZoneColor(tempC: Float?): Color {
    if (tempC == null) return Color(0xFF94A3B8)
    return when {
        tempC < 12f -> Color(0xFF38BDF8)
        tempC <= 26f -> Color(0xFF22C55E)
        else -> Color(0xFFF97316)
    }
}

/**
 * 车外 / 车内温度双图标胶囊（不同图标 + 按温度区间自动变色）
 */
@Composable
fun CabinTempChip(
    isOutdoor: Boolean,
    tempC: Float?,
    bgCard: Color,
    border: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    val zoneColor = tempZoneColor(tempC)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(zoneColor.copy(alpha = 0.14f))
            .border(1.dp, zoneColor.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            val sw = (minOf(w, h) * 0.12f).coerceAtLeast(1.4f)
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (isOutdoor) {
                drawCircle(zoneColor, radius = w * 0.22f, center = Offset(w * 0.34f, h * 0.34f), style = stroke)
                val cloud = Path().apply {
                    moveTo(w * 0.28f, h * 0.78f)
                    lineTo(w * 0.78f, h * 0.78f)
                    cubicTo(w * 0.92f, h * 0.78f, w * 0.92f, h * 0.52f, w * 0.74f, h * 0.52f)
                    cubicTo(w * 0.70f, h * 0.36f, w * 0.44f, h * 0.38f, w * 0.42f, h * 0.54f)
                    cubicTo(w * 0.24f, h * 0.54f, w * 0.20f, h * 0.78f, w * 0.28f, h * 0.78f)
                }
                drawPath(cloud, color = zoneColor, style = stroke)
            } else {
                val roof = Path().apply {
                    moveTo(w * 0.12f, h * 0.44f)
                    lineTo(w * 0.32f, h * 0.20f)
                    lineTo(w * 0.68f, h * 0.20f)
                    lineTo(w * 0.88f, h * 0.44f)
                }
                drawPath(roof, color = zoneColor, style = stroke)
                drawLine(zoneColor, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.72f), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
                drawCircle(zoneColor, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.76f))
            }
        }
        Text(
            text = if (isOutdoor) "车外" else "车内",
            color = textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = tempC?.let { String.format("%.1f°", it) } ?: "--°",
            color = zoneColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/**
 * 实时监控页顶部：极光白 + 棕白双拼内饰 2021款星越L 3D 精模大舞台（V15.0.0）
 * - 支持一键丝滑切换「车外动态视角」与「车内透视视角」
 * - 支持手指拖动 3D 立体微倾视差（cameraDistance + rotationX/Y），松手弹性回正
 * - 车外视角：真实星越L精模 + 车速公路流线 + 气动风痕 + 刹车尾灯 + 转向灯 + 油箱晃动微仪表
 * - 车内视角：透明玻璃顶棕白内饰精模，直接点击座椅/前除雾/后除雾/尾门交互控制
 * - 零后台开销：仅在当前页面且处于车外视角时驱动 30fps 轻量叠加动画，切走自动释放。
 */
@Composable
fun LiveCar3DStudioStage(
    snapshot: VehicleSnapshot,
    vhal: AdvancedVhalSnapshot,
    frontDefrostOn: Boolean = false,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onToggleFrontDefrost: () -> Unit = {},
    onToggleRearDefrost: () -> Unit = {},
    onOpenSeatPanel: () -> Unit = {},
    onOpenTrunkPanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var insideMode by remember { mutableStateOf(false) }
    var targetTiltX by remember { mutableStateOf(0f) }
    var targetTiltY by remember { mutableStateOf(0f) }
    val tiltX by animateFloatAsState(targetTiltX, spring(dampingRatio = 0.65f, stiffness = 260f), label = "car_tilt_x")
    val tiltY by animateFloatAsState(targetTiltY, spring(dampingRatio = 0.65f, stiffness = 260f), label = "car_tilt_y")

    val speed = (snapshot.speedKmh ?: 0).coerceIn(0, 240)
    val rpm = (snapshot.rpm ?: vhal.vhalRpm ?: 0).coerceIn(0, 8000)
    val steer = (snapshot.steeringAngleRaw ?: 0f).coerceIn(-450f, 450f)
    val fuelPct = (vhal.fuelPercentVhal ?: snapshot.fuelPercent).coerceIn(0f, 100f)
    val accelPct = (vhal.accelPedalPct ?: snapshot.accelPercent ?: 0f).coerceIn(0f, 100f)
    val brakeOn = vhal.brakePedalOn == true || (snapshot.brakePercent ?: 0f) > 5f

    var roadPhase by remember { mutableStateOf(0f) }
    var sloshPhase by remember { mutableStateOf(0f) }
    var blinkTick by remember { mutableStateOf(0) }

    val latestSpeed by rememberUpdatedState(speed)

    // 仅在实时监控页的「车外动态」模式下运行 30fps 轻量叠加动画；车内静止模式 0fps，离开页面自动释放
    LaunchedEffect(insideMode) {
        if (insideMode) return@LaunchedEffect
        while (true) {
            val spd = latestSpeed
            roadPhase = (roadPhase + (spd * 0.015f + 0.012f)) % 1f
            sloshPhase = (sloshPhase + 0.14f) % 6.28318f
            blinkTick = (blinkTick + 1) % 24
            delay(33L)
        }
    }

    val turnLeft = vhal.turnLeftOn == true || steer < -25f
    val turnRight = vhal.turnRightOn == true || steer > 25f
    val blinkerOn = blinkTick < 12

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：车外/车内视角切换 + 实时速度转速 + 车内外双温区胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2021 星越L · 极光白", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                // 车外 / 车内 切换胶囊
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(50))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(false to "车外动态", true to "进入车内").forEach { (isIn, label) ->
                        val active = insideMode == isIn
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) accent else Color.Transparent)
                                .bubbleClickable { insideMode = isIn }
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else textSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = if (speed > 0) "${speed} km/h · ${rpm} rpm" else "驻车 · ${rpm} rpm",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CabinTempChip(isOutdoor = true, tempC = snapshot.ambientTempC, bgCard = bgCard, border = border, textSecondary = textSecondary)
                CabinTempChip(isOutdoor = false, tempC = snapshot.indoorTempC, bgCard = bgCard, border = border, textSecondary = textSecondary)
            }
        }

        // 主 3D 精模舞台（支持拖动 3D 视差倾斜，车内视角支持点击座椅/除雾/尾门）
        val stageBg = if (insideMode) Color(0xFF0A101E) else Color(0xFF0A121F)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(218.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(stageBg)
                .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                .pointerInput(insideMode) {
                    detectDragGestures(
                        onDragEnd = {
                            targetTiltX = 0f
                            targetTiltY = 0f
                        },
                        onDragCancel = {
                            targetTiltX = 0f
                            targetTiltY = 0f
                        }
                    ) { change, drag ->
                        change.consume()
                        targetTiltY = (targetTiltY + drag.x * 0.08f).coerceIn(-12f, 12f)
                        targetTiltX = (targetTiltX - drag.y * 0.06f).coerceIn(-8f, 8f)
                    }
                }
                .pointerInput(insideMode, frontDefrostOn, snapshot.rearDefrostOn) {
                    detectTapGestures { pos ->
                        val nx = pos.x / size.width.coerceAtLeast(1)
                        val ny = pos.y / size.height.coerceAtLeast(1)
                        if (insideMode) {
                            when {
                                nx in 0.26f..0.41f && ny in 0.16f..0.84f -> onToggleFrontDefrost()
                                nx in 0.41f..0.60f && ny in 0.16f..0.84f -> onOpenSeatPanel()
                                nx in 0.78f..0.89f && ny in 0.16f..0.84f -> onToggleRearDefrost()
                                nx > 0.86f -> onOpenTrunkPanel()
                            }
                        } else {
                            // 车外模式点车身中部直接丝滑进入车内
                            if (nx in 0.30f..0.72f && ny in 0.22f..0.78f) {
                                insideMode = true
                            }
                        }
                    }
                }
        ) {
            Crossfade(targetState = insideMode, label = "car_3d_view_switch") { isInside ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationX = tiltX
                            rotationY = tiltY
                            cameraDistance = 14f * density
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(
                            id = if (isInside) R.drawable.car_xingyuel_int else R.drawable.car_xingyuel_ext
                        ),
                        contentDescription = if (isInside) "星越L车内透视3D精模" else "星越L车外3D精模",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxHeight(0.96f)
                            .fillMaxWidth(0.76f)
                    )

                    if (!isInside) {
                        // 车外视角实时光效叠加：动态公路光流 + 风阻流线 + 刹车尾灯 + 转向灯
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val roadY = h * 0.87f
                            val curveOffset = (steer / 450f) * w * 0.10f

                            // 公路动态流动标线
                            val dashCount = 7
                            for (i in 0 until dashCount) {
                                val frac = ((i.toFloat() / dashCount) + roadPhase) % 1f
                                val x = w - frac * w
                                val y = roadY + (curveOffset * 0.08f * (frac - 0.5f))
                                drawLine(
                                    color = accent.copy(alpha = 0.20f + 0.45f * (1f - frac)),
                                    start = Offset(x, y),
                                    end = Offset(x + 34f, y),
                                    strokeWidth = 2.6f,
                                    cap = StrokeCap.Round
                                )
                            }

                            // 高速风阻流线
                            if (speed >= 15) {
                                val windAlpha = (speed / 130f).coerceIn(0.12f, 0.62f)
                                for (i in 0 until 4) {
                                    val wf = ((i * 0.25f) + roadPhase * 1.35f) % 1f
                                    val wx = w * 0.16f + wf * w * 0.68f
                                    val wy = h * (0.16f + i * 0.15f)
                                    drawLine(
                                        color = Color(0xFF38BDF8).copy(alpha = windAlpha * (1f - wf)),
                                        start = Offset(wx, wy),
                                        end = Offset(wx + 26f + speed * 0.35f, wy),
                                        strokeWidth = 2f,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }

                            // 刹车尾灯红光光晕
                            if (brakeOn) {
                                val tailPos = Offset(w * 0.80f, h * 0.48f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color(0xFFEF4444).copy(alpha = 0.72f), Color.Transparent),
                                        center = tailPos,
                                        radius = 34f
                                    ),
                                    radius = 34f,
                                    center = tailPos
                                )
                            }

                            // 转向灯琥珀闪烁光晕
                            if ((turnLeft || turnRight) && blinkerOn) {
                                val pos = if (turnLeft) Offset(w * 0.20f, h * 0.52f) else Offset(w * 0.80f, h * 0.49f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color(0xFFF59E0B).copy(alpha = 0.78f), Color.Transparent),
                                        center = pos,
                                        radius = 28f
                                    ),
                                    radius = 28f,
                                    center = pos
                                )
                            }
                        }
                    } else {
                        // 车内透视视角：在真皮座椅与前/后风挡上叠加柔和光效热区
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            // 前挡风玻璃除雾热浪光晕
                            if (frontDefrostOn) {
                                val c = Offset(w * 0.34f, h * 0.50f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color(0xFFF59E0B).copy(alpha = 0.48f), Color.Transparent),
                                        center = c,
                                        radius = h * 0.30f
                                    ),
                                    radius = h * 0.30f,
                                    center = c
                                )
                            }

                            // 主驾座椅光晕（左下侧方向盘后方）
                            val drvColor = when {
                                snapshot.driverSeatHeat > 0 -> Color(0xFFEF4444)
                                snapshot.driverSeatVent > 0 -> Color(0xFF38BDF8)
                                else -> null
                            }
                            if (drvColor != null) {
                                val c = Offset(w * 0.49f, h * 0.62f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(drvColor.copy(alpha = 0.55f), Color.Transparent),
                                        center = c,
                                        radius = h * 0.22f
                                    ),
                                    radius = h * 0.22f,
                                    center = c
                                )
                            }

                            // 副驾座椅光晕（左上侧）
                            if (snapshot.passengerSeatHeat > 0) {
                                val c = Offset(w * 0.49f, h * 0.38f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color(0xFFEF4444).copy(alpha = 0.55f), Color.Transparent),
                                        center = c,
                                        radius = h * 0.22f
                                    ),
                                    radius = h * 0.22f,
                                    center = c
                                )
                            }

                            // 后挡风玻璃除雾光晕
                            if (snapshot.rearDefrostOn) {
                                val c = Offset(w * 0.80f, h * 0.50f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color(0xFFF59E0B).copy(alpha = 0.48f), Color.Transparent),
                                        center = c,
                                        radius = h * 0.26f
                                    ),
                                    radius = h * 0.26f,
                                    center = c
                                )
                            }
                        }
                    }
                }
            }

            // 左侧紧凑实时工况浮标：油门开度 + 刹车 + 转速
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xAA0B1324))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("油门 ${accelPct.toInt()}%", color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((accelPct / 100f).coerceIn(0.05f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF38BDF8))
                    )
                }
                Text(
                    text = if (brakeOn) "刹车：踩下" else "刹车：松开",
                    color = if (brakeOn) Color(0xFFEF4444) else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 右侧紧凑实时工况浮标：转向角 + 动态液面油箱 + 车门
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xAA0B1324))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val steerDir = when {
                    steer < -8f -> "左转 ${abs(steer).toInt()}°"
                    steer > 8f -> "右转 ${abs(steer).toInt()}°"
                    else -> "直行 0°"
                }
                Text(steerDir, color = Color(0xFFF59E0B), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                // 迷你物理晃动油箱液位条
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("油量 ${fuelPct.toInt()}%", color = Color(0xFF22C55E), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Canvas(modifier = Modifier.size(22.dp, 14.dp)) {
                        val w = size.width
                        val h = size.height
                        drawRoundRect(Color(0xFF0F172A), cornerRadius = CornerRadius(4f, 4f))
                        val fillH = (h * (fuelPct / 100f)).coerceIn(2f, h - 2f)
                        val tilt = (sin(sloshPhase) * (1.2f + accelPct / 40f)).coerceIn(-3f, 3f)
                        val fp = Path().apply {
                            val topY = h - fillH
                            moveTo(1f, h - 1f)
                            lineTo(1f, (topY + tilt).coerceIn(1f, h - 1f))
                            lineTo(w - 1f, (topY - tilt).coerceIn(1f, h - 1f))
                            lineTo(w - 1f, h - 1f)
                            close()
                        }
                        drawPath(fp, color = if (fuelPct < 15f) Color(0xFFEF4444) else Color(0xFF22C55E))
                        drawRoundRect(Color(0xFF22C55E).copy(alpha = 0.7f), cornerRadius = CornerRadius(4f, 4f), style = Stroke(1.2f))
                    }
                }
                val openDoors = listOfNotNull(
                    if (vhal.doorFlOpen == true) "主驾" else null,
                    if (vhal.doorFrOpen == true) "副驾" else null,
                    if (vhal.doorRlOpen == true) "左后" else null,
                    if (vhal.doorRrOpen == true) "右后" else null,
                    if (snapshot.trunkOpen) "尾门" else null
                )
                Text(
                    text = if (openDoors.isEmpty()) "车门全闭" else "开:${openDoors.joinToString("/")}",
                    color = if (openDoors.isEmpty()) textSecondary else Color(0xFFF97316),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 底部轻量操作提示条
            Text(
                text = if (insideMode) "拖动微倾3D视角 · 点击前/后风挡除雾 · 点击真皮座椅/尾门展开控制" else "拖动微倾3D视角 · 点击车身直接进入棕白内饰透视",
                color = textSecondary.copy(alpha = 0.85f),
                fontSize = 9.5.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
            )
        }
    }
}
