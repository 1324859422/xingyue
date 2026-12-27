package com.xingyuel.cockpit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.TrafficStats
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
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
import com.xingyuel.cockpit.adb.LocalAdbClient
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
import com.xingyuel.cockpit.sound.CustomSoundManager
import com.xingyuel.cockpit.sound.SoundEvent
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
    private lateinit var adbClient: LocalAdbClient
    private lateinit var soundManager: CustomSoundManager
    private var clusterPresentation: ClusterPresentation? = null
    private var dimSwitchActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        obd2 = Obd2Manager(this)
        historyStore = TelemetryHistoryStore(this)
        adbClient = LocalAdbClient(this)
        soundManager = CustomSoundManager(this)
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
                    adbClient = adbClient,
                    soundManager = soundManager,
                    onReadDisplays = { listDisplays() },
                    onStartCast = { displayId, skin, snapshot -> startClusterCast(displayId, skin, snapshot) },
                    onStopCast = { stopClusterCast() },
                    onUpdateCast = { snapshot, skin ->
                        clusterPresentation?.updateSkin(skin)
                        clusterPresentation?.updateSnapshot(snapshot)
                    },
                    onBridge = bridge,
                    onToast = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() },
                    onSendMediaKeyFallback = { keyCode -> dispatchMediaKeyFallback(keyCode) },
                    onAdjustVolumeFallback = { delta -> adjustMusicVolumeFallback(delta) },
                    onSetWindowBrightness = { level -> setAppBrightness(level) },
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

    private fun dispatchMediaKeyFallback(keyCode: Int) {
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

    private fun adjustMusicVolumeFallback(delta: Int) {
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
                .take(30)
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
        adbClient.disconnect()
        soundManager.release()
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
    SOUND("音效提示"),
    TOOLS("实用工具")
}

@Composable
private fun CockpitApp(
    initialConnected: Boolean,
    obd2: Obd2Manager,
    historyStore: TelemetryHistoryStore,
    adbClient: LocalAdbClient,
    soundManager: CustomSoundManager,
    onReadDisplays: () -> List<Display>,
    onStartCast: (Int, ClusterSkin, VehicleSnapshot) -> Boolean,
    onStopCast: () -> Unit,
    onUpdateCast: (VehicleSnapshot, ClusterSkin) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    onSendMediaKeyFallback: (Int) -> Unit,
    onAdjustVolumeFallback: (Int) -> Unit,
    onSetWindowBrightness: (Float) -> Unit,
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

    // 本机 ADB 状态
    var adbConnected by remember { mutableStateOf(adbClient.isConnected) }
    var adbStatusText by remember { mutableStateOf(adbClient.statusText) }
    var adbBusy by remember { mutableStateOf(false) }

    // 音效与温控自动化状态
    var soundMasterOn by remember { mutableStateOf(soundManager.masterEnabled) }
    var soundNavChannel by remember { mutableStateOf(soundManager.useNavChannel) }
    var soundVersion by remember { mutableStateOf(0) }
    var autoClimateOn by remember { mutableStateOf(prefs.getBoolean("auto_climate_on", false)) }
    var autoSeatLevel by remember { mutableStateOf(prefs.getInt("auto_seat_level", 2).coerceIn(1, 3)) }
    var autoClimateDone by remember { mutableStateOf(false) }

    // 多 App 自启配置
    var autoStart by remember { mutableStateOf(prefs.getBoolean("auto_start", false)) }
    var skipIfRunning by remember { mutableStateOf(prefs.getBoolean("auto_start_skip_running", true)) }
    var autoStartPkgs by remember { mutableStateOf(prefs.getStringSet("auto_start_pkgs", emptySet())?.toSet() ?: emptySet()) }

    var activeTab by remember { mutableStateOf(CockpitTab.HOME) }
    var skins by remember { mutableStateOf(ClusterSkinCatalog.loadAllSkins(context)) }
    var activeSkin by remember { mutableStateOf(skins.first()) }
    var previewSkin by remember { mutableStateOf<ClusterSkin?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    var simDriving by remember { mutableStateOf(false) }
    var casting by remember { mutableStateOf(false) }
    var floatingBallOn by remember { mutableStateOf(false) }
    var parkingNote by remember { mutableStateOf(prefs.getString("parking_note", "") ?: "") }
    var clock by remember { mutableStateOf("00:00:00") }
    var dateText by remember { mutableStateOf("12月27日 星期日") }
    var displays by remember { mutableStateOf(onReadDisplays()) }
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

    // 曲线勾选持久化
    var selectedCurves by remember { mutableStateOf(historyStore.loadSelectedCurves()) }
    var retentionDays by remember { mutableStateOf(historyStore.retentionDays) }
    var chartSamples by remember { mutableStateOf(historyStore.getSamples(0L)) }
    var prevSpeed by remember { mutableStateOf(0) }
    var prevGear by remember { mutableStateOf(snapshot.gear) }
    var prevBytes by remember { mutableStateOf(TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()) }

    fun connectLocalAdb(silent: Boolean = false) {
        if (adbBusy) return
        adbBusy = true
        adbStatusText = "正在连接 127.0.0.1:5555..."
        scope.launch {
            val ok = adbClient.connect()
            adbConnected = ok
            adbStatusText = adbClient.statusText
            adbBusy = false
            if (!silent) {
                onToast(if (ok) "本机 ADB 已连上！全局亮度与系统工具已解锁" else adbStatusText)
            }
        }
    }

    fun applyBrightness(level: Float) {
        brightness = level.coerceIn(0.12f, 1.0f)
        onSetWindowBrightness(brightness)
        if (adbConnected) {
            scope.launch { adbClient.setSystemBrightness((brightness * 255).toInt()) }
        }
    }

    fun sendMediaKeySmart(keyCode: Int) {
        if (adbConnected) {
            scope.launch {
                val ok = adbClient.sendKeyEvent(keyCode)
                if (!ok) onSendMediaKeyFallback(keyCode)
            }
        } else {
            onSendMediaKeyFallback(keyCode)
        }
    }

    fun adjustVolumeSmart(delta: Int) {
        if (adbConnected) {
            val code = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
            scope.launch {
                val ok = adbClient.sendKeyEvent(code)
                if (!ok) onAdjustVolumeFallback(delta)
            }
        } else {
            onAdjustVolumeFallback(delta)
        }
    }

    fun runAutoStartQueue() {
        if (autoStartPkgs.isEmpty()) {
            onToast("还没勾选要自启的应用，请先在下方点选")
            return
        }
        scope.launch {
            onToast("开始按顺序启动 ${autoStartPkgs.size} 个应用...")
            for (pkg in autoStartPkgs) {
                if (skipIfRunning && adbConnected && adbClient.isProcessRunning(pkg)) {
                    continue
                }
                if (adbConnected) adbClient.launchAppViaAdb(pkg) else onLaunchApp(pkg)
                delay(1800)
            }
            if (adbConnected) adbClient.goHome()
            onToast("自启队列执行完成")
        }
    }

    // 启动时静默尝试连本机 ADB + 播放欢迎音
    LaunchedEffect(Unit) {
        soundManager.play(SoundEvent.STARTUP)
        connectLocalAdb(silent = true)
    }

    // 1 秒实车传感器 + 换挡音效 + 温控自动化 + 网速采样循环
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

            // 换挡自动提示音
            if (snapshot.gear != prevGear) {
                prevGear = snapshot.gear
                when (snapshot.gear) {
                    "D" -> soundManager.play(SoundEvent.GEAR_D)
                    "R" -> soundManager.play(SoundEvent.GEAR_R)
                    "N" -> soundManager.play(SoundEvent.GEAR_N)
                    "P" -> soundManager.play(SoundEvent.GEAR_P)
                }
            }

            // 座椅温控自动化（仅启动后有实车温度时执行一次）
            if (autoClimateOn && !autoClimateDone && onBridge.isConnected) {
                val temp = snapshot.indoorTempC ?: snapshot.ambientTempC
                if (temp != null) {
                    autoClimateDone = true
                    if (temp <= 12f) {
                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, autoSeatLevel)
                        snapshot = snapshot.copy(driverSeatHeat = autoSeatLevel)
                    } else if (temp >= 27f) {
                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, autoSeatLevel)
                        snapshot = snapshot.copy(driverSeatVent = autoSeatLevel)
                    }
                }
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

    // 试驾模拟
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
            // 顶栏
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    // 本机 ADB 快捷连接胶囊
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (adbConnected) Color(0x1F34C759) else Color(0x1FFF9500))
                            .clickable { connectLocalAdb(silent = false) }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (adbConnected) Color(0xFF28A745) else Color(0xFFFF9500)))
                        Text(
                            text = if (adbConnected) "ADB 已连" else if (adbBusy) "ADB 连接中..." else "点此连 ADB",
                            color = if (adbConnected) Color(0xFF28A745) else Color(0xFFD97706),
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

            // 主体区：左侧导航 + 右侧内容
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
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CockpitTab.values().forEach { tab ->
                        val selected = tab == activeTab
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) ui.accentSoft else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = tab.title,
                                color = if (selected) ui.accent else ui.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                    Text("2021款 · V7", color = ui.textSecondary, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp, start = 10.dp))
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
                                onSendMediaKey = { code -> sendMediaKeySmart(code) },
                                onAdjustVolume = { d -> adjustVolumeSmart(d) },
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
                                autoClimateOn = autoClimateOn,
                                autoSeatLevel = autoSeatLevel,
                                onToggleAutoClimate = {
                                    autoClimateOn = !autoClimateOn
                                    prefs.edit().putBoolean("auto_climate_on", autoClimateOn).apply()
                                    onToast(if (autoClimateOn) "已开启点火座椅自动温控" else "已关闭座椅自动温控")
                                },
                                onSelectAutoLevel = { lv ->
                                    autoSeatLevel = lv
                                    prefs.edit().putInt("auto_seat_level", lv).apply()
                                    onToast("自动温控默认档位已设为 $lv 档")
                                },
                                onUpdate = { snapshot = it },
                                onBridge = onBridge,
                                onToast = onToast,
                                ui = ui
                            )
                            CockpitTab.SOUND -> SoundSettingsScreen(
                                soundManager = soundManager,
                                masterOn = soundMasterOn,
                                useNavChannel = soundNavChannel,
                                version = soundVersion,
                                onToggleMaster = {
                                    soundMasterOn = !soundMasterOn
                                    soundManager.masterEnabled = soundMasterOn
                                },
                                onSetNavChannel = { nav ->
                                    soundNavChannel = nav
                                    soundManager.useNavChannel = nav
                                },
                                onToggleEvent = { ev ->
                                    soundManager.setEventEnabled(ev, !soundManager.isEventEnabled(ev))
                                    soundVersion++
                                },
                                onPreviewEvent = { ev ->
                                    soundManager.play(ev, forcePreview = true)
                                    onToast("试听：${ev.label}")
                                },
                                ui = ui
                            )
                            CockpitTab.TOOLS -> ToolsScreen(
                                adbConnected = adbConnected,
                                adbStatusText = adbStatusText,
                                onConnectAdb = { connectLocalAdb(silent = false) },
                                onRunAdbAction = { label, block ->
                                    if (!adbConnected) {
                                        onToast("请先点上方「连接本机 ADB」（需车机开启无线 ADB）")
                                    } else {
                                        scope.launch {
                                            val ok = block()
                                            onToast(if (ok) "已执行：$label" else "执行失败：$label")
                                        }
                                    }
                                },
                                adbClient = adbClient,
                                brightness = brightness,
                                onBrightnessChange = { applyBrightness(it) },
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
                                skipIfRunning = skipIfRunning,
                                onToggleSkipRunning = {
                                    skipIfRunning = !skipIfRunning
                                    prefs.edit().putBoolean("auto_start_skip_running", skipIfRunning).apply()
                                },
                                autoStartPkgs = autoStartPkgs,
                                onToggleAutoStartPkg = { pkg ->
                                    val next = if (pkg in autoStartPkgs) autoStartPkgs - pkg else autoStartPkgs + pkg
                                    autoStartPkgs = next
                                    prefs.edit().putStringSet("auto_start_pkgs", next).apply()
                                },
                                onTestAutoStart = { runAutoStartQueue() },
                                obdStatus = obdStatus,
                                obdConnected = obdJob?.isActive == true,
                                btDevices = btDevices,
                                onScanBt = {
                                    btDevices = obd2.listPairedDevices()
                                    if (btDevices.isEmpty()) onToast("未找到已配对蓝牙设备，请先在系统蓝牙配对 ELM327")
                                },
                                onConnectObd = { mac, name ->
                                    obdJob?.cancel()
                                    simDriving = false
                                    obdStatus = "正在连接 $name..."
                                    obdJob = scope.launch {
                                        obd2.connectAndPoll(
                                            address = mac,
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

        // 软件亮度压暗层（无 ADB 时也能即时调暗屏幕）
        val dimAlpha = ((1f - brightness) * 0.72f).coerceIn(0f, 0.72f)
        if (dimAlpha > 0.03f && !adbConnected) {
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
                val created = ClusterSkinCatalog.saveImportedSkin(context, uri, name, style)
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
private fun ControlScreen(
    snapshot: VehicleSnapshot,
    autoClimateOn: Boolean,
    autoSeatLevel: Int,
    onToggleAutoClimate: () -> Unit,
    onSelectAutoLevel: (Int) -> Unit,
    onUpdate: (VehicleSnapshot) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    ui: UiPalette
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(ui.bgPanel)
            .border(1.dp, ui.border, RoundedCornerShape(18.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 顶栏：标题 + 点火自动温控快捷条
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("原厂车控中心（档位直选 · ECARX）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (autoClimateOn) ui.accentSoft else ui.bgCard)
                        .border(1.dp, if (autoClimateOn) ui.accent else ui.border, RoundedCornerShape(50))
                        .clickable { onToggleAutoClimate() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (autoClimateOn) "点火自动温控：开" else "点火自动温控：关",
                        color = if (autoClimateOn) ui.accent else ui.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (autoClimateOn) {
                    listOf(1, 2, 3).forEach { lv ->
                        val sel = autoSeatLevel == lv
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) ui.accent else ui.bgCard)
                                .clickable { onSelectAutoLevel(lv) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("${lv}档", color = if (sel) Color.White else ui.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 第一行：主驾加热 / 副驾加热 / 主驾通风 / 副驾通风（大卡内嵌 关/1/2/3档 小按钮）
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MultiLevelCard(
                title = "主驾座椅加热",
                options = listOf("关", "1档", "2档", "3档"),
                selectedIndex = snapshot.driverSeatHeat,
                activeColor = Color(0xFFFF6B35),
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { lv ->
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                onUpdate(snapshot.copy(driverSeatHeat = lv))
                onToast(if (ok) "主驾加热：${if (lv == 0) "关闭" else "${lv}档"}" else "模拟：主驾加热 ${lv}档")
            }
            MultiLevelCard(
                title = "副驾座椅加热",
                options = listOf("关", "1档", "2档", "3档"),
                selectedIndex = snapshot.passengerSeatHeat,
                activeColor = Color(0xFFFF6B35),
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { lv ->
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                onUpdate(snapshot.copy(passengerSeatHeat = lv))
                onToast(if (ok) "副驾加热：${if (lv == 0) "关闭" else "${lv}档"}" else "模拟：副驾加热 ${lv}档")
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MultiLevelCard(
                title = "主驾座椅通风",
                options = listOf("关", "1档", "2档", "3档"),
                selectedIndex = snapshot.driverSeatVent,
                activeColor = ui.accent,
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { lv ->
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                onUpdate(snapshot.copy(driverSeatVent = lv))
                onToast(if (ok) "主驾通风：${if (lv == 0) "关闭" else "${lv}档"}" else "模拟：主驾通风 ${lv}档")
            }
            MultiLevelCard(
                title = "副驾座椅通风",
                options = listOf("关", "1档", "2档", "3档"),
                selectedIndex = snapshot.passengerSeatVent,
                activeColor = ui.accent,
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { lv ->
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, lv)
                onUpdate(snapshot.copy(passengerSeatVent = lv))
                onToast(if (ok) "副驾通风：${if (lv == 0) "关闭" else "${lv}档"}" else "模拟：副驾通风 ${lv}档")
            }
        }

        // 第三行：方向盘加热 + 电动后备箱（内嵌 打开 / 急停 / 关闭 三个直达小按钮）
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MultiLevelCard(
                title = "方向盘加热",
                options = listOf("关", "1档", "2档", "3档"),
                selectedIndex = snapshot.steeringHeat,
                activeColor = Color(0xFFFF6B35),
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { lv ->
                val ok = onBridge.setSeatLevel(CarProperties.STEERING_WHEEL_HEATING, 0, lv)
                onUpdate(snapshot.copy(steeringHeat = lv))
                onToast(if (ok) "方向盘加热：${if (lv == 0) "关闭" else "${lv}档"}" else "模拟：方向盘加热 ${lv}档")
            }
            ActionGroupCard(
                title = "电动后备箱",
                subtitle = if (snapshot.trunkOpen) "已开启" else "已关闭",
                buttons = listOf(
                    Triple("打开", ui.accent, CarProperties.TRUNK_OPEN),
                    Triple("急停", ui.danger, CarProperties.TRUNK_PAUSE),
                    Triple("关闭", ui.textSecondary, CarProperties.TRUNK_CLOSE)
                ),
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { label, cmd ->
                val ok = onBridge.setTrunkDirect(cmd)
                onToast(if (ok) "后备箱：$label 指令已发送" else "模拟：后备箱$label")
            }
        }

        // 第四行：主驾记忆（1/2） + 副驾记忆（1/2/3）
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MultiLevelCard(
                title = "主驾座椅记忆",
                options = listOf("位置1", "位置2"),
                selectedIndex = snapshot.driverSeatMemory,
                activeColor = ui.accent,
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { idx ->
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, idx)
                onUpdate(snapshot.copy(driverSeatMemory = idx))
                onToast(if (ok) "主驾座椅记忆：位置${idx + 1}" else "模拟：主驾记忆 ${idx + 1}")
            }
            MultiLevelCard(
                title = "副驾座椅记忆",
                options = listOf("位置1", "位置2", "位置3"),
                selectedIndex = snapshot.passengerSeatMemory,
                activeColor = ui.accent,
                ui = ui,
                modifier = Modifier.weight(1f)
            ) { idx ->
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_PASSENGER, idx)
                onUpdate(snapshot.copy(passengerSeatMemory = idx))
                onToast(if (ok) "副驾座椅记忆：位置${idx + 1}" else "模拟：副驾记忆 ${idx + 1}")
            }
        }

        // 第五行：四个车身开关
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("空调内循环", if (snapshot.recirculationOn) "内循环" else "外循环", snapshot.recirculationOn, ui, Modifier.weight(1f).height(64.dp)) {
                val n = !snapshot.recirculationOn
                val ok = onBridge.setToggle(CarProperties.AIR_CIRCULATION, 0, if (n) CarProperties.CIRCULATION_INNER else CarProperties.CIRCULATION_OUTSIDE)
                onUpdate(snapshot.copy(recirculationOn = n)); onToast(if (ok) "已切换循环" else "模拟：${if (n) "内循环" else "外循环"}")
            }
            ControlTile("后挡风除霜", if (snapshot.rearDefrostOn) "开启" else "关闭", snapshot.rearDefrostOn, ui, Modifier.weight(1f).height(64.dp)) {
                val n = !snapshot.rearDefrostOn
                val ok = onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(rearDefrostOn = n)); onToast(if (ok) "已切换除霜" else "模拟：除霜${if (n) "开" else "关"}")
            }
            ControlTile("陡坡缓降", if (snapshot.hdcOn) "开启" else "关闭", snapshot.hdcOn, ui, Modifier.weight(1f).height(64.dp)) {
                val n = !snapshot.hdcOn
                val ok = onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(hdcOn = n)); onToast(if (ok) "已切换陡坡缓降" else "模拟：陡坡缓降${if (n) "开" else "关"}")
            }
            ControlTile("雨刮维修", if (snapshot.wiperServiceOn) "已竖起" else "正常位", snapshot.wiperServiceOn, ui, Modifier.weight(1f).height(64.dp)) {
                val n = !snapshot.wiperServiceOn
                val ok = onBridge.setToggle(CarProperties.WIPER_SERVICE_POSITION, CarProperties.AREA_FRONT_WIPER, if (n) 1 else 0)
                onUpdate(snapshot.copy(wiperServiceOn = n)); onToast(if (ok) "雨刮维修位指令已发" else "模拟：雨刮维修位")
            }
        }
    }
}

/** 大卡片内嵌多档位直选胶囊小按钮（关 / 1档 / 2档 / 3档） */
@Composable
private fun MultiLevelCard(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    activeColor: Color,
    ui: UiPalette,
    modifier: Modifier,
    onSelect: (Int) -> Unit
) {
    val isActive = selectedIndex > 0
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive) activeColor.copy(alpha = 0.08f) else ui.bgCard)
            .border(1.dp, if (isActive) activeColor.copy(alpha = 0.45f) else ui.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                options.getOrElse(selectedIndex) { "" },
                color = if (isActive) activeColor else ui.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { idx, label ->
                val sel = idx == selectedIndex
                val bg = when {
                    sel && idx == 0 -> ui.textSecondary.copy(alpha = 0.18f)
                    sel -> activeColor
                    else -> ui.bgPanel
                }
                val fg = when {
                    sel && idx == 0 -> ui.textPrimary
                    sel -> Color.White
                    else -> ui.textSecondary
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(bg)
                        .border(1.dp, if (sel) Color.Transparent else ui.border, RoundedCornerShape(9.dp))
                        .clickable { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = fg, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ActionGroupCard(
    title: String,
    subtitle: String,
    buttons: List<Triple<String, Color, Int>>,
    ui: UiPalette,
    modifier: Modifier,
    onAction: (String, Int) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ui.bgCard)
            .border(1.dp, ui.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = ui.textSecondary, fontSize = 11.sp)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            buttons.forEach { (label, tint, cmd) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(tint.copy(alpha = 0.14f))
                        .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                        .clickable { onAction(label, cmd) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SoundSettingsScreen(
    soundManager: CustomSoundManager,
    masterOn: Boolean,
    useNavChannel: Boolean,
    version: Int,
    onToggleMaster: () -> Unit,
    onSetNavChannel: (Boolean) -> Unit,
    onToggleEvent: (SoundEvent) -> Unit,
    onPreviewEvent: (SoundEvent) -> Unit,
    ui: UiPalette
) {
    // 读取 version 触发状态刷新
    val refreshKey = version
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            modifier = Modifier
                .weight(1.3f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("换挡与启动提示音（#$refreshKey）".replace("（#$refreshKey）", ""), color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                SmallToggle(if (masterOn) "总开关：开" else "总开关：关", masterOn, ui, Modifier.width(104.dp), onToggleMaster)
            }
            SoundEvent.values().forEach { ev ->
                val enabled = soundManager.isEventEnabled(ev)
                val custom = soundManager.findCustomFile(ev)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ui.bgCard)
                        .border(1.dp, if (enabled && masterOn) ui.accent.copy(alpha = 0.35f) else ui.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(ev.label, color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (custom != null) "自定义文件：${custom.name}" else "内置清脆提示音（可放 ${ev.fileBase}.mp3 替换）",
                            color = ui.textSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ui.accentSoft)
                                .clickable { onPreviewEvent(ev) }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text("试听 ▶", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (enabled) ui.accent else ui.bgPanel)
                                .border(1.dp, if (enabled) ui.accent else ui.border, RoundedCornerShape(50))
                                .clickable { onToggleEvent(ev) }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(if (enabled) "开启" else "关闭", color = if (enabled) Color.White else ui.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("音频通道设置", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallToggle("导航通道（混音）", useNavChannel, ui, Modifier.weight(1f)) { onSetNavChannel(true) }
                SmallToggle("媒体通道", !useNavChannel, ui, Modifier.weight(1f)) { onSetNavChannel(false) }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.bgCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("自定义音效说明", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("软件已内置清脆提示音，直接点左侧「试听」即可体验。", color = ui.textSecondary, fontSize = 11.sp)
                Text("如果想换自己的语音或跑车音效，把 mp3 / wav 文件放进车机：", color = ui.textSecondary, fontSize = 11.sp)
                Text(soundManager.soundDirDisplay(), color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("文件名对应：D.mp3 / R.mp3 / N.mp3 / P.mp3 / start.mp3", color = ui.textSecondary, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun ToolsScreen(
    adbConnected: Boolean,
    adbStatusText: String,
    onConnectAdb: () -> Unit,
    onRunAdbAction: (String, suspend () -> Boolean) -> Unit,
    adbClient: LocalAdbClient,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    eyeCare: Boolean,
    onToggleEyeCare: () -> Unit,
    floatingBallOn: Boolean,
    onToggleFloatingBall: () -> Unit,
    autoStart: Boolean,
    onToggleAutoStart: () -> Unit,
    skipIfRunning: Boolean,
    onToggleSkipRunning: () -> Unit,
    autoStartPkgs: Set<String>,
    onToggleAutoStartPkg: (String) -> Unit,
    onTestAutoStart: () -> Unit,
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
        // 左侧：本机 ADB 工具箱 + 亮度预设 + 常用开关
        Column(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 本机 ADB 卡片
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (adbConnected) Color(0x1634C759) else ui.bgCard)
                    .border(1.dp, if (adbConnected) Color(0xFF28A745) else ui.border, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("本机 ADB 系统通道", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(adbStatusText, color = if (adbConnected) Color(0xFF28A745) else ui.textSecondary, fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (adbConnected) Color(0xFF28A745) else ui.accent)
                        .clickable { onConnectAdb() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(if (adbConnected) "重新连接" else "连接 ADB", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 亮度滑块 + 日间/夜间/360 一键预设
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (adbConnected) "全局系统亮度（ADB 直控）" else "屏幕亮度（即时生效）", color = ui.textSecondary, fontSize = 11.sp)
                Text("${(brightness * 100).toInt()}%", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Slider(value = brightness, onValueChange = onBrightnessChange, valueRange = 0.12f..1.0f)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallToggle("日间 90%", brightness in 0.85f..0.95f, ui, Modifier.weight(1f)) { onBrightnessChange(0.90f) }
                SmallToggle("夜间 35%", brightness <= 0.42f, ui, Modifier.weight(1f)) { onBrightnessChange(0.35f) }
                SmallToggle("360 最亮", brightness >= 0.98f, ui, Modifier.weight(1f)) { onBrightnessChange(1.0f) }
            }

            // ADB 系统指令区
            Text("ADB 系统快捷指令", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallToggle("工程模式", false, ui, Modifier.weight(1f)) { onRunAdbAction("打开工程模式") { adbClient.openEngineeringMode() } }
                SmallToggle("开发者模式", false, ui, Modifier.weight(1f)) { onRunAdbAction("打开开发者模式") { adbClient.openDeveloperSettings() } }
                SmallToggle("修WiFi感叹号", false, ui, Modifier.weight(1f)) { onRunAdbAction("修复 WiFi 联网检测") { adbClient.fixWifiCaptivePortal(true) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallToggle("禁用系统OTA", false, ui, Modifier.weight(1f)) { onRunAdbAction("禁用系统 OTA 更新") { adbClient.setOtaEnabled(false) } }
                SmallToggle("恢复系统OTA", false, ui, Modifier.weight(1f)) { onRunAdbAction("恢复系统 OTA 更新") { adbClient.setOtaEnabled(true) } }
                SmallToggle("返回桌面", false, ui, Modifier.weight(1f)) { onRunAdbAction("返回车机桌面") { adbClient.goHome() } }
            }

            // 常用本地工具开关
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallToggle("苹果小白点", floatingBallOn, ui, Modifier.weight(1f), onToggleFloatingBall)
                SmallToggle("夜间护眼", eyeCare, ui, Modifier.weight(1f), onToggleEyeCare)
                SmallToggle("开机自启", autoStart, ui, Modifier.weight(1f), onToggleAutoStart)
            }
        }

        // 右侧：多 App 自启队列 + OBD2 + 快捷应用
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("多应用自启（已选 ${autoStartPkgs.size}）", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallPillBtn(if (skipIfRunning) "已运行跳过:开" else "已运行跳过:关", if (skipIfRunning) ui.accentSoft else ui.bgCard, if (skipIfRunning) ui.accent else ui.textSecondary, onToggleSkipRunning)
                    SmallPillBtn("立即测试", ui.accent, Color.White, onTestAutoStart)
                }
            }

            // OBD2 紧凑栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ui.bgCard)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("蓝牙 OBD2：$obdStatus", color = ui.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (obdConnected) {
                    Text("断开", color = ui.danger, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onDisconnectObd() })
                } else {
                    Text("扫描蓝牙", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onScanBt() })
                }
            }
            if (btDevices.isNotEmpty() && !obdConnected) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    btDevices.take(3).forEach { dev ->
                        SmallPillBtn("连 ${dev.name}", ui.accentSoft, ui.accent) { onConnectObd(dev.address, dev.name) }
                    }
                }
            }

            Text("点应用直接打开，点右上角「自启」加入开机队列", color = ui.textSecondary, fontSize = 10.sp)
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(installedApps) { app ->
                    val inAuto = app.packageName in autoStartPkgs
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (inAuto) ui.accentSoft else ui.bgCard)
                            .border(1.dp, if (inAuto) ui.accent else ui.border, RoundedCornerShape(11.dp))
                            .clickable { onLaunchApp(app.packageName) }
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(
                                if (inAuto) "✓自启" else "+自启",
                                color = if (inAuto) ui.accent else ui.textSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onToggleAutoStartPkg(app.packageName) }
                            )
                        }
                        Text(app.label, color = ui.textPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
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
private fun ControlTile(title: String, state: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) ui.accentSoft else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(state, color = if (active) ui.accent else ui.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
        Text(label, color = if (active) Color.White else ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
