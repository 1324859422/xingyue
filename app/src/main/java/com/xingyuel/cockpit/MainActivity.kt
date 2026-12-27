package com.xingyuel.cockpit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.xingyuel.cockpit.car.CarProperties
import com.xingyuel.cockpit.car.VehicleBridge
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.cluster.ClusterDashboardView
import com.xingyuel.cockpit.cluster.ClusterPresentation
import com.xingyuel.cockpit.cluster.ClusterSkin
import com.xingyuel.cockpit.cluster.ClusterSkinCatalog
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sin

data class InstalledAppItem(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {

    private lateinit var bridge: VehicleBridge
    private var clusterPresentation: ClusterPresentation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        val connected = bridge.tryConnect()

        setContent {
            CockpitApp(
                initialConnected = connected,
                onReadDisplays = { listDisplays() },
                onStartCast = { displayId, skin, snapshot -> startClusterCast(displayId, skin, snapshot) },
                onStopCast = { stopClusterCast() },
                onUpdateCast = { snapshot, skin ->
                    clusterPresentation?.updateSkin(skin)
                    clusterPresentation?.updateSnapshot(snapshot)
                },
                onBridge = bridge,
                onToast = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() },
                getAutoStart = {
                    getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
                        .getBoolean("auto_start", false)
                },
                setAutoStart = { enabled ->
                    getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("auto_start", enabled).apply()
                },
                onLoadApps = { loadInstalledApps() },
                onLaunchApp = { pkg -> launchPackage(pkg) },
                onCountCustomThemes = { countCustomThemeFiles() }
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

    private fun listDisplays(): List<Display> {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.toList()
    }

    private fun loadInstalledApps(): List<InstalledAppItem> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { ri ->
                    InstalledAppItem(
                        label = ri.loadLabel(pm).toString(),
                        packageName = ri.activityInfo.packageName
                    )
                }
                .filter { it.packageName != packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.label }
                .take(24)
        }.getOrDefault(emptyList())
    }

    private fun launchPackage(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            runCatching { startActivity(launch) }
        } else {
            Toast.makeText(this, "无法打开：$pkg", Toast.LENGTH_SHORT).show()
        }
    }

    private fun countCustomThemeFiles(): Int {
        val dir = File("/sdcard${ClusterSkinCatalog.CUSTOM_THEME_DIR}")
        return if (dir.exists() && dir.isDirectory) {
            dir.listFiles { f -> f.isFile && (f.name.endsWith(".png", true) || f.name.endsWith(".jpg", true) || f.name.endsWith(".webp", true)) }?.size ?: 0
        } else 0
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
        bridge.release()
        super.onDestroy()
    }
}

private enum class CockpitTab(val title: String) {
    OVERVIEW("仪表总览"),
    THEMES("仪表切换"),
    CLUSTER("仪表投射"),
    CONTROL("车控开关"),
    APPS("快捷应用"),
    DIAG("系统诊断")
}

@Composable
private fun CockpitApp(
    initialConnected: Boolean,
    onReadDisplays: () -> List<Display>,
    onStartCast: (Int, ClusterSkin, VehicleSnapshot) -> Boolean,
    onStopCast: () -> Unit,
    onUpdateCast: (VehicleSnapshot, ClusterSkin) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    getAutoStart: () -> Boolean,
    setAutoStart: (Boolean) -> Unit,
    onLoadApps: () -> List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    onCountCustomThemes: () -> Int
) {
    var activeTab by remember { mutableStateOf(CockpitTab.OVERVIEW) }
    var activeSkin by remember { mutableStateOf(ClusterSkinCatalog.builtInSkins.first()) }
    var simDriving by remember { mutableStateOf(false) }
    var casting by remember { mutableStateOf(false) }
    var autoStart by remember { mutableStateOf(getAutoStart()) }
    var clock by remember { mutableStateOf("00:00:00") }
    var displays by remember { mutableStateOf(onReadDisplays()) }
    var selectedDisplayId by remember { mutableStateOf(displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId ?: 0) }
    val installedApps = remember { onLoadApps() }
    val customThemeCount = remember { onCountCustomThemes() }

    var snapshot by remember {
        val (pct, liters) = onBridge.readFuel()
        mutableStateOf(
            VehicleSnapshot(
                ecarxAvailable = initialConnected,
                statusMessage = if (initialConnected) "已连接 ECARX 服务" else "模拟模式（未检测到原厂权限）",
                fuelPercent = pct,
                fuelLiters = liters
            )
        )
    }

    val accent = activeSkin.accent
    val bgMain = Color(0xFF070B12)
    val bgPanel = Color(0xFF0F1624)
    val bgCard = Color(0xFF162033)

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        while (true) {
            clock = fmt.format(Date())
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

    Column(modifier = Modifier.fillMaxSize().background(bgMain)) {
        // 顶部精简栏（已启用沉浸式全屏，不再与手机状态栏重叠）
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp).background(bgPanel).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("星越L 银河小助手 V2", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = if (snapshot.ecarxAvailable) "ECARX 实车" else "模拟模式",
                    color = if (snapshot.ecarxAvailable) Color(0xFF34D399) else Color(0xFF00D4FF),
                    fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x2200D4FF)).padding(horizontal = 9.dp, vertical = 2.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(if (casting) "● 投射中" else "未投射", color = if (casting) Color(0xFF34D399) else Color(0xFF94A3B8), fontSize = 12.sp)
                Text(clock, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Button(
                    onClick = {
                        simDriving = !simDriving
                        if (!simDriving) {
                            snapshot = snapshot.copy(speedKmh = 0, rpm = 820, voltage = 12.6f, gear = "P")
                            if (casting) onUpdateCast(snapshot, activeSkin)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00D4FF), contentColor = Color(0xFF06101B)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(if (simDriving) "停止试驾" else "模拟试驾", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 主体：左侧 6 栏导航 + 右侧切换内容
        Row(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier.width(128.dp).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CockpitTab.values().forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color(0x2200D4FF) else Color.Transparent)
                            .border(1.dp, if (selected) Color(0xFF00D4FF) else Color.Transparent, RoundedCornerShape(9.dp))
                            .clickable { activeTab = tab }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            tab.title,
                            color = if (selected) Color(0xFF00D4FF) else Color(0xFF94A3B8),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text("2021款 · 8:3", color = Color(0xFF64748B), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tabTransition"
                ) { tab ->
                    when (tab) {
                        CockpitTab.OVERVIEW -> AnimatedContent(
                            targetState = activeSkin,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "skinSwitch"
                        ) { currentSkin ->
                            ClusterDashboardView(
                                skin = currentSkin,
                                snapshot = snapshot,
                                clockText = clock.take(5),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        CockpitTab.THEMES -> ThemeGalleryScreen(
                            activeSkin = activeSkin,
                            snapshot = snapshot,
                            clockText = clock.take(5),
                            customCount = customThemeCount,
                            onSelect = { chosen ->
                                activeSkin = chosen
                                if (casting) onUpdateCast(snapshot, chosen)
                                onToast("已切换仪表：${chosen.title}")
                            },
                            bgPanel = bgPanel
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
                                    onStopCast()
                                    casting = false
                                } else {
                                    val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                    casting = ok
                                    if (ok) onToast("已投射【${activeSkin.title}】到 Display $selectedDisplayId")
                                }
                            },
                            bgPanel = bgPanel,
                            bgCard = bgCard
                        )
                        CockpitTab.CONTROL -> ControlScreen(
                            snapshot = snapshot,
                            onUpdate = { snapshot = it },
                            onBridge = onBridge,
                            onToast = onToast,
                            bgPanel = bgPanel,
                            bgCard = bgCard
                        )
                        CockpitTab.APPS -> AppsScreen(
                            autoStart = autoStart,
                            onToggleAutoStart = { enabled ->
                                autoStart = enabled
                                setAutoStart(enabled)
                                onToast(if (enabled) "已开启开机自启" else "已关闭开机自启")
                            },
                            apps = installedApps,
                            onLaunchApp = onLaunchApp,
                            bgPanel = bgPanel,
                            bgCard = bgCard
                        )
                        CockpitTab.DIAG -> DiagScreen(snapshot, displays, customThemeCount, bgPanel, bgCard)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeGalleryScreen(
    activeSkin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    customCount: Int,
    onSelect: (ClusterSkin) -> Unit,
    bgPanel: Color
) {
    Column(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("仪表盘主题切换（点选即刻生效并联动投射）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("外部皮肤目录：/sdcard${ClusterSkinCatalog.CUSTOM_THEME_DIR}（已发现 $customCount 张）", color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ClusterSkinCatalog.builtInSkins) { skin ->
                val selected = skin.id == activeSkin.id
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF162033))
                        .border(2.dp, if (selected) Color(0xFF00D4FF) else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { onSelect(skin) }
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ClusterDashboardView(
                        skin = skin,
                        snapshot = snapshot,
                        clockText = clockText,
                        compact = true,
                        modifier = Modifier.fillMaxWidth().height(92.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(skin.title, color = if (selected) Color(0xFF00D4FF) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (selected) Text("使用中", color = Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
    bgPanel: Color,
    bgCard: Color
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.weight(1.3f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前将投射的仪表画面（${activeSkin.title}）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            ClusterDashboardView(
                skin = activeSkin,
                snapshot = snapshot,
                clockText = clockText,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            Text("提示：切换其他皮肤请点左侧「仪表切换」栏", color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("目标屏幕 Display ID", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("刷新", color = Color(0xFF00D4FF), fontSize = 12.sp, modifier = Modifier.clickable { onRefreshDisplays() })
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                displays.forEach { d ->
                    val sel = d.displayId == selectedDisplayId
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bgCard)
                            .border(1.dp, if (sel) Color(0xFF00D4FF) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { onSelectDisplay(d.displayId) }.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("#${d.displayId} ${d.name}", color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = Color(0xFF00D4FF), fontSize = 11.sp)
                    }
                }
            }
            Button(
                onClick = onToggleCast,
                modifier = Modifier.fillMaxWidth().height(42.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00D4FF), contentColor = Color(0xFF06101B))
            ) {
                Text(if (casting) "停止投射" else "开始投射到所选屏幕", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ControlScreen(
    snapshot: VehicleSnapshot,
    onUpdate: (VehicleSnapshot) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    bgPanel: Color,
    bgCard: Color
) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("原厂车控全集（复用自 MIT 开源 Geely_Monjaro_Widgets）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("主驾加热", "${snapshot.driverSeatHeat}档", snapshot.driverSeatHeat > 0, bgCard, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatHeat = n)); onToast(if (ok) "主驾加热：$n" else "模拟：主驾加热 $n 档")
            }
            ControlTile("副驾加热", "${snapshot.passengerSeatHeat}档", snapshot.passengerSeatHeat > 0, bgCard, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatHeat)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatHeat = n)); onToast(if (ok) "副驾加热：$n" else "模拟：副驾加热 $n 档")
            }
            ControlTile("主驾通风", "${snapshot.driverSeatVent}档", snapshot.driverSeatVent > 0, bgCard, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.driverSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatVent = n)); onToast(if (ok) "主驾通风：$n" else "模拟：主驾通风 $n 档")
            }
            ControlTile("副驾通风", "${snapshot.passengerSeatVent}档", snapshot.passengerSeatVent > 0, bgCard, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.passengerSeatVent)
                val ok = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatVent = n)); onToast(if (ok) "副驾通风：$n" else "模拟：副驾通风 $n 档")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("方向盘加热", "${snapshot.steeringHeat}档", snapshot.steeringHeat > 0, bgCard, Modifier.weight(1f)) {
                val n = CarProperties.nextSeatLevel(snapshot.steeringHeat)
                val ok = onBridge.setSeatLevel(CarProperties.STEERING_WHEEL_HEATING, 0, n)
                onUpdate(snapshot.copy(steeringHeat = n)); onToast(if (ok) "方向盘加热：$n" else "模拟：方向盘加热 $n 档")
            }
            ControlTile("主驾记忆", "档位${snapshot.driverSeatMemory + 1}", snapshot.driverSeatMemory > 0, bgCard, Modifier.weight(1f)) {
                val n = (snapshot.driverSeatMemory + 1) % 2
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, n)
                onUpdate(snapshot.copy(driverSeatMemory = n)); onToast(if (ok) "主驾记忆已切到 ${n + 1}" else "模拟：主驾记忆 ${n + 1}")
            }
            ControlTile("副驾记忆", "档位${snapshot.passengerSeatMemory + 1}", snapshot.passengerSeatMemory > 0, bgCard, Modifier.weight(1f)) {
                val n = (snapshot.passengerSeatMemory + 1) % 3
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_PASSENGER, n)
                onUpdate(snapshot.copy(passengerSeatMemory = n)); onToast(if (ok) "副驾记忆已切到 ${n + 1}" else "模拟：副驾记忆 ${n + 1}")
            }
            ControlTile("电动后备箱", if (snapshot.trunkOpen) "已开启" else "已关闭", snapshot.trunkOpen, bgCard, Modifier.weight(1f)) {
                val n = !snapshot.trunkOpen
                val ok = onBridge.setToggle(CarProperties.TRUNK_COMMAND, CarProperties.AREA_TRUNK, if (n) CarProperties.TRUNK_OPEN else CarProperties.TRUNK_CLOSE)
                onUpdate(snapshot.copy(trunkOpen = n)); onToast(if (ok) "已发送后备箱指令" else "模拟：后备箱${if (n) "开" else "关"}")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlTile("空调内循环", if (snapshot.recirculationOn) "内循环" else "外循环", snapshot.recirculationOn, bgCard, Modifier.weight(1f)) {
                val n = !snapshot.recirculationOn
                val ok = onBridge.setToggle(CarProperties.AIR_CIRCULATION, 0, if (n) CarProperties.CIRCULATION_INNER else CarProperties.CIRCULATION_OUTSIDE)
                onUpdate(snapshot.copy(recirculationOn = n)); onToast(if (ok) "已切换循环" else "模拟：${if (n) "内循环" else "外循环"}")
            }
            ControlTile("后挡风除霜", if (snapshot.rearDefrostOn) "开启" else "关闭", snapshot.rearDefrostOn, bgCard, Modifier.weight(1f)) {
                val n = !snapshot.rearDefrostOn
                val ok = onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(rearDefrostOn = n)); onToast(if (ok) "已切换除霜" else "模拟：除霜${if (n) "开" else "关"}")
            }
            ControlTile("陡坡缓降", if (snapshot.hdcOn) "开启" else "关闭", snapshot.hdcOn, bgCard, Modifier.weight(1f)) {
                val n = !snapshot.hdcOn
                val ok = onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (n) 1 else 0)
                onUpdate(snapshot.copy(hdcOn = n)); onToast(if (ok) "已切换 HDC" else "模拟：HDC${if (n) "开" else "关"}")
            }
            ControlTile("雨刮维修", if (snapshot.wiperServiceOn) "维修位" else "正常位", snapshot.wiperServiceOn, bgCard, Modifier.weight(1f)) {
                val n = !snapshot.wiperServiceOn
                val ok = onBridge.setToggle(CarProperties.WIPER_SERVICE_POSITION, CarProperties.AREA_FRONT_WIPER, if (n) 1 else 0)
                onUpdate(snapshot.copy(wiperServiceOn = n)); onToast(if (ok) "已发送雨刮维修" else "模拟：雨刮${if (n) "维修位" else "正常位"}")
            }
        }
    }
}

@Composable
private fun ControlTile(title: String, stateText: String, active: Boolean, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.height(68.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) Color(0x2600D4FF) else bg)
            .border(1.dp, if (active) Color(0xFF00D4FF) else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Text(stateText, color = if (active) Color(0xFF00D4FF) else Color(0xFF94A3B8), fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun AppsScreen(
    autoStart: Boolean,
    onToggleAutoStart: (Boolean) -> Unit,
    apps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    bgPanel: Color,
    bgCard: Color
) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bgCard).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("开机自动启动星越L 银河小助手（BootReceiver）", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Switch(checked = autoStart, onCheckedChange = onToggleAutoStart)
        }
        Text("本机 / 车机已安装应用（共扫到 ${apps.size} 个，点击直接打开）", color = Color(0xFF94A3B8), fontSize = 12.sp)
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(apps) { app ->
                Box(
                    modifier = Modifier.height(50.dp).clip(RoundedCornerShape(9.dp)).background(bgCard)
                        .clickable { onLaunchApp(app.packageName) }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(app.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun DiagScreen(s: VehicleSnapshot, displays: List<Display>, customThemeCount: Int, bgPanel: Color, bgCard: Color) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("实车系统诊断信息", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Android 版本：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})  |  机型：${Build.MANUFACTURER} ${Build.MODEL}", color = Color.White, fontSize = 12.sp)
        Text("ECARX 接口状态：${s.statusMessage}", color = if (s.ecarxAvailable) Color(0xFF34D399) else Color(0xFF00D4FF), fontSize = 12.sp)
        Text("自定义仪表主题目录：/sdcard${ClusterSkinCatalog.CUSTOM_THEME_DIR}（已发现 $customThemeCount 张图片）", color = Color(0xFF94A3B8), fontSize = 12.sp)
        Text("检测到的屏幕数量：${displays.size}", color = Color.White, fontSize = 12.sp)
        displays.forEach { d ->
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bgCard).padding(8.dp)) {
                Text("Display #${d.displayId}  |  ${d.name}  |  ${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = Color(0xFF00D4FF), fontSize = 12.sp)
            }
        }
    }
}
