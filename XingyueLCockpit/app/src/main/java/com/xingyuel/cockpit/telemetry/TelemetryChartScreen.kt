package com.xingyuel.cockpit.telemetry

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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

/**
 * V9 清晰版数据曲线页：
 * - 默认「分图小卡」模式：每项指标独立一张清晰曲线卡，附当前值 / 最高 / 最低，彻底告别线条糊成一团
 * - 也支持一键切换「叠加对比」模式（多条线叠加时不铺浑浊色块，仅画清爽高亮曲线 + 虚线刻度）
 */
@Composable
fun TelemetryChartScreen(
    samples: List<TelemetrySample>,
    selectedCurves: Set<CurveMetric>,
    onToggleCurve: (CurveMetric) -> Unit,
    retentionDays: Int,
    storageKb: Int,
    onChangeRetention: (Int) -> Unit,
    onClearHistory: () -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val latest = samples.lastOrNull()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var splitMode by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：标题 + 分图/叠加切换 + 自动清理周期
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("车辆数据曲线（清爽清晰版）", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "已存 ${samples.size} 条 · 约 ${storageKb}KB · 超过 ${retentionDays} 天自动清理",
                    color = textSecondary,
                    fontSize = 10.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // 分图 / 叠加一键切换
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (splitMode) accent else bgCard)
                        .border(1.dp, if (splitMode) accent else border, RoundedCornerShape(50))
                        .clickable { splitMode = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("分图小卡", color = if (splitMode) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (!splitMode) accent else bgCard)
                        .border(1.dp, if (!splitMode) accent else border, RoundedCornerShape(50))
                        .clickable { splitMode = false }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("叠加对比", color = if (!splitMode) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                listOf(1, 3, 7).forEach { days ->
                    val on = retentionDays == days
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) accent.copy(alpha = 0.16f) else bgCard)
                            .border(1.dp, if (on) accent else border, RoundedCornerShape(50))
                            .clickable { onChangeRetention(days) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("留${days}天", color = if (on) accent else textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x1FFF3B30))
                        .clickable { onClearHistory() }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("清空", color = Color(0xFFFF3B30), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 指标勾选胶囊条
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CurveMetric.values().forEach { metric ->
                val active = metric in selectedCurves
                val c = Color(metric.colorHex)
                val valStr = latest?.let { formatMetricValue(metric, it.valueOf(metric)) } ?: "--"
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) c.copy(alpha = 0.16f) else bgCard)
                        .border(1.2.dp, if (active) c else border, RoundedCornerShape(50))
                        .clickable { onToggleCurve(metric) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (active) c else textSecondary.copy(alpha = 0.35f)))
                    Text(
                        "${metric.label} $valStr${metric.unit}",
                        color = if (active) c else textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 主曲线显示区
        if (samples.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("正在采集实时数据（约 3 秒后绘制清晰曲线）...", color = textSecondary, fontSize = 12.sp)
            }
        } else if (splitMode) {
            // ===== 分图独立小卡模式（每行 2 张，清爽互不干扰） =====
            val visible = samples.takeLast(60)
            val activeList = CurveMetric.values().filter { it in selectedCurves }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeList.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { metric ->
                            SingleMetricSparkCard(
                                metric = metric,
                                samples = visible,
                                bgCard = bgCard,
                                border = border,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                modifier = Modifier.weight(1f).height(145.dp)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            // ===== 叠加对比模式（清爽线条 + 虚线网格，多线不铺浑浊填充） =====
            val visible = samples.takeLast(60)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val w = size.width
                    val h = size.height
                    val padV = 12f
                    val plotH = (h - padV * 2).coerceAtLeast(10f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                    for (i in 0..3) {
                        val y = padV + plotH * (i / 3f)
                        drawLine(
                            color = border.copy(alpha = 0.7f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1f,
                            pathEffect = dash
                        )
                    }

                    val stepX = if (visible.size > 1) w / (visible.size - 1) else w
                    val drawFill = selectedCurves.size == 1

                    selectedCurves.forEach { metric ->
                        val c = Color(metric.colorHex)
                        val span = (metric.maxVal - metric.minVal).coerceAtLeast(1f)
                        val pts = visible.mapIndexed { idx, sample ->
                            val norm = ((sample.valueOf(metric) - metric.minVal) / span).coerceIn(0f, 1f)
                            Offset(idx * stepX, padV + plotH * (1f - norm))
                        }
                        if (pts.size >= 2) {
                            val linePath = buildSmoothPath(pts)
                            if (drawFill) {
                                val fillPath = Path().apply {
                                    addPath(linePath)
                                    lineTo(pts.last().x, padV + plotH)
                                    lineTo(pts.first().x, padV + plotH)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(c.copy(alpha = 0.18f), c.copy(alpha = 0.0f)),
                                        startY = padV,
                                        endY = padV + plotH
                                    )
                                )
                            }
                            drawPath(
                                path = linePath,
                                color = c,
                                style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            drawCircle(color = c, radius = 4.5f, center = pts.last())
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(timeFmt.format(Date(visible.first().ts)), color = textSecondary, fontSize = 10.sp)
                    Text(timeFmt.format(Date(visible[visible.size / 2].ts)), color = textSecondary, fontSize = 10.sp)
                    Text("现在 ${timeFmt.format(Date(visible.last().ts))}", color = accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SingleMetricSparkCard(
    metric: CurveMetric,
    samples: List<TelemetrySample>,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    val c = Color(metric.colorHex)
    val values = samples.map { it.valueOf(metric) }
    val curVal = values.lastOrNull() ?: 0f
    val minV = values.minOrNull() ?: 0f
    val maxV = values.maxOrNull() ?: 0f
    val dynMin = minOf(minV, metric.minVal)
    val dynMax = maxOf(maxV, dynMin + 1f)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, c.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(c))
                Text(metric.label, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "${formatMetricValue(metric, curVal)} ${metric.unit}",
                color = c,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width
            val h = size.height
            val padV = 6f
            val plotH = (h - padV * 2).coerceAtLeast(8f)
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            drawLine(border.copy(alpha = 0.6f), Offset(0f, padV), Offset(w, padV), 1f, pathEffect = dash)
            drawLine(border.copy(alpha = 0.6f), Offset(0f, padV + plotH / 2f), Offset(w, padV + plotH / 2f), 1f, pathEffect = dash)
            drawLine(border.copy(alpha = 0.6f), Offset(0f, padV + plotH), Offset(w, padV + plotH), 1f, pathEffect = dash)

            val span = (dynMax - dynMin).coerceAtLeast(1f)
            val stepX = if (values.size > 1) w / (values.size - 1) else w
            val pts = values.mapIndexed { idx, v ->
                val norm = ((v - dynMin) / span).coerceIn(0f, 1f)
                Offset(idx * stepX, padV + plotH * (1f - norm))
            }
            if (pts.size >= 2) {
                val linePath = buildSmoothPath(pts)
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(pts.last().x, padV + plotH)
                    lineTo(pts.first().x, padV + plotH)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(c.copy(alpha = 0.2f), c.copy(alpha = 0.0f)),
                        startY = padV,
                        endY = padV + plotH
                    )
                )
                drawPath(
                    path = linePath,
                    color = c,
                    style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(color = c, radius = 4f, center = pts.last())
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("最低 ${formatMetricValue(metric, minV)}${metric.unit}", color = textSecondary, fontSize = 10.sp)
            Text("最高 ${formatMetricValue(metric, maxV)}${metric.unit}", color = textSecondary, fontSize = 10.sp)
        }
    }
}

private fun formatMetricValue(metric: CurveMetric, v: Float): String {
    return if (metric == CurveMetric.VOLTAGE || metric == CurveMetric.CABIN_TEMP) {
        String.format("%.1f", v)
    } else {
        v.toInt().toString()
    }
}

private fun buildSmoothPath(pts: List<Offset>): Path {
    return Path().apply {
        moveTo(pts.first().x, pts.first().y)
        for (i in 1 until pts.size) {
            val prev = pts[i - 1]
            val curr = pts[i]
            val cx = (prev.x + curr.x) * 0.5f
            cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
        }
    }
}
