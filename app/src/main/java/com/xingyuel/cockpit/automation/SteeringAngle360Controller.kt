package com.xingyuel.cockpit.automation

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

data class SteeringAngle360Config(
    val enabled: Boolean = false,
    val triggerAngleDeg: Int = 90,
    val hysteresisDeg: Int = 15,
    val maxSpeedKmh: Int = 25
)

/**
 * V16.3 方向盘转角自学习自动弹 360 AVM 控制器（全异步防 ANR 重构）：
 * - 角度读取、接口探测、轮询与 AVM 启停全部移出主线程，放入后台 IO 协程并加超时保护
 * - 用户可点击「开始抓取」→ 转动方向盘到理想角度 → 「保存当前角度」
 * - 达到触发角（且车速 ≤ 上限）防抖 400ms 后自动打开 360
 * - 回正至「触发角 - 防抖余量」以下并稳定 600ms 后自动关闭 360
 */
object SteeringAngle360Controller {
    private const val PREFS = "xyl_steer_360_prefs"
    private const val OPEN_DEBOUNCE_MS = 650L
    private const val CLOSE_DEBOUNCE_MS = 1200L
    private const val MIN_ACTION_INTERVAL_MS = 3500L
    private const val FAIL_BACKOFF_MS = 8000L
    private const val PROBE_TIMEOUT_MS = 450L
    private const val ACTION_TIMEOUT_MS = 1800L

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var learningPollJob: Job? = null
    private var avmActionJob: Job? = null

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
    @Volatile private var lastActionMs = 0L
    @Volatile private var failBackoffUntilMs = 0L

    fun resetState() {
        openedByUs = false
        aboveSinceMs = 0L
        belowSinceMs = 0L
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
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
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", next.enabled)
            .putInt("trigger_deg", next.triggerAngleDeg)
            .putInt("hysteresis_deg", next.hysteresisDeg)
            .putInt("max_speed", next.maxSpeedKmh)
            .apply()
    }

    fun startLearning(context: Context? = null) {
        _learning.value = true
        learningPollJob?.cancel()
        val appCtx = context?.applicationContext ?: return
        learningPollJob = ioScope.launch {
            while (isActive && _learning.value) {
                val probed = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                    probeSteeringAngleSafely(appCtx)
                }
                if (probed != null && probed.isFinite()) {
                    _currentAbsAngle.value = abs(probed).roundToInt().coerceIn(0, 720)
                }
                delay(180L)
            }
        }
    }

    fun saveLearnedAngle(context: Context): Int {
        val captured = _currentAbsAngle.value.coerceIn(20, 480)
        update(context) { it.copy(triggerAngleDeg = captured) }
        cancelLearning()
        return captured
    }

    fun cancelLearning() {
        _learning.value = false
        learningPollJob?.cancel()
        learningPollJob = null
    }

    fun onTelemetry(context: Context, steeringAngleRaw: Float?, speedKmh: Int) {
        ensureLoaded(context)
        val deg = steeringAngleRaw?.takeIf { it.isFinite() }?.let { abs(it).roundToInt().coerceIn(0, 720) } ?: return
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
        val appCtx = context.applicationContext

        if (!openedByUs && lowSpeedOk && deg >= cfg.triggerAngleDeg) {
            belowSinceMs = 0L
            if (now < failBackoffUntilMs || (now - lastActionMs) < MIN_ACTION_INTERVAL_MS) return
            if (aboveSinceMs == 0L) aboveSinceMs = now
            else if (now - aboveSinceMs >= OPEN_DEBOUNCE_MS) {
                aboveSinceMs = 0L
                lastActionMs = now
                avmActionJob?.cancel()
                avmActionJob = ioScope.launch {
                    withTimeoutOrNull(ACTION_TIMEOUT_MS) {
                        val alreadyOpen = runCatching { AdvancedVhalBridge.isAvm360Active(appCtx) }.getOrNull() == true
                        if (alreadyOpen) {
                            // 原车 360（如打转向灯）已处于打开状态，不重复写入、也不抢占关闭权
                            openedByUs = false
                        } else {
                            val ok = runCatching { AdvancedVhalBridge.launchAvm360(appCtx) }.getOrDefault(false)
                            if (ok) {
                                openedByUs = true
                            } else {
                                failBackoffUntilMs = System.currentTimeMillis() + FAIL_BACKOFF_MS
                            }
                        }
                    }
                }
            }
        } else if (openedByUs && deg <= closeThreshold) {
            aboveSinceMs = 0L
            if ((now - lastActionMs) < MIN_ACTION_INTERVAL_MS) return
            if (belowSinceMs == 0L) belowSinceMs = now
            else if (now - belowSinceMs >= CLOSE_DEBOUNCE_MS) {
                openedByUs = false
                belowSinceMs = 0L
                lastActionMs = now
                avmActionJob?.cancel()
                avmActionJob = ioScope.launch {
                    withTimeoutOrNull(ACTION_TIMEOUT_MS) {
                        val stillOpen = runCatching { AdvancedVhalBridge.isAvm360Active(appCtx) }.getOrNull() != false
                        if (stillOpen) {
                            runCatching { AdvancedVhalBridge.setAvm360(appCtx, false) }
                        }
                    }
                }
            }
        } else {
            aboveSinceMs = 0L
            belowSinceMs = 0L
        }
    }

    private fun probeSteeringAngleSafely(context: Context): Float? {
        return runCatching {
            val glyCls = Class.forName("com.geely.os.car.GlyCar")
            val glyObj = glyCls.getMethod("create", Context::class.java).invoke(null, context) ?: return@runCatching null
            val m = glyObj.javaClass.getMethod("getFloatProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            val v = (m.invoke(glyObj, 289409033, 0) as? Float) // STEERING_WHEEL_ANGLE
            if (v != null && v.isFinite() && abs(v) <= 900f) v else null
        }.getOrNull()
    }
}
