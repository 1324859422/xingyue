package com.xingyuel.cockpit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.*

/**
 * 车机联动设置区（9 大免 Root 原厂接口联动模块，每一项均配备独立开关）：
 * 1. 实时联动状态总览（点火/物理挡位/360/昼夜/副驾屏/手刹/AutoHold/机油温度/OneOS/高德）
 * 2. 自动昼夜切换（光感/近光灯 → 538247424 + 本应用深浅色联动）
 * 3. 360 全景智能联动（P→D 自动开启 / 转向灯回正自动关 / 退出自动恢复仪表投射）
 * 4. 副驾屏常亮 / 常闭（539495936，熄火自动释放）
 * 5. 方向盘方控接管 & MODE 键四态自定义（OneOS IInputManager）
 * 6. 上车自启队列、音乐自动续播、蓝牙自启与沉浸状态栏
 * 7. 原车吉利高德导航联动 & 高阶 VHAL/物理挡位补强
 */
@Composable
fun AutomationSettingsSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onManualTest360: () -> Unit = {},
    onManualTestMusic: () -> Unit = {},
    onManualRecoverCluster: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val cfg by AutomationPrefs.config.collectAsState()
    val status by AutomationEngine.status.collectAsState()
    val navi by GeelyNaviBridge.snapshot.collectAsState()
    val oneOsConnected by OneOsWheelKeyController.connected.collectAsState()
    val oneOsLastEvent by OneOsWheelKeyController.lastEventText.collectAsState()

    fun updateCfg(transform: (AutomationConfig) -> AutomationConfig) {
        AutomationPrefs.update(ctx, transform)
        AutomationEngine.syncSubServices(ctx)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. 实时联动状态看板
        SettingsGroupCard(
            badge = "联",
            badgeColor = Color(0xFF0A84FF),
            title = "车机联动总览（2021 星越L）",
            subtitle = "所有功能默认独立开关，按需开启，零 Root / 零固件修改",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (status.ecarxConnected) Color(0xFF28A745).copy(alpha = 0.16f) else Color(0xFFFF9F0A).copy(alpha = 0.16f))
                        .border(1.dp, if (status.ecarxConnected) Color(0xFF28A745) else Color(0xFFFF9F0A), RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        if (status.ecarxConnected) "原厂已连接" else "待机/模拟",
                        color = if (status.ecarxConnected) Color(0xFF28A745) else Color(0xFFFF9F0A),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoMiniStat("点火", status.ignitionLabel, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("物理挡位", status.gearLabel, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("360全景", status.avmState, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("昼夜", status.dayNightState, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
            }
            val v = status.latestVhal
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoMiniStat(
                    "手刹/AH",
                    "${if (v.handbrakeOn == true) "拉" else if (v.handbrakeOn == false) "放" else "-"}/${if (v.autoHoldOn == true) "亮" else if (v.autoHoldOn == false) "灭" else "-"}",
                    bgCard, border, textPrimary, textSecondary, Modifier.weight(1f)
                )
                AutoMiniStat(
                    "机油温",
                    v.oilTempC?.let { "${it.toInt()}℃" } ?: "-",
                    bgCard, border, textPrimary, textSecondary, Modifier.weight(1f)
                )
                AutoMiniStat(
                    "副驾屏",
                    status.passengerState,
                    bgCard, border, textPrimary, textSecondary, Modifier.weight(1f)
                )
                AutoMiniStat(
                    "OneOS",
                    if (oneOsConnected) "已连" else "未连",
                    bgCard, border, textPrimary, textSecondary, Modifier.weight(1f)
                )
            }
            Text(
                text = "最近动态：${status.lastEvent}",
                color = textSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 1. 自动昼夜切换
        SettingsGroupCard(
            badge = "夜",
            badgeColor = Color(0xFF5E5CE6),
            title = "自动昼夜切换",
            subtitle = "读取光感/暮光/近光灯，同步车机中控(538247424)与本应用主题",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            SettingsSwitchRow(
                title = "启用自动昼夜切换",
                subtitle = "开启后按所选策略与防抖秒数自动切换",
                checked = cfg.dayNightEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(dayNightEnabled = !it.dayNightEnabled) } }

            if (cfg.dayNightEnabled) {
                ModePillRow(
                    label = "切换模式",
                    options = DayNightTargetMode.values().map { it to it.label },
                    selected = cfg.dayNightMode,
                    accent = Color(0xFF5E5CE6),
                    bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { next -> updateCfg { it.copy(dayNightMode = next) } }

                SettingsSwitchRow(
                    title = "同步原车中控昼夜模式",
                    subtitle = "写入 ECARX 538247424 (DAY/NIGHT)",
                    checked = cfg.dayNightSyncCarDisplay,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(dayNightSyncCarDisplay = !it.dayNightSyncCarDisplay) } }

                SettingsSwitchRow(
                    title = "同步 Binz 界面深浅色",
                    subtitle = "随昼夜信号切换深蓝科技 / 极简浅色界面",
                    checked = cfg.dayNightSyncUiTheme,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(dayNightSyncUiTheme = !it.dayNightSyncUiTheme) } }

                SettingsSwitchRow(
                    title = "ADB uimode 兜底写入",
                    subtitle = "需已连接无线 ADB，兼容系统级深色模式",
                    checked = cfg.dayNightUseAdbFallback,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(dayNightUseAdbFallback = !it.dayNightUseAdbFallback) } }

                ModePillRow(
                    label = "防抖延迟",
                    options = listOf(1 to "1秒", 3 to "3秒", 5 to "5秒", 8 to "8秒"),
                    selected = cfg.dayNightDebounceSec,
                    accent = Color(0xFF5E5CE6),
                    bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { sec -> updateCfg { it.copy(dayNightDebounceSec = sec) } }
            }
        }

        // 2, 3, 4. 360 全景智能联动
        SettingsGroupCard(
            badge = "360",
            badgeColor = Color(0xFF00C7BE),
            title = "360 全景智能联动",
            subtitle = "P→D 自动打开、转向灯回正自动关、退出自动恢复仪表投射",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            SettingsSwitchRow(
                title = "P→D 自动打开 360 全景",
                subtitle = "拉起原厂 MainAvmActivity，带冷却防误触",
                checked = cfg.pdAuto360Enabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(pdAuto360Enabled = !it.pdAuto360Enabled) } }

            if (cfg.pdAuto360Enabled) {
                SettingsSwitchRow(
                    title = "兼容 P→N→D 快速过渡",
                    subtitle = "2 秒内经过 N 挡挂入 D 挡也会触发",
                    checked = cfg.pdAuto360AllowViaN,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(pdAuto360AllowViaN = !it.pdAuto360AllowViaN) } }
            }

            ModePillRow(
                label = "转向回正关 360",
                options = TurnClose360Mode.values().map { it to it.label },
                selected = cfg.turnClose360Mode,
                accent = Color(0xFF00C7BE),
                bgCard = bgCard, border = border, textPrimary = textPrimary
            ) { next -> updateCfg { it.copy(turnClose360Mode = next) } }

            SettingsSwitchRow(
                title = "360 退出自动恢复仪表投射",
                subtitle = "监听 587399424 1→0 下降沿后自动重建仪表画面",
                checked = cfg.autoRecoverClusterEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(autoRecoverClusterEnabled = !it.autoRecoverClusterEnabled) } }

            if (cfg.autoRecoverClusterEnabled) {
                ModePillRow(
                    label = "恢复延迟",
                    options = listOf(2 to "2秒", 4 to "4秒", 6 to "6秒"),
                    selected = cfg.autoRecoverClusterDelaySec,
                    accent = Color(0xFF00C7BE),
                    bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { sec -> updateCfg { it.copy(autoRecoverClusterDelaySec = sec) } }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF00C7BE).copy(alpha = 0.14f))
                        .border(1.dp, Color(0xFF00C7BE).copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .bubbleClickable {
                            AdvancedVhalBridge.launchAvm360(ctx)
                            onManualTest360()
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("测试打开 360", color = Color(0xFF00C7BE), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .bubbleClickable { AdvancedVhalBridge.setAvm360(ctx, false) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("测试关闭 360", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .bubbleClickable { onManualRecoverCluster() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("手动恢复仪表", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 5. 副驾屏控制
        SettingsGroupCard(
            badge = "副",
            badgeColor = Color(0xFFFF9F0A),
            title = "副驾娱乐屏控制",
            subtitle = "原厂开关 539495936（0=开, 1=关），熄火自动释放",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            ModePillRow(
                label = "屏幕策略",
                options = PassengerScreenMode.values().map { it to it.label },
                selected = cfg.passengerScreenMode,
                accent = Color(0xFFFF9F0A),
                bgCard = bgCard, border = border, textPrimary = textPrimary
            ) { next -> updateCfg { it.copy(passengerScreenMode = next) } }
        }

        // 6. OneOS 方向盘方控 & MODE 键自定义
        SettingsGroupCard(
            badge = "方",
            badgeColor = Color(0xFFFF375F),
            title = "OneOS 方向盘方控 & MODE 键",
            subtitle = "当前状态：$oneOsLastEvent",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            SettingsSwitchRow(
                title = "接管上一首 / 下一首 / 播放暂停",
                subtitle = "通过 OneOS IInputManager 透传至当前媒体播放器",
                checked = cfg.oneOsWheelEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(oneOsWheelEnabled = !it.oneOsWheelEnabled) } }

            SettingsSwitchRow(
                title = "启用 MODE 键四态自定义",
                subtitle = "支持单击 / 双击 / 三击 / 长按独立动作",
                checked = cfg.modeKeyCustomEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(modeKeyCustomEnabled = !it.modeKeyCustomEnabled) } }

            if (cfg.modeKeyCustomEnabled) {
                val actions = ModeKeyAction.values().map { it to it.label }
                ModePillRow("单击", actions, cfg.modeSingleAction, Color(0xFFFF375F), bgCard, border, textPrimary) { a ->
                    updateCfg { it.copy(modeSingleAction = a) }
                }
                ModePillRow("双击", actions, cfg.modeDoubleAction, Color(0xFFFF375F), bgCard, border, textPrimary) { a ->
                    updateCfg { it.copy(modeDoubleAction = a) }
                }
                ModePillRow("三击", actions, cfg.modeTripleAction, Color(0xFFFF375F), bgCard, border, textPrimary) { a ->
                    updateCfg { it.copy(modeTripleAction = a) }
                }
                ModePillRow("长按", actions, cfg.modeLongAction, Color(0xFFFF375F), bgCard, border, textPrimary) { a ->
                    updateCfg { it.copy(modeLongAction = a) }
                }
            }
        }

        // 7. 上车自启、音乐续播与实用工具
        SettingsGroupCard(
            badge = "音",
            badgeColor = Color(0xFF30D158),
            title = "上车自启、音乐续播与工具",
            subtitle = "点火触发（熄火自动熔断），副驾屏定向 Display #3",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            SettingsSwitchRow(
                title = "点火后自动运行自启队列",
                subtitle = "与现有「开机自启应用」列表联动",
                checked = cfg.autoLaunchOnIgnEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(autoLaunchOnIgnEnabled = !it.autoLaunchOnIgnEnabled) } }

            if (cfg.autoLaunchOnIgnEnabled) {
                SettingsSwitchRow(
                    title = "自启完成后自动返回桌面",
                    subtitle = "避免后台应用一直停留在前台",
                    checked = cfg.autoLaunchReturnHome,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(autoLaunchReturnHome = !it.autoLaunchReturnHome) } }
            }

            SettingsSwitchRow(
                title = "上车自动续播音乐",
                subtitle = "支持通用媒体按键、网易云 IoT、酷狗车机、StreamMusic",
                checked = cfg.autoPlayMusicEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(autoPlayMusicEnabled = !it.autoPlayMusicEnabled) } }

            if (cfg.autoPlayMusicEnabled) {
                ModePillRow(
                    label = "播放器目标",
                    options = MusicAutoPlayTarget.values().map { it to it.label },
                    selected = cfg.autoPlayMusicTarget,
                    accent = Color(0xFF30D158),
                    bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { t -> updateCfg { it.copy(autoPlayMusicTarget = t) } }

                SettingsActionRow(
                    title = "立即测试音乐续播",
                    subtitle = "向「${cfg.autoPlayMusicTarget.label}」发送一次播放指令",
                    actionLabel = "测试",
                    accent = Color(0xFF30D158),
                    bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) {
                    AutomationEngine.resumeMusic(ctx, cfg.autoPlayMusicTarget)
                    onManualTestMusic()
                }
            }

            SettingsSwitchRow(
                title = "上车自动开启蓝牙",
                subtitle = "点火后检测蓝牙关闭则自动尝试打开",
                checked = cfg.autoEnableBluetooth,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(autoEnableBluetooth = !it.autoEnableBluetooth) } }

            SettingsSwitchRow(
                title = "沉浸式隐藏顶部状态栏",
                subtitle = "通过无线 ADB 设置 policy_control，关闭立即恢复",
                checked = cfg.immersiveHideStatusBar,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(immersiveHideStatusBar = !it.immersiveHideStatusBar) } }
        }

        // 8 & 9. 原车高德导航联动 & 高阶 VHAL 数据补强
        SettingsGroupCard(
            badge = "导",
            badgeColor = Color(0xFF64D2FF),
            title = "高德导航联动与高阶数据补强",
            subtitle = "AIDL 协议直读（30407/30424/80189/80194）+ D1~D8/VHAL",
            bgPanel = bgPanel,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) {
            SettingsSwitchRow(
                title = "启用高阶 VHAL / D1~D8 物理挡位补强",
                subtitle = "读取手刹、AutoHold、机油温度、精准油门/刹车、物理挡位",
                checked = cfg.advancedVhalEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(advancedVhalEnabled = !it.advancedVhalEnabled) } }

            SettingsSwitchRow(
                title = "启用原车吉利高德导航联动",
                subtitle = "绑定 com.geely.map JSON 协议，同步路口/车道/红绿灯倒计时",
                checked = cfg.geelyNaviEnabled,
                accent = accent, bgCard = bgCard, border = border,
                textPrimary = textPrimary, textSecondary = textSecondary
            ) { updateCfg { it.copy(geelyNaviEnabled = !it.geelyNaviEnabled) } }

            if (cfg.geelyNaviEnabled) {
                val tlText = when (navi.trafficLightStatus) {
                    2 -> "红灯 ${navi.trafficLightCountdown}s"
                    5 -> "绿灯 ${navi.trafficLightCountdown}s"
                    8 -> "黄灯 ${navi.trafficLightCountdown}s"
                    else -> "无信号"
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoMiniStat("连接", if (navi.bound) "已绑定" else "未绑定", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    AutoMiniStat("状态", if (navi.navigating) "导航中" else if (navi.cruising) "巡航中" else "空闲", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    AutoMiniStat("红绿灯", tlText, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    AutoMiniStat("限速", if (navi.limitedSpeed > 0) "${navi.limitedSpeed}" else "-", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                }
                if (navi.nextRoadName.isNotBlank() || navi.curRoadName.isNotBlank()) {
                    Text(
                        text = "当前：${navi.curRoadName.ifBlank { "-" }}  →  下一路：${navi.nextRoadName.ifBlank { "-" }}（${navi.segRemainDisM}m）",
                        color = textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoMiniStat(
    label: String,
    value: String,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 9.5.sp, maxLines = 1)
        Text(value, color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun <T> ModePillRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    accent: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = textPrimary.copy(alpha = 0.8f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, title) ->
                val isSel = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isSel) accent else bgCard)
                        .border(1.dp, if (isSel) accent else border, RoundedCornerShape(50))
                        .bubbleClickable { onSelect(value) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = title,
                        color = if (isSel) Color.White else textPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
