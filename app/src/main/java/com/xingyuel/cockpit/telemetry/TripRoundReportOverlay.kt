package com.xingyuel.cockpit.telemetry

import com.xingyuel.cockpit.ui.noRippleClickable

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class TripRoundReport(
    val startMs: Long,
    val endMs: Long,
    val durationSec: Long,
    val distanceKm: Float,
    val maxSpeedKmh: Int,
    val avgSpeedKmh: Int,
    val maxRpm: Int,
    val avgFuelL100: Float?,
    val maxThrottlePct: Int,
    val maxBrakePct: Int,
    val hardAccelCount: Int,
    val hardBrakeCount: Int,
    val roundSamples: List<TelemetrySample>,
    val triggerLabel: String = "发动机已熄火 · 本回合行程结束",
    // V13.4 深度驾驶与车况统计
    val totalSampleCount: Int = roundSamples.size,
    val driveScore: Int = 95,
    val avgRpm: Int = 0,
    val avgThrottlePct: Int = 0,
    val brakeEventCount: Int = 0,
    val idlePct: Int = 0,
    val cityPct: Int = 0,
    val highSpeedPct: Int = 0,
    val estFuelUsedL: Float? = null,
    val cabinTempRange: String = "--",
    val outdoorTempRange: String = "--",
    val oilLevelPct: Int? = null,
    val maxSteeringDeg: Int = 0
)

private fun downsampleReportSamples(list: List<TelemetrySample>, maxPoints: Int = 120): List<TelemetrySample> {
    if (list.size <= maxPoints || maxPoints < 2) return list
    val out = ArrayList<TelemetrySample>(maxPoints)
    val step = (list.size - 1).toDouble() / (maxPoints - 1).toDouble()
    for (i in 0 until maxPoints) {
        val idx = (i * step).toInt().coerceIn(0, list.lastIndex)
        out.add(list[idx])
    }
    return out
}

fun buildTripRoundReport(
    startMs: Long,
    endMs: Long,
    startOdoKm: Int?,
    endOdoKm: Int?,
    samples: List<TelemetrySample>,
    avgFuelL100: Float?,
    hardAccelCount: Int,
    hardBrakeCount: Int,
    triggerLabel: String = "发动机已熄火 · 本回合行程结束"
): TripRoundReport {
    val durSec = ((endMs - startMs) / 1000L).coerceAtLeast(1L)
    val odoDist = if (startOdoKm != null && endOdoKm != null && endOdoKm > startOdoKm) {
        (endOdoKm - startOdoKm).toFloat()
    } else null

    val integratedKm = if (samples.size >= 2) {
        var acc = 0.0
        for (i in 1 until samples.size) {
            val dtSec = ((samples[i].ts - samples[i - 1].ts) / 1000.0).coerceIn(0.5, 15.0)
            val avgV = (samples[i].speedKmh + samples[i - 1].speedKmh) * 0.5
            acc += (avgV / 3600.0) * dtSec
        }
        acc.toFloat()
    } else {
        samples.sumOf { (it.speedKmh / 3600.0) }.toFloat()
    }
    val distKm = odoDist ?: integratedKm
    val maxSpd = samples.maxOfOrNull { it.speedKmh.toInt() } ?: 0
    val moving = samples.filter { it.speedKmh >= 2f }
    val avgSpd = if (moving.isNotEmpty()) (moving.sumOf { it.speedKmh.toDouble() } / moving.size).toInt() else 0
    val maxRpm = samples.maxOfOrNull { it.rpm.toInt() } ?: 0
    val runningRpm = samples.filter { it.rpm >= 300f }
    val avgRpm = if (runningRpm.isNotEmpty()) (runningRpm.sumOf { it.rpm.toDouble() } / runningRpm.size).toInt() else 0
    val maxThrottle = samples.maxOfOrNull { it.throttlePercent.toInt() } ?: 0
    val avgThrottle = if (samples.isNotEmpty()) (samples.sumOf { it.throttlePercent.toDouble() } / samples.size).toInt() else 0
    val maxBrake = samples.maxOfOrNull { it.brakePercent.toInt() } ?: 0

    // 统计有效踩刹车次数（上升沿计数，避免连续采样重复计次）
    var brakeEvents = 0
    var inBrake = false
    for (s in samples) {
        if (s.brakePercent >= 8f) {
            if (!inBrake) {
                brakeEvents++
                inBrake = true
            }
        } else {
            inBrake = false
        }
    }

    // 速度区间分布（拥堵/怠速 <15, 城市 15~60, 畅通/高速 >60）
    val totalN = samples.size.coerceAtLeast(1)
    val idleN = samples.count { it.speedKmh < 15f }
    val cityN = samples.count { it.speedKmh >= 15f && it.speedKmh <= 60f }
    val idlePct = ((idleN * 100f) / totalN).toInt().coerceIn(0, 100)
    val cityPct = ((cityN * 100f) / totalN).toInt().coerceIn(0, 100 - idlePct)
    val highPct = (100 - idlePct - cityPct).coerceIn(0, 100)

    // 温度范围、机油液位、方向盘最大转角
    val cabTemps = samples.map { it.cabinTempC }.filter { it > -30f && it < 80f && it != 0f }
    val cabinRange = if (cabTemps.isNotEmpty()) {
        val lo = cabTemps.minOrNull() ?: 0f
        val hi = cabTemps.maxOrNull() ?: 0f
        if (abs(hi - lo) < 0.3f) String.format("%.1f°C", hi) else String.format("%.1f~%.1f°C", lo, hi)
    } else "--"

    val outTemps = samples.map { it.outdoorTempC }.filter { it > -40f && it < 70f && it != 0f }
    val outRange = if (outTemps.isNotEmpty()) {
        val lo = outTemps.minOrNull() ?: 0f
        val hi = outTemps.maxOrNull() ?: 0f
        if (abs(hi - lo) < 0.3f) String.format("%.1f°C", hi) else String.format("%.1f~%.1f°C", lo, hi)
    } else "--"

    val oilVal = samples.map { it.voltageV.toInt() }.lastOrNull { it in 1..100 }
    val maxSteer = samples.maxOfOrNull { abs(it.steeringDeg).toInt() } ?: 0

    val estFuelL = if (avgFuelL100 != null && avgFuelL100 > 0.5f && distKm > 0.05f) {
        (avgFuelL100 * distKm / 100f)
    } else null

    // 综合驾驶评分（满分 100）
    val score = (100 - hardAccelCount * 4 - hardBrakeCount * 5 - (if (idlePct > 55) 6 else 0))
        .coerceIn(55, 100)

    return TripRoundReport(
        startMs = startMs,
        endMs = endMs,
        durationSec = durSec,
        distanceKm = distKm,
        maxSpeedKmh = maxSpd,
        avgSpeedKmh = avgSpd,
        maxRpm = maxRpm,
        avgFuelL100 = avgFuelL100,
        maxThrottlePct = maxThrottle,
        maxBrakePct = maxBrake,
        hardAccelCount = hardAccelCount,
        hardBrakeCount = hardBrakeCount,
        roundSamples = downsampleReportSamples(samples, 120),
        triggerLabel = triggerLabel,
        totalSampleCount = samples.size,
        driveScore = score,
        avgRpm = avgRpm,
        avgThrottlePct = avgThrottle,
        brakeEventCount = brakeEvents,
        idlePct = idlePct,
        cityPct = cityPct,
        highSpeedPct = highPct,
        estFuelUsedL = estFuelL,
        cabinTempRange = cabinRange,
        outdoorTempRange = outRange,
        oilLevelPct = oilVal,
        maxSteeringDeg = maxSteer
    )
}

@Composable
fun TripRoundReportOverlay(
    report: TripRoundReport,
    modalBg: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onDismiss: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val durMin = report.durationSec / 60L
    val durRemSec = report.durationSec % 60L
    val durText = if (durMin > 0L) "${durMin}分${durRemSec}秒" else "${durRemSec}秒"
    val styleBadge = when {
        report.driveScore >= 94 -> "${report.driveScore}分 · 黄金右脚"
        report.driveScore >= 85 -> "${report.driveScore}分 · 顺畅舒适"
        else -> "${report.driveScore}分 · 激情驾驭"
    }
    val scoreColor = when {
        report.driveScore >= 94 -> Color(0xFF28A745)
        report.driveScore >= 85 -> Color(0xFF007AFF)
        else -> Color(0xFFFF9500)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.88f)
                .widthIn(max = 880.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(modalBg)
                .border(1.5.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 顶栏（固定不滚）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("行程深度总结报告", color = textPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(scoreColor.copy(alpha = 0.16f))
                                .border(1.dp, scoreColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(styleBadge, color = scoreColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "${report.triggerLabel} · ${dateFmt.format(Date(report.startMs))} ~ ${timeFmt.format(Date(report.endMs))}",
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .noRippleClickable { onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("我知道了", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 内容区可滚动，小屏也绝不裁切
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 核心 4 项 KPI（带副指标）
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripKpiBox(
                        label = "本趟驾驶时长",
                        value = durText,
                        sub = "低速/怠速占 ${report.idlePct}%",
                        color = Color(0xFF007AFF),
                        bgCard = bgCard,
                        border = border,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TripKpiBox(
                        label = "行驶里程",
                        value = String.format("%.1f km", report.distanceKm),
                        sub = "采集 ${report.totalSampleCount} 条数据",
                        color = Color(0xFF34C759),
                        bgCard = bgCard,
                        border = border,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TripKpiBox(
                        label = "最高 / 均速",
                        value = "${report.maxSpeedKmh} / ${report.avgSpeedKmh} km/h",
                        sub = "高速巡航占 ${report.highSpeedPct}%",
                        color = Color(0xFFAF52DE),
                        bgCard = bgCard,
                        border = border,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TripKpiBox(
                        label = "油耗与估算耗油",
                        value = report.avgFuelL100?.let { String.format("%.1f L/百公里", it) } ?: "--",
                        sub = report.estFuelUsedL?.let { String.format("本趟约耗油 %.2f L", it) } ?: "待累计里程估算",
                        color = Color(0xFFFF9500),
                        bgCard = bgCard,
                        border = border,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // 车速区间分布条（直观三色横向进度条）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("速度区间分布", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("拥堵/怠速 ${report.idlePct}%", color = Color(0xFFFF9500), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            Text("城市巡航 ${report.cityPct}%", color = Color(0xFF007AFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            Text("畅通/高速 ${report.highSpeedPct}%", color = Color(0xFF34C759), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(border.copy(alpha = 0.35f)),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (report.idlePct > 0) {
                            Box(modifier = Modifier.weight(report.idlePct.toFloat()).fillMaxHeight().background(Color(0xFFFF9500)))
                        }
                        if (report.cityPct > 0) {
                            Box(modifier = Modifier.weight(report.cityPct.toFloat()).fillMaxHeight().background(Color(0xFF007AFF)))
                        }
                        if (report.highSpeedPct > 0) {
                            Box(modifier = Modifier.weight(report.highSpeedPct.toFloat()).fillMaxHeight().background(Color(0xFF34C759)))
                        }
                    }
                }

                // 深度指标第一排：动力与操控
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripDetailChip("最高 / 均转速", "${report.maxRpm} / ${report.avgRpm}", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("最大 / 均油门", "${report.maxThrottlePct}% / ${report.avgThrottlePct}%", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("最大刹车 / 制动", "${report.maxBrakePct}% / ${report.brakeEventCount}次", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("急加速 / 急刹", "${report.hardAccelCount} / ${report.hardBrakeCount} 次", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                }

                // 深度指标第二排：环境与车况
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripDetailChip("车内温度", report.cabinTempRange, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("车外温度", report.outdoorTempRange, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("机油液位", report.oilLevelPct?.let { "${it}%" } ?: "--", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    TripDetailChip("方向盘最大转角", "${report.maxSteeringDeg}°", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                }

                // 全程三线叠加趋势图（车速 + 转速 + 油门）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("全程驾驶趋势曲线（完整回放）", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            LegendDot("车速", Color(0xFF007AFF))
                            LegendDot("转速", Color(0xFFAF52DE))
                            LegendDot("油门", Color(0xFFFF6B35))
                        }
                    }

                    if (report.roundSamples.size < 2) {
                        Box(modifier = Modifier.fillMaxWidth().height(92.dp), contentAlignment = Alignment.Center) {
                            Text("本回合行驶时间较短，暂无足够曲线点", color = textSecondary, fontSize = 11.sp)
                        }
                    } else {
                        val ptsData = report.roundSamples
                        val maxSpdF = maxOf(60f, (ptsData.maxOfOrNull { it.speedKmh } ?: 0f) * 1.15f)
                        val maxRpmF = maxOf(3000f, (ptsData.maxOfOrNull { it.rpm } ?: 0f) * 1.15f)
                        Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
                            val w = size.width
                            val h = size.height
                            if (w <= 4f || h <= 4f) return@Canvas
                            val padV = 8f
                            val plotH = (h - padV * 2).coerceAtLeast(8f)
                            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            for (i in 0..2) {
                                val y = padV + plotH * (i / 2f)
                                drawLine(border.copy(alpha = 0.5f), Offset(0f, y), Offset(w, y), 1f, pathEffect = dash)
                            }
                            val stepX = w / (ptsData.size - 1).coerceAtLeast(1)

                            // 车速曲线 + 渐变填充
                            val spdPts = ptsData.mapIndexed { idx, s ->
                                val norm = (s.speedKmh / maxSpdF).coerceIn(0f, 1f)
                                Offset(idx * stepX, padV + plotH * (1f - norm))
                            }
                            val spdPath = Path().apply {
                                moveTo(spdPts.first().x, spdPts.first().y)
                                for (i in 1 until spdPts.size) lineTo(spdPts[i].x, spdPts[i].y)
                            }
                            val spdFill = Path().apply {
                                addPath(spdPath)
                                lineTo(spdPts.last().x, padV + plotH)
                                lineTo(spdPts.first().x, padV + plotH)
                                close()
                            }
                            drawPath(
                                path = spdFill,
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color(0xFF007AFF).copy(alpha = 0.24f), Color.Transparent),
                                    startY = padV,
                                    endY = padV + plotH
                                )
                            )
                            drawPath(spdPath, Color(0xFF007AFF), style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

                            // 转速曲线
                            val rpmPts = ptsData.mapIndexed { idx, s ->
                                val norm = (s.rpm / maxRpmF).coerceIn(0f, 1f)
                                Offset(idx * stepX, padV + plotH * (1f - norm))
                            }
                            val rpmPath = Path().apply {
                                moveTo(rpmPts.first().x, rpmPts.first().y)
                                for (i in 1 until rpmPts.size) lineTo(rpmPts[i].x, rpmPts[i].y)
                            }
                            drawPath(rpmPath, Color(0xFFAF52DE), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

                            // 油门曲线
                            val thrPts = ptsData.mapIndexed { idx, s ->
                                val norm = (s.throttlePercent / 100f).coerceIn(0f, 1f)
                                Offset(idx * stepX, padV + plotH * (1f - norm))
                            }
                            val thrPath = Path().apply {
                                moveTo(thrPts.first().x, thrPts.first().y)
                                for (i in 1 until thrPts.size) lineTo(thrPts[i].x, thrPts[i].y)
                            }
                            drawPath(thrPath, Color(0xFFFF6B35).copy(alpha = 0.85f), style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("起点 ${timeFmt.format(Date(ptsData.first().ts))}", color = textSecondary, fontSize = 9.5.sp)
                            Text("峰值 ${report.maxSpeedKmh} km/h · ${report.maxRpm} RPM", color = textSecondary, fontSize = 9.5.sp)
                            Text("终点 ${timeFmt.format(Date(ptsData.last().ts))}", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TripKpiBox(
    label: String,
    value: String,
    sub: String,
    color: Color,
    bgCard: Color,
    border: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 10.sp)
        Text(value, color = color, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(sub, color = textSecondary, fontSize = 9.5.sp, maxLines = 1)
    }
}

@Composable
private fun TripDetailChip(
    label: String,
    value: String,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = textSecondary, fontSize = 10.sp)
        Text(value, color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
