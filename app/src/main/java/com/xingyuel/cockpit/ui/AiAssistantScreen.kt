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
import com.xingyuel.cockpit.ai.AiProvider
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * V15.30.0 Binz 内置 AI 语音助手页面
 * - 左栏：运行状态 / 服务商切换 (DeepSeek / 豆包方舟 / 通义千问 / 自定义兼容) / API Key / 控车与播报开关
 * - 右栏：实时聊天窗 + 语音转文字输入 + AI 自动语音播报 + 自然语言控车回执
 * - 支持通过「系统设置 → 方向盘按键映射」绑定物理按键一键唤醒并开启语音聆听
 */
@Composable
fun AiAssistantScreen(
    snapshot: VehicleSnapshot,
    voiceTriggerToken: Int,
    onSpeakText: (String) -> Boolean,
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

    var config by remember { mutableStateOf(AiConfigStore.load(context)) }
    var showKeyPlain by remember { mutableStateOf(false) }
    var showAdvancedUrl by remember { mutableStateOf(config.provider == AiProvider.CUSTOM) }

    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var voiceStatusHint by remember { mutableStateOf("待机中") }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val speechAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }

    var messages by remember {
        mutableStateOf(
            listOf(
                AiChatMessage(
                    id = 1L,
                    isUser = false,
                    content = "你好！我是 Binz AI 副驾助手，支持 DeepSeek、豆包方舟、通义千问等接口。填好 API Key 后就可以语音聊天或直接让我控车、查胎压和导航。"
                )
            )
        )
    }
    val listState = rememberLazyListState()
    var recognizerRef by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun sendUserMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank() || isSending) return
        val userMsg = AiChatMessage(id = System.currentTimeMillis(), isUser = true, content = text)
        val historyBefore = messages
        messages = messages + userMsg
        inputText = ""
        isSending = true
        voiceStatusHint = "AI 思考中..."

        scope.launch {
            val res = AiAssistantClient.sendChat(config, historyBefore, text, snapshot)
            isSending = false
            res.onSuccess { reply ->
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
                voiceStatusHint = if (config.autoSpeakReply) "正在语音播报..." else "回复完成"
                if (config.autoSpeakReply) {
                    onSpeakText(reply.displayText)
                }
            }.onFailure { err ->
                val errMsg = err.message ?: "请求失败，请检查网络或 API Key"
                messages = messages + AiChatMessage(
                    id = System.currentTimeMillis() + 1L,
                    isUser = false,
                    content = "调用失败：$errMsg"
                )
                voiceStatusHint = "调用失败"
            }
        }
    }

    fun stopVoiceInput() {
        runCatching {
            recognizerRef?.stopListening()
            recognizerRef?.cancel()
            recognizerRef?.destroy()
        }
        recognizerRef = null
        isListening = false
        if (!isSending) voiceStatusHint = "待机中"
    }

    fun startVoiceInputNow() {
        if (isListening) {
            stopVoiceInput()
            return
        }
        if (!speechAvailable) {
            voiceStatusHint = "当前设备未内置系统语音识别，请直接打字或用输入法语音"
            CockpitBannerBus.show("当前车机未内置系统语音识别引擎，请直接打字或使用输入法语音")
            return
        }
        onStopSpeaking()
        runCatching {
            recognizerRef?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    voiceStatusHint = "正在聆听，请说话..."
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
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "没听清，请再说一次"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "说话超时"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络异常"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麦克风权限"
                        else -> "语音识别中断 ($error)"
                    }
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
                        sendUserMessage(spoken)
                    } else {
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
            voiceStatusHint = "正在聆听，请说话..."
        }.onFailure {
            isListening = false
            voiceStatusHint = "语音启动失败，请直接打字"
            CockpitBannerBus.show("语音识别启动失败，可直接打字对话")
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        if (granted) {
            startVoiceInputNow()
        } else {
            CockpitBannerBus.show("未授予麦克风权限，仍可正常打字对话")
        }
    }

    fun requestOrStartVoice() {
        if (micGranted) {
            startVoiceInputNow()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // 方向盘映射快捷键一键呼出时，自动启动语音聆听
    LaunchedEffect(voiceTriggerToken) {
        if (voiceTriggerToken > 0) {
            if (micGranted && speechAvailable) {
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
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 标题 + 状态条
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "AI 语音助手",
                    color = textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "支持 DeepSeek / 豆包方舟 / 通义千问等 API，支持语音对话与自然语言控车",
                    color = textSecondary,
                    fontSize = 10.5.sp
                )
            }

            // 运行状态胶囊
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

                // API Key 输入框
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

                // 模型名称 / 接入点 ID
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (config.provider == AiProvider.DOUBAO) "模型 / 推理接入点 ID (ep-xxx)" else "模型名称",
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
            }

            // 本地车控与语音播报行为
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("本地车控与语音行为", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自动语音朗读 AI 回复", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("收到文字回复后自动调用车机 TTS 读出来", color = textSecondary, fontSize = 9.5.sp)
                    }
                    Switch(
                        checked = config.autoSpeakReply,
                        onCheckedChange = { checked ->
                            config = config.copy(autoSpeakReply = checked)
                            AiConfigStore.save(context, config)
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("允许 AI 控制车辆与导航", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("空调、座椅通风加热、副驾屏、仪表投射、高德导航", color = textSecondary, fontSize = 9.5.sp)
                    }
                    Switch(
                        checked = config.carControlEnabled,
                        onCheckedChange = { checked ->
                            config = config.copy(carControlEnabled = checked)
                            AiConfigStore.save(context, config)
                        }
                    )
                }

                // 补充提示词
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isListening -> Color(0xFFEF4444)
                                    isSending -> Color(0xFFF59E0B)
                                    config.apiKey.isNotBlank() -> Color(0xFF22C55E)
                                    else -> textSecondary.copy(alpha = 0.5f)
                                }
                            )
                    )
                    Text(
                        "${config.provider.label} · $voiceStatusHint",
                        color = textPrimary,
                        fontSize = 13.sp,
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
                            .bubbleClickable {
                                onStopSpeaking()
                                voiceStatusHint = "已停止播报"
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("静音", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                                        content = "对话已清空，随时可以语音或打字找我。"
                                    )
                                )
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text("清空", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                                            .clickable { onSpeakText(msg.content) }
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
                            .bubbleClickable { sendUserMessage(quick) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(quick, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 底部输入栏（语音转文字 + 文本输入 + 发送）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isListening) Color(0xFFEF4444) else accentSoft)
                        .border(1.dp, if (isListening) Color(0xFFEF4444) else accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .bubbleClickable { requestOrStartVoice() }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isListening) "■ 停止聆听" else "🎤 语音说话",
                        color = if (isListening) Color.White else accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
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
                        .bubbleClickable { sendUserMessage(inputText) }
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
