package com.xingyuel.cockpit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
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
import com.xingyuel.cockpit.cluster.GeelyDimProjection
import com.xingyuel.cockpit.overlay.FloatingBallService
import com.xingyuel.cockpit.telemetry.CurveMetric
import com.xingyuel.cockpit.telemetry.TelemetryChartScreen
import com.xingyuel.cockpit.telemetry.TelemetryHistoryStore
import com.xingyuel.cockpit.telemetry.TelemetrySample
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
    private var dimSwitchActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        obd2 = Obd2Manager(this)
        historyStore = TelemetryHistoryStore(this)
        val connected = bridge.tryConnect()

        setContent {
            // 针对星越L 1920x720 160dpi 低密度车机屏自动放大到 CarPlay 标准尺寸
            val cfg = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val targetDensity = if (cfg.screenWidthDp >= 1000 && baseDensity.density <= 1.35f) {
                Density(density = 1.75f, fontScale = 1.0f)
            } else {
                baseDensity
            }

            CompositionLocalProvider(LocalDensity provides targetDensity) {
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
                    onAdjustVolume = { delta -> adjustMusicVolume(delta) },
                    onSetBrightness = { level -> setAppBrightness(level) },
                    onToggleFloatingBall = { enable -> toggleFloatingBall(enable) },
                    onLoadApps = { loadInstalledApps() },
                    onLaunchApp = { pkg -> launchPackage(pkg) }
                )
            }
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

    /** 多通道发送媒体按键（带时间戳 + AudioManager + 广播），兼容车机第三方音乐与蓝牙音乐 */
    private fun dispatchMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0)
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
        }
        runCatching {
            sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, down))
            sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, up))
        }
    }

    private fun adjustMusicVolume(delta: Int) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val dir = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        }
    }

    private fun setAppBrightness(value: Float) {
        val clamped = value.coerceIn(0.08f, 1.0f)
        val lp = window.attributes
        lp.screenBrightness = clamped
        window.attributes = lp
        if (Settings.System.canWrite(this)) {
            runCatching {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, (clamped * 255).toInt().coerceIn(15, 255))
            }
        }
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
        val pres = ClusterPresentation.createAndShow(this, display, skin, snapshot)
        if (pres == null) {
            Toast.makeText(this, "投射失败：请尝试授予悬浮窗权限", Toast.LENGTH_LONG).show()
            return false
        }
        clusterPresentation = pres
        // 投射到 #2 主驾仪表屏时，同步激活吉利原厂 DIM 飞屏开关，避免被原厂蓝屏遮挡
        if (displayId == 2) {
            dimSwitchActive = GeelyDimProjection.setProjection(true)
            val tip = if (dimSwitchActive) "已投射主驾仪表(#2)并开启 DIM 通道" else "已投射到 #2（如被原厂遮挡请三指飞屏）"
            Toast.makeText(this, tip, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "已投射到 #$displayId", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun stopClusterCast() {
        runCatching { clusterPresentation?.dismiss() }
        clusterPresentation = null
        if (dimSwitchActive) {
            GeelyDimProjection.setProjection(false)
            dimSwitchActive = false
        }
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
    onAdjustVolume: (Int) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onToggleFloatingBall: (Boolean) -> Boolean,
    onLoadApps: () -> List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }

    var darkMode by remember { mutableStateOf(prefs.getBoolean("dark_mode", false)) }
    var eyeCareFilter by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf(0.95f) }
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
    // 默认优先锁定 #2（主驾仪表屏），其次才是其他副屏
    var selectedDisplayId by remember {
        val preferred = displays.firstOrNull { it.displayId == 2 }?.displayId
            ?: displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId
            ?: 0
        mutableStateOf(preferred)
    }
    val installedApps = remember { onLoadApps() }

    var obdStatus by remember { mutableStateOf("未连接蓝牙 OBD2") }
    var obdJob by remember { mutableStateOf<Job?>(null) }
    var btDevices by remember { mutableStateOf<List<PairedBtDevice>>(emptyList()) }

    var snapshot by remember {
        val base = VehicleSnapshot(
            ecarxAvailable = initialConnected,
            statusMessage = if (initialConnected) "ECARX 实车已连" else "模拟 / OBD2 模式"
        )
        mutableStateOf(if (initialConnected) onBridge.readLiveTelemetry(base) else base)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    // 曲线勾选状态提升到顶层并持久化，切页不丢失
    var selectedCurves by remember { mutableStateOf(historyStore.loadSelectedCurves()) }
    var retentionDays by remember { mutableStateOf(historyStore.retentionDays) }
    var chartSamples by remember { mutableStateOf(historyStore.getSamples(0L)) }
    var prevSpeed by remember { mutableStateOf(0) }
    var prevBytes by remember { mutableStateOf(TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()) }

    // 1 秒实车传感器 + 网速采样循环
    LaunchedEffect(simDriving) {
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val dateFmt = SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA)
        while (true) {
            val now = Date()
            clock = timeFmt.format(now)
            dateText = dateFmt.format(now)

            if (!simDriving && onBridge.isConnected) {
                snapshot = onBridge.readLiveTelemetry(snapshot)
            }

            val totalBytes = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()
            val deltaBytes = (totalBytes - prevBytes).coerceAtLeast(0L)
            prevBytes = totalBytes
            val trafficKbps = deltaBytes / 1024f

            val curSpeed = snapshot.speedKmh ?: 0
            val speedDrop = (prevSpeed - curSpeed).coerceAtLeast(0)
            prevSpeed = curSpeed
            val brakePct = snapshot.brakePercent ?: (speedDrop * 9f).coerceIn(0f, 100f)

            historyStore.append(
                TelemetrySample(
                    ts = now.time,
                    speedKmh = curSpeed.toFloat(),
                    trafficKbps = trafficKbps,
                    coolantC = (snapshot.coolantC ?: 0).toFloat(),
                    brakePercent = brakePct,
                    cabinTempC = snapshot.indoorTempC ?: 0f,
                    voltageV = snapshot.voltage ?: 0f,
                    rpm = (snapshot.rpm ?: 0).toFloat()
                )
            )
            chartSamples = historyStore.getSamples(0L)
            delay(1000)
        }
    }

    // 试驾模拟（手动开启时演示动态仪表）
    LaunchedEffect(simDriving) {
        var dir = 1
        var tick = 0
        while (simDriving) {
            tick++
            val cur = snapshot.speedKmh ?: 0
            val nextSpeed = (cur + dir * 5).coerceIn(0, 120)
            if (nextSpeed >= 120) dir = -1
            if (nextSpeed <= 12) dir = 1
            val rpm = (820 + nextSpeed * 27 + (sin(tick * 0.4) * 90).toInt()).coerceIn(780, 5600)
            val volt = 13.7f + (sin(tick * 0.25) * 0.25).toFloat()
            val coolant = (85 + nextSpeed / 14).coerceIn(85, 96)
            snapshot = snapshot.copy(speedKmh = nextSpeed, rpm = rpm, voltage = volt, coolantC = coolant, indoorTempC = 23.5f, gear = "D")
            delay(500)
        }
    }

    LaunchedEffect(snapshot, activeSkin, casting) {
        if (casting) onUpdateCast(snapshot, activeSkin)
    }

    Box(modifier = Modifier.fillMaxSize().background(ui.bgMain)) {
        Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 顶栏（紧凑饱满）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("星越L 银河小助手", color = ui.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (snapshot.ecarxAvailable || obdJob?.isActive == true) Color(0x1F34C759) else ui.accentSoft)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = when {
                                obdJob?.isActive == true -> "OBD2 实车"
                                snapshot.ecarxAvailable -> "ECARX 实车"
                                else -> "模拟模式"
                            },
                            color = if (snapshot.ecarxAvailable || obdJob?.isActive == true) Color(0xFF28A745) else ui.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (casting) {
                        Box(modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22007AFF)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                            Text("投屏 #$selectedDisplayId", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(clock, color = ui.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ui.bgCard)
                            .clickable {
                                darkMode = !darkMode
                                prefs.edit().putBoolean("dark_mode", darkMode).apply()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(if (darkMode) "浅色" else "深色", color = ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                    Button(
                        onClick = {
                            simDriving = !simDriving
                            if (!simDriving && onBridge.isConnected) {
                                snapshot = onBridge.readLiveTelemetry(snapshot.copy(speedKmh = null, rpm = null, voltage = null, coolantC = null))
                            }
                        },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (simDriving) ui.danger else ui.accent, contentColor = Color.White)
                    ) {
                        Text(if (simDriving) "停止模拟" else "试驾模拟", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 主体区：左侧导航 + 右侧全屏卡片
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ui.bgPanel)
                        .border(1.dp, ui.border, RoundedCornerShape(16.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CockpitTab.values().forEach { tab ->
                        val selected = tab == activeTab
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) ui.accentSoft else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = tab.title,
                                color = if (selected) ui.accent else ui.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                    Text("2021款 · V6", color = ui.textSecondary, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp, start = 10.dp))
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "tab_switch"
                    ) { tab ->
                        when (tab) {
                            CockpitTab.HOME -> HomeScreen(
                                clock = clock,
                                dateText = dateText,
                                snapshot = snapshot,
                                parkingNote = parkingNote,
                                onSaveParking = {
                                    parkingNote = it
                                    prefs.edit().putString("parking_note", it).apply()
                                    onToast("车位已记录：$it")
                                },
                                onSendMediaKey = onSendMediaKey,
                                onAdjustVolume = onAdjustVolume,
                                onToggleSeatHeat = {
                                    val n = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                                    val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, n)
                                    snapshot = snapshot.copy(driverSeatHeat = n)
                                    onToast(if (ok) "主驾加热：$n 档" else "模拟：主驾加热 $n 档")
                                },
                                onToggleTrunk = {
                                    val msg = onBridge.toggleTrunkSmart()
                                    onToast(msg)
                                },
                                onGoThemes = { activeTab = CockpitTab.THEMES },
                                ui = ui
                            )
                            CockpitTab.OVERVIEW -> ClusterDashboardView(
                                skin = activeSkin,
                                snapshot = snapshot,
                                clockText = clock,
                                modifier = Modifier.fillMaxSize()
                            )
                            CockpitTab.THEMES -> ThemeGalleryScreen(
                                skins = skins,
                                activeSkin = activeSkin,
                                snapshot = snapshot,
                                clockText = clock,
                                ui = ui,
                                onTapCard = { previewSkin = it },
                                onImportClick = { imagePicker.launch("image/*") }
                            )
                            CockpitTab.CHARTS -> TelemetryChartScreen(
                                samples = chartSamples,
                                selectedCurves = selectedCurves,
                                onToggleCurve = { metric ->
                                    val next = if (metric in selectedCurves) {
                                        if (selectedCurves.size > 1) selectedCurves - metric else selectedCurves
                                    } else {
                                        selectedCurves + metric
                                    }
                                    selectedCurves = next
                                    historyStore.saveSelectedCurves(next)
                                },
                                retentionDays = retentionDays,
                                storageKb = historyStore.storageKb(),
                                onChangeRetention = { days ->
                                    historyStore.retentionDays = days
                                    retentionDays = days
                                    chartSamples = historyStore.getSamples(0L)
                                    onToast("已设置自动保留近 ${days} 天")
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
                                accent = ui.accent
                            )
                            CockpitTab.CLUSTER -> ClusterCastScreen(
                                activeSkin = activeSkin,
                                snapshot = snapshot,
                                clockText = clock,
                                displays = displays,
                                selectedDisplayId = selectedDisplayId,
                                dimAvailable = GeelyDimProjection.isAvailable(),
                                onSelectDisplay = { selectedDisplayId = it },
                                onRefreshDisplays = { displays = onReadDisplays() },
                                casting = casting,
                                onToggleCast = {
                                    if (casting) {
                                        onStopCast()
                                        casting = false
                                    } else {
                                        casting = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                    }
                                },
                                ui = ui
                            )
                            CockpitTab.CONTROL -> ControlScreen(
                                snapshot = snapshot,
                                onUpdate = { snapshot = it },
                                onBridge = onBridge,
                                onToast = onToast,
                                ui = ui
                            )
                            CockpitTab.TOOLS -> ToolsScreen(
                                brightness = brightness,
                                onBrightnessChange = {
                                    brightness = it
                                    onSetBrightness(it)
                                },
                                eyeCare = eyeCareFilter,
                                onToggleEyeCare = { eyeCareFilter = !eyeCareFilter },
                                floatingBallOn = floatingBallOn,
                                onToggleFloatingBall = { floatingBallOn = onToggleFloatingBall(!floatingBallOn) },
                                autoStart = autoStart,
                                onToggleAutoStart = {
                                    autoStart = !autoStart
                                    prefs.edit().putBoolean("auto_start", autoStart).apply()
                                    onToast(if (autoStart) "已开启开机自启" else "已关闭开机自启")
                                },
                                obdStatus = obdStatus,
                                obdConnected = obdJob?.isActive == true,
                                btDevices = btDevices,
                                onScanBt = {
                                    btDevices = obd2.listPairedDevices()
                                    if (btDevices.isEmpty()) onToast("未找到已配对蓝牙设备，请先在系统蓝牙配对 ELM327")
                                },
                                onConnectObd = { mac, name ->
                                    obdJob?.cancel()
                                    obdStatus = "正在连接 $name..."
                                    obdJob = scope.launch {
                                        val ok = obd2.connect(mac)
                                        if (!ok) {
                                            obdStatus = "连接失败，请确认车辆通电且为 ELM327"
                                            return@launch
                                        }
                                        obdStatus = "已连接 OBD2：$name"
                                        while (obd2.isConnected) {
                                            val data = obd2.pollOnce()
                                            if (data != null) {
                                                snapshot = snapshot.copy(
                                                    speedKmh = data.speedKmh ?: snapshot.speedKmh,
                                                    rpm = data.rpm ?: snapshot.rpm,
                                                    coolantC = data.coolantC ?: snapshot.coolantC,
                                                    voltage = data.voltage ?: snapshot.voltage
                                                )
                                            }
                                            delay(800)
                                        }
                                    }
                                },
                                onDisconnectObd = {
                                    obdJob?.cancel()
                                    obdJob = null
                                    obd2.disconnect()
                                    obdStatus = "已断开蓝牙 OBD2"
                                },
                                installedApps = installedApps,
                                onLaunchApp = onLaunchApp,
                                ui = ui
                            )
                        }
                    }
                }
            }
        }

        // 软件亮度压暗层（保证车机屏幕亮度滑块无论有没有系统写权限都能立刻变暗/变亮）
        val dimAlpha = ((1f - brightness) * 0.72f).coerceIn(0f, 0.72f)
        if (dimAlpha > 0.03f) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))
        }

        // 夜间护眼暖光滤镜
        if (eyeCareFilter) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x36FF9500)))
        }
    }

    previewSkin?.let { skin ->
        ThemePreviewDialog(
            skin = skin,
            isCurrent = skin.id == activeSkin.id,
            snapshot = snapshot,
            clockText = clock,
            ui = ui,
            onDismiss = { previewSkin = null },
            onApply = {
                activeSkin = skin
                previewSkin = null
                onToast("已应用仪表：${skin.title}")
            }
        )
    }

    pendingImportUri?.let { uri ->
        ImportSkinDialog(
            ui = ui,
            onDismiss = { pendingImportUri = null },
            onConfirm = { name, style ->
                val created = ClusterSkinCatalog.importCustomImage(context, uri, name, style)
                pendingImportUri = null
                if (created != null) {
                    skins = ClusterSkinCatalog.loadAllSkins(context)
                    previewSkin = created
                    onToast("已导入自定义仪表：${created.title}")
                } else {
                    onToast("导入图片失败，请换一张 JPG/PNG 图片")
                }
            }
        )
    }
}

@Composable
private fun HomeScreen(
    clock: String,
    dateText: String,
    snapshot: VehicleSnapshot,
    parkingNote: String,
    onSaveParking: (String) -> Unit,
    onSendMediaKey: (Int) -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onToggleSeatHeat: () -> Unit,
    onToggleTrunk: () -> Unit,
    onGoThemes: () -> Unit,
    ui: UiPalette
) {
    var noteDraft by remember(parkingNote) { mutableStateOf(parkingNote) }
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // 左半屏：大时钟 + 实车油量/温度 + 停车备忘（上下铺满，无留白）
        Column(modifier = Modifier.weight(1.05f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column {
                        Text(clock.substring(0, 5), color = ui.textPrimary, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                        Text(dateText, color = ui.textSecondary, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val tempStr = snapshot.indoorTempC?.let { "车内 ${String.format("%.1f", it)}°C" }
                            ?: snapshot.ambientTempC?.let { "车外 ${String.format("%.1f", it)}°C" }
                            ?: "星越L 2021"
                        Text(tempStr, color = ui.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        val rangeStr = snapshot.rangeKm?.let { "续航 ${it} km" } ?: "剩余 ${String.format("%.1f", snapshot.fuelLiters)} L"
                        Text("油量 ${snapshot.fuelPercent.toInt()}% · $rangeStr", color = ui.textSecondary, fontSize = 11.sp)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniBadge("车速 ${snapshot.speedKmh?.let { "${it}km/h" } ?: "--"}", ui.accentSoft, ui.accent, Modifier.weight(1f))
                    MiniBadge("水温 ${snapshot.coolantC?.let { "${it}°C" } ?: "--"}", ui.bgCard, ui.textPrimary, Modifier.weight(1f))
                    MiniBadge("挡位 ${snapshot.gear}", ui.bgCard, ui.textPrimary, Modifier.weight(0.75f))
                }
            }

            // 停车位置备忘卡片
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.85f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("停车位置备忘", color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text("例如：B2区 048号柱", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSaveParking(noteDraft) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                    ) { Text("记住", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        // 右半屏：音乐/音量控制 + 实时数据小卡 + 快捷按钮
        Column(modifier = Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("媒体与音量控制", color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallPillBtn("音量-", ui.bgCard, ui.textPrimary) { onAdjustVolume(-1) }
                        SmallPillBtn("音量+", ui.bgCard, ui.textPrimary) { onAdjustVolume(1) }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaBtn("上一首", ui, Modifier.weight(1f)) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                    MediaBtn("播放 / 暂停", ui, Modifier.weight(1.3f), primary = true) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                    MediaBtn("下一首", ui, Modifier.weight(1f)) { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.9f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniStat("油量", "${snapshot.fuelPercent.toInt()}%", "${String.format("%.1f", snapshot.fuelLiters)}L", ui.accent, ui)
                MiniStat("转速", snapshot.rpm?.toString() ?: "--", "RPM", ui.textPrimary, ui)
                MiniStat("刹车", snapshot.brakePercent?.let { "${it.toInt()}%" } ?: "--", "踏板", Color(0xFFFF3B30), ui)
                MiniStat("电压", snapshot.voltage?.let { String.format("%.1f", it) } ?: "--", "V", Color(0xFF28A745), ui)
            }

            Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickActionBtn("换仪表皮肤", ui.accent, Color.White, Modifier.weight(1f), onGoThemes)
                QuickActionBtn("主驾加热 ${snapshot.driverSeatHeat}档", if (snapshot.driverSeatHeat > 0) ui.accentSoft else ui.bgPanel, if (snapshot.driverSeatHeat > 0) ui.accent else ui.textPrimary, Modifier.weight(1f), onToggleSeatHeat)
                QuickActionBtn("后备箱开/停/关", ui.bgPanel, ui.textPrimary, Modifier.weight(1f), onToggleTrunk)
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, bg: Color, fg: Color, modifier: Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(vertical = 7.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SmallPillBtn(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MediaBtn(text: String, ui: UiPalette, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) ui.accent else ui.bgCard)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (primary) Color.White else ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MiniStat(label: String, value: String, unit: String, color: Color, ui: UiPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = ui.textSecondary, fontSize = 11.sp)
        Text(value, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(unit, color = ui.textSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun QuickActionBtn(text: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ImportSkinDialog(ui: UiPalette, onDismiss: () -> Unit, onConfirm: (String, ClusterLayoutStyle) -> Unit) {
    var name by remember { mutableStateOf("我的专属仪表") }
    var usePointer by remember { mutableStateOf(true) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(22.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("把图片做成仪表盘皮肤", color = ui.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("皮肤名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
            modifier = Modifier.fillMaxWidth(0.76f).clip(RoundedCornerShape(24.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(24.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("预览仪表：${skin.title}", color = ui.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("${skin.subtitle}（虚线为原厂车速安全镂空参考区）", color = ui.textSecondary, fontSize = 11.sp)
                }
                if (isCurrent) {
                    Box(modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x1F34C759)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("使用中", color = Color(0xFF28A745), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            ClusterDashboardView(skin, snapshot, clockText, Modifier.fillMaxWidth().height(160.dp), showSafeZones = true)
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
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("点击任意仪表先预览，确认后再应用", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Button(
                onClick = onImportClick,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("+ 导入图片做仪表", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(skins) { skin ->
                val selected = skin.id == activeSkin.id
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ui.bgCard)
                        .border(if (selected) 2.dp else 1.dp, if (selected) ui.accent else ui.border, RoundedCornerShape(14.dp))
                        .clickable { onTapCard(skin) }.padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ClusterDashboardView(skin, snapshot, clockText, Modifier.fillMaxWidth().height(84.dp), compact = true)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(skin.title, color = if (selected) ui.accent else ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    dimAvailable: Boolean,
    onSelectDisplay: (Int) -> Unit,
    onRefreshDisplays: () -> Unit,
    casting: Boolean,
    onToggleCast: () -> Unit,
    ui: UiPalette
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.weight(1.25f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前投射画面（${activeSkin.title}）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            ClusterDashboardView(activeSkin, snapshot, clockText, Modifier.fillMaxWidth().weight(1f), showSafeZones = true)
            Text(
                if (dimAvailable) "已检测到吉利 DIM 飞屏通道，投射 #2 会自动切主驾全屏" else "请选 #2 主驾仪表屏投射（驻车 P 挡测试）",
                color = ui.textSecondary,
                fontSize = 11.sp
            )
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("目标屏幕（推荐 #2 主驾屏）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("刷新", color = ui.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onRefreshDisplays() })
            }
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                displays.forEach { d ->
                    val sel = d.displayId == selectedDisplayId
                    val roleTag = when (d.displayId) {
                        0 -> "中控屏"
                        1 -> "副驾屏"
                        2 -> "主驾仪表屏"
                        3 -> "扩展/HUD"
                        else -> d.name
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (sel) ui.accentSoft else ui.bgCard)
                            .border(1.dp, if (sel) ui.accent else ui.border, RoundedCornerShape(10.dp))
                            .clickable { onSelectDisplay(d.displayId) }.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("#${d.displayId} $roleTag", color = ui.textPrimary, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        Text("${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = ui.accent, fontSize = 11.sp)
                    }
                }
            }
            Button(
                onClick = onToggleCast,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(38.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (casting) ui.danger else ui.accent, contentColor = Color.White)
            ) { Text(if (casting) "停止投射" else "投射到所选屏幕", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun ControlScreen(snapshot: VehicleSnapshot, onUpdate: (VehicleSnapshot) -> Unit, onBridge: VehicleBridge, onToast: (String) -> Unit, ui: UiPalette) {
    Column(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("原厂车控中心（ECARX 实车控制）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x1FFF3B30))
                    .clickable {
                        val ok = onBridge.pauseTrunk()
                        onToast(if (ok) "后备箱已暂停" else "已发送后备箱暂停指令")
                    }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("后备箱急停", color = Color(0xFFFF3B30), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("主驾加热", "${snapshot.driverSeatHeat}档", snapshot.driverSeatHeat > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatHeat = n)); onToast(if (ok) "主驾加热：$n 档" else "模拟：主驾加热 $n 档")
            }
            ControlTile("副驾加热", "${snapshot.passengerSeatHeat}档", snapshot.passengerSeatHeat > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatHeat = n)); onToast(if (ok) "副驾加热：$n 档" else "模拟：副驾加热 $n 档")
            }
            ControlTile("主驾通风", "${snapshot.driverSeatVent}档", snapshot.driverSeatVent > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatVent = n)); onToast(if (ok) "主驾通风：$n 档" else "模拟：主驾通风 $n 档")
            }
            ControlTile("副驾通风", "${snapshot.passengerSeatVent}档", snapshot.passengerSeatVent > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatVent = n)); onToast(if (ok) "副驾通风：$n 档" else "模拟：副驾通风 $n 档")
            }
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("方向盘加热", "${snapshot.steeringHeat}档", snapshot.steeringHeat > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = CarProperties.nextSeatLevel(snapshot.steeringHeat)
                val ok = onBridge.setSeatLevel(CarProperties.STEERING_WHEEL_HEATING, 0, n)
                onUpdate(snapshot.copy(steeringHeat = n)); onToast(if (ok) "方向盘加热：$n 档" else "模拟：方向盘加热 $n 档")
            }
            ControlTile("主驾记忆", "档位${snapshot.driverSeatMemory + 1}", snapshot.driverSeatMemory > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = (snapshot.driverSeatMemory + 1) % 2
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatMemory = n)); onToast(if (ok) "主驾记忆 ${n + 1}" else "模拟：主驾记忆 ${n + 1}")
            }
            ControlTile("副驾记忆", "档位${snapshot.passengerSeatMemory + 1}", snapshot.passengerSeatMemory > 0, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = (snapshot.passengerSeatMemory + 1) % 3
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatMemory = n)); onToast(if (ok) "副驾记忆 ${n + 1}" else "模拟：副驾记忆 ${n + 1}")
            }
            ControlTile("电动后备箱", if (snapshot.trunkOpen) "点击暂停/关闭" else "点击打开", snapshot.trunkOpen, ui, Modifier.weight(1f).fillMaxHeight()) {
                val msg = onBridge.toggleTrunkSmart()
                onToast(msg)
            }
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("空调内循环", if (snapshot.recirculationOn) "内循环" else "外循环", snapshot.recirculationOn, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = !snapshot.recirculationOn
                val ok = onBridge.setToggle(CarProperties.AIR_CIRCULATION, 0, if (n) CarProperties.CIRCULATION_INNER else CarProperties.CIRCULATION_OUTSIDE)
                onUpdate(snapshot.copy(recirculationOn = n)); onToast(if (ok) "已切换循环" else "模拟：${if (n) "内循环" else "外循环"}")
            }
            ControlTile("后挡风除霜", if (snapshot.rearDefrostOn) "开启" else "关闭", snapshot.rearDefrostOn, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = !snapshot.rearDefrostOn
                val ok = onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(rearDefrostOn = n)); onToast(if (ok) "已切换除霜" else "模拟：除霜${if (n) "开" else "关"}")
            }
            ControlTile("陡坡缓降", if (snapshot.hdcOn) "开启" else "关闭", snapshot.hdcOn, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = !snapshot.hdcOn
                val ok = onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(hdcOn = n)); onToast(if (ok) "已切换陡坡缓降" else "模拟：陡坡缓降${if (n) "开" else "关"}")
            }
            ControlTile("雨刮维修", if (snapshot.wiperServiceOn) "已竖起" else "正常位", snapshot.wiperServiceOn, ui, Modifier.weight(1f).fillMaxHeight()) {
                val n = !snapshot.wiperServiceOn
                val ok = onBridge.setToggle(CarProperties.WIPER_SERVICE_POSITION, CarProperties.AREA_FRONT_WIPER, if (n) 1 else 0)
                onUpdate(snapshot.copy(wiperServiceOn = n)); onToast(if (ok) "雨刮维修位指令已发" else "模拟：雨刮维修位")
            }
        }
    }
}

@Composable
private fun ControlTile(title: String, state: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) ui.accentSoft else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(state, color = if (active) ui.accent else ui.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ToolsScreen(
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    eyeCare: Boolean,
    onToggleEyeCare: () -> Unit,
    floatingBallOn: Boolean,
    onToggleFloatingBall: () -> Unit,
    autoStart: Boolean,
    onToggleAutoStart: () -> Unit,
    obdStatus: String,
    obdConnected: Boolean,
    btDevices: List<PairedBtDevice>,
    onScanBt: () -> Unit,
    onConnectObd: (String, String) -> Unit,
    onDisconnectObd: () -> Unit,
    installedApps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    ui: UiPalette
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("车机实用工具", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("屏幕亮度（即时生效）", color = ui.textSecondary, fontSize = 11.sp)
                Text("${(brightness * 100).toInt()}%", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Slider(value = brightness, onValueChange = onBrightnessChange, valueRange = 0.12f..1.0f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallToggle("苹果小白点", floatingBallOn, ui, Modifier.weight(1f), onToggleFloatingBall)
                SmallToggle("夜间护眼", eyeCare, ui, Modifier.weight(1f), onToggleEyeCare)
                SmallToggle("开机自启", autoStart, ui, Modifier.weight(1f), onToggleAutoStart)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("蓝牙 OBD2 实车数据", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (obdConnected) {
                    Text("断开", color = ui.danger, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onDisconnectObd() })
                } else {
                    Text("扫描已配对蓝牙", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onScanBt() })
                }
            }
            Text(obdStatus, color = ui.textSecondary, fontSize = 11.sp)
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                btDevices.take(5).forEach { dev ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ui.bgCard).clickable { onConnectObd(dev.address, dev.name) }.padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(dev.name, color = ui.textPrimary, fontSize = 11.sp, maxLines = 1)
                        Text("连接", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("车机快捷应用（${installedApps.size}）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(installedApps) { app ->
                    Box(
                        modifier = Modifier.height(50.dp).clip(RoundedCornerShape(12.dp)).background(ui.bgCard).border(1.dp, ui.border, RoundedCornerShape(12.dp)).clickable { onLaunchApp(app.packageName) }.padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(app.label, color = ui.textPrimary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallToggle(label: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) ui.accent else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (active) Color.White else ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
