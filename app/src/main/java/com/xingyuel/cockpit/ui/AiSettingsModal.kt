package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.ai.*
import kotlin.math.roundToInt

/**
 * V15.90 全新 3 页签响应式「AI 助手设置」弹窗：
 * 0 = 对话模型（横屏左右双栏 / 竖屏上下堆叠；左栏「已存配置」支持左滑露修改/删除；右栏 2 列完整模型卡 + 保存即清空密钥框）
 * 1 = 语音与通话（① 云端语音转文字 + ② 豆包实时通话，均含「去申请」引导与保存清空）
 * 2 = 用量与保活（Token 统计 + 后台常驻保活状态 + 播报/控车偏好）
 */
@Composable
fun AiSettingsModal(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    config: AiConfig,
    onConfigChange: (AiConfig) -> Unit,
    savedProfiles: List<AiSavedProfile>,
    activeProfileId: String,
    onApplyProfile: (AiSavedProfile) -> Unit,
    onSaveProfile: (name: String, cfg: AiConfig) -> Unit,
    onDeleteProfile: (id: String) -> Unit,
    asrConfig: CloudAsrConfig,
    onAsrConfigChange: (CloudAsrConfig) -> Unit,
    rtConfig: DoubaoRealtimeConfig,
    onRtConfigChange: (DoubaoRealtimeConfig) -> Unit,
    usageStats: AiUsageStats,
    onResetUsage: () -> Unit,
    chatCount: Int,
    micGranted: Boolean,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    onOpenSignupGuide: (AiSignupTarget) -> Unit,
    onClose: () -> Unit
) {
    val cfgScreen = LocalConfiguration.current
    val isPortrait = cfgScreen.screenHeightDp > cfgScreen.screenWidthDp
    val tabIndex = selectedTab.coerceIn(0, 2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isPortrait) 0.96f else 0.92f)
                .widthIn(max = 920.dp)
                .heightIn(max = (cfgScreen.screenHeightDp * 0.88f).dp)
                .clip(RoundedCornerShape(22.dp))
                .background(bgPanel)
                .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 顶部标题栏 + 3 个精简页签
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "AI 助手设置",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf("对话模型", "语音与通话", "用量与保活").forEachIndexed { idx, label ->
                            val active = tabIndex == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) accent else Color.Transparent)
                                    .clickable { onSelectTab(idx) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    label,
                                    color = if (active) Color(0xFF031526) else textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 13.dp, vertical = 5.dp)
                ) {
                    Text("完成", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }

            // 内容区
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                when (tabIndex) {
                    0 -> ModelSettingsTabContent(
                        isPortrait = isPortrait,
                        config = config,
                        onConfigChange = onConfigChange,
                        savedProfiles = savedProfiles,
                        activeProfileId = activeProfileId,
                        onApplyProfile = onApplyProfile,
                        onSaveProfile = onSaveProfile,
                        onDeleteProfile = onDeleteProfile,
                        bgCard = bgCard,
                        bgPanel = bgPanel,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        accentSoft = accentSoft,
                        onOpenSignupGuide = onOpenSignupGuide
                    )
                    1 -> VoiceAndCallTabContent(
                        config = config,
                        onConfigChange = onConfigChange,
                        asrConfig = asrConfig,
                        onAsrConfigChange = onAsrConfigChange,
                        rtConfig = rtConfig,
                        onRtConfigChange = onRtConfigChange,
                        bgCard = bgCard,
                        bgPanel = bgPanel,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        accentSoft = accentSoft,
                        onOpenSignupGuide = onOpenSignupGuide
                    )
                    else -> UsageAndKeepAliveTabContent(
                        config = config,
                        onConfigChange = onConfigChange,
                        usageStats = usageStats,
                        onResetUsage = onResetUsage,
                        chatCount = chatCount,
                        micGranted = micGranted,
                        bgCard = bgCard,
                        bgPanel = bgPanel,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelSettingsTabContent(
    isPortrait: Boolean,
    config: AiConfig,
    onConfigChange: (AiConfig) -> Unit,
    savedProfiles: List<AiSavedProfile>,
    activeProfileId: String,
    onApplyProfile: (AiSavedProfile) -> Unit,
    onSaveProfile: (name: String, cfg: AiConfig) -> Unit,
    onDeleteProfile: (id: String) -> Unit,
    bgCard: Color,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    onOpenSignupGuide: (AiSignupTarget) -> Unit
) {
    var keyDraft by remember(config.providerId) { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var showAdvUrl by remember(config.providerId) { mutableStateOf(config.provider == AiProvider.CUSTOM) }
    var savedToast by remember { mutableStateOf(false) }

    val leftProfilesCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("已存配置（点选切换）", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("左滑修改/删除", color = accent.copy(alpha = 0.85f), fontSize = 9.5.sp)
            }
            if (savedProfiles.isEmpty()) {
                Text(
                    "还没有保存配置，在右侧选服务商并填入 Key 后点「保存并启用」即可出现在这里。",
                    color = textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            } else {
                savedProfiles.forEach { prof ->
                    SwipeableProfileItem(
                        profile = prof,
                        isActive = prof.id == activeProfileId,
                        bgPanel = bgPanel,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        onSelect = { onApplyProfile(prof) },
                        onEdit = {
                            onApplyProfile(prof)
                            nameDraft = prof.name
                            keyDraft = ""
                            savedToast = false
                        },
                        onDelete = { onDeleteProfile(prof.id) }
                    )
                }
            }
        }
    }

    val rightEditorCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (savedToast) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x2222C55E))
                        .border(1.dp, Color(0x6622C55E), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("✓ 已保存并归入左侧列表，密钥输入框已清空", color = Color(0xFF86EFAC), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("×", color = Color(0xFF86EFAC), fontSize = 13.sp, modifier = Modifier.clickable { savedToast = false })
                }
            }

            // ① 选择服务商
            Text("① 选择服务商", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProvider.values().forEach { p ->
                    val active = config.provider == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accent else bgPanel)
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(10.dp))
                            .clickable {
                                savedToast = false
                                keyDraft = ""
                                showAdvUrl = (p == AiProvider.CUSTOM)
                                onConfigChange(
                                    config.copy(
                                        providerId = p.id,
                                        endpointUrl = p.defaultEndpoint,
                                        model = p.defaultModel
                                    )
                                )
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            p.label,
                            color = if (active) Color(0xFF031526) else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // ② 填写 API Key（保存后自动清空）+ 一键去申请
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (config.apiKey.isNotBlank()) "② API Key（已保存，如需更换请重新粘贴）" else "② 填写 API Key",
                    color = if (config.apiKey.isNotBlank()) Color(0xFF86EFAC) else textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "高级：改接口 ▾",
                    color = accent,
                    fontSize = 10.sp,
                    modifier = Modifier.clickable { showAdvUrl = !showAdvUrl }
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactInputBox(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    placeholder = if (config.apiKey.isNotBlank()) "留空保持已存密钥，或粘贴新密钥覆盖" else config.provider.keyHint,
                    isPassword = true,
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .clickable {
                            onOpenSignupGuide(
                                when (config.provider) {
                                    AiProvider.DOUBAO -> AiSignupTarget.DOUBAO
                                    AiProvider.DEEPSEEK -> AiSignupTarget.DEEPSEEK
                                    AiProvider.QWEN -> AiSignupTarget.QWEN
                                    AiProvider.CUSTOM -> AiSignupTarget.CUSTOM
                                }
                            )
                        }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("去申请", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }

            if (showAdvUrl) {
                CompactInputBox(
                    value = config.endpointUrl,
                    onValueChange = { onConfigChange(config.copy(endpointUrl = it)) },
                    placeholder = "接口地址 Base URL（.../v1/chat/completions）",
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // ③ 两列完整热门模型网格（不再横向裁切）
            Text("③ 选择热门预置模型", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            val presets = AiModelPresets.builtInFor(config.provider)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.chunked(2).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { preset ->
                            val selected = config.model.trim() == preset.modelId
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accentSoft else bgPanel)
                                    .border(1.dp, if (selected) accent else border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        val autoEp = if (config.provider == AiProvider.CUSTOM) {
                                            AiModelPresets.recommendedEndpointForCustomModel(preset.modelId)
                                        } else null
                                        onConfigChange(
                                            config.copy(
                                                model = preset.modelId,
                                                endpointUrl = autoEp ?: config.endpointUrl
                                            )
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    preset.label,
                                    color = if (selected) accent else textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    preset.modelId,
                                    color = textSecondary,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 底部保存并启用（保存后立刻清空密钥输入框）
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactInputBox(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "给配置起名（如：豆包主力）",
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF16A34A))
                        .clickable {
                            val finalKey = keyDraft.trim().ifEmpty { config.apiKey }
                            val updatedCfg = config.copy(apiKey = finalKey)
                            onConfigChange(updatedCfg)
                            val label = nameDraft.trim().ifEmpty { "${config.provider.label}·${config.model.take(12)}" }
                            onSaveProfile(label, updatedCfg)
                            keyDraft = ""
                            nameDraft = ""
                            savedToast = true
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存并启用", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }

    if (isPortrait) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            leftProfilesCard(Modifier.fillMaxWidth())
            rightEditorCard(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            leftProfilesCard(Modifier.width(240.dp))
            rightEditorCard(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SwipeableProfileItem(
    profile: AiSavedProfile,
    isActive: Boolean,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val actionWidthDp = 104.dp
    val actionWidthPx = with(LocalDensity.current) { actionWidthDp.toPx() }
    var targetOffset by remember { mutableFloatStateOf(0f) }
    val offsetX by animateFloatAsState(targetValue = targetOffset, label = "swipe")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0xFF172638))
    ) {
        // 底层「修改 / 删除」按钮（仅滑开时渲染，彻底杜绝透底重叠文字）
        if (offsetX < -2f) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(actionWidthDp)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(Color(0xFF0284C7))
                    .clickable {
                        targetOffset = 0f
                        onEdit()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("修改", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .background(Color(0xFFDC2626))
                        .clickable {
                            targetOffset = 0f
                            onDelete()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("删除", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 前景干净配置卡片
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .pointerInput(profile.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            targetOffset = (targetOffset + dragAmount).coerceIn(-actionWidthPx, 0f)
                        },
                        onDragEnd = {
                            targetOffset = if (targetOffset < -actionWidthPx * 0.4f) -actionWidthPx else 0f
                        }
                    )
                }
                .clip(RoundedCornerShape(11.dp))
                .background(if (isActive) Color(0xFF10304F) else bgPanel.copy(alpha = 1f))
                .border(1.dp, if (isActive) accent else border, RoundedCornerShape(11.dp))
                .clickable {
                    if (targetOffset < -10f) targetOffset = 0f else onSelect()
                }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${profile.provider.label} · ${profile.model}", color = textSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x2222C55E))
                        .border(1.dp, Color(0x6622C55E), RoundedCornerShape(999.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("使用中", color = Color(0xFF86EFAC), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun VoiceAndCallTabContent(
    config: AiConfig,
    onConfigChange: (AiConfig) -> Unit,
    asrConfig: CloudAsrConfig,
    onAsrConfigChange: (CloudAsrConfig) -> Unit,
    rtConfig: DoubaoRealtimeConfig,
    onRtConfigChange: (DoubaoRealtimeConfig) -> Unit,
    bgCard: Color,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    onOpenSignupGuide: (AiSignupTarget) -> Unit
) {
    val context = LocalContext.current
    var asrKeyDraft by remember { mutableStateOf("") }
    var showAsrAdv by remember { mutableStateOf(false) }
    var rtKeyDraft by remember { mutableStateOf("") }
    var showRtPro by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ① 语音转文字（云端 ASR · 硅基流动免费 Key）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, if (asrConfig.isReady) Color(0xFF16A34A).copy(alpha = 0.45f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("① 语音转文字（🎤 说话 / 连续对话）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (asrConfig.isReady) "● 已启用" else "○ 待填 Key",
                    color = if (asrConfig.isReady) Color(0xFF86EFAC) else Color(0xFFFDE68A),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text("星越 L 车机精简了系统语音识别，默认使用硅基流动免费 SenseVoiceSmall（需申请免费 API Key）。", color = textSecondary, fontSize = 10.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactInputBox(
                    value = asrKeyDraft,
                    onValueChange = { asrKeyDraft = it },
                    placeholder = if (asrConfig.isReady) "已保存密钥（粘贴新 Key 可覆盖）" else "填入硅基流动 API Key (sk-...)",
                    isPassword = true,
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable { onOpenSignupGuide(AiSignupTarget.SILICONFLOW_ASR) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("去申请", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF16A34A))
                        .clickable {
                            if (asrKeyDraft.isNotBlank()) {
                                val next = asrConfig.copy(apiKey = asrKeyDraft.trim())
                                onAsrConfigChange(next)
                                CloudAsrConfigStore.save(context, next)
                                asrKeyDraft = ""
                                CockpitBannerBus.show("已保存云端语音识别 Key，输入框已清空")
                            }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Text(
                if (showAsrAdv) "收起高级参数 ▴" else "高级：自定义识别接口 / 模型 ▾",
                color = accent,
                fontSize = 10.sp,
                modifier = Modifier.clickable { showAsrAdv = !showAsrAdv }
            )
            if (showAsrAdv) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactInputBox(
                        value = asrConfig.endpointUrl,
                        onValueChange = { val n = asrConfig.copy(endpointUrl = it); onAsrConfigChange(n); CloudAsrConfigStore.save(context, n) },
                        placeholder = "ASR Endpoint URL",
                        bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                        modifier = Modifier.weight(1.4f)
                    )
                    CompactInputBox(
                        value = asrConfig.model,
                        onValueChange = { val n = asrConfig.copy(model = it); onAsrConfigChange(n); CloudAsrConfigStore.save(context, n) },
                        placeholder = "Model",
                        bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ② 实时通话（豆包全双工 · 专属语音 Key）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, if (rtConfig.isConfigured) Color(0xFF16A34A).copy(alpha = 0.45f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("② 实时通话（📞 豆包全双工 · 专属 Key）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (rtConfig.isConfigured) "● 已配置（与连续互斥）" else "○ 待填 Key",
                    color = if (rtConfig.isConfigured) Color(0xFF86EFAC) else Color(0xFFFDE68A),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            // 5 个官方一键音色卡片
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DoubaoRealtimeConfig.OFFICIAL_VOICES.forEach { v ->
                    val sel = rtConfig.speaker == v.id
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Color(0x2222C55E) else bgPanel)
                            .border(1.dp, if (sel) Color(0xFF22C55E) else border, RoundedCornerShape(10.dp))
                            .clickable {
                                val next = rtConfig.copy(speaker = v.id)
                                onRtConfigChange(next)
                                DoubaoRealtimeConfigStore.save(context, next)
                            }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(v.label, color = if (sel) Color(0xFF86EFAC) else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(v.desc, color = textSecondary, fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactInputBox(
                    value = rtKeyDraft,
                    onValueChange = { rtKeyDraft = it },
                    placeholder = if (rtConfig.isConfigured) "已保存实时语音 Key（粘贴新 Key 可覆盖）" else "填入火山引擎实时语音专属 Key",
                    isPassword = true,
                    bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable { onOpenSignupGuide(AiSignupTarget.DOUBAO_RT) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("去申请", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF16A34A))
                        .clickable {
                            if (rtKeyDraft.isNotBlank()) {
                                val next = rtConfig.copy(apiKey = rtKeyDraft.trim())
                                onRtConfigChange(next)
                                DoubaoRealtimeConfigStore.save(context, next)
                                rtKeyDraft = ""
                                CockpitBannerBus.show("已保存实时语音 Key，点底部「📞 通话」即可开聊")
                            }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniSwitchPill("允许唱歌", rtConfig.enableMusic, bgPanel, border, textSecondary) {
                    val n = rtConfig.copy(enableMusic = !rtConfig.enableMusic); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                }
                MiniSwitchPill("音量均衡", rtConfig.enableLoudnessNorm, bgPanel, border, textSecondary) {
                    val n = rtConfig.copy(enableLoudnessNorm = !rtConfig.enableLoudnessNorm); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                }
                MiniSwitchPill("硬件降噪 AEC", rtConfig.hardwareAecEnabled, bgPanel, border, textSecondary) {
                    val n = rtConfig.copy(hardwareAecEnabled = !rtConfig.hardwareAecEnabled); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    if (showRtPro) "收起专业 ▴" else "专业设置 ▾",
                    color = accent,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.CenterVertically).clickable { showRtPro = !showRtPro }
                )
            }
            if (showRtPro) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactInputBox(
                        value = rtConfig.model,
                        onValueChange = { val n = rtConfig.copy(model = it); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n) },
                        placeholder = "Model (1.2.6.1)",
                        bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                        modifier = Modifier.weight(0.7f)
                    )
                    CompactInputBox(
                        value = rtConfig.speaker,
                        onValueChange = { val n = rtConfig.copy(speaker = it); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n) },
                        placeholder = "自定义 Speaker ID",
                        bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                CompactInputBox(
                    value = rtConfig.wsUrl,
                    onValueChange = { val n = rtConfig.copy(wsUrl = it); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n) },
                    placeholder = "WebSocket 地址",
                    bgPanel = bgPanel, border = border, textPrimary = textPrimary, textSecondary = textSecondary, accent = accent,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun UsageAndKeepAliveTabContent(
    config: AiConfig,
    onConfigChange: (AiConfig) -> Unit,
    usageStats: AiUsageStats,
    onResetUsage: () -> Unit,
    chatCount: Int,
    micGranted: Boolean,
    bgCard: Color,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiMiniCard("今日 Token", "${usageStats.todayTokens}", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
            KpiMiniCard("累计请求", "${usageStats.requestCount} 次", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
            KpiMiniCard("本地聊天记录", "$chatCount 条", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("后台保活与全局偏好", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniSwitchPill("前台常驻保活已开", true, bgPanel, border, textSecondary) {}
                MiniSwitchPill("可拖动悬浮胶囊已开", true, bgPanel, border, textSecondary) {}
                MiniSwitchPill(if (micGranted) "麦克风已授权" else "麦克风未授权", micGranted, bgPanel, border, textSecondary) {}
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniSwitchPill("自动播报回复", config.autoSpeakReply, bgPanel, border, textSecondary) {
                    onConfigChange(config.copy(autoSpeakReply = !config.autoSpeakReply))
                }
                MiniSwitchPill("允许控车与导航", config.carControlEnabled, bgPanel, border, textSecondary) {
                    onConfigChange(config.copy(carControlEnabled = !config.carControlEnabled))
                }
                MiniSwitchPill("播报中随时打断", config.bargeInEnabled, bgPanel, border, textSecondary) {
                    onConfigChange(config.copy(bargeInEnabled = !config.bargeInEnabled))
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "清零统计",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterVertically).clickable { onResetUsage() }
                )
            }
        }
    }
}

@Composable
private fun CompactInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    isPassword: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = textPrimary, fontSize = 11.5.sp),
            cursorBrush = SolidColor(accent),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, color = textSecondary.copy(alpha = 0.72f), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        )
    }
}

@Composable
private fun MiniSwitchPill(
    label: String,
    on: Boolean,
    bgPanel: Color,
    border: Color,
    textSecondary: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) Color(0x2222C55E) else bgPanel)
            .border(1.dp, if (on) Color(0x6622C55E) else border, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            if (on) "✓ $label" else label,
            color = if (on) Color(0xFF86EFAC) else textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun KpiMiniCard(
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
            .clip(RoundedCornerShape(12.dp))
            .background(bgCard.copy(alpha = 0.78f))
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = textSecondary, fontSize = 10.5.sp)
        Text(value, color = textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    }
}
