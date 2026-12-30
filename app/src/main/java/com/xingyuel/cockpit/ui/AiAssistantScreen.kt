package com.xingyuel.cockpit.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.xingyuel.cockpit.ai.AiModelPresets
import com.xingyuel.cockpit.ai.AiProfileStore
import com.xingyuel.cockpit.ai.AiProvider
import com.xingyuel.cockpit.ai.AiSavedProfile
import com.xingyuel.cockpit.ai.AiUsageStore
import com.xingyuel.cockpit.ai.CarApiKnowledgeStore
import com.xingyuel.cockpit.ai.CloudAsrClient
import com.xingyuel.cockpit.ai.DoubaoRealtimeConfig
import com.xingyuel.cockpit.ai.DoubaoRealtimeConfigStore
import com.xingyuel.cockpit.ai.AiVoiceSessionManager
import com.xingyuel.cockpit.ai.DoubaoRealtimeCallManager
import com.xingyuel.cockpit.ai.DoubaoRealtimeVoiceClient
import com.xingyuel.cockpit.ai.RealtimeCallState
import com.xingyuel.cockpit.ai.CloudAsrConfig
import com.xingyuel.cockpit.ai.CloudAsrConfigStore
import com.xingyuel.cockpit.ai.MicVadRecorder
import com.xingyuel.cockpit.ai.VoiceAecEngine
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val STOP_DIALOG_KEYWORDS = listOf("退下", "结束对话", "停止对话", "关闭助手", "再见", "拜拜")

/**
 * V15.36.0 Binz 内置 AI 语音助手（全宽聊天优先 + 可折叠配置抽屉）
 * - 默认全宽清爽聊天主界面，顶部一键切换多组已保存配置，右侧点「⚙ 设置」展开/收起配置面板
 * - 展开面板内分 3 个清晰标签：「密钥与模型」 / 「Token 额度」 / 「功能与按键」
 * - 首次未填 API Key 时自动展开「密钥与模型」，填好后默认收起，省空间又利落
 */
data class AiCommandBatchResult(
    val summary: String? = null,
    val toolFeedback: String? = null
)

@Composable
fun AiAssistantScreen(
    snapshot: VehicleSnapshot,
    voiceTriggerToken: Int,
    onSpeakTextWithCallback: (text: String, useCommAudio: Boolean, onDone: (() -> Unit)?) -> Boolean,
    onStopSpeaking: () -> Unit,
    onExecuteCarCommands: suspend (List<String>) -> AiCommandBatchResult,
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

    // 启动时若存在已激活的保存配置，强制以该配置为准，避免同服务商多配置被覆盖串用
    LaunchedEffect(Unit) {
        val activeProf = savedProfiles.firstOrNull { it.id == activeProfileId }
            ?: savedProfiles.firstOrNull()
        if (activeProf != null) {
            activeProfileId = activeProf.id
            AiProfileStore.setActiveId(context, activeProf.id)
            if (config.providerId != activeProf.providerId ||
                config.apiKey.trim() != activeProf.apiKey.trim() ||
                config.endpointUrl.trim() != activeProf.endpointUrl.trim() ||
                config.model.trim() != activeProf.model.trim()
            ) {
                val synced = config.copy(
                    providerId = activeProf.providerId,
                    apiKey = activeProf.apiKey,
                    endpointUrl = activeProf.endpointUrl,
                    model = activeProf.model
                )
                config = synced
                AiConfigStore.save(context, synced)
                usageStats = AiUsageStore.load(context, activeProf.providerId)
            }
        }
    }

    // 折叠面板控制：有 API Key 时默认收起保持全屏聊天清爽；未填 Key 时默认展开方便首次配置
    var settingsExpanded by remember { mutableStateOf(config.apiKey.isBlank()) }
    var signupGuideTarget by remember { mutableStateOf<AiSignupTarget?>(null) }
    var settingsTab by remember { mutableIntStateOf(0) } // 0=密钥与模型, 1=Token额度, 2=功能与按键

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
    val speechAvailable = remember(context) {
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    LaunchedEffect(context) {
        AiVoiceSessionManager.ensureLoaded(context)
    }
    val messages by AiVoiceSessionManager.messages.collectAsState()
    LaunchedEffect(continuousActive, isListening, voiceStatusHint) {
        AiVoiceSessionManager.setContinuousActive(continuousActive, voiceStatusHint)
        AiVoiceSessionManager.setListening(isListening, voiceStatusHint)
    }
    // V15.77 豆包端到端实时语音通话（WebSocket 全双工音频流，官方 JSON Duplex 协议）
    var rtConfig by remember { mutableStateOf(DoubaoRealtimeConfigStore.load(context)) }
    val rtCallState by DoubaoRealtimeCallManager.callState.collectAsState()
    val rtStatusHint by DoubaoRealtimeCallManager.statusHint.collectAsState()
    LaunchedEffect(rtCallState, rtStatusHint) {
        if (rtCallState == RealtimeCallState.CONNECTING || rtCallState == RealtimeCallState.ACTIVE) {
            voiceStatusHint = rtStatusHint
        }
    }
    DisposableEffect(Unit) {
        DoubaoRealtimeCallManager.bindUiCallbacks(
            onUserTranscript = { txt ->
                if (txt.isNotBlank()) {
                    AiVoiceSessionManager.appendMessage(
                        context,
                        AiChatMessage(
                            id = System.currentTimeMillis(),
                            isUser = true,
                            content = txt
                        )
                    )
                }
            },
            onAssistantText = { txt ->
                if (txt.isNotBlank()) {
                    AiVoiceSessionManager.appendMessage(
                        context,
                        AiChatMessage(
                            id = System.currentTimeMillis() + 1L,
                            isUser = false,
                            content = txt
                        )
                    )
                }
            },
            onError = { err ->
                CockpitBannerBus.show(err, CockpitBannerTone.ERROR)
            }
        )
        // 切换其他标签页时不挂断实时通话，仅解绑界面气泡回调
        onDispose {
            DoubaoRealtimeCallManager.unbindUiCallbacks()
        }
    }
    val listState = rememberLazyListState()
    var recognizerRef by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var listenSessionGen by remember { mutableIntStateOf(0) }
    var permRetryUsed by remember { mutableStateOf(false) }
    var asrConfig by remember { mutableStateOf(CloudAsrConfigStore.load(context)) }
    val vadRecorder = remember(context) { MicVadRecorder(context) }
    var knowledgeCount by remember { mutableIntStateOf(CarApiKnowledgeStore.loadAll(context).size) }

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

    fun endContinuousSession(reason: String = "待机中") {
        listenSessionGen++
        continuousActive = false
        consecutiveSilenceCount = 0
        permRetryUsed = false
        isSpeaking = false
        isListening = false
        vadRecorder.stop()
        aecEngine.stopBargeInMonitor()
        aecEngine.exitCommunicationMode()
        onStopSpeaking()
        val old = recognizerRef
        recognizerRef = null
        runCatching {
            old?.stopListening()
            old?.cancel()
            old?.destroy()
        }
        voiceStatusHint = reason
    }

    SideEffect {
        AiVoiceSessionManager.globalStopContinuousCallback = {
            endContinuousSession("已关闭连续对话")
        }
    }

    lateinit var startVoiceInputNow: () -> Unit
    lateinit var requestMicPermission: () -> Unit

    fun sendUserMessage(rawText: String, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isBlank() || isSending) return
        // V15.88 全局语音/文本指令拦截（打开实时通话 / 挂断 / 切回连续对话 / 切页面），并执行严格互斥
        val globalIntent = AiVoiceSessionManager.parseGlobalIntent(text)
        if (globalIntent == AiVoiceSessionManager.GlobalVoiceIntent.OpenRealtimeCall) {
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text))
            inputText = ""
            if (!rtConfig.isConfigured) {
                settingsTab = 3
                settingsExpanded = true
                AiVoiceSessionManager.appendMessage(
                    context,
                    AiChatMessage(id = System.currentTimeMillis() + 1L, isUser = false, content = "还没有配置豆包实时语音 API Key，已为你打开配置页。")
                )
            } else if (!micGranted) {
                requestMicPermission()
            } else {
                val ok = DoubaoRealtimeCallManager.start(rtConfig, context)
                if (ok) {
                    endContinuousSession("已切换至实时通话")
                    AiVoiceSessionManager.appendMessage(
                        context,
                        AiChatMessage(id = System.currentTimeMillis() + 1L, isUser = false, content = "已开启实时通话，并自动关闭连续对话模式。", actionNote = "实时通话已接通 · 互斥切换")
                    )
                }
            }
            return
        } else if (globalIntent == AiVoiceSessionManager.GlobalVoiceIntent.HangupRealtimeCall) {
            DoubaoRealtimeCallManager.stop()
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text))
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis() + 1L, isUser = false, content = "已为你挂断实时通话。", actionNote = "已挂断"))
            inputText = ""
            return
        } else if (globalIntent == AiVoiceSessionManager.GlobalVoiceIntent.StopContinuous) {
            endContinuousSession("已关闭连续对话")
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text))
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis() + 1L, isUser = false, content = "已关闭连续对话模式。"))
            inputText = ""
            return
        } else if (globalIntent is AiVoiceSessionManager.GlobalVoiceIntent.OpenTab && fromVoice) {
            AiVoiceSessionManager.dispatchGlobalIntentIfMatched(text)
            AiVoiceSessionManager.appendMessage(context, AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text, actionNote = "已切换页面"))
            inputText = ""
            return
        }
        val wantsStop = STOP_DIALOG_KEYWORDS.any { text.contains(it) }
        val userMsg = AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text)
        val historyBefore = messages
        AiVoiceSessionManager.appendMessage(context, userMsg)
        inputText = ""
        isSending = true
        consecutiveSilenceCount = 0
        voiceStatusHint = "AI 思考中..."

        scope.launch {
            var workingHistory = historyBefore
            var nextPrompt = text
            var round = 0
            val maxRounds = 3
            var finalSpeakText = ""
            var lastOk = false

            while (round < maxRounds) {
                round++
                voiceStatusHint = if (round == 1) "AI 思考中..." else "分析车机回传数据（第${round}轮）..."
                val knowledgeBlock = CarApiKnowledgeStore.buildPromptSummary(context)
                val res = AiAssistantClient.sendChat(config, workingHistory, nextPrompt, snapshot, knowledgeBlock)
                if (res.isFailure) {
                    val errMsg = res.exceptionOrNull()?.message ?: "请求失败，请检查网络或 API Key"
                    AiVoiceSessionManager.appendMessage(context, AiChatMessage(
                        id = System.currentTimeMillis() + round,
                        isUser = false,
                        content = "调用失败：$errMsg"
                    ))
                    continuousActive = false
                    aecEngine.stopBargeInMonitor()
                    aecEngine.exitCommunicationMode()
                    voiceStatusHint = "调用失败"
                    break
                }
                val reply = res.getOrThrow()
                lastOk = true
                if (reply.usage.totalTokens > 0) {
                    usageStats = AiUsageStore.recordTurn(context, config.providerId, reply.usage)
                }
                val cmdResult = if (reply.commands.isNotEmpty() && config.carControlEnabled) {
                    voiceStatusHint = "正在执行车机指令与检测..."
                    val r = onExecuteCarCommands(reply.commands)
                    knowledgeCount = CarApiKnowledgeStore.loadAll(context).size
                    r
                } else {
                    AiCommandBatchResult()
                }
                val aiMsg = AiChatMessage(
                    id = System.currentTimeMillis() + round,
                    isUser = false,
                    content = reply.displayText,
                    actionNote = cmdResult.summary
                )
                AiVoiceSessionManager.appendMessage(context, aiMsg)
                finalSpeakText = reply.displayText

                val fb = cmdResult.toolFeedback
                if (fb.isNullOrBlank() || round >= maxRounds) {
                    break
                }
                workingHistory = workingHistory + AiChatMessage(
                    id = System.currentTimeMillis() + round * 10L,
                    isUser = true,
                    content = nextPrompt
                ) + aiMsg
                nextPrompt = "【系统自动回传执行结果】\n$fb\n请直接根据真实车机输出用简洁中文总结；若需进一步排查可继续输出诊断标签。"
            }

            isSending = false
            if (lastOk && finalSpeakText.isNotBlank()) {
                if (wantsStop) continuousActive = false

                if (config.autoSpeakReply) {
                    val useCommAec = config.aecEnabled && (continuousActive || fromVoice)
                    if (useCommAec) aecEngine.enterCommunicationMode()
                    isSpeaking = true
                    voiceStatusHint = if (useCommAec && config.bargeInEnabled) {
                        "播报中（AEC 防回声 · 开口可打断）"
                    } else {
                        "正在语音播报..."
                    }

                    val spokenOk = onSpeakTextWithCallback(finalSpeakText, useCommAec) {
                        aecEngine.stopBargeInMonitor()
                        aecEngine.exitCommunicationMode()
                        isSpeaking = false
                        if (continuousActive && config.continuousMode && !wantsStop) {
                            voiceStatusHint = "播报完毕，准备继续聆听..."
                            scope.launch {
                                delay(420L)
                                if (continuousActive && !isSending && !isListening && !isSpeaking) {
                                    startVoiceInputNow()
                                }
                            }
                        } else {
                            voiceStatusHint = if (wantsStop) "对话已结束" else "回复完成"
                        }
                    }

                    if (spokenOk && continuousActive && config.aecEnabled && config.bargeInEnabled && !wantsStop) {
                        aecEngine.startBargeInMonitor(enableAec = true) {
                            if (isSpeaking) {
                                isSpeaking = false
                                aecEngine.stopBargeInMonitor()
                                aecEngine.exitCommunicationMode()
                                onStopSpeaking()
                                voiceStatusHint = "已打断播报，请说..."
                                scope.launch {
                                    delay(260L)
                                    if (continuousActive && !isListening && !isSending) startVoiceInputNow()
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
            }
        }
    }

    startVoiceInputNow = {
        val grantedNow = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        micGranted = grantedNow
        if (!grantedNow) {
            continuousActive = false
            aecEngine.stopBargeInMonitor()
            aecEngine.exitCommunicationMode()
            voiceStatusHint = "缺少麦克风权限，请先授权"
            requestMicPermission()
        } else if (asrConfig.isReady) {
            // 优先使用直连麦克风 AudioRecord + VAD + 云端免费 SenseVoiceSmall（星越 L 原生可用）
            val myGen = ++listenSessionGen
            vadRecorder.stop()
            aecEngine.stopBargeInMonitor()
            aecEngine.exitCommunicationMode()
            onStopSpeaking()
            isSpeaking = false
            runCatching {
                val old = recognizerRef
                recognizerRef = null
                old?.cancel()
                old?.destroy()
            }
            if (config.aecEnabled) {
                aecEngine.enterCommunicationMode()
            }
            vadRecorder.start(
                enableAec = config.aecEnabled,
                onListeningStarted = {
                    if (myGen != listenSessionGen) return@start
                    isListening = true
                    voiceStatusHint = if (continuousActive) "免提连续聆听中，请说话..." else "正在聆听，请说话..."
                },
                onSpeechDetected = {
                    if (myGen != listenSessionGen) return@start
                    voiceStatusHint = "已检测到说话，说完停顿自动发送..."
                },
                onUtteranceCaptured = { wavBytes ->
                    if (myGen != listenSessionGen) return@start
                    isListening = false
                    aecEngine.exitCommunicationMode()
                    voiceStatusHint = "云端识别文字中..."
                    scope.launch {
                        val asrRes = CloudAsrClient.transcribe(asrConfig, wavBytes)
                        if (myGen != listenSessionGen) return@launch
                        asrRes.onSuccess { text ->
                            val clean = text.trim()
                            if (clean.isNotBlank()) {
                                consecutiveSilenceCount = 0
                                sendUserMessage(clean, fromVoice = true)
                            } else if (continuousActive && config.continuousMode) {
                                consecutiveSilenceCount++
                                if (consecutiveSilenceCount >= 3) {
                                    endContinuousSession("长时间未检测到说话，已暂停")
                                } else {
                                    voiceStatusHint = "没听清，继续聆听中..."
                                    delay(250L)
                                    if (myGen == listenSessionGen && continuousActive && !isSending) startVoiceInputNow()
                                }
                            } else {
                                voiceStatusHint = "未听清语音，请重试"
                            }
                        }.onFailure { err ->
                            endContinuousSession("语音识别失败")
                            CockpitBannerBus.show(err.message ?: "云端语音识别失败", CockpitBannerTone.ERROR)
                        }
                    }
                },
                onSilenceTimeout = {
                    if (myGen != listenSessionGen) return@start
                    isListening = false
                    aecEngine.exitCommunicationMode()
                    if (continuousActive && config.continuousMode) {
                        consecutiveSilenceCount++
                        if (consecutiveSilenceCount >= 2) {
                            endContinuousSession("未检测到说话，已回到待机")
                        } else {
                            voiceStatusHint = "等待你开口说话..."
                            scope.launch {
                                delay(220L)
                                if (myGen == listenSessionGen && continuousActive && !isSending) startVoiceInputNow()
                            }
                        }
                    } else {
                        voiceStatusHint = "未检测到说话，已取消"
                    }
                },
                onError = { msg ->
                    if (myGen != listenSessionGen) return@start
                    isListening = false
                    aecEngine.exitCommunicationMode()
                    endContinuousSession(msg)
                    CockpitBannerBus.show(msg, CockpitBannerTone.ERROR)
                }
            )
        } else if (!speechAvailable) {
            continuousActive = false
            aecEngine.stopBargeInMonitor()
            aecEngine.exitCommunicationMode()
            voiceStatusHint = "未配置语音识别 Key（设置→功能与按键）"
            CockpitBannerBus.show("请先在「⚙ 设置 → 功能与按键」填入免费语音识别 Key 开启免提连续对话", CockpitBannerTone.INFO)
        } else {
            val myGen = ++listenSessionGen
            // 关键修复：启动系统 SpeechRecognizer 前必须释放 AudioRecord 并退出 MODE_IN_COMMUNICATION，
            // 否则小米 HyperOS / Android 12+ 会拦截跨进程语音识别并返回 ERROR_INSUFFICIENT_PERMISSIONS(9) 无限闪烁！
            aecEngine.stopBargeInMonitor()
            aecEngine.exitCommunicationMode()
            onStopSpeaking()
            isSpeaking = false
            runCatching {
                val old = recognizerRef
                recognizerRef = null
                old?.cancel()
                old?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (myGen != listenSessionGen) return
                        permRetryUsed = false
                        isListening = true
                        voiceStatusHint = if (continuousActive) "连续对话聆听中，请说话..." else "正在聆听，请说话..."
                    }
                    override fun onBeginningOfSpeech() {
                        if (myGen != listenSessionGen) return
                        voiceStatusHint = "已检测到说话..."
                    }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        if (myGen != listenSessionGen) return
                        voiceStatusHint = "识别转换中..."
                    }
                    override fun onError(error: Int) {
                        if (myGen != listenSessionGen) return
                        isListening = false
                        val isSilentErr = error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        if (continuousActive && config.continuousMode && isSilentErr) {
                            consecutiveSilenceCount++
                            if (consecutiveSilenceCount < 3) {
                                voiceStatusHint = "没听清，继续聆听中..."
                                scope.launch {
                                    delay(450L)
                                    if (myGen == listenSessionGen && continuousActive && !isSending && !isListening && !isSpeaking) {
                                        startVoiceInputNow()
                                    }
                                }
                                return
                            } else {
                                endContinuousSession("长时间未说话，已自动休眠")
                                return
                            }
                        }
                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && micGranted && !permRetryUsed) {
                            // 刚退出通话模式麦克风可能尚未完全释放，退避重试一次
                            permRetryUsed = true
                            voiceStatusHint = "释放麦克风中，正在重试..."
                            aecEngine.stopBargeInMonitor()
                            aecEngine.exitCommunicationMode()
                            scope.launch {
                                delay(380L)
                                if (myGen == listenSessionGen && continuousActive && !isSending && !isListening && !isSpeaking) {
                                    startVoiceInputNow()
                                }
                            }
                            return
                        }
                        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && continuousActive && !permRetryUsed) {
                            permRetryUsed = true
                            scope.launch {
                                delay(450L)
                                if (myGen == listenSessionGen && continuousActive && !isSending && !isListening && !isSpeaking) {
                                    startVoiceInputNow()
                                }
                            }
                            return
                        }
                        val reason = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "没听清，请再说一次"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "说话超时"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络异常"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                if (micGranted) "系统语音服务拦截/被占用，请检查系统语音识别权限"
                                else "缺少麦克风权限"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音服务繁忙，请稍后再试"
                            SpeechRecognizer.ERROR_AUDIO -> "麦克风被占用，请重试"
                            else -> "语音识别中断 ($error)"
                        }
                        continuousActive = false
                        permRetryUsed = false
                        aecEngine.exitCommunicationMode()
                        voiceStatusHint = reason
                    }
                    override fun onResults(results: Bundle?) {
                        if (myGen != listenSessionGen) return
                        isListening = false
                        permRetryUsed = false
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
                            if (consecutiveSilenceCount < 3) {
                                scope.launch {
                                    delay(360L)
                                    if (myGen == listenSessionGen && continuousActive && !isSending && !isListening) startVoiceInputNow()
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
                        if (myGen != listenSessionGen) return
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
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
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

    requestMicPermission = {
        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun toggleVoiceButton() {
        // V15.76 清晰可预期的按键逻辑：说话/播报/连续对话中再点一次，永远立即干净停止（不再死循环重听）
        if (isSpeaking) {
            isSpeaking = false
            aecEngine.stopBargeInMonitor()
            aecEngine.exitCommunicationMode()
            onStopSpeaking()
            if (continuousActive) {
                endContinuousSession("已停止播报并结束连续对话")
            } else {
                voiceStatusHint = "已停止播报"
            }
            return
        }
        if (isListening || continuousActive) {
            endContinuousSession("已结束语音对话")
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

    LaunchedEffect(voiceTriggerToken) {
        if (voiceTriggerToken > 0) {
            if (micGranted && (asrConfig.isReady || speechAvailable)) {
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

    var showModelPopup by remember { mutableStateOf(false) }
    var modelPopupToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(showModelPopup, modelPopupToken) {
        if (showModelPopup) {
            delay(3500L)
            showModelPopup = false
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            vadRecorder.stop()
            aecEngine.release()
            runCatching { recognizerRef?.destroy() }
            recognizerRef = null
        }
    }

    // ── 主体布局：全宽聊天优先 + 弹窗设置 + 底部悬浮切换模型条 ──
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. 顶部状态栏 + 展开/收起设置按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f).padding(end = 6.dp)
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
                val activeProfile = savedProfiles.firstOrNull { it.id == activeProfileId }
                val activeProfileDirty = activeProfile != null && (
                    config.providerId != activeProfile.providerId ||
                        config.apiKey.trim() != activeProfile.apiKey.trim() ||
                        config.endpointUrl.trim() != activeProfile.endpointUrl.trim() ||
                        config.model.trim() != activeProfile.model.trim()
                    )
                val headerLabel = when {
                    activeProfile != null && activeProfileDirty -> "${activeProfile.name}(未保存)"
                    activeProfile != null -> activeProfile.name
                    else -> config.provider.label
                }
                Text(
                    "$headerLabel · $voiceStatusHint",
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {

                // V15.76 顶栏一键静音/自动播报切换（不用钻进设置里找）
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (config.autoSpeakReply) accentSoft else bgCard)
                        .border(1.dp, if (config.autoSpeakReply) accent.copy(alpha = 0.5f) else border, RoundedCornerShape(999.dp))
                        .bubbleClickable {
                            val next = !config.autoSpeakReply
                            config = config.copy(autoSpeakReply = next)
                            AiConfigStore.save(context, config)
                            if (!next && isSpeaking) {
                                isSpeaking = false
                                aecEngine.stopBargeInMonitor()
                                aecEngine.exitCommunicationMode()
                                onStopSpeaking()
                            }
                            CockpitBannerBus.show(if (next) "已开启回复自动语音播报" else "已静音（仍可点气泡右下角「朗读」）")
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (config.autoSpeakReply) "🔊 播报" else "🔇 静音",
                        color = if (config.autoSpeakReply) accent else textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (settingsExpanded) accent else accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .bubbleClickable { settingsExpanded = !settingsExpanded }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (settingsExpanded) "关闭设置" else "⚙ 设置",
                        color = if (settingsExpanded) Color.White else accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable { DoubaoRealtimeCallManager.stop(); endContinuousSession("已静音待机") }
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
                            AiVoiceSessionManager.clearHistory(context)
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("清空", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2. V15.88 四项必备配置就绪灯（点未配置项一键直达对应设置页）
        val llmReady = config.apiKey.isNotBlank() || savedProfiles.any { it.apiKey.isNotBlank() }
        val voiceReady = asrConfig.isReady || speechAvailable
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiStatusPill(
                label = if (llmReady) "对话模型已配置" else "对话模型待填写",
                ok = llmReady,
                onClick = { settingsTab = 0; settingsExpanded = true }
            )
            AiStatusPill(
                label = when {
                    asrConfig.isReady -> "语音识别已启用"
                    speechAvailable -> "系统识别就绪"
                    else -> "语音识别待填Key"
                },
                ok = voiceReady,
                onClick = { settingsTab = 2; settingsExpanded = true }
            )
            AiStatusPill(
                label = if (rtConfig.isConfigured) "实时通话已配置" else "实时通话待填Key",
                ok = rtConfig.isConfigured,
                onClick = { settingsTab = 3; settingsExpanded = true }
            )
            AiStatusPill(
                label = if (micGranted) "麦克风已授权" else "点此授权麦克风",
                ok = micGranted,
                onClick = if (!micGranted) { { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) } } else null
            )
        }


        // 4. 全宽聊天记录主区域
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
                            .widthIn(max = 520.dp)
                            .clip(
                                if (msg.isUser) RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
                                else RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
                            )
                            .background(
                                if (msg.isUser) Color(0xFF0284C7) else bgPanel.copy(alpha = 0.92f)
                            )
                            .border(
                                1.dp,
                                if (msg.isUser) Color(0xFF38BDF8).copy(alpha = 0.65f) else accent.copy(alpha = 0.24f),
                                if (msg.isUser) RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
                                else RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
                            )
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = msg.content,
                            color = if (msg.isUser) Color.White else textPrimary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        if (!msg.actionNote.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x2222C55E))
                                    .border(1.dp, Color(0x6622C55E), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("⚡ ${msg.actionNote}", color = Color(0xFF16A34A), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(msg.timeText, color = if (msg.isUser) Color.White.copy(alpha = 0.7f) else textSecondary.copy(alpha = 0.7f), fontSize = 9.sp)
                            if (!msg.isUser) {
                                Text(
                                    "🔊 朗读",
                                    color = accent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 10.dp).clickable { onSpeakTextWithCallback(msg.content, false, null) }
                                )
                            }
                        }
                    }
                }
            }
        }



        // 6. 底部全宽输入栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeRed = isListening || continuousActive
            val activeOrange = isSpeaking && !activeRed
            val btnBg = when {
                activeRed -> Color(0xFFEF4444)
                activeOrange -> Color(0xFFF59E0B)
                else -> accentSoft
            }
            val btnFg = if (activeRed || activeOrange) Color.White else accent
            val btnLabel = when {
                isSpeaking -> "⏹ 停播"
                isListening || continuousActive -> "■ 结束"
                else -> "🎤 说话"
            }
            // V15.88 一体化分段胶囊：未配置时提示去开通；已配置时把「🎤 说话 | 单次 / 连续」清晰框在一起
            if (!voiceReady) {
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x33F59E0B))
                        .border(1.dp, Color(0xFFD97706), RoundedCornerShape(999.dp))
                        .bubbleClickable {
                            settingsTab = 2
                            settingsExpanded = true
                            CockpitBannerBus.show("请先填写云端语音识别 Key（硅基流动免费可用）", CockpitBannerTone.INFO)
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⚡ 未配置语音 · 去开通", color = Color(0xFFFDE68A), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            } else {
                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, if (activeRed || activeOrange) btnBg else accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(btnBg)
                            .bubbleClickable {
                                if (DoubaoRealtimeCallManager.isActive) DoubaoRealtimeCallManager.stop()
                                toggleVoiceButton()
                            }
                            .padding(horizontal = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(btnLabel, color = btnFg, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                    Box(modifier = Modifier.width(1.dp).height(18.dp).background(border.copy(alpha = 0.7f)))
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (!config.continuousMode) accentSoft else Color.Transparent)
                            .bubbleClickable {
                                config = config.copy(continuousMode = false)
                                AiConfigStore.save(context, config)
                                if (continuousActive) endContinuousSession("已切回单次模式")
                                CockpitBannerBus.show("已切回单次语音模式")
                            }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("单次", color = if (!config.continuousMode) accent else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (config.continuousMode) Color(0xFFF59E0B) else Color.Transparent)
                            .bubbleClickable {
                                if (DoubaoRealtimeCallManager.isActive) DoubaoRealtimeCallManager.stop()
                                config = config.copy(continuousMode = true)
                                AiConfigStore.save(context, config)
                                CockpitBannerBus.show("已开启连续对话模式（与实时通话互斥）")
                            }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("连续", color = if (config.continuousMode) Color(0xFF1F1300) else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // V15.88 独立「实时通话」主按钮（从顶栏移至底部顺手区，与连续对话严格互斥）
            val rtActiveBottom = rtCallState == RealtimeCallState.CONNECTING || rtCallState == RealtimeCallState.ACTIVE
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        when {
                            rtActiveBottom -> Color(0xFF16A34A)
                            !rtConfig.isConfigured -> Color(0x33F59E0B)
                            else -> Color(0x2222C55E)
                        }
                    )
                    .border(
                        1.dp,
                        when {
                            rtActiveBottom -> Color(0xFF16A34A)
                            !rtConfig.isConfigured -> Color(0xFFD97706)
                            else -> Color(0xFF16A34A).copy(alpha = 0.55f)
                        },
                        RoundedCornerShape(999.dp)
                    )
                    .bubbleClickable {
                        if (rtActiveBottom) {
                            DoubaoRealtimeCallManager.stop()
                        } else if (!micGranted) {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (!rtConfig.isConfigured) {
                            settingsTab = 3
                            settingsExpanded = true
                            CockpitBannerBus.show("请先填写豆包实时语音 Key（专属语音协议）", CockpitBannerTone.INFO)
                        } else {
                            val ok = DoubaoRealtimeCallManager.start(rtConfig, context)
                            if (ok) endContinuousSession("已切换至实时通话")
                        }
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        rtCallState == RealtimeCallState.CONNECTING -> "连接中..."
                        rtCallState == RealtimeCallState.ACTIVE -> "☎ 挂断"
                        !rtConfig.isConfigured -> "📞 开通通话"
                        else -> "📞 通话"
                    },
                    color = when {
                        rtActiveBottom -> Color.White
                        !rtConfig.isConfigured -> Color(0xFFFDE68A)
                        else -> Color(0xFF4ADE80)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (showModelPopup) accent else bgCard)
                    .border(1.dp, if (showModelPopup) accent else border, RoundedCornerShape(999.dp))
                    .bubbleClickable {
                        showModelPopup = !showModelPopup
                        modelPopupToken++
                    }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                val curProfName = savedProfiles.firstOrNull { it.id == activeProfileId }?.name ?: config.provider.label
                Text(
                    "${curProfName.take(5)} ${if (showModelPopup) "▴" else "▾"}",
                    color = if (showModelPopup) Color.White else textPrimary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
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
                Text(if (isSending) "思考中" else "发送", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }

        // V15.74 悬浮配置切换条：只显示已保存的模型配置（不再混入全部未保存的内置预设）
        val curGuide = signupGuideTarget
        if (curGuide != null) {
            AiSignupGuideOverlay(
                target = curGuide,
                bgPanel = bgPanel,
                border = border,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onDismiss = { signupGuideTarget = null }
            )
        }
        if (showModelPopup) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 66.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgPanel.copy(alpha = 0.96f))
                    .border(1.2.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (savedProfiles.isNotEmpty()) {
                    savedProfiles.forEach { prof ->
                        val isActive = prof.id == activeProfileId
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isActive) accent else bgCard)
                                .border(1.dp, if (isActive) accent else border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    applySavedProfile(prof)
                                    showModelPopup = false
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                prof.name,
                                color = if (isActive) Color.White else textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                showModelPopup = false
                                settingsExpanded = true
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "暂无已保存配置，点「设置」添加",
                            color = textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 3. 设置弹窗（应用内居中浮层，不往下挤占聊天空间）
        if (settingsExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .noRippleClickable { settingsExpanded = false },
                contentAlignment = Alignment.Center
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(if (LocalCompactLayout.current) 0.94f else 0.72f)
                    .widthIn(max = 680.dp)
                    .height(if (LocalCompactLayout.current) 420.dp else 360.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(bgPanel)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .clickable(enabled = false) {}
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI 助手设置", color = textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(999.dp))
                            .bubbleClickable { settingsExpanded = false }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("关闭", color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                // 3 个子标签页切换
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("密钥与模型", "Token 额度", "功能与按键", "实时语音").forEachIndexed { idx, label ->
                            val sel = settingsTab == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (sel) accent else bgPanel)
                                    .border(1.dp, if (sel) accent else border, RoundedCornerShape(999.dp))
                                    .bubbleClickable { settingsTab = idx }
                                    .padding(horizontal = 11.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    label,
                                    color = if (sel) Color.White else textPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    // 迷你状态灯
                    val keyReady = config.apiKey.isNotBlank()
                    Text(
                        text = if (keyReady && aecEngine.aecHardwareAvailable) "● AEC就绪" else if (keyReady) "● 已填Key" else "○ 待填Key",
                        color = if (keyReady) Color(0xFF16A34A) else Color(0xFFD97706),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // 标签页内容（固定高度下的单一纵向滚动容器，手机与车机均稳定无冲突）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    when (settingsTab) {
                        0 -> {
                            // 密钥与模型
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
                                                showKeyPlain = false
                                                val matchProf = savedProfiles.firstOrNull { it.providerId == p.id }
                                                activeProfileId = matchProf?.id ?: ""
                                                profileNameInput = ""
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            p.label,
                                            color = if (active) Color.White else textPrimary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accentSoft)
                                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            signupGuideTarget = when (config.provider) {
                                                AiProvider.DOUBAO -> AiSignupTarget.DOUBAO
                                                AiProvider.DEEPSEEK -> AiSignupTarget.DEEPSEEK
                                                AiProvider.QWEN -> AiSignupTarget.QWEN
                                                AiProvider.CUSTOM -> AiSignupTarget.CUSTOM
                                            }
                                        }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text("去申请", color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                            }

                            var keyInputDraft by remember(config.providerId, activeProfileId) { mutableStateOf("") }
                            val hasSavedKeyForProvider = config.apiKey.isNotBlank()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgPanel)
                                    .border(1.dp, if (hasSavedKeyForProvider && keyInputDraft.isEmpty()) Color(0xFF16A34A).copy(alpha = 0.45f) else border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(
                                    value = keyInputDraft,
                                    onValueChange = { v ->
                                        keyInputDraft = v
                                        if (v.isNotBlank()) {
                                            config = config.copy(apiKey = v.trim())
                                            AiConfigStore.save(context, config)
                                        }
                                    },
                                    singleLine = true,
                                    visualTransformation = if (showKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                                    textStyle = TextStyle(color = textPrimary, fontSize = 11.5.sp),
                                    cursorBrush = SolidColor(accent),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (keyInputDraft.isEmpty()) {
                                            Text(
                                                if (hasSavedKeyForProvider) "已保存 ${config.provider.label} 密钥（如需更换可直接输入新密钥）" else config.provider.keyHint,
                                                color = if (hasSavedKeyForProvider) Color(0xFF16A34A) else textSecondary.copy(alpha = 0.7f),
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        inner()
                                    }
                                )
                                if (keyInputDraft.isNotEmpty()) {
                                    Text(
                                        if (showKeyPlain) "隐藏" else "显示",
                                        color = accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 8.dp).clickable { showKeyPlain = !showKeyPlain }
                                    )
                                } else if (hasSavedKeyForProvider) {
                                    Text(
                                        "清除",
                                        color = Color(0xFFEF4444),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 8.dp).clickable {
                                            config = config.copy(apiKey = "")
                                            AiConfigStore.save(context, config)
                                            CockpitBannerBus.show("已清除当前 ${config.provider.label} 密钥")
                                        }
                                    )
                                }
                            }

                            // 快捷模型选择 + 永久添加
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("快捷选模型", color = textSecondary, fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        if (showAddModelRow) "取消添加" else "+ 永久添加模型",
                                        color = accent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { showAddModelRow = !showAddModelRow }
                                    )
                                    Text(
                                        if (showAdvancedUrl) "收起地址" else "改接口地址",
                                        color = textSecondary,
                                        fontSize = 10.sp,
                                        modifier = Modifier.clickable { showAdvancedUrl = !showAdvancedUrl }
                                    )
                                }
                            }
                            val allModels = remember(config.providerId, customModels) {
                                AiModelPresets.builtInFor(config.provider) + customModels
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                allModels.forEach { preset ->
                                    val isCur = config.model.trim() == preset.modelId
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (isCur) accentSoft else bgPanel)
                                            .border(1.dp, if (isCur) accent else border, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                val autoEp = if (config.provider == AiProvider.CUSTOM) {
                                                    AiModelPresets.recommendedEndpointForCustomModel(preset.modelId)
                                                } else null
                                                config = config.copy(
                                                    model = preset.modelId,
                                                    endpointUrl = autoEp ?: config.endpointUrl
                                                )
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
                                        // V15.43.0 移除快捷切换标签上的误触 ×，统一在设置管理区安全删除
                                    }
                                }
                            }

                            if (showAddModelRow) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.weight(1.3f).clip(RoundedCornerShape(8.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)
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
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)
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
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(accent).bubbleClickable {
                                            val cleanId = newModelId.trim()
                                            if (cleanId.isNotBlank()) {
                                                customModels = AiConfigStore.addCustomModel(context, config.providerId, cleanId, newModelLabel)
                                                config = config.copy(model = cleanId)
                                                AiConfigStore.save(context, config)
                                                newModelId = ""
                                                newModelLabel = ""
                                                showAddModelRow = false
                                                CockpitBannerBus.show("已永久添加模型：$cleanId")
                                            }
                                        }.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("添加", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            if (showAdvancedUrl) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    BasicTextField(
                                        value = config.endpointUrl,
                                        onValueChange = { v ->
                                            config = config.copy(endpointUrl = v)
                                            AiConfigStore.save(context, config)
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                        cursorBrush = SolidColor(accent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // 保存当前配置为独立预设（聊天框上方一键切换）
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 7.dp)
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
                                                Text("给配置起个名保存（如：豆包主力 / DeepSeek）", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            inner()
                                        }
                                    )
                                }
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (config.apiKey.isNotBlank()) Color(0xFF22C55E) else border).bubbleClickable {
                                        if (config.apiKey.isBlank()) {
                                            CockpitBannerBus.show("请先填入 API Key 再保存配置")
                                        } else {
                                            val (savedItem, all) = AiProfileStore.saveProfile(context, profileNameInput, config)
                                            savedProfiles = all
                                            activeProfileId = savedItem.id
                                            AiConfigStore.save(context, config)
                                            profileNameInput = ""
                                            settingsExpanded = false
                                            CockpitBannerBus.show("已保存并切换至「${savedItem.name}」")
                                        }
                                    }.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("保存并收起", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            if (savedProfiles.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("已存配置:", color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                                    savedProfiles.forEach { prof ->
                                        val isActProf = prof.id == activeProfileId
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (isActProf) accentSoft else bgPanel)
                                                .border(1.dp, if (isActProf) accent else border, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                prof.name,
                                                color = if (isActProf) accent else textPrimary,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.clickable {
                                                    applySavedProfile(prof)
                                                    profileNameInput = prof.name
                                                    CockpitBannerBus.show("已切换到「${prof.name}」")
                                                }
                                            )
                                            Text(
                                                "删除",
                                                color = Color(0xFFEF4444),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clickable {
                                                    val wasActive = prof.id == activeProfileId
                                                    savedProfiles = AiProfileStore.removeProfile(context, prof.id)
                                                    val nextId = AiProfileStore.getActiveId(context)
                                                    activeProfileId = nextId
                                                    if (wasActive) {
                                                        savedProfiles.firstOrNull { it.id == nextId }?.let { applySavedProfile(it) }
                                                    }
                                                    CockpitBannerBus.show("已删除配置「${prof.name}」")
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            // Token 额度看板
                            val remWan = String.format(Locale.US, "%.2f万", usageStats.remainingTokens / 10000.0)
                            val totWan = String.format(Locale.US, "%.0f万", usageStats.quotaTotalTokens / 10000.0)
                            val remainPct = ((1f - usageStats.usedPercent) * 100f).toInt().coerceIn(0, 100)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (usageStats.officialBalanceText.isNotBlank() && config.provider == AiProvider.DEEPSEEK) usageStats.officialBalanceText
                                    else "估算剩余 $remWan / $totWan ($remainPct%)",
                                    color = textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text("预估 ¥${String.format(Locale.US, "%.4f", usageStats.estimateCostYuan(config.provider))}", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)).background(bgPanel)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((1f - usageStats.usedPercent).coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(50))
                                        .background(if (remainPct <= 15) Color(0xFFEF4444) else if (remainPct <= 35) Color(0xFFF59E0B) else Color(0xFF22C55E))
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("上轮 ${usageStats.lastTurnTokens}", color = textSecondary, fontSize = 10.sp)
                                Text("今日 ${usageStats.todayTokens}", color = textSecondary, fontSize = 10.sp)
                                Text("累计 ${usageStats.totalTokens}", color = textSecondary, fontSize = 10.sp)
                                Text("缓存 ${usageStats.cachedTokens}", color = textSecondary, fontSize = 10.sp)
                                Text("${usageStats.requestCount}次", color = textSecondary, fontSize = 10.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (config.provider == AiProvider.DEEPSEEK) {
                                    Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(accent).bubbleClickable {
                                        if (!balanceLoading) {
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
                                    }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                        Text(if (balanceLoading) "查询中..." else "查官方余额", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                listOf(500_000L to "50万", 1_000_000L to "100万", 5_000_000L to "500万", 10_000_000L to "1000万").forEach { (q, lbl) ->
                                    val isCurQ = usageStats.quotaTotalTokens == q
                                    Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (isCurQ) accent else bgPanel).border(1.dp, if (isCurQ) accent else border, RoundedCornerShape(999.dp)).bubbleClickable {
                                        usageStats = AiUsageStore.setQuota(context, config.providerId, q)
                                    }.padding(horizontal = 9.dp, vertical = 4.dp)) {
                                        Text(lbl, color = if (isCurQ) Color.White else textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(999.dp)).bubbleClickable {
                                    usageStats = AiUsageStore.reset(context, config.providerId)
                                    CockpitBannerBus.show("已重置用量统计")
                                }.padding(horizontal = 9.dp, vertical = 4.dp)) {
                                    Text("重置", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            val consoleUrl = when (config.provider) {
                                AiProvider.DOUBAO -> "https://console.volcengine.com/ark"
                                AiProvider.DEEPSEEK -> "https://platform.deepseek.com/usage"
                                AiProvider.QWEN -> "https://bailian.console.aliyun.com/"
                                AiProvider.CUSTOM -> ""
                            }
                            if (consoleUrl.isNotBlank()) {
                                Text(
                                    "打开 ${config.provider.label} 官方控制台核对账单 →",
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(consoleUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                )
                            }
                        }

                        2 -> {
                            // 功能与按键
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AiStatusPill(label = if (micGranted) "麦克风已授权" else "点此授权麦克风", ok = micGranted, onClick = if (!micGranted) { { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) } } else null)
                                AiStatusPill(label = aecEngine.statusLabel(), ok = config.aecEnabled && aecEngine.aecHardwareAvailable)
                                AiStatusPill(
                                    label = when {
                                        asrConfig.isReady -> "云端免提语音就绪"
                                        speechAvailable -> "系统语音识别就绪"
                                        else -> "待填云端语音 Key"
                                    },
                                    ok = asrConfig.isReady || speechAvailable
                                )
                            }
                            val togglePairs = listOf(
                                listOf(
                                    Triple("连续自然对话", "播完停顿 0.35s 自动续听", config.continuousMode) to { v: Boolean -> config = config.copy(continuousMode = v); AiConfigStore.save(context, config) },
                                    Triple("硬件 AEC 回声消除", "抵消车内喇叭外放回声", config.aecEnabled) to { v: Boolean -> config = config.copy(aecEnabled = v); AiConfigStore.save(context, config) }
                                ),
                                listOf(
                                    Triple("播报中随时打断", "AI 说话时开口即静音续听", config.bargeInEnabled) to { v: Boolean -> config = config.copy(bargeInEnabled = v); AiConfigStore.save(context, config) },
                                    Triple("极速秒回", "关闭深度思考，更快更省额", config.fastNoThinking) to { v: Boolean -> config = config.copy(fastNoThinking = v); AiConfigStore.save(context, config) }
                                ),
                                listOf(
                                    Triple("自动语音朗读", "手机系统 TTS / 车机语音", config.autoSpeakReply) to { v: Boolean -> config = config.copy(autoSpeakReply = v); AiConfigStore.save(context, config) },
                                    Triple("允许控车与导航", "空调 / 座椅 / 仪表 / 高德", config.carControlEnabled) to { v: Boolean -> config = config.copy(carControlEnabled = v); AiConfigStore.save(context, config) }
                                )
                            )
                            if (LocalCompactLayout.current) {
                                togglePairs.flatten().forEach { (meta, onChg) ->
                                    Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                                        AiToggleRow(meta.first, meta.second, meta.third, textPrimary, textSecondary, accent, onChg)
                                    }
                                }
                            } else {
                                togglePairs.forEach { rowPair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rowPair.forEach { (meta, onChg) ->
                                            Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                                                AiToggleRow(meta.first, meta.second, meta.third, textPrimary, textSecondary, accent, onChg)
                                            }
                                        }
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgPanel)
                                    .border(1.dp, if (asrConfig.isReady) Color(0xFF16A34A).copy(alpha = 0.45f) else border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "免提语音识别（ASR · 解决星越 L 无系统语音）",
                                        color = textPrimary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        if (asrConfig.isReady) "● 已启用" else "○ 待填 Key · 点此申请",
                                        modifier = Modifier.clickable { signupGuideTarget = AiSignupTarget.SILICONFLOW_ASR },
                                        color = if (asrConfig.isReady) Color(0xFF16A34A) else Color(0xFFD97706),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "默认硅基流动免费 SenseVoiceSmall；填入 Key 后直连车机麦克风自动断句连续对话",
                                    color = textSecondary,
                                    fontSize = 9.5.sp
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    BasicTextField(
                                        value = asrConfig.apiKey,
                                        onValueChange = { v ->
                                            asrConfig = asrConfig.copy(apiKey = v.trim())
                                            CloudAsrConfigStore.save(context, asrConfig)
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                        cursorBrush = SolidColor(accent),
                                        modifier = Modifier.fillMaxWidth(),
                                        decorationBox = { inner ->
                                            if (asrConfig.apiKey.isEmpty()) {
                                                Text("填入硅基流动 API Key (sk-...)，免费转文字", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                                            }
                                            inner()
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bgCard)
                                            .border(1.dp, border, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                    ) {
                                        BasicTextField(
                                            value = asrConfig.endpointUrl,
                                            onValueChange = { v ->
                                                asrConfig = asrConfig.copy(endpointUrl = v.trim())
                                                CloudAsrConfigStore.save(context, asrConfig)
                                            },
                                            singleLine = true,
                                            textStyle = TextStyle(color = textSecondary, fontSize = 9.5.sp),
                                            cursorBrush = SolidColor(accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bgCard)
                                            .border(1.dp, border, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                    ) {
                                        BasicTextField(
                                            value = asrConfig.model,
                                            onValueChange = { v ->
                                                asrConfig = asrConfig.copy(model = v.trim())
                                                CloudAsrConfigStore.save(context, asrConfig)
                                            },
                                            singleLine = true,
                                            textStyle = TextStyle(color = textSecondary, fontSize = 9.5.sp),
                                            cursorBrush = SolidColor(accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgPanel)
                                    .border(1.dp, border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("实车接口经验本（已记 $knowledgeCount 条）", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                    Text("AI 实测验证后自动记住，每次对话共享", color = textSecondary, fontSize = 9.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentSoft)
                                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                val txt = CarApiKnowledgeStore.exportText(context)
                                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("car_api_knowledge", txt))
                                                CockpitBannerBus.show("已复制实车接口经验本（$knowledgeCount 条）")
                                            }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text("复制导出", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(bgCard)
                                            .border(1.dp, border, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                knowledgeCount = CarApiKnowledgeStore.resetToDefaults(context).size
                                                CockpitBannerBus.show("已恢复星越L预置接口经验本")
                                            }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text("重置", color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(accentSoft).border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp)).bubbleClickable { onJumpKeyMapping() }.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("绑定方向盘快捷键一键唤醒 AI", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("去设置 →", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bgPanel).border(1.dp, border, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                BasicTextField(
                                    value = config.customPrompt,
                                    onValueChange = { v -> config = config.copy(customPrompt = v); AiConfigStore.save(context, config) },
                                    maxLines = 2,
                                    textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                    cursorBrush = SolidColor(accent),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        if (config.customPrompt.isEmpty()) Text("补充人设提示词（可选），如：风趣简洁", color = textSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                                        inner()
                                    }
                                )
                            }
                        }

                        else -> {
                            RealtimeVoiceSettingsTab(
                                rtConfig = rtConfig,
                                onRtConfigChange = { rtConfig = it },
                                onSaveAndApply = { cfg ->
                                    rtConfig = cfg
                                    DoubaoRealtimeConfigStore.save(context, cfg)
                                },
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                bgCard = bgCard,
                                border = border,
                                accent = accent
                            )
                        }
                }
            }
                    }
                }
        }

    }
}

@Composable
private fun RealtimeVoiceSettingsTab(
    rtConfig: DoubaoRealtimeConfig,
    onRtConfigChange: (DoubaoRealtimeConfig) -> Unit,
    onSaveAndApply: (DoubaoRealtimeConfig) -> Unit,
    textPrimary: Color,
    textSecondary: Color,
    bgCard: Color,
    border: Color,
    accent: Color
) {
    var showProSettings by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    val voices = DoubaoRealtimeConfig.OFFICIAL_VOICES

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        // 小白模式标题 + 专业模式切换胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("豆包实时语音（电话模式）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                Text("填好 Key、点选音色，顶栏点「📞 实时通话」就能开聊", color = textSecondary, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (showProSettings) accent else bgCard)
                    .border(1.dp, if (showProSettings) accent else border, RoundedCornerShape(50))
                    .bubbleClickable { showProSettings = !showProSettings }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    if (showProSettings) "收起专业 ▴" else "专业设置 ▾",
                    color = if (showProSettings) Color.White else textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // API Key（带显示/隐藏保护）
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("API Key（火山实时语音钥匙）", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (showApiKey) "隐藏" else "显示",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.bubbleClickable { showApiKey = !showApiKey }
                )
            }
            RtConfigInputField(
                label = "",
                value = rtConfig.apiKey,
                hint = "粘贴你的 API Key",
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                bgCard = bgCard,
                border = border,
                accent = accent,
                maskText = !showApiKey
            ) {
                onRtConfigChange(rtConfig.copy(apiKey = it))
            }
        }

        // 一键点选官方 5 大音色（小白模式，不用手打英文 ID）
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val activeLabel = voices.firstOrNull { it.id == rtConfig.speaker }?.label ?: "自定义音色"
            Text("选择音色（当前：$activeLabel）", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                voices.forEach { v ->
                    val sel = rtConfig.speaker == v.id
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) accent else bgCard)
                            .border(1.dp, if (sel) accent else border, RoundedCornerShape(12.dp))
                            .bubbleClickable {
                                val updated = rtConfig.copy(speaker = v.id)
                                onSaveAndApply(updated)
                                CockpitBannerBus.show("已切换音色：${v.label}（重连通话生效）", CockpitBannerTone.INFO)
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(v.label, color = if (sel) Color.White else textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        Text(v.desc, color = if (sel) Color.White.copy(alpha = 0.85f) else textSecondary, fontSize = 8.5.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 官方常用功能一键开关（2x2）
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RtQuickTogglePill(
                label = if (rtConfig.enableMusic) "🎵 允许唱歌：开" else "🎵 允许唱歌：关",
                active = rtConfig.enableMusic,
                activeColor = Color(0xFFEC4899),
                bgCard = bgCard,
                border = border,
                textSecondary = textSecondary,
                modifier = Modifier.weight(1f)
            ) {
                val updated = rtConfig.copy(enableMusic = !rtConfig.enableMusic)
                onSaveAndApply(updated)
                CockpitBannerBus.show(
                    if (updated.enableMusic) "已开启唱歌功能（重连通话生效）" else "已关闭唱歌功能",
                    CockpitBannerTone.INFO
                )
            }
            RtQuickTogglePill(
                label = if (rtConfig.enableLoudnessNorm) "✓ 音量均衡：开" else "音量均衡：关",
                active = rtConfig.enableLoudnessNorm,
                activeColor = Color(0xFF16A34A),
                bgCard = bgCard,
                border = border,
                textSecondary = textSecondary,
                modifier = Modifier.weight(1f)
            ) {
                val updated = rtConfig.copy(enableLoudnessNorm = !rtConfig.enableLoudnessNorm)
                onSaveAndApply(updated)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RtQuickTogglePill(
                label = if (rtConfig.hardwareAecEnabled) "✓ 回声消除：开" else "回声消除：关",
                active = rtConfig.hardwareAecEnabled,
                activeColor = Color(0xFF16A34A),
                bgCard = bgCard,
                border = border,
                textSecondary = textSecondary,
                modifier = Modifier.weight(1f)
            ) {
                val updated = rtConfig.copy(hardwareAecEnabled = !rtConfig.hardwareAecEnabled)
                onSaveAndApply(updated)
                CockpitBannerBus.show(
                    if (updated.hardwareAecEnabled) "已开启硬件回声消除+降噪（重连通话生效）" else "已关闭硬件回声消除+降噪",
                    CockpitBannerTone.INFO
                )
            }
            RtQuickTogglePill(
                label = if (rtConfig.voiceCommPlayback) "🔊 喇叭：通话防回声" else "🔊 喇叭：媒体外放",
                active = rtConfig.voiceCommPlayback,
                activeColor = accent,
                bgCard = bgCard,
                border = border,
                textSecondary = textSecondary,
                modifier = Modifier.weight(1f)
            ) {
                val updated = rtConfig.copy(voiceCommPlayback = !rtConfig.voiceCommPlayback)
                onSaveAndApply(updated)
                CockpitBannerBus.show(
                    if (updated.voiceCommPlayback) "喇叭已切换为「通话防回声模式」（重连通话生效）" else "喇叭已切换为「媒体外放模式」（响度更足）",
                    CockpitBannerTone.INFO
                )
            }
        }

        // 可展开的专业设置（小白平时不用看）
        if (showProSettings) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgCard.copy(alpha = 0.65f))
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("专业参数（一般保持默认即可）", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(0.7f)) {
                        RtConfigInputField("Model 版本", rtConfig.model, "默认 1.2.6.1", textPrimary, textSecondary, bgCard, border, accent) {
                            onRtConfigChange(rtConfig.copy(model = it))
                        }
                    }
                    Box(Modifier.weight(1.3f)) {
                        RtConfigInputField("自定义音色 ID", rtConfig.speaker, "可填克隆音色 ID", textPrimary, textSecondary, bgCard, border, accent) {
                            onRtConfigChange(rtConfig.copy(speaker = it))
                        }
                    }
                }
                RtConfigInputField("WebSocket 地址", rtConfig.wsUrl, DoubaoRealtimeConfig.DEFAULT_WS_URL, textPrimary, textSecondary, bgCard, border, accent) {
                    onRtConfigChange(rtConfig.copy(wsUrl = it))
                }
                RtConfigInputField("人设提示词（Instructions）", rtConfig.systemRole, "如：你是星越L车载语音助手Binz...", textPrimary, textSecondary, bgCard, border, accent) {
                    onRtConfigChange(rtConfig.copy(systemRole = it))
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF16A34A))
                    .bubbleClickable {
                        onSaveAndApply(rtConfig)
                        CockpitBannerBus.show("已保存实时语音配置，点顶栏「📞 实时通话」即可开聊")
                    }
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text("保存实时语音配置", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun RtQuickTogglePill(
    label: String,
    active: Boolean,
    activeColor: Color,
    bgCard: Color,
    border: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) activeColor.copy(alpha = 0.14f) else bgCard)
            .border(1.dp, if (active) activeColor else border, RoundedCornerShape(10.dp))
            .bubbleClickable { onClick() }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) activeColor else textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun RtConfigInputField(
    label: String,
    value: String,
    hint: String,
    textPrimary: Color,
    textSecondary: Color,
    bgCard: Color,
    border: Color,
    accent: Color,
    maskText: Boolean = false,
    onChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (label.isNotBlank()) {
            Text(label, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bgCard)
                .border(1.dp, border, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = textPrimary, fontSize = 11.sp),
                cursorBrush = SolidColor(accent),
                visualTransformation = if (maskText) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(hint, color = textSecondary.copy(alpha = 0.6f), fontSize = 10.5.sp)
                    inner()
                }
            )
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
    accent: Color = Color(0xFF2563EB),
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Text(title, color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = textSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(21.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (checked) accent else textSecondary.copy(alpha = 0.25f))
                .clickable { onCheckedChange(!checked) }
                .padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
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
        Text(text = (if (ok) "● " else "○ ") + label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
