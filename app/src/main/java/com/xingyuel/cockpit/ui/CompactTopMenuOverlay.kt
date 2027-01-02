package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * V15.68 竖屏 / 分屏窄窗顶栏「⋯ 更多」快捷浮层：
 * - 有新版本时顶部醒目显示更新入口
 * - 收纳手机⇄车机通道、接口中心、服务状态、ADB、风格、横竖屏、深浅色、试驾模拟
 * - 支持纵向滚动兜底，小屏绝不裁切
 */
@Composable
fun CompactTopMenuOverlay(
    simDriving: Boolean,
    darkMode: Boolean,
    orientLabel: String,
    styleName: String,
    adbConnected: Boolean,
    apiCountText: String,
    linkStatusText: String = "未开启 · 点击连接 Wi-Fi/蓝牙",
    linkConnected: Boolean = false,
    updateVersionLabel: String? = null,
    updateReady: Boolean = false,
    modalBg: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onOpenUpdateDialog: () -> Unit = {},
    onOpenLinkOverlay: () -> Unit = {},
    onOpenApiCenter: () -> Unit,
    onOpenServiceStatus: () -> Unit,
    onConnectAdb: () -> Unit,
    onOpenStylePicker: () -> Unit,
    onCycleOrient: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleSimDriving: () -> Unit,
    onDismiss: () -> Unit
) {
    var entered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    val animScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { entered = true }

    fun requestDismiss(after: (() -> Unit)? = null) {
        if (dismissing) return
        dismissing = true
        entered = false
        animScope.launch {
            delay(180L)
            onDismiss()
            after?.invoke()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.90f,
        animationSpec = if (entered) {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(170)
        },
        label = "topmenu_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (entered) 180 else 160),
        label = "topmenu_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.TopEnd
    ) {
        Column(
            modifier = Modifier
                .padding(top = 56.dp, end = 10.dp, bottom = 14.dp)
                .width(260.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(18.dp))
                .background(modalBg)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .noRippleClickable {}
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("快捷控制与状态", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            if (!updateVersionLabel.isNullOrBlank()) {
                val uCol = if (updateReady) Color(0xFF16A34A) else accent
                SettingsActionRow(
                    title = if (updateReady) "安装新版本 $updateVersionLabel" else "发现新版本 $updateVersionLabel",
                    subtitle = if (updateReady) "安装包已就绪，点击确认安装" else "点击查看更新并下载",
                    actionLabel = if (updateReady) "安装" else "更新",
                    accent = uCol,
                    bgCard = uCol.copy(alpha = 0.12f),
                    border = uCol.copy(alpha = 0.45f),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    onClick = { requestDismiss(onOpenUpdateDialog) }
                )
            }
            SettingsActionRow(
                title = "手机 ⇄ 车机通道",
                subtitle = linkStatusText,
                actionLabel = if (linkConnected) "已连" else "连接",
                accent = if (linkConnected) Color(0xFF28A745) else accent,
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { requestDismiss(onOpenLinkOverlay) }
            )
            SettingsActionRow(
                title = "接口中心",
                subtitle = apiCountText,
                actionLabel = "查看",
                accent = accent,
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { requestDismiss(onOpenApiCenter) }
            )
            SettingsActionRow(
                title = "服务状态与权限",
                subtitle = "ECARX / 无障碍 / 通知",
                actionLabel = "打开",
                accent = accent,
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { requestDismiss(onOpenServiceStatus) }
            )
            SettingsActionRow(
                title = "本机无线 ADB",
                subtitle = if (adbConnected) "已连接" else "未连接",
                actionLabel = if (adbConnected) "重连" else "连接",
                accent = if (adbConnected) Color(0xFF28A745) else Color(0xFFFF9500),
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { requestDismiss(onConnectAdb) }
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(11.dp))
                        .bubbleClickable { requestDismiss(onOpenStylePicker) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("风格：$styleName", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(11.dp))
                        .bubbleClickable { onCycleOrient() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("方向：$orientLabel", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(11.dp))
                        .bubbleClickable { onToggleDarkMode() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (darkMode) "深色" else "浅色", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (simDriving) accent else bgCard)
                        .border(1.dp, if (simDriving) accent else border, RoundedCornerShape(11.dp))
                        .bubbleClickable { onToggleSimDriving() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (simDriving) "停止模拟" else "试驾模拟", color = if (simDriving) Color.White else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            val menuCtx = androidx.compose.ui.platform.LocalContext.current
            val menuAutoCfg by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val syncCarOn = menuAutoCfg.dayNightEnabled
                val followCarOn = menuAutoCfg.followCarDayNight
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (syncCarOn) accent.copy(alpha = 0.16f) else bgCard)
                        .border(1.dp, if (syncCarOn) accent else border, RoundedCornerShape(11.dp))
                        .bubbleClickable {
                            val next = !syncCarOn
                            com.xingyuel.cockpit.automation.AutomationPrefs.update(menuCtx) {
                                it.copy(
                                    dayNightEnabled = next,
                                    followCarDayNight = if (next) false else it.followCarDayNight
                                )
                            }
                            com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(menuCtx)
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (syncCarOn) "软件→车机：开" else "软件→车机：关",
                        color = if (syncCarOn) accent else textPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (followCarOn) accent.copy(alpha = 0.16f) else bgCard)
                        .border(1.dp, if (followCarOn) accent else border, RoundedCornerShape(11.dp))
                        .bubbleClickable {
                            val next = !followCarOn
                            com.xingyuel.cockpit.automation.AutomationPrefs.update(menuCtx) {
                                it.copy(
                                    followCarDayNight = next,
                                    dayNightEnabled = if (next) false else it.dayNightEnabled
                                )
                            }
                            com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(menuCtx)
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (followCarOn) "车机→软件：开" else "车机→软件：关",
                        color = if (followCarOn) accent else textPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
