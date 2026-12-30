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
    val valueText: String = ""
)

/**
 * V15.92 多功能旋钮两段式控制器（300001 左旋 / 300002 右旋）：
 * 1. 首次旋转弹出中控屏幕半透明模式切换卡片（音量 / 温度 / 风量 / 驾驶模式）
 * 2. 停留 1.0 秒后自动锁定进入该模式，继续旋转执行 -1 / +1 实时调节
 * 3. 空闲 3.5 秒后自动淡出隐藏
 */
object KnobModeController {
    const val KEY_KNOB_LEFT = 300001
    const val KEY_KNOB_RIGHT = 300002
    private const val PREFS = "xyl_knob_prefs"
    private const val DWELL_LOCK_MS = 1_000L
    private const val AUTO_HIDE_MS = 3_500L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lockRunnable: Runnable? = null
    private var hideRunnable: Runnable? = null

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _overlayState = MutableStateFlow(KnobOverlayState())
    val overlayState: StateFlow<KnobOverlayState> = _overlayState.asStateFlow()

    @Volatile var onAdjustTemp: ((deltaHalfDeg: Int) -> Unit)? = null
    @Volatile var onAdjustFan: ((delta: Int) -> Unit)? = null
    @Volatile var onOpenDriveMode: (() -> Unit)? = null

    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        _enabled.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("knob_takeover_enabled", false)
    }

    fun setEnabled(context: Context, on: Boolean) {
        ensureLoaded(context)
        _enabled.value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("knob_takeover_enabled", on).apply()
        if (!on) hideNow()
    }

    fun handleKnobTurn(context: Context, keyCode: Int): Boolean {
        ensureLoaded(context)
        if (!_enabled.value) return false
        val dir = when (keyCode) {
            KEY_KNOB_LEFT -> -1
            KEY_KNOB_RIGHT -> 1
            else -> return false
        }

        val cur = _overlayState.value
        if (!cur.visible) {
            _overlayState.value = KnobOverlayState(
                visible = true,
                lockedInMode = false,
                selectedMode = cur.selectedMode,
                valueText = "停留 1 秒确认"
            )
            scheduleLock()
            scheduleHide()
            return true
        }

        if (!cur.lockedInMode) {
            val all = KnobMode.values()
            val idx = (all.indexOf(cur.selectedMode) + dir + all.size) % all.size
            _overlayState.value = cur.copy(
                selectedMode = all[idx],
                valueText = "停留 1 秒确认"
            )
            scheduleLock()
            scheduleHide()
            return true
        }

        // 已锁定当前模式 → 执行 -1 / +1 调节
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
        _overlayState.value = cur.copy(valueText = valTxt)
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
        mainHandler.postDelayed(r, DWELL_LOCK_MS)
    }

    private fun scheduleHide() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { hideNow() }
        hideRunnable = r
        mainHandler.postDelayed(r, AUTO_HIDE_MS)
    }

    fun hideNow() {
        lockRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        _overlayState.value = _overlayState.value.copy(visible = false, lockedInMode = false)
    }
}
