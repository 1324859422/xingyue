package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.telemetry.TelemetrySample
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MonitorDetailKind(val title: String, val subtitle: String) {
    SPEED("实时车速 · 加速动态仪", "实时速度趋势与高精度曲线"),
    RPM("发动机转速 · 红线换挡仪", "实时转速波动与高精度曲线"),
    PEDALS("油门 & 刹车踏板监测", "双踏板实时踩踏深度与曲线"),
    STEERING("方向盘转角 · 前轮转向", "实时方向盘舵角与变化曲线"),
    TEMP("车内 / 车外温度监测", "座舱与环境实时温差曲线"),
    FUEL("剩余油量 & 续航监测", "油箱实时液位与表显续航"),
    OIL_FUEL("机油液位 & 综合油耗", "机油健康度与油耗趋势"),
    TPMS("四轮胎压监测 (TPMS)", "星越L四轮实时胎压与安全参考")
}

private data class CurveSeries(
    val label: String,
    val unit: String,
    val color: Color,
    val values: List<Float>,
    val fixedMin: Float? = null,
    val fixedMax: Float? = null
)

/**
 * V15.84 胶囊悬浮详情弹窗（替代旧版独立「数据曲线」页）：
 * 平滑三次贝塞尔曲线 + 渐变填充 + 触控十字准星读数 + 实时/1天/3天/7天胶囊切换 + 低/均/高统计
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
    val cfg = LocalConfiguration.current
    val isCompact = LocalCompactLayout.current || cfg.screenHeightDp > cfg.screenWidthDp || cfg.screenWidthDp < 560

    val accent = when (uiStyle) {
        CockpitUiStyle.KAWAII_CREAM -> Color(0xFFFF6BA9)
        CockpitUiStyle.DARK_KNIGHT, CockpitUiStyle.SUNSET_ROSE -> Color(0xFFFF453A)
        else -> palette.accent
    }
    var rangeIdx by remember { mutableIntStateOf(0) } // 0=实时, 1=近1天, 2=近3天, 3=近7天
    val rangeLabels = remember { listOf("实时", "近1天", "近3天", "近7天") }
    var linkPowertrain by remember { mutableStateOf(false) }

    val nowMs = System.currentTimeMillis()
    val filteredSamples = remember(samples, rangeIdx) {
        val windowMs = when (rangeIdx) {
            1 -> 24L * 3600_000L
            2 -> 3L * 24L * 3600_000L
            3 -> 7L * 24L * 3600_000L
            else -> 12L * 60_000L
        }
        val cut = nowMs - windowMs
        val hit = samples.filter { it.ts >= cut }
        when {
            hit.size >= 2 -> hit.takeLast(160)
            samples.size >= 2 -> samples.takeLast(160)
            else -> samples
        }
    }

    val timestamps = remember(filteredSamples) { filteredSamples.map { it.ts } }
    val primarySeries = remember(kind, filteredSamples, snapshot, linkPowertrain, accent) {
        when (kind) {
            MonitorDetailKind.SPEED -> if (linkPowertrain) listOf(
                CurveSeries("车速", "km/h", Color(0xFF3B82F6), filteredSamples.map { it.speedKmh }, 0f, null),
                CurveSeries("转速", "RPM", Color(0xFF8B5CF6), filteredSamples.map { it.rpm / 20f }, 0f, null),
                CurveSeries("油门", "%", Color(0xFF10B981), filteredSamples.map { it.throttlePercent }, 0f, 100f)
            ) else listOf(
                CurveSeries("实时车速", "km/h", Color(0xFF3B82F6), filteredSamples.map { it.speedKmh }, 0f, null)
            )
            MonitorDetailKind.RPM -> if (linkPowertrain) listOf(
                CurveSeries("转速", "RPM", Color(0xFF8B5CF6), filteredSamples.map { it.rpm }, 0f, null),
                CurveSeries("车速×30", "km/h", Color(0xFF3B82F6), filteredSamples.map { it.speedKmh * 30f }, 0f, null)
            ) else listOf(
                CurveSeries("发动机转速", "RPM", Color(0xFF8B5CF6), filteredSamples.map { it.rpm }, 0f, 6500f)
            )
            MonitorDetailKind.PEDALS -> listOf(
                CurveSeries("油门开合", "%", Color(0xFF10B981), filteredSamples.map { it.throttlePercent }, 0f, 100f),
                CurveSeries("刹车深度", "%", Color(0xFFEF4444), filteredSamples.map { it.brakePercent }, 0f, 100f)
            )
            MonitorDetailKind.STEERING -> listOf(
                CurveSeries("方向盘转角", "°", Color(0xFF06B6D4), filteredSamples.map { it.steeringDeg }, -540f, 540f)
            )
            MonitorDetailKind.TEMP -> listOf(
                CurveSeries("车内温度", "°C", Color(0xFFF59E0B), filteredSamples.map { it.cabinTempC }),
                CurveSeries("车外温度", "°C", Color(0xFF38BDF8), filteredSamples.map { it.outdoorTempC })
            )
            MonitorDetailKind.FUEL -> listOf(
                CurveSeries("电瓶电压参考", "V", Color(0xFFF59E0B), filteredSamples.map { it.voltageV }, 10f, 15.5f)
            )
            MonitorDetailKind.OIL_FUEL -> listOf(
                CurveSeries("冷却液温度", "°C", Color(0xFF10B981), filteredSamples.map { it.coolantC }, 0f, 120f)
            )
            MonitorDetailKind.TPMS -> emptyList()
        }
    }

    val heroValue = when (kind) {
        MonitorDetailKind.SPEED -> "${snapshot.speedKmh ?: 0}"
        MonitorDetailKind.RPM -> "${snapshot.rpm ?: 0}"
        MonitorDetailKind.PEDALS -> "${snapshot.accelPercent?.takeIf { it.isFinite() }?.toInt() ?: 0} / ${snapshot.brakePercent?.takeIf { it.isFinite() }?.toInt() ?: 0}"
        MonitorDetailKind.STEERING -> "${(snapshot.steeringAngleRaw?.takeIf { it.isFinite() } ?: 0f).roundToInt()}"
        MonitorDetailKind.TEMP -> "${snapshot.indoorTempC?.let { String.format(Locale.US, "%.1f", it) } ?: "--"}° / ${snapshot.ambientTempC?.let { String.format(Locale.US, "%.1f", it) } ?: "--"}°"
        MonitorDetailKind.FUEL -> "${snapshot.fuelPercent.takeIf { it.isFinite() }?.toInt() ?: 0}%"
        MonitorDetailKind.OIL_FUEL -> snapshot.oilLevelPct?.let { "$it%" } ?: "--"
        MonitorDetailKind.TPMS -> if (snapshot.tpmsIsLive) "实时监测中" else "待采集"
    }
    val heroUnit = when (kind) {
        MonitorDetailKind.SPEED -> "km/h"
        MonitorDetailKind.RPM -> "RPM"
        MonitorDetailKind.PEDALS -> "油门 / 刹车 %"
        MonitorDetailKind.STEERING -> "°"
        MonitorDetailKind.TEMP -> "内 / 外"
        MonitorDetailKind.FUEL -> "约 ${String.format(Locale.US, "%.1f", snapshot.fuelLiters)} L"
        MonitorDetailKind.OIL_FUEL -> "机油液位"
        MonitorDetailKind.TPMS -> "Bar"
    }

    val mainSeriesValues = primarySeries.firstOrNull()?.values.orEmpty()
    val statMin = mainSeriesValues.minOrNull()
    val statAvg = if (mainSeriesValues.isNotEmpty()) mainSeriesValues.average().toFloat() else null
    val statMax = mainSeriesValues.maxOrNull()

    // 浮层背景 + 胶囊卡片
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.94f else 0.72f)
                .widthIn(max = 780.dp)
                .clip(RoundedCornerShape(28.dp))
                .clickable(enabled = false) {}
                .background(palette.bgPanel)
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.65f), palette.border, accent.copy(alpha = 0.25f))
                    ),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部胶囊把手 + 标题 + 关闭胶囊
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.textSecondary.copy(alpha = 0.35f))
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            kind.title,
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        if (simDriving) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFFF59E0B).copy(alpha = 0.2f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("模拟", color = Color(0xFFF59E0B), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(kind.subtitle, color = palette.textSecondary, fontSize = 10.5.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.bgCard)
                        .border(1.dp, palette.border, RoundedCornerShape(50))
                        .clickable { onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("关闭", color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }

            // 核心当前值大胶囊
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.bgCard)
                    .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        heroValue,
                        color = accent,
                        fontSize = if (isCompact) 30.sp else 34.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        heroUnit,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                if (kind == MonitorDetailKind.SPEED || kind == MonitorDetailKind.RPM) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (linkPowertrain) accent else palette.bgPanel)
                            .border(1.dp, if (linkPowertrain) accent else palette.border, RoundedCornerShape(50))
                            .clickable { linkPowertrain = !linkPowertrain }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            if (linkPowertrain) "✓ 动力联动中" else "⚡ 动力联动",
                            color = if (linkPowertrain) Color.White else palette.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "${filteredSamples.size} 采样点",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (kind == MonitorDetailKind.TPMS) {
                TpmsCapsuleGrid(snapshot, palette, accent)
            } else {
                // 胶囊时间范围切换
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rangeLabels.forEachIndexed { idx, label ->
                        val sel = rangeIdx == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) accent else palette.bgCard)
                                .border(1.dp, if (sel) accent else palette.border, RoundedCornerShape(50))
                                .clickable { rangeIdx = idx }
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Text(
                                label,
                                color = if (sel) Color.White else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    primarySeries.forEach { s ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(s.color.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(s.color))
                            Text(s.label, color = s.color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }

                // 高精度交互式平滑贝塞尔曲线
                PrecisionCapsuleCurveChart(
                    series = primarySeries,
                    timestamps = timestamps,
                    palette = palette,
                    chartHeight = if (isCompact) 210 else 235
                )

                // 低 / 均 / 高 胶囊统计
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CapsuleStatPill("最低", statMin?.let { formatStatVal(it) } ?: "--", primarySeries.firstOrNull()?.unit.orEmpty(), palette, Modifier.weight(1f))
                    CapsuleStatPill("平均", statAvg?.let { formatStatVal(it) } ?: "--", primarySeries.firstOrNull()?.unit.orEmpty(), palette, Modifier.weight(1f))
                    CapsuleStatPill("最高", statMax?.let { formatStatVal(it) } ?: "--", primarySeries.firstOrNull()?.unit.orEmpty(), palette, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CapsuleStatPill(
    label: String,
    value: String,
    unit: String,
    palette: CockpitPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = palette.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            if (unit.isNotBlank()) {
                Text(unit, color = palette.textSecondary, fontSize = 9.5.sp, modifier = Modifier.padding(bottom = 1.dp))
            }
        }
    }
}

@Composable
private fun PrecisionCapsuleCurveChart(
    series: List<CurveSeries>,
    timestamps: List<Long>,
    palette: CockpitPalette,
    chartHeight: Int = 220
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.CHINA) }
    var scrubIndex by remember(series, timestamps) { mutableStateOf<Int?>(null) }
    val inf = rememberInfiniteTransition(label = "curve_live_dot")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    val allValues = series.flatMap { it.values }
    val hasData = allValues.size >= 2
    val rawMin = series.mapNotNull { it.fixedMin }.minOrNull() ?: allValues.minOrNull() ?: 0f
    val rawMax = series.mapNotNull { it.fixedMax }.maxOrNull() ?: allValues.maxOrNull() ?: 100f
    val span = (rawMax - rawMin).let { if (it < 1f) 10f else it }
    val minVal = rawMin
    val maxVal = rawMin + span

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.bgCard)
            .border(1.dp, palette.border, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 触控准星悬浮读数胶囊
        val activeIdx = scrubIndex?.coerceIn(0, (timestamps.size - 1).coerceAtLeast(0))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activeIdx != null && hasData) {
                val tsText = timestamps.getOrNull(activeIdx)?.let { timeFmt.format(Date(it)) } ?: ""
                val firstSeries = series.firstOrNull()
                val valText = firstSeries?.values?.getOrNull(activeIdx)?.let { "${formatStatVal(it)} ${firstSeries.unit}" } ?: ""
                Text("⏱ $tsText · $valText", color = firstSeries?.color ?: palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    if (hasData) "左右滑动曲线可精准查看任意时刻数值" else "等待更多采样数据...",
                    color = palette.textSecondary,
                    fontSize = 10.sp
                )
            }
            Text(
                formatStatVal(maxVal),
                color = palette.textSecondary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight.dp)
                .pointerInput(series, timestamps) {
                    detectTapGestures { offset ->
                        val count = series.firstOrNull()?.values?.size ?: 0
                        if (count >= 2 && size.width > 0) {
                            scrubIndex = ((offset.x / size.width) * (count - 1)).roundToInt().coerceIn(0, count - 1)
                        }
                    }
                }
                .pointerInput(series, timestamps) {
                    detectHorizontalDragGestures(
                        onDragEnd = { scrubIndex = null },
                        onDragCancel = { scrubIndex = null }
                    ) { change, _ ->
                        val count = series.firstOrNull()?.values?.size ?: 0
                        if (count >= 2 && size.width > 0) {
                            scrubIndex = ((change.position.x / size.width) * (count - 1)).roundToInt().coerceIn(0, count - 1)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val padTop = 10.dp.toPx()
                val padBottom = 10.dp.toPx()
                val usableH = (h - padTop - padBottom).coerceAtLeast(10f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                // 水平虚线网格
                for (i in 0..4) {
                    val y = padTop + usableH * (i / 4f)
                    drawLine(
                        color = palette.border.copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dash
                    )
                }

                series.forEach { s ->
                    val vals = s.values
                    if (vals.size < 2) return@forEach
                    val pts = vals.mapIndexed { idx, v ->
                        val x = (idx.toFloat() / (vals.size - 1).coerceAtLeast(1)) * w
                        val norm = ((v - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
                        val y = padTop + usableH * (1f - norm)
                        Offset(x, y)
                    }

                    // 平滑三次贝塞尔路径
                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until pts.size - 1) {
                            val p0 = pts[i]
                            val p1 = pts[i + 1]
                            val midX = (p0.x + p1.x) * 0.5f
                            cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                        }
                    }

                    // 渐变填充
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, h)
                        lineTo(pts.first().x, h)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(s.color.copy(alpha = 0.30f), s.color.copy(alpha = 0.01f)),
                            startY = padTop,
                            endY = h
                        )
                    )

                    // 主曲线（柔光底线 + 锐利主线）
                    drawPath(
                        path = linePath,
                        color = s.color.copy(alpha = 0.25f),
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = linePath,
                        color = s.color,
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // 末端呼吸发光点
                    val last = pts.last()
                    drawCircle(
                        color = s.color.copy(alpha = (1f - pulse) * 0.45f),
                        radius = (6f + pulse * 14f).dp.toPx(),
                        center = last
                    )
                    drawCircle(color = Color.White, radius = 4.5.dp.toPx(), center = last)
                    drawCircle(color = s.color, radius = 3.dp.toPx(), center = last)

                    // 触控十字准星
                    if (activeIdx != null && activeIdx in pts.indices) {
                        val sp = pts[activeIdx]
                        drawLine(
                            color = palette.textSecondary.copy(alpha = 0.6f),
                            start = Offset(sp.x, padTop),
                            end = Offset(sp.x, h - padBottom),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash
                        )
                        drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = sp)
                        drawCircle(color = s.color, radius = 3.8.dp.toPx(), center = sp)
                    }
                }
            }
        }

        // 底部时间跨度
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(timestamps.firstOrNull()?.let { timeFmt.format(Date(it)) } ?: "--:--", color = palette.textSecondary, fontSize = 9.5.sp)
            Text(formatStatVal(minVal), color = palette.textSecondary, fontSize = 9.5.sp)
            Text(timestamps.lastOrNull()?.let { timeFmt.format(Date(it)) } ?: "--:--", color = palette.textSecondary, fontSize = 9.5.sp)
        }
    }
}

@Composable
private fun TpmsCapsuleGrid(
    snapshot: VehicleSnapshot,
    palette: CockpitPalette,
    accent: Color
) {
    val tires = listOf(
        Triple("左前 FL", snapshot.tpmsFlBar, snapshot.tpmsFlTempC),
        Triple("右前 FR", snapshot.tpmsFrBar, snapshot.tpmsFrTempC),
        Triple("左后 RL", snapshot.tpmsRlBar, snapshot.tpmsRlTempC),
        Triple("右后 RR", snapshot.tpmsRrBar, snapshot.tpmsRrTempC)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tires.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, bar, temp) ->
                    val ok = bar == null || bar in 2.1f..2.8f
                    val col = if (ok) accent else Color(0xFFEF4444)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(palette.bgCard)
                            .border(1.dp, col.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(label, color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(
                            bar?.let { String.format(Locale.US, "%.2f Bar", it) } ?: "-- Bar",
                            color = col,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(temp?.let { "$it °C" } ?: "胎温待采集", color = palette.textSecondary, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

private fun formatStatVal(v: Float): String = when {
    abs(v) >= 100f -> String.format(Locale.US, "%.0f", v)
    abs(v) >= 10f -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.2f", v)
}
