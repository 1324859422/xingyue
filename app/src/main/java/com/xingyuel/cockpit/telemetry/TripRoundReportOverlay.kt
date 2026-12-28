package com.xingyuel.cockpit.telemetry

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val triggerLabel: String = "发动机已熄火 · 本回合行程结束"
)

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
    // 若总里程未跳整公里，则按每秒车速积分估算本回合里程
    val integratedKm = samples.sumOf { (it.speedKmh / 3600.0) }.toFloat()
    val distKm = odoDist ?: integratedKm
    val maxSpd = samples.maxOfOrNull { it.speedKmh.toInt() } ?: 0
    val moving = samples.filter { it.speedKmh >= 2f }
    val avgSpd = if (moving.isNotEmpty()) (moving.sumOf { it.speedKmh.toDouble() } / moving.size).toInt() else 0
    val maxRpm = samples.maxOfOrNull { it.rpm.toInt() } ?: 0
    val maxThrottle = samples.maxOfOrNull { it.throttlePercent.toInt() } ?: 0
    val maxBrake = samples.maxOfOrNull { it.brakePercent.toInt() } ?: 0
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
        roundSamples = samples.takeLast(120),
        triggerLabel = triggerLabel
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
    val durMin = report.durationSec / 60L
    val durRemSec = report.durationSec % 60L
    val durText = if (durMin > 0L) "${durMin}分${durRemSec}秒" else "${durRemSec}秒"
    val styleBadge = when {
        report.hardAccelCount + report.hardBrakeCount == 0 -> "平稳省油 · 满分驾驶"
        report.hardAccelCount + report.hardBrakeCount <= 3 -> "顺畅舒适 · 节奏良好"
        else -> "激情驾驭 · 动感十足"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .widthIn(max = 800.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(modalBg)
                .border(1.5.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("本次行程总结报告", color = textPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x2228A745))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(styleBadge, color = Color(0xFF28A745), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "${report.triggerLabel} · ${timeFmt.format(Date(report.startMs))} ~ ${timeFmt.format(Date(report.endMs))}",
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable { onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("我知道了", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 核心 4 项 KPI
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TripKpiBox("本趟驾驶时长", durText, Color(0xFF007AFF), bgCard, border, textSecondary, Modifier.weight(1f))
                TripKpiBox("行驶里程", String.format("%.1f km", report.distanceKm), Color(0xFF34C759), bgCard, border, textSecondary, Modifier.weight(1f))
                TripKpiBox("最高 / 均速", "${report.maxSpeedKmh} / ${report.avgSpeedKmh} km/h", Color(0xFFAF52DE), bgCard, border, textSecondary, Modifier.weight(1f))
                TripKpiBox(
                    "参考平均油耗",
                    report.avgFuelL100?.let { String.format("%.1f L", it) } ?: "--",
                    Color(0xFFFF9500),
                    bgCard,
                    border,
                    textSecondary,
                    Modifier.weight(1f)
                )
            }

            // 细项指标胶囊
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TripDetailChip("最高转速", "${report.maxRpm} RPM", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                TripDetailChip("最大油门", "${report.maxThrottlePct}%", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                TripDetailChip("急加速", "${report.hardAccelCount} 次", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                TripDetailChip("急刹车", "${report.hardBrakeCount} 次", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
            }

            // 本回合专属迷你曲线（车速 + 转速）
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
                    Text("本回合行程趋势曲线（共 ${report.roundSamples.size} 秒采样）", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF007AFF)))
                            Text("车速", color = Color(0xFF007AFF), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFAF52DE)))
                            Text("转速", color = Color(0xFFAF52DE), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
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
                    Canvas(modifier = Modifier.fillMaxWidth().height(104.dp)) {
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
                        drawPath(spdPath, Color(0xFF007AFF), style = Stroke(3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))

                        // 转速曲线
                        val rpmPts = ptsData.mapIndexed { idx, s ->
                            val norm = (s.rpm / maxRpmF).coerceIn(0f, 1f)
                            Offset(idx * stepX, padV + plotH * (1f - norm))
                        }
                        val rpmPath = Path().apply {
                            moveTo(rpmPts.first().x, rpmPts.first().y)
                            for (i in 1 until rpmPts.size) lineTo(rpmPts[i].x, rpmPts[i].y)
                        }
                        drawPath(rpmPath, Color(0xFFAF52DE), style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

@Composable
private fun TripKpiBox(
    label: String,
    value: String,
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
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 10.5.sp)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = textSecondary, fontSize = 10.5.sp)
        Text(value, color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}
