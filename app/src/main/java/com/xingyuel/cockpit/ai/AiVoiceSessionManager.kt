package com.xingyuel.cockpit.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * V15.88 全局语音与聊天状态管理器（进程级单例）：
 * 1. 聊天记录跨页面保留并持久化到本地，仅在用户点「清空」时清除。
 * 2. 连续对话与实时通话严格互斥（同一时间只保留一个），支持跨页面悬浮胶囊控制。
 * 3. 全局语音指令路由：无论在连续对话还是实时通话中，说出跳转/通话/控车指令均可生效。
 */
object AiVoiceSessionManager {
    private val _messages = MutableStateFlow(AiChatHistoryStore.defaultWelcome())
    val messages: StateFlow<List<AiChatMessage>> = _messages.asStateFlow()

    private var loadedFromDisk = false

    private val _continuousModeActive = MutableStateFlow(false)
    val continuousModeActive: StateFlow<Boolean> = _continuousModeActive.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _statusHint = MutableStateFlow("待机中")
    val statusHint: StateFlow<String> = _statusHint.asStateFlow()

    @Volatile var globalStopContinuousCallback: (() -> Unit)? = null
    @Volatile var globalStartContinuousCallback: (() -> Unit)? = null
    @Volatile var globalCommandHandler: ((GlobalVoiceIntent) -> Boolean)? = null

    sealed class GlobalVoiceIntent {
        data object OpenRealtimeCall : GlobalVoiceIntent()
        data object HangupRealtimeCall : GlobalVoiceIntent()
        data object SwitchToContinuous : GlobalVoiceIntent()
        data object StopContinuous : GlobalVoiceIntent()
        data class OpenTab(val tabKey: String) : GlobalVoiceIntent()
    }

    fun ensureLoaded(context: Context) {
        if (!loadedFromDisk) {
            loadedFromDisk = true
            _messages.value = AiChatHistoryStore.load(context.applicationContext).filterNot(::isDebugNoiseMessage)
        }
    }

    private val apiNoise = Regex(
        """(?i)^(?:(?:request[ _-]?|trace[ _-]?)?id\s*[:=]\s*[\w-]{5,}|HTTP(?:/\d[.\d]*)?\s+[45]\d\d\b|接口返回错误 HTTP|\{\s*"error"\s*:)"""
    )

    private fun isDebugNoiseMessage(msg: AiChatMessage) =
        !msg.isUser && apiNoise.containsMatchIn(msg.content.trimStart())

    fun appendMessage(context: Context, msg: AiChatMessage) {
        if (isDebugNoiseMessage(msg)) return
        ensureLoaded(context)
        val next = _messages.value + msg
        _messages.value = next
        AiChatHistoryStore.save(context.applicationContext, next)
    }

    fun appendMessageIfLoaded(msg: AiChatMessage) {
        if (isDebugNoiseMessage(msg)) return
        _messages.value = _messages.value + msg
    }

    fun setMessages(context: Context, list: List<AiChatMessage>) {
        loadedFromDisk = true
        val cleaned = list.filterNot { isDebugNoiseMessage(it) }
        _messages.value = cleaned
        AiChatHistoryStore.save(context.applicationContext, cleaned)
    }

    fun clearHistory(context: Context) {
        loadedFromDisk = true
        AiChatHistoryStore.clear(context.applicationContext)
        _messages.value = AiChatHistoryStore.defaultWelcome()
    }

    fun setContinuousActive(active: Boolean, hint: String? = null) {
        _continuousModeActive.value = active
        if (!active) _isListening.value = false
        if (hint != null) _statusHint.value = hint
    }

    fun setListening(listening: Boolean, hint: String? = null) {
        _isListening.value = listening
        if (hint != null) _statusHint.value = hint
    }

    fun setStatusHint(hint: String) {
        _statusHint.value = hint
    }

    fun stopContinuousFromOverlay() {
        _continuousModeActive.value = false
        _isListening.value = false
        _statusHint.value = "已关闭连续对话"
        globalStopContinuousCallback?.invoke()
    }

    /**
     * 解析跨页面通用语音指令（连续对话 / 实时通话通用）。
     */
    fun parseGlobalIntent(rawText: String): GlobalVoiceIntent? {
        val t = rawText.trim().lowercase()
        if (t.isEmpty()) return null

        // 互斥切换：打开实时通话 / 打电话
        if (
            t.contains("打开实时通话") || t.contains("开启实时通话") ||
            t.contains("实时通话") || t.contains("打电话") ||
            t.contains("语音通话") || t.contains("接通通话") ||
            t.contains("开始通话")
        ) {
            if (!t.contains("挂断") && !t.contains("关闭") && !t.contains("结束") && !t.contains("退出")) {
                return GlobalVoiceIntent.OpenRealtimeCall
            }
        }

        // 挂断通话
        if (
            t.contains("挂断") || t.contains("挂掉") ||
            t.contains("结束通话") || t.contains("关闭通话") || t.contains("退出通话")
        ) {
            return GlobalVoiceIntent.HangupRealtimeCall
        }

        // 切回连续对话
        if (t.contains("切回连续对话") || t.contains("切换连续对话") || t.contains("打开连续对话") || t.contains("开启连续对话")) {
            return GlobalVoiceIntent.SwitchToContinuous
        }

        // 关闭连续对话
        if (t.contains("关闭连续对话") || t.contains("退出连续对话") || t.contains("停止连续对话")) {
            return GlobalVoiceIntent.StopContinuous
        }

        // 页面跳转
        return when {
            t.contains("首页看板") || t.contains("回到首页") || t.contains("打开首页") -> GlobalVoiceIntent.OpenTab("OVERVIEW")
            t.contains("实时监控") || t.contains("打开监控") || t.contains("看数据") -> GlobalVoiceIntent.OpenTab("MONITOR")
            t.contains("仪表投射") || t.contains("投屏") || t.contains("打开仪表") -> GlobalVoiceIntent.OpenTab("CLUSTER_CAST")
            t.contains("壁纸") || t.contains("屏保") -> GlobalVoiceIntent.OpenTab("WALLPAPER")
            t.contains("车控") || t.contains("车辆控制") || t.contains("开关页面") -> GlobalVoiceIntent.OpenTab("CONTROL")
            t.contains("音效") || t.contains("提示音") -> GlobalVoiceIntent.OpenTab("SOUND")
            t.contains("ai助手") || t.contains("打开助手") || t.contains("聊天界面") -> GlobalVoiceIntent.OpenTab("AI_ASSISTANT")
            t.contains("爱车档案") || t.contains("车辆档案") -> GlobalVoiceIntent.OpenTab("PROFILE")
            t.contains("adb") || t.contains("终端") -> GlobalVoiceIntent.OpenTab("ADB")
            t.contains("系统设置") || t.contains("打开设置") -> GlobalVoiceIntent.OpenTab("SETTINGS")
            else -> null
        }
    }

    /**
     * 执行全局语音指令；返回 true 表示已作为全局控制口令处理。
     */
    fun dispatchGlobalIntentIfMatched(rawText: String): Boolean {
        val intent = parseGlobalIntent(rawText) ?: return false
        return globalCommandHandler?.invoke(intent) ?: false
    }
}
