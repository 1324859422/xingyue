package com.xingyuel.cockpit.ui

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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * V15.7.0 全新旗舰「车辆状态语音播报中心」（重构旧版 V12.1 音效提示页面）：
 * 1. 顶部高级总控条：总开关 + 车机 TTS 语音引擎状态 + 5 路音频通道切换 + 一键试听当前通道音量
 * 2. 6 大分类胶囊（换挡启动 / 车门开启 / 车门关闭 / 未关提醒 / 转向灯与双闪 / 胎压安全）
 * 3. 宽屏 3 列旗舰卡片：展示当前播报文字预览、音源标签（内置 / 文字 / 音频），独立大触控「试听」「自定义」「开关」
 * 4. 纯应用内高级毛玻璃自定义编辑浮窗（支持切换内置/文字/音频、编辑自定义播报台词、一键试听、恢复默认）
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
    accent: Color
) {
    val isCompact = LocalCompactLayout.current
    val ttsReady by soundManager.ttsReady.collectAsState()
    val ttsStatus by soundManager.ttsStatusLabel.collectAsState()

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
            // ── 1. 顶部旗舰总控与 5 路音频通道卡片 ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(bgPanel)
                    .border(1.dp, border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    if (ttsReady) Color(0xFF34C759).copy(alpha = 0.16f)
                                    else accent.copy(alpha = 0.14f)
                                )
                                .border(
                                    1.dp,
                                    if (ttsReady) Color(0xFF34C759).copy(alpha = 0.55f) else accent.copy(alpha = 0.45f),
                                    RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "● $ttsStatus",
                                color = if (ttsReady) Color(0xFF34C759) else accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (masterOn) accent else bgCard)
                                .border(1.dp, if (masterOn) accent else border, RoundedCornerShape(999.dp))
                                .bubbleClickable { onToggleMaster() }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (masterOn) "播报总开关 · 已开启" else "播报总开关 · 已关闭",
                                color = if (masterOn) Color.White else textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // 5 路专业音频通道 + 试听按钮 + 未关提醒秒数 + 局域网传音
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "播报通道：",
                        color = textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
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
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .bubbleClickable { soundManager.testCurrentChannelVolume() }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "▶ 试听当前通道音量",
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // 未关提醒延时步进
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("门未关 ${doorAlertSec}秒", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(bgPanel)
                                .bubbleClickable { onDoorAlertSecChange((doorAlertSec - 1).coerceAtLeast(5)) },
                            contentAlignment = Alignment.Center
                        ) { Text("−", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(bgPanel)
                                .bubbleClickable { onDoorAlertSecChange((doorAlertSec + 1).coerceAtMost(15)) },
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }

                    // 局域网传音快捷开关
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (lanRunning) Color(0xFF34C759).copy(alpha = 0.16f) else bgCard)
                            .border(
                                1.dp,
                                if (lanRunning) Color(0xFF34C759) else border,
                                RoundedCornerShape(12.dp)
                            )
                            .bubbleClickable { onToggleLanServer() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (lanRunning) "无线传音中 · $lanUrl" else "手机无线传 MP3",
                            color = if (lanRunning) Color(0xFF34C759) else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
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
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(14.dp))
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

            // ── 3. 宽屏三列高质感播报事件大卡片 ──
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
                            !enabled -> "已关"
                            customFile != null && mode == SoundSourceMode.CUSTOM_FILE -> "音频"
                            mode == SoundSourceMode.TTS -> "文字"
                            soundManager.hasBuiltinRaw(ev) -> "内置"
                            else -> "文字"
                        }
                        val badgeColor = when {
                            !enabled -> textSecondary
                            badgeLabel == "文字" -> Color(0xFF38BDF8)
                            badgeLabel == "音频" -> Color(0xFFF59E0B)
                            else -> accent
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) bgPanel else bgPanel.copy(alpha = 0.62f))
                                .border(
                                    1.dp,
                                    if (active) accent.copy(alpha = 0.45f) else border,
                                    RoundedCornerShape(18.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ev.label,
                                    color = if (active) textPrimary else textSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(badgeColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        color = badgeColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = if (customFile != null && mode == SoundSourceMode.CUSTOM_FILE)
                                    "自定义音频：${customFile.name}" else spokenText,
                                color = textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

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
                                    Text("试听", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.16f))
                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                        .bubbleClickable { editingEvent = ev },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("自定义", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .width(50.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (enabled) accent else bgCard)
                                        .border(1.dp, if (enabled) accent else border, RoundedCornerShape(10.dp))
                                        .bubbleClickable {
                                            soundManager.setEventEnabled(ev, !enabled)
                                            onRefreshVersion()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (enabled) "开" else "关",
                                        color = if (enabled) Color.White else textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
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

        // ── 4. 高级毛玻璃自定义播报编辑浮窗（纯 Compose，绝不用系统弹窗）──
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
                .background(
                    Brush.verticalGradient(listOf(bgPanel, bgCard))
                )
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
                        text = "可自由切换内置语音、车机文字播报(TTS)或上传的 MP3 音频",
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

            // 音源模式选择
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

            // 自定义文字输入框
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

            // 底部操作区：左侧确定保存（驾驶员优先），中间试听，右侧恢复默认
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
