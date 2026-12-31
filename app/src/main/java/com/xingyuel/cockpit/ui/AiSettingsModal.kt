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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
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
    onUpdateProfile: (id: String, name: String, cfg: AiConfig) -> Unit = { _, n, c -> onSaveProfile(n, c) },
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
                        onUpdateProfile = onUpdateProfile,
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
    onUpdateProfile: (id: String, name: String, cfg: AiConfig) -> Unit,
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
    // V16.3 右侧表单「新增」与「修改」彻底分离，绝不误覆盖已存配置
    var editingProfile by remember { mutableStateOf<AiSavedProfile?>(null) }
    var formProviderId by remember { mutableStateOf(AiProvider.DOUBAO.id) }
    var formEndpoint by remember { mutableStateOf(AiProvider.DOUBAO.defaultEndpoint) }
    var formModel by remember { mutableStateOf(AiProvider.DOUBAO.defaultModel) }
    var keyDraft by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var showAdvUrl by remember { mutableStateOf(false) }
    var testBusy by remember { mutableStateOf(false) }
    var testResultOk by remember { mutableStateOf<Boolean?>(null) }
    var testResultText by remember { mutableStateOf("") }
    val testScope = rememberCoroutineScope()

    val formProvider = AiProvider.fromId(formProviderId)
    val isEditing = editingProfile != null

    fun resetToCleanCreate() {
        editingProfile = null
        formProviderId = AiProvider.DOUBAO.id
        formEndpoint = AiProvider.DOUBAO.defaultEndpoint
        formModel = AiProvider.DOUBAO.defaultModel
        keyDraft = ""
        nameDraft = ""
        showAdvUrl = false
        testResultText = ""
        testResultOk = null
    }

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
                Text("删除需二次确认", color = accent.copy(alpha = 0.85f), fontSize = 9.5.sp)
            }
            if (savedProfiles.isEmpty()) {
                Text(
                    "还没有保存配置，在右侧选服务商并填入 Key 后点「添加并启用」即可出现在这里。",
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
                        border = if (editingProfile?.id == prof.id) Color(0xFF3B82F6) else border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        onSelect = { onApplyProfile(prof) },
                        onEdit = {
                            editingProfile = prof
                            formProviderId = prof.providerId
                            formEndpoint = prof.endpointUrl.ifBlank { prof.provider.defaultEndpoint }
                            formModel = prof.model.ifBlank { prof.provider.defaultModel }
                            nameDraft = prof.name
                            keyDraft = ""
                            showAdvUrl = (prof.provider == AiProvider.CUSTOM)
                            testResultText = ""
                            testResultOk = null
                        },
                        onDelete = {
                            if (editingProfile?.id == prof.id) resetToCleanCreate()
                            onDeleteProfile(prof.id)
                        }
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
                .border(1.dp, if (isEditing) Color(0xFF3B82F6).copy(alpha = 0.75f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // 顶部模式标识栏：「+ 新增配置」与「正在编辑：xxx」彻底分离
            if (isEditing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x283B82F6))
                        .border(1.dp, Color(0xFF3B82F6), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "正在编辑：${editingProfile?.name.orEmpty()}",
                        color = Color(0xFF60A5FA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x333B82F6))
                            .border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(999.dp))
                            .clickable { resetToCleanCreate() }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text("取消编辑", color = Color(0xFFBFDBFE), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("+ 新增配置", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text("独立新建，不影响已存配置", color = textSecondary, fontSize = 10.sp)
                }
            }

            // ① 选择服务商
            Text("① 选择服务商", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProvider.values().forEach { p ->
                    val active = formProvider == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accent else bgPanel)
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(10.dp))
                            .clickable {
                                formProviderId = p.id
                                formEndpoint = p.defaultEndpoint
                                formModel = p.defaultModel
                                showAdvUrl = (p == AiProvider.CUSTOM)
                                testResultText = ""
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

            // ② 填写 API Key + 一键去申请
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isEditing) "② API Key（留空保持原密钥，粘贴新密钥可替换）" else "② 填写 API Key",
                    color = if (isEditing) Color(0xFF86EFAC) else textSecondary,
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
                    placeholder = if (isEditing) "留空保留已存密钥，或粘贴新密钥覆盖" else formProvider.keyHint,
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
                                when (formProvider) {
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
                    value = formEndpoint,
                    onValueChange = { formEndpoint = it },
                    placeholder = "接口地址 Base URL（.../v1/chat/completions）",
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // ③ 两列完整热门模型网格
            Text("③ 选择热门预置模型", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            val presets = AiModelPresets.builtInFor(formProvider)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.chunked(2).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { preset ->
                            val selected = formModel.trim() == preset.modelId
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accentSoft else bgPanel)
                                    .border(1.dp, if (selected) accent else border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        val autoEp = if (formProvider == AiProvider.CUSTOM) {
                                            AiModelPresets.recommendedEndpointForCustomModel(preset.modelId)
                                        } else null
                                        formModel = preset.modelId
                                        if (autoEp != null) formEndpoint = autoEp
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

            // 密钥连通性测试结果条
            if (testResultText.isNotEmpty()) {
                val okCol = when (testResultOk) {
                    true -> Color(0xFF22C55E)
                    false -> Color(0xFFEF4444)
                    null -> accent
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(okCol.copy(alpha = 0.14f))
                        .border(1.dp, okCol.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(testResultText, color = okCol, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("×", color = okCol, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { testResultText = "" }.padding(start = 8.dp))
                }
            }

            // 底部：配置名称 + 测试连接 + 添加并启用 / 保存修改
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactInputBox(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = if (isEditing) "修改配置名称..." else "给新配置起名（如：豆包主力）",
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
                        .background(accent.copy(alpha = 0.18f))
                        .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .clickable(enabled = !testBusy) {
                            val testKey = keyDraft.trim().ifEmpty { editingProfile?.apiKey?.trim().orEmpty() }
                            val ep = formEndpoint.trim().ifBlank { formProvider.defaultEndpoint }
                            val modelName = formModel.trim()
                            if (testKey.isEmpty()) {
                                testResultOk = false
                                testResultText = "● 请先粘贴 API Key 再测试连接"
                                CockpitBannerBus.show("请先粘贴 API Key 再测试连接", CockpitBannerTone.INFO)
                                return@clickable
                            }
                            testBusy = true
                            testResultOk = null
                            testResultText = "● 正在验证密钥与模型连通性..."
                            testScope.launch {
                                val (ok, msg) = testAiEndpointConnection(ep, testKey, modelName)
                                testBusy = false
                                testResultOk = ok
                                testResultText = msg
                            }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (testBusy) "测试中..." else "测试连接", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isEditing) Color(0xFF2563EB) else Color(0xFF16A34A))
                        .clickable {
                            val editing = editingProfile
                            val finalKey = keyDraft.trim().ifEmpty { editing?.apiKey?.trim().orEmpty() }
                            if (finalKey.isEmpty()) {
                                CockpitBannerBus.show("请先填写 API Key 再保存", CockpitBannerTone.INFO)
                                return@clickable
                            }
                            val builtCfg = config.copy(
                                providerId = formProvider.id,
                                apiKey = finalKey,
                                endpointUrl = formEndpoint.trim().ifBlank { formProvider.defaultEndpoint },
                                model = formModel.trim().ifBlank { formProvider.defaultModel }
                            )
                            val label = nameDraft.trim().ifEmpty { "${formProvider.label}·${builtCfg.model.take(12)}" }
                            if (editing != null) {
                                onUpdateProfile(editing.id, label, builtCfg)
                                CockpitBannerBus.show("已保存修改：$label（表单已还原为新增态）")
                            } else {
                                onSaveProfile(label, builtCfg)
                                CockpitBannerBus.show("已添加并启用配置：$label")
                            }
                            resetToCleanCreate()
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isEditing) "保存修改" else "添加并启用",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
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
    var confirmDelete by remember(profile.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) Color(0xFF10304F) else bgPanel)
            .border(1.dp, if (confirmDelete) Color(0xFFEF4444) else if (isActive) accent else border, RoundedCornerShape(12.dp))
            .clickable { if (!confirmDelete) onSelect() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.name,
                    color = if (isActive) Color.White else textPrimary,
                    fontSize = 12.sp,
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

        // 操作栏：常规显示舒展大号「修改 / 删除」；点删除后变为二次确认「确认删除 / 取消」
        if (confirmDelete) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("确定删除？", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFDC2626))
                        .clickable {
                            confirmDelete = false
                            onDelete()
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("确认删除", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, border, RoundedCornerShape(8.dp))
                        .clickable { confirmDelete = false }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { onEdit() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("修改配置", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x20EF4444))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { confirmDelete = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("删除", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

private suspend fun testAiEndpointConnection(endpoint: String, apiKey: String, model: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7000
                readTimeout = 9000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val safeModel = model.replace("\"", "")
            val payload = """{"model":"$safeModel","messages":[{"role":"user","content":"hi"}],"max_tokens":1}"""
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val ms = System.currentTimeMillis() - start
            conn.disconnect()
            when {
                code in 200..299 -> true to "● 连接成功（HTTP $code · ${ms}ms），可放心保存"
                code == 401 || code == 403 -> false to "● 密钥无效或无权限（HTTP $code），请检查 API Key"
                code == 404 -> false to "● 接口地址或模型名不存在（HTTP 404）"
                else -> false to "● 连接异常（HTTP $code · ${ms}ms）"
            }
        }.getOrElse { err ->
            false to "● 连接失败：${err.message?.take(36) ?: "网络超时"}"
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
