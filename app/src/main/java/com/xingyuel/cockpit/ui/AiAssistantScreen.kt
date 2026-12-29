package com.xingyuel.cockpit.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xingyuel.cockpit.ai.AiAssistantClient
import com.xingyuel.cockpit.ai.AiChatMessage
import com.xingyuel.cockpit.ai.AiConfigStore
import android.net.Uri
import com.xingyuel.cockpit.ai.AiModelPresets
import com.xingyuel.cockpit.ai.AiProfileStore
import com.xingyuel.cockpit.ai.AiSavedProfile
import com.xingyuel.cockpit.ai.AiUsageStore
import com.xingyuel.cockpit.ai.AiProvider
import com.xingyuel.cockpit.ai.VoiceAecEngine
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val STOP_DIALOG_KEYWORDS = listOf("退下", "结束对话", "停止对话", "关闭助手", "再见", "拜拜")

/**
 * V15.32.0 Binz 内置 AI 语音助手页面（内置硬件级 AEC 回声消除 + 连续对话 + 播报打断）
 * - 左栏：运行状态（含 AEC 回声消除状态）/ 服务商切换 / API Key / 连续对话 & AEC & 控车开关
 * - 右栏：实时聊天窗 + 语音转文字 + 自动 TTS 播报 + 播完自动续听 + 播报中开口打断
 */
@Composable
fun AiAssistantScreen(
    snapshot: VehicleSnapshot,
    voiceTriggerToken: Int,
    onSpeakTextWithCallback: (text: String, useCommAudio: Boolean, onDone: (() -> Unit)?) -> Boolean,
    onStopSpeaking: () -> Unit,
    onExecuteCarCommands: (List<String>) -> String?,
    onJumpKeyMapping: () -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    accent: Color,
    accentSoft: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isCompact = LocalCompactLayout.current

    val aecEngine = remember(context) { VoiceAecEngine(context) }

    var config by remember { mutableStateOf(AiConfigStore.load(context)) }
    var showKeyPlain by remember { mutableStateOf(false) }
    var showAdvancedUrl by remember { mutableStateOf(config.provider == AiProvider.CUSTOM) }
    var customModels by remember(config.providerId) {
        mutableStateOf(AiConfigStore.loadCustomModels(context, config.providerId))
    }
    var showAddModelRow by remember { mutableStateOf(false) }
    var newModelId by remember { mutableStateOf("") }
    var newModelLabel by remember { mutableStateOf("") }
    var usageStats by remember(config.providerId) {
        mutableStateOf(AiUsageStore.load(context, config.providerId))
    }
    var balanceLoading by remember { mutableStateOf(false) }
    var showQuotaEditor by remember { mutableStateOf(false) }
    var savedProfiles by remember { mutableStateOf(AiProfileStore.loadAll(context)) }
    var activeProfileId by remember { mutableStateOf(AiProfileStore.getActiveId(context)) }
    var profileNameInput by remember { mutableStateOf("") }

    fun applySavedProfile(p: AiSavedProfile) {
        val nextCfg = config.copy(
            providerId = p.providerId,
            apiKey = p.apiKey,
            endpointUrl = p.endpointUrl,
            model = p.model
        )
        config = nextCfg
        AiConfigStore.save(context, nextCfg)
        AiProfileStore.setActiveId(context, p.id)
        activeProfileId = p.id
        usageStats = AiUsageStore.load(context, p.providerId)
        CockpitBannerBus.show("已切换配置：${p.name}（${p.provider.label}）")
    }

    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var continuousActive by remember { mutableStateOf(false) }
    var consecutiveSilenceCount by remember { mutableIntStateOf(0) }
    var voiceStatusHint by remember { mutableStateOf("待机中") }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val speechAvailable = remember(context) { runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) }

    var messages by remember {
        mutableStateOf(
            listOf(
                AiChatMessage(
                    id = 1L,
                    isUser = false,
                    content = "你好！我是 Binz AI 副驾助手，已内置 AEC 回声消除与连续对话模式。填好 DeepSeek / 豆包 API Key 后，按一下语音键或方向盘快捷键即可连续自然聊天、控车和导航。"
                )
            )
        )
    }
    val listState = rememberLazyListState()
    var recognizerRef by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun endContinuousSession(reason: String = "待机中") {
        continuousActive = false
        consecutiveSilenceCount = 0
        isSpeaking = false
        isListening = false
        aecEngine.stopBargeInMonitor()
        aecEngine.exitCommunicationMode()
        onStopSpeaking()
        runCatching {
            recognizerRef?.stopListening()
            recognizerRef?.cancel()
            recognizerRef?.destroy()
        }
        recognizerRef = null
        voiceStatusHint = reason
    }

    lateinit var startVoiceInputNow: () -> Unit

    fun sendUserMessage(rawText: String, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isBlank() || isSending) return
        val wantsStop = STOP_DIALOG_KEYWORDS.any { text.contains(it) }
        val userMsg = AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text)
        val historyBefore = messages
        messages = messages + userMsg
        inputText = ""
        isSending = true
        consecutiveSilenceCount = 0
        voiceStatusHint = "AI 思考中..."

        scope.launch {
            val res = AiAssistantClient.sendChat(config, historyBefore, text, snapshot)
            isSending = false
            res.onSuccess { reply ->
                if (reply.usage.totalTokens > 0) {
                    usageStats = AiUsageStore.recordTurn(context, config.providerId, reply.usage)
                }
                val actionSummary = if (reply.commands.isNotEmpty() && config.carControlEnabled) {
                    onExecuteCarCommands(reply.commands)
                } else null
                val aiMsg = AiChatMessage(
                    id = System.currentTimeMillis() + 1L,
                    isUser = false,
                    content = reply.displayText,
                    actionNote = actionSummary
                )
                messages = messages + aiMsg

                if (wantsStop) {
                    continuousActive = false
                }

                if (config.autoSpeakReply) {
                    val useCommAec = config.aecEnabled && (continuousActive || fromVoice)
                    if (useCommAec) {
                        aecEngine.enterCommunicationMode()
                    }
                    isSpeaking = true
                    voiceStatusHint = if (useCommAec && config.bargeInEnabled) {
                        "播报中（AEC 防回声 · 开口可打断）"
                    } else {
                        "正在语音播报..."
                    }

                    val spokenOk = onSpeakTextWithCallback(reply.displayText, useCommAec) {
                        aecEngine.stopBargeInMonitor()
                        isSpeaking = false
                        if (continuousActive && config.continuousMode && !wantsStop) {
                            voiceStatusHint = "消散余音，准备继续聆听..."
                            scope.launch {
                                delay(350L)
                                if (continuousActive && !isSending && !isListening && !isSpeaking) {
                                    startVoiceInputNow()
                                }
                            }
                        } else {
                            aecEngine.exitCommunicationMode()
                            voiceStatusHint = if (wantsStop) "对话已结束" else "回复完成"
                        }
                    }

                    if (spokenOk && continuousActive && config.aecEnabled && config.bargeInEnabled && !wantsStop) {
                        aecEngine.startBargeInMonitor(enableAec = true) {
                            if (isSpeaking) {
                                isSpeaking = false
                                onStopSpeaking()
                                voiceStatusHint = "已打断播报，请说..."
                                scope.launch {
                                    delay(120L)
                                    if (!isListening && !isSending) {
                                        startVoiceInputNow()
                                    }
                                }
                            }
                        }
                    } else if (!spokenOk) {
                        isSpeaking = false
                        aecEngine.exitCommunicationMode()
                        voiceStatusHint = "回复完成（TTS 未就绪）"
                    }
                } else {
                    if (continuousActive && config.continuousMode && !wantsStop) {
                        scope.launch {
                            delay(280L)
                            if (continuousActive && !isSending && !isListening) startVoiceInputNow()
                        }
                    } else {
                        aecEngine.exitCommunicationMode()
                        voiceStatusHint = "回复完成"
                    }
                }
            }.onFailure { err ->
                val errMsg = err.message ?: "请求失败，请检查网络或 API Key"
                messages = messages + AiChatMessage(
                    id = System.currentTimeMillis() + 1L,
                    isUser = false,
                    content = "调用失败：$errMsg"
                )
                continuousActive = false
                aecEngine.stopBargeInMonitor()
                aecEngine.exitCommunicationMode()
                voiceStatusHint = "调用失败"
            }
        }
    }

    startVoiceInputNow = {
        if (!speechAvailable) {
            continuousActive = false
            aecEngine.exitCommunicationMode()
            voiceStatusHint = "当前设备未内置系统语音识别，请直接打字或用输入法语音"
            CockpitBannerBus.show("当前车机未内置系统语音识别引擎，请直接打字或使用输入法语音")
        } else {
            aecEngine.stopBargeInMonitor()
            onStopSpeaking()
            isSpeaking = false
            if (config.aecEnabled) {
                aecEngine.enterCommunicationMode()
            }
            runCatching {
                recognizerRef?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        voiceStatusHint = if (continuousActive) "连续对话聆听中，请说话..." else "正在聆听，请说话..."
                    }
                    override fun onBeginningOfSpeech() {
                        voiceStatusHint = "已检测到说话..."
                    }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        voiceStatusHint = "识别转换中..."
                    }
                    override fun onError(error: Int) {
                        isListening = false
                        val isSilentErr = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        if (continuousActive && config.continuousMode && isSilentErr) {
                            consecutiveSilenceCount++
                            if (consecutiveSilenceCount < 2) {
                                voiceStatusHint = "没听清，继续聆听中..."
                                scope.launch {
                                    delay(300L)
                                    if (continuousActive && !isSending && !isListening && !isSpeaking) {
                                        startVoiceInputNow()
                                    }
                                }
                                return
                            } else {
                                endContinuousSession("长时间未说话，已自动休眠")
                                return
                            }
                        }
                        val reason = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "没听清，请再说一次"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "说话超时"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络异常"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麦克风权限"
                            else -> "语音识别中断 ($error)"
                        }
                        continuousActive = false
                        aecEngine.exitCommunicationMode()
                        voiceStatusHint = reason
                    }
                    override fun onResults(results: Bundle?) {
                        isListening = false
                        val spoken = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (spoken.isNotBlank()) {
                            voiceStatusHint = "识别成功"
                            sendUserMessage(spoken, fromVoice = true)
                        } else if (continuousActive && config.continuousMode) {
                            consecutiveSilenceCount++
                            if (consecutiveSilenceCount < 2) {
                                scope.launch {
                                    delay(260L)
                                    if (continuousActive && !isSending && !isListening) startVoiceInputNow()
                                }
                            } else {
                                endContinuousSession("未检测到说话，已休眠")
                            }
                        } else {
                            aecEngine.exitCommunicationMode()
                            voiceStatusHint = "未识别到内容"
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) inputText = partial
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizerRef = sr
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                sr.startListening(intent)
                isListening = true
                voiceStatusHint = if (continuousActive) "连续对话聆听中，请说话..." else "正在聆听，请说话..."
            }.onFailure {
                endContinuousSession("语音启动失败，请直接打字")
                CockpitBannerBus.show("语音识别启动失败，可直接打字对话")
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        if (granted) {
            continuousActive = config.continuousMode
            startVoiceInputNow()
        } else {
            CockpitBannerBus.show("未授予麦克风权限，仍可正常打字对话")
        }
    }

    fun toggleVoiceButton() {
        if (isListening || isSpeaking || continuousActive) {
            // 若正在播报且开启了连续模式，直接打断播报并马上听下一句；否则结束会话
            if (isSpeaking && continuousActive) {
                isSpeaking = false
                aecEngine.stopBargeInMonitor()
                onStopSpeaking()
                startVoiceInputNow()
            } else {
                endContinuousSession("已结束语音对话")
            }
            return
        }
        if (micGranted) {
            continuousActive = config.continuousMode
            consecutiveSilenceCount = 0
            startVoiceInputNow()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // 方向盘映射快捷键一键呼出 / 打断播报
    LaunchedEffect(voiceTriggerToken) {
        if (voiceTriggerToken > 0) {
            if (micGranted && speechAvailable) {
                continuousActive = config.continuousMode
                consecutiveSilenceCount = 0
                startVoiceInputNow()
            } else if (!micGranted) {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                CockpitBannerBus.show("已唤醒 AI 助手，可直接打字或使用输入法语音")
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            aecEngine.release()
            runCatching { recognizerRef?.destroy() }
            recognizerRef = null
        }
    }

    val configPane: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(20.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(20.dp))
                .then(if (!isCompact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "AI 语音助手",
                    color = textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "支持 DeepSeek / 豆包方舟 / 通义千问，内置 AEC 回声消除与连续自然对话",
                    color = textSecondary,
                    fontSize = 10.5.sp
                )
            }

            // 运行状态胶囊（含 AEC 硬件回声消除实时状态）
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val keyReady = config.apiKey.isNotBlank()
                AiStatusPill(
                    label = if (keyReady) "API Key 已填" else "未填 API Key",
                    ok = keyReady
                )
                AiStatusPill(
                    label = if (micGranted) "麦克风已授权" else "点此授权麦克风",
                    ok = micGranted,
                    onClick = if (!micGranted) { { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) } } else null
                )
                AiStatusPill(
                    label = aecEngine.statusLabel(),
                    ok = config.aecEnabled && aecEngine.aecHardwareAvailable
                )
                AiStatusPill(
                    label = if (speechAvailable) "语音识别就绪" else "仅文本/输入法语音",
                    ok = speechAvailable
                )
            }

            // 服务商切换卡片
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("模型服务商与凭据", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProvider.values().forEach { p ->
                        val active = config.provider == p
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) accent else bgPanel)
                                .border(1.dp, if (active) accent else border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    config = AiConfigStore.switchProvider(context, p)
                                    showAdvancedUrl = p == AiProvider.CUSTOM
                                }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                p.label,
                                color = if (active) Color.White else textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Text("API Key（各平台独立保存）", color = textSecondary, fontSize = 10.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = config.apiKey,
                        onValueChange = { v ->
                            config = config.copy(apiKey = v)
                            AiConfigStore.save(context, config)
                        },
                        singleLine = true,
                        visualTransformation = if (showKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        textStyle = TextStyle(color = textPrimary, fontSize = 11.5.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (config.apiKey.isEmpty()) {
                                Text(config.provider.keyHint, color = textSecondary.copy(alpha = 0.7f), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                    )
                    Text(
                        if (showKeyPlain) "隐藏" else "显示",
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clickable { showKeyPlain = !showKeyPlain }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("快捷选择模型（点一下即用）", color = textSecondary, fontSize = 10.sp)
                    Text(
                        if (showAddModelRow) "取消添加" else "+ 永久添加模型",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { showAddModelRow = !showAddModelRow }
                    )
                }
                val allModels = remember(config.providerId, customModels) {
                    AiModelPresets.builtInFor(config.provider) + customModels
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allModels.forEach { preset ->
                        val isCur = config.model.trim() == preset.modelId
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isCur) accentSoft else bgPanel)
                                .border(1.dp, if (isCur) accent else border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    config = config.copy(model = preset.modelId)
                                    AiConfigStore.save(context, config)
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                preset.label,
                                color = if (isCur) accent else textPrimary,
                                fontSize = 10.sp,
                                fontWeight = if (isCur) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (preset.isCustom) {
                                Text(
                                    "×",
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        customModels = AiConfigStore.removeCustomModel(context, config.providerId, preset.modelId)
                                    }
                                )
                            }
                        }
                    }
                }
                if (showAddModelRow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgPanel)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .weight(1.3f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bgCard)
                                    .border(1.dp, border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                BasicTextField(
                                    value = newModelId,
                                    onValueChange = { newModelId = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                    cursorBrush = SolidColor(accent),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        if (newModelId.isEmpty()) Text("Model ID / ep-xxx", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp, maxLines = 1)
                                        inner()
                                    }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bgCard)
                                    .border(1.dp, border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                BasicTextField(
                                    value = newModelLabel,
                                    onValueChange = { newModelLabel = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                    cursorBrush = SolidColor(accent),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        if (newModelLabel.isEmpty()) Text("备注名(可选)", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp, maxLines = 1)
                                        inner()
                                    }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent)
                                    .bubbleClickable {
                                        val cleanId = newModelId.trim()
                                        if (cleanId.isNotBlank()) {
                                            customModels = AiConfigStore.addCustomModel(context, config.providerId, cleanId, newModelLabel)
                                            config = config.copy(model = cleanId)
                                            AiConfigStore.save(context, config)
                                            newModelId = ""
                                            newModelLabel = ""
                                            showAddModelRow = false
                                            CockpitBannerBus.show("已永久添加并切换模型：$cleanId")
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("保存", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (config.provider == AiProvider.DOUBAO) "当前 Model ID / 接入点 (ep-xxx)" else "当前模型名称",
                        color = textSecondary,
                        fontSize = 10.sp
                    )
                    Text(
                        if (showAdvancedUrl) "收起接口地址" else "自定义接口地址",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { showAdvancedUrl = !showAdvancedUrl }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    BasicTextField(
                        value = config.model,
                        onValueChange = { v ->
                            config = config.copy(model = v)
                            AiConfigStore.save(context, config)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = textPrimary, fontSize = 11.5.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (showAdvancedUrl) {
                    Text("接口 URL（OpenAI 兼容格式）", color = textSecondary, fontSize = 10.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = config.endpointUrl,
                            onValueChange = { v ->
                                config = config.copy(endpointUrl = v)
                                AiConfigStore.save(context, config)
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = textPrimary, fontSize = 11.sp),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                // 保存当前秘钥+模型为独立预设（可存多组，在聊天框上方一键切换）
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        BasicTextField(
                            value = profileNameInput,
                            onValueChange = { profileNameInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = textPrimary, fontSize = 11.sp),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (profileNameInput.isEmpty()) {
                                    Text(
                                        "给这套配置起个名（如：豆包主力 / DeepSeek）",
                                        color = textSecondary.copy(alpha = 0.7f),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (config.apiKey.isNotBlank()) Color(0xFF22C55E) else border)
                            .bubbleClickable {
                                if (config.apiKey.isBlank()) {
                                    CockpitBannerBus.show("请先填入 API Key 再保存配置")
                                } else {
                                    val (savedItem, all) = AiProfileStore.saveProfile(context, profileNameInput, config)
                                    savedProfiles = all
                                    activeProfileId = savedItem.id
                                    profileNameInput = ""
                                    CockpitBannerBus.show("已保存配置「${savedItem.name}」，可在聊天框上方一键切换")
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text("保存配置", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // Token 用量与剩余额度看板
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Token 用量与剩余额度", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (config.provider == AiProvider.DEEPSEEK) {
                            Text(
                                if (balanceLoading) "查询中..." else "查官方余额",
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable(enabled = !balanceLoading) {
                                    balanceLoading = true
                                    scope.launch {
                                        val balRes = AiAssistantClient.fetchDeepSeekBalance(config.apiKey)
                                        balanceLoading = false
                                        balRes.onSuccess { balText ->
                                            usageStats = AiUsageStore.setOfficialBalance(context, config.providerId, balText)
                                            CockpitBannerBus.show(balText)
                                        }.onFailure { err ->
                                            CockpitBannerBus.show(err.message ?: "余额查询失败")
                                        }
                                    }
                                }
                            )
                        }
                        Text(
                            if (showQuotaEditor) "收起" else "设额度",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showQuotaEditor = !showQuotaEditor }
                        )
                        Text(
                            "重置",
                            color = textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                usageStats = AiUsageStore.reset(context, config.providerId)
                                CockpitBannerBus.show("已重置 ${config.provider.label} 用量统计")
                            }
                        )
                    }
                }

                // 剩余进度条
                val remWan = String.format(Locale.US, "%.2f万", usageStats.remainingTokens / 10000.0)
                val totWan = String.format(Locale.US, "%.0f万", usageStats.quotaTotalTokens / 10000.0)
                val remainPct = ((1f - usageStats.usedPercent) * 100f).toInt().coerceIn(0, 100)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(bgPanel)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((1f - usageStats.usedPercent).coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(if (remainPct <= 15) Color(0xFFEF4444) else if (remainPct <= 35) Color(0xFFF59E0B) else Color(0xFF22C55E))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (usageStats.officialBalanceText.isNotBlank() && config.provider == AiProvider.DEEPSEEK) {
                            usageStats.officialBalanceText
                        } else {
                            "估算剩余 $remWan / $totWan ($remainPct%)"
                        },
                        color = textPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "预估约 ¥${String.format(Locale.US, "%.4f", usageStats.estimateCostYuan(config.provider))}",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("上轮 ${usageStats.lastTurnTokens}", color = textSecondary, fontSize = 9.5.sp)
                    Text("今日 ${usageStats.todayTokens}", color = textSecondary, fontSize = 9.5.sp)
                    Text("累计 ${usageStats.totalTokens}", color = textSecondary, fontSize = 9.5.sp)
                    Text("缓存 ${usageStats.cachedTokens}", color = textSecondary, fontSize = 9.5.sp)
                    Text("${usageStats.requestCount}次", color = textSecondary, fontSize = 9.5.sp)
                }

                if (showQuotaEditor) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("总额度:", color = textSecondary, fontSize = 9.5.sp)
                        listOf(
                            500_000L to "50万",
                            1_000_000L to "100万",
                            2_000_000L to "200万",
                            5_000_000L to "500万",
                            10_000_000L to "1000万"
                        ).forEach { (q, lbl) ->
                            val isCurQ = usageStats.quotaTotalTokens == q
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isCurQ) accent else bgPanel)
                                    .border(1.dp, if (isCurQ) accent else border, RoundedCornerShape(999.dp))
                                    .bubbleClickable {
                                        usageStats = AiUsageStore.setQuota(context, config.providerId, q)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(lbl, color = if (isCurQ) Color.White else textPrimary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 官方控制台一键查看入口
                val consoleUrl = when (config.provider) {
                    AiProvider.DOUBAO -> "https://console.volcengine.com/ark"
                    AiProvider.DEEPSEEK -> "https://platform.deepseek.com/usage"
                    AiProvider.QWEN -> "https://bailian.console.aliyun.com/"
                    AiProvider.CUSTOM -> ""
                }
                if (consoleUrl.isNotBlank()) {
                    Text(
                        text = if (config.provider == AiProvider.DEEPSEEK) "打开官方控制台核对账单 →" else "说明：${config.provider.label} 不开放余额查询接口，点此打开官方控制台 →",
                        color = textSecondary,
                        fontSize = 9.sp,
                        modifier = Modifier.clickable {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(consoleUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        }
                    )
                }
            }

            // 回声消除与连续对话设置
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("回声消除与连续对话", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AiToggleRow(
                    title = "连续自然对话",
                    subtitle = "AI 播完自动停顿 0.35s 续听，说“退下/再见”结束",
                    checked = config.continuousMode,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(continuousMode = checked)
                    AiConfigStore.save(context, config)
                }
                AiToggleRow(
                    title = "硬件 AEC 回声消除",
                    subtitle = "启用通话声道 + DSP 抵消车内多喇叭回声",
                    checked = config.aecEnabled,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(aecEnabled = checked)
                    AiConfigStore.save(context, config)
                }
                AiToggleRow(
                    title = "极速秒回（关闭深度思考）",
                    subtitle = "豆包 Seed-2.2 推荐开启，响应更快更省钱",
                    checked = config.fastNoThinking,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(fastNoThinking = checked)
                    AiConfigStore.save(context, config)
                }
                AiToggleRow(
                    title = "播报中开口随时打断",
                    subtitle = "AI 说话时直接大声开口可立即静音并听你说",
                    checked = config.bargeInEnabled,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(bargeInEnabled = checked)
                    AiConfigStore.save(context, config)
                }
                AiToggleRow(
                    title = "自动语音朗读 AI 回复",
                    subtitle = "手机端走系统 TTS，车机端走车载语音",
                    checked = config.autoSpeakReply,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(autoSpeakReply = checked)
                    AiConfigStore.save(context, config)
                }
                AiToggleRow(
                    title = "允许 AI 控制车辆与导航",
                    subtitle = "空调、座椅通风加热、副驾屏、仪表投射、高德导航",
                    checked = config.carControlEnabled,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { checked ->
                    config = config.copy(carControlEnabled = checked)
                    AiConfigStore.save(context, config)
                }

                Text("补充提示词 / 人设（可选）", color = textSecondary, fontSize = 10.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgPanel)
                        .border(1.dp, border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    BasicTextField(
                        value = config.customPrompt,
                        onValueChange = { v ->
                            config = config.copy(customPrompt = v)
                            AiConfigStore.save(context, config)
                        },
                        maxLines = 2,
                        textStyle = TextStyle(color = textPrimary, fontSize = 11.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (config.customPrompt.isEmpty()) {
                                Text("例如：语气风趣简洁，像老朋友一样聊天", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                            }
                            inner()
                        }
                    )
                }
            }

            // 方向盘快捷键绑定入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentSoft)
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .bubbleClickable { onJumpKeyMapping() }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("绑定方向盘快捷键一键唤醒", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Text("在「系统设置 → 方向盘按键映射」选择「唤醒 AI 语音助手」", color = textSecondary, fontSize = 9.5.sp)
                }
                Text("去设置 →", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }

    val chatPane: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(20.dp))
                .background(bgPanel)
                .border(1.dp, border, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 对话标题栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isListening -> Color(0xFFEF4444)
                                    isSpeaking -> Color(0xFF22C55E)
                                    isSending -> Color(0xFFF59E0B)
                                    config.apiKey.isNotBlank() -> Color(0xFF22C55E)
                                    else -> textSecondary.copy(alpha = 0.5f)
                                }
                            )
                    )
                    Text(
                        "${config.provider.label} · $voiceStatusHint",
                        color = textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { endContinuousSession("已静音待机") }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("停止", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                messages = listOf(
                                    AiChatMessage(
                                        id = System.currentTimeMillis(),
                                        isUser = false,
                                        content = "对话已清空，随时可以开启连续语音对话或打字找我。"
                                    )
                                )
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("清空", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 已保存配置快捷切换栏（聊天框上方一键切换不同秘钥/模型）
            if (savedProfiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("配置:", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    savedProfiles.forEach { prof ->
                        val isActive = prof.id == activeProfileId && config.apiKey.trim() == prof.apiKey.trim() && config.model.trim() == prof.model.trim()
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isActive) accent else bgCard)
                                .border(1.dp, if (isActive) accent else border, RoundedCornerShape(999.dp))
                                .bubbleClickable { applySavedProfile(prof) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = prof.name,
                                color = if (isActive) Color.White else textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "×",
                                color = if (isActive) Color.White.copy(alpha = 0.8f) else textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    savedProfiles = AiProfileStore.removeProfile(context, prof.id)
                                    activeProfileId = AiProfileStore.getActiveId(context)
                                    CockpitBannerBus.show("已删除配置「${prof.name}」")
                                }
                            )
                        }
                    }
                }
            }

            // 聊天记录区
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard.copy(alpha = 0.55f))
                    .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (msg.isUser) accent else bgPanel)
                                .border(
                                    1.dp,
                                    if (msg.isUser) accent else border,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = msg.content,
                                color = if (msg.isUser) Color.White else textPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                            if (!msg.actionNote.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x2222C55E))
                                        .border(1.dp, Color(0x6622C55E), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "⚡ ${msg.actionNote}",
                                        color = Color(0xFF16A34A),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    msg.timeText,
                                    color = if (msg.isUser) Color.White.copy(alpha = 0.7f) else textSecondary.copy(alpha = 0.7f),
                                    fontSize = 9.sp
                                )
                                if (!msg.isUser) {
                                    Text(
                                        "🔊 朗读",
                                        color = accent,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .padding(start = 10.dp)
                                            .clickable { onSpeakTextWithCallback(msg.content, false, null) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 快捷指令条
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("查一下胎压和剩余续航", "关闭副驾屏", "主驾座椅通风开2档", "帮我导航回家", "空调调到23度").forEach { quick ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { sendUserMessage(quick, fromVoice = false) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(quick, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 底部输入栏（连续语音 / 打断 + 文本输入 + 发送）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeRed = isListening || continuousActive
                val btnLabel = when {
                    isSpeaking && continuousActive -> "⚡ 打断说话"
                    isListening -> "■ 结束对话"
                    continuousActive -> "■ 结束连续"
                    config.continuousMode -> "🎤 连续对话"
                    else -> "🎤 语音说话"
                }
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (activeRed) Color(0xFFEF4444) else accentSoft)
                        .border(1.dp, if (activeRed) Color(0xFFEF4444) else accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .bubbleClickable { toggleVoiceButton() }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        btnLabel,
                        color = if (activeRed) Color.White else accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        textStyle = TextStyle(color = textPrimary, fontSize = 12.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (inputText.isEmpty()) {
                                Text("输入问题或车控指令，发送后自动语音播报...", color = textSecondary.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isSending || inputText.isBlank()) accent.copy(alpha = 0.45f) else accent)
                        .bubbleClickable { sendUserMessage(inputText, fromVoice = false) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isSending) "思考中" else "发送",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }

    if (isCompact) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            chatPane(Modifier.fillMaxWidth().height(420.dp))
            configPane(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            configPane(Modifier.weight(0.43f).fillMaxHeight())
            chatPane(Modifier.weight(0.57f).fillMaxHeight())
        }
    }
}

@Composable
private fun AiToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Text(title, color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = textSecondary, fontSize = 9.5.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AiStatusPill(
    label: String,
    ok: Boolean,
    onClick: (() -> Unit)? = null
) {
    val bg = if (ok) Color(0x2222C55E) else Color(0x22F59E0B)
    val fg = if (ok) Color(0xFF16A34A) else Color(0xFFD97706)
    val mod = Modifier
        .clip(RoundedCornerShape(999.dp))
        .background(bg)
        .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
        .then(if (onClick != null) Modifier.bubbleClickable { onClick() } else Modifier)
        .padding(horizontal = 9.dp, vertical = 4.dp)
    Box(modifier = mod) {
        Text(
            text = (if (ok) "● " else "○ ") + label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
