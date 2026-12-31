package com.xingyuel.cockpit.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrafficLightVoiceConfig(
    val enabled: Boolean = false,
    val speakRed: Boolean = true,
    val speakGreen: Boolean = true,
    val speakYellow: Boolean = false
)

/**
 * V15.92 红绿灯可选语音播报引擎：
 * 优先读取 GeelyNaviBridge 的准确灯态（2=红 / 5=绿 / 8=黄）与倒计时，兜底 AutoNaviBridge。
 * 内置状态去重与最小冷却（6 秒），避免同一路口重复播报。
 */
object TrafficLightVoiceNotifier {
    private const val PREFS = "xyl_tl_voice_prefs"
    private const val COOLDOWN_MS = 6_000L

    private val _config = MutableStateFlow(TrafficLightVoiceConfig())
    val config: StateFlow<TrafficLightVoiceConfig> = _config.asStateFlow()

    private var loaded = false
    private var lastSpokenStatus = 0
    private var lastSpeakTimeMs = 0L

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _config.value = TrafficLightVoiceConfig(
            enabled = sp.getBoolean("enabled", false),
            speakRed = sp.getBoolean("speak_red", true),
            speakGreen = sp.getBoolean("speak_green", true),
            speakYellow = sp.getBoolean("speak_yellow", false)
        )
    }

    fun update(context: Context, transform: (TrafficLightVoiceConfig) -> TrafficLightVoiceConfig) {
        ensureLoaded(context)
        val next = transform(_config.value)
        _config.value = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", next.enabled)
            .putBoolean("speak_red", next.speakRed)
            .putBoolean("speak_green", next.speakGreen)
            .putBoolean("speak_yellow", next.speakYellow)
            .apply()
    }

    /** 仅执行 6 秒冷却 / 同灯态 20 秒防重复判断，供 SoundEvent 统一红绿灯播报卡片调用 */
    fun shouldTrigger(status: Int): Boolean {
        if (status == 0) {
            lastSpokenStatus = 0
            return false
        }
        val now = System.currentTimeMillis()
        if (status == lastSpokenStatus && now - lastSpeakTimeMs < 20_000L) return false
        if (now - lastSpeakTimeMs < COOLDOWN_MS) return false
        lastSpokenStatus = status
        lastSpeakTimeMs = now
        return true
    }

    /**
     * @param status 2=红灯, 5=绿灯, 8=黄灯, 0=未知/无信号
     */
    fun onTrafficLightUpdate(
        context: Context,
        status: Int,
        countdownSec: Int,
        speak: (String) -> Unit
    ) {
        ensureLoaded(context)
        val cfg = _config.value
        if (!cfg.enabled || status == 0) {
            if (status == 0) lastSpokenStatus = 0
            return
        }
        val now = System.currentTimeMillis()
        if (status == lastSpokenStatus && now - lastSpeakTimeMs < 20_000L) return
        if (now - lastSpeakTimeMs < COOLDOWN_MS) return

        val msg = when (status) {
            2 -> if (cfg.speakRed) {
                if (countdownSec > 0) "前方红灯，约 $countdownSec 秒" else "前方红灯，请注意停车"
            } else null
            5 -> if (cfg.speakGreen) {
                if (countdownSec > 0) "绿灯亮了，剩余 $countdownSec 秒" else "前方绿灯，可以通行"
            } else null
            8 -> if (cfg.speakYellow) {
                if (countdownSec > 0) "黄灯提醒，剩余 $countdownSec 秒" else "前方黄灯，注意减速"
            } else null
            else -> null
        } ?: return

        lastSpokenStatus = status
        lastSpeakTimeMs = now
        speak(msg)
    }
}
