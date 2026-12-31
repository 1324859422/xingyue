package com.xingyuel.cockpit.ui

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AutomationEngine
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class HeadUnitSysStats(
    val usedRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val ramPct: Int = 0,
    val usedStorageGb: Float = 0f,
    val totalStorageGb: Float = 0f,
    val storagePct: Int = 0,
    val cpuFreqMhz: Int? = null,
    val cpuTempC: Float? = null,
    val rxKbps: Float = 0f,
    val txKbps: Float = 0f,
    val uptimeText: String = "--"
)

/**
 * V15.24 实时监控台（两横排全景布局）：
 * - 第一横排（整行全宽「车辆工况」）：
 *   - 左半边：实时车速 + 发动机转速 + 分段式 LED 运动油门/刹车踏板深度条
 *   - 右半边：顶部方向盘实时转角建模 Canvas + 底部 3 格核心辅助工况（车内外温、油量续航、机油油耗）
 * - 第二横排（左右并列）：
 *   - 左卡：四轮胎压监测 (TPMS)
 *   - 右卡：8155 车机系统资源检测（RAM、存储、CPU、温度、网速、开机时长 + 一键清内存）
 */
@Composable
fun LiveMonitorScreen(
    snapshot: VehicleSnapshot,
    simDriving: Boolean = false,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onSelectDetail: (MonitorDetailKind) -> Unit = {},
    onToggleFrontDefrost: (Boolean) -> Unit = {},
    onToggleRearDefrost: () -> Unit = {},
    onSetDriverSeatHeat: (Int) -> Unit = {},
    onSetDriverSeatVent: (Int) -> Unit = {},
    onSetPassSeatHeat: (Int) -> Unit = {},
    onTrunkAction: (String) -> Unit = {},
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    var sysStats by remember { mutableStateOf(readHeadUnitStats(context, 0f, 0f)) }

    LaunchedEffect(Unit) {
        var prevRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        var prevTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        while (true) {
            delay(1000)
            val nowRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            val nowTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            val rxKbps = (nowRx - prevRx).coerceAtLeast(0L) / 1024f
            val txKbps = (nowTx - prevTx).coerceAtLeast(0L) / 1024f
            prevRx = nowRx
            prevTx = nowTx
            sysStats = readHeadUnitStats(context, rxKbps, txKbps)
        }
    }

    val isCompact = LocalCompactLayout.current
    val autoStatus by AutomationEngine.status.collectAsState()
    var livePopup by remember { mutableStateOf(CarZonePopup.NONE) }
    var liveFrontDefrost by remember { mutableStateOf(false) }
    // V16.53 驾驶动态进度条 6 种帅气样式：0=方格条, 1=平滑条, 2=斜切机甲, 3=蜂窝矩阵, 4=阶梯均衡, 5=霓虹脉冲
    val monitorUiPrefs = remember(context) { context.getSharedPreferences("binz_monitor_ui", Context.MODE_PRIVATE) }
    val barStyleLabels = remember {
        listOf("▦ 方格条", "▬ 平滑条", "⚡ 斜切机甲", "⬡ 蜂窝矩阵", "▥ 阶梯均衡", "◈ 霓虹脉冲")
    }
    var barStyle by remember {
        val initial = if (monitorUiPrefs.contains("bar_style")) {
            monitorUiPrefs.getInt("bar_style", 0).coerceIn(0, barStyleLabels.lastIndex)
        } else {
            if (monitorUiPrefs.getBoolean("use_segmented_bars", true)) 0 else 1
        }
        mutableIntStateOf(initial)
    }
    // V15.84 多种动态反馈样式：0=赛博流光, 1=能量波纹, 2=竞速拖尾, 3=极简呼吸
    var fxStyle by remember { mutableIntStateOf(monitorUiPrefs.getInt("fx_style", 0)) }
    val fxLabels = remember { listOf("⚡ 赛博流光", "🌊 能量波纹", "🔥 竞速拖尾", "✦ 极简呼吸") }

    // V15.70 无框扁平化重构（按实车反馈 36053.jpg 去掉嵌套蓝框，清晰呼吸感）：
    // 左列：实时车速 | 发动机转速 → 整行油门开合 → 整行刹车深度
    // 右列：转向角实时建模（与左列等高对齐）
    // 下排：油量与续航 | 机油与油耗 | 车内 / 车外 三等宽 + 2021星越L实车传感器快览条
    val drivingMetricsBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val spd = snapshot.speedKmh ?: 0
            val rpm = snapshot.rpm ?: 0
            val accel = (snapshot.accelPercent?.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 100f)
            val brake = (snapshot.brakePercent?.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 100f)
            val isDarkSurface = (bgPanel.red * 0.299f + bgPanel.green * 0.587f + bgPanel.blue * 0.114f) < 0.48f
            val speedTextColor = if (isDarkSurface) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
            val rpmTextColor = if (isDarkSurface) Color(0xFFA5B4FC) else Color(0xFF4F46E5)
            val accelColor = if (isDarkSurface) Color(0xFF34D399) else Color(0xFF059669)
            val brakeColor = if (isDarkSurface) Color(0xFFF87171) else Color(0xFFDC2626)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgPanel)
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.SPEED) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("实时车速", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("建模 ↗", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$spd", color = speedTextColor, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                        Text("km/h", color = textSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    DynamicMetricBar((spd / 160f).coerceIn(0f, 1f), Color(0xFF3B82F6), Color(0xFF06B6D4), bgCard, segments = 16, heightDp = 10, barStyle = barStyle, fxStyle = fxStyle)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgPanel)
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.RPM) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("发动机转速", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("曲线 ↗", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$rpm", color = rpmTextColor, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                        Text("RPM", color = textSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    DynamicMetricBar((rpm / 6000f).coerceIn(0f, 1f), Color(0xFF6366F1), Color(0xFFEC4899), bgCard, segments = 16, heightDp = 10, barStyle = barStyle, fxStyle = fxStyle)
                }
            }

            // 整行油门开合
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgPanel)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.PEDALS) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accelColor))
                        Text("油门开合", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("${accel.toInt()}%", color = accelColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                DynamicMetricBar(accel / 100f, Color(0xFF10B981), Color(0xFF059669), bgCard, segments = 24, heightDp = 11, barStyle = barStyle, fxStyle = fxStyle)
            }

            // 整行刹车深度
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgPanel)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.PEDALS) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(brakeColor))
                        Text("刹车深度", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("${brake.toInt()}%", color = brakeColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                DynamicMetricBar(brake / 100f, Color(0xFFF97316), Color(0xFFDC2626), bgCard, segments = 24, heightDp = 11, barStyle = barStyle, fxStyle = fxStyle)
            }
        }
    }

    val statusStripBlock: @Composable () -> Unit = {
        val inTemp = snapshot.indoorTempC?.let { String.format("%.1f°C", it) } ?: "--"
        val outTemp = snapshot.ambientTempC?.let { String.format("%.1f°C", it) } ?: "--"
        val fuelPctText = "${snapshot.fuelPercent.toInt()}%"
        val rangeSub = snapshot.rangeKm?.let { "续航 $it km" } ?: "剩余 ${String.format("%.1f", snapshot.fuelLiters)} L"
        val oilValText = snapshot.oilLevelPct?.let { "$it%" } ?: "--"
        val avgFuelSub = snapshot.avgFuelL100?.let { "综合 ${String.format("%.1f", it)} L/100km" } ?: "等待行车数据"

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgPanel)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.FUEL) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("油量与续航", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("↗", color = Color(0xFFEA580C), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Text(fuelPctText, color = Color(0xFFEA580C), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(rangeSub, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgPanel)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.OIL_FUEL) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("机油与油耗", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("↗", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Text(oilValText, color = accent, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(avgFuelSub, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgPanel)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.TEMP) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("车内 / 车外", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("↗", color = Color(0xFF059669), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Text(inTemp, color = Color(0xFF059669), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text("车外 $outTemp", color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        // 2021款星越L 至尊版 · 实车扩展接口快览胶囊条（电瓶电压 / 水温 / 总里程 / 保养余程）
        val voltText = snapshot.voltage?.let { String.format(java.util.Locale.US, "%.1fV", it) } ?: "--"
        val coolantText = snapshot.coolantC?.let { "${it}°C" } ?: "--"
        val odoText = snapshot.odoKm?.let { "${it} km" } ?: "--"
        val maintText = when {
            snapshot.maintKm != null && snapshot.maintDays != null -> "${snapshot.maintKm}km / ${snapshot.maintDays}天"
            snapshot.maintKm != null -> "${snapshot.maintKm}km"
            snapshot.maintDays != null -> "${snapshot.maintDays}天"
            else -> "--"
        }
        val voltWarn = (snapshot.voltage ?: 14f) < 11.8f
        val coolantWarn = (snapshot.coolantC ?: 90) >= 105
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgPanel)
                .border(1.dp, border.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("电瓶电压", voltText, if (voltWarn) Color(0xFFEF4444) else Color(0xFF22C55E)),
                Triple("冷却水温", coolantText, if (coolantWarn) Color(0xFFEF4444) else Color(0xFF38BDF8)),
                Triple("总里程", odoText, accent),
                Triple("保养余程", maintText, Color(0xFFF59E0B))
            ).forEach { (lbl, valStr, dotCol) ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(dotCol))
                        Text(lbl, color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    Text(valStr, color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    val tpmsPanel: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(16.dp))
                .background(bgPanel)
                .bubbleClickable { onSelectDetail(MonitorDetailKind.TPMS) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            val hasRealTpms = snapshot.tpmsFlBar != null || snapshot.tpmsFrBar != null || snapshot.tpmsRlBar != null || snapshot.tpmsRrBar != null
            val tpmsBadgeText = when {
                snapshot.tpmsIsLive -> "● 实时胎压 ↗"
                hasRealTpms -> "上次记录 ↗"
                simDriving -> "模拟正常 ↗"
                else -> "行驶后唤醒 ↗"
            }
            val tpmsBadgeColor = when {
                snapshot.tpmsIsLive -> Color(0xFF059669)
                hasRealTpms -> Color(0xFFF59E0B)
                else -> accent
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("四轮胎压监测", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(tpmsBadgeText, color = tpmsBadgeColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
            fun tireEffBar(v: Float?, simDefault: Float): Float? = v ?: if (simDriving) simDefault else null
            fun tireStatusColor(bar: Float?): Color = when {
                bar == null -> textSecondary
                bar < 2.00f || bar > 2.80f -> Color(0xFFDC2626)
                bar < 2.20f || bar > 2.60f -> Color(0xFFF59E0B)
                else -> Color(0xFF059669)
            }
            fun tireStatusTag(bar: Float?): String = when {
                bar == null -> "待唤醒"
                bar < 2.00f -> "低压告警"
                bar > 2.80f -> "高压告警"
                bar < 2.20f -> "偏低"
                bar > 2.60f -> "偏高"
                else -> "正常"
            }
            fun fmtTireTemp(t: Int?): String = t?.let { "${it}°C" } ?: if (simDriving) "12°C" else "--°C"
            val flVal = tireEffBar(snapshot.tpmsFlBar, 2.43f)
            val frVal = tireEffBar(snapshot.tpmsFrBar, 2.38f)
            val rlVal = tireEffBar(snapshot.tpmsRlBar, 2.36f)
            val rrVal = tireEffBar(snapshot.tpmsRrBar, 2.36f)

            @Composable
            fun TireCell(wName: String, wVal: Float?, wTemp: String, modifier: Modifier) {
                val wBar = wVal?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "--"
                val tCol = tireStatusColor(wVal)
                val tTag = tireStatusTag(wVal)
                Column(
                    modifier = modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (wVal != null) tCol.copy(alpha = 0.08f) else bgCard)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(tCol))
                        Text(wName, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            if (wVal == null) tTag else "$wTemp · $tTag",
                            color = if (tTag == "低压告警" || tTag == "高压告警") tCol else textSecondary,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(wBar, color = tCol, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            if (wVal != null) Text("bar", color = textSecondary, fontSize = 8.5.sp, modifier = Modifier.padding(bottom = 1.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TireCell("左前 FL", flVal, fmtTireTemp(snapshot.tpmsFlTempC), Modifier.fillMaxWidth())
                    TireCell("左后 RL", rlVal, fmtTireTemp(snapshot.tpmsRlTempC), Modifier.fillMaxWidth())
                }
                // V15.72 迷你俯视底盘与四轮实时着色建模
                Box(modifier = Modifier.width(68.dp).height(112.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val bodyW = size.width * 0.54f
                        val bodyH = size.height * 0.88f
                        val bx = (size.width - bodyW) / 2f
                        val by = (size.height - bodyH) / 2f
                        val tireW = 9.dp.toPx()
                        val tireH = 22.dp.toPx()
                        val frontY = by + bodyH * 0.22f
                        val rearY = by + bodyH * 0.78f

                        // 车身底盘轮廓
                        drawRoundRect(
                            color = accent.copy(alpha = 0.14f),
                            topLeft = Offset(bx, by),
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        )
                        drawRoundRect(
                            color = accent.copy(alpha = 0.45f),
                            topLeft = Offset(bx, by),
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                        // 天窗与中轴线装饰
                        drawRoundRect(
                            color = accent.copy(alpha = 0.12f),
                            topLeft = Offset(bx + 6.dp.toPx(), by + bodyH * 0.30f),
                            size = Size(bodyW - 12.dp.toPx(), bodyH * 0.36f),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                        )
                        drawLine(
                            color = accent.copy(alpha = 0.28f),
                            start = Offset(cx, frontY),
                            end = Offset(cx, rearY),
                            strokeWidth = 1.dp.toPx()
                        )
                        // 四轮按胎压状态着色
                        val wheels = listOf(
                            Triple(bx - tireW - 2.dp.toPx(), frontY - tireH / 2f, tireStatusColor(flVal)),
                            Triple(bx + bodyW + 2.dp.toPx(), frontY - tireH / 2f, tireStatusColor(frVal)),
                            Triple(bx - tireW - 2.dp.toPx(), rearY - tireH / 2f, tireStatusColor(rlVal)),
                            Triple(bx + bodyW + 2.dp.toPx(), rearY - tireH / 2f, tireStatusColor(rrVal))
                        )
                        wheels.forEach { (wx, wy, col) ->
                            drawRoundRect(
                                color = col.copy(alpha = 0.85f),
                                topLeft = Offset(wx, wy),
                                size = Size(tireW, tireH),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TireCell("右前 FR", frVal, fmtTireTemp(snapshot.tpmsFrTempC), Modifier.fillMaxWidth())
                    TireCell("右后 RR", rrVal, fmtTireTemp(snapshot.tpmsRrTempC), Modifier.fillMaxWidth())
                }
            }
        }
    }

    val resourcePanel: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(16.dp))
                .background(bgPanel)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("设备健康监测", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${Build.MODEL} · Android ${Build.VERSION.RELEASE}", color = textSecondary, fontSize = 9.5.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable {
                            val freedMb = cleanHeadUnitMemory(context)
                            sysStats = readHeadUnitStats(context, sysStats.rxKbps, sysStats.txKbps)
                            onToast(if (freedMb > 0) "已触发内存回收，释放约 ${freedMb}MB" else "已完成后台内存整理，当前运行流畅")
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("一键清内存", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            val ramColor = when {
                sysStats.ramPct >= 85 -> Color(0xFFDC2626)
                sysStats.ramPct >= 68 -> Color(0xFFF59E0B)
                else -> Color(0xFF059669)
            }
            val stColor = if (sysStats.storagePct >= 85) Color(0xFFDC2626) else Color(0xFF2563EB)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("运行内存", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Text("${sysStats.ramPct}%", color = ramColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(sysStats.ramPct / 100f, ramColor, bgPanel, heightDp = 6)
                    Text(
                        "${String.format("%.1f", sysStats.usedRamMb / 1024f)} / ${String.format("%.1f", sysStats.totalRamMb / 1024f)} GB",
                        color = textSecondary,
                        fontSize = 9.5.sp,
                        maxLines = 1
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("可用存储", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Text("${sysStats.storagePct}%", color = stColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(sysStats.storagePct / 100f, stColor, bgPanel, heightDp = 6)
                    Text(
                        "${String.format("%.0f", sysStats.usedStorageGb)} / ${String.format("%.0f", sysStats.totalStorageGb)} GB",
                        color = textSecondary,
                        fontSize = 9.5.sp,
                        maxLines = 1
                    )
                }
            }

            val cpuText = sysStats.cpuFreqMhz?.let { "${it}MHz" } ?: "${Runtime.getRuntime().availableProcessors()}核"
            val tempText = sysStats.cpuTempC?.let { String.format("%.1f°C", it) } ?: "--"
            val netText = "↓${formatSpeed(sysStats.rxKbps)} ↑${formatSpeed(sysStats.txKbps)}"
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonitorMiniTile("CPU", cpuText, Color(0xFF5856D6), bgCard, Color.Transparent, textSecondary, Modifier.weight(1f))
                MonitorMiniTile("温度", tempText, Color(0xFFEA580C), bgCard, Color.Transparent, textSecondary, Modifier.weight(0.95f))
                MonitorMiniTile("网速", netText, Color(0xFF0284C7), bgCard, Color.Transparent, textSecondary, Modifier.weight(1.25f))
                MonitorMiniTile("开机", sysStats.uptimeText, Color(0xFF059669), bgCard, Color.Transparent, textSecondary, Modifier.weight(1f))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiveCar3DStudioStage(
                snapshot = snapshot,
                vhal = autoStatus.latestVhal,
                frontDefrostOn = liveFrontDefrost,
                bgPanel = bgPanel,
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onToggleFrontDefrost = {
                    val next = !liveFrontDefrost
                    liveFrontDefrost = next
                    onToggleFrontDefrost(next)
                },
                onToggleRearDefrost = onToggleRearDefrost,
                onOpenSeatPanel = { livePopup = CarZonePopup.SEAT },
                onOpenTrunkPanel = { livePopup = CarZonePopup.TRUNK }
            )

            // 简洁标题行（去掉嵌套外框边框）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (snapshot.ecarxAvailable) Color(0xFF059669) else Color(0xFFEF4444)))
                    Text("核心驾驶动态", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    val openBarStyleMenu: () -> Unit = {
                        FloatingCapsuleBus.show(
                            FloatingCapsuleMenu.DrivingBarStyleMenu(
                                barStyle = barStyle,
                                barLabels = barStyleLabels,
                                onSelectBar = { idx ->
                                    barStyle = idx
                                    monitorUiPrefs.edit().putInt("bar_style", idx).apply()
                                },
                                fxStyle = fxStyle,
                                fxLabels = fxLabels,
                                onSelectFx = { idx ->
                                    fxStyle = idx
                                    monitorUiPrefs.edit().putInt("fx_style", idx).apply()
                                }
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .bubbleClickable(onClick = openBarStyleMenu)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "${fxLabels[fxStyle.coerceIn(0, fxLabels.lastIndex)]} ▾",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(bgPanel)
                            .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .bubbleClickable(onClick = openBarStyleMenu)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(accent))
                            Text(
                                "${barStyleLabels[barStyle.coerceIn(0, barStyleLabels.lastIndex)]} ▾",
                                color = textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("挡位 ${snapshot.gear}", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // 第一排：左列(车速/转速 + 整行油门 + 整行刹车) | 右列(转向角实时建模，等高对齐)
            if (isCompact) {
                drivingMetricsBlock(Modifier.fillMaxWidth())
                SteeringWheelLiveCard(
                    angleDeg = snapshot.steeringAngleRaw ?: 0f,
                    bgCard = bgPanel,
                    bgPanel = bgCard,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.STEERING) }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    drivingMetricsBlock(Modifier.weight(1.12f))
                    SteeringWheelLiveCard(
                        angleDeg = snapshot.steeringAngleRaw ?: 0f,
                        bgCard = bgPanel,
                        bgPanel = bgCard,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        modifier = Modifier
                            .weight(0.88f)
                            .fillMaxHeight()
                            .bubbleClickable { onSelectDetail(MonitorDetailKind.STEERING) }
                    )
                }
            }

            // 第二排：油量与续航 | 机油与油耗 | 车内 / 车外 三等宽
            statusStripBlock()

            // 第三排：对称健康监测（四轮胎压 + 设备健康）
            if (isCompact) {
                tpmsPanel(Modifier.fillMaxWidth())
                resourcePanel(Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    tpmsPanel(Modifier.weight(1f).fillMaxHeight())
                    resourcePanel(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // 车内3D透视点击渐显控制浮层（纯应用内 Compose 浮层，无 Dialog）
        AnimatedVisibility(
            visible = livePopup != CarZonePopup.NONE,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .noRippleClickable { livePopup = CarZonePopup.NONE },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bgPanel)
                        .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .noRippleClickable {}
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (livePopup == CarZonePopup.SEAT) "棕白真皮座椅 · 快捷控制" else "电动后备箱 · 快捷控制",
                            color = textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable { livePopup = CarZonePopup.NONE }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("收起", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (livePopup == CarZonePopup.SEAT) {
                        LiveSeatLevelRow("主驾座椅加热", snapshot.driverSeatHeat, ::heatLevelColor, accent, bgCard, border, textPrimary, textSecondary, onSetDriverSeatHeat)
                        LiveSeatLevelRow("主驾座椅通风", snapshot.driverSeatVent, ::ventLevelColor, accent, bgCard, border, textPrimary, textSecondary, onSetDriverSeatVent)
                        LiveSeatLevelRow("副驾座椅加热", snapshot.passengerSeatHeat, ::heatLevelColor, accent, bgCard, border, textPrimary, textSecondary, onSetPassSeatHeat)
                    } else if (livePopup == CarZonePopup.TRUNK) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                Triple("▲", "打开", accent),
                                Triple("■", "急停", Color(0xFFEF4444)),
                                Triple("▼", "关闭", Color(0xFF64748B))
                            ).forEach { (glyph, lbl, col) ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(col.copy(alpha = 0.24f), col.copy(alpha = 0.11f))
                                            )
                                        )
                                        .border(1.2.dp, col.copy(alpha = 0.62f), RoundedCornerShape(13.dp))
                                        .bubbleClickable {
                                            livePopup = CarZonePopup.NONE
                                            onTrunkAction(lbl)
                                        },
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(glyph, color = col, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                    Text(lbl, color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun applyBarFxColor(
    baseColor: Color,
    t: Float,
    phase: Float,
    fxStyle: Int,
    isPeak: Boolean = false
): Color = when (fxStyle) {
    0 -> { // 赛博流光：扫光高亮
        val d = kotlin.math.abs(t - phase)
        if (d < 0.17f) lerpColor(baseColor, Color.White, (1f - d / 0.17f) * 0.45f) else baseColor
    }
    1 -> { // 能量波纹：连续波浪明暗
        val wave = kotlin.math.sin((t * 6.283f) - (phase * 6.283f)).toFloat() * 0.5f + 0.5f
        lerpColor(baseColor, Color.White, wave * 0.28f)
    }
    2 -> { // 竞速拖尾：峰值锁白
        if (isPeak) Color.White else baseColor
    }
    else -> { // 极简呼吸：柔和呼吸光感
        val breath = kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f
        baseColor.copy(alpha = (0.72f + breath * 0.28f).coerceIn(0f, 1f))
    }
}

private fun applyBarIdleBoost(
    trackColor: Color,
    activeStart: Color,
    t: Float,
    phase: Float,
    fxStyle: Int
): Color {
    val boost = when (fxStyle) {
        0 -> {
            val d = kotlin.math.abs(t - phase)
            if (d < 0.14f) (1f - d / 0.14f) * 0.20f else 0f
        }
        1 -> (kotlin.math.sin((t * 6.283f) - (phase * 6.283f)).toFloat() * 0.5f + 0.5f) * 0.13f
        else -> 0f
    }
    return if (boost > 0f) lerpColor(trackColor, activeStart, boost) else trackColor
}

@Composable
private fun DynamicMetricBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    segments: Int = 20,
    heightDp: Int = 11,
    barStyle: Int = 0,
    fxStyle: Int = 0
) {
    when (barStyle) {
        1 -> SmoothFxBar(fraction, activeStart, activeEnd, trackColor, (heightDp - 2).coerceAtLeast(6), fxStyle)
        2 -> SlantedMechaBar(fraction, activeStart, activeEnd, trackColor, segments, heightDp, fxStyle)
        3 -> DualRowMatrixBar(fraction, activeStart, activeEnd, trackColor, segments, heightDp, fxStyle)
        4 -> SteppedEqBar(fraction, activeStart, activeEnd, trackColor, segments, heightDp, fxStyle)
        5 -> NeonPulseBar(fraction, activeStart, activeEnd, trackColor, heightDp, fxStyle)
        else -> SegmentedSportBar(fraction, activeStart, activeEnd, trackColor, segments, heightDp, fxStyle)
    }
}

/**
 * 样式1：流线平滑条（支持全部 4 种动态效果 + 竞速拖尾峰值标尺）
 */
@Composable
private fun SmoothFxBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    heightDp: Int,
    fxStyle: Int
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "smooth_fx_bar"
    )
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) peakHold = clamped else { kotlinx.coroutines.delay(450L); peakHold = clamped }
    }
    val animPeak by animateFloatAsState(peakHold, tween(550), label = "smooth_fx_peak")
    val inf = rememberInfiniteTransition(label = "smooth_fx_inf")
    val phase by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (fxStyle == 2) 1200 else if (fxStyle == 3) 2600 else 1600, easing = LinearEasing), RepeatMode.Restart),
        label = "smooth_fx_p"
    )
    Canvas(modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = r)
        val fillW = (size.width * animFraction).coerceAtLeast(0f)
        if (fxStyle == 2 && animPeak > animFraction + 0.01f) {
            val peakX = if (size.width > 4f) (size.width * animPeak).coerceIn(4f, size.width) else 0f
            drawRoundRect(
                color = activeEnd.copy(alpha = 0.25f),
                topLeft = Offset(fillW, 0f),
                size = Size((peakX - fillW).coerceAtLeast(2f), size.height),
                cornerRadius = r
            )
            drawRoundRect(
                color = activeEnd.copy(alpha = 0.9f),
                topLeft = Offset((peakX - 3.dp.toPx()).coerceAtLeast(0f), 0f),
                size = Size(3.dp.toPx(), size.height),
                cornerRadius = r
            )
        }
        if (fillW > 2f) {
            val baseAlpha = if (fxStyle == 3) 0.72f + (kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f) * 0.28f else 1f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(activeStart.copy(alpha = baseAlpha), activeEnd.copy(alpha = baseAlpha)), 0f, fillW.coerceAtLeast(4f)),
                size = Size(fillW, size.height),
                cornerRadius = r
            )
            if (fxStyle == 0) {
                val sweepX = (fillW * phase).coerceIn(0f, fillW)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f),
                    topLeft = Offset((sweepX - 18.dp.toPx()).coerceAtLeast(0f), 0f),
                    size = Size(18.dp.toPx().coerceAtMost(fillW), size.height),
                    cornerRadius = r
                )
            } else if (fxStyle == 1) {
                val waveAlpha = 0.16f + (kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f) * 0.22f
                drawRoundRect(
                    color = Color.White.copy(alpha = waveAlpha),
                    size = Size(fillW, size.height * 0.45f),
                    cornerRadius = r
                )
            }
        }
    }
}

/**
 * 样式2：斜切机甲能量条（超跑平行四边形分段 + 全部4种动态效果）
 */
@Composable
private fun SlantedMechaBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    segments: Int,
    heightDp: Int,
    fxStyle: Int
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "mecha_bar"
    )
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) peakHold = clamped else { kotlinx.coroutines.delay(450L); peakHold = clamped }
    }
    val animPeak by animateFloatAsState(peakHold, tween(520), label = "mecha_peak")
    val inf = rememberInfiniteTransition(label = "mecha_fx")
    val phase by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (fxStyle == 2) 1200 else if (fxStyle == 3) 2600 else 1500, easing = LinearEasing), RepeatMode.Restart),
        label = "mecha_p"
    )

    Canvas(modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
        val skew = size.height * 0.42f
        val gap = 2.5.dp.toPx()
        val usableW = (size.width - skew).coerceAtLeast(10f)
        val segW = ((usableW - gap * (segments - 1)) / segments).coerceAtLeast(2f)
        val activeFloat = animFraction * segments
        val peakIdx = (animPeak * segments).toInt().coerceIn(0, segments - 1)

        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val t = if (segments <= 1) 1f else i.toFloat() / (segments - 1)
            val segColor = lerpColor(activeStart, activeEnd, t)
            val fillAlpha = when {
                i + 1 <= activeFloat -> 1f
                i < activeFloat -> (activeFloat - i).coerceIn(0.25f, 1f)
                else -> 0f
            }
            val path = Path().apply {
                moveTo(x + skew, 0f)
                lineTo(x + skew + segW, 0f)
                lineTo(x + segW, size.height)
                lineTo(x, size.height)
                close()
            }
            drawPath(path, color = applyBarIdleBoost(trackColor, activeStart, t, phase, fxStyle))
            if (fillAlpha > 0f) {
                val col = applyBarFxColor(segColor, t, phase, fxStyle, isPeak = (i == peakIdx && animPeak > 0.04f))
                drawPath(path, color = if (fxStyle == 3) col else col.copy(alpha = fillAlpha))
            } else if (fxStyle == 2 && i == peakIdx && animPeak > 0.04f) {
                drawPath(path, color = activeEnd.copy(alpha = 0.88f))
            }
        }
    }
}

/**
 * 样式3：双排蜂窝微粒 LED 矩阵（支持全部4种动态效果 + 峰值拖尾）
 */
@Composable
private fun DualRowMatrixBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    segments: Int,
    heightDp: Int,
    fxStyle: Int
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(clamped, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy), label = "matrix_bar")
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) peakHold = clamped else { kotlinx.coroutines.delay(450L); peakHold = clamped }
    }
    val animPeak by animateFloatAsState(peakHold, tween(520), label = "matrix_peak")
    val inf = rememberInfiniteTransition(label = "matrix_fx")
    val phase by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (fxStyle == 2) 1200 else if (fxStyle == 3) 2600 else 1700, easing = LinearEasing), RepeatMode.Restart),
        label = "matrix_p"
    )

    Canvas(modifier = Modifier.fillMaxWidth().height((heightDp + 2).dp)) {
        val cols = segments.coerceAtLeast(12)
        val gap = 2.5.dp.toPx()
        val cellW = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(2f)
        val cellH = ((size.height - gap) / 2f).coerceAtLeast(2f)
        val activeFloat = animFraction * cols
        val peakIdx = (animPeak * cols).toInt().coerceIn(0, cols - 1)
        val r = CornerRadius(cellH * 0.45f, cellH * 0.45f)

        for (c in 0 until cols) {
            val x = c * (cellW + gap)
            val t = if (cols <= 1) 1f else c.toFloat() / (cols - 1)
            val baseCol = lerpColor(activeStart, activeEnd, t)
            for (row in 0..1) {
                val y = row * (cellH + gap)
                val offsetShift = if (row == 1) 0.35f else 0f
                val alpha = when {
                    c + 1 <= activeFloat -> 1f
                    c < activeFloat - offsetShift -> ((activeFloat - offsetShift - c)).coerceIn(0.2f, 1f)
                    else -> 0f
                }
                drawRoundRect(applyBarIdleBoost(trackColor, activeStart, t, phase, fxStyle), Offset(x, y), Size(cellW, cellH), r)
                if (alpha > 0f) {
                    val col = applyBarFxColor(baseCol, t, phase, fxStyle, isPeak = (c == peakIdx && animPeak > 0.04f))
                    drawRoundRect(if (fxStyle == 3) col else col.copy(alpha = alpha), Offset(x, y), Size(cellW, cellH), r)
                } else if (fxStyle == 2 && c == peakIdx && animPeak > 0.04f) {
                    drawRoundRect(activeEnd.copy(alpha = 0.85f), Offset(x, y), Size(cellW, cellH), r)
                }
            }
        }
    }
}

/**
 * 样式4：F1 阶梯递增均衡条（支持全部4种动态效果 + 峰值拖尾）
 */
@Composable
private fun SteppedEqBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    segments: Int,
    heightDp: Int,
    fxStyle: Int
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(clamped, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy), label = "eq_bar")
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) peakHold = clamped else { kotlinx.coroutines.delay(450L); peakHold = clamped }
    }
    val animPeak by animateFloatAsState(peakHold, tween(520), label = "eq_peak")
    val inf = rememberInfiniteTransition(label = "eq_fx")
    val phase by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (fxStyle == 2) 1200 else if (fxStyle == 3) 2600 else 1400, easing = LinearEasing), RepeatMode.Restart),
        label = "eq_p"
    )

    Canvas(modifier = Modifier.fillMaxWidth().height((heightDp + 3).dp)) {
        val gap = 2.5.dp.toPx()
        val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(2f)
        val activeFloat = animFraction * segments
        val peakIdx = (animPeak * segments).toInt().coerceIn(0, segments - 1)
        val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())

        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val t = if (segments <= 1) 1f else i.toFloat() / (segments - 1)
            val h = size.height * (0.42f + 0.58f * t)
            val y = size.height - h
            val segCol = lerpColor(activeStart, activeEnd, t)
            val alpha = when {
                i + 1 <= activeFloat -> 1f
                i < activeFloat -> (activeFloat - i).coerceIn(0.25f, 1f)
                else -> 0f
            }
            drawRoundRect(applyBarIdleBoost(trackColor, activeStart, t, phase, fxStyle), Offset(x, y), Size(segW, h), r)
            if (alpha > 0f) {
                val col = applyBarFxColor(segCol, t, phase, fxStyle, isPeak = (i == peakIdx && animPeak > 0.04f))
                drawRoundRect(if (fxStyle == 3) col else col.copy(alpha = alpha), Offset(x, y), Size(segW, h), r)
            } else if (fxStyle == 2 && i == peakIdx && animPeak > 0.04f) {
                drawRoundRect(activeEnd.copy(alpha = 0.88f), Offset(x, y), Size(segW, h), r)
            }
        }
    }
}

/**
 * 样式5：霓虹激光脉冲条（支持全部4种动态效果 + 峰值拖尾光柱）
 */
@Composable
private fun NeonPulseBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    heightDp: Int,
    fxStyle: Int
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(clamped, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy), label = "neon_bar")
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) peakHold = clamped else { kotlinx.coroutines.delay(450L); peakHold = clamped }
    }
    val animPeak by animateFloatAsState(peakHold, tween(520), label = "neon_peak")
    val inf = rememberInfiniteTransition(label = "neon_fx")
    val phase by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (fxStyle == 2) 1200 else if (fxStyle == 3) 2600 else 1600, easing = LinearEasing), RepeatMode.Restart),
        label = "neon_p"
    )

    Canvas(modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
        val cy = size.height / 2f
        val barH = (size.height * 0.58f).coerceAtLeast(4f)
        val r = CornerRadius(barH / 2f, barH / 2f)
        drawRoundRect(trackColor, Offset(0f, cy - barH / 2f), Size(size.width, barH), r)
        val fillW = (size.width * animFraction).coerceAtLeast(0f)
        if (fxStyle == 2 && animPeak > animFraction + 0.01f) {
            val peakX = if (size.width > 4f) (size.width * animPeak).coerceIn(4f, size.width) else 0f
            drawRoundRect(
                color = activeEnd.copy(alpha = 0.28f),
                topLeft = Offset(fillW, cy - barH / 2f),
                size = Size((peakX - fillW).coerceAtLeast(2f), barH),
                cornerRadius = r
            )
            drawCircle(activeEnd.copy(alpha = 0.9f), radius = barH * 0.52f, center = Offset(peakX, cy))
        }
        if (fillW > 2f) {
            val baseAlpha = if (fxStyle == 3) 0.72f + (kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f) * 0.28f else 1f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(activeStart.copy(alpha = baseAlpha), activeEnd.copy(alpha = baseAlpha)), startX = 0f, endX = fillW.coerceAtLeast(4f)),
                topLeft = Offset(0f, cy - barH / 2f),
                size = Size(fillW, barH),
                cornerRadius = r
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.45f * baseAlpha),
                topLeft = Offset(2f, cy - barH * 0.16f),
                size = Size((fillW - 4f).coerceAtLeast(1f), barH * 0.32f),
                cornerRadius = r
            )
            if (fxStyle == 0) {
                val sweepX = (fillW * phase).coerceIn(0f, fillW)
                drawCircle(Color.White.copy(alpha = 0.75f), radius = barH * 0.45f, center = Offset(sweepX, cy))
            }
            val haloR = size.height * (0.52f + when (fxStyle) {
                1 -> (kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f) * 0.22f
                3 -> kotlin.math.sin(phase * 6.283f).toFloat() * 0.16f
                else -> 0.10f
            })
            drawCircle(activeEnd.copy(alpha = 0.30f), radius = haloR, center = Offset(fillW, cy))
            drawCircle(Color.White, radius = (barH * 0.42f).coerceAtLeast(2.5f), center = Offset(fillW, cy))
        }
    }
}

/**
 * 运动分段式 LED 深度仪表条（用于车速、转速、油门开合度、刹车深度）
 */
@Composable
private fun SegmentedSportBar(
    fraction: Float,
    activeStart: Color,
    activeEnd: Color,
    trackColor: Color,
    segments: Int = 20,
    heightDp: Int = 11,
    fxStyle: Int = 0
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "sport_bar"
    )
    var peakHold by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        if (clamped >= peakHold) {
            peakHold = clamped
        } else {
            kotlinx.coroutines.delay(450L)
            peakHold = clamped
        }
    }
    val animPeak by animateFloatAsState(
        targetValue = peakHold,
        animationSpec = tween(durationMillis = 550),
        label = "sport_bar_peak"
    )
    val inf = rememberInfiniteTransition(label = "sport_bar_fx")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (fxStyle) {
                    0 -> 1600
                    1 -> 2200
                    2 -> 1200
                    else -> 2800
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "fx_phase"
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
    ) {
        val gap = 3.dp.toPx()
        val totalGap = gap * (segments - 1)
        val segW = ((size.width - totalGap) / segments).coerceAtLeast(2f)
        val radius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        val activeFloat = animFraction * segments
        val peakIdx = (animPeak * segments).toInt().coerceIn(0, segments - 1)

        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val t = if (segments <= 1) 1f else i.toFloat() / (segments - 1)
            val segColor = lerpColor(activeStart, activeEnd, t)
            val fillAlpha = when {
                i + 1 <= activeFloat -> 1f
                i < activeFloat -> (activeFloat - i).coerceIn(0.2f, 1f)
                else -> 0f
            }
            val idleBoost = when (fxStyle) {
                0 -> {
                    val d = kotlin.math.abs(t - phase)
                    if (d < 0.14f) (1f - d / 0.14f) * 0.22f else 0f
                }
                1 -> (kotlin.math.sin((t * 6.283f) - (phase * 6.283f)).toFloat() * 0.5f + 0.5f) * 0.14f
                else -> 0f
            }
            drawRoundRect(
                color = if (idleBoost > 0f) lerpColor(trackColor, activeStart, idleBoost) else trackColor,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = radius
            )
            if (fillAlpha > 0f) {
                val fxColor = when (fxStyle) {
                    0 -> {
                        val d = kotlin.math.abs(t - phase)
                        if (d < 0.18f) lerpColor(segColor, Color.White, (1f - d / 0.18f) * 0.45f) else segColor
                    }
                    1 -> {
                        val wave = kotlin.math.sin((t * 6.283f) - (phase * 6.283f)).toFloat() * 0.5f + 0.5f
                        lerpColor(segColor, Color.White, wave * 0.24f)
                    }
                    2 -> {
                        if (i == peakIdx && animPeak > 0.04f) Color.White else segColor
                    }
                    else -> {
                        val breath = kotlin.math.sin(phase * 6.283f).toFloat() * 0.5f + 0.5f
                        segColor.copy(alpha = (fillAlpha * (0.78f + breath * 0.22f)).coerceIn(0f, 1f))
                    }
                }
                drawRoundRect(
                    color = if (fxStyle == 3) fxColor else fxColor.copy(alpha = fillAlpha),
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f * fillAlpha),
                    topLeft = Offset(x + 0.5f, 1f),
                    size = Size((segW - 1f).coerceAtLeast(1f), size.height * 0.3f),
                    cornerRadius = radius
                )
            } else if (fxStyle == 2 && i == peakIdx && animPeak > 0.05f) {
                drawRoundRect(
                    color = activeEnd.copy(alpha = 0.88f),
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}

private fun lerpColor(start: Color, end: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * f,
        green = start.green + (end.green - start.green) * f,
        blue = start.blue + (end.blue - start.blue) * f,
        alpha = start.alpha + (end.alpha - start.alpha) * f
    )
}

/**
 * 方向盘实时转角建模卡片（平滑旋转三幅运动方向盘 Canvas）
 */
@Composable
private fun SteeringWheelLiveCard(
    angleDeg: Float,
    bgCard: Color,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val animatedAngle by animateFloatAsState(
        targetValue = angleDeg.coerceIn(-540f, 540f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioLowBouncy),
        label = "steer_wheel_angle"
    )
    val wheelColor = Color(0xFF0D9488)
    val dirText = when {
        abs(angleDeg) < 5f -> "已回正"
        angleDeg > 0f -> "向左打"
        else -> "向右打"
    }
    val degLabel = "${abs(angleDeg).toInt()}°"

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶部固定一行（数字使用等宽 tnum，无论 0° 还是 -540° 下方图形纹丝不动）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("转向角实时建模", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    degLabel,
                    color = wheelColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(wheelColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(dirText, color = wheelColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("查看转角曲线 ↗", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        // 下方 1:1 均分（固定自适应高度，竖屏不溢出、横屏与左侧三行等高不留空格）
        val isCompact = LocalCompactLayout.current
        val stageH = if (isCompact) 108.dp else 118.dp
        val carW = if (isCompact) 90.dp else 98.dp
        val carH = if (isCompact) 104.dp else 114.dp
        val wheelSz = if (isCompact) 104.dp else 114.dp
        val estWheelDeg = abs(animatedAngle / 15f).coerceIn(0f, 35f)
        val estTurns = abs(animatedAngle / 360f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageH),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：车身前轮俯视精细建模
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .width(carW)
                        .height(carH)
                ) {
                    val cx = size.width / 2f
                    val wheelDeg = (-animatedAngle / 15f).coerceIn(-35f, 35f)
                    val axleY = size.height * 0.36f
                    val trackHalf = size.width * 0.36f
                    val tireW = (size.width * 0.135f).coerceIn(10.dp.toPx(), 14.dp.toPx())
                    val tireH = (size.height * 0.23f).coerceIn(22.dp.toPx(), 30.dp.toPx())

                    // 车身轮廓底影与前大灯微光
                    drawRoundRect(
                        color = border.copy(alpha = 0.28f),
                        topLeft = Offset(cx - trackHalf + 4.dp.toPx(), size.height * 0.08f),
                        size = Size((trackHalf - 4.dp.toPx()) * 2f, size.height * 0.84f),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    )
                    // 前挡风玻璃微透轮廓
                    drawRoundRect(
                        color = textPrimary.copy(alpha = 0.07f),
                        topLeft = Offset(cx - trackHalf + 10.dp.toPx(), size.height * 0.26f),
                        size = Size((trackHalf - 10.dp.toPx()) * 2f, size.height * 0.17f),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                    // 前大灯微光
                    drawRoundRect(
                        color = accent.copy(alpha = 0.38f),
                        topLeft = Offset(cx - trackHalf + 8.dp.toPx(), size.height * 0.105f),
                        size = Size(12.dp.toPx(), 3.5.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = 0.38f),
                        topLeft = Offset(cx + trackHalf - 20.dp.toPx(), size.height * 0.105f),
                        size = Size(12.dp.toPx(), 3.5.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                    // 转向拉杆与中线
                    drawLine(
                        color = textSecondary.copy(alpha = 0.55f),
                        start = Offset(cx - trackHalf, axleY),
                        end = Offset(cx + trackHalf, axleY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = accent.copy(alpha = 0.38f),
                        start = Offset(cx, size.height * 0.06f),
                        end = Offset(cx, size.height * 0.94f),
                        strokeWidth = 1.dp.toPx()
                    )
                    // 后轴参考轮（固定直行，增强整车纵深感）
                    val rearAxleY = size.height * 0.72f
                    drawLine(
                        color = textSecondary.copy(alpha = 0.28f),
                        start = Offset(cx - trackHalf, rearAxleY),
                        end = Offset(cx + trackHalf, rearAxleY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    listOf(cx - trackHalf, cx + trackHalf).forEach { wx ->
                        drawRoundRect(
                            color = textPrimary.copy(alpha = 0.36f),
                            topLeft = Offset(wx - tireW / 2f, rearAxleY - tireH * 0.46f),
                            size = Size(tireW, tireH * 0.92f),
                            cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                        )
                    }
                    // 左右前轮随转向角同步偏转
                    listOf(cx - trackHalf, cx + trackHalf).forEach { wx ->
                        val pivot = Offset(wx, axleY)
                        rotate(degrees = wheelDeg, pivot = pivot) {
                            drawRoundRect(
                                color = textPrimary.copy(alpha = 0.92f),
                                topLeft = Offset(wx - tireW / 2f, axleY - tireH / 2f),
                                size = Size(tireW, tireH),
                                cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                            )
                            drawLine(
                                color = wheelColor,
                                start = Offset(wx, axleY - tireH * 0.44f),
                                end = Offset(wx, axleY - tireH * 0.10f),
                                strokeWidth = 2.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        val rad = (wheelDeg - 90f) * PI / 180.0
                        drawLine(
                            color = wheelColor.copy(alpha = 0.65f),
                            start = pivot,
                            end = Offset(wx + (cos(rad) * tireH * 0.96f).toFloat(), axleY + (sin(rad) * tireH * 0.96f).toFloat()),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    drawCircle(color = wheelColor, radius = 3.8.dp.toPx(), center = Offset(cx, axleY))
                }
            }

            // 右侧：运动方向盘
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier.size(wheelSz)
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerR = size.minDimension * 0.46f
                    val wheelR = size.minDimension * 0.355f

                    // 外圈角度刻度环
                    drawCircle(
                        color = border.copy(alpha = 0.7f),
                        radius = outerR,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    for (deg in 0 until 360 step 30) {
                        val rad = (deg - 90) * PI / 180.0
                        val isMajor = deg % 90 == 0
                        val inner = outerR - (if (isMajor) 5.5.dp.toPx() else 3.dp.toPx())
                        drawLine(
                            color = if (isMajor) wheelColor.copy(alpha = 0.8f) else textSecondary.copy(alpha = 0.35f),
                            start = Offset(center.x + (cos(rad) * inner).toFloat(), center.y + (sin(rad) * inner).toFloat()),
                            end = Offset(center.x + (cos(rad) * outerR).toFloat(), center.y + (sin(rad) * outerR).toFloat()),
                            strokeWidth = if (isMajor) 2.dp.toPx() else 1.1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // 随转向角旋转的三幅运动方向盘（正值左转 -> 逆时针）
                    rotate(degrees = -animatedAngle, pivot = center) {
                        // 方向盘外轮圈阴影底
                        drawCircle(
                            color = bgPanel,
                            radius = wheelR,
                            center = center,
                            style = Stroke(width = 8.dp.toPx())
                        )
                        // 方向盘主轮圈
                        drawCircle(
                            color = textPrimary.copy(alpha = 0.88f),
                            radius = wheelR,
                            center = center,
                            style = Stroke(width = 5.5.dp.toPx())
                        )
                        // 三幅辐条（9点、3点、6点）
                        val spokeW = 4.8.dp.toPx()
                        drawLine(
                            color = textPrimary.copy(alpha = 0.80f),
                            start = Offset(center.x - wheelR + 2.dp.toPx(), center.y + 1.dp.toPx()),
                            end = Offset(center.x - 8.dp.toPx(), center.y + 1.dp.toPx()),
                            strokeWidth = spokeW,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = textPrimary.copy(alpha = 0.80f),
                            start = Offset(center.x + wheelR - 2.dp.toPx(), center.y + 1.dp.toPx()),
                            end = Offset(center.x + 8.dp.toPx(), center.y + 1.dp.toPx()),
                            strokeWidth = spokeW,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = textPrimary.copy(alpha = 0.80f),
                            start = Offset(center.x, center.y + wheelR - 2.dp.toPx()),
                            end = Offset(center.x, center.y + 8.dp.toPx()),
                            strokeWidth = spokeW,
                            cap = StrokeCap.Round
                        )
                        // 中心气囊盖
                        val hubR = (size.minDimension * 0.095f).coerceIn(9.5.dp.toPx(), 12.dp.toPx())
                        drawCircle(color = bgPanel, radius = hubR, center = center)
                        drawCircle(
                            color = wheelColor,
                            radius = hubR,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(color = wheelColor.copy(alpha = 0.85f), radius = 3.2.dp.toPx(), center = center)
                        // 顶部 12 点回正红标线
                        drawLine(
                            color = Color(0xFFDC2626),
                            start = Offset(center.x, center.y - wheelR - 3.dp.toPx()),
                            end = Offset(center.x, center.y - wheelR + 3.dp.toPx()),
                            strokeWidth = 3.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // 底部紧凑参考条：前轮估算角 / 转向状态 / 转动圈数
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(bgPanel.copy(alpha = 0.55f))
                .border(0.8.dp, border.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "前轮 ≈ ${String.format(java.util.Locale.US, "%.1f", estWheelDeg)}°",
                color = textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
            Text(
                text = if (abs(angleDeg) < 5f) "直线回正" else dirText,
                color = wheelColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "圈数 ${String.format(java.util.Locale.US, "%.2f", estTurns)}",
                color = textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun MonitorProgressBar(fraction: Float, color: Color, trackColor: Color, heightDp: Int = 6) {
    val safeFraction = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        if (safeFraction > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safeFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
private fun MonitorMiniTile(
    label: String,
    value: String,
    valueColor: Color,
    bgCard: Color,
    border: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgCard)
            .let { if (border != Color.Transparent) it.border(1.dp, border, RoundedCornerShape(12.dp)) else it }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = valueColor, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatSpeed(kbps: Float): String {
    return if (kbps >= 1024f) String.format("%.1fM/s", kbps / 1024f) else "${kbps.toInt()}K/s"
}

private fun readHeadUnitStats(context: Context, rxKbps: Float, txKbps: Float): HeadUnitSysStats {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    var usedMb = 0L
    var totalMb = 1L
    var ramPct = 0
    if (am != null) {
        am.getMemoryInfo(memInfo)
        totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        usedMb = (totalMb - availMb).coerceAtLeast(0L)
        ramPct = ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100)
    }

    var totalStorageGb = 0f
    var usedStorageGb = 0f
    var storagePct = 0
    runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalB = stat.blockCountLong * stat.blockSizeLong
        val availB = stat.availableBlocksLong * stat.blockSizeLong
        val usedB = (totalB - availB).coerceAtLeast(0L)
        totalStorageGb = totalB / (1024f * 1024f * 1024f)
        usedStorageGb = usedB / (1024f * 1024f * 1024f)
        storagePct = if (totalB > 0L) ((usedB * 100L) / totalB).toInt().coerceIn(0, 100) else 0
    }

    val cpuFreqMhz = runCatching {
        val raw = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq").readText().trim().toLong()
        (raw / 1000L).toInt().takeIf { it in 100..4500 }
    }.getOrNull()

    val cpuTempC = runCatching {
        var found: Float? = null
        for (i in 0..12) {
            val f = File("/sys/class/thermal/thermal_zone$i/temp")
            if (!f.exists() || !f.canRead()) continue
            val raw = f.readText().trim().toFloatOrNull() ?: continue
            val c = if (raw > 200f) raw / 1000f else raw
            if (c in 15f..110f) {
                found = c
                break
            }
        }
        found
    }.getOrNull()

    val upSec = SystemClock.elapsedRealtime() / 1000L
    val h = upSec / 3600L
    val m = (upSec % 3600L) / 60L
    val uptimeText = if (h > 0) "${h}小时 ${m}分" else "${m}分钟"

    return HeadUnitSysStats(
        usedRamMb = usedMb,
        totalRamMb = totalMb,
        ramPct = ramPct,
        usedStorageGb = usedStorageGb,
        totalStorageGb = totalStorageGb,
        storagePct = storagePct,
        cpuFreqMhz = cpuFreqMhz,
        cpuTempC = cpuTempC,
        rxKbps = rxKbps,
        txKbps = txKbps,
        uptimeText = uptimeText
    )
}

private fun cleanHeadUnitMemory(context: Context): Long {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
    val before = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    runCatching {
        val procs = am.runningAppProcesses.orEmpty()
        for (p in procs) {
            if (p.processName == context.packageName) continue
            if (p.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_BACKGROUND) {
                p.pkgList?.forEach { pkg ->
                    if (pkg != context.packageName) am.killBackgroundProcesses(pkg)
                }
            }
        }
    }
    System.gc()
    val after = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    return ((after - before) / (1024L * 1024L)).coerceAtLeast(0L)
}

@Composable
private fun LiveSeatLevelRow(
    title: String,
    selected: Int,
    levelColorProvider: (Int) -> Color,
    accent: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    onPick: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("关", "1档", "2档", "3档").forEachIndexed { idx, lbl ->
                val sel = selected == idx
                val col = if (idx == 0) accent else levelColorProvider(idx)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) col else bgCard)
                        .border(1.dp, if (sel) col else border, RoundedCornerShape(9.dp))
                        .bubbleClickable { onPick(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, color = if (sel) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
