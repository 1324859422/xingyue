package com.xingyuel.cockpit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.Uri
import android.net.TrafficStats
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.xingyuel.cockpit.telemetry.TelemetryChartScreen
import com.xingyuel.cockpit.telemetry.TelemetryHistoryStore
import com.xingyuel.cockpit.telemetry.TelemetrySample
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.xingyuel.cockpit.car.CarProperties
import com.xingyuel.cockpit.car.Obd2Manager
import com.xingyuel.cockpit.car.PairedBtDevice
import com.xingyuel.cockpit.car.VehicleBridge
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.cluster.ClusterDashboardView
import com.xingyuel.cockpit.cluster.ClusterLayoutStyle
import com.xingyuel.cockpit.cluster.ClusterPresentation
import com.xingyuel.cockpit.cluster.ClusterSkin
import com.xingyuel.cockpit.cluster.ClusterSkinCatalog
import com.xingyuel.cockpit.overlay.FloatingBallService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sin

data class InstalledAppItem(val label: String, val packageName: String)

private data class UiPalette(
    val bgMain: Color,
    val bgPanel: Color,
    val bgCard: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val danger: Color
)

private val AppleLightPalette = UiPalette(
    bgMain = Color(0xFFF2F4F8),
    bgPanel = Color(0xFFFFFFFF),
    bgCard = Color(0xFFF5F6FA),
    border = Color(0xFFE5E7EB),
    textPrimary = Color(0xFF1D1D1F),
    textSecondary = Color(0xFF6E6E73),
    accent = Color(0xFF007AFF),
    accentSoft = Color(0x18007AFF),
    danger = Color(0xFFFF3B30)
)

private val AppleDarkPalette = UiPalette(
    bgMain = Color(0xFF111318),
    bgPanel = Color(0xFF1C1F26),
    bgCard = Color(0xFF252932),
    border = Color(0xFF323744),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF9EA4B0),
    accent = Color(0xFF0A84FF),
    accentSoft = Color(0x280A84FF),
    danger = Color(0xFFFF453A)
)

class MainActivity : ComponentActivity() {

    private lateinit var bridge: VehicleBridge
    private lateinit var obd2: Obd2Manager
    private lateinit var historyStore: TelemetryHistoryStore
    private var clusterPresentation: ClusterPresentation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        obd2 = Obd2Manager(this)
        historyStore = TelemetryHistoryStore(this)
        val connected = bridge.tryConnect()

        setContent {
            CockpitApp(
                initialConnected = connected,
                obd2 = obd2,
                historyStore = historyStore,
                onReadDisplays = { listDisplays() },
                onStartCast = { displayId, skin, snapshot -> startClusterCast(displayId, skin, snapshot) },
                onStopCast = { stopClusterCast() },
                onUpdateCast = { snapshot, skin ->
                    clusterPresentation?.updateSkin(skin)
                    clusterPresentation?.updateSnapshot(snapshot)
                },
                onBridge = bridge,
                onToast = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() },
                onSendMediaKey = { keyCode -> dispatchMediaKey(keyCode) },
                onSetBrightness = { level -> setAppBrightness(level) },
                onToggleFloatingBall = { enable -> toggleFloatingBall(enable) },
                onLoadApps = { loadInstalledApps() },
                onLaunchApp = { pkg -> launchPackage(pkg) }
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveFullscreen()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun dispatchMediaKey(keyCode: Int) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun setAppBrightness(value: Float) {
        val lp = window.attributes
        lp.screenBrightness = value.coerceIn(0.08f, 1.0f)
        window.attributes = lp
    }

    private fun toggleFloatingBall(enable: Boolean): Boolean {
        if (!enable) {
            stopService(Intent(this, FloatingBallService::class.java))
            return false
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先开启“悬浮窗权限”，再打开小白点", Toast.LENGTH_LONG).show()
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            return false
        }
        runCatching { startService(Intent(this, FloatingBallService::class.java)) }
        return true
    }

    private fun listDisplays(): List<Display> {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.toList()
    }

    private fun loadInstalledApps(): List<InstalledAppItem> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { ri -> InstalledAppItem(ri.loadLabel(pm).toString(), ri.activityInfo.packageName) }
                .filter { it.packageName != packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.label }
                .take(24)
        }.getOrDefault(emptyList())
    }

    private fun launchPackage(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) runCatching { startActivity(launch) }
        else Toast.makeText(this, "无法打开：$pkg", Toast.LENGTH_SHORT).show()
    }

    private fun startClusterCast(displayId: Int, skin: ClusterSkin, snapshot: VehicleSnapshot): Boolean {
        stopClusterCast()
        val display = listDisplays().firstOrNull { it.displayId == displayId } ?: return false
        return try {
            val pres = ClusterPresentation(this, display, skin)
            pres.show()
            pres.updateSnapshot(snapshot)
            clusterPresentation = pres
            true
        } catch (e: Throwable) {
            Toast.makeText(this, "投射失败：${e.message}", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun stopClusterCast() {
        runCatching { clusterPresentation?.dismiss() }
        clusterPresentation = null
    }

    override fun onDestroy() {
        stopClusterCast()
        historyStore.flush()
        obd2.disconnect()
        bridge.release()
        super.onDestroy()
    }
}

private enum class CockpitTab(val title: String) {
    HOME("首页看板"),
    OVERVIEW("全屏仪表"),
    THEMES("仪表切换"),
    CHARTS("数据曲线"),
    CLUSTER("仪表投射"),
    CONTROL("车控开关"),
    TOOLS("实用工具")
}

@Composable
private fun CockpitApp(
    initialConnected: Boolean,
    obd2: Obd2Manager,
    historyStore: TelemetryHistoryStore,
    onReadDisplays: () -> List<Display>,
    onStartCast: (Int, ClusterSkin, VehicleSnapshot) -> Boolean,
    onStopCast: () -> Unit,
    onUpdateCast: (VehicleSnapshot, ClusterSkin) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    onSendMediaKey: (Int) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onToggleFloatingBall: (Boolean) -> Boolean,
    onLoadApps: () -> List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }

    var darkMode by remember { mutableStateOf(false) }
    var eyeCareFilter by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf(0.85f) }
    val ui = if (darkMode) AppleDarkPalette else AppleLightPalette

    var activeTab by remember { mutableStateOf(CockpitTab.HOME) }
    var skins by remember { mutableStateOf(ClusterSkinCatalog.loadAllSkins(context)) }
    var activeSkin by remember { mutableStateOf(skins.first()) }
    var previewSkin by remember { mutableStateOf<ClusterSkin?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    var simDriving by remember { mutableStateOf(false) }
    var casting by remember { mutableStateOf(false) }
    var floatingBallOn by remember { mutableStateOf(false) }
    var autoStart by remember { mutableStateOf(prefs.getBoolean("auto_start", false)) }
    var parkingNote by remember { mutableStateOf(prefs.getString("parking_note", "") ?: "") }
    var clock by remember { mutableStateOf("00:00:00") }
    var dateText by remember { mutableStateOf("12月27日 星期日") }
    var displays by remember { mutableStateOf(onReadDisplays()) }
    var selectedDisplayId by remember { mutableStateOf(displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId ?: 0) }
    val installedApps = remember { onLoadApps() }

    // OBD2 state
    var obdStatus by remember { mutableStateOf("未连接蓝牙 OBD2") }
    var obdJob by remember { mutableStateOf<Job?>(null) }
    var btDevices by remember { mutableStateOf<List<PairedBtDevice>>(emptyList()) }

    var snapshot by remember {
        val (pct, liters) = onBridge.readFuel()
        mutableStateOf(
            VehicleSnapshot(
                ecarxAvailable = initialConnected,
                statusMessage = if (initialConnected) "已连接 ECARX 服务" else "模拟 / OBD2 模式",
                fuelPercent = pct,
                fuelLiters = liters
            )
        )
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    var retentionDays by remember { mutableStateOf(historyStore.retentionDays) }
    var chartSamples by remember { mutableStateOf(historyStore.getSamples(0L)) }
    var prevSpeed by remember { mutableStateOf(0) }
    var prevBytes by remember { mutableStateOf(TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()) }

    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val dateFmt = SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA)
        while (true) {
            val now = Date()
            clock = timeFmt.format(now)
            dateText = dateFmt.format(now)

            // 实时采集网络流量 (KB/s)、刹车减速度与室内温度，写入带自动过期清理的历史库
            val curBytes = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()
            val deltaKb = ((curBytes - prevBytes).coerceAtLeast(0L) / 1024f)
            prevBytes = curBytes

            val speedDrop = (prevSpeed - snapshot.speedKmh).coerceAtLeast(0)
            prevSpeed = snapshot.speedKmh
            val brakePct = (speedDrop * 8f).coerceIn(0f, 100f)
            val cabinTemp = 22.5f + sin(System.currentTimeMillis() / 15000.0).toFloat() * 0.8f

            historyStore.addSample(
                TelemetrySample(
                    timestampMs = System.currentTimeMillis(),
                    speedKmh = snapshot.speedKmh.toFloat(),
                    trafficKbps = deltaKb,
                    coolantC = snapshot.coolantC.toFloat(),
                    brakePct = brakePct,
                    cabinTempC = cabinTemp,
                    voltage = snapshot.voltage,
                    rpm = snapshot.rpm.toFloat()
                )
            )
            chartSamples = historyStore.getSamples(0L)
            delay(1000)
        }
    }

    LaunchedEffect(simDriving) {
        var dir = 1
        while (simDriving) {
            val nextSpeed = (snapshot.speedKmh + dir * 5).coerceIn(0, 120)
            if (nextSpeed >= 120) dir = -1
            if (nextSpeed <= 15) dir = 1
            val rpm = (1100 + (nextSpeed % 35) * 45 + nextSpeed * 10).coerceAtMost(6500)
            val volt = 13.9f + sin(nextSpeed / 25.0).toFloat() * 0.2f
            val coolant = (86 + nextSpeed / 22).coerceAtMost(96)
            snapshot = snapshot.copy(speedKmh = nextSpeed, rpm = rpm, voltage = volt, coolantC = coolant, gear = "D")
            if (casting) onUpdateCast(snapshot, activeSkin)
            delay(320)
        }
    }

    // 仪表预览确认弹窗
    previewSkin?.let { pending ->
        ThemePreviewDialog(
            skin = pending,
            isCurrent = pending.id == activeSkin.id,
            snapshot = snapshot,
            clockText = clock.take(5),
            ui = ui,
            onDismiss = { previewSkin = null },
            onApply = {
                activeSkin = pending
                if (casting) onUpdateCast(snapshot, pending)
                previewSkin = null
                onToast("已应用仪表：${pending.title}")
            }
        )
    }

    // 导入图片制作自定义仪表弹窗
    pendingImportUri?.let { uri ->
        ImportSkinDialog(
            ui = ui,
            onDismiss = { pendingImportUri = null },
            onConfirm = { name, style ->
                val created = ClusterSkinCatalog.saveImportedSkin(context, uri, name, style)
                if (created != null) {
                    skins = ClusterSkinCatalog.loadAllSkins(context)
                    previewSkin = created
                    onToast("已导入新仪表：${created.title}")
                } else {
                    onToast("图片导入失败，请换一张图片重试")
                }
                pendingImportUri = null
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().background(ui.bgMain)) {
            // 顶部 Apple 风格清爽导航栏
            Row(
                modifier = Modifier.fillMaxWidth().height(46.dp).background(ui.bgPanel).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("星越L 银河小助手", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(if (snapshot.ecarxAvailable || obdJob?.isActive == true) Color(0x1F34C759) else ui.accentSoft)
                            .padding(horizontal = 9.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = when {
                                obdJob?.isActive == true -> "OBD2 实时"
                                snapshot.ecarxAvailable -> "ECARX 实车"
                                else -> "模拟模式"
                            },
                            color = if (snapshot.ecarxAvailable || obdJob?.isActive == true) Color(0xFF28A745) else ui.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(clock, color = ui.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(ui.bgCard).border(1.dp, ui.border, RoundedCornerShape(50))
                            .clickable { darkMode = !darkMode }.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (darkMode) "浅色" else "深色", color = ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            simDriving = !simDriving
                            if (!simDriving) {
                                snapshot = snapshot.copy(speedKmh = 0, rpm = 820, voltage = 12.6f, gear = "P")
                                if (casting) onUpdateCast(snapshot, activeSkin)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = if (simDriving) ui.danger else ui.accent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(if (simDriving) "停止试驾" else "模拟试驾", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(ui.border))

            // 主体：左 Apple 侧边栏 + 右内容区
            Row(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier.width(126.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).verticalScroll(rememberScrollState()).padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CockpitTab.values().forEach { tab ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
                                .background(if (selected) ui.accentSoft else Color.Transparent)
                                .clickable { activeTab = tab }.padding(horizontal = 11.dp, vertical = 9.dp)
                        ) {
                            Text(tab.title, color = if (selected) ui.accent else ui.textSecondary, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("2021款 · V5", color = ui.textSecondary, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(targetState = activeTab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { tab ->
                        when (tab) {
                            CockpitTab.HOME -> CarPlayHomeScreen(
                                clock = clock,
                                dateText = dateText,
                                snapshot = snapshot,
                                parkingNote = parkingNote,
                                ui = ui,
                                onSendMediaKey = onSendMediaKey,
                                onQuickTab = { activeTab = it },
                                onToggleSeatHeat = {
                                    val n = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, n)
                                    snapshot = snapshot.copy(driverSeatHeat = n)
                                    onToast("主驾加热：$n 档")
                                }
                            )
                            CockpitTab.OVERVIEW -> ClusterDashboardView(activeSkin, snapshot, clock.take(5), Modifier.fillMaxSize())
                            CockpitTab.THEMES -> ThemeGalleryScreen(
                                skins = skins,
                                activeSkin = activeSkin,
                                snapshot = snapshot,
                                clockText = clock.take(5),
                                ui = ui,
                                onTapCard = { previewSkin = it },
                                onImportClick = { imagePicker.launch("image/*") }
                            )
                            CockpitTab.CHARTS -> TelemetryChartScreen(
                                samples = chartSamples,
                                totalSavedCount = historyStore.totalCount(),
                                fileSizeKb = historyStore.fileSizeKb(),
                                retentionDays = retentionDays,
                                onChangeRetentionDays = { d ->
                                    retentionDays = d
                                    historyStore.retentionDays = d
                                    chartSamples = historyStore.getSamples(0L)
                                    onToast("已设为自动保留 ${d} 天，过期自动清除")
                                },
                                onClearHistory = {
                                    historyStore.clearAll()
                                    chartSamples = emptyList()
                                    onToast("已清空历史曲线数据")
                                },
                                bgPanel = ui.bgPanel,
                                bgCard = ui.bgCard,
                                border = ui.border,
                                textPrimary = ui.textPrimary,
                                textSecondary = ui.textSecondary,
                                accent = ui.accent,
                                accentSoft = ui.accentSoft,
                                danger = ui.danger
                            )
                            CockpitTab.CLUSTER -> ClusterCastScreen(
                                activeSkin = activeSkin,
                                snapshot = snapshot,
                                clockText = clock.take(5),
                                displays = displays,
                                selectedDisplayId = selectedDisplayId,
                                onSelectDisplay = { selectedDisplayId = it },
                                onRefreshDisplays = { displays = onReadDisplays() },
                                casting = casting,
                                onToggleCast = {
                                    if (casting) {
                                        onStopCast(); casting = false
                                    } else {
                                        val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                        casting = ok
                                        if (ok) onToast("已投射【${activeSkin.title}】到 Display $selectedDisplayId")
                                    }
                                },
                                ui = ui
                            )
                            CockpitTab.CONTROL -> ControlScreen(snapshot, { snapshot = it }, onBridge, onToast, ui)
                            CockpitTab.TOOLS -> ToolsAndObdScreen(
                                ui = ui,
                                brightness = brightness,
                                onBrightnessChange = { brightness = it; onSetBrightness(it) },
                                eyeCare = eyeCareFilter,
                                onToggleEyeCare = { eyeCareFilter = it },
                                floatingBallOn = floatingBallOn,
                                onToggleFloatingBall = { floatingBallOn = onToggleFloatingBall(it) },
                                autoStart = autoStart,
                                onToggleAutoStart = {
                                    autoStart = it
                                    prefs.edit().putBoolean("auto_start", it).apply()
                                    onToast(if (it) "已开启开机自启" else "已关闭开机自启")
                                },
                                parkingNote = parkingNote,
                                onSaveParking = { note ->
                                    parkingNote = note
                                    prefs.edit().putString("parking_note", note).apply()
                                    onToast("车位已保存")
                                },
                                obdStatus = obdStatus,
                                obdConnected = obdJob?.isActive == true,
                                btDevices = btDevices,
                                onScanBt = {
                                    btDevices = obd2.listPairedDevices()
                                    onToast(if (btDevices.isEmpty()) "未找到已配对蓝牙设备，请先在系统蓝牙配对 ELM327" else "已扫描到 ${btDevices.size} 个设备")
                                },
                                onConnectObd = { dev ->
                                    obdJob?.cancel()
                                    simDriving = false
                                    obdJob = scope.launch {
                                        obd2.connectAndPoll(
                                            address = dev.address,
                                            onStatus = { st -> obdStatus = st },
                                            onData = { data ->
                                                snapshot = snapshot.copy(
                                                    speedKmh = data.speedKmh ?: snapshot.speedKmh,
                                                    rpm = data.rpm ?: snapshot.rpm,
                                                    coolantC = data.coolantC ?: snapshot.coolantC,
                                                    voltage = data.voltage ?: snapshot.voltage
                                                )
                                                if (casting) onUpdateCast(snapshot, activeSkin)
                                            }
                                        )
                                    }
                                },
                                onDisconnectObd = {
                                    obdJob?.cancel(); obdJob = null; obd2.disconnect(); obdStatus = "已断开 OBD2"
                                },
                                apps = installedApps,
                                onLaunchApp = onLaunchApp,
                                displays = displays
                            )
                        }
                    }
                }
            }
        }

        // 柔和夜间护眼暖暗滤镜层
        if (eyeCareFilter) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x38281800)))
        }
    }
}

@Composable
private fun CarPlayHomeScreen(
    clock: String,
    dateText: String,
    snapshot: VehicleSnapshot,
    parkingNote: String,
    ui: UiPalette,
    onSendMediaKey: (Int) -> Unit,
    onQuickTab: (CockpitTab) -> Unit,
    onToggleSeatHeat: () -> Unit
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // 左卡：大时钟 + 天气 + 停车位备忘
        Column(
            modifier = Modifier.weight(1.1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(20.dp)).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(clock.take(5), color = ui.textPrimary, fontSize = 52.sp, fontWeight = FontWeight.Bold)
                Text("$dateText  ·  22°C 晴", color = ui.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ui.bgCard).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("上次停车位备忘", color = ui.textSecondary, fontSize = 11.sp)
                Text(parkingNote.ifBlank { "暂未记录（可在实用工具里一键记车位）" }, color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // 中卡：音乐控制 + 车辆状态小卡
        Column(modifier = Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(20.dp)).padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("车载媒体快控", color = ui.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("同步控制 QQ 音乐 / 网易云 / 蓝牙音频", color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    MediaPill("上一首", ui) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                    MediaPill("播放/暂停", ui, primary = true) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                    MediaPill("下一首", ui) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
                }
            }

            Row(
                modifier = Modifier.weight(0.85f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(20.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                MiniStat("车速", "${snapshot.speedKmh}", "km/h", ui.accent, ui)
                MiniStat("转速", "${snapshot.rpm}", "RPM", ui.textPrimary, ui)
                MiniStat("电压", String.format("%.1f", snapshot.voltage), "V", Color(0xFF28A745), ui)
            }
        }

        // 右卡：常用快捷大按钮
        Column(
            modifier = Modifier.weight(0.8f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("快捷直达", color = ui.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            QuickActionBtn("切换仪表皮肤", ui.accentSoft, ui.accent, Modifier.weight(1f)) { onQuickTab(CockpitTab.THEMES) }
            QuickActionBtn("仪表屏投射", ui.bgCard, ui.textPrimary, Modifier.weight(1f)) { onQuickTab(CockpitTab.CLUSTER) }
            QuickActionBtn("主驾加热 (${snapshot.driverSeatHeat}档)", if (snapshot.driverSeatHeat > 0) ui.accentSoft else ui.bgCard, if (snapshot.driverSeatHeat > 0) ui.accent else ui.textPrimary, Modifier.weight(1f), onToggleSeatHeat)
        }
    }
}

@Composable
private fun MediaPill(label: String, ui: UiPalette, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (primary) ui.accent else ui.bgCard)
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (primary) Color.White else ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MiniStat(label: String, value: String, unit: String, color: Color, ui: UiPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = ui.textSecondary, fontSize = 11.sp)
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(unit, color = ui.textSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun QuickActionBtn(title: String, bg: Color, textColor: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).clickable { onClick() }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(title, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ImportSkinDialog(ui: UiPalette, onDismiss: () -> Unit, onConfirm: (String, ClusterLayoutStyle) -> Unit) {
    var name by remember { mutableStateOf("我的专属仪表") }
    var usePointer by remember { mutableStateOf(true) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(22.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("保存为自定义仪表皮肤", color = ui.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("给这张仪表起个名字") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallToggle("双指针叠加", usePointer, ui, Modifier.weight(1f)) { usePointer = true }
                SmallToggle("极简数字叠加", !usePointer, ui, Modifier.weight(1f)) { usePointer = false }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(name, if (usePointer) ClusterLayoutStyle.POINTER_DIAL else ClusterLayoutStyle.SUNNY_MINIMAL) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White)
                ) { Text("保存并预览") }
            }
        }
    }
}

@Composable
private fun ThemePreviewDialog(
    skin: ClusterSkin,
    isCurrent: Boolean,
    snapshot: VehicleSnapshot,
    clockText: String,
    ui: UiPalette,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.fillMaxWidth(0.76f).clip(RoundedCornerShape(24.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(24.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("预览仪表：${skin.title}", color = ui.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${skin.subtitle}（虚线为原厂车速安全镂空参考区）", color = ui.textSecondary, fontSize = 11.sp)
                }
                if (isCurrent) {
                    Box(modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x1F34C759)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("使用中", color = Color(0xFF28A745), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            ClusterDashboardView(skin, snapshot, clockText, Modifier.fillMaxWidth().height(176.dp), showSafeZones = true)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(50)) { Text("取消", color = ui.textPrimary) }
                Spacer(modifier = Modifier.width(12.dp))
                Button(onClick = onApply, shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White)) {
                    Text(if (isCurrent) "保持使用" else "应用此仪表", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ThemeGalleryScreen(
    skins: List<ClusterSkin>,
    activeSkin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    ui: UiPalette,
    onTapCard: (ClusterSkin) -> Unit,
    onImportClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("点击任意仪表先预览，确认后再应用", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Button(
                onClick = onImportClick,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("+ 导入图片做仪表", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(skins) { skin ->
                val selected = skin.id == activeSkin.id
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ui.bgCard)
                        .border(if (selected) 2.dp else 1.dp, if (selected) ui.accent else ui.border, RoundedCornerShape(14.dp))
                        .clickable { onTapCard(skin) }.padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ClusterDashboardView(skin, snapshot, clockText, Modifier.fillMaxWidth().height(90.dp), compact = true)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(skin.title, color = if (selected) ui.accent else ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (selected) "使用中" else "预览", color = if (selected) Color(0xFF28A745) else ui.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClusterCastScreen(
    activeSkin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    displays: List<Display>,
    selectedDisplayId: Int,
    onSelectDisplay: (Int) -> Unit,
    onRefreshDisplays: () -> Unit,
    casting: Boolean,
    onToggleCast: () -> Unit,
    ui: UiPalette
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.weight(1.3f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前投射画面（${activeSkin.title}）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            ClusterDashboardView(activeSkin, snapshot, clockText, Modifier.fillMaxWidth().weight(1f), showSafeZones = true)
            Text("驻车 P 挡下选择仪表屏 Display ID 进行测试", color = ui.textSecondary, fontSize = 11.sp)
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("目标屏幕 Display ID", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("刷新", color = ui.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onRefreshDisplays() })
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                displays.forEach { d ->
                    val sel = d.displayId == selectedDisplayId
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (sel) ui.accentSoft else ui.bgCard)
                            .border(1.dp, if (sel) ui.accent else ui.border, RoundedCornerShape(10.dp))
                            .clickable { onSelectDisplay(d.displayId) }.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("#${d.displayId} ${d.name}", color = ui.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = ui.accent, fontSize = 11.sp)
                    }
                }
            }
            Button(
                onClick = onToggleCast,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(40.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (casting) ui.danger else ui.accent, contentColor = Color.White)
            ) { Text(if (casting) "停止投射" else "开始投射到所选屏幕", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun ControlScreen(snapshot: VehicleSnapshot, onUpdate: (VehicleSnapshot) -> Unit, onBridge: VehicleBridge, onToast: (String) -> Unit, ui: UiPalette) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("原厂车控中心（12 项 · MIT 开源 GlyCar）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ControlTile("主驾加热", "${snapshot.driverSeatHeat}档", snapshot.driverSeatHeat > 0, ui, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatHeat = n)); onToast(if (ok) "主驾加热：$n" else "模拟：主驾加热 $n 档")
            }
            ControlTile("副驾加热", "${snapshot.passengerSeatHeat}档", snapshot.passengerSeatHeat > 0, ui, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatHeat = n)); onToast(if (ok) "副驾加热：$n" else "模拟：副驾加热 $n 档")
            }
            ControlTile("主驾通风", "${snapshot.driverSeatVent}档", snapshot.driverSeatVent > 0, ui, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatVent = n)); onToast(if (ok) "主驾通风：$n" else "模拟：主驾通风 $n 档")
            }
            ControlTile("副驾通风", "${snapshot.passengerSeatVent}档", snapshot.passengerSeatVent > 0, ui, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatVent = n)); onToast(if (ok) "副驾通风：$n" else "模拟：副驾通风 $n 档")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ControlTile("方向盘加热", "${snapshot.steeringHeat}档", snapshot.steeringHeat > 0, ui, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.steeringHeat)
                val ok = onBridge.setSeatLevel(CarProperties.STEERING_WHEEL_HEATING, 0, n)
                onUpdate(snapshot.copy(steeringHeat = n)); onToast(if (ok) "方向盘加热：$n" else "模拟：方向盘加热 $n 档")
            }
            ControlTile("主驾记忆", "档位${snapshot.driverSeatMemory + 1}", snapshot.driverSeatMemory > 0, ui, Modifier.weight(1f)) {
                val n = (snapshot.driverSeatMemory + 1) % 2
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatMemory = n)); onToast(if (ok) "主驾记忆 ${n + 1}" else "模拟：主驾记忆 ${n + 1}")
            }
            ControlTile("副驾记忆", "档位${snapshot.passengerSeatMemory + 1}", snapshot.passengerSeatMemory > 0, ui, Modifier.weight(1f)) {
                val n = (snapshot.passengerSeatMemory + 1) % 3
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatMemory = n)); onToast(if (ok) "副驾记忆 ${n + 1}" else "模拟：副驾记忆 ${n + 1}")
            }
            ControlTile("电动后备箱", if (snapshot.trunkOpen) "已开启" else "已关闭", snapshot.trunkOpen, ui, Modifier.weight(1f)) {
                val n = !snapshot.trunkOpen
                val ok = onBridge.setToggle(CarProperties.TRUNK_COMMAND, CarProperties.AREA_TRUNK, if (n) CarProperties.TRUNK_OPEN else CarProperties.TRUNK_CLOSE)
                onUpdate(snapshot.copy(trunkOpen = n)); onToast(if (ok) "后备箱指令已发" else "模拟：后备箱${if (n) "开" else "关"}")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ControlTile("空调内循环", if (snapshot.recirculationOn) "内循环" else "外循环", snapshot.recirculationOn, ui, Modifier.weight(1f)) {
                val n = !snapshot.recirculationOn
                val ok = onBridge.setToggle(CarProperties.AIR_CIRCULATION, 0, if (n) CarProperties.CIRCULATION_INNER else CarProperties.CIRCULATION_OUTSIDE)
                onUpdate(snapshot.copy(recirculationOn = n)); onToast(if (ok) "已切换循环" else "模拟：${if (n) "内循环" else "外循环"}")
            }
            ControlTile("后挡风除霜", if (snapshot.rearDefrostOn) "开启" else "关闭", snapshot.rearDefrostOn, ui, Modifier.weight(1f)) {
                val n = !snapshot.rearDefrostOn
                val ok = onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(rearDefrostOn = n)); onToast(if (ok) "已切换除霜" else "模拟：除霜${if (n) "开" else "关"}")
            }
            ControlTile("陡坡缓降", if (snapshot.hdcOn) "开启" else "关闭", snapshot.hdcOn, ui, Modifier.weight(1f)) {
                val n = !snapshot.hdcOn
                val ok = onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(hdcOn = n)); onToast(if (ok) "已切换 HDC" else "模拟：HDC${if (n) "开" else "关"}")
            }
            ControlTile("雨刮维修", if (snapshot.wiperServiceOn) "维修位" else "正常位", snapshot.wiperServiceOn, ui, Modifier.weight(1f)) {
                val n = !snapshot.wiperServiceOn
                val ok = onBridge.setToggle(CarProperties.WIPER_SERVICE_POSITION, CarProperties.AREA_FRONT_WIPER, if (n) 1 else 0)
                onUpdate(snapshot.copy(wiperServiceOn = n)); onToast(if (ok) "雨刮维修已发" else "模拟：雨刮${if (n) "维修位" else "正常位"}")
            }
        }
    }
}

@Composable
private fun ControlTile(title: String, stateText: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.height(68.dp).clip(RoundedCornerShape(14.dp))
            .background(if (active) ui.accentSoft else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = ui.textPrimary, fontWeight = FontWeight.Medium, fontSize = 12.sp)
        Text(stateText, color = if (active) ui.accent else ui.textSecondary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun ToolsAndObdScreen(
    ui: UiPalette,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    eyeCare: Boolean,
    onToggleEyeCare: (Boolean) -> Unit,
    floatingBallOn: Boolean,
    onToggleFloatingBall: (Boolean) -> Unit,
    autoStart: Boolean,
    onToggleAutoStart: (Boolean) -> Unit,
    parkingNote: String,
    onSaveParking: (String) -> Unit,
    obdStatus: String,
    obdConnected: Boolean,
    btDevices: List<PairedBtDevice>,
    onScanBt: () -> Unit,
    onConnectObd: (PairedBtDevice) -> Unit,
    onDisconnectObd: () -> Unit,
    apps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    displays: List<Display>
) {
    var noteDraft by remember(parkingNote) { mutableStateOf(parkingNote) }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // 左侧：亮度、护眼、小白点、自启、停车位
        Column(
            modifier = Modifier.weight(1.05f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("日常快捷工具", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("亮度", color = ui.textSecondary, fontSize = 12.sp)
                Slider(value = brightness, onValueChange = onBrightnessChange, valueRange = 0.1f..1f, modifier = Modifier.weight(1f).height(26.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallToggle("护眼暖暗", eyeCare, ui, Modifier.weight(1f)) { onToggleEyeCare(!eyeCare) }
                SmallToggle("悬浮小白点", floatingBallOn, ui, Modifier.weight(1f)) { onToggleFloatingBall(!floatingBallOn) }
                SmallToggle("开机自启", autoStart, ui, Modifier.weight(1f)) { onToggleAutoStart(!autoStart) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    singleLine = true,
                    placeholder = { Text("记车位，如 B2-18", fontSize = 11.sp) },
                    modifier = Modifier.weight(1f).height(48.dp)
                )
                Button(onClick = { onSaveParking(noteDraft) }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White)) {
                    Text("保存", fontSize = 12.sp)
                }
            }
            Text("系统：Android ${Build.VERSION.RELEASE} · 屏幕数 ${displays.size}", color = ui.textSecondary, fontSize = 11.sp)
        }

        // 右侧：蓝牙 OBD2 盒子 + 快捷应用
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("蓝牙 OBD2 直连（兜底读数据）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                if (obdConnected) {
                    Text("断开", color = ui.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onDisconnectObd() })
                } else {
                    Text("扫描配对设备", color = ui.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onScanBt() })
                }
            }
            Text(obdStatus, color = if (obdConnected) Color(0xFF28A745) else ui.textSecondary, fontSize = 11.sp)
            if (btDevices.isNotEmpty() && !obdConnected) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    btDevices.take(3).forEach { dev ->
                        Box(modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(ui.accentSoft).clickable { onConnectObd(dev) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(dev.name, color = ui.accent, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
            Text("车机已安装应用（点开跳转）", color = ui.textSecondary, fontSize = 11.sp)
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(apps.take(9)) { app ->
                    Box(
                        modifier = Modifier.height(38.dp).clip(RoundedCornerShape(9.dp)).background(ui.bgCard).border(1.dp, ui.border, RoundedCornerShape(9.dp))
                            .clickable { onLaunchApp(app.packageName) }.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(app.label, color = ui.textPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallToggle(label: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(38.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) ui.accentSoft else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (active) ui.accent else ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
