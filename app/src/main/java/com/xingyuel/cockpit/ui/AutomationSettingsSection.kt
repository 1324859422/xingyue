package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("360 左侧窄条宽度微调", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("${cfg.avmLeftStripWidthDp} dp", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text("适配 2021 款原车 360 左侧露出区域（默认 74dp，可调 56~110dp）", color = textSecondary, fontSize = 10.sp)
                    Slider(
                        value = cfg.avmLeftStripWidthDp.toFloat(),
                        onValueChange = { v -> updateCfg { it.copy(avmLeftStripWidthDp = v.toInt().coerceIn(56, 110)) } },
                        valueRange = 56f..110f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = border
                        )
                    )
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

            // 5. 原车高德导航与车况补强
            SettingsGroupCard(
                badge = "导",
                badgeColor = Color(0xFF64D2FF),
                title = "高德导航与高阶车况补强",
                subtitle = "读取精准挡位、手刹、机油温度与原车导航红绿灯",
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) {
                SettingsSwitchRow(
                    title = "启用高阶实车传感器读取",
                    subtitle = "补全精准挡位、电子手刹、自动驻车与机油温度",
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

@OptIn(ExperimentalLayoutApi::class)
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
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WheelKeySettingsSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    isCompact: Boolean
) {
    val ctx = LocalContext.current
    val cfg by AutomationPrefs.config.collectAsState()
    val oneOsLastEvent by OneOsWheelKeyController.lastEventText.collectAsState()
    val oneOsCustomBindings by OneOsWheelKeyController.customBindings.collectAsState()
    val oneOsCapturedCodes by OneOsWheelKeyController.recentCapturedCodes.collectAsState()
    LaunchedEffect(ctx) { OneOsWheelKeyController.ensureBindingsLoaded(ctx) }

    val prefs = remember { ctx.getSharedPreferences("xingyuel_cockpit", android.content.Context.MODE_PRIVATE) }
    var modeSingleOn by remember { mutableStateOf(prefs.getBoolean("mode_single_on", true)) }
    var modeDoubleOn by remember { mutableStateOf(prefs.getBoolean("mode_double_on", true)) }
    var modeTripleOn by remember { mutableStateOf(prefs.getBoolean("mode_triple_on", true)) }
    var modeLongOn by remember { mutableStateOf(prefs.getBoolean("mode_long_on", true)) }

    var showCaptureModal by remember { mutableStateOf(false) }
    var editingKeyTarget by remember { mutableStateOf<String?>(null) } // "MODE" or keyCode.toString()

    fun updateCfg(transform: (AutomationConfig) -> AutomationConfig) {
        AutomationPrefs.update(ctx, transform)
        AutomationEngine.syncSubServices(ctx)
    }

    // 统一渲染任意按键卡片（MODE 键与自定义抓码按键完全平级）
    @Composable
    fun KeyCardItem(
        title: String,
        codeText: String,
        masterEnabled: Boolean,
        gestures: List<Triple<String, ModeKeyAction, Boolean>>,
        onToggleMaster: () -> Unit,
        onToggleGesture: (Int) -> Unit,
        onOpenEditor: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val visibleGestures = gestures.mapIndexedNotNull { idx, g ->
            if (g.second != ModeKeyAction.NONE) idx to g else null
        }
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (masterEnabled) bgPanel else bgPanel.copy(alpha = 0.65f))
                .border(1.dp, if (masterEnabled) accent.copy(alpha = 0.42f) else border, RoundedCornerShape(16.dp))
                .bubbleClickable { onOpenEditor() }
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title,
                        color = if (masterEnabled) textPrimary else textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "($codeText)",
                        color = textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                // 实体拨动开关 + 状态文字（一眼看出可点击）
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .bubbleClickable { onToggleMaster() }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (masterEnabled) "已启用" else "已停用",
                        color = if (masterEnabled) accent else textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (masterEnabled) accent else border.copy(alpha = 0.85f))
                            .padding(2.dp),
                        contentAlignment = if (masterEnabled) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }

            if (visibleGestures.isEmpty()) {
                Text(
                    "暂无手势动作 · 点击卡片配置单击/双击/三击/长按",
                    color = textSecondary,
                    fontSize = 10.5.sp
                )
            } else {
                // 2×2 均分大胶囊网格，高对比度（启用实底白字，停用浅灰底）
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    visibleGestures.chunked(2).forEach { rowPairs ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowPairs.forEach { (origIdx, g) ->
                                val (gLabel, gAction, gEnabled) = g
                                val active = masterEnabled && gEnabled
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) accent else bgCard)
                                        .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { onToggleGesture(origIdx) }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$gLabel: ${gAction.label}" + if (!gEnabled) " (停)" else "",
                                        color = if (active) Color.White else textSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (rowPairs.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部监听总控栏 + 抓取新按键入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgPanel)
                    .border(1.dp, border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("⌘ 方向盘按键监听", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "开启后按方向盘按键自动生效 · 最近：$oneOsLastEvent",
                        color = textSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (cfg.oneOsWheelEnabled) Color(0x2210B981) else bgCard)
                            .border(1.dp, if (cfg.oneOsWheelEnabled) Color(0xFF10B981) else border, RoundedCornerShape(999.dp))
                            .bubbleClickable { updateCfg { it.copy(oneOsWheelEnabled = !it.oneOsWheelEnabled) } }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            if (cfg.oneOsWheelEnabled) "● 监听中" else "已暂停",
                            color = if (cfg.oneOsWheelEnabled) Color(0xFF10B981) else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .bubbleClickable {
                                if (!cfg.oneOsWheelEnabled) updateCfg { it.copy(oneOsWheelEnabled = true) }
                                showCaptureModal = true
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("＋ 抓取新按键", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            // 已保存按键列表标题
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已保存按键列表（点卡片编辑 · 点小胶囊单控 · 点右侧总开关）",
                    color = textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "共 ${1 + oneOsCustomBindings.size} 个",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            val allCardRenderers: List<@Composable (Modifier) -> Unit> = buildList {
                add { mod ->
                    KeyCardItem(
                        title = "MODE 键",
                        codeText = "200110",
                        masterEnabled = cfg.modeKeyCustomEnabled,
                        gestures = listOf(
                            Triple("单击", cfg.modeSingleAction, modeSingleOn),
                            Triple("双击", cfg.modeDoubleAction, modeDoubleOn),
                            Triple("三击", cfg.modeTripleAction, modeTripleOn),
                            Triple("长按", cfg.modeLongAction, modeLongOn)
                        ),
                        onToggleMaster = {
                            updateCfg { it.copy(modeKeyCustomEnabled = !it.modeKeyCustomEnabled) }
                        },
                        onToggleGesture = { gIdx ->
                            when (gIdx) {
                                0 -> { modeSingleOn = !modeSingleOn; prefs.edit().putBoolean("mode_single_on", modeSingleOn).apply() }
                                1 -> { modeDoubleOn = !modeDoubleOn; prefs.edit().putBoolean("mode_double_on", modeDoubleOn).apply() }
                                2 -> { modeTripleOn = !modeTripleOn; prefs.edit().putBoolean("mode_triple_on", modeTripleOn).apply() }
                                3 -> { modeLongOn = !modeLongOn; prefs.edit().putBoolean("mode_long_on", modeLongOn).apply() }
                            }
                        },
                        onOpenEditor = { editingKeyTarget = "MODE" },
                        modifier = mod
                    )
                }
                oneOsCustomBindings.forEach { binding ->
                    add { mod ->
                        KeyCardItem(
                            title = binding.label,
                            codeText = binding.keyCode.toString(),
                            masterEnabled = binding.enabled,
                            gestures = listOf(
                                Triple("单击", binding.singleAction, binding.singleEnabled),
                                Triple("双击", binding.doubleAction, binding.doubleEnabled),
                                Triple("三击", binding.tripleAction, binding.tripleEnabled),
                                Triple("长按", binding.longAction, binding.longEnabled)
                            ),
                            onToggleMaster = {
                                OneOsWheelKeyController.addOrUpdateBinding(ctx, binding.copy(enabled = !binding.enabled))
                            },
                            onToggleGesture = { gIdx ->
                                val updated = when (gIdx) {
                                    0 -> binding.copy(singleEnabled = !binding.singleEnabled)
                                    1 -> binding.copy(doubleEnabled = !binding.doubleEnabled)
                                    2 -> binding.copy(tripleEnabled = !binding.tripleEnabled)
                                    else -> binding.copy(longEnabled = !binding.longEnabled)
                                }
                                OneOsWheelKeyController.addOrUpdateBinding(ctx, updated)
                            },
                            onOpenEditor = { editingKeyTarget = binding.keyCode.toString() },
                            modifier = mod
                        )
                    }
                }
            }

            if (isCompact) {
                allCardRenderers.forEach { renderItem ->
                    renderItem(Modifier.fillMaxWidth())
                }
            } else {
                allCardRenderers.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair[0](Modifier.weight(1f))
                        if (pair.size > 1) {
                            pair[1](Modifier.weight(1f))
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 弹窗 1：＋ 抓取新按键（全屏顶层 Dialog，禁止点外部误退出）
        if (showCaptureModal) {
            Dialog(
                onDismissRequest = {},
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                )
            ) {
            var baseCount by remember { mutableIntStateOf(oneOsCapturedCodes.size) }
            var capturedPair by remember { mutableStateOf<Pair<Int, String>?>(null) }
            var aliasDraft by remember { mutableStateOf("") }

            DisposableEffect(Unit) {
                OneOsWheelKeyController.clearCapturedKeys()
                baseCount = 0
                OneOsWheelKeyController.setCaptureMode(true)
                onDispose {
                    OneOsWheelKeyController.setCaptureMode(false)
                }
            }

            LaunchedEffect(oneOsCapturedCodes) {
                val latest = oneOsCapturedCodes.firstOrNull()
                if (latest != null && oneOsCapturedCodes.size > baseCount) {
                    capturedPair = latest
                    if (aliasDraft.isBlank()) aliasDraft = latest.second
                }
            }

            val pulseInf = rememberInfiniteTransition(label = "wheel_cap_pulse")
            val pulseScale by pulseInf.animateFloat(
                initialValue = 0.92f,
                targetValue = 1.12f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "pulse_scale"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.68f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 300.dp, max = 420.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(bgPanel)
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .clickable(enabled = false) {}
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("抓取方向盘按键", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .graphicsLayer { scaleX = pulseScale; scaleY = pulseScale }
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(2.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (capturedPair == null) "⌘" else "✓", color = accent, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (capturedPair == null) {
                        Text("请按下方向盘上的任意物理按键…", color = textSecondary, fontSize = 12.sp)
                    } else {
                        val (capCode, capName) = capturedPair!!
                        Text("✓ 已抓到：$capName (code=$capCode)", color = Color(0xFF10B981), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("备注:", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            BasicTextField(
                                value = aliasDraft,
                                onValueChange = { aliasDraft = it },
                                singleLine = true,
                                textStyle = TextStyle(color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                cursorBrush = SolidColor(accent),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    if (capturedPair == null) {
                                        showCaptureModal = false
                                    } else {
                                        capturedPair = null
                                        aliasDraft = ""
                                        OneOsWheelKeyController.clearCapturedKeys()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (capturedPair == null) "取消" else "重抓", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        if (capturedPair != null) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent)
                                    .bubbleClickable {
                                        val (capCode, capName) = capturedPair!!
                                        val finalLabel = aliasDraft.trim().ifBlank { capName }
                                        OneOsWheelKeyController.addOrUpdateBinding(
                                            ctx,
                                            CustomWheelKeyBinding(
                                                keyCode = capCode,
                                                label = finalLabel,
                                                enabled = true,
                                                singleAction = ModeKeyAction.OPEN_360
                                            )
                                        )
                                        showCaptureModal = false
                                        editingKeyTarget = capCode.toString()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("确认添加", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
            }
        }

        // 弹窗 2：所有按键共用的动作设置面板（全屏顶层 Dialog，遮罩完整覆盖顶栏与侧栏）
        val targetId = editingKeyTarget
        if (targetId != null) {
            Dialog(
                onDismissRequest = { editingKeyTarget = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
            val isMode = targetId == "MODE"
            val customBinding = if (!isMode) oneOsCustomBindings.firstOrNull { it.keyCode.toString() == targetId } else null
            if (isMode || customBinding != null) {
                var gestureTab by remember(targetId) { mutableIntStateOf(0) } // 0单击 1双击 2三击 3长按
                var draftSingle by remember(targetId) { mutableStateOf(if (isMode) cfg.modeSingleAction else customBinding!!.singleAction) }
                var draftDouble by remember(targetId) { mutableStateOf(if (isMode) cfg.modeDoubleAction else customBinding!!.doubleAction) }
                var draftTriple by remember(targetId) { mutableStateOf(if (isMode) cfg.modeTripleAction else customBinding!!.tripleAction) }
                var draftLong by remember(targetId) { mutableStateOf(if (isMode) cfg.modeLongAction else customBinding!!.longAction) }

                val curSelectedAction = when (gestureTab) {
                    0 -> draftSingle
                    1 -> draftDouble
                    2 -> draftTriple
                    else -> draftLong
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .noRippleClickable { editingKeyTarget = null },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 320.dp, max = 520.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(bgPanel)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                            .clickable(enabled = false) {}
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isMode) "MODE 键 (200110)" else "${customBinding!!.label} (${customBinding.keyCode})",
                                color = textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(bgCard)
                                    .border(1.dp, border, CircleShape)
                                    .bubbleClickable { editingKeyTarget = null },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("✕", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // 手势 Tab：单击 | 双击 | 三击 | 长按
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("单击", "双击", "三击", "长按").forEachIndexed { idx, lbl ->
                                val active = gestureTab == idx
                                val boundAct = when (idx) {
                                    0 -> draftSingle
                                    1 -> draftDouble
                                    2 -> draftTriple
                                    else -> draftLong
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) accent else bgCard)
                                        .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { gestureTab = idx }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (boundAct != ModeKeyAction.NONE) "$lbl·●" else lbl,
                                        color = if (active) Color.White else textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // 3 列完整动作网格
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            ModeKeyAction.values().toList().chunked(3).forEach { rowActs ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    rowActs.forEach { act ->
                                        val isSel = curSelectedAction == act
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(if (isSel) accent.copy(alpha = 0.20f) else bgCard)
                                                .border(1.dp, if (isSel) accent else border, RoundedCornerShape(11.dp))
                                                .bubbleClickable {
                                                    when (gestureTab) {
                                                        0 -> draftSingle = act
                                                        1 -> draftDouble = act
                                                        2 -> draftTriple = act
                                                        else -> draftLong = act
                                                    }
                                                }
                                                .padding(vertical = 9.dp, horizontal = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                act.label,
                                                color = if (isSel) accent else textPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    repeat(3 - rowActs.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        // 底部操作栏：删除此按键 + 取消 + 保存
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isMode && customBinding != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x1EEF4444))
                                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            OneOsWheelKeyController.removeBinding(ctx, customBinding.keyCode)
                                            editingKeyTarget = null
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("删除此按键", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { editingKeyTarget = null }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text("取消", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent)
                                        .bubbleClickable {
                                            if (isMode) {
                                                updateCfg {
                                                    it.copy(
                                                        modeSingleAction = draftSingle,
                                                        modeDoubleAction = draftDouble,
                                                        modeTripleAction = draftTriple,
                                                        modeLongAction = draftLong
                                                    )
                                                }
                                            } else if (customBinding != null) {
                                                OneOsWheelKeyController.addOrUpdateBinding(
                                                    ctx,
                                                    customBinding.copy(
                                                        singleAction = draftSingle,
                                                        doubleAction = draftDouble,
                                                        tripleAction = draftTriple,
                                                        longAction = draftLong
                                                    )
                                                )
                                            }
                                            editingKeyTarget = null
                                            CockpitBannerBus.show("已保存按键动作配置")
                                        }
                                        .padding(horizontal = 16.dp, vertical = 7.dp)
                                ) {
                                    Text("保存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}


