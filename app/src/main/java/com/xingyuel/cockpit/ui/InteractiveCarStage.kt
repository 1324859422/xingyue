package com.xingyuel.cockpit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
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
                // 车外：太阳 + 云朵轮廓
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
                // 车内：座舱顶盖 + 温度计竖柱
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
 * 车控页：交互式星越L 俯视透视车模（V14.9.0）
 * - 点击前挡 → 切换前除雾；点击后挡 → 切换后除雾
 * - 点击主/副驾座椅 → 渐显弹出复用的「座椅控制面板」
 * - 点击车尾 → 渐显弹出复用的「电动尾门面板」
 */
@Composable
fun TopDownInteractiveCarCard(
    snapshot: VehicleSnapshot,
    frontDefrostOn: Boolean,
    hvacPowerOn: Boolean,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onToggleFrontDefrost: () -> Unit,
    onToggleRearDefrost: () -> Unit,
    onOpenSeatPanel: () -> Unit,
    onOpenTrunkPanel: () -> Unit,
    onOpenAutomationPanel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("星越L 交互式座舱车模", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                Text("点击前/后挡除雾 · 点击座椅/尾门展开控制", color = textSecondary, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                    .bubbleClickable { onOpenAutomationPanel() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("快捷联动开关", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(bgPanel, bgPanel.copy(alpha = 0.85f), bgPanel)
                    )
                )
                .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .pointerInput(frontDefrostOn, snapshot.rearDefrostOn) {
                    detectTapGestures { pos ->
                        val nx = pos.x / size.width.coerceAtLeast(1)
                        val ny = pos.y / size.height.coerceAtLeast(1)
                        when {
                            nx in 0.24f..0.40f && ny in 0.18f..0.82f -> onToggleFrontDefrost()
                            nx in 0.40f..0.66f && ny in 0.18f..0.82f -> onOpenSeatPanel()
                            nx in 0.66f..0.79f && ny in 0.18f..0.82f -> onToggleRearDefrost()
                            nx > 0.79f -> onOpenTrunkPanel()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val carLeft = w * 0.16f
                val carRight = w * 0.84f
                val carW = carRight - carLeft
                val carTop = h * 0.16f
                val carBottom = h * 0.84f
                val carH = carBottom - carTop

                // 车底柔和投影
                drawRoundRect(
                    color = accent.copy(alpha = 0.08f),
                    topLeft = Offset(carLeft - 6f, carTop - 4f),
                    size = Size(carW + 12f, carH + 8f),
                    cornerRadius = CornerRadius(carH * 0.42f, carH * 0.42f)
                )

                // 车身俯视外壳（车头朝左）
                val bodyBrush = Brush.horizontalGradient(
                    listOf(Color(0xFF334155), Color(0xFF1E293B), Color(0xFF334155)),
                    startX = carLeft,
                    endX = carRight
                )
                drawRoundRect(
                    brush = bodyBrush,
                    topLeft = Offset(carLeft, carTop),
                    size = Size(carW, carH),
                    cornerRadius = CornerRadius(carH * 0.36f, carH * 0.36f)
                )
                drawRoundRect(
                    color = Color(0xFF64748B).copy(alpha = 0.65f),
                    topLeft = Offset(carLeft, carTop),
                    size = Size(carW, carH),
                    cornerRadius = CornerRadius(carH * 0.36f, carH * 0.36f),
                    style = Stroke(width = 2.2f)
                )

                // 车内温区氛围柔光
                val cabinGlow = tempZoneColor(snapshot.indoorTempC)
                drawRoundRect(
                    color = cabinGlow.copy(alpha = if (hvacPowerOn) 0.18f else 0.07f),
                    topLeft = Offset(carLeft + carW * 0.25f, carTop + carH * 0.12f),
                    size = Size(carW * 0.50f, carH * 0.76f),
                    cornerRadius = CornerRadius(18f, 18f)
                )

                // 前挡风玻璃（点击前除雾）
                val frontColor = if (frontDefrostOn) Color(0xFFF59E0B) else Color(0xFF38BDF8).copy(alpha = 0.28f)
                val frontGlass = Path().apply {
                    moveTo(carLeft + carW * 0.20f, carTop + carH * 0.16f)
                    lineTo(carLeft + carW * 0.34f, carTop + carH * 0.12f)
                    lineTo(carLeft + carW * 0.34f, carBottom - carH * 0.12f)
                    lineTo(carLeft + carW * 0.20f, carBottom - carH * 0.16f)
                    close()
                }
                drawPath(frontGlass, color = frontColor.copy(alpha = if (frontDefrostOn) 0.55f else 0.24f))
                drawPath(frontGlass, color = frontColor, style = Stroke(width = if (frontDefrostOn) 2.5f else 1.4f))

                // 主驾座椅（左前 -> 俯视靠上侧）与副驾座椅（俯视靠下侧）
                val driverColor = when {
                    snapshot.driverSeatHeat > 0 -> Color(0xFFEF4444)
                    snapshot.driverSeatVent > 0 -> Color(0xFF0EA5E9)
                    else -> Color(0xFF475569)
                }
                val passColor = when {
                    snapshot.passengerSeatHeat > 0 -> Color(0xFFEF4444)
                    else -> Color(0xFF475569)
                }
                val seatX = carLeft + carW * 0.40f
                val seatW = carW * 0.18f
                val seatH = carH * 0.28f
                // 主驾
                drawRoundRect(
                    color = driverColor.copy(alpha = if (snapshot.driverSeatHeat > 0 || snapshot.driverSeatVent > 0) 0.72f else 0.45f),
                    topLeft = Offset(seatX, carTop + carH * 0.16f),
                    size = Size(seatW, seatH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = driverColor,
                    topLeft = Offset(seatX, carTop + carH * 0.16f),
                    size = Size(seatW, seatH),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 1.8f)
                )
                // 副驾
                drawRoundRect(
                    color = passColor.copy(alpha = if (snapshot.passengerSeatHeat > 0) 0.72f else 0.45f),
                    topLeft = Offset(seatX, carBottom - carH * 0.16f - seatH),
                    size = Size(seatW, seatH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = passColor,
                    topLeft = Offset(seatX, carBottom - carH * 0.16f - seatH),
                    size = Size(seatW, seatH),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 1.8f)
                )

                // 后挡风玻璃（点击后除雾）
                val rearColor = if (snapshot.rearDefrostOn) Color(0xFFF59E0B) else Color(0xFF38BDF8).copy(alpha = 0.28f)
                val rearGlass = Path().apply {
                    moveTo(carLeft + carW * 0.72f, carTop + carH * 0.14f)
                    lineTo(carLeft + carW * 0.84f, carTop + carH * 0.20f)
                    lineTo(carLeft + carW * 0.84f, carBottom - carH * 0.20f)
                    lineTo(carLeft + carW * 0.72f, carBottom - carH * 0.14f)
                    close()
                }
                drawPath(rearGlass, color = rearColor.copy(alpha = if (snapshot.rearDefrostOn) 0.55f else 0.22f))
                drawPath(rearGlass, color = rearColor, style = Stroke(width = if (snapshot.rearDefrostOn) 2.5f else 1.4f))

                // 车尾尾门高亮弧线
                val trunkColor = if (snapshot.trunkOpen) Color(0xFFF97316) else Color(0xFFEF4444).copy(alpha = 0.7f)
                drawLine(
                    color = trunkColor,
                    start = Offset(carRight - 4f, carTop + carH * 0.22f),
                    end = Offset(carRight - 4f, carBottom - carH * 0.22f),
                    strokeWidth = if (snapshot.trunkOpen) 5f else 3f,
                    cap = StrokeCap.Round
                )

                // 车头大灯光束
                val headLightColor = Color(0xFFE0F2FE)
                drawLine(headLightColor, Offset(carLeft + 4f, carTop + carH * 0.20f), Offset(carLeft + 4f, carTop + carH * 0.34f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                drawLine(headLightColor, Offset(carLeft + 4f, carBottom - carH * 0.34f), Offset(carLeft + 4f, carBottom - carH * 0.20f), strokeWidth = 3.5f, cap = StrokeCap.Round)
            }

            // 区域微标签（直观提示每个可点区域）
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = if (frontDefrostOn) "前除雾：开" else "点前挡：除雾",
                    color = if (frontDefrostOn) Color(0xFFF59E0B) else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "点座椅：加热/通风/记忆",
                    color = if (snapshot.driverSeatHeat > 0 || snapshot.driverSeatVent > 0 || snapshot.passengerSeatHeat > 0) accent else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (snapshot.rearDefrostOn) "后除雾：开" else "点后挡：除雾",
                    color = if (snapshot.rearDefrostOn) Color(0xFFF59E0B) else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (snapshot.trunkOpen) "尾门：已开" else "点车尾：电动尾门",
                    color = if (snapshot.trunkOpen) Color(0xFFF97316) else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * 实时监控页顶部：全景动态透视车模大舞台（V14.9.0）
 * - 仅在进入「实时监控」页签时运行 30fps 动画协程，离开该页面自动销毁，0% 后台资源占用。
 * - 100% 绑定实车数据：车速(路面+车轮+风痕) / 转向角(弯道+转向灯) / RPM(机舱涡轮) / 油量(油箱液面晃动) / 油门刹车 / 车内温区。
 */
@Composable
fun LiveCarDynamicsStage(
    snapshot: VehicleSnapshot,
    vhal: AdvancedVhalSnapshot,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val speed = (snapshot.speedKmh ?: 0).coerceIn(0, 240)
    val rpm = (snapshot.rpm ?: vhal.vhalRpm ?: 0).coerceIn(0, 8000)
    val steer = (snapshot.steeringAngleRaw ?: 0f).coerceIn(-450f, 450f)
    val fuelPct = (vhal.fuelPercentVhal ?: snapshot.fuelPercent).coerceIn(0f, 100f)
    val accelPct = (vhal.accelPedalPct ?: snapshot.accelPercent ?: 0f).coerceIn(0f, 100f)
    val brakeOn = vhal.brakePedalOn == true || (snapshot.brakePercent ?: 0f) > 5f

    var roadPhase by remember { mutableStateOf(0f) }
    var wheelAngle by remember { mutableStateOf(0f) }
    var turboAngle by remember { mutableStateOf(0f) }
    var sloshPhase by remember { mutableStateOf(0f) }
    var blinkTick by remember { mutableStateOf(0) }

    val latestSpeed by rememberUpdatedState(speed)
    val latestRpm by rememberUpdatedState(rpm)

    // 仅在实时监控页签可见时驱动动画，切换页签自动取消释放
    LaunchedEffect(Unit) {
        while (true) {
            val spd = latestSpeed
            val curRpm = latestRpm
            roadPhase = (roadPhase + (spd * 0.014f + 0.015f)) % 1f
            wheelAngle = (wheelAngle + spd * 0.45f) % 360f
            turboAngle = (turboAngle + (curRpm / 160f).coerceAtLeast(1.2f)) % 360f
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("星越L 实时动态透视", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = if (speed > 0) "行驶中 · ${speed} km/h · ${rpm} rpm" else "驻车怠速 · ${rpm} rpm",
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF090F1E), Color(0xFF111C33), Color(0xFF0B1324))
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val curveOffset = (steer / 450f) * w * 0.14f

                // 1. 动态透视公路与标线（随车速滚动、随方向盘弯折）
                val roadY = h * 0.78f
                drawLine(Color(0xFF334155), Offset(0f, roadY), Offset(w, roadY), strokeWidth = 2f)
                val dashCount = 7
                for (i in 0 until dashCount) {
                    val frac = ((i.toFloat() / dashCount) + roadPhase) % 1f
                    val x = w - frac * w
                    val y = roadY + 10f + (curveOffset * 0.08f * (frac - 0.5f))
                    drawLine(
                        color = accent.copy(alpha = 0.35f + 0.4f * (1f - frac)),
                        start = Offset(x, y),
                        end = Offset(x + 28f, y),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round
                    )
                }

                // 2. 高速气动风阻流线（车速越快越明显）
                val windAlpha = (speed / 120f).coerceIn(0.08f, 0.72f)
                for (i in 0 until 4) {
                    val wf = ((i * 0.25f) + roadPhase * 1.4f) % 1f
                    val wx = w * 0.20f + wf * w * 0.68f
                    val wy = h * (0.20f + i * 0.13f) + sin(wf * 6.28f) * 3f
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = windAlpha * (1f - wf)),
                        start = Offset(wx, wy),
                        end = Offset(wx + 24f + speed * 0.35f, wy),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round
                    )
                }

                // 3. 星越L 侧面透视车身（车头朝左，带座舱温区柔光）
                val carL = w * 0.22f
                val carR = w * 0.78f
                val carW = carR - carL
                val bodyBottom = roadY - 12f
                val bodyTop = h * 0.22f

                val silhouette = Path().apply {
                    moveTo(carL + carW * 0.04f, bodyBottom)
                    lineTo(carL, bodyBottom - 14f)
                    lineTo(carL + carW * 0.05f, h * 0.46f)
                    lineTo(carL + carW * 0.26f, h * 0.40f)
                    lineTo(carL + carW * 0.42f, bodyTop)
                    lineTo(carL + carW * 0.78f, bodyTop + 2f)
                    lineTo(carL + carW * 0.94f, h * 0.44f)
                    lineTo(carR, bodyBottom - 10f)
                    lineTo(carR - carW * 0.04f, bodyBottom)
                    close()
                }
                drawPath(
                    silhouette,
                    brush = Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF0F172A)))
                )
                drawPath(silhouette, color = Color(0xFF64748B), style = Stroke(width = 2.2f, join = StrokeJoin.Round))

                // 座舱温区透视窗
                val cabinColor = tempZoneColor(snapshot.indoorTempC)
                val windowPath = Path().apply {
                    moveTo(carL + carW * 0.30f, h * 0.41f)
                    lineTo(carL + carW * 0.44f, bodyTop + 7f)
                    lineTo(carL + carW * 0.75f, bodyTop + 8f)
                    lineTo(carL + carW * 0.84f, h * 0.41f)
                    close()
                }
                drawPath(windowPath, color = cabinColor.copy(alpha = 0.24f))
                drawPath(windowPath, color = cabinColor.copy(alpha = 0.65f), style = Stroke(width = 1.5f))

                // 4. 机舱透视涡轮核心（随 RPM 加速旋转 + 变色）
                val turboCx = carL + carW * 0.16f
                val turboCy = h * 0.56f
                val turboR = 14f
                val rpmColor = when {
                    rpm > 4000 -> Color(0xFFEF4444)
                    rpm > 2000 -> Color(0xFFF59E0B)
                    else -> Color(0xFF38BDF8)
                }
                drawCircle(rpmColor.copy(alpha = 0.22f), radius = turboR + 4f, center = Offset(turboCx, turboCy))
                drawCircle(rpmColor, radius = turboR, center = Offset(turboCx, turboCy), style = Stroke(width = 1.8f))
                for (b in 0 until 6) {
                    val rad = Math.toRadians((turboAngle + b * 60f).toDouble())
                    drawLine(
                        color = rpmColor,
                        start = Offset(turboCx, turboCy),
                        end = Offset(turboCx + (cos(rad) * turboR * 0.82f).toFloat(), turboCy + (sin(rad) * turboR * 0.82f).toFloat()),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round
                    )
                }

                // 5. 车尾半透明油箱（按真实油量百分比 + 物理波浪晃动）
                val tankL = carL + carW * 0.64f
                val tankT = h * 0.48f
                val tankW = carW * 0.16f
                val tankH = 26f
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(tankL, tankT),
                    size = Size(tankW, tankH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                val fillH = (tankH * (fuelPct / 100f)).coerceIn(3f, tankH - 2f)
                val sloshTilt = (sin(sloshPhase) * (1.8f + (accelPct / 25f) + abs(steer) / 140f)).coerceIn(-5f, 5f)
                val fuelColor = if (fuelPct < 15f) Color(0xFFEF4444) else Color(0xFF22C55E)
                val fuelPath = Path().apply {
                    val topY = tankT + tankH - fillH
                    moveTo(tankL + 2f, tankT + tankH - 2f)
                    lineTo(tankL + 2f, (topY + sloshTilt).coerceIn(tankT + 2f, tankT + tankH - 2f))
                    quadraticBezierTo(
                        tankL + tankW * 0.5f,
                        (topY - sloshTilt * 0.8f).coerceIn(tankT + 2f, tankT + tankH - 2f),
                        tankL + tankW - 2f,
                        (topY - sloshTilt).coerceIn(tankT + 2f, tankT + tankH - 2f)
                    )
                    lineTo(tankL + tankW - 2f, tankT + tankH - 2f)
                    close()
                }
                drawPath(fuelPath, color = fuelColor.copy(alpha = 0.78f))
                drawRoundRect(
                    color = fuelColor.copy(alpha = 0.85f),
                    topLeft = Offset(tankL, tankT),
                    size = Size(tankW, tankH),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 1.4f)
                )

                // 6. 前后旋转车轮（随车速旋转）
                val wheelR = 17f
                val frontWheelX = carL + carW * 0.21f
                val rearWheelX = carL + carW * 0.78f
                val wheelY = bodyBottom
                for (wx in listOf(frontWheelX, rearWheelX)) {
                    drawCircle(Color(0xFF020617), radius = wheelR, center = Offset(wx, wheelY))
                    drawCircle(Color(0xFF94A3B8), radius = wheelR, center = Offset(wx, wheelY), style = Stroke(width = 2.6f))
                    drawCircle(accent.copy(alpha = 0.7f), radius = wheelR * 0.45f, center = Offset(wx, wheelY), style = Stroke(width = 1.6f))
                    for (s in 0 until 5) {
                        val rad = Math.toRadians((wheelAngle + s * 72f).toDouble())
                        drawLine(
                            color = Color(0xFFCBD5E1),
                            start = Offset(wx, wheelY),
                            end = Offset(wx + (cos(rad) * wheelR * 0.82f).toFloat(), wheelY + (sin(rad) * wheelR * 0.82f).toFloat()),
                            strokeWidth = 1.8f,
                            cap = StrokeCap.Round
                        )
                    }
                }

                // 7. 刹车尾灯 & 转向灯闪烁
                if (brakeOn) {
                    drawCircle(Color(0xFFEF4444).copy(alpha = 0.45f), radius = 14f, center = Offset(carR - 3f, h * 0.50f))
                    drawCircle(Color(0xFFEF4444), radius = 5.5f, center = Offset(carR - 3f, h * 0.50f))
                }
                if ((turnLeft || turnRight) && blinkerOn) {
                    val bx = if (turnLeft) carL + 5f else carR - 5f
                    drawCircle(Color(0xFFF59E0B).copy(alpha = 0.45f), radius = 12f, center = Offset(bx, h * 0.52f))
                    drawCircle(Color(0xFFF59E0B), radius = 4.5f, center = Offset(bx, h * 0.52f))
                }
            }

            // 左侧：油门开度 & 刹车实时踏板条
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("油门 ${accelPct.toInt()}%", color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((accelPct / 100f).coerceIn(0.04f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF38BDF8))
                    )
                }
                Text(
                    text = if (brakeOn) "刹车：已踩下" else "刹车：松开",
                    color = if (brakeOn) Color(0xFFEF4444) else textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 右侧：转向角 & 油量实时读数
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val steerDir = when {
                    steer < -8f -> "左转 ${abs(steer).toInt()}°"
                    steer > 8f -> "右转 ${abs(steer).toInt()}°"
                    else -> "直行 0°"
                }
                Text(steerDir, color = Color(0xFFF59E0B), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                Text("油箱 ${fuelPct.toInt()}%", color = Color(0xFF22C55E), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                val openDoors = listOfNotNull(
                    if (vhal.doorFlOpen == true) "主驾门" else null,
                    if (vhal.doorFrOpen == true) "副驾门" else null,
                    if (vhal.doorRlOpen == true) "左后门" else null,
                    if (vhal.doorRrOpen == true) "右后门" else null,
                    if (snapshot.trunkOpen) "尾门" else null
                )
                Text(
                    text = if (openDoors.isEmpty()) "车门全闭" else "开启：${openDoors.joinToString("/")}",
                    color = if (openDoors.isEmpty()) textSecondary else Color(0xFFF97316),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
