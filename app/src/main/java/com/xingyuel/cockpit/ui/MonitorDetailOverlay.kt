package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.telemetry.TelemetrySample
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class MonitorDetailKind(val title: String, val subtitle: String) {
    SPEED("实时车速 · 加速动态仪", "实时速度动态建模与趋势曲线"),
    RPM("发动机转速 · 红线换挡仪", "实时转速表盘与波动曲线"),
    PEDALS("油门 & 刹车踏板建模", "双踏板实时踩踏深度与曲线"),
    STEERING("方向盘转角 · 前轮转向建模", "实时方向盘舵角与前轮偏转"),
    TEMP("车内 / 车外温度监测", "座舱与环境实时温差曲线"),
    FUEL("剩余油量 & 续航监测", "油箱实时液位与表显续航"),
    OIL_FUEL("机油液位 & 综合油耗", "机油健康度与油耗趋势曲线"),
    TPMS("四轮胎压监测 (TPMS)", "星越L四轮实时胎压与安全参考")
}

/**
 * V13.1 实时监控点击放大详情浮层（严格应用内居中遮罩，绝不用系统 Dialog）：
 * - 左半边：按当前整车 UI 主题风格自适应的实时动态建模（软萌卡哇伊 / 黑武士战斗风 / 经典精密仪）
 * - 右半边：同步调取该项的实时数据曲线 + 极值/均值统计
 */
@Composable
fun MonitorDetailOverlay(
    kind: MonitorDetailKind,
    snapshot: VehicleSnapshot,
    samples: List<TelemetrySample>,
    simDriving: Boolean,
    uiStyle: CockpitUiStyle,
    palette: CockpitPalette,
    onDismiss: () -> Unit
) {
    val isKawaii = uiStyle == CockpitUiStyle.KAWAII_CREAM
    val isStealth = uiStyle == CockpitUiStyle.DARK_KNIGHT || uiStyle == CockpitUiStyle.SUNSET_ROSE
    val themeTag = when {
        isKawaii -> "软萌甜酷仪表"
        isStealth -> "战机竞技仪表"
        else -> "精密座舱仪表"
    }
    val primaryGlow = when {
        isKawaii -> Color(0xFFFF6BA9)
        isStealth -> Color(0xFFFF3B30)
        else -> palette.accent
    }
    val secondaryGlow = when {
        isKawaii -> Color(0xFFB57BFF)
        isStealth -> Color(0xFFFF9500)
        else -> Color(0xFF00C7BE)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "monitor_detail_anim")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )

    var entered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    val animScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { entered = true }

    fun requestDismiss() {
        if (dismissing) return
        dismissing = true
        entered = false
        animScope.launch {
            delay(200L)
            onDismiss()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.88f,
        animationSpec = if (entered) {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(durationMillis = 190)
        },
        label = "monitor_overlay_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (entered) 200 else 180),
        label = "monitor_overlay_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        val isCompact = LocalCompactLayout.current
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.94f else 0.88f)
                .fillMaxHeight(if (isCompact) 0.88f else 0.84f)
                .widthIn(max = 960.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(24.dp))
                .background(palette.modalBg)
                .border(1.5.dp, primaryGlow.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶栏标题
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(primaryGlow))
                    Column {
                        Text(kind.title, color = palette.modalTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text(kind.subtitle, color = palette.modalTextSecondary, fontSize = 11.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(primaryGlow.copy(alpha = 0.14f))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(themeTag, color = primaryGlow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.danger)
                        .bubbleClickable { requestDismiss() }
                        .padding(horizontal = 15.dp, vertical = 6.dp)
                ) {
                    Text("关闭 ✕", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            val modelBox: @Composable (Modifier) -> Unit = { boxMod ->
                Box(
                    modifier = boxMod
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.modalItemBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (kind) {
                        MonitorDetailKind.SPEED -> SpeedDynamicModel(snapshot, samples, isKawaii, isStealth, primaryGlow, secondaryGlow, pulsePhase, palette)
                        MonitorDetailKind.RPM -> RpmDynamicModel(snapshot, isKawaii, isStealth, primaryGlow, secondaryGlow, pulsePhase, palette)
                        MonitorDetailKind.PEDALS -> PedalsDynamicModel(snapshot, isKawaii, primaryGlow, palette)
                        MonitorDetailKind.STEERING -> SteeringDynamicModel(snapshot, isKawaii, primaryGlow, secondaryGlow, palette)
                        MonitorDetailKind.TEMP -> TempDynamicModel(snapshot, primaryGlow, secondaryGlow, palette)
                        MonitorDetailKind.FUEL -> FuelDynamicModel(snapshot, isKawaii, primaryGlow, wavePhase, palette)
                        MonitorDetailKind.OIL_FUEL -> OilFuelDynamicModel(snapshot, primaryGlow, secondaryGlow, palette)
                        MonitorDetailKind.TPMS -> TpmsChassisModel(snapshot, simDriving, isKawaii, primaryGlow, palette)
                    }
                }
            }
            val curveCol: @Composable (Modifier) -> Unit = { colMod ->
                Column(
                    modifier = colMod
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.modalItemBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (kind == MonitorDetailKind.TPMS) {
                        TpmsRightDetailPanel(simDriving, palette, primaryGlow)
                    } else {
                        LiveMetricCurvePanel(kind, snapshot, samples, primaryGlow, secondaryGlow, palette)
                    }
                }
            }
            // 主内容区：宽屏左右双栏 | 竖屏/分屏上下堆叠滚动
            if (isCompact) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    modelBox(Modifier.fillMaxWidth().heightIn(min = 240.dp))
                    curveCol(Modifier.fillMaxWidth().heightIn(min = 260.dp))
                }
            } else {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    modelBox(Modifier.weight(0.95f).fillMaxHeight())
                    curveCol(Modifier.weight(1.05f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun SpeedDynamicModel(
    snapshot: VehicleSnapshot,
    samples: List<TelemetrySample>,
    isKawaii: Boolean,
    isStealth: Boolean,
    primaryGlow: Color,
    secondaryGlow: Color,
    pulsePhase: Float,
    palette: CockpitPalette
) {
    val spd = snapshot.speedKmh ?: 0
    val prevSpd = samples.dropLast(1).lastOrNull()?.speedKmh?.toInt() ?: spd
    val accelDelta = spd - prevSpd
    val ratio = (spd / 160f).coerceIn(0f, 1f)
    val moodLabel = when {
        isKawaii && spd >= 80 -> "呼呼加速中 ✨"
        isKawaii && spd > 0 -> "稳稳出发啦 ~"
        isKawaii -> "乖乖待命中 ♡"
        isStealth && accelDelta >= 4 -> "BOOST 急加速"
        isStealth && spd >= 100 -> "高速巡航锁定"
        accelDelta >= 4 -> "正在加速"
        accelDelta <= -4 -> "减速制动中"
        spd > 0 -> "平稳行驶"
        else -> "驻车待命"
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("速度加速动态框", color = palette.modalTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primaryGlow.copy(alpha = 0.16f))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(moodLabel, color = primaryGlow, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(210.dp)) {
                val strokeW = 16.dp.toPx()
                val inset = strokeW / 2f + 10.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                val topLeft = Offset(inset, inset)

                // 外圈脉冲光晕
                drawArc(
                    color = primaryGlow.copy(alpha = 0.12f + 0.10f * pulsePhase),
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(inset - 6.dp.toPx(), inset - 6.dp.toPx()),
                    size = Size(arcSize.width + 12.dp.toPx(), arcSize.height + 12.dp.toPx()),
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )
                // 底轨
                drawArc(
                    color = palette.border,
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // 动态速度渐变弧
                drawArc(
                    brush = Brush.sweepGradient(listOf(secondaryGlow, primaryGlow, primaryGlow)),
                    startAngle = 140f,
                    sweepAngle = (260f * ratio).coerceAtLeast(4f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // 刻度点
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = arcSize.width / 2f - 18.dp.toPx()
                for (i in 0..8) {
                    val deg = 140.0 + (260.0 / 8.0) * i
                    val rad = Math.toRadians(deg)
                    val px = cx + (r * cos(rad)).toFloat()
                    val py = cy + (r * sin(rad)).toFloat()
                    val lit = i / 8f <= ratio
                    drawCircle(
                        color = if (lit) primaryGlow else palette.modalTextSecondary.copy(alpha = 0.35f),
                        radius = if (isKawaii) 4.dp.toPx() else 2.5.dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$spd", color = primaryGlow, fontSize = 52.sp, fontWeight = FontWeight.Black)
                Text("km/h · ${snapshot.gear}挡", color = palette.modalTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 底部动态加速条（模拟加速 G 值/推背感）
        val boostNorm = ((abs(accelDelta) / 12f) + ratio * 0.45f).coerceIn(0.08f, 1f)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (isKawaii) "甜酷能量推背条" else "实时加速推背条", color = palette.modalTextSecondary, fontSize = 10.5.sp)
                Text(
                    if (accelDelta >= 0) "+${accelDelta} km/h/s" else "${accelDelta} km/h/s",
                    color = primaryGlow,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..12).forEach { idx ->
                    val lit = idx / 12f <= boostNorm
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (lit) primaryGlow.copy(alpha = 0.55f + idx * 0.035f) else palette.bgCard)
                    )
                }
            }
        }
    }
}

@Composable
private fun RpmDynamicModel(
    snapshot: VehicleSnapshot,
    isKawaii: Boolean,
    isStealth: Boolean,
    primaryGlow: Color,
    secondaryGlow: Color,
    pulsePhase: Float,
    palette: CockpitPalette
) {
    val rpm = snapshot.rpm ?: 0
    val ratio = (rpm / 6500f).coerceIn(0f, 1f)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 顶部 8 颗换挡提示灯
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (1..8).forEach { i ->
                val lit = i / 8f <= ratio
                val ledColor = when {
                    i >= 7 -> Color(0xFFFF3B30)
                    i >= 5 -> Color(0xFFFF9500)
                    else -> if (isKawaii) Color(0xFFFF6BA9) else Color(0xFF28A745)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (lit) ledColor else palette.bgCard)
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(205.dp)) {
                val strokeW = 15.dp.toPx()
                val inset = strokeW / 2f + 8.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = palette.border,
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // 红线区标记
                drawArc(
                    color = Color(0x66FF3B30),
                    startAngle = 345f,
                    sweepAngle = 55f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(secondaryGlow, primaryGlow, Color(0xFFFF3B30))),
                    startAngle = 140f,
                    sweepAngle = (260f * ratio).coerceAtLeast(4f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$rpm", color = if (rpm >= 5200) Color(0xFFFF3B30) else primaryGlow, fontSize = 42.sp, fontWeight = FontWeight.Black)
                Text("RPM · ${if (rpm >= 4000) "高转爆发" else if (rpm >= 350) "运转平顺" else "怠速/熄火"}", color = palette.modalTextSecondary, fontSize = 11.5.sp)
            }
        }
        Text(
            if (isStealth) "2.0TD 涡轮红线 6500 RPM · 挡位 ${snapshot.gear}" else "当前挡位 ${snapshot.gear} · 脉冲监控中",
            color = palette.modalTextSecondary.copy(alpha = 0.7f + 0.3f * pulsePhase),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun PedalsDynamicModel(
    snapshot: VehicleSnapshot,
    isKawaii: Boolean,
    primaryGlow: Color,
    palette: CockpitPalette
) {
    val accel = (snapshot.accelPercent ?: 0f).coerceIn(0f, 100f)
    val brake = (snapshot.brakePercent ?: 0f).coerceIn(0f, 100f)
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("双踏板实时踩踏建模", color = palette.modalTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            PedalBarColumn("刹车踏板", brake, Color(0xFFFF3B30), palette)
            PedalBarColumn("油门踏板", accel, if (isKawaii) primaryGlow else Color(0xFFFF6B35), palette)
        }
        Text(
            when {
                brake >= 55f -> "当前处于急刹制动状态"
                accel >= 65f -> "当前处于大油门加速状态"
                else -> "踏板开合度实时同步中"
            },
            color = palette.modalTextSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun PedalBarColumn(label: String, pct: Float, color: Color, palette: CockpitPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${pct.toInt()}%", color = color, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(175.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.bgCard)
                .border(1.5.dp, color.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight((pct / 100f).coerceIn(0.06f, 1f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f))))
            )
        }
        Text(label, color = palette.modalTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SteeringDynamicModel(
    snapshot: VehicleSnapshot,
    isKawaii: Boolean,
    primaryGlow: Color,
    secondaryGlow: Color,
    palette: CockpitPalette
) {
    val rawDeg = snapshot.steeringAngleRaw ?: 0f
    // 45ms 极速线性插值：配合 30Hz 传感器采样，让方向盘和下方双前轮以 60fps 紧贴手部丝滑转动
    val deg by animateFloatAsState(
        targetValue = rawDeg,
        animationSpec = tween(durationMillis = 45, easing = LinearEasing),
        label = "steering_smooth_deg"
    )
    val statusStr = when {
        abs(rawDeg) < 5f -> "已回正 0°"
        rawDeg > 0f -> "向左打 ${rawDeg.toInt()}°"
        else -> "向右打 ${abs(rawDeg).toInt()}°"
    }
    val wheelPivot = (-deg / 14f).coerceIn(-35f, 35f)

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("实时方向盘 & 前轮建模", color = palette.modalTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(statusStr, color = primaryGlow, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }

        // 实时旋转三幅方向盘 + 下方同步偏转双前轮
        Canvas(modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
            val cx = size.width / 2f
            val wheelCy = size.height * 0.40f
            val wheelR = (size.minDimension * 0.34f).coerceAtMost(78.dp.toPx())

            // 方向盘外圈（随真实角度实时旋转）
            rotate(degrees = -deg, pivot = Offset(cx, wheelCy)) {
                drawCircle(
                    color = primaryGlow.copy(alpha = 0.16f),
                    radius = wheelR + 8.dp.toPx(),
                    center = Offset(cx, wheelCy)
                )
                drawCircle(
                    color = primaryGlow,
                    radius = wheelR,
                    center = Offset(cx, wheelCy),
                    style = Stroke(width = 11.dp.toPx())
                )
                // 12 点回正红标
                drawLine(
                    color = if (isKawaii) Color(0xFFFFD166) else Color(0xFFFF3B30),
                    start = Offset(cx, wheelCy - wheelR - 5.dp.toPx()),
                    end = Offset(cx, wheelCy - wheelR + 7.dp.toPx()),
                    strokeWidth = 6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // 三幅骨架
                drawLine(primaryGlow, Offset(cx - wheelR + 6.dp.toPx(), wheelCy), Offset(cx + wheelR - 6.dp.toPx(), wheelCy), strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(primaryGlow, Offset(cx, wheelCy), Offset(cx, wheelCy + wheelR - 6.dp.toPx()), strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = palette.modalBg, radius = 17.dp.toPx(), center = Offset(cx, wheelCy))
                drawCircle(color = secondaryGlow, radius = 17.dp.toPx(), center = Offset(cx, wheelCy), style = Stroke(width = 3.dp.toPx()))
            }

            // 下方前轮转向建模（左右两只前轮同步偏转）
            val axleY = size.height * 0.84f
            val leftWheelX = cx - 54.dp.toPx()
            val rightWheelX = cx + 54.dp.toPx()
            drawLine(
                color = palette.modalTextSecondary.copy(alpha = 0.5f),
                start = Offset(leftWheelX, axleY),
                end = Offset(rightWheelX, axleY),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
            listOf(leftWheelX, rightWheelX).forEach { wx ->
                rotate(degrees = wheelPivot, pivot = Offset(wx, axleY)) {
                    drawRoundRect(
                        color = secondaryGlow,
                        topLeft = Offset(wx - 11.dp.toPx(), axleY - 22.dp.toPx()),
                        size = Size(22.dp.toPx(), 44.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }
        Text("前轮实际偏转角 ≈ ${String.format("%.1f°", abs(wheelPivot))}", color = palette.modalTextSecondary, fontSize = 10.5.sp)
    }
}

@Composable
private fun TempDynamicModel(snapshot: VehicleSnapshot, primaryGlow: Color, secondaryGlow: Color, palette: CockpitPalette) {
    val inT = snapshot.indoorTempC
    val outT = snapshot.ambientTempC
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("座舱与车外实时温度", color = palette.modalTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier.size(116.dp).clip(CircleShape).background(primaryGlow.copy(alpha = 0.14f)).border(3.dp, primaryGlow, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(inT?.let { String.format("%.1f°", it) } ?: "--", color = primaryGlow, fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Text("车内温度", color = palette.modalTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier.size(116.dp).clip(CircleShape).background(secondaryGlow.copy(alpha = 0.14f)).border(3.dp, secondaryGlow, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(outT?.let { String.format("%.1f°", it) } ?: "--", color = secondaryGlow, fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Text("车外温度", color = palette.modalTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        val diff = if (inT != null && outT != null) String.format("内外温差 %.1f°C", abs(inT - outT)) else "等待实车温度传感器回传"
        Text(diff, color = palette.modalTextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun FuelDynamicModel(snapshot: VehicleSnapshot, isKawaii: Boolean, primaryGlow: Color, wavePhase: Float, palette: CockpitPalette) {
    val pct = snapshot.fuelPercent.coerceIn(0f, 100f)
    val liquidColor = when {
        pct <= 15f -> Color(0xFFFF3B30)
        isKawaii -> primaryGlow
        else -> Color(0xFFFF9500)
    }
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Text("星越L 62L 油箱实时液位", color = palette.modalTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Box(modifier = Modifier.size(170.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize().clip(CircleShape)) {
                drawCircle(color = palette.bgCard)
                val fillTop = size.height * (1f - pct / 100f)
                val path = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(0f, fillTop)
                    var x = 0f
                    while (x <= size.width) {
                        val y = fillTop + sin((x / size.width) * 6.28f + wavePhase) * 6.dp.toPx()
                        lineTo(x, y)
                        x += 8f
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(path, color = liquidColor.copy(alpha = 0.42f))
                drawCircle(color = liquidColor, style = Stroke(width = 4.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${pct.toInt()}%", color = palette.modalTextPrimary, fontSize = 36.sp, fontWeight = FontWeight.Black)
                Text("${String.format("%.1f", snapshot.fuelLiters)} L", color = liquidColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text("表显剩余续航：${snapshot.rangeKm ?: "--"} km", color = palette.modalTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OilFuelDynamicModel(snapshot: VehicleSnapshot, primaryGlow: Color, secondaryGlow: Color, palette: CockpitPalette) {
    val oil = snapshot.oilLevelPct ?: 0
    val avg = snapshot.avgFuelL100
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("发动机机油 & 油耗状态", color = palette.modalTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier.size(116.dp).clip(CircleShape).background(Color(0x2228A745)).border(3.dp, Color(0xFF28A745), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (snapshot.oilLevelPct != null) "${oil}%" else "--", color = Color(0xFF28A745), fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Text("机油液位", color = palette.modalTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier.size(116.dp).clip(CircleShape).background(primaryGlow.copy(alpha = 0.14f)).border(3.dp, primaryGlow, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(avg?.let { String.format("%.1f", it) } ?: "--", color = primaryGlow, fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Text("综合油耗 L/100km", color = palette.modalTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text("2.0TD 建议每 10000km 或 12 个月更换全合成机油", color = palette.modalTextSecondary, fontSize = 10.5.sp)
    }
}

private data class TpmsWheelStyle(
    val color: Color,
    val glowColor: Color,
    val statusLabel: String,
    val fillFrac: Float
)

/**
 * 根据单轮真实胎压（bar）动态计算颜色色相、深浅浓度、外发光与填充深度：
 * - <1.90 bar：深红严重低压预警
 * - 1.90~2.19 bar：暖橙/琥珀偏低渐变（越低越深）
 * - 2.20~2.65 bar：健康翡翠绿渐变（2.2 浅薄荷绿 -> 2.4 标准翠绿 -> 2.65 饱满深绿）
 * - 2.66~2.89 bar：偏高靛紫提示
 * - >=2.90 bar：深玫红过压预警
 */
private fun resolveTpmsWheelStyle(bar: Float?, fallbackMuted: Color): TpmsWheelStyle {
    if (bar == null || bar <= 0f) {
        return TpmsWheelStyle(
            color = fallbackMuted,
            glowColor = fallbackMuted.copy(alpha = 0.14f),
            statusLabel = "待接入",
            fillFrac = 0.18f
        )
    }
    val fill = ((bar - 1.4f) / 1.8f).coerceIn(0.18f, 1.0f)
    return when {
        bar < 1.90f -> TpmsWheelStyle(
            color = Color(0xFFDC2626),
            glowColor = Color(0x55DC2626),
            statusLabel = "严重偏低",
            fillFrac = fill
        )
        bar < 2.20f -> {
            // 1.90 -> 深橙红 #EA580C，2.19 -> 暖琥珀 #F59E0B
            val t = ((bar - 1.90f) / 0.30f).coerceIn(0f, 1f)
            val col = Color(
                red = 0.92f + 0.04f * t,
                green = 0.35f + 0.27f * t,
                blue = 0.05f + 0.02f * t
            )
            TpmsWheelStyle(col, col.copy(alpha = 0.36f), "略偏低", fill)
        }
        bar <= 2.65f -> {
            // 2.20 浅翠绿 -> 2.40 标准绿 -> 2.65 深翡翠绿（胎压越高色泽越饱满深邃）
            val t = ((bar - 2.20f) / 0.45f).coerceIn(0f, 1f)
            val col = Color(
                red = 0.22f - 0.18f * t,
                green = 0.84f - 0.24f * t,
                blue = 0.58f - 0.18f * t
            )
            TpmsWheelStyle(col, col.copy(alpha = 0.26f + 0.14f * t), "正常", fill)
        }
        bar < 2.90f -> {
            val t = ((bar - 2.65f) / 0.25f).coerceIn(0f, 1f)
            val col = Color(
                red = 0.48f + 0.18f * t,
                green = 0.34f - 0.12f * t,
                blue = 0.96f - 0.10f * t
            )
            TpmsWheelStyle(col, col.copy(alpha = 0.38f), "略偏高", fill)
        }
        else -> TpmsWheelStyle(
            color = Color(0xFFE11D48),
            glowColor = Color(0x55E11D48),
            statusLabel = "过压预警",
            fillFrac = 1.0f
        )
    }
}

@Composable
private fun TpmsChassisModel(
    snapshot: VehicleSnapshot,
    simDriving: Boolean,
    isKawaii: Boolean,
    primaryGlow: Color,
    palette: CockpitPalette
) {
    // 优先读取实车四轮胎压；试驾模拟模式下展示微差健康胎压以直观呈现颜色深浅层次
    val flBar = snapshot.tpmsFlBar ?: if (simDriving) 2.32f else null
    val frBar = snapshot.tpmsFrBar ?: if (simDriving) 2.40f else null
    val rlBar = snapshot.tpmsRlBar ?: if (simDriving) 2.52f else null
    val rrBar = snapshot.tpmsRrBar ?: if (simDriving) 2.48f else null

    val muted = palette.modalTextSecondary
    val flStyle = resolveTpmsWheelStyle(flBar, muted)
    val frStyle = resolveTpmsWheelStyle(frBar, muted)
    val rlStyle = resolveTpmsWheelStyle(rlBar, muted)
    val rrStyle = resolveTpmsWheelStyle(rrBar, muted)
    val hasReal = snapshot.tpmsFlBar != null || snapshot.tpmsFrBar != null || snapshot.tpmsRlBar != null || snapshot.tpmsRrBar != null

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            when {
                hasReal -> "四轮胎压实时底盘建模（按胎压动态变色）"
                simDriving -> "四轮胎压底盘建模（模拟动态色深演示）"
                else -> "四轮胎压底盘建模（待实车 TPMS 接入）"
            },
            color = palette.modalTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TpmsWheelPill("左前 FL", flBar, flStyle, palette)
                TpmsWheelPill("左后 RL", rlBar, rlStyle, palette)
            }

            // 中央星越L SUV 俯视立体底盘建模 + 四轮独立胎压色深渲染（锁定固定宽度，绝不被左右卡片挤压）
            Canvas(modifier = Modifier.width(106.dp).height(176.dp)) {
                val cx = size.width / 2f
                val bodyLeft = 20.dp.toPx()
                val bodyW = size.width - 40.dp.toPx()
                val bodyTop = 8.dp.toPx()
                val bodyH = size.height - 16.dp.toPx()

                // 前后车桥 + 中央传动轴骨架
                val frontAxleY = bodyTop + 36.dp.toPx()
                val rearAxleY = bodyTop + bodyH - 36.dp.toPx()
                drawLine(
                    color = palette.modalTextSecondary.copy(alpha = 0.35f),
                    start = Offset(12.dp.toPx(), frontAxleY),
                    end = Offset(size.width - 12.dp.toPx(), frontAxleY),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = palette.modalTextSecondary.copy(alpha = 0.35f),
                    start = Offset(12.dp.toPx(), rearAxleY),
                    end = Offset(size.width - 12.dp.toPx(), rearAxleY),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = primaryGlow.copy(alpha = 0.35f),
                    start = Offset(cx, frontAxleY),
                    end = Offset(cx, rearAxleY),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // SUV 车身轮廓填充与高亮描边
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            primaryGlow.copy(alpha = if (isKawaii) 0.26f else 0.18f),
                            primaryGlow.copy(alpha = 0.08f),
                            primaryGlow.copy(alpha = if (isKawaii) 0.22f else 0.14f)
                        )
                    ),
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
                )
                drawRoundRect(
                    color = primaryGlow.copy(alpha = 0.85f),
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )

                // 前风挡玻璃 + 全景天窗 + 后风挡层次细节
                drawRoundRect(
                    color = primaryGlow.copy(alpha = 0.24f),
                    topLeft = Offset(bodyLeft + 8.dp.toPx(), bodyTop + 28.dp.toPx()),
                    size = Size(bodyW - 16.dp.toPx(), 26.dp.toPx()),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )
                drawRoundRect(
                    color = primaryGlow.copy(alpha = 0.15f),
                    topLeft = Offset(bodyLeft + 10.dp.toPx(), bodyTop + 62.dp.toPx()),
                    size = Size(bodyW - 20.dp.toPx(), 54.dp.toPx()),
                    cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                )
                drawRoundRect(
                    color = primaryGlow.copy(alpha = 0.22f),
                    topLeft = Offset(bodyLeft + 10.dp.toPx(), bodyTop + bodyH - 36.dp.toPx()),
                    size = Size(bodyW - 20.dp.toPx(), 18.dp.toPx()),
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                )

                // 四只独立立体轮胎（带外发光 + 内部按胎压高度/深浅填充 + 胎纹横线）
                val tireW = 16.dp.toPx()
                val tireH = 40.dp.toPx()
                val wheelSpecs = listOf(
                    Triple(Offset(2.dp.toPx(), frontAxleY - tireH / 2f), flStyle, true),
                    Triple(Offset(size.width - tireW - 2.dp.toPx(), frontAxleY - tireH / 2f), frStyle, false),
                    Triple(Offset(2.dp.toPx(), rearAxleY - tireH / 2f), rlStyle, true),
                    Triple(Offset(size.width - tireW - 2.dp.toPx(), rearAxleY - tireH / 2f), rrStyle, false)
                )
                wheelSpecs.forEach { (pt, st, _) ->
                    // 胎压外发光光晕
                    drawRoundRect(
                        color = st.glowColor,
                        topLeft = Offset(pt.x - 3.dp.toPx(), pt.y - 3.dp.toPx()),
                        size = Size(tireW + 6.dp.toPx(), tireH + 6.dp.toPx()),
                        cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                    )
                    // 轮胎暗色外壳
                    drawRoundRect(
                        color = Color(0xFF1E2430),
                        topLeft = pt,
                        size = Size(tireW, tireH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                    // 内部胎压色深液位（自下而上按胎压值填充）
                    val innerPad = 2.dp.toPx()
                    val innerH = (tireH - innerPad * 2f) * st.fillFrac
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(st.color.copy(alpha = 0.96f), st.color.copy(alpha = 0.68f))
                        ),
                        topLeft = Offset(pt.x + innerPad, pt.y + tireH - innerPad - innerH),
                        size = Size(tireW - innerPad * 2f, innerH),
                        cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                    )
                    // 轮胎外边框（高对比状态色）
                    drawRoundRect(
                        color = st.color,
                        topLeft = pt,
                        size = Size(tireW, tireH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                    // 三道精致胎纹横线
                    for (rib in 1..3) {
                        val ry = pt.y + tireH * (rib / 4f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.30f),
                            start = Offset(pt.x + 3.dp.toPx(), ry),
                            end = Offset(pt.x + tireW - 3.dp.toPx(), ry),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TpmsWheelPill("右前 FR", frBar, frStyle, palette)
                TpmsWheelPill("右后 RR", rrBar, rrStyle, palette)
            }
        }

        // 底部胎压色阶图例条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.bgCard)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Color(0xFFDC2626) to "<1.9 低压",
                Color(0xFFF59E0B) to "2.0~2.2 偏低",
                Color(0xFF10B981) to "2.2~2.6 正常",
                Color(0xFF8B5CF6) to ">2.6 偏高"
            ).forEach { (dotCol, txt) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotCol))
                    Text(txt, color = palette.modalTextSecondary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun TpmsWheelPill(name: String, bar: Float?, style: TpmsWheelStyle, palette: CockpitPalette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgCard)
            .border(1.2.dp, style.color.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(name, color = palette.modalTextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(style.color.copy(alpha = 0.18f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(style.statusLabel, color = style.color, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            text = bar?.let { String.format("%.2f bar", it) } ?: "--",
            color = style.color,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
        )
        // 迷你胎压色深进度条
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(style.color.copy(alpha = 0.16f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(style.fillFrac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(style.color)
            )
        }
    }
}

@Composable
private fun ColumnScope.TpmsRightDetailPanel(simDriving: Boolean, palette: CockpitPalette, primaryGlow: Color) {
    Text("星越L 四轮胎压状态与参考", color = palette.modalTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
    Text(
        if (simDriving) "当前处于试驾模拟模式，展示标准健康胎压参考值。" else "实车连上 ECARX 后，可在「系统设置 -> 统一车机接口探测」中抓取你车机的真实胎压传感器 ID 并自动接入。",
        color = palette.modalTextSecondary,
        fontSize = 11.sp
    )
    Column(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "冷胎标准胎压（日常通勤）" to "2.3 ~ 2.5 bar",
            "满载 / 高速长途建议" to "2.5 ~ 2.6 bar",
            "低压预警阈值" to "低于 2.0 bar",
            "高温 / 过压预警阈值" to "高于 2.9 bar"
        ).forEach { (k, v) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bgCard)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(k, color = palette.modalTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                Text(v, color = primaryGlow, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun ColumnScope.LiveMetricCurvePanel(
    kind: MonitorDetailKind,
    snapshot: VehicleSnapshot,
    samples: List<TelemetrySample>,
    primaryGlow: Color,
    secondaryGlow: Color,
    palette: CockpitPalette
) {
    val visible = samples.takeLast(60)
    val values: List<Float> = visible.map { s ->
        when (kind) {
            MonitorDetailKind.SPEED -> s.speedKmh
            MonitorDetailKind.RPM -> s.rpm
            MonitorDetailKind.PEDALS -> s.throttlePercent
            MonitorDetailKind.STEERING -> s.steeringDeg
            MonitorDetailKind.TEMP -> s.cabinTempC
            MonitorDetailKind.FUEL -> snapshot.fuelPercent
            MonitorDetailKind.OIL_FUEL -> s.coolantC
            MonitorDetailKind.TPMS -> 2.4f
        }
    }
    val secondaryValues: List<Float>? = when (kind) {
        MonitorDetailKind.PEDALS -> visible.map { it.brakePercent }
        MonitorDetailKind.TEMP -> visible.map { it.outdoorTempC }
        else -> null
    }
    val unit = when (kind) {
        MonitorDetailKind.SPEED -> "km/h"
        MonitorDetailKind.RPM -> "RPM"
        MonitorDetailKind.PEDALS -> "%"
        MonitorDetailKind.STEERING -> "°"
        MonitorDetailKind.TEMP -> "°C"
        MonitorDetailKind.FUEL -> "%"
        MonitorDetailKind.OIL_FUEL -> "L/100km"
        MonitorDetailKind.TPMS -> "bar"
    }

    val cur = values.lastOrNull() ?: 0f
    val maxV = values.maxOrNull() ?: 0f
    val minV = values.minOrNull() ?: 0f
    val avgV = if (values.isNotEmpty()) values.average().toFloat() else 0f

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("实时数据曲线（近 ${visible.size} 秒）", color = palette.modalTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
        if (secondaryValues != null) {
            Text(
                if (kind == MonitorDetailKind.PEDALS) "主线=油门 · 红线=刹车" else "主线=车内 · 辅线=车外",
                color = palette.modalTextSecondary,
                fontSize = 10.sp
            )
        }
    }

    // 3 格统计卡：当前 / 峰值 / 均值
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CurveStatPill("当前", "${String.format("%.1f", cur)} $unit", primaryGlow, palette, Modifier.weight(1f))
        CurveStatPill("峰值", "${String.format("%.1f", maxV)} $unit", secondaryGlow, palette, Modifier.weight(1f))
        CurveStatPill("均值", "${String.format("%.1f", avgV)} $unit", palette.modalTextPrimary, palette, Modifier.weight(1f))
    }

    // 曲线画布
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (values.size < 2) {
            Text("正在采集实时曲线（开启「试驾模拟」或上车行驶后立即绘制）", color = palette.modalTextSecondary, fontSize = 11.5.sp)
        } else {
            val allNums = if (secondaryValues != null) values + secondaryValues else values
            val lo = (allNums.minOrNull() ?: 0f)
            val hi = (allNums.maxOrNull() ?: 1f)
            val span = (hi - lo).coerceAtLeast(1f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // 3 条参考网格线
                listOf(0.15f, 0.5f, 0.85f).forEach { frac ->
                    drawLine(
                        color = palette.border,
                        start = Offset(0f, h * frac),
                        end = Offset(w, h * frac),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                fun drawSeries(series: List<Float>, lineColor: Color, fillArea: Boolean) {
                    val path = Path()
                    val fillPath = Path()
                    series.forEachIndexed { idx, v ->
                        val x = if (series.size == 1) w else (idx.toFloat() / (series.size - 1)) * w
                        val y = h - ((v - lo) / span) * (h * 0.82f) - h * 0.09f
                        if (idx == 0) {
                            path.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            path.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        if (idx == series.lastIndex) {
                            fillPath.lineTo(x, h)
                            fillPath.close()
                            drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = Offset(x, y))
                        }
                    }
                    if (fillArea) {
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent))
                        )
                    }
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                drawSeries(values, primaryGlow, fillArea = true)
                if (secondaryValues != null) {
                    val secCol = if (kind == MonitorDetailKind.PEDALS) Color(0xFFFF3B30) else secondaryGlow
                    drawSeries(secondaryValues, secCol, fillArea = false)
                }
            }
        }
    }
    Text("范围：最低 ${String.format("%.1f", minV)} $unit · 最高 ${String.format("%.1f", maxV)} $unit", color = palette.modalTextSecondary, fontSize = 10.sp)
}

@Composable
private fun CurveStatPill(label: String, value: String, color: Color, palette: CockpitPalette, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(11.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(label, color = palette.modalTextSecondary, fontSize = 9.5.sp)
        Text(value, color = color, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}
