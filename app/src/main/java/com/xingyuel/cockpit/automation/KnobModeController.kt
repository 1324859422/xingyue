package com.xingyuel.cockpit.automation

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class KnobMode(val label: String, val shortIcon: String) {
    VOLUME("音量", "♪"),
    TEMP("温度", "°C"),
    FAN("风量", "风"),
    DRIVE_MODE("驾驶模式", "D")
}

data class KnobOverlayState(
    val visible: Boolean = false,
    val lockedInMode: Boolean = false,
    val selectedMode: KnobMode = KnobMode.VOLUME,
    val valueText: String = "",
    val enabledModes: Set<KnobMode> = KnobMode.values().toSet()
)

data class KnobConfig(
    val enabled: Boolean = false,
    val enabledModes: Set<KnobMode> = KnobMode.values().toSet(),
    val dwellLockMs: Long = 1_000L,
    val autoHideMs: Long = 3_500L
)

/**
 * V15.96 多功能旋钮两段式控制器（300001 左旋 / 300002 右旋）：
 * 1. 可自定义参与切换的模式（音量 / 温度 / 风量 / 驾驶模式，至少保留 1 项）
 * 2. 可自定义「停留锁定时间」与「自动淡出时间」
 */
object KnobModeController {
    const val KEY_KNOB_LEFT = 300001
    const val KEY_KNOB_RIGHT = 300002
    private const val PREFS = "xyl_knob_prefs"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lockRunnable: Runnable? = null
    private var hideRunnable: Runnable? = null

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _config = MutableStateFlow(KnobConfig())
    val config: StateFlow<KnobConfig> = _config.asStateFlow()

    private val _overlayState = MutableStateFlow(KnobOverlayState())
    val overlayState: StateFlow<KnobOverlayState> = _overlayState.asStateFlow()

    @Volatile var onAdjustTemp: ((deltaHalfDeg: Int) -> Unit)? = null
    @Volatile var onAdjustFan: ((delta: Int) -> Unit)? = null
    @Volatile var onOpenDriveMode: (() -> Unit)? = null

    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val on = sp.getBoolean("knob_takeover_enabled", false)
        val modeNames = sp.getStringSet("knob_enabled_modes", null)
        val modes = modeNames
            ?.mapNotNull { name -> runCatching { KnobMode.valueOf(name) }.getOrNull() }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: KnobMode.values().toSet()
        val dwell = sp.getLong("knob_dwell_ms", 1_000L).coerceIn(500L, 2_500L)
        val hide = sp.getLong("knob_hide_ms", 3_500L).coerceIn(2_000L, 8_000L)
        _enabled.value = on
        _config.value = KnobConfig(enabled = on, enabledModes = modes, dwellLockMs = dwell, autoHideMs = hide)
        _overlayState.value = _overlayState.value.copy(
            enabledModes = modes,
            selectedMode = if (_overlayState.value.selectedMode in modes) _overlayState.value.selectedMode else modes.first()
        )
    }

    fun setEnabled(context: Context, on: Boolean) {
        ensureLoaded(context)
        _enabled.value = on
        _config.value = _config.value.copy(enabled = on)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("knob_takeover_enabled", on).apply()
        if (!on) hideNow()
    }

    fun toggleMode(context: Context, mode: KnobMode) {
        ensureLoaded(context)
        val cur = _config.value.enabledModes
        val next = if (mode in cur) {
            if (cur.size <= 1) return else cur - mode
        } else {
            cur + mode
        }
        _config.value = _config.value.copy(enabledModes = next)
        _overlayState.value = _overlayState.value.copy(
            enabledModes = next,
            selectedMode = if (_overlayState.value.selectedMode in next) _overlayState.value.selectedMode else next.first()
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet("knob_enabled_modes", next.map { it.name }.toSet()).apply()
    }

    fun adjustDwellMs(context: Context, deltaMs: Long) {
        ensureLoaded(context)
        val next = (_config.value.dwellLockMs + deltaMs).coerceIn(500L, 2_500L)
        _config.value = _config.value.copy(dwellLockMs = next)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong("knob_dwell_ms", next).apply()
    }

    fun adjustHideMs(context: Context, deltaMs: Long) {
        ensureLoaded(context)
        val next = (_config.value.autoHideMs + deltaMs).coerceIn(2_000L, 8_000L)
        _config.value = _config.value.copy(autoHideMs = next)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong("knob_hide_ms", next).apply()
    }

    private fun orderedActiveModes(): List<KnobMode> {
        val enabledSet = _config.value.enabledModes
        return KnobMode.values().filter { it in enabledSet }.ifEmpty { listOf(KnobMode.VOLUME) }
    }

    fun handleKnobTurn(context: Context, keyCode: Int): Boolean {
        ensureLoaded(context)
        if (!_enabled.value) return false
        val dir = when (keyCode) {
            KEY_KNOB_LEFT -> -1
            KEY_KNOB_RIGHT -> 1
            else -> return false
        }

        val activeModes = orderedActiveModes()
        val cur = _overlayState.value
        val dwellSecText = String.format("%.1f 秒确认", _config.value.dwellLockMs / 1000f)

        if (!cur.visible) {
            val startMode = if (cur.selectedMode in activeModes) cur.selectedMode else activeModes.first()
            _overlayState.value = KnobOverlayState(
                visible = true,
                lockedInMode = activeModes.size == 1,
                selectedMode = startMode,
                valueText = if (activeModes.size == 1) "继续旋转调节${startMode.label}" else "停留 $dwellSecText",
                enabledModes = activeModes.toSet()
            )
            if (activeModes.size > 1) scheduleLock()
            scheduleHide()
            return true
        }

        if (!cur.lockedInMode && activeModes.size > 1) {
            val curIdx = activeModes.indexOf(cur.selectedMode).coerceAtLeast(0)
            val idx = (curIdx + dir + activeModes.size) % activeModes.size
            _overlayState.value = cur.copy(
                selectedMode = activeModes[idx],
                valueText = "停留 $dwellSecText",
                enabledModes = activeModes.toSet()
            )
            scheduleLock()
            scheduleHide()
            return true
        }

        val mode = cur.selectedMode
        val valTxt = when (mode) {
            KnobMode.VOLUME -> adjustSystemVolume(context, dir)
            KnobMode.TEMP -> {
                onAdjustTemp?.invoke(dir)
                if (dir > 0) "温度 +0.5°C" else "温度 -0.5°C"
            }
            KnobMode.FAN -> {
                onAdjustFan?.invoke(dir)
                if (dir > 0) "风量 +1" else "风量 -1"
            }
            KnobMode.DRIVE_MODE -> {
                onOpenDriveMode?.invoke()
                "已唤起驾驶模式"
            }
        }
        _overlayState.value = cur.copy(valueText = valTxt, enabledModes = activeModes.toSet())
        scheduleHide()
        return true
    }

    private fun adjustSystemVolume(context: Context, dir: Int): String {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (dir > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                0
            )
            val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            "音量 $now / $max"
        }.getOrDefault("音量调节")
    }

    private fun scheduleLock() {
        lockRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            val cur = _overlayState.value
            if (cur.visible && !cur.lockedInMode) {
                _overlayState.value = cur.copy(lockedInMode = true, valueText = "继续旋转调节${cur.selectedMode.label}")
            }
        }
        lockRunnable = r
        mainHandler.postDelayed(r, _config.value.dwellLockMs)
    }

    private fun scheduleHide() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { hideNow() }
        hideRunnable = r
        mainHandler.postDelayed(r, _config.value.autoHideMs)
    }

    fun hideNow() {
        lockRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        _overlayState.value = _overlayState.value.copy(visible = false, lockedInMode = false)
    }
}
