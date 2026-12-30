package com.xingyuel.cockpit.telemetry

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.ui.LocalCompactLayout
import com.xingyuel.cockpit.ui.noRippleClickable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 历史行程分段实体：两次采样间隔 >= 5 分钟（熄火/停车）时自动切分为独立行程
 */
private enum class CardRangeMode(val label: String) {
    LIVE("实时"),
    DAYS_1("近1天"),
    DAYS_3("近3天"),
    DAYS_7("近7天")
}

private enum class CurveGroup(val id: String, val label: String, val accentHex: Long) {
    POWERTRAIN("powertrain", "动力联动", 0xFF007AFF),
    TEMP("temp", "车内外温度", 0xFF34C759),
    STEERING("steering", "方向盘转角", 0xFF00C7BE),
    COOLANT("coolant", "平均油耗", 0xFFFF9500),
    TRAFFIC("traffic", "网络流量", 0xFF5856D6)
}

private val POWERTRAIN_METRICS = listOf(
    CurveMetric.SPEED,
    CurveMetric.RPM,
    CurveMetric.THROTTLE,
    CurveMetric.BRAKE
)

private val PEDAL_METRICS = listOf(
    CurveMetric.THROTTLE,
    CurveMetric.BRAKE
)

private val TEMP_METRICS = listOf(
    CurveMetric.CABIN_TEMP,
    CurveMetric.OUTDOOR_TEMP
)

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
        .reversed()
}

/** 均匀抽样到最多 maxPoints 个点（保留首尾），完整绘制整趟行程 */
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
 * V15.15 精简重排数据曲线页：
 * - 精简为 5 组核心入口：动力联动、车内外温度、方向盘转角、平均油耗、网络流量
 * - 动力联动（车速 + 转速 + 油门 + 刹车）支持卡片内一键「合并 4 合 1 / 拆分卡片」
 * - 拆分后：车速、转速、油门&刹车（共 0~100% 纵轴 + 卡片内油门/刹车开关）
 * - 车内外温度双线合一（共 °C 纵轴 + 温差提示 + 卡片内车内/车外开关）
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
    val context = LocalContext.current
    val uiPrefs = remember(context) {
        context.getSharedPreferences("xyl_telemetry_prefs", android.content.Context.MODE_PRIVATE)
    }

    val historyTrips = remember(samples) { segmentHistoryTrips(samples) }
    var selectedTripId by remember { mutableStateOf<String?>(null) }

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

    val visibleSamples = remember(activeRawSamples) {
        downsampleForChart(activeRawSamples, 120)
    }

    val latest = activeRawSamples.lastOrNull()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateTimeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val isCompact = LocalCompactLayout.current

    // 动力联动 4 合 1 合并 / 拆分状态（默认合并，一点切换）
    var powertrainMerged by remember {
        mutableStateOf(uiPrefs.getBoolean("powertrain_merged_v2", false))
    }
    // 4 合 1 卡片内部的子曲线显示开关
    var showSpeedLine by remember { mutableStateOf(true) }
    var showRpmLine by remember { mutableStateOf(true) }
    var showThrottleLine by remember { mutableStateOf(true) }
    var showBrakeLine by remember { mutableStateOf(true) }
    // 车内外温度卡片内部的子曲线开关
    var showCabinTempLine by remember { mutableStateOf(true) }
    var showOutdoorTempLine by remember { mutableStateOf(true) }
    // 卡片折叠状态 & 独立时间范围
    var collapsedKeys by remember { mutableStateOf(setOf<String>()) }
    var cardRangeOverrides by remember { mutableStateOf<Map<String, CardRangeMode>>(emptyMap()) }

    LaunchedEffect(showRoundOnly, retentionDays, selectedTripId) {
        cardRangeOverrides = emptyMap()
    }

    val defaultCardMode = when {
        showRoundOnly -> CardRangeMode.LIVE
        retentionDays <= 1 -> CardRangeMode.DAYS_1
        retentionDays >= 7 -> CardRangeMode.DAYS_7
        else -> CardRangeMode.DAYS_3
    }

    fun resolveCardSamples(key: String): Pair<CardRangeMode, List<TelemetrySample>> {
        val overrideMode = cardRangeOverrides[key]
        val activeMode = overrideMode ?: defaultCardMode
        val raw = when (overrideMode) {
            null -> activeRawSamples
            CardRangeMode.LIVE -> roundSamples
            CardRangeMode.DAYS_1 -> samples.filter { it.ts >= System.currentTimeMillis() - 1L * 86_400_000L }
            CardRangeMode.DAYS_3 -> samples.filter { it.ts >= System.currentTimeMillis() - 3L * 86_400_000L }
            CardRangeMode.DAYS_7 -> samples.filter { it.ts >= System.currentTimeMillis() - 7L * 86_400_000L }
        }
        return activeMode to downsampleForChart(raw, 120)
    }

    fun setPowertrainMergedPersist(merged: Boolean) {
        powertrainMerged = merged
        uiPrefs.edit().putBoolean("powertrain_merged_v2", merged).apply()
    }

    // 组级显示状态（复用已有 selectedCurves 持久化，无需改动 MainActivity）
    val showPowertrainGroup = POWERTRAIN_METRICS.any { it in selectedCurves }
    val showTempGroup = TEMP_METRICS.any { it in selectedCurves }
    val showSteeringGroup = CurveMetric.STEERING in selectedCurves
    val showCoolantGroup = CurveMetric.COOLANT in selectedCurves
    val showTrafficGroup = CurveMetric.TRAFFIC in selectedCurves

    fun isGroupSelected(group: CurveGroup): Boolean = when (group) {
        CurveGroup.POWERTRAIN -> showPowertrainGroup
        CurveGroup.TEMP -> showTempGroup
        CurveGroup.STEERING -> showSteeringGroup
        CurveGroup.COOLANT -> showCoolantGroup
        CurveGroup.TRAFFIC -> showTrafficGroup
    }

    fun toggleGroup(group: CurveGroup) {
        val active = isGroupSelected(group)
        val enabledGroupCount = CurveGroup.values().count { isGroupSelected(it) }
        if (active && enabledGroupCount <= 1) return
        when (group) {
            CurveGroup.POWERTRAIN -> {
                if (active) {
                    POWERTRAIN_METRICS.filter { it in selectedCurves }.forEach { onToggleCurve(it) }
                } else {
                    POWERTRAIN_METRICS.filter { it !in selectedCurves }.forEach { onToggleCurve(it) }
                }
            }
            CurveGroup.TEMP -> {
                if (active) {
                    TEMP_METRICS.filter { it in selectedCurves }.forEach { onToggleCurve(it) }
                } else {
                    TEMP_METRICS.filter { it !in selectedCurves }.forEach { onToggleCurve(it) }
                }
            }
            CurveGroup.STEERING -> onToggleCurve(CurveMetric.STEERING)
            CurveGroup.COOLANT -> onToggleCurve(CurveMetric.COOLANT)
            CurveGroup.TRAFFIC -> onToggleCurve(CurveMetric.TRAFFIC)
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
        // 顶栏
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (showRoundOnly) "车辆数据曲线"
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
                    if (showRoundOnly) "本回合 ${roundSamples.size} 条"
                    else "历史 ${samples.size} 点 · ${historyTrips.size} 段 · ${storageKb}KB",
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
                // 一键合并/拆分 动力联动 4 合 1
                if (showPowertrainGroup) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (powertrainMerged) accent else bgCard)
                            .border(1.dp, if (powertrainMerged) accent else border, RoundedCornerShape(50))
                            .clickable { setPowertrainMergedPersist(!powertrainMerged) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (powertrainMerged) "4合1对比中 · 点此拆分" else "拆分中 · 点此4合1",
                            color = if (powertrainMerged) Color.White else textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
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

        // 历史行程分段点选条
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
                        "暂无历史记录（行车每 5 秒自动存档，熄火超过 5 分钟自动分段）",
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

        // 精简后的 5 组胶囊选择条
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CurveGroup.values().forEach { group ->
                val active = isGroupSelected(group)
                val c = Color(group.accentHex)
                val badge = when (group) {
                    CurveGroup.POWERTRAIN -> latest?.let { "${it.speedKmh.toInt()}km/h" } ?: ""
                    CurveGroup.TEMP -> latest?.let { "${String.format(Locale.US, "%.0f", it.cabinTempC)}°/${String.format(Locale.US, "%.0f", it.outdoorTempC)}°" } ?: ""
                    CurveGroup.STEERING -> latest?.let { "${it.steeringDeg.toInt()}°" } ?: ""
                    CurveGroup.COOLANT -> latest?.let { "${String.format(Locale.US, "%.1f", it.coolantC)}L" } ?: ""
                    CurveGroup.TRAFFIC -> latest?.let { "${it.trafficKbps.toInt()}KB/s" } ?: ""
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) c.copy(alpha = 0.16f) else bgCard)
                        .border(1.2.dp, if (active) c else border, RoundedCornerShape(50))
                        .clickable { toggleGroup(group) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (active) c else textSecondary.copy(alpha = 0.35f)))
                    Text(
                        if (badge.isNotEmpty()) "${group.label} $badge" else group.label,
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
        } else {
            // ===== 1. 动力联动区（车速 / 转速 / 油门 / 刹车：一键 4合1 叠加 ↔ 拆分） =====
            if (showPowertrainGroup) {
                if (powertrainMerged) {
                    val (mode, cardSamples) = resolveCardSamples("powertrain_merged")
                    val activeMetrics = buildList {
                        if (showSpeedLine) add(CurveMetric.SPEED)
                        if (showRpmLine) add(CurveMetric.RPM)
                        if (showThrottleLine) add(CurveMetric.THROTTLE)
                        if (showBrakeLine) add(CurveMetric.BRAKE)
                    }
                    PowertrainMergedCard(
                        samples = cardSamples,
                        activeMetrics = activeMetrics,
                        showSpeed = showSpeedLine,
                        showRpm = showRpmLine,
                        showThrottle = showThrottleLine,
                        showBrake = showBrakeLine,
                        onToggleSpeed = {
                            if (!showSpeedLine || activeMetrics.size > 1) showSpeedLine = !showSpeedLine
                        },
                        onToggleRpm = {
                            if (!showRpmLine || activeMetrics.size > 1) showRpmLine = !showRpmLine
                        },
                        onToggleThrottle = {
                            if (!showThrottleLine || activeMetrics.size > 1) showThrottleLine = !showThrottleLine
                        },
                        onToggleBrake = {
                            if (!showBrakeLine || activeMetrics.size > 1) showBrakeLine = !showBrakeLine
                        },
                        onSplit = { setPowertrainMergedPersist(false) },
                        activeRangeMode = mode,
                        onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("powertrain_merged" to it) },
                        timeFmt = timeFmt,
                        dateTimeFmt = dateTimeFmt,
                        showRoundOnly = showRoundOnly,
                        chartHeightDp = if (isCompact) 180 else 210,
                        bgCard = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent
                    )
                } else {
                    // 拆分模式：油门&刹车双线合一（0~100%共轴） + 车速 + 转速
                    val pedalCard: @Composable () -> Unit = {
                        val (mode, cardSamples) = resolveCardSamples("pedals")
                        DualMetricCard(
                            cardTitle = "油门 & 刹车",
                            subtitleBadge = "0~100% 共轴",
                            actionLabel = "合并 4 合 1",
                            onAction = { setPowertrainMergedPersist(true) },
                            firstMetric = CurveMetric.THROTTLE,
                            secondMetric = CurveMetric.BRAKE,
                            showFirst = showThrottleLine,
                            showSecond = showBrakeLine,
                            onToggleFirst = {
                                if (!showThrottleLine || showBrakeLine) showThrottleLine = !showThrottleLine
                            },
                            onToggleSecond = {
                                if (!showBrakeLine || showThrottleLine) showBrakeLine = !showBrakeLine
                            },
                            fixedRange = 0f to 100f,
                            samples = cardSamples,
                            activeRangeMode = mode,
                            onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("pedals" to it) },
                            collapsed = "pedals" in collapsedKeys,
                            onToggleCollapse = {
                                collapsedKeys = if ("pedals" in collapsedKeys) collapsedKeys - "pedals" else collapsedKeys + "pedals"
                            },
                            bgCard = bgCard,
                            border = border,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accent = accent
                        )
                    }
                    val speedCard: @Composable () -> Unit = {
                        val (mode, cardSamples) = resolveCardSamples("speed")
                        SingleMetricSparkCard(
                            metric = CurveMetric.SPEED,
                            samples = cardSamples,
                            activeRangeMode = mode,
                            onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("speed" to it) },
                            collapsed = "speed" in collapsedKeys,
                            onToggleCollapse = {
                                collapsedKeys = if ("speed" in collapsedKeys) collapsedKeys - "speed" else collapsedKeys + "speed"
                            },
                            actionLabel = "合并 4 合 1",
                            onAction = { setPowertrainMergedPersist(true) },
                            bgCard = bgCard,
                            border = border,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accent = accent,
                            modifier = if (("speed" !in collapsedKeys) && ("rpm" !in collapsedKeys)) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                        )
                    }
                    val rpmCard: @Composable () -> Unit = {
                        val (mode, cardSamples) = resolveCardSamples("rpm")
                        SingleMetricSparkCard(
                            metric = CurveMetric.RPM,
                            samples = cardSamples,
                            activeRangeMode = mode,
                            onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("rpm" to it) },
                            collapsed = "rpm" in collapsedKeys,
                            onToggleCollapse = {
                                collapsedKeys = if ("rpm" in collapsedKeys) collapsedKeys - "rpm" else collapsedKeys + "rpm"
                            },
                            actionLabel = "合并 4 合 1",
                            onAction = { setPowertrainMergedPersist(true) },
                            bgCard = bgCard,
                            border = border,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accent = accent,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (isCompact) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pedalCard()
                            speedCard()
                            rpmCard()
                        }
                    } else {
                        pedalCard()
                        val bothPowerExpanded = ("speed" !in collapsedKeys) && ("rpm" !in collapsedKeys)
                        val srRowMod = if (bothPowerExpanded) {
                            Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                        val srBoxMod = if (bothPowerExpanded) {
                            Modifier.weight(1f).fillMaxHeight()
                        } else {
                            Modifier.weight(1f)
                        }
                        Row(
                            modifier = srRowMod,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(modifier = srBoxMod) { speedCard() }
                            Box(modifier = srBoxMod) { rpmCard() }
                        }
                    }
                }
            }

            // ===== 2. 辅助卡片区（车内外温度双线合一 + 方向盘 / 油耗 / 流量） =====
            val auxCards = mutableListOf<AuxCurveCardEntry>()
            if (showTempGroup) {
                auxCards += AuxCurveCardEntry("temp_dual") { stretch ->
                    val (mode, cardSamples) = resolveCardSamples("temp_dual")
                    val deltaText = cardSamples.lastOrNull()?.let {
                        val diff = abs(it.cabinTempC - it.outdoorTempC)
                        "温差 ${String.format(Locale.US, "%.1f", diff)}°C"
                    } ?: "°C 共轴"
                    DualMetricCard(
                        cardTitle = "车内外温度",
                        subtitleBadge = deltaText,
                        actionLabel = null,
                        onAction = null,
                        firstMetric = CurveMetric.CABIN_TEMP,
                        secondMetric = CurveMetric.OUTDOOR_TEMP,
                        showFirst = showCabinTempLine,
                        showSecond = showOutdoorTempLine,
                        onToggleFirst = {
                            if (!showCabinTempLine || showOutdoorTempLine) showCabinTempLine = !showCabinTempLine
                        },
                        onToggleSecond = {
                            if (!showOutdoorTempLine || showCabinTempLine) showOutdoorTempLine = !showOutdoorTempLine
                        },
                        fixedRange = null,
                        samples = cardSamples,
                        activeRangeMode = mode,
                        onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("temp_dual" to it) },
                        collapsed = "temp_dual" in collapsedKeys,
                        onToggleCollapse = {
                            collapsedKeys = if ("temp_dual" in collapsedKeys) collapsedKeys - "temp_dual" else collapsedKeys + "temp_dual"
                        },
                        bgCard = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        modifier = if (stretch) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                    )
                }
            }
            if (showSteeringGroup) {
                auxCards += AuxCurveCardEntry("steering") { stretch ->
                    val (mode, cardSamples) = resolveCardSamples("steering")
                    SingleMetricSparkCard(
                        metric = CurveMetric.STEERING,
                        samples = cardSamples,
                        activeRangeMode = mode,
                        onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("steering" to it) },
                        collapsed = "steering" in collapsedKeys,
                        onToggleCollapse = {
                            collapsedKeys = if ("steering" in collapsedKeys) collapsedKeys - "steering" else collapsedKeys + "steering"
                        },
                        bgCard = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        modifier = if (stretch) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                    )
                }
            }
            if (showCoolantGroup) {
                auxCards += AuxCurveCardEntry("coolant") { stretch ->
                    val (mode, cardSamples) = resolveCardSamples("coolant")
                    SingleMetricSparkCard(
                        metric = CurveMetric.COOLANT,
                        samples = cardSamples,
                        activeRangeMode = mode,
                        onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("coolant" to it) },
                        collapsed = "coolant" in collapsedKeys,
                        onToggleCollapse = {
                            collapsedKeys = if ("coolant" in collapsedKeys) collapsedKeys - "coolant" else collapsedKeys + "coolant"
                        },
                        bgCard = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        modifier = if (stretch) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                    )
                }
            }
            if (showTrafficGroup) {
                auxCards += AuxCurveCardEntry("traffic") { stretch ->
                    val (mode, cardSamples) = resolveCardSamples("traffic")
                    SingleMetricSparkCard(
                        metric = CurveMetric.TRAFFIC,
                        samples = cardSamples,
                        activeRangeMode = mode,
                        onSelectRangeMode = { cardRangeOverrides = cardRangeOverrides + ("traffic" to it) },
                        collapsed = "traffic" in collapsedKeys,
                        onToggleCollapse = {
                            collapsedKeys = if ("traffic" in collapsedKeys) collapsedKeys - "traffic" else collapsedKeys + "traffic"
                        },
                        bgCard = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        modifier = if (stretch) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                    )
                }
            }

            if (auxCards.isNotEmpty()) {
                if (isCompact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        auxCards.forEach { it.render(false) }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        auxCards.chunked(2).forEach { pair ->
                            val bothExpanded = pair.size == 2 &&
                                (pair[0].key !in collapsedKeys) &&
                                (pair[1].key !in collapsedKeys)
                            Row(
                                modifier = if (bothExpanded) Modifier.fillMaxWidth().height(IntrinsicSize.Max) else Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(modifier = if (bothExpanded) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)) {
                                    pair[0].render(bothExpanded)
                                }
                                if (pair.size > 1) {
                                    Box(modifier = if (bothExpanded) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)) {
                                        pair[1].render(bothExpanded)
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 动力联动 4 合 1 叠加对比大图：
 * - 同时绘制 车速 / 转速 / 油门 / 刹车（各自归一化到直观区间），一眼看清联动关系
 * - 标题下方内置 4 颗开关胶囊，点一下即可单独显隐某条曲线
 * - 右上角「拆分卡片」一键拆回 车速 / 转速 / 油门&刹车 三张卡片
 */
@Composable
private fun PowertrainMergedCard(
    samples: List<TelemetrySample>,
    activeMetrics: List<CurveMetric>,
    showSpeed: Boolean,
    showRpm: Boolean,
    showThrottle: Boolean,
    showBrake: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleRpm: () -> Unit,
    onToggleThrottle: () -> Unit,
    onToggleBrake: () -> Unit,
    onSplit: () -> Unit,
    activeRangeMode: CardRangeMode,
    onSelectRangeMode: (CardRangeMode) -> Unit,
    timeFmt: SimpleDateFormat,
    dateTimeFmt: SimpleDateFormat,
    showRoundOnly: Boolean,
    chartHeightDp: Int,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val latest = samples.lastOrNull()
    val speedVals = samples.map { it.speedKmh }
    val rpmVals = samples.map { it.rpm }
    val throttleVals = samples.map { it.throttlePercent }
    val brakeVals = samples.map { it.brakePercent }

    val (sMin, sMax) = friendlyRange(CurveMetric.SPEED, speedVals)
    val sMid = (sMin + sMax) * 0.5f
    val (rMin, rMax) = friendlyRange(CurveMetric.RPM, rpmVals)
    val rMid = (rMin + rMax) * 0.5f

    val speedColor = Color(CurveMetric.SPEED.colorHex)
    val rpmColor = Color(CurveMetric.RPM.colorHex)
    val throttleColor = Color(CurveMetric.THROTTLE.colorHex)
    val brakeColor = Color(CurveMetric.BRAKE.colorHex)

    val showUpperBand = showSpeed || showRpm
    val showLowerBand = showThrottle || showBrake
    val upperHeight = if (showLowerBand) (chartHeightDp * 0.60f).toInt().coerceAtLeast(108) else chartHeightDp
    val lowerHeight = if (showUpperBand) (chartHeightDp * 0.40f).toInt().coerceAtLeast(78) else (chartHeightDp * 0.75f).toInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(bgCard)
            .border(1.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 标题行 + 一键拆分按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accent))
                Text("动力联动 · 双区同步", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("上下对齐时间轴", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable { onSplit() }
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text("拆分卡片", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 内置 4 颗子曲线开关胶囊（带实时读数）
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendTogglePill(
                label = "车速",
                valueText = latest?.let { "${it.speedKmh.toInt()} km/h" } ?: "--",
                color = speedColor,
                checked = showSpeed,
                border = border,
                textSecondary = textSecondary,
                onClick = onToggleSpeed
            )
            LegendTogglePill(
                label = "转速",
                valueText = latest?.let { "${it.rpm.toInt()} RPM" } ?: "--",
                color = rpmColor,
                checked = showRpm,
                border = border,
                textSecondary = textSecondary,
                onClick = onToggleRpm
            )
            LegendTogglePill(
                label = "油门",
                valueText = latest?.let { "${it.throttlePercent.toInt()}%" } ?: "--",
                color = throttleColor,
                checked = showThrottle,
                border = border,
                textSecondary = textSecondary,
                onClick = onToggleThrottle
            )
            LegendTogglePill(
                label = "刹车",
                valueText = latest?.let { "${it.brakePercent.toInt()}%" } ?: "--",
                color = brakeColor,
                checked = showBrake,
                border = border,
                textSecondary = textSecondary,
                onClick = onToggleBrake
            )
        }

        // ===== 上区：车速（左轴 km/h） + 发动机转速（右轴 RPM） =====
        if (showUpperBand) {
            Row(
                modifier = Modifier.fillMaxWidth().height(upperHeight.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左轴：车速 km/h
                Column(
                    modifier = Modifier.width(42.dp).fillMaxHeight().padding(end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(if (showSpeed) "${sMax.toInt()}km" else "", color = speedColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(if (showSpeed) "${sMid.toInt()}" else "", color = speedColor.copy(alpha = 0.72f), fontSize = 8.5.sp, maxLines = 1)
                    Text(if (showSpeed) "${sMin.toInt()}" else "", color = textSecondary, fontSize = 8.5.sp, maxLines = 1)
                }
                Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 4f || h <= 4f || samples.size < 2) return@Canvas
                    val padV = 8f
                    val plotH = (h - padV * 2).coerceAtLeast(8f)
                    drawDashedSquareGrid(w, padV, plotH, border.copy(alpha = 0.36f), rows = 4, cols = 8)
                    val slotCount = maxOf(samples.size, 30)
                    val stepX = w / (slotCount - 1)
                    val offsetIdx = (slotCount - samples.size).coerceAtLeast(0)
                    val drawBandLine: (List<Float>, Float, Float, Color, Boolean) -> Unit = { vals, dMin, dMax, col, fill ->
                        val span = (dMax - dMin).coerceAtLeast(1f)
                        val pts = smoothValues(vals).mapIndexed { idx, v ->
                            val norm = ((v - dMin) / span).coerceIn(0f, 1f)
                            Offset((offsetIdx + idx) * stepX, padV + plotH * (1f - norm))
                        }
                        if (pts.size >= 2) {
                            val linePath = buildSafePolylinePath(pts)
                            if (fill) {
                                val fillPath = Path().apply {
                                    addPath(linePath)
                                    lineTo(pts.last().x, padV + plotH)
                                    lineTo(pts.first().x, padV + plotH)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        listOf(col.copy(alpha = 0.22f), col.copy(alpha = 0.02f)),
                                        startY = padV,
                                        endY = padV + plotH
                                    )
                                )
                            }
                            drawPath(linePath, col, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawCircle(col.copy(alpha = 0.25f), radius = 8f, center = pts.last())
                            drawCircle(col, radius = 4.2f, center = pts.last())
                        }
                    }
                    if (showSpeed) drawBandLine(speedVals, sMin, sMax, speedColor, !showRpm)
                    if (showRpm) drawBandLine(rpmVals, rMin, rMax, rpmColor, !showSpeed)
                }
                // 右轴：转速 RPM
                Column(
                    modifier = Modifier.width(42.dp).fillMaxHeight().padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(if (showRpm) "${rMax.toInt()}" else "", color = rpmColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(if (showRpm) "${rMid.toInt()}" else "", color = rpmColor.copy(alpha = 0.72f), fontSize = 8.5.sp, maxLines = 1)
                    Text(if (showRpm) "RPM" else "", color = textSecondary, fontSize = 8.sp, maxLines = 1)
                }
            }
        }

        // ===== 上下分区轻分割条 =====
        if (showUpperBand && showLowerBand) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f).height(0.8.dp).background(border.copy(alpha = 0.75f)))
                Text("踏板开合 0~100%（对齐上方车速/转速）", color = textSecondary, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                Box(modifier = Modifier.weight(1f).height(0.8.dp).background(border.copy(alpha = 0.75f)))
            }
        }

        // ===== 下区：油门 & 刹车（共用 0~100% 实心面积图，一眼看清踩踏时机） =====
        if (showLowerBand) {
            Row(
                modifier = Modifier.fillMaxWidth().height(lowerHeight.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.width(42.dp).fillMaxHeight().padding(end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text("100%", color = textSecondary, fontSize = 8.5.sp, maxLines = 1)
                    Text("50%", color = textSecondary.copy(alpha = 0.72f), fontSize = 8.5.sp, maxLines = 1)
                    Text("0%", color = textSecondary, fontSize = 8.5.sp, maxLines = 1)
                }
                Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 4f || h <= 4f || samples.size < 2) return@Canvas
                    val padV = 6f
                    val plotH = (h - padV * 2).coerceAtLeast(8f)
                    drawDashedSquareGrid(w, padV, plotH, border.copy(alpha = 0.32f), rows = 3, cols = 8)
                    val slotCount = maxOf(samples.size, 30)
                    val stepX = w / (slotCount - 1)
                    val offsetIdx = (slotCount - samples.size).coerceAtLeast(0)
                    val drawPedalArea: (List<Float>, Color) -> Unit = { vals, col ->
                        val pts = smoothValues(vals).mapIndexed { idx, v ->
                            val norm = (v / 100f).coerceIn(0f, 1f)
                            Offset((offsetIdx + idx) * stepX, padV + plotH * (1f - norm))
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
                                    listOf(col.copy(alpha = 0.30f), col.copy(alpha = 0.03f)),
                                    startY = padV,
                                    endY = padV + plotH
                                )
                            )
                            drawPath(linePath, col, style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawCircle(col.copy(alpha = 0.25f), radius = 7f, center = pts.last())
                            drawCircle(col, radius = 3.8f, center = pts.last())
                        }
                    }
                    if (showThrottle) drawPedalArea(throttleVals, throttleColor)
                    if (showBrake) drawPedalArea(brakeVals, brakeColor)
                }
                Spacer(modifier = Modifier.width(42.dp))
            }
        }

        // 底部时间轴 + 独立时段切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (samples.size < 2) "暂无该时段记录"
                else {
                    val startLabel = if (showRoundOnly) timeFmt.format(Date(samples.first().ts)) else dateTimeFmt.format(Date(samples.first().ts))
                    val endLabel = timeFmt.format(Date(samples.last().ts))
                    "$startLabel ~ $endLabel · 竖向对齐对照"
                },
                color = textSecondary,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            RangeChipRow(
                activeRangeMode = activeRangeMode,
                onSelectRangeMode = onSelectRangeMode,
                accentColor = accent,
                border = border,
                textSecondary = textSecondary
            )
        }
    }
}

/**
 * 双线共轴卡片（用于「油门 & 刹车 0~100%」和「车内外温度 °C」）：
 * - 两条曲线共享同一个真实纵轴，变化对比最直观
 * - 卡片内自带两条曲线的显隐开关胶囊
 */
@Composable
private fun DualMetricCard(
    cardTitle: String,
    subtitleBadge: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    firstMetric: CurveMetric,
    secondMetric: CurveMetric,
    showFirst: Boolean,
    showSecond: Boolean,
    onToggleFirst: () -> Unit,
    onToggleSecond: () -> Unit,
    fixedRange: Pair<Float, Float>?,
    samples: List<TelemetrySample>,
    activeRangeMode: CardRangeMode,
    onSelectRangeMode: (CardRangeMode) -> Unit,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    val c1 = Color(firstMetric.colorHex)
    val c2 = Color(secondMetric.colorHex)
    val vals1 = samples.map { it.valueOf(firstMetric) }
    val vals2 = samples.map { it.valueOf(secondMetric) }
    val latest1 = vals1.lastOrNull() ?: 0f
    val latest2 = vals2.lastOrNull() ?: 0f

    val (dynMin, dynMax) = fixedRange ?: run {
        val combined = buildList {
            if (showFirst) addAll(vals1)
            if (showSecond) addAll(vals2)
        }
        val lo = combined.minOrNull() ?: minOf(firstMetric.minVal, secondMetric.minVal)
        val hi = combined.maxOrNull() ?: maxOf(firstMetric.maxVal, secondMetric.maxVal)
        val pad = maxOf(3f, (hi - lo) * 0.18f)
        (lo - pad) to (hi + pad)
    }
    val dynMid = (dynMin + dynMax) * 0.5f

    Column(
        modifier = modifier
            .animateContentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, c1.copy(alpha = if (collapsed) 0.22f else 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = if (collapsed) 9.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (collapsed) 0.dp else 6.dp)
    ) {
        // 标题行
        Row(
            modifier = Modifier.fillMaxWidth().noRippleClickable { onToggleCollapse() },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(c1))
                Text(cardTitle, color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c1.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(subtitleBadge, color = c1, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (actionLabel != null && onAction != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .clickable { onAction() }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(actionLabel, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(if (collapsed) "▾" else "▴", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(180))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // 内置两条曲线开关胶囊
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendTogglePill(
                        label = firstMetric.label,
                        valueText = "${formatMetricValue(firstMetric, latest1)}${firstMetric.unit}",
                        color = c1,
                        checked = showFirst,
                        border = border,
                        textSecondary = textSecondary,
                        onClick = onToggleFirst
                    )
                    LegendTogglePill(
                        label = secondMetric.label,
                        valueText = "${formatMetricValue(secondMetric, latest2)}${secondMetric.unit}",
                        color = c2,
                        checked = showSecond,
                        border = border,
                        textSecondary = textSecondary,
                        onClick = onToggleSecond
                    )
                }

                // 共轴双线画布
                Row(
                    modifier = Modifier.fillMaxWidth().height(114.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.width(38.dp).fillMaxHeight().padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text("${formatMetricValue(firstMetric, dynMax)}${firstMetric.unit}", color = textPrimary.copy(alpha = 0.78f), fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("${formatMetricValue(firstMetric, dynMid)}${firstMetric.unit}", color = textSecondary, fontSize = 8.5.sp, maxLines = 1)
                        Text("${formatMetricValue(firstMetric, dynMin)}${firstMetric.unit}", color = textSecondary, fontSize = 8.5.sp, maxLines = 1)
                    }
                    Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 4f || h <= 4f || samples.size < 2) return@Canvas
                        val padV = 7f
                        val plotH = (h - padV * 2).coerceAtLeast(8f)
                        drawDashedSquareGrid(w, padV, plotH, border.copy(alpha = 0.36f), rows = 4, cols = 8)

                        val span = (dynMax - dynMin).coerceAtLeast(1f)
                        val slotCount = maxOf(samples.size, 30)
                        val stepX = w / (slotCount - 1)
                        val offsetIdx = (slotCount - samples.size).coerceAtLeast(0)
                        val drawSeries: (List<Float>, Color, Boolean) -> Unit = { vals, col, fill ->
                            val pts = smoothValues(vals).mapIndexed { idx, v ->
                                val norm = ((v - dynMin) / span).coerceIn(0f, 1f)
                                Offset((offsetIdx + idx) * stepX, padV + plotH * (1f - norm))
                            }
                            if (pts.size >= 2) {
                                val linePath = buildSafePolylinePath(pts)
                                if (fill) {
                                    val fillPath = Path().apply {
                                        addPath(linePath)
                                        lineTo(pts.last().x, padV + plotH)
                                        lineTo(pts.first().x, padV + plotH)
                                        close()
                                    }
                                    drawPath(
                                        path = fillPath,
                                        brush = Brush.verticalGradient(
                                            listOf(col.copy(alpha = 0.24f), col.copy(alpha = 0.03f)),
                                            startY = padV,
                                            endY = padV + plotH
                                        )
                                    )
                                }
                                drawPath(linePath, col, style = Stroke(width = 4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                drawCircle(col.copy(alpha = 0.28f), radius = 9.5f, center = pts.last())
                                drawCircle(col, radius = 5.0f, center = pts.last())
                            }
                        }
                        if (showFirst) drawSeries(vals1, c1, true)
                        if (showSecond) drawSeries(vals2, c2, true)
                    }
                }

                // 时间戳刻度栏（起点 / 中点 / 当前）
                if (samples.size >= 2) {
                    val tsFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 38.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tsFmt.format(Date(samples.first().ts)), color = textSecondary, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                        Text(tsFmt.format(Date(samples[samples.size / 2].ts)), color = textSecondary.copy(alpha = 0.8f), fontSize = 9.sp)
                        Text(tsFmt.format(Date(samples.last().ts)), color = textPrimary.copy(alpha = 0.78f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // 底部区间 + 独立时间切换
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val summary = if (samples.size < 2) "暂无该时段记录" else {
                        val n1 = firstMetric.label.take(2)
                        val n2 = secondMetric.label.take(2)
                        "峰 $n1 ${formatMetricValue(firstMetric, vals1.maxOrNull() ?: 0f)}${firstMetric.unit} · $n2 ${formatMetricValue(secondMetric, vals2.maxOrNull() ?: 0f)}${secondMetric.unit}"
                    }
                    Text(summary, color = textSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    RangeChipRow(
                        activeRangeMode = activeRangeMode,
                        onSelectRangeMode = onSelectRangeMode,
                        accentColor = c1,
                        border = border,
                        textSecondary = textSecondary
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
    accent: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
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
        Row(
            modifier = Modifier.fillMaxWidth().noRippleClickable { onToggleCollapse() },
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
                if (actionLabel != null && onAction != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .clickable { onAction() }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(actionLabel, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "${formatMetricValue(metric, curVal)} ${metric.unit}",
                    color = c,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(if (collapsed) "▾" else "▴", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(180))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        drawDashedSquareGrid(w, padV, plotH, border.copy(alpha = 0.36f), rows = 4, cols = 8)

                        val span = (dynMax - dynMin).coerceAtLeast(1f)
                        val slotCount = maxOf(values.size, 30)
                        val stepX = w / (slotCount - 1)
                        val offsetIdx = (slotCount - values.size).coerceAtLeast(0)
                        val pts = smoothValues(values).mapIndexed { idx, v ->
                            val norm = ((v - dynMin) / span).coerceIn(0f, 1f)
                            Offset((offsetIdx + idx) * stepX, padV + plotH * (1f - norm))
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
                                    listOf(c.copy(alpha = 0.26f), c.copy(alpha = 0.02f)),
                                    startY = padV,
                                    endY = padV + plotH
                                )
                            )
                            drawPath(linePath, c, style = Stroke(width = 4.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawCircle(c.copy(alpha = 0.25f), radius = 8.5f, center = pts.last())
                            drawCircle(c, radius = 4.4f, center = pts.last())
                        }
                    }
                }
                if (samples.size >= 2) {
                    val tsFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 28.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tsFmt.format(Date(samples.first().ts)), color = textSecondary, fontSize = 8.5.sp)
                        Text(tsFmt.format(Date(samples.last().ts)), color = textPrimary.copy(alpha = 0.72f), fontSize = 8.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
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
                    RangeChipRow(
                        activeRangeMode = activeRangeMode,
                        onSelectRangeMode = onSelectRangeMode,
                        accentColor = c,
                        border = border,
                        textSecondary = textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendTogglePill(
    label: String,
    valueText: String,
    color: Color,
    checked: Boolean,
    border: Color,
    textSecondary: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (checked) color.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (checked) color else border.copy(alpha = 0.75f), RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (checked) color else textSecondary.copy(alpha = 0.35f))
        )
        Text(
            "$label $valueText",
            color = if (checked) color else textSecondary,
            fontSize = 10.5.sp,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun RangeChipRow(
    activeRangeMode: CardRangeMode,
    onSelectRangeMode: (CardRangeMode) -> Unit,
    accentColor: Color,
    border: Color,
    textSecondary: Color
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        CardRangeMode.values().forEach { mode ->
            val on = mode == activeRangeMode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) accentColor.copy(alpha = 0.20f) else Color.Transparent)
                    .border(1.dp, if (on) accentColor else border.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .clickable { onSelectRangeMode(mode) }
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = mode.label,
                    color = if (on) accentColor else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

private fun friendlyRange(metric: CurveMetric, values: List<Float>): Pair<Float, Float> {
    val lo = values.minOrNull() ?: metric.minVal
    val hi = values.maxOrNull() ?: metric.maxVal
    return when (metric) {
        CurveMetric.SPEED -> 0f to maxOf(60f, hi * 1.15f)
        CurveMetric.THROTTLE, CurveMetric.BRAKE -> 0f to 100f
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
    CurveMetric.TRAFFIC -> when {
        v < 10f -> "网络空闲"
        v < 200f -> "正常联网"
        else -> "高速下载"
    }
}

private fun formatMetricValue(metric: CurveMetric, v: Float): String {
    return when (metric) {
        CurveMetric.CABIN_TEMP, CurveMetric.OUTDOOR_TEMP, CurveMetric.COOLANT -> String.format(Locale.US, "%.1f", v)
        else -> v.toInt().toString()
    }
}

/** 轻量三点滑动平均，去除抖动毛刺同时保留首尾真实读数 */
private fun smoothValues(vals: List<Float>): List<Float> {
    if (vals.size < 3) return vals
    val out = ArrayList<Float>(vals.size)
    out.add(vals.first())
    for (i in 1 until vals.lastIndex) {
        out.add(vals[i - 1] * 0.22f + vals[i] * 0.56f + vals[i + 1] * 0.22f)
    }
    out.add(vals.last())
    return out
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

private class AuxCurveCardEntry(val key: String, val render: @Composable (Boolean) -> Unit)


private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDashedSquareGrid(
    w: Float,
    padV: Float,
    plotH: Float,
    color: Color,
    rows: Int = 4,
    cols: Int = 8
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
    for (r in 0..rows) {
        val y = padV + plotH * (r.toFloat() / rows)
        drawLine(color, Offset(0f, y), Offset(w, y), 0.9f, pathEffect = dash)
    }
    for (c in 0..cols) {
        val x = w * (c.toFloat() / cols)
        drawLine(color, Offset(x, padV), Offset(x, padV + plotH), 0.8f, pathEffect = dash)
    }
}
