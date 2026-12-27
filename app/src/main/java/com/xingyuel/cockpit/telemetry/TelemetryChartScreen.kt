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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：标题 + 自动清理周期
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("车辆数据曲线（自动记住你的勾选）", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "已存 ${samples.size} 条 · 约 ${storageKb}KB · 超过 ${retentionDays} 天自动清理",
                    color = textSecondary,
                    fontSize = 10.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(1, 3, 7).forEach { days ->
                    val on = retentionDays == days
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) accent else bgCard)
                            .border(1.dp, if (on) accent else border, RoundedCornerShape(50))
                            .clickable { onChangeRetention(days) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("留${days}天", color = if (on) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x1FFF3B30))
                        .clickable { onClearHistory() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("清空", color = Color(0xFFFF3B30), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 可滚动胶囊开关（点亮即显示，已持久化）
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CurveMetric.values().forEach { metric ->
                val active = metric in selectedCurves
                val c = Color(metric.colorHex)
                val valStr = latest?.let {
                    val v = it.valueOf(metric)
                    if (metric == CurveMetric.VOLTAGE || metric == CurveMetric.CABIN_TEMP) String.format("%.1f", v) else v.toInt().toString()
                } ?: "--"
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

        // 苹果健康风平滑渐变曲线画布
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (samples.size < 2) {
                Text(
                    "正在采集实时数据（约 3 秒后绘制平滑曲线）...",
                    color = textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        val w = size.width
                        val h = size.height
                        val padV = 10f
                        val plotH = (h - padV * 2).coerceAtLeast(10f)

                        // 柔和水平网格线
                        for (i in 0..4) {
                            val y = padV + plotH * (i / 4f)
                            drawLine(
                                color = border.copy(alpha = 0.65f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1f
                            )
                        }

                        val visible = samples.takeLast(90)
                        val stepX = if (visible.size > 1) w / (visible.size - 1) else w

                        selectedCurves.forEach { metric ->
                            val c = Color(metric.colorHex)
                            val span = (metric.maxVal - metric.minVal).coerceAtLeast(1f)
                            val pts = visible.mapIndexed { idx, sample ->
                                val norm = ((sample.valueOf(metric) - metric.minVal) / span).coerceIn(0f, 1f)
                                Offset(idx * stepX, padV + plotH * (1f - norm))
                            }
                            if (pts.size >= 2) {
                                val linePath = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    for (i in 1 until pts.size) {
                                        val prev = pts[i - 1]
                                        val curr = pts[i]
                                        val cx = (prev.x + curr.x) * 0.5f
                                        cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                                    }
                                }
                                val fillPath = Path().apply {
                                    addPath(linePath)
                                    lineTo(pts.last().x, padV + plotH)
                                    lineTo(pts.first().x, padV + plotH)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(c.copy(alpha = 0.22f), c.copy(alpha = 0.01f)),
                                        startY = padV,
                                        endY = padV + plotH
                                    )
                                )
                                drawPath(
                                    path = linePath,
                                    color = c,
                                    style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                                // 末端发光实心点
                                val lastPt = pts.last()
                                drawCircle(color = c.copy(alpha = 0.28f), radius = 9f, center = lastPt)
                                drawCircle(color = c, radius = 4.5f, center = lastPt)
                            }
                        }
                    }
                    // 底部时间轴
                    val visible = samples.takeLast(90)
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
}
