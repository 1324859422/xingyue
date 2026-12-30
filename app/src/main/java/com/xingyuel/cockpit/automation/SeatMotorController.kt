package com.xingyuel.cockpit.automation

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    RECLINE("recline", "靠背", "前倾", "后仰", 755171840, 755171841, 755171842, 755172352),
    CUSHION("cushion", "坐垫", "抬起", "放下", 755171584, 755171585, 755171586, 755172096)
}

/**
 * V15.95 主/副驾座椅四轴电动调节控制器（基于 ECARX / GlyCar functionId）：
 * - areaId = 1（主驾，部分车型/固件可能仅允许 P 挡下发或仅开放记忆位）
 * - areaId = 4（副驾，实车反编译已确认）
 * - 按住写入方向值开始移动，松手立即写入 0 停止
 * - 单次连续移动最长 15 秒自动保护停机
 * - 支持每侧每轴独立方向反转（持久化）
 */
object SeatMotorController {
    private const val PREFS = "xyl_seat_motor_prefs"
    const val AREA_DRIVER = 1
    const val AREA_PASSENGER = 4
    private const val MAX_HOLD_MS = 15_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeArea: Int? = null
    private var activeAxis: SeatAxis? = null
    private var safetyStopRunnable: Runnable? = null

    private val _statusText = MutableStateFlow("待机（按住按钮移动，松手即停）")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _movingAxis = MutableStateFlow<SeatAxis?>(null)
    val movingAxis: StateFlow<SeatAxis?> = _movingAxis.asStateFlow()

    private val _movingArea = MutableStateFlow<Int?>(null)
    val movingArea: StateFlow<Int?> = _movingArea.asStateFlow()

    private val _reversedMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val reversedMap: StateFlow<Map<String, Boolean>> = _reversedMap.asStateFlow()

    private var loaded = false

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
                // 兼容旧版副驾键 rev_${axis.key}
                val fallback = if (area == AREA_PASSENGER) sp.getBoolean("rev_${axis.key}", false) else false
                map[k] = sp.getBoolean("rev_$k", fallback)
            }
        }
        _reversedMap.value = map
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
        _statusText.value = "${seatName(areaId)}${axis.label}方向已${if (next) "反转" else "恢复默认"}"
    }

    fun startMove(context: Context, axis: SeatAxis, isDirA: Boolean, areaId: Int = AREA_PASSENGER): Boolean {
        ensureLoaded(context)
        val useDirA = if (isReversed(context, axis, areaId)) !isDirA else isDirA
        val value = if (useDirA) axis.dirAValue else axis.dirBValue
        val dirLabel = if (isDirA) axis.dirALabel else axis.dirBLabel
        val sName = seatName(areaId)

        if ((activeAxis != null && activeAxis != axis) || (activeArea != null && activeArea != areaId)) {
            stopAxis(context, activeAxis!!, activeArea ?: AREA_PASSENGER)
        }

        val ok = writeFunctionValue(context, axis.functionId, areaId, value)
        if (ok) {
            activeArea = areaId
            activeAxis = axis
            _movingArea.value = areaId
            _movingAxis.value = axis
            _statusText.value = "${sName}${axis.label}${dirLabel} 中（松手停止）"
            scheduleSafetyStop(context, axis, areaId)
        } else {
            _statusText.value = "${sName}${axis.label}下发失败（${if (areaId == AREA_DRIVER) "主驾可能受 P 挡或车机权限限制" else "请确认已连接实车"}）"
        }
        return ok
    }

    fun stopAxis(context: Context, axis: SeatAxis, areaId: Int = AREA_PASSENGER) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        writeFunctionValue(context, axis.functionId, areaId, 0)
        if (activeAxis == axis && activeArea == areaId) {
            activeAxis = null
            activeArea = null
            _movingAxis.value = null
            _movingArea.value = null
            _statusText.value = "已停止（${seatName(areaId)}${axis.label}）"
        }
    }

    fun stopAll(context: Context) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        listOf(AREA_DRIVER, AREA_PASSENGER).forEach { area ->
            SeatAxis.values().forEach { axis ->
                writeFunctionValue(context, axis.functionId, area, 0)
            }
        }
        activeAxis = null
        activeArea = null
        _movingAxis.value = null
        _movingArea.value = null
        _statusText.value = "已发送全部停止指令"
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
}
