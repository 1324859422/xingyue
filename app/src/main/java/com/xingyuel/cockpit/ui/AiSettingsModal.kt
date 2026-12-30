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
                .fillMaxHeight(if (isPortrait) 0.88f else 0.86f)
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
                    .weight(1f)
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
                Text("点 改/删 管理", color = accent.copy(alpha = 0.85f), fontSize = 9.5.sp)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) Color(0xFF10304F) else bgPanel)
            .border(1.dp, if (isActive) accent else border, RoundedCornerShape(12.dp))
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.name,
                    color = if (isActive) Color.White else textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x2822C55E))
                            .border(1.dp, Color(0xFF22C55E).copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("使用中", color = Color(0xFF86EFAC), fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            Text(
                "${profile.provider.label} · ${profile.model}",
                color = textSecondary,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                .clickable { onEdit() },
            contentAlignment = Alignment.Center
        ) {
            Text("改", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x24EF4444))
                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                .clickable { onDelete() },
            contentAlignment = Alignment.Center
        ) {
            Text("删", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
