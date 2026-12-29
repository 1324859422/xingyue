package com.xingyuel.cockpit.ui

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AutomationEngine
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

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
 * V12.8 实时监控台（替换原重复的「全屏仪表」）：
 * - 左半屏：实车核心工况（车速、挡位、转速、油门/刹车双动态进度条、方向盘转角、车内外温、油量续航、机油油耗）
 * - 右半屏：8155 车机系统体检（内存占用 + 一键清内存、CPU 频率/温度、存储空间、实时上下行网速、开机运行时长）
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
    val leftPanel: @Composable (Modifier) -> Unit = { panelMod ->
        // ===== 左半屏：实车核心工况大屏 =====
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(18.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (snapshot.ecarxAvailable) Color(0xFF28A745) else accent))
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

            // 车速 + 转速双大卡
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val spd = snapshot.speedKmh ?: 0
                val rpm = snapshot.rpm ?: 0
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(14.dp))
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.SPEED) }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("实时车速", color = textSecondary, fontSize = 11.sp)
                        Text("动态建模 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$spd", color = Color(0xFF007AFF), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                        Text("km/h", color = textSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    MonitorProgressBar((spd / 160f).coerceIn(0f, 1f), Color(0xFF007AFF), bgPanel)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(14.dp))
                        .bubbleClickable { onSelectDetail(MonitorDetailKind.RPM) }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("发动机转速", color = textSecondary, fontSize = 11.sp)
                        Text("曲线 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$rpm", color = Color(0xFFAF52DE), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                        Text("RPM", color = textSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    MonitorProgressBar((rpm / 6000f).coerceIn(0f, 1f), Color(0xFFAF52DE), bgPanel)
                }
            }

            // 油门 + 刹车双踏板动态条（点击可展开踏板建模与曲线）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.PEDALS) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val accel = (snapshot.accelPercent ?: 0f).coerceIn(0f, 100f)
                val brake = (snapshot.brakePercent ?: 0f).coerceIn(0f, 100f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("油门踏板开合度", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${accel.toInt()}%", color = Color(0xFFFF6B35), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(accel / 100f, Color(0xFFFF6B35), bgPanel, heightDp = 8)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("刹车踏板制动深度", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${brake.toInt()}%", color = Color(0xFFFF3B30), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    MonitorProgressBar(brake / 100f, Color(0xFFFF3B30), bgPanel, heightDp = 8)
                }
            }

            // 4 项核心辅助工况小格
            val steerDeg = snapshot.steeringAngleRaw ?: 0f
            val steerStr = when {
                abs(steerDeg) < 5f -> "已回正 0°"
                steerDeg > 0f -> "左转 ${steerDeg.toInt()}°"
                else -> "右转 ${abs(steerDeg).toInt()}°"
            }
            val inTemp = snapshot.indoorTempC?.let { String.format("%.1f°C", it) } ?: "--"
            val outTemp = snapshot.ambientTempC?.let { String.format("%.1f°C", it) } ?: "--"
            val fuelStr = "${snapshot.fuelPercent.toInt()}% · ${snapshot.rangeKm ?: "--"}km"
            val oilFuelStr = "机油 ${snapshot.oilLevelPct ?: "--"}% · ${snapshot.avgFuelL100?.let { String.format("%.1fL", it) } ?: "--"}"

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonitorMiniTile("方向盘转角 ↗", steerStr, Color(0xFF00C7BE), bgCard, border, textSecondary, Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.STEERING) })
                MonitorMiniTile("车内 / 车外温度 ↗", "$inTemp / $outTemp", Color(0xFF34C759), bgCard, border, textSecondary, Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.TEMP) })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonitorMiniTile("剩余油量 & 续航 ↗", fuelStr, Color(0xFFFF9500), bgCard, border, textSecondary, Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.FUEL) })
                MonitorMiniTile("机油液位 & 油耗 ↗", oilFuelStr, accent, bgCard, border, textSecondary, Modifier.weight(1f).bubbleClickable { onSelectDetail(MonitorDetailKind.OIL_FUEL) })
            }

            // 新增：四轮胎压监测 (TPMS) 卡片（点击弹出底盘建模与参考）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .bubbleClickable { onSelectDetail(MonitorDetailKind.TPMS) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val hasRealTpms = snapshot.tpmsFlBar != null || snapshot.tpmsFrBar != null || snapshot.tpmsRlBar != null || snapshot.tpmsRrBar != null
                val tpmsBadgeText = when {
                    snapshot.tpmsIsLive -> "● 实时胎压 · 建模 ↗"
                    hasRealTpms -> "上次记录 · 等待刷新 ↗"
                    simDriving -> "模拟正常 · 建模 ↗"
                    else -> "行驶后自动唤醒 · 建模 ↗"
                }
                val tpmsBadgeColor = when {
                    snapshot.tpmsIsLive -> Color(0xFF22C55E)
                    hasRealTpms -> Color(0xFFF59E0B)
                    else -> accent
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("四轮胎压监测 (TPMS)", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(tpmsBadgeText, color = tpmsBadgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fun fmtTireBar(v: Float?, simDefault: Float): String {
                        val eff = v ?: if (simDriving) simDefault else null
                        return eff?.let { String.format(java.util.Locale.US, "%.2f bar", it) } ?: "--"
                    }
                    fun fmtTireTemp(t: Int?): String = t?.let { "${it}°C" } ?: if (simDriving) "12°C" else "--"
                    val tires = listOf(
                        Triple("左前", fmtTireBar(snapshot.tpmsFlBar, 2.43f), fmtTireTemp(snapshot.tpmsFlTempC)),
                        Triple("右前", fmtTireBar(snapshot.tpmsFrBar, 2.38f), fmtTireTemp(snapshot.tpmsFrTempC)),
                        Triple("左后", fmtTireBar(snapshot.tpmsRlBar, 2.36f), fmtTireTemp(snapshot.tpmsRlTempC)),
                        Triple("右后", fmtTireBar(snapshot.tpmsRrBar, 2.36f), fmtTireTemp(snapshot.tpmsRrTempC))
                    )
                    val pCol = when {
                        snapshot.tpmsIsLive -> Color(0xFF22C55E)
                        hasRealTpms -> Color(0xFFF59E0B)
                        simDriving -> Color(0xFF28A745)
                        else -> textSecondary
                    }
                    tires.forEach { (wName, wBar, wTemp) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgPanel)
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(wName, color = textSecondary, fontSize = 9.5.sp)
                            Text(wBar, color = pCol, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            Text(wTemp, color = textSecondary, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

    }
    val rightPanel: @Composable (Modifier) -> Unit = { panelMod ->
        // ===== 右半屏：8155 车机系统资源检测 =====
        Column(
            modifier = panelMod
                .clip(RoundedCornerShape(18.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("车机系统资源检测", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${Build.MODEL} · Android ${Build.VERSION.RELEASE}", color = textSecondary, fontSize = 10.sp)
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
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("一键清内存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 内存占用大卡
            val ramColor = when {
                sysStats.ramPct >= 85 -> Color(0xFFFF3B30)
                sysStats.ramPct >= 68 -> Color(0xFFFF9500)
                else -> Color(0xFF28A745)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("运行内存 (RAM)", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${String.format("%.2f", sysStats.usedRamMb / 1024f)} / ${String.format("%.2f", sysStats.totalRamMb / 1024f)} GB (${sysStats.ramPct}%)",
                        color = ramColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                MonitorProgressBar(sysStats.ramPct / 100f, ramColor, bgPanel, heightDp = 8)
                Text(
                    when {
                        sysStats.ramPct >= 85 -> "内存偏高，建议点右上角「一键清内存」"
                        sysStats.ramPct >= 68 -> "内存占用正常，可流畅多任务运行"
                        else -> "内存充裕，车机状态极佳"
                    },
                    color = textSecondary,
                    fontSize = 10.sp
                )
            }

            // 存储空间卡
            val stColor = if (sysStats.storagePct >= 85) Color(0xFFFF3B30) else Color(0xFF007AFF)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("车机内部存储", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "已用 ${String.format("%.1f", sysStats.usedStorageGb)} / ${String.format("%.1f", sysStats.totalStorageGb)} GB (${sysStats.storagePct}%)",
                        color = stColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                MonitorProgressBar(sysStats.storagePct / 100f, stColor, bgPanel, heightDp = 7)
            }

            // CPU / 芯片温度 / 实时网速 / 运行时长
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cpuText = buildString {
                    append(sysStats.cpuFreqMhz?.let { "${it} MHz" } ?: "${Runtime.getRuntime().availableProcessors()} 核运行中")
                }
                val tempText = sysStats.cpuTempC?.let { String.format("%.1f °C", it) } ?: "系统限制读取"
                MonitorMiniTile("CPU 主频 / 核心", cpuText, Color(0xFF5856D6), bgCard, border, textSecondary, Modifier.weight(1f))
                MonitorMiniTile("芯片 / 机身温度", tempText, Color(0xFFFF9500), bgCard, border, textSecondary, Modifier.weight(1f))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val netText = "↓${formatSpeed(sysStats.rxKbps)}  ↑${formatSpeed(sysStats.txKbps)}"
                MonitorMiniTile("实时车机网速", netText, Color(0xFF00B4D8), bgCard, border, textSecondary, Modifier.weight(1f))
                MonitorMiniTile("本次开机时长", sysStats.uptimeText, Color(0xFF34C759), bgCard, border, textSecondary, Modifier.weight(1f))
            }
        }
    }

    val autoStatus by AutomationEngine.status.collectAsState()
    var livePopup by remember { mutableStateOf(CarZonePopup.NONE) }
    var liveFrontDefrost by remember { mutableStateOf(false) }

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
            if (isCompact) {
                leftPanel(Modifier.fillMaxWidth())
                rightPanel(Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    leftPanel(Modifier.weight(1.08f))
                    rightPanel(Modifier.weight(0.95f))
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
            .clip(RoundedCornerShape(13.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 10.5.sp)
        Text(value, color = valueColor, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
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
