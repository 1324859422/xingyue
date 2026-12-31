package com.xingyuel.cockpit.automation

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.xingyuel.cockpit.ui.CockpitBannerBus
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
import java.util.Locale
import kotlin.math.abs

enum class SeatAxis(
    val key: String,
    val label: String,
    val dirALabel: String,
    val dirBLabel: String,
    val functionId: Int,
    val dirAValue: Int,
    val dirBValue: Int,
    val absPosId: Int
) {
    SLIDE("slide", "前后", "前进", "后退", 755106048, 755106049, 755106050, 755106560),
    HEIGHT("height", "高低", "上升", "下降", 755106304, 755106305, 755106306, 755106816),
    RECLINE("recline", "靠背", "立起", "后仰", 755171840, 755171841, 755171842, 755172352),
    CUSHION("cushion", "坐垫", "抬起", "放下", 755171584, 755171585, 755171586, 755172096)
}

data class PassengerSeatSlot(
    val index: Int, // 0 = 迎宾, 1 = 记忆1, 2 = 记忆2
    val label: String,
    val slideNetMs: Long = 0L,
    val heightNetMs: Long = 0L,
    val reclineNetMs: Long = 0L,
    val saved: Boolean = false
)

/**
 * V16.3 主/副驾座椅电动调节 + 副驾迎宾（净时间录制 + 双层防堵转归零）控制器：
 * - areaId = 1（主驾四轴：前后/高低/靠背/坐垫）
 * - areaId = 4（副驾三轴：前后/高低/靠背；2021 款星越L 副驾物理无坐垫电机）
 * - 净时间录制：基准归零 -> 开始录制 -> 按住计时/松手暂停/正反自动加减/过滤 <0.15s 误触 -> 保存到 迎宾/1/2
 * - 双层防堵转归零：传感器连续 0.6s 无变化即停 + 7.5s 硬超时兜底
 * - 最高优先级打断：点击任意按钮或急停立刻中止任务队列并下发 0
 */
object SeatMotorController {
    private const val PREFS = "xyl_seat_motor_prefs"
    const val AREA_DRIVER = 1
    const val AREA_PASSENGER = 4
    private const val MAX_HOLD_MS = 15_000L
    private const val MIN_VALID_HOLD_MS = 150L
    private const val STALL_DETECT_MS = 600L
    private const val HOME_HARD_TIMEOUT_MS = 7_500L
    private const val WELCOME_COOLDOWN_MS = 8_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeArea: Int? = null
    private var activeAxis: SeatAxis? = null
    private var activeIsDirA: Boolean = true
    private var activeHoldStartMs: Long = 0L
    private var safetyStopRunnable: Runnable? = null
    private var autoTaskJob: Job? = null

    private val _statusText = MutableStateFlow("待机（按住移动，松手即停）")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _movingAxis = MutableStateFlow<SeatAxis?>(null)
    val movingAxis: StateFlow<SeatAxis?> = _movingAxis.asStateFlow()

    private val _movingArea = MutableStateFlow<Int?>(null)
    val movingArea: StateFlow<Int?> = _movingArea.asStateFlow()

    private val _reversedMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val reversedMap: StateFlow<Map<String, Boolean>> = _reversedMap.asStateFlow()

    // 副驾迎宾与 3 槽位状态
    private val _welcomeEnabled = MutableStateFlow(false)
    val welcomeEnabled: StateFlow<Boolean> = _welcomeEnabled.asStateFlow()

    private val _selectedSlotIndex = MutableStateFlow(0)
    val selectedSlotIndex: StateFlow<Int> = _selectedSlotIndex.asStateFlow()

    private val _slots = MutableStateFlow(
        listOf(
            PassengerSeatSlot(0, "迎宾"),
            PassengerSeatSlot(1, "1"),
            PassengerSeatSlot(2, "2")
        )
    )
    val slots: StateFlow<List<PassengerSeatSlot>> = _slots.asStateFlow()

    // 录制状态与实时净时间（毫秒）
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isAutoRunning = MutableStateFlow(false)
    val isAutoRunning: StateFlow<Boolean> = _isAutoRunning.asStateFlow()

    private val _recSlideMs = MutableStateFlow(0L)
    val recSlideMs: StateFlow<Long> = _recSlideMs.asStateFlow()

    private val _recHeightMs = MutableStateFlow(0L)
    val recHeightMs: StateFlow<Long> = _recHeightMs.asStateFlow()

    private val _recReclineMs = MutableStateFlow(0L)
    val recReclineMs: StateFlow<Long> = _recReclineMs.asStateFlow()

    // 滑轨极简刻度尺视觉进度（0f=最前，0.5f=居中，1f=最后）
    private val _driverSlideProgress = MutableStateFlow(0.5f)
    val driverSlideProgress: StateFlow<Float> = _driverSlideProgress.asStateFlow()

    private val _passSlideProgress = MutableStateFlow(0.5f)
    val passSlideProgress: StateFlow<Float> = _passSlideProgress.asStateFlow()

    private var loaded = false
    private var lastDoorFrOpen = false
    private var lastWelcomeTriggerMs = 0L

    private fun revKey(areaId: Int, axis: SeatAxis) = "${areaId}_${axis.key}"
    private fun seatName(areaId: Int) = if (areaId == AREA_DRIVER) "主驾" else "副驾"

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val map = mutableMapOf<String, Boolean>()
        for (area in listOf(AREA_DRIVER, AREA_PASSENGER)) {
            for (axis in SeatAxis.values()) {
                val k = revKey(area, axis)
                val fallback = if (area == AREA_PASSENGER) sp.getBoolean("rev_${axis.key}", false) else false
                map[k] = sp.getBoolean("rev_$k", fallback)
            }
        }
        _reversedMap.value = map
        _welcomeEnabled.value = sp.getBoolean("pass_welcome_enabled", false)
        _selectedSlotIndex.value = sp.getInt("pass_selected_slot", 0).coerceIn(0, 2)
        val loadedSlots = listOf(0 to "迎宾", 1 to "1", 2 to "2").map { (idx, lbl) ->
            PassengerSeatSlot(
                index = idx,
                label = lbl,
                slideNetMs = sp.getLong("slot_${idx}_slide", 0L),
                heightNetMs = sp.getLong("slot_${idx}_height", 0L),
                reclineNetMs = sp.getLong("slot_${idx}_recline", 0L),
                saved = sp.getBoolean("slot_${idx}_saved", false)
            )
        }
        _slots.value = loadedSlots
    }

    fun isReversed(context: Context, axis: SeatAxis, areaId: Int = AREA_PASSENGER): Boolean {
        ensureLoaded(context)
        return _reversedMap.value[revKey(areaId, axis)] == true
    }

    fun toggleReversed(context: Context, axis: SeatAxis, areaId: Int = AREA_PASSENGER) {
        ensureLoaded(context)
        val k = revKey(areaId, axis)
        val next = !isReversed(context, axis, areaId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("rev_$k", next)
            .apply()
        _reversedMap.value = _reversedMap.value.toMutableMap().apply { put(k, next) }
        val msg = "${seatName(areaId)}${axis.label}方向已${if (next) "反转" else "恢复默认"}"
        _statusText.value = msg
        CockpitBannerBus.show(msg)
    }

    fun setWelcomeEnabled(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        _welcomeEnabled.value = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("pass_welcome_enabled", enabled)
            .apply()
        CockpitBannerBus.show(if (enabled) "副驾迎宾已开启（P挡/车速0开副驾门触发）" else "副驾迎宾已关闭")
    }

    fun selectSlot(context: Context, slotIdx: Int) {
        ensureLoaded(context)
        val safeIdx = slotIdx.coerceIn(0, 2)
        _selectedSlotIndex.value = safeIdx
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt("pass_selected_slot", safeIdx)
            .apply()
    }

    fun formatRecordingSummary(): String {
        val parts = mutableListOf<String>()
        val s = _recSlideMs.value
        val r = _recReclineMs.value
        val h = _recHeightMs.value
        if (s != 0L || (r == 0L && h == 0L)) {
            parts.add(String.format(Locale.US, "前后 %+.1fs", s / 1000.0))
        }
        if (r != 0L) {
            parts.add(String.format(Locale.US, "靠背 %+.1fs", r / 1000.0))
        }
        if (h != 0L) {
            parts.add(String.format(Locale.US, "高低 %+.1fs", h / 1000.0))
        }
        return parts.joinToString(" · ")
    }

    fun startRecording() {
        if (_isAutoRunning.value) return
        _isRecording.value = true
        _statusText.value = "录制中：按住微调副驾位置，调好后点保存"
        CockpitBannerBus.show("开始录制副驾位置（按住计时，松手暂停）")
    }

    fun cancelRecording() {
        _isRecording.value = false
        _recSlideMs.value = 0L
        _recHeightMs.value = 0L
        _recReclineMs.value = 0L
        _statusText.value = "已取消录制"
        CockpitBannerBus.show("已取消录制")
    }

    fun saveRecordingToSlot(context: Context, slotIdx: Int = _selectedSlotIndex.value) {
        ensureLoaded(context)
        val idx = slotIdx.coerceIn(0, 2)
        val s = _recSlideMs.value
        val h = _recHeightMs.value
        val r = _recReclineMs.value
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit()
            .putLong("slot_${idx}_slide", s)
            .putLong("slot_${idx}_height", h)
            .putLong("slot_${idx}_recline", r)
            .putBoolean("slot_${idx}_saved", true)
            .apply()
        _slots.value = _slots.value.map { slot ->
            if (slot.index == idx) slot.copy(slideNetMs = s, heightNetMs = h, reclineNetMs = r, saved = true)
            else slot
        }
        _isRecording.value = false
        val name = if (idx == 0) "迎宾位" else "记忆 $idx"
        val summary = formatRecordingSummary()
        _statusText.value = "已保存副驾$name（$summary）"
        CockpitBannerBus.show("已保存副驾$name：$summary")
    }

    /**
     * 最高优先级打断：立刻取消任何正在运行的归零/迎宾/回放协程，并下发停止指令 0
     */
    fun interruptAutoTask(context: Context, notify: Boolean = false) {
        val wasRunning = autoTaskJob?.isActive == true || _isAutoRunning.value
        autoTaskJob?.cancel()
        autoTaskJob = null
        _isAutoRunning.value = false
        if (wasRunning) {
            stopPassengerMotorsNow(context)
            if (notify) {
                _statusText.value = "已中断副驾自动调节"
                CockpitBannerBus.show("已手动打断副驾自动移动")
            }
        }
    }

    /**
     * 副驾基准归零（双层防堵转保护：传感器 0.6s 无变化即停 + 7.5s 硬超时兜底）
     */
    fun startBaselineZero(context: Context) {
        ensureLoaded(context)
        interruptAutoTask(context, notify = false)
        _isRecording.value = false
        _isAutoRunning.value = true
        _statusText.value = "副驾基准归零中（双层防堵转保护）..."
        CockpitBannerBus.show("副驾正在安全归零至原点 0.0s...")

        autoTaskJob = autoScope.launch {
            try {
                homePassengerAxesSafely(context)
                if (!isActive) return@launch
                _recSlideMs.value = 0L
                _recHeightMs.value = 0L
                _recReclineMs.value = 0L
                _passSlideProgress.value = 1f
                _statusText.value = "副驾已归零至原点 0.0s，可点击「开始录制」"
                CockpitBannerBus.show("副驾已安全归零（0.0s），可点「开始录制」")
            } finally {
                stopPassengerMotorsNow(context)
                _isAutoRunning.value = false
                _movingAxis.value = null
                _movingArea.value = null
            }
        }
    }

    /**
     * 执行副驾迎宾或恢复自定义记忆位（先安全归零 -> 再按最终净秒数一次性连续运行直达终点）
     */
    fun recallPassengerSlot(context: Context, slotIdx: Int, fromAutoWelcome: Boolean = false) {
        ensureLoaded(context)
        val idx = slotIdx.coerceIn(0, 2)
        val slot = _slots.value.firstOrNull { it.index == idx } ?: return
        val name = if (idx == 0) "迎宾位" else "记忆位 $idx"
        if (!slot.saved) {
            if (!fromAutoWelcome) {
                CockpitBannerBus.show("副驾${name}尚未录制，请先「基准归零 → 开始录制」")
            }
            return
        }
        interruptAutoTask(context, notify = false)
        _isRecording.value = false
        _isAutoRunning.value = true
        _selectedSlotIndex.value = idx
        _statusText.value = "正在执行副驾$name（先安全归零）..."
        CockpitBannerBus.show(if (fromAutoWelcome) "检测到开副驾门，自动执行副驾迎宾..." else "正在恢复副驾$name...")

        autoTaskJob = autoScope.launch {
            try {
                // 1. 先执行双层防堵转安全归零
                homePassengerAxesSafely(context)
                if (!isActive) return@launch

                // 2. 按保存的最终净秒数一次性连续运行直达终点
                val moves = listOf(
                    SeatAxis.SLIDE to slot.slideNetMs,
                    SeatAxis.RECLINE to slot.reclineNetMs,
                    SeatAxis.HEIGHT to slot.heightNetMs
                )
                for ((axis, netMs) in moves) {
                    if (!isActive) break
                    val absMs = abs(netMs)
                    if (absMs < MIN_VALID_HOLD_MS) continue
                    val dirA = netMs > 0L
                    _statusText.value = "副驾${name}：${axis.label}移动中..."
                    runSingleAxisTimed(context, AREA_PASSENGER, axis, dirA, absMs.coerceAtMost(HOME_HARD_TIMEOUT_MS))
                    if (axis == SeatAxis.SLIDE) {
                        val delta = (netMs / 7500f).coerceIn(-1f, 1f)
                        _passSlideProgress.value = (1f - delta).coerceIn(0.05f, 0.95f)
                    }
                    delay(120L)
                }
                if (isActive) {
                    _statusText.value = "副驾$name 已到位"
                    CockpitBannerBus.show("副驾$name 已调整到位")
                }
            } finally {
                stopPassengerMotorsNow(context)
                _isAutoRunning.value = false
                _movingAxis.value = null
                _movingArea.value = null
            }
        }
    }

    /**
     * 实车遥测回调：监听副驾车门打开 + P挡且车速为0 自动触发副驾迎宾
     */
    fun onVehicleTelemetry(context: Context, doorFrOpen: Boolean, gear: String, speedKmh: Int) {
        ensureLoaded(context)
        val risingEdge = doorFrOpen && !lastDoorFrOpen
        lastDoorFrOpen = doorFrOpen
        if (!risingEdge) return
        if (!_welcomeEnabled.value) return
        val isParked = gear.equals("P", ignoreCase = true) && speedKmh == 0
        if (!isParked) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastWelcomeTriggerMs < WELCOME_COOLDOWN_MS) return
        lastWelcomeTriggerMs = now
        recallPassengerSlot(context, 0, fromAutoWelcome = true)
    }

    /**
     * 双层防堵转归零核心实现：
     * - 第一层：轮询传感器 absPosId，连续 0.6s 数值无变化即判定已顶到机械限位，立刻下发停止 0
     * - 第二层：无论有无传感器反馈，严格限制最大时长 7.5s，到点无条件强制下发停止 0
     */
    private suspend fun homePassengerAxesSafely(context: Context) {
        // 副驾仅归零前后（退至最后基准）与靠背（立至基准）
        val homeSteps = listOf(
            SeatAxis.SLIDE to false, // 后退归零
            SeatAxis.RECLINE to true // 立起归零
        )
        for ((axis, homeDirA) in homeSteps) {
            if (!autoScope.isActive) break
            val useDirA = if (isReversed(context, axis, AREA_PASSENGER)) !homeDirA else homeDirA
            val value = if (useDirA) axis.dirAValue else axis.dirBValue
            _movingArea.value = AREA_PASSENGER
            _movingAxis.value = axis
            _statusText.value = "副驾${axis.label}安全归零中..."

            val started = writeFunctionValue(context, axis.functionId, AREA_PASSENGER, value)
            if (!started) {
                writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
                continue
            }

            val startMs = SystemClock.elapsedRealtime()
            var lastPos: Int? = readFunctionValue(context, axis.absPosId, AREA_PASSENGER)
            var lastChangeMs = startMs
            var sensorValid = lastPos != null

            try {
                while (autoScope.isActive) {
                    val now = SystemClock.elapsedRealtime()
                    // 第二层：7.5s 硬超时兜底
                    if (now - startMs >= HOME_HARD_TIMEOUT_MS) {
                        break
                    }
                    delay(120L)
                    // 第一层：传感器位置监测（连续 0.6s 无变化即判定顶到机械限位）
                    val curPos = withTimeoutOrNull(180L) {
                        readFunctionValue(context, axis.absPosId, AREA_PASSENGER)
                    }
                    if (curPos != null) {
                        if (!sensorValid) {
                            sensorValid = true
                            lastPos = curPos
                            lastChangeMs = now
                        } else if (curPos != lastPos) {
                            lastPos = curPos
                            lastChangeMs = now
                        } else if (now - lastChangeMs >= STALL_DETECT_MS) {
                            // 连续 0.6s 无变化 -> 顶到限位，立刻停止
                            break
                        }
                    }
                }
            } finally {
                writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
            }
            delay(150L)
        }
    }

    private suspend fun runSingleAxisTimed(
        context: Context,
        areaId: Int,
        axis: SeatAxis,
        isDirA: Boolean,
        durationMs: Long
    ) {
        val useDirA = if (isReversed(context, axis, areaId)) !isDirA else isDirA
        val value = if (useDirA) axis.dirAValue else axis.dirBValue
        _movingArea.value = areaId
        _movingAxis.value = axis
        try {
            if (writeFunctionValue(context, axis.functionId, areaId, value)) {
                delay(durationMs)
            }
        } finally {
            writeFunctionValue(context, axis.functionId, areaId, 0)
        }
    }

    fun startMove(context: Context, axis: SeatAxis, isDirA: Boolean, areaId: Int = AREA_PASSENGER): Boolean {
        ensureLoaded(context)
        // 最高优先级打断：手动按任意座椅按钮立即终止归零/迎宾队列
        if (_isAutoRunning.value) {
            interruptAutoTask(context, notify = true)
        }
        val useDirA = if (isReversed(context, axis, areaId)) !isDirA else isDirA
        val value = if (useDirA) axis.dirAValue else axis.dirBValue
        val dirLabel = if (isDirA) axis.dirALabel else axis.dirBLabel
        val sName = seatName(areaId)

        if ((activeAxis != null && activeAxis != axis) || (activeArea != null && activeArea != areaId)) {
            stopAxis(context, activeAxis!!, activeArea ?: AREA_PASSENGER)
        }

        val ok = writeFunctionValue(context, axis.functionId, areaId, value)
        activeArea = areaId
        activeAxis = axis
        activeIsDirA = isDirA
        activeHoldStartMs = SystemClock.elapsedRealtime()
        _movingArea.value = areaId
        _movingAxis.value = axis

        if (ok) {
            _statusText.value = "${sName}${axis.label}${dirLabel}中（松手即停）"
            scheduleSafetyStop(context, axis, areaId)
        } else {
            _statusText.value = "${sName}${axis.label}${dirLabel}（模拟演示 / 未连实车）"
        }
        return ok
    }

    fun stopAxis(context: Context, axis: SeatAxis, areaId: Int = AREA_PASSENGER) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        writeFunctionValue(context, axis.functionId, areaId, 0)

        val now = SystemClock.elapsedRealtime()
        val heldMs = if (activeAxis == axis && activeArea == areaId && activeHoldStartMs > 0L) {
            (now - activeHoldStartMs).coerceIn(0L, MAX_HOLD_MS)
        } else 0L
        val wasDirA = activeIsDirA

        // 实时更新滑轨刻度尺视觉进度（按住时长映射到 0..1）
        if (axis == SeatAxis.SLIDE && heldMs >= 50L) {
            val delta = (heldMs / 6500f) * if (wasDirA) -1f else 1f
            if (areaId == AREA_DRIVER) {
                _driverSlideProgress.value = (_driverSlideProgress.value + delta).coerceIn(0.05f, 0.95f)
            } else {
                _passSlideProgress.value = (_passSlideProgress.value + delta).coerceIn(0.05f, 0.95f)
            }
        }

        // 副驾净时间录制累计（过滤 <0.15s 误触抖动，正反方向自动加减）
        if (_isRecording.value && areaId == AREA_PASSENGER && heldMs >= MIN_VALID_HOLD_MS) {
            val signed = if (wasDirA) heldMs else -heldMs
            when (axis) {
                SeatAxis.SLIDE -> _recSlideMs.value = (_recSlideMs.value + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                SeatAxis.HEIGHT -> _recHeightMs.value = (_recHeightMs.value + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                SeatAxis.RECLINE -> _recReclineMs.value = (_recReclineMs.value + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                SeatAxis.CUSHION -> Unit
            }
        }

        if (activeAxis == axis && activeArea == areaId) {
            activeAxis = null
            activeArea = null
            activeHoldStartMs = 0L
            _movingAxis.value = null
            _movingArea.value = null
            _statusText.value = if (_isRecording.value) {
                "录制中：${formatRecordingSummary()}"
            } else {
                "已停止（${seatName(areaId)}${axis.label}）"
            }
        }
    }

    fun stopAll(context: Context) {
        interruptAutoTask(context, notify = false)
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        listOf(AREA_DRIVER, AREA_PASSENGER).forEach { area ->
            SeatAxis.values().forEach { axis ->
                if (area == AREA_PASSENGER && axis == SeatAxis.CUSHION) return@forEach
                writeFunctionValue(context, axis.functionId, area, 0)
            }
        }
        activeAxis = null
        activeArea = null
        activeHoldStartMs = 0L
        _movingAxis.value = null
        _movingArea.value = null
        _statusText.value = "已急停并清空全部座椅任务"
        CockpitBannerBus.show("已急停全部座椅电机")
    }

    private fun stopPassengerMotorsNow(context: Context) {
        listOf(SeatAxis.SLIDE, SeatAxis.HEIGHT, SeatAxis.RECLINE).forEach { axis ->
            writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
        }
    }

    private fun scheduleSafetyStop(context: Context, axis: SeatAxis, areaId: Int) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            stopAxis(context, axis, areaId)
            _statusText.value = "已达 15 秒安全上限，自动停止"
        }
        safetyStopRunnable = r
        mainHandler.postDelayed(r, MAX_HOLD_MS)
    }

    private fun writeFunctionValue(context: Context, functionId: Int, areaId: Int, value: Int): Boolean {
        val ecarxOk = runCatching {
            val carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
            val carObj = carCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext) ?: return@runCatching false
            val fnObj = carObj.javaClass.getMethod("getICarFunction").invoke(carObj) ?: return@runCatching false
            val fnCls = fnObj.javaClass
            val ok3 = runCatching {
                val m3 = fnCls.getMethod("setFunctionValue", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                (m3.invoke(fnObj, functionId, areaId, value) as? Boolean) ?: true
            }.getOrNull()
            if (ok3 != null) return@runCatching ok3
            val m2 = fnCls.getMethod("setFunctionValue", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            (m2.invoke(fnObj, functionId, value) as? Boolean) ?: true
        }.getOrDefault(false)
        if (ecarxOk) return true

        return runCatching {
            val glyCls = Class.forName("com.geely.os.car.GlyCar")
            val glyObj = glyCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext) ?: return@runCatching false
            val m3 = glyObj.javaClass.getMethod("setIntProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            (m3.invoke(glyObj, functionId, areaId, value) as? Boolean) ?: true
        }.getOrDefault(false)
    }

    private fun readFunctionValue(context: Context, functionId: Int, areaId: Int): Int? {
        val ecarxVal = runCatching {
            val carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
            val carObj = carCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext) ?: return@runCatching null
            val fnObj = carObj.javaClass.getMethod("getICarFunction").invoke(carObj) ?: return@runCatching null
            val fnCls = fnObj.javaClass
            runCatching {
                val m2 = fnCls.getMethod("getFunctionValue", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                (m2.invoke(fnObj, functionId, areaId) as? Int)?.takeIf { it != Int.MIN_VALUE && it != -1 }
            }.getOrNull()
        }.getOrNull()
        if (ecarxVal != null) return ecarxVal

        return runCatching {
            val glyCls = Class.forName("com.geely.os.car.GlyCar")
            val glyObj = glyCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext) ?: return@runCatching null
            val m2 = glyObj.javaClass.getMethod("getIntProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            (m2.invoke(glyObj, functionId, areaId) as? Int)?.takeIf { it != Int.MIN_VALUE && it != -1 }
        }.getOrNull()
    }
}
