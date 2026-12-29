package com.xingyuel.cockpit.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.sound.CustomSoundManager
import com.xingyuel.cockpit.sound.SoundAudioChannel
import com.xingyuel.cockpit.sound.SoundEvent
import com.xingyuel.cockpit.sound.SoundSourceMode
import com.xingyuel.cockpit.sound.TapSoundStyle
import com.xingyuel.cockpit.sound.UiClickSoundEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * V15.8.0 高对比度「车辆状态语音播报中心」：
 * 1. 总开关与每张播报卡片全部升级为高对比度滑动胶囊开关（翠绿亮起 vs 暗灰关闭，开启亮边/关闭压暗，主题切换一目了然）
 * 2. 新增「全局按键点击音效」多音色选择条（关闭 / 水滴轻触 / 机械微动 / 科技脉冲 / 柔和咚声，即点即试听）
 * 3. 保留 5 路音频通道 + 6 大分类 + 纯 Compose 毛玻璃自定义播报文案浮窗
 */
@Composable
fun SoundCenterScreen(
    soundManager: CustomSoundManager,
    masterOn: Boolean,
    version: Int,
    onToggleMaster: () -> Unit,
    onRefreshVersion: () -> Unit,
    doorAlertSec: Int,
    onDoorAlertSecChange: (Int) -> Unit,
    lanRunning: Boolean,
    lanUrl: String,
    onToggleLanServer: () -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    insuranceDaysLeft: Int? = null,
    inspectionDaysLeft: Int? = null,
    onToast: (String) -> Unit = {}
) {
    val isCompact = LocalCompactLayout.current
    val ttsReady by soundManager.ttsReady.collectAsState()
    val ttsStatus by soundManager.ttsStatusLabel.collectAsState()
    val tapStyle by UiClickSoundEngine.style.collectAsState()
    var showDoorDelayPicker by remember { mutableStateOf(false) }

    var fileCacheTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        withContext(Dispatchers.IO) {
            soundManager.refreshFileCache()
        }
        fileCacheTick++
    }

    var selectedChannel by remember(version) { mutableStateOf(soundManager.audioChannel) }
    var selectedCategory by remember { mutableStateOf(SoundEvent.CATEGORIES.first()) }
    var editingEvent by remember { mutableStateOf<SoundEvent?>(null) }

    val filteredEvents = remember(selectedCategory) {
        SoundEvent.values().filter { it.category == selectedCategory }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isCompact) 4.dp else 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── 1. 顶部旗舰总控 + 5 路音频通道 + 全局按键点击音效 ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(bgPanel)
                    .border(1.2.dp, if (masterOn) accent.copy(alpha = 0.55f) else border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "车辆状态语音播报中心",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (ttsReady) Color(0xFF22C55E).copy(alpha = 0.18f)
                                    else accent.copy(alpha = 0.16f)
                                )
                                .border(
                                    1.dp,
                                    if (ttsReady) Color(0xFF22C55E).copy(alpha = 0.65f) else accent.copy(alpha = 0.55f),
                                    RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "● $ttsStatus",
                                color = if (ttsReady) Color(0xFF22C55E) else accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // 高对比度总开关（翠绿开启 / 暗灰关闭 + 滑动圆珠）
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (masterOn) Color(0xFF22C55E).copy(alpha = 0.18f) else bgCard)
                            .border(
                                1.2.dp,
                                if (masterOn) Color(0xFF22C55E) else border,
                                RoundedCornerShape(999.dp)
                            )
                            .bubbleClickable { onToggleMaster() }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (masterOn) "播报总开关 · 已开启" else "播报总开关 · 已关闭",
                            color = if (masterOn) Color(0xFF22C55E) else textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        HighContrastPillSwitch(checked = masterOn, onToggle = onToggleMaster)
                    }
                }

                // 5 路专业音频通道 + 试听音量 + 未关秒数 + 局域网传音
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("播报通道", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(14.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SoundAudioChannel.values().forEach { ch ->
                            val sel = selectedChannel == ch
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (sel) accent else Color.Transparent)
                                    .bubbleClickable {
                                        selectedChannel = ch
                                        soundManager.audioChannel = ch
                                        onRefreshVersion()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = ch.label,
                                    color = if (sel) Color.White else textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .border(1.2.dp, accent, RoundedCornerShape(12.dp))
                            .bubbleClickable { soundManager.testCurrentChannelVolume() }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text("▶ 试听通道音量", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (showDoorDelayPicker) accent.copy(alpha = 0.20f) else bgCard)
                            .border(1.dp, if (showDoorDelayPicker) accent else border, RoundedCornerShape(12.dp))
                            .bubbleClickable { showDoorDelayPicker = !showDoorDelayPicker }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "门未关 ${doorAlertSec}秒 ${if (showDoorDelayPicker) "▴" else "▾"}",
                            color = if (showDoorDelayPicker) accent else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (lanRunning) Color(0xFF22C55E).copy(alpha = 0.18f) else bgCard)
                            .border(1.dp, if (lanRunning) Color(0xFF22C55E) else border, RoundedCornerShape(12.dp))
                            .bubbleClickable { onToggleLanServer() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (lanRunning) "无线传音中 · $lanUrl" else "手机无线传 MP3",
                            color = if (lanRunning) Color(0xFF22C55E) else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // 车门未关延迟提醒快捷档位 + 丝滑滑块（点击上方胶囊展开，再也不用一下一下点 +1/-1）
                AnimatedVisibility(
                    visible = showDoorDelayPicker,
                    enter = fadeIn(tween(160)) + expandVertically(animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)),
                    exit = fadeOut(tween(130)) + shrinkVertically(animationSpec = tween(160))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgCard)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("车门未关多久后提醒", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            Text("${doorAlertSec} 秒", color = accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(3, 5, 8, 10, 15, 30, 60).forEach { sec ->
                                val active = doorAlertSec == sec
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) accent else bgPanel)
                                        .border(1.dp, if (active) accent else border, RoundedCornerShape(9.dp))
                                        .bubbleClickable {
                                            onDoorAlertSecChange(sec)
                                            CockpitBannerBus.show("车门未关提醒已设为 ${sec} 秒")
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${sec}s",
                                        color = if (active) Color.White else textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Slider(
                            value = doorAlertSec.toFloat(),
                            onValueChange = { onDoorAlertSecChange(it.toInt().coerceIn(3, 60)) },
                            valueRange = 3f..60f,
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = border
                            )
                        )
                    }
                }

                // 全局按键点击音效选择条（即点即试听）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("按键点击音效", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(14.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TapSoundStyle.values().forEach { st ->
                            val sel = tapStyle == st
                            val pillColor = if (st == TapSoundStyle.OFF) Color(0xFF64748B) else accent
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (sel) pillColor else Color.Transparent)
                                    .bubbleClickable { UiClickSoundEngine.setStyle(st, preview = true) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = st.label,
                                    color = if (sel) Color.White else textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // ── 2. 六大播报分类胶囊切换条 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SoundEvent.CATEGORIES.forEach { cat ->
                    val active = selectedCategory == cat
                    val count = SoundEvent.values().count { it.category == cat && soundManager.isEventEnabled(it) }
                    val total = SoundEvent.values().count { it.category == cat }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) accent else bgPanel)
                            .border(1.2.dp, if (active) accent else border, RoundedCornerShape(14.dp))
                            .bubbleClickable { selectedCategory = cat }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "$cat  $count/$total",
                            color = if (active) Color.White else textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // ── 2.5 年检 & 保险到期提醒规则配置卡（选中「到期提醒」分类时显示） ──
            if (selectedCategory == "到期提醒") {
                val leadDays = remember(version) { soundManager.getDueLeadDays() }
                val maxPerDay = remember(version) { soundManager.dueMaxPerDay }
                val insCntToday = remember(version) { soundManager.getDuePlayedCountToday(SoundEvent.INSURANCE_DUE) }
                val inspCntToday = remember(version) { soundManager.getDuePlayedCountToday(SoundEvent.INSPECTION_DUE) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(bgPanel)
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("年检 & 保险到期语音规则（自动读取「爱车档案」日期）", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            val statusSummary = buildString {
                                append("保险：")
                                append(insuranceDaysLeft?.let { if (it <= 0) "已到期" else "剩 ${it} 天" } ?: "未设置")
                                append("（今日已报 ${insCntToday}/${maxPerDay} 次）  ·  年检：")
                                append(inspectionDaysLeft?.let { if (it <= 0) "已到期" else "剩 ${it} 天" } ?: "未设置")
                                append("（今日已报 ${inspCntToday}/${maxPerDay} 次）")
                            }
                            Text(statusSummary, color = textSecondary, fontSize = 11.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent)
                                .bubbleClickable {
                                    val spoken = soundManager.checkAndAnnounceDueReminders(
                                        insuranceDaysLeft = insuranceDaysLeft,
                                        inspectionDaysLeft = inspectionDaysLeft,
                                        forceTest = true
                                    )
                                    if (spoken.isEmpty()) {
                                        onToast("请先在「爱车档案」中设置保险或年检日期")
                                    } else {
                                        onToast(spoken.joinToString("；"))
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text("立即试播提醒", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // 3 个提前提醒天数节点 + 到期当天必报
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("提前提醒节点", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        leadDays.forEachIndexed { idx, d ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgCard)
                                    .border(1.dp, border, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("第${idx + 1}次", color = textSecondary, fontSize = 10.5.sp)
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(bgPanel)
                                        .bubbleClickable {
                                            soundManager.setDueLeadDay(idx, (d - 1).coerceAtLeast(1))
                                            onRefreshVersion()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("−", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("提前 ${d} 天", color = accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(bgPanel)
                                        .bubbleClickable {
                                            soundManager.setDueLeadDay(idx, (d + 1).coerceAtMost(60))
                                            onRefreshVersion()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("+", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF059669).copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("+ 到期当天必报", color = Color(0xFF059669), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // 每日最多播报次数防刷屏设置
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("单日最多播报", color = textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            (1..5).forEach { cap ->
                                val sel = maxPerDay == cap
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (sel) accent else Color.Transparent)
                                        .bubbleClickable {
                                            soundManager.dueMaxPerDay = cap
                                            onRefreshVersion()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "每天最多 ${cap} 次",
                                        color = if (sel) Color.White else textSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 3. 宽屏三列高对比度播报事件卡片 ──
            val cols = if (isCompact) 1 else 3
            val _v = version + fileCacheTick
            filteredEvents.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { ev ->
                        val enabled = remember(ev, _v) { soundManager.isEventEnabled(ev) }
                        val mode = remember(ev, _v) { soundManager.getSourceMode(ev) }
                        val spokenText = remember(ev, _v) { soundManager.getCustomText(ev) }
                        val customFile = remember(ev, _v) { soundManager.findCustomFile(ev) }
                        val active = enabled && masterOn

                        val badgeLabel = when {
                            !enabled -> "已关闭"
                            customFile != null && mode == SoundSourceMode.CUSTOM_FILE -> "自定义音频"
                            mode == SoundSourceMode.TTS -> "文字播报"
                            soundManager.hasBuiltinRaw(ev) -> "内置语音"
                            else -> "文字播报"
                        }
                        val badgeColor = when {
                            !enabled -> Color(0xFF94A3B8)
                            badgeLabel == "文字播报" -> Color(0xFF38BDF8)
                            badgeLabel == "自定义音频" -> Color(0xFFF59E0B)
                            else -> Color(0xFF22C55E)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) bgPanel else bgCard.copy(alpha = 0.45f))
                                .border(
                                    width = if (active) 1.4.dp else 1.dp,
                                    color = if (active) Color(0xFF22C55E).copy(alpha = 0.65f) else border.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (active) Color(0xFF22C55E) else Color(0xFF64748B))
                                    )
                                    Text(
                                        text = ev.label,
                                        color = if (active) textPrimary else textSecondary.copy(alpha = 0.65f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HighContrastPillSwitch(
                                    checked = enabled,
                                    onToggle = {
                                        soundManager.setEventEnabled(ev, !enabled)
                                        onRefreshVersion()
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(badgeColor.copy(alpha = 0.18f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        color = badgeColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (customFile != null && mode == SoundSourceMode.CUSTOM_FILE)
                                        customFile.name else spokenText,
                                    color = if (active) textSecondary else textSecondary.copy(alpha = 0.55f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(10.dp))
                                        .bubbleClickable { soundManager.play(ev, forcePreview = true) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("▶ 试听", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.16f))
                                        .border(1.dp, accent.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                                        .bubbleClickable { editingEvent = ev },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("自定义", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        val targetEv = editingEvent
        if (targetEv != null) {
            SoundEventEditorOverlay(
                event = targetEv,
                soundManager = soundManager,
                bgPanel = bgPanel,
                bgCard = bgCard,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onSaved = {
                    onRefreshVersion()
                    editingEvent = null
                },
                onDismiss = { editingEvent = null }
            )
        }
    }
}

@Composable
private fun HighContrastPillSwitch(
    checked: Boolean,
    onToggle: () -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF30D158) else Color(0x4794A3B8),
        animationSpec = tween(180),
        label = "pill_sw_color"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 23.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "pill_sw_offset"
    )
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(
                width = 0.8.dp,
                color = if (checked) Color(0xFF28C840) else Color(0x4464748B),
                shape = RoundedCornerShape(999.dp)
            )
            .bubbleClickable { onToggle() },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(elevation = 3.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun SoundEventEditorOverlay(
    event: SoundEvent,
    soundManager: CustomSoundManager,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember(event) { mutableStateOf(soundManager.getSourceMode(event)) }
    var textInput by remember(event) { mutableStateOf(soundManager.getCustomText(event)) }
    val hasRaw = soundManager.hasBuiltinRaw(event)
    val customFile = soundManager.findCustomFile(event)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .widthIn(min = 340.dp, max = 660.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(bgPanel, bgCard)))
                .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(26.dp))
                .noRippleClickable {}
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "自定义播报 · ${event.label}",
                        color = textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "自由切换内置语音、车机文字播报(TTS)或上传的 MP3 音频",
                        color = textSecondary,
                        fontSize = 11.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable { onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("取消", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = buildList {
                    if (hasRaw) add(SoundSourceMode.BUILTIN to "内置高清语音")
                    add(SoundSourceMode.TTS to "车机文字播报 (TTS)")
                    add(SoundSourceMode.CUSTOM_FILE to if (customFile != null) "音频: ${customFile.name}" else "自定义 MP3 音频")
                }
                modes.forEach { (m, title) ->
                    val sel = mode == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) accent else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(12.dp))
                            .bubbleClickable { mode = m },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (sel) Color.White else textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                label = { Text("自定义播报文案（车机文字播报时朗读）", fontSize = 12.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = textPrimary,
                    unfocusedTextColor = textPrimary,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = border,
                    focusedLabelColor = accent,
                    unfocusedLabelColor = textSecondary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.2f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(accent)
                        .bubbleClickable {
                            soundManager.setSourceMode(event, mode)
                            soundManager.setCustomText(event, textInput)
                            onSaved()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存生效", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(13.dp))
                        .bubbleClickable {
                            if (mode == SoundSourceMode.TTS) {
                                soundManager.speakText(textInput)
                            } else {
                                soundManager.setSourceMode(event, mode)
                                soundManager.play(event, forcePreview = true)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("▶ 立即试听", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(0.9f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(13.dp))
                        .bubbleClickable {
                            textInput = event.defaultText
                            mode = if (hasRaw) SoundSourceMode.BUILTIN else SoundSourceMode.TTS
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("恢复默认", color = textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
