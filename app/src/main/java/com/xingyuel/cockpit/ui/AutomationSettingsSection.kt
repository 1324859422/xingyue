package com.xingyuel.cockpit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
 * 车机智能联动设置页（V14.8.4 全面重排）：
 * - 车机横屏自动双列排布（左列：行车与视觉；右列：座舱与按键），手机竖屏自动单列
 * - 全部改用大白话说明，隐藏底层属性编号，所有功能保持独立开关
 */
@Composable
fun AutomationSettingsSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    isCompact: Boolean = false,
    onManualTest360: () -> Unit = {},
    onManualTestMusic: () -> Unit = {},
    onManualRecoverCluster: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val cfg by AutomationPrefs.config.collectAsState()
    val status by AutomationEngine.status.collectAsState()
    val navi by GeelyNaviBridge.snapshot.collectAsState()
    val oneOsLastEvent by OneOsWheelKeyController.lastEventText.collectAsState()
    val oneOsCaptureMode by OneOsWheelKeyController.captureMode.collectAsState()
    val oneOsRecentKeys by OneOsWheelKeyController.recentCapturedKeys.collectAsState()

    fun updateCfg(transform: (AutomationConfig) -> AutomationConfig) {
        AutomationPrefs.update(ctx, transform)
        AutomationEngine.syncSubServices(ctx)
    }

    val leftColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 1. 自动昼夜切换
            SettingsGroupCard(
                badge = "夜",
                badgeColor = Color(0xFF5E5CE6),
                title = "自动昼夜切换",
                subtitle = "根据环境光线或近光灯自动切换白天/黑夜模式",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "开启自动昼夜切换",
                    subtitle = "进出隧道或夜晚开灯时自动切换主题",
                    checked = cfg.dayNightEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(dayNightEnabled = !it.dayNightEnabled) } }

                if (cfg.dayNightEnabled) {
                    ModePillRow(
                        label = "切换策略",
                        options = DayNightTargetMode.values().map { it to it.label },
                        selected = cfg.dayNightMode,
                        accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                    ) { m -> updateCfg { it.copy(dayNightMode = m) } }

                    SettingsSwitchRow(
                        title = "同步车机原厂昼夜",
                        subtitle = "联动切换中控与高德地图日/夜间显示",
                        checked = cfg.dayNightSyncCarDisplay,
                        accent = accent, bgCard = bgCard, border = border,
                        textPrimary = textPrimary, textSecondary = textSecondary
                    ) { updateCfg { it.copy(dayNightSyncCarDisplay = !it.dayNightSyncCarDisplay) } }

                    SettingsSwitchRow(
                        title = "同步 Binz 深浅主题",
                        subtitle = "同时自动切换本应用白天/黑夜皮肤",
                        checked = cfg.dayNightSyncUiTheme,
                        accent = accent, bgCard = bgCard, border = border,
                        textPrimary = textPrimary, textSecondary = textSecondary
                    ) { updateCfg { it.copy(dayNightSyncUiTheme = !it.dayNightSyncUiTheme) } }

                    ModePillRow(
                        label = "防误切延时（避免过桥阴影闪烁）",
                        options = listOf(1 to "1秒", 3 to "3秒", 5 to "5秒", 8 to "8秒"),
                        selected = cfg.dayNightDebounceSec,
                        accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                    ) { sec -> updateCfg { it.copy(dayNightDebounceSec = sec) } }
                }
            }

            // 2. 360 全景智能联动
            SettingsGroupCard(
                badge = "360",
                badgeColor = Color(0xFF06B6D4),
                title = "360 全景智能联动",
                subtitle = "挂挡自动呼出全景、打灯回正自动关闭",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "P 挡挂入 D 挡自动开 360",
                    subtitle = "起步出库自动开启全景影像，观察四周障碍",
                    checked = cfg.pdAuto360Enabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(pdAuto360Enabled = !it.pdAuto360Enabled) } }

                if (cfg.pdAuto360Enabled) {
                    SettingsSwitchRow(
                        title = "允许经由 N 挡触发",
                        subtitle = "P→N→D 快速换挡同样生效",
                        checked = cfg.pdAuto360AllowViaN,
                        accent = accent, bgCard = bgCard, border = border,
                        textPrimary = textPrimary, textSecondary = textSecondary
                    ) { updateCfg { it.copy(pdAuto360AllowViaN = !it.pdAuto360AllowViaN) } }
                }

                ModePillRow(
                    label = "转向灯回正自动关闭 360",
                    options = TurnClose360Mode.values().map { it to it.label },
                    selected = cfg.turnClose360Mode,
                    accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { mode -> updateCfg { it.copy(turnClose360Mode = mode) } }

                SettingsSwitchRow(
                    title = "退出 360 后自动恢复仪表投射",
                    subtitle = "360 关闭后自动补回仪表盘自定义画面",
                    checked = cfg.autoRecoverClusterEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(autoRecoverClusterEnabled = !it.autoRecoverClusterEnabled) } }

                if (cfg.autoRecoverClusterEnabled) {
                    ModePillRow(
                        label = "恢复等待延时",
                        options = listOf(2 to "2秒", 4 to "4秒", 6 to "6秒"),
                        selected = cfg.autoRecoverClusterDelaySec,
                        accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                    ) { sec -> updateCfg { it.copy(autoRecoverClusterDelaySec = sec) } }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPillButton(
                        text = "测试打开 360",
                        accent = Color(0xFF06B6D4),
                        bgCard = bgCard,
                        border = border,
                        modifier = Modifier.weight(1f)
                    ) {
                        val ok = AdvancedVhalBridge.launchAvm360(ctx)
                        if (!ok) onManualTest360()
                    }
                    ActionPillButton(
                        text = "立即恢复仪表投射",
                        accent = accent,
                        bgCard = bgCard,
                        border = border,
                        modifier = Modifier.weight(1f)
                    ) { onManualRecoverCluster() }
                }
            }

            // 3. 2021款仪表防遮挡排版
            SettingsGroupCard(
                badge = "屏",
                badgeColor = Color(0xFF34C759),
                title = "2021款仪表防遮挡排版",
                subtitle = "不改原厂固件，自动避开底部黑边与右侧档位栏",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "开启 2021款防遮挡表盘布局",
                    subtitle = "缩小并上移双圆表盘、右表盘略微左移，完整露出演示区",
                    checked = cfg.clusterAntiOcclusion2021,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(clusterAntiOcclusion2021 = !it.clusterAntiOcclusion2021) } }
            }
        }
    }

    val rightColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 4. 副驾娱乐屏控制
            SettingsGroupCard(
                badge = "副",
                badgeColor = Color(0xFFFF9F0A),
                title = "副驾娱乐屏控制",
                subtitle = "熄火后自动交还原厂控制，不耗电瓶",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                ModePillRow(
                    label = "行车时副驾屏策略",
                    options = PassengerScreenMode.values().map { it to it.label },
                    selected = cfg.passengerScreenMode,
                    accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                ) { m -> updateCfg { it.copy(passengerScreenMode = m) } }
            }

            // 5. 方向盘方控与按键自定义（已合并全部抓码与映射）
            val oneOsCustomBindings by OneOsWheelKeyController.customBindings.collectAsState()
            val oneOsCapturedCodes by OneOsWheelKeyController.recentCapturedCodes.collectAsState()
            LaunchedEffect(ctx) { OneOsWheelKeyController.ensureBindingsLoaded(ctx) }

            SettingsGroupCard(
                badge = "方",
                badgeColor = Color(0xFFFF375F),
                title = "方向盘方控与按键自定义",
                subtitle = "最近按键：$oneOsLastEvent",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "启用方向盘多通道监听（兼容 2021 银河OS）",
                    subtitle = "物理按键直捕 + 媒体会话 + 车控广播，支持第三方切歌与自定义按键",
                    checked = cfg.oneOsWheelEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(oneOsWheelEnabled = !it.oneOsWheelEnabled) } }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (oneOsCaptureMode) Color(0xFFFF375F) else accent.copy(alpha = 0.16f))
                            .border(1.dp, if (oneOsCaptureMode) Color(0xFFFF375F) else accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .bubbleClickable { OneOsWheelKeyController.setCaptureMode(!oneOsCaptureMode) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (oneOsCaptureMode) "● 抓码中（请按方向盘按键）· 点此停止" else "开始实时抓取方向盘按键码",
                            color = if (oneOsCaptureMode) Color.White else accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (oneOsRecentKeys.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable { OneOsWheelKeyController.clearCapturedKeys() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("清空", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (oneOsRecentKeys.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        oneOsRecentKeys.take(5).forEach { line ->
                            Text(line, color = textPrimary, fontSize = 11.sp)
                        }
                    }
                }

                // 一键将抓到的任意按键码添加为自定义按键
                if (oneOsCapturedCodes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("点击已抓按键码立即自定义：", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            oneOsCapturedCodes.forEach { (code, lbl) ->
                                val alreadyBound = oneOsCustomBindings.any { it.keyCode == code }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (alreadyBound) accent.copy(alpha = 0.14f) else bgCard)
                                        .border(1.dp, if (alreadyBound) accent else border, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            if (!alreadyBound) {
                                                OneOsWheelKeyController.addOrUpdateBinding(
                                                    ctx,
                                                    com.xingyuel.cockpit.automation.CustomWheelKeyBinding(
                                                        keyCode = code,
                                                        label = lbl,
                                                        singleAction = ModeKeyAction.OPEN_360
                                                    )
                                                )
                                                CockpitBannerBus.show("已添加自定义按键：$lbl")
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        if (alreadyBound) "✓ $lbl" else "+ 绑定 $lbl",
                                        color = if (alreadyBound) accent else textPrimary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // 已绑定的任意自定义按键列表（单击 / 双击 / 长按）
                if (oneOsCustomBindings.isNotEmpty()) {
                    val actionOpts = ModeKeyAction.values().map { it to it.label }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        oneOsCustomBindings.forEach { binding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(bgCard)
                                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(binding.label, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0x1EEF4444))
                                            .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                            .bubbleClickable { OneOsWheelKeyController.removeBinding(ctx, binding.keyCode) }
                                            .padding(horizontal = 9.dp, vertical = 3.dp)
                                    ) {
                                        Text("删除", color = Color(0xFFEF4444), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                ModePillRow("单击", actionOpts, binding.singleAction, accent, bgPanel, border, textPrimary) { a ->
                                    OneOsWheelKeyController.addOrUpdateBinding(ctx, binding.copy(singleAction = a))
                                }
                                ModePillRow("双击", actionOpts, binding.doubleAction, accent, bgPanel, border, textPrimary) { a ->
                                    OneOsWheelKeyController.addOrUpdateBinding(ctx, binding.copy(doubleAction = a))
                                }
                                ModePillRow("长按", actionOpts, binding.longAction, accent, bgPanel, border, textPrimary) { a ->
                                    OneOsWheelKeyController.addOrUpdateBinding(ctx, binding.copy(longAction = a))
                                }
                            }
                        }
                    }
                }

                if (cfg.oneOsWheelEnabled) {
                    SettingsSwitchRow(
                        title = "自定义 MODE 键（单/双/三/长按）",
                        subtitle = "一键切歌、开 360、切换仪表投射或昼夜模式",
                        checked = cfg.modeKeyCustomEnabled,
                        accent = accent, bgCard = bgCard, border = border,
                        textPrimary = textPrimary, textSecondary = textSecondary
                    ) { updateCfg { it.copy(modeKeyCustomEnabled = !it.modeKeyCustomEnabled) } }

                    if (cfg.modeKeyCustomEnabled) {
                        val actionOpts = ModeKeyAction.values().map { it to it.label }
                        ModePillRow("单击 MODE", actionOpts, cfg.modeSingleAction, accent, bgCard, border, textPrimary) { a ->
                            updateCfg { it.copy(modeSingleAction = a) }
                        }
                        ModePillRow("双击 MODE", actionOpts, cfg.modeDoubleAction, accent, bgCard, border, textPrimary) { a ->
                            updateCfg { it.copy(modeDoubleAction = a) }
                        }
                        ModePillRow("三击 MODE", actionOpts, cfg.modeTripleAction, accent, bgCard, border, textPrimary) { a ->
                            updateCfg { it.copy(modeTripleAction = a) }
                        }
                        ModePillRow("长按 MODE", actionOpts, cfg.modeLongAction, accent, bgCard, border, textPrimary) { a ->
                            updateCfg { it.copy(modeLongAction = a) }
                        }
                    }
                }
            }

            // 6. 上车自启与音乐续播
            SettingsGroupCard(
                badge = "音",
                badgeColor = Color(0xFF30D158),
                title = "上车自启、音乐续播与工具",
                subtitle = "通电点火后自动执行，熄火自动停止",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "点火后自动运行自启队列",
                    subtitle = "按设定顺序拉起常用软件",
                    checked = cfg.autoLaunchOnIgnEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(autoLaunchOnIgnEnabled = !it.autoLaunchOnIgnEnabled) } }

                if (cfg.autoLaunchOnIgnEnabled) {
                    SettingsSwitchRow(
                        title = "自启完成后返回桌面",
                        subtitle = "避免停留在第三方软件界面",
                        checked = cfg.autoLaunchReturnHome,
                        accent = accent, bgCard = bgCard, border = border,
                        textPrimary = textPrimary, textSecondary = textSecondary
                    ) { updateCfg { it.copy(autoLaunchReturnHome = !it.autoLaunchReturnHome) } }
                }

                SettingsSwitchRow(
                    title = "上车自动续播音乐",
                    subtitle = "自动恢复上次播放的音乐软件",
                    checked = cfg.autoPlayMusicEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(autoPlayMusicEnabled = !it.autoPlayMusicEnabled) } }

                if (cfg.autoPlayMusicEnabled) {
                    ModePillRow(
                        label = "优先续播播放器",
                        options = MusicAutoPlayTarget.values().map { it to it.label },
                        selected = cfg.autoPlayMusicTarget,
                        accent = accent, bgCard = bgCard, border = border, textPrimary = textPrimary
                    ) { t -> updateCfg { it.copy(autoPlayMusicTarget = t) } }
                }

                SettingsSwitchRow(
                    title = "上车自动打开蓝牙",
                    subtitle = "便于自动回连手机蓝牙或音频",
                    checked = cfg.autoEnableBluetooth,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(autoEnableBluetooth = !it.autoEnableBluetooth) } }

                SettingsSwitchRow(
                    title = "沉浸式隐藏顶部状态栏",
                    subtitle = "需开启本机无线调试（ADB）生效",
                    checked = cfg.immersiveHideStatusBar,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(immersiveHideStatusBar = !it.immersiveHideStatusBar) } }
            }

            // 7. 原车高德导航与车况补强
            SettingsGroupCard(
                badge = "导",
                badgeColor = Color(0xFF64D2FF),
                title = "高德导航与高阶车况补强",
                subtitle = "读取物理挡位 D1~D8、手刹、机油温度与原车导航信息",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "启用高阶实车传感器读取",
                    subtitle = "补全物理挡位、电子手刹、自动驻车与机油温度",
                    checked = cfg.advancedVhalEnabled,
                    accent = accent, bgCard = bgCard, border = border,
                    textPrimary = textPrimary, textSecondary = textSecondary
                ) { updateCfg { it.copy(advancedVhalEnabled = !it.advancedVhalEnabled) } }

                SettingsSwitchRow(
                    title = "启用原车吉利高德导航联动",
                    subtitle = "同步当前道路、下一路口距离与红绿灯倒计时",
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
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AutoMiniStat("连接", if (navi.bound) "已连接" else "待连接", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                        AutoMiniStat("状态", if (navi.navigating) "导航中" else if (navi.cruising) "巡航中" else "空闲", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                        AutoMiniStat("红绿灯", tlText, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                        AutoMiniStat("限速", if (navi.limitedSpeed > 0) "${navi.limitedSpeed}" else "-", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 顶部精简实时状态横幅（一眼看懂当前车机联动状态）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "实车联动状态",
                    color = textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = status.lastEvent,
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutoMiniStat("电源", status.ignitionLabel, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("挡位", status.gearLabel, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("360全景", status.avmState, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("昼夜", status.dayNightState, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("副驾屏", status.passengerState, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
                AutoMiniStat("手刹", when (status.latestVhal.handbrakeOn) { true -> "已拉起"; false -> "已松开"; null -> "-" }, bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
            }
        }

        if (isCompact) {
            leftColumn(Modifier.fillMaxWidth())
            rightColumn(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                leftColumn(Modifier.weight(1f))
                rightColumn(Modifier.weight(1f))
            }
        }
    }
}

/**
 * 独立的「QNX 只读备份」工具页签（V14.8.4）：
 * 与日常车机开关分离，左侧操作与安全说明，右侧实时扫描日志。
 */
@Composable
fun QnxBackupToolsSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    isCompact: Boolean = false
) {
    val ctx = LocalContext.current
    val qnxState by QnxClusterProbe.state.collectAsState()

    val controlPanel: @Composable (Modifier) -> Unit = { mod ->
        Box(modifier = mod) {
            SettingsGroupCard(
                badge = "备",
                badgeColor = Color(0xFF5E5CE6),
                title = "QNX 仪表纯只读扫描与备份",
                subtitle = "100% 只读操作，绝不挂载可写、绝不修改车机原厂固件",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
            Text(
                text = "当前状态：${qnxState.status}",
                color = if (qnxState.connectedHost.isNotBlank()) Color(0xFF34C759) else textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
            if (qnxState.backupDir.isNotBlank()) {
                Text(
                    text = "导出位置：${qnxState.backupDir}",
                    color = textSecondary,
                    fontSize = 10.sp
                )
            }
            Text(
                text = "使用步骤：先点「1. 只读扫描目录」探测 21 款仪表资源路径；若显示发现 .kzb 文件，再点「2. 一键只读备份」原样拷出到车机 binzxy/抓取数据/qnx_backup/。",
                color = textSecondary,
                fontSize = 10.5.sp,
                lineHeight = 15.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (qnxState.busy) bgCard else accent)
                        .border(1.dp, if (qnxState.busy) border else accent, RoundedCornerShape(10.dp))
                        .bubbleClickable {
                            if (!qnxState.busy) QnxClusterProbe.probeReadOnly(ctx)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (qnxState.busy) "扫描中..." else "1. 只读扫描 QNX 目录",
                        color = if (qnxState.busy) textSecondary else Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgCard)
                        .border(1.2.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                        .bubbleClickable {
                            if (!qnxState.busy) QnxClusterProbe.backupKzbFilesReadOnly(ctx)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (qnxState.busy) "备份中..." else "2. 一键只读备份 .kzb",
                        color = if (qnxState.busy) textSecondary else accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            }
        }
    }

    val logPanel: @Composable (Modifier) -> Unit = { mod ->
        Box(modifier = mod) {
            SettingsGroupCard(
                badge = "志",
                badgeColor = Color(0xFF0A84FF),
                title = "实时扫描与备份日志",
                subtitle = "扫描完成后会自动保存 qnx_scan_report.txt 到导出目录",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 320.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (qnxState.logs.isEmpty()) {
                    Text(
                        text = "尚未开始扫描。点击左侧「1. 只读扫描 QNX 目录」即可开始安全探测。",
                        color = textSecondary,
                        fontSize = 10.5.sp
                    )
                } else {
                    qnxState.logs.forEach { line ->
                        Text(
                            text = line,
                            color = textPrimary.copy(alpha = 0.88f),
                            fontSize = 10.sp
                        )
                    }
                }
            }
            }
        }
    }

    if (isCompact) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            controlPanel(Modifier.fillMaxWidth())
            logPanel(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            controlPanel(Modifier.weight(1f))
            logPanel(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ActionPillButton(
    text: String,
    accent: Color,
    bgCard: Color,
    border: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(9.dp))
            .bubbleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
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
        Text(label, color = textPrimary.copy(alpha = 0.82f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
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
