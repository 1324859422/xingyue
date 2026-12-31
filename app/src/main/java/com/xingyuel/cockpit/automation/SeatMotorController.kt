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
    val index: Int, // 0 = 迎宾1, 1 = 迎宾2
    val label: String,
    val slideNetMs: Long = 0L,
    val heightNetMs: Long = 0L,
    val reclineNetMs: Long = 0L,
    val saved: Boolean = false
)

/**
 * V16.5 主/副驾座椅电动调节 + 副驾迎宾（长按实时线性刻度 + 归零自检同步 + 双层防堵转）：
 * - 副驾迎宾 2 个槽位：「迎宾1」与「迎宾2」（开副驾门且 P 挡/车速为 0 自动触发「迎宾1」）
 * - 长按实时线性推演：按住期间每 30ms 平滑推进滑轨刻度与录制净秒数，松手即停
 * - 归零自检锚定：基准归零到达最右端后，刻度精准定格最右 1.0f，回放时同步线性跟随
 */
object SeatMotorController {
    private const val PREFS = "xyl_seat_motor_prefs"
    const val AREA_DRIVER = 1
    const val AREA_PASSENGER = 4
    private const val MAX_HOLD_MS = 15_000L
    private const val MIN_VALID_HOLD_MS = 150L
    private const val STALL_DETECT_MS = 600L
    private const val HOME_HARD_TIMEOUT_MS = 7_500L
    private const val FULL_SLIDE_TRAVEL_MS = 6_500f
    private const val WELCOME_COOLDOWN_MS = 8_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeArea: Int? = null
    private var activeAxis: SeatAxis? = null
    private var activeIsDirA: Boolean = true
    private var activeHoldStartMs: Long = 0L
    private var safetyStopRunnable: Runnable? = null
    private var autoTaskJob: Job? = null
    private var liveHoldTickerJob: Job? = null

    // 录制基准值（每次按下前的已累计净毫秒，便于按住期间实时线性累加）
    private var baseRecSlideMs: Long = 0L
    private var baseRecHeightMs: Long = 0L
    private var baseRecReclineMs: Long = 0L

    private val _statusText = MutableStateFlow("待机（按住移动，松手即停）")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _movingAxis = MutableStateFlow<SeatAxis?>(null)
    val movingAxis: StateFlow<SeatAxis?> = _movingAxis.asStateFlow()

    private val _movingArea = MutableStateFlow<Int?>(null)
    val movingArea: StateFlow<Int?> = _movingArea.asStateFlow()

    private val _reversedMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val reversedMap: StateFlow<Map<String, Boolean>> = _reversedMap.asStateFlow()

    // 副驾迎宾总开关与 2 槽位（迎宾1 / 迎宾2）
    private val _welcomeEnabled = MutableStateFlow(false)
    val welcomeEnabled: StateFlow<Boolean> = _welcomeEnabled.asStateFlow()

    private val _selectedSlotIndex = MutableStateFlow(0)
    val selectedSlotIndex: StateFlow<Int> = _selectedSlotIndex.asStateFlow()

    private val _slots = MutableStateFlow(
        listOf(
            PassengerSeatSlot(0, "迎宾1"),
            PassengerSeatSlot(1, "迎宾2")
        )
    )
    val slots: StateFlow<List<PassengerSeatSlot>> = _slots.asStateFlow()

    // 归零自检状态 & 录制状态
    private val _passHomed = MutableStateFlow(false)
    val passHomed: StateFlow<Boolean> = _passHomed.asStateFlow()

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

    // 滑轨极简刻度尺线性进度（0f=最前，0.5f=居中，1f=最后/归零原点）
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
        _selectedSlotIndex.value = sp.getInt("pass_selected_slot", 0).coerceIn(0, 1)
        _passHomed.value = sp.getBoolean("pass_homed", false)
        _driverSlideProgress.value = sp.getFloat("driver_slide_prog", 0.5f).coerceIn(0f, 1f)
        _passSlideProgress.value = sp.getFloat("pass_slide_prog", if (_passHomed.value) 1f else 0.5f).coerceIn(0f, 1f)

        val loadedSlots = listOf(0 to "迎宾1", 1 to "迎宾2").map { (idx, lbl) ->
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

    private fun saveProgress(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat("driver_slide_prog", _driverSlideProgress.value)
            .putFloat("pass_slide_prog", _passSlideProgress.value)
            .putBoolean("pass_homed", _passHomed.value)
            .apply()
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
        CockpitBannerBus.show(if (enabled) "副驾迎宾已开启（开门归零0点，关门恢复迎宾1舒适位）" else "副驾迎宾已关闭")
    }

    fun selectSlot(context: Context, slotIdx: Int) {
        ensureLoaded(context)
        val safeIdx = slotIdx.coerceIn(0, 1)
        _selectedSlotIndex.value = safeIdx
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt("pass_selected_slot", safeIdx)
            .apply()
    }

    fun formatSlotSummary(slot: PassengerSeatSlot): String {
        if (!slot.saved) return "尚未录制"
        val parts = mutableListOf<String>()
        parts.add(String.format(Locale.US, "前后 %+.1fs", slot.slideNetMs / 1000.0))
        parts.add(String.format(Locale.US, "靠背 %+.1fs", slot.reclineNetMs / 1000.0))
        if (slot.heightNetMs != 0L) parts.add(String.format(Locale.US, "高低 %+.1fs", slot.heightNetMs / 1000.0))
        return parts.joinToString(" · ")
    }

    fun formatRecordingSummary(): String {
        val parts = mutableListOf<String>()
        parts.add(String.format(Locale.US, "前后 %+.1fs", _recSlideMs.value / 1000.0))
        parts.add(String.format(Locale.US, "靠背 %+.1fs", _recReclineMs.value / 1000.0))
        if (_recHeightMs.value != 0L) {
            parts.add(String.format(Locale.US, "高低 %+.1fs", _recHeightMs.value / 1000.0))
        }
        return parts.joinToString(" · ")
    }

    fun startRecording() {
        if (_isAutoRunning.value) return
        _isRecording.value = true
        _recSlideMs.value = 0L
        _recHeightMs.value = 0L
        _recReclineMs.value = 0L
        _statusText.value = "录制中：从0点出发调到关门后舒适位，调好点保存"
        CockpitBannerBus.show("开始录制关门后舒适位（按住计时，松手暂停）")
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
        val idx = slotIdx.coerceIn(0, 1)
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
        val name = if (idx == 0) "迎宾1" else "迎宾2"
        val summary = formatRecordingSummary()
        _statusText.value = "已保存副驾$name（$summary）"
        CockpitBannerBus.show("已保存副驾$name：$summary")
    }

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
     * 副驾基准归零 + 自检同步（滑轨退到最后 + 高度降到最低，作为绝对 0 点）
     */
    fun startBaselineZero(context: Context, fromAutoDoorOpen: Boolean = false) {
        ensureLoaded(context)
        interruptAutoTask(context, notify = false)
        _isRecording.value = false
        _isAutoRunning.value = true
        _statusText.value = if (fromAutoDoorOpen) "检测到开副驾门，自动归零退让中..." else "副驾归零0点中（滑轨最后 + 最低）..."
        CockpitBannerBus.show(if (fromAutoDoorOpen) "检测到开副驾门，副驾自动退后并降至最低（0点）" else "副驾正在归零至0点基准（滑轨最后+最低）...")

        autoTaskJob = autoScope.launch {
            try {
                homePassengerAxesSafely(context)
                if (!isActive) return@launch
                _recSlideMs.value = 0L
                _recHeightMs.value = 0L
                _recReclineMs.value = 0L
                _passSlideProgress.value = 1f
                _passHomed.value = true
                saveProgress(context)
                _statusText.value = if (fromAutoDoorOpen) "副驾已归零至0点，关门后将恢复舒适位" else "副驾已归零至0点（最后+最低），可开始录制关门舒适位"
                if (!fromAutoDoorOpen) {
                    CockpitBannerBus.show("副驾已安全归零至0点，请开始录制关门后舒适位")
                }
            } finally {
                stopPassengerMotorsNow(context)
                _isAutoRunning.value = false
                _movingAxis.value = null
                _movingArea.value = null
            }
        }
    }

    fun recallPassengerSlot(context: Context, slotIdx: Int, fromAutoWelcome: Boolean = false) {
        ensureLoaded(context)
        val idx = slotIdx.coerceIn(0, 1)
        val slot = _slots.value.firstOrNull { it.index == idx } ?: return
        val name = if (idx == 0) "迎宾1" else "迎宾2"
        if (!slot.saved) {
            if (!fromAutoWelcome) {
                CockpitBannerBus.show("副驾${name}尚未录制，请点右上角「⚙ 设置」进行录制")
            }
            return
        }
        interruptAutoTask(context, notify = false)
        _isRecording.value = false
        _isAutoRunning.value = true
        _selectedSlotIndex.value = idx
        _statusText.value = if (fromAutoWelcome) "检测到关副驾门，正在从0点移至舒适位..." else "正在执行副驾$name（先归零0点）..."
        CockpitBannerBus.show(if (fromAutoWelcome) "检测到关副驾门，副驾自动移至迎宾1舒适位..." else "正在恢复副驾$name...")

        autoTaskJob = autoScope.launch {
            try {
                // 1. 先确保从绝对0点出发（若开门已归零可快速确认）
                homePassengerAxesSafely(context)
                if (!isActive) return@launch
                _passSlideProgress.value = 1f
                _passHomed.value = true

                // 2. 按保存的最终净秒数一次性连续运行直达关门舒适位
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
                    delay(120L)
                }
                if (isActive) {
                    saveProgress(context)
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

    fun onVehicleTelemetry(context: Context, doorFrOpen: Boolean, gear: String, speedKmh: Int) {
        ensureLoaded(context)
        val risingEdge = doorFrOpen && !lastDoorFrOpen
        val fallingEdge = !doorFrOpen && lastDoorFrOpen
        lastDoorFrOpen = doorFrOpen
        if (!risingEdge && !fallingEdge) return
        if (!_welcomeEnabled.value) return
        val isParked = gear.equals("P", ignoreCase = true) && speedKmh == 0
        if (!isParked) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastWelcomeTriggerMs < WELCOME_COOLDOWN_MS) return
        lastWelcomeTriggerMs = now
        if (risingEdge) {
            // 开副驾门：自动归零到0点（滑轨最后 + 最低），方便上下车
            startBaselineZero(context, fromAutoDoorOpen = true)
        } else {
            // 关副驾门：自动执行「迎宾1」（从0点移到录制好的舒适乘坐位置）
            recallPassengerSlot(context, 0, fromAutoWelcome = true)
        }
    }

    private suspend fun homePassengerAxesSafely(context: Context) {
        val homeSteps = listOf(
            SeatAxis.SLIDE to false,  // 滑轨退到最后（0点）
            SeatAxis.HEIGHT to false, // 高度降到最低（0点）
            SeatAxis.RECLINE to true  // 靠背立起基准
        )
        for ((axis, homeDirA) in homeSteps) {
            if (!autoScope.isActive) break
            val useDirA = if (isReversed(context, axis, AREA_PASSENGER)) !homeDirA else homeDirA
            val value = if (useDirA) axis.dirAValue else axis.dirBValue
            _movingArea.value = AREA_PASSENGER
            _movingAxis.value = axis
            _statusText.value = "副驾${axis.label}安全归零中..."

            val started = writeFunctionValue(context, axis.functionId, AREA_PASSENGER, value)
            val startMs = SystemClock.elapsedRealtime()
            val startSlideProg = _passSlideProgress.value

            if (!started) {
                // 离线/模拟演示模式：平滑演示归零到最右 1.0f（1.2秒完成）
                if (axis == SeatAxis.SLIDE) {
                    val simDur = 900L
                    while (autoScope.isActive) {
                        val el = SystemClock.elapsedRealtime() - startMs
                        val frac = (el.toFloat() / simDur).coerceIn(0f, 1f)
                        _passSlideProgress.value = startSlideProg + (1f - startSlideProg) * frac
                        if (frac >= 1f) break
                        delay(25L)
                    }
                }
                writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
                continue
            }

            var lastPos: Int? = readFunctionValue(context, axis.absPosId, AREA_PASSENGER)
            var lastChangeMs = startMs
            var sensorValid = lastPos != null

            try {
                while (autoScope.isActive) {
                    val now = SystemClock.elapsedRealtime()
                    val elapsed = now - startMs
                    if (axis == SeatAxis.SLIDE) {
                        _passSlideProgress.value = (startSlideProg + elapsed / FULL_SLIDE_TRAVEL_MS).coerceIn(0f, 1f)
                    }
                    if (elapsed >= HOME_HARD_TIMEOUT_MS) {
                        break
                    }
                    delay(100L)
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
                            break
                        }
                    }
                }
            } finally {
                writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
            }
            if (axis == SeatAxis.SLIDE) {
                _passSlideProgress.value = 1f
            }
            delay(140L)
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
        val startMs = SystemClock.elapsedRealtime()
        val startProg = if (areaId == AREA_DRIVER) _driverSlideProgress.value else _passSlideProgress.value
        val dirSign = if (isDirA) -1f else 1f
        try {
            writeFunctionValue(context, axis.functionId, areaId, value)
            while (autoScope.isActive) {
                val elapsed = SystemClock.elapsedRealtime() - startMs
                if (axis == SeatAxis.SLIDE) {
                    val p = (startProg + dirSign * (elapsed / FULL_SLIDE_TRAVEL_MS)).coerceIn(0.02f, 0.98f)
                    if (areaId == AREA_DRIVER) _driverSlideProgress.value = p else _passSlideProgress.value = p
                }
                if (elapsed >= durationMs) break
                delay(28L)
            }
        } finally {
            writeFunctionValue(context, axis.functionId, areaId, 0)
        }
    }

    fun startMove(context: Context, axis: SeatAxis, isDirA: Boolean, areaId: Int = AREA_PASSENGER): Boolean {
        ensureLoaded(context)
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
        baseRecSlideMs = _recSlideMs.value
        baseRecHeightMs = _recHeightMs.value
        baseRecReclineMs = _recReclineMs.value
        _movingArea.value = areaId
        _movingAxis.value = axis

        // V16.5 长按实时线性推进协程（滑轨刻度 + 录制净秒数每 30ms 平滑线性更新）
        liveHoldTickerJob?.cancel()
        val startProg = if (areaId == AREA_DRIVER) _driverSlideProgress.value else _passSlideProgress.value
        val dirSign = if (isDirA) -1f else 1f
        liveHoldTickerJob = autoScope.launch {
            while (isActive && activeAxis == axis && activeArea == areaId) {
                val elapsed = (SystemClock.elapsedRealtime() - activeHoldStartMs).coerceAtLeast(0L)
                if (axis == SeatAxis.SLIDE) {
                    val p = (startProg + dirSign * (elapsed / FULL_SLIDE_TRAVEL_MS)).coerceIn(0f, 1f)
                    if (areaId == AREA_DRIVER) _driverSlideProgress.value = p else _passSlideProgress.value = p
                }
                if (_isRecording.value && areaId == AREA_PASSENGER && elapsed >= MIN_VALID_HOLD_MS) {
                    val signed = if (isDirA) elapsed else -elapsed
                    when (axis) {
                        SeatAxis.SLIDE -> _recSlideMs.value = (baseRecSlideMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                        SeatAxis.HEIGHT -> _recHeightMs.value = (baseRecHeightMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                        SeatAxis.RECLINE -> _recReclineMs.value = (baseRecReclineMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                        SeatAxis.CUSHION -> Unit
                    }
                }
                delay(30L)
            }
        }

        if (ok) {
            _statusText.value = "${sName}${axis.label}${dirLabel}中（松手即停）"
            scheduleSafetyStop(context, axis, areaId)
        } else {
            _statusText.value = "${sName}${axis.label}${dirLabel}（模拟演示 / 未连实车）"
        }
        return ok
    }

    fun stopAxis(context: Context, axis: SeatAxis, areaId: Int = AREA_PASSENGER) {
        liveHoldTickerJob?.cancel()
        liveHoldTickerJob = null
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        writeFunctionValue(context, axis.functionId, areaId, 0)

        val now = SystemClock.elapsedRealtime()
        val heldMs = if (activeAxis == axis && activeArea == areaId && activeHoldStartMs > 0L) {
            (now - activeHoldStartMs).coerceIn(0L, MAX_HOLD_MS)
        } else 0L
        val wasDirA = activeIsDirA

        // 最终精确结算录制净时间（过滤 <0.15s 误触抖动）
        if (_isRecording.value && areaId == AREA_PASSENGER) {
            if (heldMs >= MIN_VALID_HOLD_MS) {
                val signed = if (wasDirA) heldMs else -heldMs
                when (axis) {
                    SeatAxis.SLIDE -> _recSlideMs.value = (baseRecSlideMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                    SeatAxis.HEIGHT -> _recHeightMs.value = (baseRecHeightMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                    SeatAxis.RECLINE -> _recReclineMs.value = (baseRecReclineMs + signed).coerceIn(-HOME_HARD_TIMEOUT_MS, HOME_HARD_TIMEOUT_MS)
                    SeatAxis.CUSHION -> Unit
                }
            } else {
                // 过滤抖动，恢复按下前净值
                _recSlideMs.value = baseRecSlideMs
                _recHeightMs.value = baseRecHeightMs
                _recReclineMs.value = baseRecReclineMs
            }
        }

        if (axis == SeatAxis.SLIDE) {
            saveProgress(context)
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

    fun stopAll(context: Context, notify: Boolean = true) {
        val wasBusy = activeAxis != null || _movingAxis.value != null ||
            autoTaskJob?.isActive == true || _isAutoRunning.value ||
            liveHoldTickerJob?.isActive == true
        liveHoldTickerJob?.cancel()
        liveHoldTickerJob = null
        interruptAutoTask(context, notify = false)
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        if (wasBusy || notify) {
            listOf(AREA_DRIVER, AREA_PASSENGER).forEach { area ->
                SeatAxis.values().forEach { axis ->
                    if (area == AREA_PASSENGER && axis == SeatAxis.CUSHION) return@forEach
                    writeFunctionValue(context, axis.functionId, area, 0)
                }
            }
        }
        activeAxis = null
        activeArea = null
        activeHoldStartMs = 0L
        _movingAxis.value = null
        _movingArea.value = null
        if (notify) {
            _statusText.value = "已急停并清空全部座椅任务"
            CockpitBannerBus.show("已急停全部座椅电机")
        }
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
