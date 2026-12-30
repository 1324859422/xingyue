package com.xingyuel.cockpit.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

data class SteeringAngle360Config(
    val enabled: Boolean = false,
    val triggerAngleDeg: Int = 90,
    val hysteresisDeg: Int = 15,
    val maxSpeedKmh: Int = 25
)

/**
 * V15.92 方向盘转角自学习自动弹 360 AVM 控制器：
 * - 用户可点击「开始抓取」→ 转动方向盘到理想角度 → 「保存当前角度」
 * - 达到触发角（且车速 ≤ 上限）防抖 400ms 后自动打开 360
 * - 回正至「触发角 - 防抖余量」以下并稳定 600ms 后自动关闭 360
 */
object SteeringAngle360Controller {
    private const val PREFS = "xyl_steer_360_prefs"
    private const val OPEN_DEBOUNCE_MS = 400L
    private const val CLOSE_DEBOUNCE_MS = 600L

    private val _config = MutableStateFlow(SteeringAngle360Config())
    val config: StateFlow<SteeringAngle360Config> = _config.asStateFlow()

    private val _learning = MutableStateFlow(false)
    val learning: StateFlow<Boolean> = _learning.asStateFlow()

    private val _currentAbsAngle = MutableStateFlow(0)
    val currentAbsAngle: StateFlow<Int> = _currentAbsAngle.asStateFlow()

    private var loaded = false
    private var openedByUs = false
    private var aboveSinceMs = 0L
    private var belowSinceMs = 0L

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _config.value = SteeringAngle360Config(
            enabled = sp.getBoolean("enabled", false),
            triggerAngleDeg = sp.getInt("trigger_deg", 90).coerceIn(20, 480),
            hysteresisDeg = sp.getInt("hysteresis_deg", 15).coerceIn(5, 45),
            maxSpeedKmh = sp.getInt("max_speed", 25).coerceIn(5, 60)
        )
    }

    fun update(context: Context, transform: (SteeringAngle360Config) -> SteeringAngle360Config) {
        ensureLoaded(context)
        val raw = transform(_config.value)
        val next = raw.copy(
            triggerAngleDeg = raw.triggerAngleDeg.coerceIn(20, 480),
            hysteresisDeg = raw.hysteresisDeg.coerceIn(5, 45),
            maxSpeedKmh = raw.maxSpeedKmh.coerceIn(5, 60)
        )
        _config.value = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", next.enabled)
            .putInt("trigger_deg", next.triggerAngleDeg)
            .putInt("hysteresis_deg", next.hysteresisDeg)
            .putInt("max_speed", next.maxSpeedKmh)
            .apply()
    }

    fun startLearning() {
        _learning.value = true
    }

    fun saveLearnedAngle(context: Context): Int {
        val captured = _currentAbsAngle.value.coerceIn(20, 480)
        update(context) { it.copy(triggerAngleDeg = captured) }
        _learning.value = false
        return captured
    }

    fun cancelLearning() {
        _learning.value = false
    }

    fun onTelemetry(context: Context, steeringAngleRaw: Float?, speedKmh: Int) {
        ensureLoaded(context)
        val deg = steeringAngleRaw?.let { abs(it).roundToInt() } ?: return
        _currentAbsAngle.value = deg

        val cfg = _config.value
        if (!cfg.enabled || _learning.value) {
            aboveSinceMs = 0L
            belowSinceMs = 0L
            return
        }

        val now = System.currentTimeMillis()
        val lowSpeedOk = speedKmh <= cfg.maxSpeedKmh
        val closeThreshold = (cfg.triggerAngleDeg - cfg.hysteresisDeg).coerceAtLeast(5)

        if (!openedByUs && lowSpeedOk && deg >= cfg.triggerAngleDeg) {
            belowSinceMs = 0L
            if (aboveSinceMs == 0L) aboveSinceMs = now
            else if (now - aboveSinceMs >= OPEN_DEBOUNCE_MS) {
                openedByUs = true
                aboveSinceMs = 0L
                AdvancedVhalBridge.launchAvm360(context)
            }
        } else if (openedByUs && deg <= closeThreshold) {
            aboveSinceMs = 0L
            if (belowSinceMs == 0L) belowSinceMs = now
            else if (now - belowSinceMs >= CLOSE_DEBOUNCE_MS) {
                openedByUs = false
                belowSinceMs = 0L
                AdvancedVhalBridge.setAvm360(context, false)
            }
        } else {
            aboveSinceMs = 0L
            belowSinceMs = 0L
        }
    }
}
