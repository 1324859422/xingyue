package com.xingyuel.cockpit.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import com.xingyuel.cockpit.link.CarPhoneLinkManager
import com.xingyuel.cockpit.link.LinkRole
import com.xingyuel.cockpit.link.CabinRemote
import java.util.Locale

@Composable
fun CarPhoneLinkOverlay(
    bgMain: Color,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    green: Color,
    greenSoft: Color,
    orange: Color,
    danger: Color,
    onPickFileToSend: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val st by CarPhoneLinkManager.state.collectAsState()
    val initOctets = remember(st.targetIp, st.localIp) {
        val srcParts = st.targetIp.split(".")
        val locParts = st.localIp.split(".")
        val p0 = srcParts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: locParts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "192"
        val p1 = srcParts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: locParts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "168"
        val p2 = srcParts.getOrNull(2).orEmpty()
        val p3 = srcParts.getOrNull(3).orEmpty()
        listOf(p0, p1, p2, p3)
    }
    var ip1 by remember(st.targetIp, st.localIp) { mutableStateOf(initOctets[0]) }
    var ip2 by remember(st.targetIp, st.localIp) { mutableStateOf(initOctets[1]) }
    var ip3 by remember(st.targetIp, st.localIp) { mutableStateOf(initOctets[2]) }
    var ip4 by remember(st.targetIp, st.localIp) { mutableStateOf(initOctets[3]) }
    // 手动填 IP 已由自动网关直连 + UDP 广播取代
    val _linkCfg = androidx.compose.ui.platform.LocalConfiguration.current
    val isCompact = LocalCompactLayout.current || _linkCfg.screenHeightDp > _linkCfg.screenWidthDp || _linkCfg.screenWidthDp < 560
    val linkUiPrefs = remember(context) { context.getSharedPreferences("binz_link_ui", Context.MODE_PRIVATE) }
    var rolePicked by remember { mutableStateOf(linkUiPrefs.getBoolean("role_picked", false)) }
    var showRolePickerModal by remember { mutableStateOf(false) }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val anyGranted = result.values.any { it }
        if (anyGranted && CarPhoneLinkManager.hasBluetoothConnectPermission(context)) {
            CarPhoneLinkManager.onBluetoothPermissionGranted(context)
            CockpitBannerBus.show("蓝牙与附近设备权限已授予")
        } else {
            CarPhoneLinkManager.refreshDevices(context)
            CockpitBannerBus.show("未授予蓝牙/附近设备权限，请在系统设置中允许", CockpitBannerTone.INFO)
        }
    }

    LaunchedEffect(Unit) {
        // 先让弹窗首帧瞬时渲染出来，再开启实时刷新（每 4 秒自动同步 Wi-Fi/蓝牙状态）
        kotlinx.coroutines.delay(220L)
        if (st.enabled) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { CarPhoneLinkManager.scanWifiPeers(context) }
            }
        }
        while (true) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { CarPhoneLinkManager.refreshDevices(context) }
            }
            kotlinx.coroutines.delay(4000L)
        }
    }

    var linkDismissing by remember { mutableStateOf(false) }
    val safeDismiss: () -> Unit = {
        if (!linkDismissing) {
            linkDismissing = true
            onDismiss()
        }
    }

    val isWideCockpit = _linkCfg.screenWidthDp >= 1200
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    val innerDensity = remember(baseDensity, isWideCockpit) {
        if (isWideCockpit) {
            androidx.compose.ui.unit.Density(
                density = baseDensity.density * 1.28f,
                fontScale = baseDensity.fontScale * 1.05f
            )
        } else baseDensity
    }
    Dialog(
        onDismissRequest = safeDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .noRippleClickable {},
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides innerDensity
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isWideCockpit) 0.92f else 0.94f)
                .widthIn(max = if (isWideCockpit) 1560.dp else 980.dp)
                .fillMaxHeight(if (isWideCockpit) 0.90f else 0.88f)
                .clip(RoundedCornerShape(22.dp))
                .background(bgMain)
                .border(1.2.dp, border, RoundedCornerShape(22.dp))
                .padding(if (isWideCockpit) 18.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val dotColor = when {
                !st.enabled -> textSecondary
                st.isAnyConnected -> green
                else -> orange
            }
            val badgeTxt = when {
                !st.enabled -> "已关闭"
                st.wifiConnecting || st.btConnecting -> "握手中..."
                st.activeChannelLabel != null -> "已连接 · ${st.activeChannelLabel}"
                else -> "待连接"
            }

            if (isCompact) {
                // 竖屏两行顶栏：彻底解决「通道已开启」右侧裁切问题
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                        Text(
                            "手机 ⇄ 车机通道",
                            color = textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(50))
                            .bubbleClickable { safeDismiss() }
                            .padding(horizontal = 13.dp, vertical = 5.dp)
                    ) {
                        Text("关闭", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (st.isAnyConnected) greenSoft else bgCard)
                            .border(1.dp, if (st.isAnyConnected) green.copy(alpha = 0.5f) else border, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (st.wifiConnecting || st.btConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                strokeWidth = 1.6.dp,
                                color = accent
                            )
                        }
                        Text(
                            badgeTxt,
                            color = if (st.isAnyConnected) green else if (st.wifiConnecting || st.btConnecting) accent else if (st.enabled) orange else textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (rolePicked) accentSoft else Color(0xFFDC2626))
                            .border(1.dp, if (rolePicked) accent.copy(alpha = 0.65f) else Color(0xFFDC2626), RoundedCornerShape(50))
                            .bubbleClickable { showRolePickerModal = true }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = when {
                                !rolePicked -> "选择身份 ▾"
                                st.role == LinkRole.CAR_SENDER -> "车机端 ▾"
                                else -> "手机端 ▾"
                            },
                            color = if (rolePicked) accent else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (st.enabled) green else bgCard)
                            .border(1.dp, if (st.enabled) green else border, RoundedCornerShape(50))
                            .bubbleClickable { CarPhoneLinkManager.setEnabled(context, !st.enabled) }
                            .padding(horizontal = 13.dp, vertical = 5.dp)
                    ) {
                        Text(
                            if (st.enabled) "通道已开启" else "打开通道",
                            color = if (st.enabled) Color.White else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                // 横屏单行舒展顶栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                        Text(
                            "手机 ⇄ 车机通道",
                            color = textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (st.isAnyConnected) greenSoft else bgCard)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (st.wifiConnecting || st.btConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(10.dp),
                                    strokeWidth = 1.5.dp,
                                    color = accent
                                )
                            }
                            Text(
                                badgeTxt,
                                color = if (st.isAnyConnected) green else if (st.wifiConnecting || st.btConnecting) accent else if (st.enabled) orange else textSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (rolePicked) accentSoft else Color(0xFFDC2626))
                                .border(1.dp, if (rolePicked) accent.copy(alpha = 0.65f) else Color(0xFFDC2626), RoundedCornerShape(50))
                                .bubbleClickable { showRolePickerModal = true }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = when {
                                    !rolePicked -> "选择身份 ▾"
                                    st.role == LinkRole.CAR_SENDER -> "车机端 ▾"
                                    else -> "手机端 ▾"
                                },
                                color = if (rolePicked) accent else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (st.enabled) green else bgCard)
                                .border(1.dp, if (st.enabled) green else border, RoundedCornerShape(50))
                                .bubbleClickable { CarPhoneLinkManager.setEnabled(context, !st.enabled) }
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Text(
                                if (st.enabled) "通道已开启" else "打开通道",
                                color = if (st.enabled) Color.White else textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable { safeDismiss() }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("关闭", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (st.statusHint.isNotBlank()) {
                Text(
                    st.statusHint,
                    color = if (st.isAnyConnected) green else textSecondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 文件接收/发送成功可点击交互提示卡（显示文件名 + 保存位置 + 一键打开）
            st.lastCompletedFile?.let { done ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(greenSoft)
                        .border(1.dp, green.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "✓ ${done.direction}成功 · ${done.fileName} (${done.sizeText})",
                            color = textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "位置：binzxy / 传输文件 · ${done.channel} · ${done.time}",
                            color = green,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(green)
                                .bubbleClickable { CarPhoneLinkManager.openTransferredFile(context, done.filePath) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("打开文件", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .bubbleClickable { CarPhoneLinkManager.clearLastCompletedFile() }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text("知道了", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!st.enabled) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("通道尚未打开", color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "点击右上角「打开通道」，即可自动扫描同一 Wi-Fi 下的设备，或通过蓝牙直连互传文件与车况。",
                                color = textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                } else {
                    CabinPanel(st.role, st.isAnyConnected, bgPanel, bgCard, textPrimary, textSecondary, accent)
                    val wifiCard: @Composable (Modifier) -> Unit = { cardMod ->
                        Box(modifier = cardMod) {
                            // 2. Wi-Fi 局域网通道卡片（支持自动扫描点选 + 手动兜底）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgPanel)
                            .border(1.dp, if (st.wifiConnected) green.copy(alpha = 0.6f) else border, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (st.wifiConnected) green else if (st.wifiListening) orange else textSecondary))
                                Text("Wi-Fi 局域网", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when {
                                        st.wifiConnected -> "已连接"
                                        st.wifiListening -> "监听中 :${st.httpPort}"
                                        else -> "未就绪"
                                    },
                                    color = if (st.wifiConnected) green else if (st.wifiListening) orange else textSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(accentSoft)
                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                                        .clickable { CarPhoneLinkManager.scanWifiPeers(context) }
                                        .padding(horizontal = 10.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (st.wifiScanning) "扫描中..." else "扫描附近设备",
                                        color = accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                val xylPrefs = remember(context) { context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }
                                var autoNetMode by remember {
                                    mutableStateOf(
                                        xylPrefs.getString("auto_net_mode", null)
                                            ?: if (xylPrefs.getBoolean("auto_wifi_on", false)) "wifi" else "off"
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(50))
                                        .padding(2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf(
                                        "wifi" to "开WiFi",
                                        "hotspot" to "开热点",
                                        "off" to "关闭"
                                    ).forEach { (modeId, lbl) ->
                                        val sel = autoNetMode == modeId
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(if (sel) accent.copy(alpha = 0.22f) else Color.Transparent)
                                                .clickable {
                                                    autoNetMode = modeId
                                                    xylPrefs.edit()
                                                        .putString("auto_net_mode", modeId)
                                                        .putBoolean("auto_wifi_on", modeId == "wifi")
                                                        .apply()
                                                    CarPhoneLinkManager.applyAutoNetMode(context, modeId, showFeedback = true)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                lbl,
                                                color = if (sel) accent else textSecondary,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            "本机地址：${if (st.localIp.isNotBlank()) "http://${st.localIp}:${st.httpPort}" else "未获取到局域网 IP（请连同一 Wi-Fi/热点）"}",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        // 自动发现的局域网设备胶囊列表（免手输 IP，点一下直接连）
                        if (st.discoveredWifiPeers.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("已发现同一 Wi-Fi 设备（点击直连）：", color = textSecondary, fontSize = 10.5.sp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    st.discoveredWifiPeers.forEach { peer ->
                                        val isTarget = st.targetIp == peer.ip
                                        val chipBg = when {
                                            isTarget && st.wifiConnected -> greenSoft
                                            isTarget -> accentSoft
                                            else -> bgCard
                                        }
                                        val chipColor = when {
                                            isTarget && st.wifiConnected -> green
                                            isTarget -> accent
                                            else -> textPrimary
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(chipBg)
                                                .border(1.dp, chipColor.copy(alpha = 0.6f), RoundedCornerShape(50))
                                                .clickable {
                                                    val ps = peer.ip.split(".")
                                                    if (ps.size == 4) {
                                                        ip1 = ps[0]; ip2 = ps[1]; ip3 = ps[2]; ip4 = ps[3]
                                                    }
                                                    CarPhoneLinkManager.selectWifiPeer(context, peer)
                                                }
                                                .padding(horizontal = 11.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isTarget && st.wifiConnected) green else accent)
                                            )
                                            Text(
                                                peer.displayLabel,
                                                color = chipColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                "两端都点开「打开通道」后点「扫描附近设备」即可点选直连（测局域网请暂时关闭手机 VPN）。",
                                color = textSecondary,
                                fontSize = 10.5.sp
                            )
                        }

                        if (st.targetIp.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "当前对端：${st.targetIp}:${st.httpPort}",
                                    color = if (st.wifiConnected) green else textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(50))
                                        .clickable { CarPhoneLinkManager.testWifiConnection() }
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text("重连", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                        }
                    }
                    val btCard: @Composable (Modifier) -> Unit = { cardMod ->
                        Box(modifier = cardMod) {
                            // 3. 蓝牙 SPP 通道卡片（带 Android 12–17 运行时授权按钮）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgPanel)
                            .border(1.dp, if (st.btConnected) green.copy(alpha = 0.6f) else border, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (st.btConnected) green else if (st.btListening) orange else textSecondary))
                                Text("蓝牙通道", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when {
                                        st.btConnected -> "已连 ${st.btSelectedName}"
                                        st.btPermissionMissing -> "待授予蓝牙权限"
                                        !st.btAvailable -> "蓝牙未开"
                                        st.btListening -> "监听待连"
                                        else -> "未连接"
                                    },
                                    color = if (st.btConnected) green else if (st.btAvailable) orange else textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                val btAutoCfg by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
                                val autoBtOn = btAutoCfg.autoEnableBluetooth
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (autoBtOn) accent.copy(alpha = 0.18f) else bgCard)
                                        .border(1.dp, if (autoBtOn) accent else border, RoundedCornerShape(50))
                                        .clickable {
                                            val next = !autoBtOn
                                            com.xingyuel.cockpit.automation.AutomationPrefs.update(context) { it.copy(autoEnableBluetooth = next) }
                                            com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(context)
                                            if (next) CarPhoneLinkManager.enableBluetooth(context) else CockpitBannerBus.show("已关闭蓝牙自启")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (autoBtOn) "自启蓝牙:开" else "自启蓝牙:关",
                                        color = if (autoBtOn) accent else textSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(8.dp))
                                        .clickable { CarPhoneLinkManager.refreshDevices(context) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text("刷新", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (st.btPermissionMissing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(accentSoft)
                                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Android 12+ 需要「附近设备/蓝牙」权限才能读取已配对设备并开启监听",
                                    color = textPrimary,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(accent)
                                        .clickable {
                                            runCatching {
                                                val missing = CarPhoneLinkManager.missingLinkPermissions(context)
                                                if (missing.isNotEmpty()) {
                                                    btPermLauncher.launch(missing)
                                                } else {
                                                    CarPhoneLinkManager.onBluetoothPermissionGranted(context)
                                                }
                                            }.onFailure {
                                                CockpitBannerBus.show("无法拉起权限弹窗，请在系统设置中授予蓝牙权限", CockpitBannerTone.ERROR)
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text("授予蓝牙权限", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else if (st.btPairedDevices.isEmpty()) {
                            Text("未检测到已配对蓝牙设备，请先在系统蓝牙设置完成配对。", color = textSecondary, fontSize = 11.sp)
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                st.btPairedDevices.forEach { dev ->
                                    val sel = st.btSelectedAddress == dev.address
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (sel) accentSoft else bgCard)
                                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(50))
                                            .clickable { CarPhoneLinkManager.selectBtDevice(context, dev) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            dev.name,
                                            color = if (sel) accent else textPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        if (!st.btPermissionMissing) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (st.btConnected) danger.copy(alpha = 0.16f) else accent)
                                        .border(1.dp, if (st.btConnected) danger.copy(alpha = 0.6f) else accent, RoundedCornerShape(999.dp))
                                        .bubbleClickable(enabled = !st.btConnecting) {
                                            runCatching {
                                                val missing = CarPhoneLinkManager.missingLinkPermissions(context)
                                                if (!st.btConnected && !CarPhoneLinkManager.hasBluetoothConnectPermission(context) && missing.isNotEmpty()) {
                                                    btPermLauncher.launch(missing)
                                                    CockpitBannerBus.show("请先授予蓝牙连接权限后再连接", CockpitBannerTone.INFO)
                                                } else if (st.btConnected) {
                                                    CarPhoneLinkManager.disconnectBluetooth()
                                                } else {
                                                    CarPhoneLinkManager.connectBluetooth()
                                                }
                                            }.onFailure { e ->
                                                CockpitBannerBus.show("蓝牙操作异常：${e.message ?: "请检查权限"}", CockpitBannerTone.ERROR)
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (st.btConnecting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 1.6.dp,
                                                color = Color.White
                                            )
                                        }
                                        Text(
                                            when {
                                                st.btConnecting -> "正在握手..."
                                                st.btConnected -> "断开蓝牙"
                                                else -> "连接选中设备"
                                            },
                                            color = if (st.btConnected) danger else Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                    val fileCard: @Composable (Modifier) -> Unit = { cardMod ->
                        Box(modifier = cardMod) {
                            // 4. 文件双向传输区
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("文件双向传输", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (st.isAnyConnected) accent else bgCard)
                                    .border(1.dp, if (st.isAnyConnected) accent else border, RoundedCornerShape(50))
                                    .clickable { onPickFileToSend() }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "选择文件发送",
                                    color = if (st.isAnyConnected) Color.White else textSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            "接收文件统一保存在「binzxy / 传输文件」目录；手机浏览器打开 http://${st.localIp.ifBlank { "本机IP" }}:${st.httpPort} 也可上传下载。",
                            color = textSecondary,
                            fontSize = 10.5.sp
                        )
                        if (st.transferLogs.isNotEmpty()) {
                            st.transferLogs.take(4).forEach { log ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bgCard)
                                        .border(1.dp, if (log.ok && log.filePath.isNotBlank()) border else Color.Transparent, RoundedCornerShape(10.dp))
                                        .clickable(enabled = log.ok && log.filePath.isNotBlank()) {
                                            CarPhoneLinkManager.openTransferredFile(context, log.filePath)
                                        }
                                        .padding(horizontal = 9.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "[${log.direction}·${log.channel}] ${log.fileName} (${log.sizeText})",
                                        color = if (log.ok) textPrimary else danger,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (log.ok && log.filePath.isNotBlank()) {
                                            Text("打开 ↗", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Text(log.time, color = textSecondary, fontSize = 9.5.sp)
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                    val syncCard: @Composable (Modifier) -> Unit = { cardMod ->
                        Box(modifier = cardMod) {
                            // 5. 选择性发送车内信息（车机端）或 实时数据预览（手机端）
                    if (st.role == LinkRole.CAR_SENDER) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgPanel)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("选择要发送的车内信息", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            val sf = st.syncFields
                            val items = listOf(
                                Triple("基础行驶（车速/转速/挡位）", sf.driving) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(driving = !sf.driving)) },
                                Triple("胎压四轮", sf.tpms) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(tpms = !sf.tpms)) },
                                Triple("油量与续航", sf.fuel) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(fuel = !sf.fuel)) },
                                Triple("车内/车外/水温", sf.temp) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(temp = !sf.temp)) },
                                Triple("电瓶电压/踏板", sf.power) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(power = !sf.power)) },
                                Triple("车门/后备箱状态", sf.status) { CarPhoneLinkManager.updateSyncFields(context, sf.copy(status = !sf.status)) }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items.chunked(2).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { (lbl, checked, toggle) ->
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (checked) accentSoft else bgCard)
                                                    .border(1.dp, if (checked) accent else border, RoundedCornerShape(10.dp))
                                                    .clickable { toggle() }
                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(if (checked) accent else border)
                                                )
                                                Text(
                                                    lbl,
                                                    color = if (checked) accent else textSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgPanel)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("手机端实时车况接收", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            val r = st.received
                            if (r == null) {
                                Text("等待车机端发送数据...", color = textSecondary, fontSize = 11.sp)
                            } else {
                                Text(
                                    "来源通道：${r.sourceChannel} · 车速 ${r.speedKmh ?: "--"} km/h · 转速 ${r.rpm ?: "--"} · 挡位 ${r.gear ?: "--"}",
                                    color = textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "续航 ${r.rangeKm ?: "--"} km · 油量 ${r.fuelPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "--"} · 电压 ${r.voltage?.let { String.format(Locale.US, "%.1fV", it) } ?: "--"}",
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    "胎压：FL ${r.tpmsFl ?: "--"} / FR ${r.tpmsFr ?: "--"} / RL ${r.tpmsRl ?: "--"} / RR ${r.tpmsRr ?: "--"}",
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    "温度：车内 ${r.indoorC ?: "--"}° / 车外 ${r.ambientC ?: "--"}° / 水温 ${r.coolantC ?: "--"}°",
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                        }
                    }

                    if (isCompact) {
                        wifiCard(Modifier.fillMaxWidth())
                        btCard(Modifier.fillMaxWidth())
                        fileCard(Modifier.fillMaxWidth())
                        syncCard(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            wifiCard(Modifier.weight(1f).fillMaxHeight())
                            btCard(Modifier.weight(1f).fillMaxHeight())
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            fileCard(Modifier.weight(1f).fillMaxHeight())
                            syncCard(Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }

        // V15.70 身份选择弹窗（点击顶栏「选择身份 / 车机端 / 手机端」弹出，选后永久记住）
        if (showRolePickerModal) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f))
                    .clickable { showRolePickerModal = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(bgMain)
                        .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .noRippleClickable {}
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("请选择当前设备身份", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("选定后将自动记住，随时可在顶栏切换", color = textSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        listOf(
                            LinkRole.CAR_SENDER to "我是车机端",
                            LinkRole.PHONE_RECEIVER to "我是手机端"
                        ).forEach { (role, label) ->
                            val sel = rolePicked && st.role == role
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) accent else bgCard)
                                    .border(1.2.dp, if (sel) accent else border, RoundedCornerShape(12.dp))
                                    .clickable {
                                        CarPhoneLinkManager.setRole(context, role)
                                        rolePicked = true
                                        linkUiPrefs.edit().putBoolean("role_picked", true).apply()
                                        showRolePickerModal = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (sel) Color.White else textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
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

@Composable
private fun CabinPanel(role: LinkRole, connected: Boolean, panel: Color, card: Color, primary: Color, secondary: Color, accent: Color) {
    val key by CabinRemote.code.collectAsState()
    val note by CabinRemote.feedback.collectAsState()
    val status by CabinRemote.status.collectAsState()
    val verified by CabinRemote.verified.collectAsState()
    val busy by CabinRemote.busy.collectAsState()
    LaunchedEffect(role, connected, key, verified) {
        if (role == LinkRole.PHONE_RECEIVER && connected && key.isNotEmpty() && verified) {
            while (true) {
                kotlinx.coroutines.delay(5000)
                CabinRemote.send("status","",silent=true)
            }
        }
    }
    var entered by remember(role) { mutableStateOf("") }
    var page by remember { mutableIntStateOf(0) }
    val car = role == LinkRole.CAR_SENDER
    val context = LocalContext.current
    @Composable fun action(title: String, active: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
        Box(Modifier.clip(RoundedCornerShape(11.dp)).background(if (active) accent.copy(alpha=0.16f) else card)
            .clickable(enabled = enabled, onClick = click).heightIn(min = 40.dp).padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center) {
            Text(title, fontSize = 12.sp, color = if (!enabled) secondary else if (active) accent else primary, fontWeight = FontWeight.Bold)
        }
    }
    @Composable fun choices(label: String, cmd: String, options: List<String>, start: Int = 0) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = secondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
            options.forEachIndexed { i, text ->
                action(text, enabled = connected && !busy) { CabinRemote.send(cmd,(start+i).toString()) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (car) "遥控授权" else "座舱遥控", color = primary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (key.isNotEmpty()) action(if (car) "撤销授权" else "断开遥控") { CabinRemote.clear(); entered = "" }
            action("开启 Wi-Fi") { CarPhoneLinkManager.applyAutoNetMode(context, "wifi", true) }
            action("开启蓝牙") { CarPhoneLinkManager.enableBluetooth(context) }
        }
        if (car) {
            if (key.isEmpty()) action("生成临时配对码", true) { CabinRemote.pair() }
            else Text(key.chunked(4).joinToString("  "), color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("仅向可信手机提供 · 授权一小时 · 关闭通道后失效", color = secondary, fontSize = 11.sp)
        } else if (key.isEmpty()) {
            Text("连接下方 Wi-Fi 或蓝牙后，输入车机的临时配对码", color = secondary, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(entered, { entered = it.uppercase().filter(Char::isLetterOrDigit).take(16) },
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(card).padding(12.dp),
                    singleLine = true, textStyle = TextStyle(color = primary, fontSize = 14.sp), cursorBrush = SolidColor(accent),
                    decorationBox = { inner -> if (entered.isEmpty()) Text("16 位配对码", color = secondary, fontSize = 12.sp); inner() })
                action("配对", true, connected && !busy) { CabinRemote.pair(entered); entered = "" }
            }
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("空调","座椅","音乐").forEachIndexed { i,title -> action(title,i==page) { page=i } }
                action("查状态", enabled=connected && !busy) { CabinRemote.send("status","") }
            }
            if (verified && connected) when (page) {
                0 -> {
                    choices("空调电源","power",listOf("关闭","开启"))
                    choices("A/C","ac",listOf("关闭","开启"))
                    listOf("主驾" to "tempD","副驾" to "tempP").forEach { (label,cmd) ->
                        var temp by remember(cmd) { mutableIntStateOf(46) }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("$label 目标", color = secondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                            action("−") { temp=(temp-1).coerceAtLeast(32) }
                            Text("${temp/2f}°", color = primary, fontSize = 14.sp)
                            action("＋") { temp=(temp+1).coerceAtMost(60) }
                            action("发送", true, connected && !busy) { CabinRemote.send(cmd,temp.toString()) }
                        }
                    }
                    choices("风量","fan",(1..9).map { it.toString() },1)
                }
                1 -> listOf("主驾加热" to "heatD","主驾通风" to "ventD","副驾加热" to "heatP","副驾通风" to "ventP").forEach { (name,cmd) ->
                    choices(name,cmd,listOf("关","1","2","3"))
                }
                else -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("上一首" to "prev","播放 / 暂停" to "toggle","下一首" to "next").forEach { (name,cmd) ->
                        action(name,cmd=="toggle",connected && !busy) { CabinRemote.send(cmd,"") }
                    }
                }
            }
            if (connected && status.isNotEmpty()) Text(status, color = primary, fontSize = 12.sp)
            if (!connected) Text("连接已断开", color = secondary, fontSize = 12.sp)
        }
        if (note.isNotEmpty()) Text(note, color = accent, fontSize = 12.sp)
    }
}
