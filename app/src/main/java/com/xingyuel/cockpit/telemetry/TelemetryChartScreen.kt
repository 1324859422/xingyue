package com.xingyuel.cockpit.telemetry

import androidx.compose.animation.animateContentSize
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
import kotlin.math.abs

/**
 * V12.7 小白秒懂版数据曲线页：
 * - 新增：油门开合度、方向盘转角、车外温度
 * - 每张曲线卡片带大白话状态标签（如「停车怠速 / 轻踩省油 / 已回正」）+ 合理默认量程，不再出现难懂的 1/0/0 刻度
 * - 支持点击卡片标题栏一键折叠成紧凑小长条，再点展开，支持「全部折叠 / 全部展开」
 */
@Composable
fun TelemetryChartScreen(
    samples: List<TelemetrySample>,
    roundSamples: List<TelemetrySample> = emptyList(),
    showRoundOnly: Boolean = true,
    onToggleRoundOnly: (Boolean) -> Unit = {},
    onOpenRoundReport: () -> Unit = {},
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
    val displaySamples = if (showRoundOnly) roundSamples else samples
    val latest = displaySamples.lastOrNull()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var splitMode by remember { mutableStateOf(true) }
    var collapsedCurves by remember { mutableStateOf(setOf<CurveMetric>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：标题 + 分图/叠加切换 + 折叠全部 + 自动清理周期
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("车辆数据曲线（点卡片标题可折叠）", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    if (showRoundOnly) {
                        "本回合临时记录 ${roundSamples.size} 条 · 下电或下次点火自动清零"
                    } else {
                        "永久历史 ${samples.size} 条 · 约 ${storageKb}KB · 超过 ${retentionDays} 天自动清理"
                    },
                    color = textSecondary,
                    fontSize = 10.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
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
                if (splitMode && selectedCurves.isNotEmpty()) {
                    val allCollapsed = selectedCurves.all { it in collapsedCurves }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(50))
                            .clickable {
                                collapsedCurves = if (allCollapsed) emptySet() else selectedCurves
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (allCollapsed) "全部展开" else "全部折叠",
                            color = textPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (showRoundOnly) Color(0x2234C759) else bgCard)
                        .border(1.dp, if (showRoundOnly) Color(0xFF28A745) else border, RoundedCornerShape(50))
                        .clickable { onToggleRoundOnly(true) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("本回合", color = if (showRoundOnly) Color(0xFF28A745) else textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                listOf(1, 3, 7).forEach { days ->
                    val on = !showRoundOnly && retentionDays == days
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) accent.copy(alpha = 0.16f) else bgCard)
                            .border(1.dp, if (on) accent else border, RoundedCornerShape(50))
                            .clickable {
                                onToggleRoundOnly(false)
                                onChangeRetention(days)
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("留${days}天", color = if (on) accent else textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .clickable { onOpenRoundReport() }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("行程报告", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
        if (displaySamples.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("正在采集实时数据（约 3 秒后绘制直观曲线）...", color = textSecondary, fontSize = 12.sp)
            }
        } else if (selectedCurves.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("请先在上方点击勾选至少 1 项要查看的数据曲线", color = textSecondary, fontSize = 12.sp)
            }
        } else if (splitMode) {
            // ===== 分图独立双列瀑布流（折叠任意卡片，下方卡片立即无缝顶上去，绝不留空！） =====
            val visible = displaySamples.takeLast(60)
            val activeList = CurveMetric.values().filter { it in selectedCurves }
            val leftMetrics = activeList.filterIndexed { idx, _ -> idx % 2 == 0 }
            val rightMetrics = activeList.filterIndexed { idx, _ -> idx % 2 == 1 }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    leftMetrics.forEach { metric ->
                        val isCollapsed = metric in collapsedCurves
                        SingleMetricSparkCard(
                            metric = metric,
                            samples = visible,
                            collapsed = isCollapsed,
                            onToggleCollapse = {
                                collapsedCurves = if (isCollapsed) collapsedCurves - metric else collapsedCurves + metric
                            },
                            bgCard = bgCard,
                            border = border,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rightMetrics.forEach { metric ->
                        val isCollapsed = metric in collapsedCurves
                        SingleMetricSparkCard(
                            metric = metric,
                            samples = visible,
                            collapsed = isCollapsed,
                            onToggleCollapse = {
                                collapsedCurves = if (isCollapsed) collapsedCurves - metric else collapsedCurves + metric
                            },
                            bgCard = bgCard,
                            border = border,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            // ===== 叠加对比模式（每条曲线独立归一化 + 车机安全折线 + 完整数值刻度） =====
            val visible = displaySamples.takeLast(60)
            val activeList = CurveMetric.values().filter { it in selectedCurves }
            val primaryMetric = activeList.first()
            val primaryVals = visible.map { it.valueOf(primaryMetric) }
            val (pMin, pMax) = friendlyRange(primaryMetric, primaryVals)
            val pMid = (pMin + pMax) * 0.5f

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 240.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    activeList.forEach { metric ->
                        val vals = visible.map { it.valueOf(metric) }
                        val c = Color(metric.colorHex)
                        val cur = vals.lastOrNull() ?: 0f
                        val status = metricStatusTag(metric, cur)
                        Text(
                            text = "● ${metric.label} ${formatMetricValue(metric, cur)}${metric.unit} ($status)",
                            color = c,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 160.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.fillMaxHeight().padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            "${formatMetricValue(primaryMetric, pMax)}${primaryMetric.unit}",
                            color = Color(primaryMetric.colorHex),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${formatMetricValue(primaryMetric, pMid)}${primaryMetric.unit}",
                            color = textSecondary,
                            fontSize = 9.5.sp
                        )
                        Text(
                            "${formatMetricValue(primaryMetric, pMin)}${primaryMetric.unit}",
                            color = textSecondary,
                            fontSize = 9.5.sp
                        )
                    }

                    Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 4f || h <= 4f) return@Canvas
                        val padV = 10f
                        val plotH = (h - padV * 2).coerceAtLeast(10f)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                        for (i in 0..2) {
                            val y = padV + plotH * (i / 2f)
                            drawLine(
                                color = border.copy(alpha = 0.75f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.2f,
                                pathEffect = dash
                            )
                        }

                        val stepX = if (visible.size > 1) w / (visible.size - 1) else w
                        val drawFill = activeList.size == 1

                        activeList.forEach { metric ->
                            val c = Color(metric.colorHex)
                            val vals = visible.map { it.valueOf(metric) }
                            val (dMin, dMax) = friendlyRange(metric, vals)
                            val dSpan = (dMax - dMin).coerceAtLeast(1f)

                            val pts = vals.mapIndexed { idx, v ->
                                val norm = ((v - dMin) / dSpan).coerceIn(0f, 1f)
                                Offset(idx * stepX, padV + plotH * (1f - norm))
                            }
                            if (pts.size >= 2) {
                                val linePath = buildSafePolylinePath(pts)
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
                                            colors = listOf(c.copy(alpha = 0.24f), c.copy(alpha = 0.02f)),
                                            startY = padV,
                                            endY = padV + plotH
                                        )
                                    )
                                }
                                drawPath(
                                    path = linePath,
                                    color = c,
                                    style = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                                drawCircle(color = c.copy(alpha = 0.25f), radius = 9f, center = pts.last())
                                drawCircle(color = c, radius = 4.8f, center = pts.last())
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(timeFmt.format(Date(visible.first().ts)), color = textSecondary, fontSize = 10.sp)
                    Text("主刻度：${primaryMetric.label} · 实车实时趋势", color = textSecondary, fontSize = 9.5.sp)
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
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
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
    val avgV = if (values.isNotEmpty()) values.sum() / values.size else 0f
    val (dynMin, dynMax) = friendlyRange(metric, values)
    val dynMid = (dynMin + dynMax) * 0.5f
    val statusText = metricStatusTag(metric, curVal)

    Column(
        modifier = modifier
            .animateContentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, c.copy(alpha = if (collapsed) 0.22f else 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = if (collapsed) 9.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (collapsed) 0.dp else 6.dp)
    ) {
        // 顶部标题栏：点一下即可折叠 / 展开
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleCollapse() },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(c))
                Text(metric.label, color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(statusText, color = c, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${formatMetricValue(metric, curVal)} ${metric.unit}",
                    color = c,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    if (collapsed) "▾" else "▴",
                    color = textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (!collapsed) {
            // 左侧三档直观数值刻度 + 右侧发光折线图
            Row(
                modifier = Modifier.fillMaxWidth().height(98.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.fillMaxHeight().padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(formatMetricValue(metric, dynMax), color = textSecondary, fontSize = 8.5.sp)
                    Text(formatMetricValue(metric, dynMid), color = textSecondary, fontSize = 8.5.sp)
                    Text(formatMetricValue(metric, dynMin), color = textSecondary, fontSize = 8.5.sp)
                }

                Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 4f || h <= 4f) return@Canvas
                    val padV = 7f
                    val plotH = (h - padV * 2).coerceAtLeast(8f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

                    drawLine(border.copy(alpha = 0.55f), Offset(0f, padV), Offset(w, padV), 1f, pathEffect = dash)
                    drawLine(border.copy(alpha = 0.55f), Offset(0f, padV + plotH / 2f), Offset(w, padV + plotH / 2f), 1f, pathEffect = dash)
                    drawLine(border.copy(alpha = 0.55f), Offset(0f, padV + plotH), Offset(w, padV + plotH), 1f, pathEffect = dash)

                    val span = (dynMax - dynMin).coerceAtLeast(1f)
                    val stepX = if (values.size > 1) w / (values.size - 1) else w
                    val pts = values.mapIndexed { idx, v ->
                        val norm = ((v - dynMin) / span).coerceIn(0f, 1f)
                        Offset(idx * stepX, padV + plotH * (1f - norm))
                    }
                    if (pts.size >= 2) {
                        val linePath = buildSafePolylinePath(pts)
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(pts.last().x, padV + plotH)
                            lineTo(pts.first().x, padV + plotH)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(c.copy(alpha = 0.26f), c.copy(alpha = 0.02f)),
                                startY = padV,
                                endY = padV + plotH
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = c,
                            style = Stroke(width = 3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // 当前实时点高亮光晕
                        drawCircle(color = c.copy(alpha = 0.25f), radius = 8.5f, center = pts.last())
                        drawCircle(color = c, radius = 4.4f, center = pts.last())
                    }
                }
            }

            // 底部小白友好摘要：最低 / 平均 / 最高
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("最低 ${formatMetricValue(metric, minV)}${metric.unit}", color = textSecondary, fontSize = 10.sp)
                Text("均值 ${formatMetricValue(metric, avgV)}${metric.unit}", color = textSecondary, fontSize = 10.sp)
                Text("最高 ${formatMetricValue(metric, maxV)}${metric.unit}", color = textSecondary, fontSize = 10.sp)
            }
        }
    }
}

/** 根据指标类型提供直观合理的纵轴刻度，避免停车全 0 时出现 1 / 0 / 0 这种让人困惑的刻度 */
private fun friendlyRange(metric: CurveMetric, values: List<Float>): Pair<Float, Float> {
    val lo = values.minOrNull() ?: metric.minVal
    val hi = values.maxOrNull() ?: metric.maxVal
    return when (metric) {
        CurveMetric.SPEED -> 0f to maxOf(60f, hi * 1.15f)
        CurveMetric.THROTTLE, CurveMetric.BRAKE, CurveMetric.VOLTAGE -> 0f to 100f
        CurveMetric.RPM -> 0f to maxOf(3000f, hi * 1.15f)
        CurveMetric.STEERING -> {
            val peak = maxOf(180f, abs(lo), abs(hi))
            -peak to peak
        }
        CurveMetric.COOLANT -> 4f to maxOf(16f, hi + 2f)
        CurveMetric.CABIN_TEMP -> 0f to maxOf(40f, hi + 5f)
        CurveMetric.OUTDOOR_TEMP -> minOf(0f, lo - 5f) to maxOf(40f, hi + 5f)
        CurveMetric.TRAFFIC -> 0f to maxOf(200f, hi * 1.2f)
    }
}

/** 一句话大白话解读当前状态，小白一眼秒懂 */
private fun metricStatusTag(metric: CurveMetric, v: Float): String = when (metric) {
    CurveMetric.SPEED -> when {
        v < 1f -> "停车待命"
        v < 40f -> "低速慢行"
        v < 85f -> "城市巡航"
        else -> "高速驰骋"
    }
    CurveMetric.THROTTLE -> when {
        v < 2f -> "松油滑行"
        v < 25f -> "轻踩省油"
        v < 60f -> "平稳加速"
        else -> "深踩急加速"
    }
    CurveMetric.BRAKE -> when {
        v < 2f -> "未踩刹车"
        v < 30f -> "轻柔减速"
        v < 65f -> "中度制动"
        else -> "重刹减速"
    }
    CurveMetric.RPM -> when {
        v < 300f -> "熄火/待机"
        v < 1100f -> "平稳怠速"
        v < 2500f -> "经济区间"
        else -> "高转输出"
    }
    CurveMetric.STEERING -> when {
        abs(v) < 6f -> "已回正"
        v > 0f -> "向左打 ${v.toInt()}°"
        else -> "向右打 ${abs(v).toInt()}°"
    }
    CurveMetric.COOLANT -> when {
        v <= 0.1f -> "待采样"
        v < 8.5f -> "很省油"
        v < 11.5f -> "正常油耗"
        else -> "油耗偏高"
    }
    CurveMetric.CABIN_TEMP, CurveMetric.OUTDOOR_TEMP -> when {
        v < 14f -> "偏冷"
        v <= 26f -> "舒适"
        else -> "偏热"
    }
    CurveMetric.VOLTAGE -> when {
        v <= 0.1f -> "待读取"
        v >= 60f -> "机油充足"
        else -> "注意检查"
    }
    CurveMetric.TRAFFIC -> when {
        v < 10f -> "网络空闲"
        v < 200f -> "正常联网"
        else -> "高速下载"
    }
}

private fun formatMetricValue(metric: CurveMetric, v: Float): String {
    return when (metric) {
        CurveMetric.CABIN_TEMP, CurveMetric.OUTDOOR_TEMP, CurveMetric.COOLANT -> String.format("%.1f", v)
        else -> v.toInt().toString()
    }
}

/** 兼容 Android 9 SA8155 车机渲染器的安全折线路径，杜绝 cubicTo 叠加模式消失问题 */
private fun buildSafePolylinePath(pts: List<Offset>): Path {
    return Path().apply {
        moveTo(pts.first().x, pts.first().y)
        for (i in 1 until pts.size) {
            lineTo(pts[i].x, pts[i].y)
        }
    }
}
