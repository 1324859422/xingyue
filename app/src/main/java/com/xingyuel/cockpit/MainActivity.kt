package com.xingyuel.cockpit

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.CarProperties
import com.xingyuel.cockpit.car.VehicleBridge
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.cluster.ClusterPresentation
import com.xingyuel.cockpit.cluster.ClusterTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private lateinit var bridge: VehicleBridge
    private var clusterPresentation: ClusterPresentation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        val connected = bridge.tryConnect()

        setContent {
            CockpitApp(
                initialConnected = connected,
                onReadDisplays = { listDisplays() },
                onStartCast = { displayId, theme, snapshot -> startClusterCast(displayId, theme, snapshot) },
                onStopCast = { stopClusterCast() },
                onUpdateCast = { snapshot, theme ->
                    clusterPresentation?.updateTheme(theme)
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
                }
            )
        }
    }

    private fun listDisplays(): List<Display> {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.toList()
    }

    private fun startClusterCast(displayId: Int, theme: ClusterTheme, snapshot: VehicleSnapshot): Boolean {
        stopClusterCast()
        val display = listDisplays().firstOrNull { it.displayId == displayId } ?: return false
        return try {
            val pres = ClusterPresentation(this, display, theme)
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
    CLUSTER("仪表投射"),
    CONTROL("车控开关"),
    APPS("快捷应用"),
    DIAG("系统诊断")
}

@Composable
private fun CockpitApp(
    initialConnected: Boolean,
    onReadDisplays: () -> List<Display>,
    onStartCast: (Int, ClusterTheme, VehicleSnapshot) -> Boolean,
    onStopCast: () -> Unit,
    onUpdateCast: (VehicleSnapshot, ClusterTheme) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    getAutoStart: () -> Boolean,
    setAutoStart: (Boolean) -> Unit
) {
    var activeTab by remember { mutableStateOf(CockpitTab.OVERVIEW) }
    var theme by remember { mutableStateOf(ClusterTheme.TECH_BLUE) }
    var simDriving by remember { mutableStateOf(false) }
    var casting by remember { mutableStateOf(false) }
    var autoStart by remember { mutableStateOf(getAutoStart()) }
    var clock by remember { mutableStateOf("00:00:00") }
    var displays by remember { mutableStateOf(onReadDisplays()) }
    var selectedDisplayId by remember { mutableStateOf(displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId ?: 0) }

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

    val accent = Color(android.graphics.Color.parseColor(theme.accentHex))
    val bgMain = Color(0xFF080D16)
    val bgPanel = Color(0xFF0F1624)
    val bgCard = Color(0xFF162033)

    // 时钟刷新
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        while (true) {
            clock = fmt.format(Date())
            delay(1000)
        }
    }

    // 模拟试驾循环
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
            if (casting) onUpdateCast(snapshot, theme)
            delay(350)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(bgMain)) {
        // 顶部状态栏
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).background(bgPanel).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("星越L 银河小助手", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    text = if (snapshot.ecarxAvailable) "ECARX 已连接" else "模拟模式",
                    color = if (snapshot.ecarxAvailable) Color(0xFF34D399) else accent,
                    fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x2200D4FF)).padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (casting) "投射中" else "未投射", color = if (casting) Color(0xFF34D399) else Color.Gray, fontSize = 13.sp)
                Text(clock, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Button(
                    onClick = {
                        simDriving = !simDriving
                        if (!simDriving) {
                            snapshot = snapshot.copy(speedKmh = 0, rpm = 820, voltage = 12.6f, gear = "P")
                            if (casting) onUpdateCast(snapshot, theme)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF06101B)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text(if (simDriving) "停止试驾" else "模拟试驾", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 主体：左导航 + 右内容
        Row(modifier = Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.width(148.dp).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CockpitTab.values().forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color(0x2200D4FF) else Color.Transparent)
                            .border(1.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { activeTab = tab }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text(tab.title, color = if (selected) accent else Color(0xFF94A3B8), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text("2021款 · 8:3", color = Color(0xFF64748B), fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (activeTab) {
                    CockpitTab.OVERVIEW -> OverviewScreen(snapshot, accent, bgPanel, bgCard)
                    CockpitTab.CLUSTER -> ClusterScreen(
                        displays = displays,
                        selectedDisplayId = selectedDisplayId,
                        onSelectDisplay = { selectedDisplayId = it },
                        onRefreshDisplays = { displays = onReadDisplays() },
                        theme = theme,
                        onSelectTheme = {
                            theme = it
                            if (casting) onUpdateCast(snapshot, it)
                        },
                        casting = casting,
                        onToggleCast = {
                            if (casting) {
                                onStopCast()
                                casting = false
                            } else {
                                val ok = onStartCast(selectedDisplayId, theme, snapshot)
                                casting = ok
                                if (ok) onToast("已投射到 Display $selectedDisplayId")
                            }
                        },
                        accent = accent,
                        bgPanel = bgPanel,
                        bgCard = bgCard
                    )
                    CockpitTab.CONTROL -> ControlScreen(
                        snapshot = snapshot,
                        onUpdate = { snapshot = it },
                        onBridge = onBridge,
                        onToast = onToast,
                        accent = accent,
                        bgPanel = bgPanel,
                        bgCard = bgCard
                    )
                    CockpitTab.APPS -> AppsScreen(autoStart, { enabled ->
                        autoStart = enabled
                        setAutoStart(enabled)
                        onToast(if (enabled) "已开启开机自启" else "已关闭开机自启")
                    }, bgPanel, bgCard, accent)
                    CockpitTab.DIAG -> DiagScreen(snapshot, displays, bgPanel, bgCard, accent)
                }
            }
        }
    }
}

@Composable
private fun OverviewScreen(s: VehicleSnapshot, accent: Color, bgPanel: Color, bgCard: Color) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${s.speedKmh}", color = accent, fontSize = 72.sp, fontWeight = FontWeight.Black)
                Text("KM/H 车速", color = Color(0xFF94A3B8), fontSize = 14.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(accent).padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    Text("${s.gear} 挡", color = Color(0xFF06101B), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                Text("油量 ${String.format("%.0f", s.fuelPercent)}% · ${String.format("%.1f", s.fuelLiters)} L", color = Color.White, fontSize = 14.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${s.rpm}", color = Color(0xFFFF8A2B), fontSize = 64.sp, fontWeight = FontWeight.Black)
                Text("RPM 转速", color = Color(0xFF94A3B8), fontSize = 14.sp)
            }
        }
        Row(modifier = Modifier.fillMaxWidth().height(84.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("电瓶电压", "${String.format("%.1f", s.voltage)} V", Color(0xFF34D399), bgPanel, Modifier.weight(1f))
            StatCard("冷却液水温", "${s.coolantC} °C", Color(0xFF38BDF8), bgPanel, Modifier.weight(1f))
            StatCard("剩余油量", "${String.format("%.1f", s.fuelLiters)} L", Color(0xFFFBBF24), bgPanel, Modifier.weight(1f))
            StatCard("数据来源", if (s.ecarxAvailable) "ECARX 实车" else "模拟演示", accent, bgPanel, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, bg: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = Color(0xFF94A3B8), fontSize = 12.sp)
        Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ClusterScreen(
    displays: List<Display>,
    selectedDisplayId: Int,
    onSelectDisplay: (Int) -> Unit,
    onRefreshDisplays: () -> Unit,
    theme: ClusterTheme,
    onSelectTheme: (ClusterTheme) -> Unit,
    casting: Boolean,
    onToggleCast: () -> Unit,
    accent: Color,
    bgPanel: Color,
    bgCard: Color
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1.4f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("选择要投射的屏幕 Display ID", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                TextButton(onClick = onRefreshDisplays) { Text("刷新屏幕", color = accent) }
            }
            displays.forEach { d ->
                val sel = d.displayId == selectedDisplayId
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bgCard)
                        .border(1.dp, if (sel) accent else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { onSelectDisplay(d.displayId) }.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Display #${d.displayId}  (${d.name})", color = Color.White, fontSize = 13.sp)
                    Text("${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = accent, fontSize = 12.sp)
                }
            }
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text("仪表盘皮肤主题", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ClusterTheme.values().forEach { t ->
                    val sel = t == theme
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bgCard)
                            .border(1.dp, if (sel) accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { onSelectTheme(t) }.padding(12.dp)
                    ) {
                        Text(t.label, color = if (sel) accent else Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Button(
                onClick = onToggleCast,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF06101B))
            ) {
                Text(if (casting) "停止投射" else "开始投射到所选屏幕", fontWeight = FontWeight.Bold)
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
    accent: Color,
    bgPanel: Color,
    bgCard: Color
) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("原厂车控快捷开关（基于 GlyCar / MIT 开源接口）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ControlTile("主驾座椅加热", "${snapshot.driverSeatHeat} 档", snapshot.driverSeatHeat > 0, accent, bgCard, Modifier.weight(1f)) {
                val next = CarProperties.nextSeatLevel(snapshot.driverSeatHeat)
                val real = onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, next)
                onUpdate(snapshot.copy(driverSeatHeat = next))
                onToast(if (real) "已发送主驾加热：$next" else "模拟模式：主驾加热 $next 档")
            }
            ControlTile("主驾座椅通风", "${snapshot.driverSeatVent} 档", snapshot.driverSeatVent > 0, accent, bgCard, Modifier.weight(1f)) {
                val next = CarProperties.nextSeatLevel(snapshot.driverSeatVent)
                val real = onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, next)
                onUpdate(snapshot.copy(driverSeatVent = next))
                onToast(if (real) "已发送主驾通风：$next" else "模拟模式：主驾通风 $next 档")
            }
            ControlTile("方向盘加热", "${snapshot.steeringHeat} 档", snapshot.steeringHeat > 0, accent, bgCard, Modifier.weight(1f)) {
                val next = CarProperties.nextSeatLevel(snapshot.steeringHeat)
                val real = onBridge.setSeatLevel(CarProperties.STEERING_WHEEL_HEATING, 0, next)
                onUpdate(snapshot.copy(steeringHeat = next))
                onToast(if (real) "已发送方向盘加热：$next" else "模拟模式：方向盘加热 $next 档")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ControlTile("空调内循环", if (snapshot.recirculationOn) "开启" else "外循环", snapshot.recirculationOn, accent, bgCard, Modifier.weight(1f)) {
                val next = !snapshot.recirculationOn
                val v = if (next) CarProperties.CIRCULATION_INNER else CarProperties.CIRCULATION_OUTSIDE
                val real = onBridge.setToggle(CarProperties.AIR_CIRCULATION, 0, v)
                onUpdate(snapshot.copy(recirculationOn = next))
                onToast(if (real) "已切换循环模式" else "模拟模式：已切换循环")
            }
            ControlTile("后挡风除霜", if (snapshot.rearDefrostOn) "开启" else "关闭", snapshot.rearDefrostOn, accent, bgCard, Modifier.weight(1f)) {
                val next = !snapshot.rearDefrostOn
                val real = onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (next) 1 else 0)
                onUpdate(snapshot.copy(rearDefrostOn = next))
                onToast(if (real) "已切换除霜" else "模拟模式：除霜 ${if (next) "开" else "关"}")
            }
            ControlTile("陡坡缓降 HDC", if (snapshot.hdcOn) "开启" else "关闭", snapshot.hdcOn, accent, bgCard, Modifier.weight(1f)) {
                val next = !snapshot.hdcOn
                val real = onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (next) 1 else 0)
                onUpdate(snapshot.copy(hdcOn = next))
                onToast(if (real) "已切换 HDC" else "模拟模式：HDC ${if (next) "开" else "关"}")
            }
        }
    }
}

@Composable
private fun ControlTile(title: String, stateText: String, active: Boolean, accent: Color, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.height(92.dp).clip(RoundedCornerShape(12.dp)).background(if (active) Color(0x2200D4FF) else bg)
            .border(1.dp, if (active) accent else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(stateText, color = if (active) accent else Color(0xFF94A3B8), fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun AppsScreen(autoStart: Boolean, onToggleAutoStart: (Boolean) -> Unit, bgPanel: Color, bgCard: Color, accent: Color) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("启动与实用设置", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bgCard).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("开机自动启动星越L 银河小助手", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("通过 BootReceiver 监听开机广播（车机若限制自启需用 ADB 放行白名单）", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
            Switch(checked = autoStart, onCheckedChange = onToggleAutoStart)
        }
        Text("提示：你可以在后续版本里把高德地图、QQ音乐、网易云等车机包名填进来，实现一键跳转。", color = accent, fontSize = 13.sp)
    }
}

@Composable
private fun DiagScreen(s: VehicleSnapshot, displays: List<Display>, bgPanel: Color, bgCard: Color, accent: Color) {
    Column(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bgPanel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("实车系统诊断信息", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("Android 版本：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", color = Color.White, fontSize = 13.sp)
        Text("机型信息：${Build.MANUFACTURER} ${Build.MODEL}", color = Color.White, fontSize = 13.sp)
        Text("ECARX 接口状态：${s.statusMessage}", color = if (s.ecarxAvailable) Color(0xFF34D399) else accent, fontSize = 13.sp)
        Text("检测到的屏幕数量：${displays.size}", color = Color.White, fontSize = 13.sp)
        displays.forEach { d ->
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bgCard).padding(10.dp)) {
                Text("Display #${d.displayId} | ${d.name} | ${d.mode.physicalWidth}×${d.mode.physicalHeight}", color = accent, fontSize = 12.sp)
            }
        }
    }
}
