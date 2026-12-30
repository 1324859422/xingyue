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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

    val vehicleLeftBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val spd = snapshot.speedKmh ?: 0
            val rpm = snapshot.rpm ?: 0
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard)
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.SPEED) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("实时车速", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("建模 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$spd", color = Color(0xFF1D4ED8), fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                        Text("km/h", color = textSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    SegmentedSportBar(
                        fraction = (spd / 160f).coerceIn(0f, 1f),
                        activeStart = Color(0xFF3B82F6),
                        activeEnd = Color(0xFF1D4ED8),
                        trackColor = bgPanel,
                        segments = 16,
                        heightDp = 7
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard)
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.RPM) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("发动机转速", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("曲线 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$rpm", color = Color(0xFF7C3AED), fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                        Text("RPM", color = textSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    SegmentedSportBar(
                        fraction = (rpm / 6000f).coerceIn(0f, 1f),
                        activeStart = Color(0xFFA78BFA),
                        activeEnd = Color(0xFF7C3AED),
                        trackColor = bgPanel,
                        segments = 16,
                        heightDp = 7
                    )
                }
            }

            // 油门 & 刹车紧凑并排踏板深度仪表（V15.54 省出一整行纵向高度，确保 720p 一屏完整展示）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.PEDALS) }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val accel = (snapshot.accelPercent ?: 0f).coerceIn(0f, 100f)
                val brake = (snapshot.brakePercent ?: 0f).coerceIn(0f, 100f)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF059669)))
                            Text("油门开合", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("${accel.toInt()}%", color = Color(0xFF059669), fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    SegmentedSportBar(
                        fraction = accel / 100f,
                        activeStart = Color(0xFF34D399),
                        activeEnd = Color(0xFF059669),
                        trackColor = bgPanel,
                        segments = 14,
                        heightDp = 8
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFDC2626)))
                            Text("刹车深度", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("${brake.toInt()}%", color = Color(0xFFDC2626), fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    SegmentedSportBar(
                        fraction = brake / 100f,
                        activeStart = Color(0xFFF87171),
                        activeEnd = Color(0xFFDC2626),
                        trackColor = bgPanel,
                        segments = 14,
                        heightDp = 8
                    )
                }
            }
        }
    }

    val vehicleRightBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 顶部：方向盘转角实时建模卡片
            SteeringWheelLiveCard(
                angleDeg = snapshot.steeringAngleRaw ?: 0f,
                bgCard = bgCard,
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.STEERING) }
            )

            // 底部：3 格核心辅助工况
            val inTemp = snapshot.indoorTempC?.let { String.format("%.1f°", it) } ?: "--"
            val outTemp = snapshot.ambientTempC?.let { String.format("%.1f°", it) } ?: "--"
            val fuelStr = "${snapshot.fuelPercent.toInt()}% · ${snapshot.rangeKm ?: "--"}km"
            val oilFuelStr = "${snapshot.oilLevelPct ?: "--"}% · ${snapshot.avgFuelL100?.let { String.format("%.1fL", it) } ?: "--"}"

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonitorMiniTile(
                    label = "车内/外温 ↗",
                    value = "$inTemp/$outTemp",
                    valueColor = Color(0xFF059669),
                    bgCard = bgCard,
                    border = border,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.TEMP) }
                )
                MonitorMiniTile(
                    label = "油量 & 续航 ↗",
                    value = fuelStr,
                    valueColor = Color(0xFFEA580C),
                    bgCard = bgCard,
                    border = border,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.FUEL) }
                )
                MonitorMiniTile(
                    label = "机油 & 油耗 ↗",
                    value = oilFuelStr,
                    valueColor = accent,
                    bgCard = bgCard,
                    border = border,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.OIL_FUEL) }
                )
            }
        }
    }

    val tpmsPanel: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(16.dp))
                .background(bgPanel)
                .border(1.dp, border.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .bubbleClickable { onSelectDetail(MonitorDetailKind.TPMS) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            val hasRealTpms = snapshot.tpmsFlBar != null || snapshot.tpmsFrBar != null || snapshot.tpmsRlBar != null || snapshot.tpmsRrBar != null
            val tpmsBadgeText = when {
                snapshot.tpmsIsLive -> "● 实时胎压 · 建模 ↗"
                hasRealTpms -> "上次记录 · 待刷新 ↗"
                simDriving -> "模拟正常 · 建模 ↗"
                else -> "行驶后自动唤醒 ↗"
            }
            val tpmsBadgeColor = when {
                snapshot.tpmsIsLive -> Color(0xFF059669)
                hasRealTpms -> Color(0xFFF59E0B)
                else -> accent
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("四轮胎压监测 (TPMS)", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(tpmsBadgeText, color = tpmsBadgeColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fun tireEffBar(v: Float?, simDefault: Float): Float? = v ?: if (simDriving) simDefault else null
                fun tireStatusColor(bar: Float?): Color = when {
                    bar == null -> textSecondary
                    bar < 2.00f || bar > 2.80f -> Color(0xFFDC2626) // 严重低压/高压红警
                    bar < 2.20f || bar > 2.60f -> Color(0xFFF59E0B) // 偏低/偏高橙提示
                    else -> Color(0xFF059669)                        // 正常范围绿
                }
                fun tireStatusTag(bar: Float?): String = when {
                    bar == null -> ""
                    bar < 2.00f -> "低压"
                    bar > 2.80f -> "高压"
                    bar < 2.20f -> "偏低"
                    bar > 2.60f -> "偏高"
                    else -> "正常"
                }
                fun fmtTireTemp(t: Int?): String = t?.let { "${it}°C" } ?: if (simDriving) "12°C" else "--"
                val tires = listOf(
                    Triple("左前 FL", tireEffBar(snapshot.tpmsFlBar, 2.43f), fmtTireTemp(snapshot.tpmsFlTempC)),
                    Triple("右前 FR", tireEffBar(snapshot.tpmsFrBar, 2.38f), fmtTireTemp(snapshot.tpmsFrTempC)),
                    Triple("左后 RL", tireEffBar(snapshot.tpmsRlBar, 2.36f), fmtTireTemp(snapshot.tpmsRlTempC)),
                    Triple("右后 RR", tireEffBar(snapshot.tpmsRrBar, 2.36f), fmtTireTemp(snapshot.tpmsRrTempC))
                )
                tires.forEach { (wName, wVal, wTemp) ->
                    val wBar = wVal?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "--"
                    val tCol = tireStatusColor(wVal)
                    val tTag = tireStatusTag(wVal)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (wVal != null) tCol.copy(alpha = 0.08f) else bgCard)
                            .border(1.dp, if (wVal != null) tCol.copy(alpha = 0.35f) else border, RoundedCornerShape(12.dp))
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(tCol))
                            Text(wName, color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(wBar, color = tCol, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(
                            if (wVal == null) wTemp else "bar · $wTemp" + if (tTag.isNotEmpty() && tTag != "正常") " · $tTag" else "",
                            color = if (tTag == "低压" || tTag == "高压") tCol else textSecondary,
                            fontSize = 9.sp,
                            fontWeight = if (tTag == "低压" || tTag == "高压") FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    val resourcePanel: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(16.dp))
                .background(bgPanel)
                .border(1.dp, border.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("车机系统资源检测", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${Build.MODEL} · Android ${Build.VERSION.RELEASE}", color = textSecondary, fontSize = 9.5.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable {
                            val freedMb = cleanHeadUnitMemory(context)
                            sysStats = readHeadUnitStats(context, sysStats.rxKbps, sysStats.txKbps)
                            onToast(if (freedMb > 0) "已触发内存回收，释放约 ${freedMb}MB" else "已完成后台内存整理，当前车机流畅")
                        }
                        .padding(horizontal = 11.dp, vertical = 4.5.dp)
                ) {
                    Text("一键清内存", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            // RAM + 存储并排紧凑进度条
            val ramColor = when {
                sysStats.ramPct >= 85 -> Color(0xFFDC2626)
                sysStats.ramPct >= 68 -> Color(0xFFF59E0B)
                else -> Color(0xFF059669)
            }
            val stColor = if (sysStats.storagePct >= 85) Color(0xFFDC2626) else Color(0xFF1D4ED8)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("RAM", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("${sysStats.ramPct}%", color = ramColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(sysStats.ramPct / 100f, ramColor, bgPanel, heightDp = 6)
                    Text(
                        "${String.format("%.1f", sysStats.usedRamMb / 1024f)}/${String.format("%.1f", sysStats.totalRamMb / 1024f)} GB",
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
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("存储", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("${sysStats.storagePct}%", color = stColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(sysStats.storagePct / 100f, stColor, bgPanel, heightDp = 6)
                    Text(
                        "${String.format("%.0f", sysStats.usedStorageGb)}/${String.format("%.0f", sysStats.totalStorageGb)} GB",
                        color = textSecondary,
                        fontSize = 9.5.sp,
                        maxLines = 1
                    )
                }
            }

            // 4 格微指标一行排开
            val cpuText = sysStats.cpuFreqMhz?.let { "${it}MHz" } ?: "${Runtime.getRuntime().availableProcessors()}核"
            val tempText = sysStats.cpuTempC?.let { String.format("%.1f°C", it) } ?: "--"
            val netText = "↓${formatSpeed(sysStats.rxKbps)} ↑${formatSpeed(sysStats.txKbps)}"
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonitorMiniTile("CPU 主频", cpuText, Color(0xFF5856D6), bgCard, border, textSecondary, Modifier.weight(1f))
                MonitorMiniTile("机身温度", tempText, Color(0xFFEA580C), bgCard, border, textSecondary, Modifier.weight(1f))
                MonitorMiniTile("实时网速", netText, Color(0xFF0284C7), bgCard, border, textSecondary, Modifier.weight(1.2f))
                MonitorMiniTile("开机时长", sysStats.uptimeText, Color(0xFF059669), bgCard, border, textSecondary, Modifier.weight(1.05f))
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

            // ===== 第一横排：全宽「车辆工况」全景卡 =====
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgPanel)
                    .border(1.dp, border.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (snapshot.ecarxAvailable) Color(0xFF059669) else accent))
                        Text(if (snapshot.ecarxAvailable) "实车实时工况" else "车辆工况 · 演示模式", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text("当前挡位 ${snapshot.gear}", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (isCompact) {
                    vehicleLeftBlock(Modifier.fillMaxWidth())
                    vehicleRightBlock(Modifier.fillMaxWidth())
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        vehicleLeftBlock(Modifier.weight(1.06f))
                        vehicleRightBlock(Modifier.weight(0.94f))
                    }
                }
            }

            // ===== 第二横排：四轮胎压监测 + 车机系统资源检测 =====
            if (isCompact) {
                tpmsPanel(Modifier.fillMaxWidth())
                resourcePanel(Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    tpmsPanel(Modifier.weight(0.92f))
                    resourcePanel(Modifier.weight(1.08f))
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
    heightDp: Int = 11
) {
    val animFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "sport_bar"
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

        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val t = if (segments <= 1) 1f else i.toFloat() / (segments - 1)
            val segColor = lerpColor(activeStart, activeEnd, t)
            val fillAlpha = when {
                i + 1 <= activeFloat -> 1f
                i < activeFloat -> (activeFloat - i).coerceIn(0.2f, 1f)
                else -> 0f
            }
            // 未激活底槽
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = radius
            )
            // 激活段（渐亮 + 轻微高光）
            if (fillAlpha > 0f) {
                drawRoundRect(
                    color = segColor.copy(alpha = fillAlpha),
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f * fillAlpha),
                    topLeft = Offset(x + 0.5f, 1f),
                    size = Size((segW - 1f).coerceAtLeast(1f), size.height * 0.3f),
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

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("转向角实时建模", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(degLabel, color = wheelColor, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    modifier = Modifier
                        .padding(bottom = 5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(wheelColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(dirText, color = wheelColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("点击查看转角曲线 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        }

        // V15.43.0 前轮转向俯视建模（左右前轮按约 15:1 转向比随方向盘同步偏转）
        Box(modifier = Modifier.width(66.dp).height(88.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val wheelDeg = (-animatedAngle / 15f).coerceIn(-35f, 35f)
                val axleY = size.height * 0.42f
                val trackHalf = size.width * 0.34f
                val tireW = 10.dp.toPx()
                val tireH = 22.dp.toPx()

                // 车身前部轮廓底影
                drawRoundRect(
                    color = border.copy(alpha = 0.25f),
                    topLeft = Offset(cx - trackHalf + 3.dp.toPx(), size.height * 0.14f),
                    size = Size((trackHalf - 3.dp.toPx()) * 2f, size.height * 0.72f),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                )
                // 转向拉杆与中线
                drawLine(
                    color = textSecondary.copy(alpha = 0.55f),
                    start = Offset(cx - trackHalf, axleY),
                    end = Offset(cx + trackHalf, axleY),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accent.copy(alpha = 0.45f),
                    start = Offset(cx, size.height * 0.10f),
                    end = Offset(cx, size.height * 0.88f),
                    strokeWidth = 1.dp.toPx()
                )
                // 左右前轮随转向角同步偏转
                listOf(cx - trackHalf, cx + trackHalf).forEach { wx ->
                    val pivot = Offset(wx, axleY)
                    rotate(degrees = wheelDeg, pivot = pivot) {
                        // 胎纹与轮框
                        drawRoundRect(
                            color = textPrimary.copy(alpha = 0.88f),
                            topLeft = Offset(wx - tireW / 2f, axleY - tireH / 2f),
                            size = Size(tireW, tireH),
                            cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                        )
                        drawLine(
                            color = wheelColor,
                            start = Offset(wx, axleY - tireH * 0.45f),
                            end = Offset(wx, axleY - tireH * 0.12f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    // 方向引导虚线
                    val rad = (wheelDeg - 90f) * PI / 180.0
                    drawLine(
                        color = wheelColor.copy(alpha = 0.55f),
                        start = pivot,
                        end = Offset(wx + (cos(rad) * 20.dp.toPx()).toFloat(), axleY + (sin(rad) * 20.dp.toPx()).toFloat()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                // 中心差速器圆点
                drawCircle(color = wheelColor, radius = 3.5.dp.toPx(), center = Offset(cx, axleY))
            }
        }

        Box(modifier = Modifier.size(86.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerR = size.minDimension * 0.46f
                val wheelR = size.minDimension * 0.35f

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
                    val inner = outerR - (if (isMajor) 5.dp.toPx() else 3.dp.toPx())
                    drawLine(
                        color = if (isMajor) wheelColor.copy(alpha = 0.75f) else textSecondary.copy(alpha = 0.35f),
                        start = Offset(center.x + (cos(rad) * inner).toFloat(), center.y + (sin(rad) * inner).toFloat()),
                        end = Offset(center.x + (cos(rad) * outerR).toFloat(), center.y + (sin(rad) * outerR).toFloat()),
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx(),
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
                        color = textPrimary.copy(alpha = 0.85f),
                        radius = wheelR,
                        center = center,
                        style = Stroke(width = 5.5.dp.toPx())
                    )
                    // 三幅辐条（9点、3点、6点）
                    val spokeW = 5.dp.toPx()
                    drawLine(
                        color = textPrimary.copy(alpha = 0.78f),
                        start = Offset(center.x - wheelR + 2.dp.toPx(), center.y + 1.dp.toPx()),
                        end = Offset(center.x - 8.dp.toPx(), center.y + 1.dp.toPx()),
                        strokeWidth = spokeW,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = textPrimary.copy(alpha = 0.78f),
                        start = Offset(center.x + wheelR - 2.dp.toPx(), center.y + 1.dp.toPx()),
                        end = Offset(center.x + 8.dp.toPx(), center.y + 1.dp.toPx()),
                        strokeWidth = spokeW,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = textPrimary.copy(alpha = 0.78f),
                        start = Offset(center.x, center.y + wheelR - 2.dp.toPx()),
                        end = Offset(center.x, center.y + 8.dp.toPx()),
                        strokeWidth = spokeW,
                        cap = StrokeCap.Round
                    )
                    // 中心气囊盖
                    drawCircle(color = bgPanel, radius = 10.5.dp.toPx(), center = center)
                    drawCircle(
                        color = wheelColor,
                        radius = 10.5.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(color = wheelColor.copy(alpha = 0.8f), radius = 3.2.dp.toPx(), center = center)
                    // 顶部 12 点回正红标线
                    drawLine(
                        color = Color(0xFFDC2626),
                        start = Offset(center.x, center.y - wheelR - 3.dp.toPx()),
                        end = Offset(center.x, center.y - wheelR + 3.dp.toPx()),
                        strokeWidth = 3.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorProgressBar(fraction: Float, color: Color, trackColor: Color, heightDp: Int = 6) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color)
        )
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
            .border(1.dp, border, RoundedCornerShape(12.dp))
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
