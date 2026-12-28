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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 历史行程分段实体：当两次采样间隔 >= 5 分钟（熄火/停车）时自动切分为独立行程，
 * 让用户在下午也能一键点选今天早晨或前几天的某一次行程完整回看曲线与行程报告。
 */
private enum class CardRangeMode(val label: String) {
    LIVE("实时"),
    DAYS_1("近1天"),
    DAYS_3("近3天"),
    DAYS_7("近7天")
}

data class HistoryTripSegment(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val samples: List<TelemetrySample>,
    val shortLabel: String,
    val detailLabel: String,
    val durationMin: Int,
    val maxSpeedKmh: Int
)

private fun segmentHistoryTrips(
    samples: List<TelemetrySample>,
    gapMs: Long = 5 * 60_000L
): List<HistoryTripSegment> {
    if (samples.isEmpty()) return emptyList()
    val sorted = samples.sortedBy { it.ts }
    val groups = mutableListOf<MutableList<TelemetrySample>>()
    var current = mutableListOf(sorted.first())
    for (i in 1 until sorted.size) {
        val prev = sorted[i - 1]
        val cur = sorted[i]
        if (cur.ts - prev.ts >= gapMs) {
            groups.add(current)
            current = mutableListOf(cur)
        } else {
            current.add(cur)
        }
    }
    groups.add(current)

    val nowCal = Calendar.getInstance()
    val todayYear = nowCal.get(Calendar.YEAR)
    val todayDay = nowCal.get(Calendar.DAY_OF_YEAR)
    val hmFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    val mdFmt = SimpleDateFormat("MM-dd", Locale.getDefault())

    return groups
        .filter { it.size >= 2 }
        .map { seg ->
            val start = seg.first().ts
            val end = seg.last().ts
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            val dayPrefix = when {
                cal.get(Calendar.YEAR) == todayYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay -> "今天"
                cal.get(Calendar.YEAR) == todayYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay - 1 -> "昨天"
                else -> mdFmt.format(Date(start))
            }
            val startHm = hmFmt.format(Date(start))
            val endHm = hmFmt.format(Date(end))
            val durMin = (((end - start) / 60_000L).toInt()).coerceAtLeast(1)
            val maxSpd = seg.maxOfOrNull { it.speedKmh.toInt() } ?: 0
            val shortLabel = "$dayPrefix $startHm~$endHm"
            val detailLabel = "$dayPrefix $startHm~$endHm · ${durMin}分 · 极速${maxSpd}"
            HistoryTripSegment(
                id = "${start}_${end}",
                startMs = start,
                endMs = end,
                samples = seg,
                shortLabel = shortLabel,
                detailLabel = detailLabel,
                durationMin = durMin,
                maxSpeedKmh = maxSpd
            )
        }
        .reversed() // 最新行程排在最前面，方便一点即看
}

/** 均匀抽样到最多 maxPoints 个点（保留首尾），确保一整段 30~60 分钟的行程都能完整画在屏上，不再只截最后 60 秒 */
private fun downsampleForChart(
    list: List<TelemetrySample>,
    maxPoints: Int = 120
): List<TelemetrySample> {
    if (list.size <= maxPoints || maxPoints < 2) return list
    val out = ArrayList<TelemetrySample>(maxPoints)
    val step = (list.size - 1).toDouble() / (maxPoints - 1).toDouble()
    for (i in 0 until maxPoints) {
        val idx = (i * step).toInt().coerceIn(0, list.lastIndex)
        out.add(list[idx])
    }
    return out
}

/**
 * V13.4 车辆数据曲线页：
 * - 支持「本回合」实时曲线 与 「留1天 / 留3天 / 留7天」多天历史行程回放
 * - 切到历史模式时，顶部自动按停车熄火间隔分段列出每一次行程（如「今天 08:12~08:38 · 26分」），一键点击完整回看该段曲线与行程报告
 * - 全程自动等距抽样完整绘制，不再只截最后 60 秒
 */
@Composable
fun TelemetryChartScreen(
    samples: List<TelemetrySample>,
    roundSamples: List<TelemetrySample> = emptyList(),
    showRoundOnly: Boolean = true,
    onToggleRoundOnly: (Boolean) -> Unit = {},
    onOpenRoundReport: () -> Unit = {},
    onOpenTripReport: ((List<TelemetrySample>, String) -> Unit)? = null,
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
    val historyTrips = remember(samples) { segmentHistoryTrips(samples) }
    // null 表示查看「全部历史」；否则为某个历史行程的 id
    var selectedTripId by remember { mutableStateOf<String?>(null) }

    // 首次进入历史模式或当前选中行程被清理时，默认自动选中最近一段历史行程（若有多段）
    LaunchedEffect(showRoundOnly, historyTrips.size) {
        if (!showRoundOnly && historyTrips.isNotEmpty()) {
            if (selectedTripId != null && selectedTripId != "ALL" && historyTrips.none { it.id == selectedTripId }) {
                selectedTripId = historyTrips.first().id
            } else if (selectedTripId == null) {
                selectedTripId = historyTrips.first().id
            }
        }
    }

    val selectedTrip = remember(historyTrips, selectedTripId) {
        if (selectedTripId == null || selectedTripId == "ALL") null
        else historyTrips.firstOrNull { it.id == selectedTripId }
    }

    val activeRawSamples = remember(showRoundOnly, roundSamples, samples, selectedTrip) {
        when {
            showRoundOnly -> roundSamples
            selectedTrip != null -> selectedTrip.samples
            else -> samples
        }
    }

    val visibleSamples = remember(activeRawSamples, showRoundOnly) {
        if (showRoundOnly) {
            // 本回合：<= 120 点全量绘制，超过后等距抽样看整趟趋势
            downsampleForChart(activeRawSamples, 120)
        } else {
            downsampleForChart(activeRawSamples, 120)
        }
    }

    val latest = activeRawSamples.lastOrNull()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateTimeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    var splitMode by remember { mutableStateOf(true) }
    var collapsedCurves by remember { mutableStateOf(setOf<CurveMetric>()) }
    // 每张卡片底部独立的「实时 / 近3天 / 近7天」快捷切换
    var cardRangeOverrides by remember { mutableStateOf<Map<CurveMetric, CardRangeMode>>(emptyMap()) }
    LaunchedEffect(showRoundOnly, retentionDays, selectedTripId) {
        cardRangeOverrides = emptyMap()
    }
    val defaultCardMode = when {
        showRoundOnly -> CardRangeMode.LIVE
        retentionDays <= 1 -> CardRangeMode.DAYS_1
        retentionDays >= 7 -> CardRangeMode.DAYS_7
        else -> CardRangeMode.DAYS_3
    }

    val timeSpanLabel = remember(activeRawSamples, showRoundOnly) {
        if (activeRawSamples.size < 2) ""
        else {
            val s = activeRawSamples.first().ts
            val e = activeRawSamples.last().ts
            if (showRoundOnly) "${timeFmt.format(Date(s))} ~ ${timeFmt.format(Date(e))}"
            else "${dateTimeFmt.format(Date(s))} ~ ${timeFmt.format(Date(e))}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：标题与控制栏分两行紧凑排布，绝不挤压右侧「该段报告 / 清空」按钮，并随页面整体上滑
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (showRoundOnly) "车辆数据曲线（点卡片标题可折叠）"
                    else if (selectedTrip != null) "历史回放 · ${selectedTrip.detailLabel}"
                    else "历史曲线 · 近 ${retentionDays} 天全部行程",
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (showRoundOnly) {
                        "本回合 ${roundSamples.size} 条"
                    } else {
                        "历史 ${samples.size} 点 · ${historyTrips.size} 段 · ${storageKb}KB"
                    },
                    color = textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                        .clickable {
                            if (!showRoundOnly && activeRawSamples.size >= 2 && onOpenTripReport != null) {
                                val title = selectedTrip?.let { "历史行程回放 · ${it.shortLabel}" }
                                    ?: "近 ${retentionDays} 天全部历史汇总"
                                onOpenTripReport(activeRawSamples, title)
                            } else {
                                onOpenRoundReport()
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (!showRoundOnly && selectedTrip != null) "该段报告" else "行程报告",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x1FFF3B30))
                        .clickable {
                            selectedTripId = null
                            onClearHistory()
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("清空", color = Color(0xFFFF3B30), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ===== 历史行程分段点选条（切到 留1天 / 留3天 / 留7天 时展示，方便直接点选早晨或前几天的行程） =====
        if (!showRoundOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgCard)
                    .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "历史行程(${historyTrips.size}段)：",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                if (historyTrips.isEmpty()) {
                    Text(
                        "暂无历史记录（行车过程中每 5 秒自动存档，熄火停车超过 5 分钟自动分为独立一段）",
                        color = textSecondary,
                        fontSize = 10.5.sp
                    )
                } else {
                    val allSelected = selectedTripId == "ALL"
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (allSelected) accent else bgPanel)
                            .border(1.dp, if (allSelected) accent else border, RoundedCornerShape(50))
                            .clickable { selectedTripId = "ALL" }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "全部历史 (${samples.size}点)",
                            color = if (allSelected) Color.White else textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    historyTrips.forEach { trip ->
                        val active = selectedTrip?.id == trip.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) accent else bgPanel)
                                .border(1.dp, if (active) accent else border, RoundedCornerShape(50))
                                .clickable { selectedTripId = trip.id }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                trip.detailLabel,
                                color = if (active) Color.White else textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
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
        if (visibleSamples.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (showRoundOnly) "正在采集实时数据（约 3 秒后绘制直观曲线）..."
                    else "所选时间段暂无足够历史点，行车 10 秒后将自动保存到本地",
                    color = textSecondary,
                    fontSize = 12.sp
                )
            }
        } else if (selectedCurves.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("请先在上方点击勾选至少 1 项要查看的数据曲线", color = textSecondary, fontSize = 12.sp)
            }
        } else if (splitMode) {
            // ===== 分图独立双列瀑布流（折叠任意卡片，下方卡片立即无缝顶上去，绝不留空！） =====
            val activeList = CurveMetric.values().filter { it in selectedCurves }
            val leftMetrics = activeList.filterIndexed { idx, _ -> idx % 2 == 0 }
            val rightMetrics = activeList.filterIndexed { idx, _ -> idx % 2 == 1 }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    leftMetrics.forEach { metric ->
                        val isCollapsed = metric in collapsedCurves
                        val overrideMode = cardRangeOverrides[metric]
                        val activeMode = overrideMode ?: defaultCardMode
                        val cardRaw = when (overrideMode) {
                            null -> activeRawSamples
                            CardRangeMode.LIVE -> roundSamples
                            CardRangeMode.DAYS_1 -> {
                                val cutoff = System.currentTimeMillis() - 1L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                            CardRangeMode.DAYS_3 -> {
                                val cutoff = System.currentTimeMillis() - 3L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                            CardRangeMode.DAYS_7 -> {
                                val cutoff = System.currentTimeMillis() - 7L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                        }
                        val cardVisible = downsampleForChart(cardRaw, 120)
                        SingleMetricSparkCard(
                            metric = metric,
                            samples = cardVisible,
                            activeRangeMode = activeMode,
                            onSelectRangeMode = { mode ->
                                cardRangeOverrides = cardRangeOverrides + (metric to mode)
                            },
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
                        val overrideMode = cardRangeOverrides[metric]
                        val activeMode = overrideMode ?: defaultCardMode
                        val cardRaw = when (overrideMode) {
                            null -> activeRawSamples
                            CardRangeMode.LIVE -> roundSamples
                            CardRangeMode.DAYS_1 -> {
                                val cutoff = System.currentTimeMillis() - 1L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                            CardRangeMode.DAYS_3 -> {
                                val cutoff = System.currentTimeMillis() - 3L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                            CardRangeMode.DAYS_7 -> {
                                val cutoff = System.currentTimeMillis() - 7L * 86_400_000L
                                samples.filter { it.ts >= cutoff }
                            }
                        }
                        val cardVisible = downsampleForChart(cardRaw, 120)
                        SingleMetricSparkCard(
                            metric = metric,
                            samples = cardVisible,
                            activeRangeMode = activeMode,
                            onSelectRangeMode = { mode ->
                                cardRangeOverrides = cardRangeOverrides + (metric to mode)
                            },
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
            val activeList = CurveMetric.values().filter { it in selectedCurves }
            val primaryMetric = activeList.first()
            val primaryVals = visibleSamples.map { it.valueOf(primaryMetric) }
            val (pMin, pMax) = friendlyRange(primaryMetric, primaryVals)
            val pMid = (pMin + pMax) * 0.5f

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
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
                        val vals = visibleSamples.map { it.valueOf(metric) }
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

                        val stepX = if (visibleSamples.size > 1) w / (visibleSamples.size - 1) else w
                        val drawFill = activeList.size == 1

                        activeList.forEach { metric ->
                            val c = Color(metric.colorHex)
                            val vals = visibleSamples.map { it.valueOf(metric) }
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
                    Text(
                        if (showRoundOnly) timeFmt.format(Date(visibleSamples.first().ts))
                        else dateTimeFmt.format(Date(visibleSamples.first().ts)),
                        color = textSecondary,
                        fontSize = 10.sp
                    )
                    Text(
                        if (showRoundOnly) "主刻度：${primaryMetric.label} · 本回合全程趋势"
                        else "主刻度：${primaryMetric.label} · 历史行程回放（${activeRawSamples.size}点）",
                        color = textSecondary,
                        fontSize = 9.5.sp
                    )
                    Text(
                        if (showRoundOnly) "现在 ${timeFmt.format(Date(visibleSamples.last().ts))}"
                        else "结束 ${timeFmt.format(Date(visibleSamples.last().ts))}",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SingleMetricSparkCard(
    metric: CurveMetric,
    samples: List<TelemetrySample>,
    activeRangeMode: CardRangeMode,
    onSelectRangeMode: (CardRangeMode) -> Unit,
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
                        drawCircle(color = c.copy(alpha = 0.25f), radius = 8.5f, center = pts.last())
                        drawCircle(color = c, radius = 4.4f, center = pts.last())
                    }
                }
            }

            // 底部小白友好摘要 + 该卡片独立「实时 / 近3天 / 近7天」一键切换条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (samples.size < 2) "暂无该时段记录"
                    else "低 ${formatMetricValue(metric, minV)} · 均 ${formatMetricValue(metric, avgV)} · 高 ${formatMetricValue(metric, maxV)}${metric.unit}",
                    color = textSecondary,
                    fontSize = 9.5.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardRangeMode.values().forEach { mode ->
                        val on = mode == activeRangeMode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) c.copy(alpha = 0.20f) else Color.Transparent)
                                .border(1.dp, if (on) c else border.copy(alpha = 0.7f), RoundedCornerShape(50))
                                .clickable { onSelectRangeMode(mode) }
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = mode.label,
                                color = if (on) c else textSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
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
