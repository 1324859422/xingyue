package com.xingyuel.cockpit.telemetry

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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

@Composable
fun TelemetryChartScreen(
    samples: List<TelemetrySample>,
    totalSavedCount: Int,
    fileSizeKb: Int,
    retentionDays: Int,
    onChangeRetentionDays: (Int) -> Unit,
    onClearHistory: () -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    danger: Color
) {
    // 默认勾选：车速、流量、水温、刹车、室内温度（可随时点按增减更多曲线）
    var enabledMetrics by remember {
        mutableStateOf(
            setOf(
                CurveMetric.SPEED,
                CurveMetric.TRAFFIC,
                CurveMetric.COOLANT,
                CurveMetric.BRAKE,
                CurveMetric.CABIN_TEMP
            )
        )
    }
    var focusedMetric by remember { mutableStateOf(CurveMetric.SPEED) }

    val activeList = remember(enabledMetrics) { CurveMetric.values().filter { it in enabledMetrics } }
    val latest = samples.lastOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // 顶部标题 + 保留天数设置 + 一键清空
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("车辆监控曲线（点击标签增减曲线）", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("已存 $totalSavedCount 条 · 约 ${fileSizeKb} KB · 超过 ${retentionDays} 天自动清理", color = textSecondary, fontSize = 11.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(1, 3, 7).forEach { days ->
                    val sel = retentionDays == days
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) accentSoft else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(50))
                            .clickable { onChangeRetentionDays(days) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("留${days}天", color = if (sel) accent else textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x18FF3B30))
                        .clickable { onClearHistory() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("清空", color = danger, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 可勾选/增减的曲线芯片栏（7 条曲线随心开关）
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            CurveMetric.values().forEach { metric ->
                val enabled = metric in enabledMetrics
                val valStr = latest?.let {
                    if (metric == CurveMetric.VOLTAGE) String.format("%.1f", it.valueOf(metric))
                    else "${it.valueOf(metric).toInt()}"
                } ?: "--"
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (enabled) metric.color.copy(alpha = 0.14f) else bgCard)
                        .border(1.dp, if (enabled) metric.color else border, RoundedCornerShape(50))
                        .clickable {
                            enabledMetrics = if (enabled && enabledMetrics.size > 1) {
                                enabledMetrics - metric
                            } else {
                                focusedMetric = metric
                                enabledMetrics + metric
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(if (enabled) metric.color else textSecondary.copy(alpha = 0.4f)))
                    Text(metric.title, color = if (enabled) textPrimary else textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text("$valStr${metric.unit}", color = if (enabled) metric.color else textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 核心矢量平滑曲线画布（按各自量程归一化叠绘，既直观又清晰）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (samples.size < 2) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在采集数据中，点击右上角「模拟试驾」即可实时看曲线波动...", color = textSecondary, fontSize = 13.sp)
                }
            } else {
                val visible = samples.takeLast(60)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // 4 条柔和横向参考网格线
                    for (i in 0..3) {
                        val y = h * (i / 3f)
                        drawLine(
                            color = border.copy(alpha = 0.6f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1f
                        )
                    }

                    val stepX = w / (visible.size - 1).coerceAtLeast(1)

                    activeList.forEach { metric ->
                        val linePath = Path()
                        val fillPath = Path()
                        val span = (metric.maxVal - metric.minVal).coerceAtLeast(1f)

                        visible.forEachIndexed { idx, s ->
                            val norm = ((s.valueOf(metric) - metric.minVal) / span).coerceIn(0f, 1f)
                            val x = idx * stepX
                            val y = h - norm * h
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(w, h)
                        fillPath.close()

                        // 仅给第一条或当前聚焦曲线加柔和浅渐变阴影，避免多条叠在一起发脏
                        if (metric == focusedMetric || activeList.size == 1) {
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(metric.color.copy(alpha = 0.22f), Color.Transparent)
                                )
                            )
                        }

                        drawPath(
                            path = linePath,
                            color = metric.color,
                            style = Stroke(width = if (metric == focusedMetric) 3.2.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
    }
}
