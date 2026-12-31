package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingyuel.cockpit.ai.*
import kotlin.math.roundToInt

/**
 * V16.6 统一胶囊风格响应式「AI 助手设置」弹窗：
 * 0 = 对话模型（横屏左右双栏 / 竖屏独立「已存配置 ↔ 编辑/新增」视图切换，点修改立即切换编辑表单不再无反应）
 * 1 = 语音与通话（① 云端语音转文字 + ② 豆包实时通话，统一胶囊开关与对比度）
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
    val onAccentText = if (accent.luminance() > 0.56f) Color(0xFF0F172A) else Color.White
    val tabs = listOf("对话模型", "语音与通话", "用量与保活")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .noRippleClickable { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isPortrait) 0.96f else 0.92f)
                .widthIn(max = 920.dp)
                .fillMaxHeight(if (isPortrait) 0.88f else 0.86f)
                .clip(RoundedCornerShape(22.dp))
                .background(bgPanel)
                .border(1.dp, border.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isPortrait) {
                // 竖屏两行顶栏：标题与「完成」居中对齐，下排整宽胶囊页签，彻底杜绝文字裁切
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "AI 助手设置",
                        color = textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { onClose() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("完成", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard.copy(alpha = 0.72f))
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tabs.forEachIndexed { idx, label ->
                        val active = tabIndex == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) accent else Color.Transparent)
                                .bubbleClickable { onSelectTab(idx) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (active) onAccentText else textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "AI 助手设置",
                            color = textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgCard.copy(alpha = 0.72f))
                                .border(1.dp, border, RoundedCornerShape(999.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tabs.forEachIndexed { idx, label ->
                                val active = tabIndex == idx
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) accent else Color.Transparent)
                                        .bubbleClickable { onSelectTab(idx) }
                                        .padding(horizontal = 13.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        label,
                                        color = if (active) onAccentText else textSecondary,
                                        fontSize = 11.5.sp,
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
                            .bubbleClickable { onClose() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("完成", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // 内容区
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                AnimatedContent(
                    targetState = tabIndex,
                    transitionSpec = { CockpitMotion.tabTransform() },
                    label = "ai_modal_tab"
                ) { activeTabIdx ->
                    when (activeTabIdx) {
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
                            onAccentText = onAccentText,
                            onOpenSignupGuide = onOpenSignupGuide
                        )
                        1 -> VoiceAndCallTabContent(
                            isPortrait = isPortrait,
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
                        isPortrait = isPortrait,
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
    onAccentText: Color,
    onOpenSignupGuide: (AiSignupTarget) -> Unit
) {
    // V16.6 右侧表单「新增」与「修改」彻底分离；竖屏自动切换到编辑表单页，点修改立即响应！
    var editingProfile by remember { mutableStateOf<AiSavedProfile?>(null) }
    // 0 = 已存配置列表（竖屏），1 = 新增/编辑表单（竖屏）
    var portraitPane by remember { mutableIntStateOf(if (savedProfiles.isEmpty()) 1 else 0) }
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

    fun resetToCleanCreate(returnToList: Boolean = false) {
        editingProfile = null
        formProviderId = AiProvider.DOUBAO.id
        formEndpoint = AiProvider.DOUBAO.defaultEndpoint
        formModel = AiProvider.DOUBAO.defaultModel
        keyDraft = ""
        nameDraft = ""
        showAdvUrl = false
        testResultText = ""
        testResultOk = null
        if (returnToList && isPortrait) {
            portraitPane = 0
        }
    }

    val leftProfilesCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, border, RoundedCornerShape(16.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "还没有保存配置",
                        color = textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "选择服务商并填入 Key 后点「添加并启用」即可出现在这里。",
                        color = textSecondary,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp
                    )
                    if (isPortrait) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                                .bubbleClickable { portraitPane = 1 }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text("+ 去新增配置", color = onAccentText, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            } else {
                savedProfiles.forEach { prof ->
                    SwipeableProfileItem(
                        profile = prof,
                        isActive = prof.id == activeProfileId,
                        isEditing = editingProfile?.id == prof.id,
                        bgPanel = bgPanel,
                        border = border,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accent = accent,
                        accentSoft = accentSoft,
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
                            if (isPortrait) {
                                portraitPane = 1
                            }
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
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, if (isEditing) accent.copy(alpha = 0.72f) else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 顶部模式标识栏：新增 ↔ 编辑平滑过渡
            AnimatedContent(
                targetState = isEditing to (editingProfile?.name.orEmpty()),
                transitionSpec = { CockpitMotion.tabTransform() },
                label = "ai_form_mode_header"
            ) { (editingNow, editName) ->
                if (editingNow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isPortrait) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bgPanel)
                                        .border(1.dp, border, RoundedCornerShape(999.dp))
                                        .bubbleClickable { resetToCleanCreate(returnToList = true) }
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text("← 返回", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            Text(
                                "正在编辑：$editName",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bgPanel.copy(alpha = 0.85f))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .bubbleClickable { resetToCleanCreate(returnToList = true) }
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text("取消编辑", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
            }

            // ① 选择服务商（统一胶囊风格）
            Text("① 选择服务商", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProvider.values().forEach { p ->
                    val active = formProvider == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accent else bgPanel)
                            .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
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
                            color = if (active) onAccentText else textPrimary,
                            fontSize = 10.5.sp,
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
                    if (isEditing) "② API Key（留空保留原密钥）" else "② 填写 API Key",
                    color = if (isEditing) accent else textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (showAdvUrl) "收起接口 ▴" else "高级：改接口 ▾",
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .bubbleClickable {
                            onOpenSignupGuide(
                                when (formProvider) {
                                    AiProvider.DOUBAO -> AiSignupTarget.DOUBAO
                                    AiProvider.DEEPSEEK -> AiSignupTarget.DEEPSEEK
                                    AiProvider.QWEN -> AiSignupTarget.QWEN
                                    AiProvider.CUSTOM -> AiSignupTarget.CUSTOM
                                }
                            )
                        }
                        .padding(horizontal = 13.dp),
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

            // ③ 紧凑模型选择器（独立浮层下拉菜单，绝不推挤下方表单布局）
            val presets = AiModelPresets.builtInFor(formProvider)
            var showPresetMenu by remember(formProviderId) { mutableStateOf(false) }
            val currentPresetLabel = presets.firstOrNull { it.modelId == formModel.trim() }?.label
                ?: formModel.ifBlank { "未选择模型" }
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgPanel)
                        .border(1.dp, if (showPresetMenu) accent else border, RoundedCornerShape(12.dp))
                        .bubbleClickable { showPresetMenu = true }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("③ 选择模型", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Text(currentPresetLabel, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(if (showPresetMenu) "收起 ▴" else "切换模型 ▾", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (showPresetMenu) {
                    Dialog(
                        onDismissRequest = { showPresetMenu = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.48f))
                                .clickable { showPresetMenu = false }
                                .padding(horizontal = if (isPortrait) 16.dp else 64.dp, vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = if (isPortrait) 420.dp else 680.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(bgPanel)
                                    .border(1.3.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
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
                                        "选择模型 · ${formProvider.label}",
                                        color = textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentSoft)
                                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                            .bubbleClickable { showPresetMenu = false }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("关闭", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                val presetRows = if (isPortrait) presets.chunked(1) else presets.chunked(2)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = if (isPortrait) 420.dp else 280.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    presetRows.forEach { rowPresets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowPresets.forEach { preset ->
                                                val selected = formModel.trim() == preset.modelId
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(if (selected) accentSoft else bgCard)
                                                        .border(
                                                            if (selected) 1.5.dp else 1.dp,
                                                            if (selected) accent else border,
                                                            RoundedCornerShape(16.dp)
                                                        )
                                                        .bubbleClickable {
                                                            val autoEp = if (formProvider == AiProvider.CUSTOM) {
                                                                AiModelPresets.recommendedEndpointForCustomModel(preset.modelId)
                                                            } else null
                                                            formModel = preset.modelId
                                                            if (autoEp != null) formEndpoint = autoEp
                                                            showPresetMenu = false
                                                        }
                                                        .padding(horizontal = 13.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            preset.label,
                                                            color = if (selected) accent else textPrimary,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            preset.modelId,
                                                            color = textSecondary,
                                                            fontSize = 10.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (selected) {
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(999.dp))
                                                                .background(accent)
                                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                                        ) {
                                                            Text("当前", color = onAccentText, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                                        }
                                                    }
                                                }
                                            }
                                            if (!isPortrait && rowPresets.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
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
                        .clip(RoundedCornerShape(10.dp))
                        .background(okCol.copy(alpha = 0.14f))
                        .border(1.dp, okCol.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(testResultText, color = okCol, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("×", color = okCol, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { testResultText = "" }.padding(start = 8.dp))
                }
            }

            fun cleanApiKey(raw: String): String =
                raw.trim().replace(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "").trim()

            val saveAction: () -> Unit = {
                val editing = editingProfile
                val finalKey = cleanApiKey(keyDraft).ifEmpty { cleanApiKey(editing?.apiKey.orEmpty()) }
                if (finalKey.isEmpty()) {
                    CockpitBannerBus.show("请先填写 API Key 再保存", CockpitBannerTone.INFO)
                } else {
                    val builtCfg = config.copy(
                        providerId = formProvider.id,
                        apiKey = finalKey,
                        endpointUrl = formEndpoint.trim().ifBlank { formProvider.defaultEndpoint },
                        model = formModel.trim().ifBlank { formProvider.defaultModel }
                    )
                    val label = nameDraft.trim().ifEmpty { "${formProvider.label}·${builtCfg.model.take(12)}" }
                    if (editing != null) {
                        onUpdateProfile(editing.id, label, builtCfg)
                        CockpitBannerBus.show("已保存修改：$label")
                    } else {
                        onSaveProfile(label, builtCfg)
                        CockpitBannerBus.show("已添加并启用配置：$label")
                    }
                    resetToCleanCreate(returnToList = true)
                }
            }

            val testAction: () -> Unit = {
                val testKey = cleanApiKey(keyDraft).ifEmpty { cleanApiKey(editingProfile?.apiKey.orEmpty()) }
                val ep = formEndpoint.trim().ifBlank { formProvider.defaultEndpoint }
                val modelName = formModel.trim()
                if (testKey.isEmpty()) {
                    testResultOk = false
                    testResultText = "● 请先粘贴 API Key 再测试连接"
                    CockpitBannerBus.show("请先粘贴 API Key 再测试连接", CockpitBannerTone.INFO)
                } else {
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
            }

            // 底部：竖屏分两行舒展显示，横屏单行紧凑
            if (isPortrait) {
                CompactInputBox(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = if (isEditing) "修改配置名称..." else "给新配置起名（如：豆包主力）",
                    bgPanel = bgPanel,
                    border = border,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accent = accent,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .bubbleClickable(enabled = !testBusy, onClick = testAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (testBusy) "测试中..." else "测试连接", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.2f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isEditing) accent else Color(0xFF16A34A))
                            .bubbleClickable(onClick = saveAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isEditing) "保存修改" else "添加并启用",
                            color = if (isEditing) onAccentText else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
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
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .bubbleClickable(enabled = !testBusy, onClick = testAction)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (testBusy) "测试中..." else "测试连接", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isEditing) accent else Color(0xFF16A34A))
                            .bubbleClickable(onClick = saveAction)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isEditing) "保存修改" else "添加并启用",
                            color = if (isEditing) onAccentText else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    if (isPortrait) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 竖屏专属胶囊视图切换器：已存配置 vs 新增/编辑配置，点修改直达表单绝不“下面没动”
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(bgCard.copy(alpha = 0.72f))
                    .border(1.dp, border, RoundedCornerShape(999.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    0 to "已存配置 (${savedProfiles.size})",
                    1 to if (isEditing) "正在编辑" else "+ 新增配置"
                ).forEach { (idx, label) ->
                    val active = portraitPane == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) accentSoft else Color.Transparent)
                            .border(1.dp, if (active) accent.copy(alpha = 0.55f) else Color.Transparent, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                if (idx == 0) {
                                    portraitPane = 0
                                } else {
                                    portraitPane = 1
                                }
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (active) accent else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            if (portraitPane == 0) {
                leftProfilesCard(Modifier.fillMaxWidth())
            } else {
                rightEditorCard(Modifier.fillMaxWidth())
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            leftProfilesCard(Modifier.width(248.dp))
            rightEditorCard(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SwipeableProfileItem(
    profile: AiSavedProfile,
    isActive: Boolean,
    isEditing: Boolean = false,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember(profile.id) { mutableStateOf(false) }
    val itemBorder = when {
        confirmDelete -> Color(0xFFEF4444)
        isEditing -> accent
        isActive -> accent.copy(alpha = 0.65f)
        else -> border
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive || isEditing) accentSoft else bgPanel)
            .border(if (isEditing) 1.5.dp else 1.dp, itemBorder, RoundedCornerShape(14.dp))
            .clickable { if (!confirmDelete) onSelect() }
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.name,
                    color = textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x2222C55E))
                            .border(1.dp, Color(0xFF22C55E).copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text("使用中", color = Color(0xFF22C55E), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                if (isEditing) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent.copy(alpha = 0.2f))
                            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text("编辑中", color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            Text(
                "${profile.provider.label} · ${profile.model}",
                color = textSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 统一胶囊操作栏：修改配置 / 删除（二次确认）
        if (confirmDelete) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("确定删除？", color = Color(0xFFEF4444), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFDC2626))
                        .bubbleClickable {
                            confirmDelete = false
                            onDelete()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("确认删除", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable { confirmDelete = false }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgPanel.copy(alpha = 0.7f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onEdit() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("修改配置", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x18EF4444))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .bubbleClickable { confirmDelete = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("删除", color = Color(0xFFEF4444), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
    isPortrait: Boolean,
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
    val onAccentText = if (accent.luminance() > 0.56f) Color(0xFF0B1220) else Color.White
    var asrKeyDraft by remember(asrConfig.apiKey) { mutableStateOf(asrConfig.apiKey) }
    var showAsrAdv by remember { mutableStateOf(false) }
    var rtKeyDraft by remember(rtConfig.apiKey) { mutableStateOf(rtConfig.apiKey) }
    var showRtPro by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ① 语音转文字（云端 ASR · 硅基流动免费 Key）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, if (asrConfig.isReady) accent.copy(alpha = 0.45f) else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("① 语音转文字（🎤 说话 / 连续对话）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(
                    if (asrConfig.isReady) "● 已启用" else "○ 待填 Key",
                    color = if (asrConfig.isReady) accent else Color(0xFFD97706),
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onOpenSignupGuide(AiSignupTarget.SILICONFLOW_ASR) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("去申请", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .bubbleClickable {
                            if (asrKeyDraft.isNotBlank()) {
                                val next = asrConfig.copy(apiKey = asrKeyDraft.trim())
                                onAsrConfigChange(next)
                                CloudAsrConfigStore.save(context, next)
                                CockpitBannerBus.show("已保存云端语音识别 Key")
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存", color = onAccentText, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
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
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, if (rtConfig.isConfigured) accent.copy(alpha = 0.45f) else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("② 实时通话（📞 豆包全双工 · 专属 Key）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(
                    if (rtConfig.isConfigured) "● 已配置" else "○ 待填 Key",
                    color = if (rtConfig.isConfigured) accent else Color(0xFFD97706),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            // 5 个官方一键音色卡片（竖屏 3+2 网格，横屏单行 5 列）
            val voiceRows = if (isPortrait) DoubaoRealtimeConfig.OFFICIAL_VOICES.chunked(3) else listOf(DoubaoRealtimeConfig.OFFICIAL_VOICES)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                voiceRows.forEach { chunk ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        chunk.forEach { v ->
                            val sel = rtConfig.speaker == v.id
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) accentSoft else bgPanel)
                                    .border(if (sel) 1.4.dp else 1.dp, if (sel) accent else border, RoundedCornerShape(12.dp))
                                    .bubbleClickable {
                                        val next = rtConfig.copy(speaker = v.id)
                                        onRtConfigChange(next)
                                        DoubaoRealtimeConfigStore.save(context, next)
                                    }
                                    .padding(vertical = 7.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(v.label, color = if (sel) accent else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(v.desc, color = textSecondary, fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (isPortrait && chunk.size < 3) {
                            repeat(3 - chunk.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onOpenSignupGuide(AiSignupTarget.DOUBAO_RT) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("去申请", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .bubbleClickable {
                            if (rtKeyDraft.isNotBlank()) {
                                val next = rtConfig.copy(apiKey = rtKeyDraft.trim())
                                onRtConfigChange(next)
                                DoubaoRealtimeConfigStore.save(context, next)
                                CockpitBannerBus.show("已保存实时语音 Key，点底部「📞 通话」即可开聊")
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存", color = onAccentText, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            val rtToggles = listOf(
                Triple("允许唱歌", rtConfig.enableMusic) {
                    val n = rtConfig.copy(enableMusic = !rtConfig.enableMusic); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                },
                Triple("音量均衡", rtConfig.enableLoudnessNorm) {
                    val n = rtConfig.copy(enableLoudnessNorm = !rtConfig.enableLoudnessNorm); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                },
                Triple("硬件降噪 AEC", rtConfig.hardwareAecEnabled) {
                    val n = rtConfig.copy(hardwareAecEnabled = !rtConfig.hardwareAecEnabled); onRtConfigChange(n); DoubaoRealtimeConfigStore.save(context, n)
                }
            )
            if (isPortrait) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    rtToggles.take(2).forEach { (lbl, on, act) ->
                        MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent, act)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val (lbl, on, act) = rtToggles[2]
                    MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent, act)
                    Text(
                        if (showRtPro) "收起专业 ▴" else "专业设置 ▾",
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { showRtPro = !showRtPro }
                    )
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    rtToggles.forEach { (lbl, on, act) ->
                        MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent, act)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        if (showRtPro) "收起专业 ▴" else "专业设置 ▾",
                        color = accent,
                        fontSize = 10.sp,
                        modifier = Modifier.clickable { showRtPro = !showRtPro }
                    )
                }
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
    isPortrait: Boolean,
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
            KpiMiniCard("聊天记录", "$chatCount 条", bgCard, border, textPrimary, textSecondary, Modifier.weight(1f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard.copy(alpha = 0.72f))
                .border(1.dp, border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("后台保活与全局偏好", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "清零统计",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onResetUsage() }
                )
            }
            val statusItems = listOf(
                "前台常驻保活已开" to true,
                "悬浮胶囊已开" to true,
                (if (micGranted) "麦克风已授权" else "麦克风未授权") to micGranted
            )
            if (isPortrait) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    statusItems.take(2).forEach { (lbl, on) -> MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent) {} }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniSwitchPill(statusItems[2].first, statusItems[2].second, bgPanel, border, textSecondary, accent) {}
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    statusItems.forEach { (lbl, on) -> MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent) {} }
                }
            }
            val prefItems = listOf(
                Triple("自动播报回复", config.autoSpeakReply) { onConfigChange(config.copy(autoSpeakReply = !config.autoSpeakReply)) },
                Triple("允许控车与导航", config.carControlEnabled) { onConfigChange(config.copy(carControlEnabled = !config.carControlEnabled)) },
                Triple("播报中随时打断", config.bargeInEnabled) { onConfigChange(config.copy(bargeInEnabled = !config.bargeInEnabled)) }
            )
            if (isPortrait) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    prefItems.take(2).forEach { (lbl, on, act) -> MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent, act) }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniSwitchPill(prefItems[2].first, prefItems[2].second, bgPanel, border, textSecondary, accent, prefItems[2].third)
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    prefItems.forEach { (lbl, on, act) -> MiniSwitchPill(lbl, on, bgPanel, border, textSecondary, accent, act) }
                }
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
    var revealed by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(start = 10.dp, end = if (isPassword) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (isPassword && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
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
        if (isPassword) {
            Box(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (revealed) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (revealed) accent.copy(alpha = 0.5f) else border.copy(alpha = 0.7f),
                        RoundedCornerShape(999.dp)
                    )
                    .clickable { revealed = !revealed }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (revealed) "隐藏" else "显示",
                    color = if (revealed) accent else textSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun MiniSwitchPill(
    label: String,
    on: Boolean,
    bgPanel: Color,
    border: Color,
    textSecondary: Color,
    accent: Color = Color(0xFF2563EB),
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) accent.copy(alpha = 0.16f) else bgPanel)
            .border(1.dp, if (on) accent.copy(alpha = 0.55f) else border, RoundedCornerShape(999.dp))
            .bubbleClickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            if (on) "✓ $label" else label,
            color = if (on) accent else textSecondary,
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
