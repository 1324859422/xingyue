package com.xingyuel.cockpit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import java.io.File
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    onOpenDualAudioTransfer: (() -> Unit)? = null,
    onToast: (String) -> Unit = {}
) {
    val isCompact = LocalCompactLayout.current
    val ttsReady by soundManager.ttsReady.collectAsState()
    val ttsStatus by soundManager.ttsStatusLabel.collectAsState()
    val tapStyle by UiClickSoundEngine.style.collectAsState()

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
                    .clip(RoundedCornerShape(20.dp))
                    .background(bgPanel)
                    .border(1.2.dp, if (masterOn) accent.copy(alpha = 0.55f) else border, RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "车辆状态语音播报中心",
                            color = textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                                .bubbleClickable {
                                    val msg = soundManager.recheckTts(openSettingsIfEmpty = !ttsReady)
                                    onToast(msg)
                                }
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "● $ttsStatus",
                                color = if (ttsReady) Color(0xFF22C55E) else accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 播报总开关（统一跟随当前主题 accent 配色，与下方卡片开关视觉一致）
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (masterOn) accent.copy(alpha = 0.14f) else bgCard)
                            .border(
                                1.2.dp,
                                if (masterOn) accent.copy(alpha = 0.65f) else border,
                                RoundedCornerShape(999.dp)
                            )
                            .bubbleClickable { onToggleMaster() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (masterOn) "播报总开关 · 已开启" else "播报总开关 · 已关闭",
                            color = if (masterOn) accent else textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        HighContrastPillSwitch(checked = masterOn, activeColor = accent, onToggle = onToggleMaster)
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
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(12.dp))
                            .bubbleClickable {
                                FloatingCapsuleBus.show(
                                    FloatingCapsuleMenu.DoorDelayMenu(
                                        currentSec = doorAlertSec,
                                        onSelectSec = { sec -> onDoorAlertSecChange(sec) }
                                    )
                                )
                            }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "门未关 ${doorAlertSec}秒 ▾",
                            color = textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (lanRunning) accent.copy(alpha = 0.18f) else bgCard)
                            .border(1.dp, if (lanRunning) accent else border, RoundedCornerShape(12.dp))
                            .bubbleClickable {
                                if (onOpenDualAudioTransfer != null) onOpenDualAudioTransfer() else onToggleLanServer()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (lanRunning) "无线传音中 · $lanUrl" else "双机传音频",
                            color = if (lanRunning) accent else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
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
                                    width = 1.dp,
                                    color = if (active) accent.copy(alpha = 0.38f) else border.copy(alpha = 0.6f),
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
                                            .background(if (active) accent else textSecondary.copy(alpha = 0.45f))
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
                                    activeColor = accent,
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

                            val isDueEv = ev == SoundEvent.INSURANCE_DUE || ev == SoundEvent.INSPECTION_DUE
                            if (isDueEv) {
                                val evDays = if (ev == SoundEvent.INSURANCE_DUE) insuranceDaysLeft else inspectionDaysLeft
                                val evLeads = remember(ev, _v) { soundManager.getDueLeadDays(ev) }
                                val evCap = remember(ev, _v) { soundManager.getDueMaxPerDay(ev) }
                                val evPlayed = remember(ev, _v) { soundManager.getDuePlayedCountToday(ev) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bgCard.copy(alpha = 0.85f))
                                        .border(1.dp, border.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 9.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "提前 ${evLeads.joinToString("/")} 天 · 当天必报",
                                        color = textPrimary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(evDays?.let { if (it <= 0) "已到期" else "剩${it}天" } ?: "未设日期")
                                            append(" · $evPlayed/${evCap}次")
                                        },
                                        color = if (evDays != null && evDays <= 30) Color(0xFFDC2626) else accent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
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
                                    Text("▶ 试听", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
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
                                    Text(if (isDueEv) "设置天数/语音" else "自定义", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
    activeColor: Color = Color(0xFF2563EB),
    onToggle: () -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color(0x4794A3B8),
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
                color = if (checked) activeColor else Color(0x4464748B),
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
    val isDueEvent = event == SoundEvent.INSURANCE_DUE || event == SoundEvent.INSPECTION_DUE
    val initLeads = remember(event) { soundManager.getDueLeadDays(event) }
    var lead0 by remember(event) { mutableIntStateOf(initLeads[0]) }
    var lead1 by remember(event) { mutableIntStateOf(initLeads[1]) }
    var lead2 by remember(event) { mutableIntStateOf(initLeads[2]) }
    var maxCap by remember(event) { mutableIntStateOf(soundManager.getDueMaxPerDay(event)) }
    val context = LocalContext.current
    val hasRaw = soundManager.hasBuiltinRaw(event)
    var audioRefreshTick by remember(event) { mutableIntStateOf(0) }
    var audioFeedback by remember(event) { mutableStateOf("") }
    val customFile = remember(event, audioRefreshTick) { soundManager.findCustomFile(event) }

    fun clearOtherExts(dir: File, base: String, keepExt: String) {
        listOf("mp3", "wav", "m4a", "ogg", "aac", "flac").forEach { e ->
            if (!e.equals(keepExt, ignoreCase = true)) {
                runCatching { File(dir, "$base.$e").delete() }
            }
        }
    }

    fun bindExistingAudioFile(src: File) {
        runCatching {
            val ext = src.extension.lowercase().takeIf { it in setOf("mp3", "wav", "m4a", "ogg", "aac", "flac") } ?: "mp3"
            val dir = com.xingyuel.cockpit.storage.BinzStorage.soundDir(context)
            if (!dir.exists()) dir.mkdirs()
            clearOtherExts(dir, event.fileBase, ext)
            val dst = File(dir, "${event.fileBase}.$ext")
            if (src.absolutePath != dst.absolutePath) {
                src.copyTo(dst, overwrite = true)
            }
            soundManager.refreshFileCache()
            soundManager.setSourceMode(event, SoundSourceMode.CUSTOM_FILE)
            mode = SoundSourceMode.CUSTOM_FILE
            audioRefreshTick++
            audioFeedback = "已绑定：${src.name}"
        }.onFailure {
            audioFeedback = "绑定失败：${it.message ?: "无法读取文件"}"
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            var displayName = "audio.mp3"
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
            }
            val rawExt = displayName.substringAfterLast('.', "").lowercase()
            val ext = if (rawExt in setOf("mp3", "wav", "m4a", "ogg", "aac", "flac")) rawExt else "mp3"
            val dir = com.xingyuel.cockpit.storage.BinzStorage.soundDir(context)
            if (!dir.exists()) dir.mkdirs()
            clearOtherExts(dir, event.fileBase, ext)
            val dst = File(dir, "${event.fileBase}.$ext")
            context.contentResolver.openInputStream(uri)?.use { ins ->
                dst.outputStream().use { fos -> ins.copyTo(fos) }
            } ?: error("无法读取音频流")
            soundManager.refreshFileCache()
            soundManager.setSourceMode(event, SoundSourceMode.CUSTOM_FILE)
            mode = SoundSourceMode.CUSTOM_FILE
            audioRefreshTick++
            audioFeedback = "已导入并绑定：$displayName"
        }.onFailure {
            audioFeedback = "导入音频失败：${it.message ?: "请重试"}"
        }
    }

    val libraryAudios by produceState<List<java.io.File>>(initialValue = emptyList(), key1 = audioRefreshTick) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val exts = setOf("mp3", "wav", "m4a", "ogg", "aac", "flac")
            val dirs = listOf(
                com.xingyuel.cockpit.storage.BinzStorage.soundDir(context),
                com.xingyuel.cockpit.storage.BinzStorage.transferDir(context)
            )
            dirs.flatMap { d -> d.listFiles()?.toList().orEmpty() }
                .filter { it.isFile && it.extension.lowercase() in exts }
                .distinctBy { it.absolutePath }
                .sortedByDescending { it.lastModified() }
                .take(12)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .noRippleClickable { onDismiss() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            val modalH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 44).coerceIn(300, 520).dp
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 640.dp)
                    .height(modalH)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(bgPanel, bgCard)))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .noRippleClickable {}
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "自定义播报 · ${event.label}",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "自由切换内置语音、车机文字播报(TTS)或上传的 MP3 音频",
                            color = textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("取消", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                                    .height(36.dp)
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

                    if (mode == SoundSourceMode.CUSTOM_FILE) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (customFile != null) "当前音频：${customFile.name}" else "暂未绑定 MP3 / WAV 音频",
                                        color = if (customFile != null) textPrimary else textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = audioFeedback.ifBlank { "支持 MP3 / WAV / M4A / OGG，选择后自动绑定到「${event.label}」" },
                                        color = if (audioFeedback.startsWith("已")) accent else textSecondary,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(accent)
                                        .bubbleClickable { audioPicker.launch(arrayOf("audio/*")) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("+ 选择本地音频", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            if (libraryAudios.isNotEmpty()) {
                                Text("已存音频库（含双机传过来的音频，点选即绑定）：", color = textSecondary, fontSize = 10.5.sp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    libraryAudios.forEach { f ->
                                        val isCur = customFile?.absolutePath == f.absolutePath
                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = 220.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isCur) accent.copy(alpha = 0.18f) else bgPanel)
                                                .border(1.dp, if (isCur) accent else border, RoundedCornerShape(10.dp))
                                                .bubbleClickable { bindExistingAudioFile(f) }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = f.name,
                                                color = if (isCur) accent else textPrimary,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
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
                    }

                    if (isDueEvent) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgCard)
                                .border(1.dp, border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("3 次提前提醒节点（到期当天必报）", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val slots = listOf(
                                    Triple("第1次", lead0) { v: Int -> lead0 = v },
                                    Triple("第2次", lead1) { v: Int -> lead1 = v },
                                    Triple("第3次", lead2) { v: Int -> lead2 = v }
                                )
                                slots.forEach { (lbl, valDays, setter) ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(bgPanel)
                                            .border(1.dp, border, RoundedCornerShape(10.dp))
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(lbl, color = textSecondary, fontSize = 10.sp)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.size(22.dp).clip(CircleShape).background(bgCard).bubbleClickable {
                                                    setter((valDays - 1).coerceAtLeast(1))
                                                },
                                                contentAlignment = Alignment.Center
                                            ) { Text("−", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                            Text("${valDays}天", color = accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                            Box(
                                                modifier = Modifier.size(22.dp).clip(CircleShape).background(bgCard).bubbleClickable {
                                                    setter((valDays + 1).coerceAtMost(90))
                                                },
                                                contentAlignment = Alignment.Center
                                            ) { Text("+", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("单日最多", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                (1..5).forEach { cap ->
                                    val sel = maxCap == cap
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) accent else bgPanel)
                                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(9.dp))
                                            .bubbleClickable { maxCap = cap }
                                            .padding(vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${cap}次", color = if (sel) Color.White else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.2f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(accent)
                            .bubbleClickable {
                                soundManager.setSourceMode(event, mode)
                                soundManager.setCustomText(event, textInput)
                                if (isDueEvent) {
                                    soundManager.setDueLeadDay(event, 0, lead0)
                                    soundManager.setDueLeadDay(event, 1, lead1)
                                    soundManager.setDueLeadDay(event, 2, lead2)
                                    soundManager.setDueMaxPerDay(event, maxCap)
                                }
                                onSaved()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("保存生效", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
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
                        Text("▶ 立即试听", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.9f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(13.dp))
                            .bubbleClickable {
                                textInput = event.defaultText
                                mode = if (hasRaw) SoundSourceMode.BUILTIN else SoundSourceMode.TTS
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("恢复默认", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
