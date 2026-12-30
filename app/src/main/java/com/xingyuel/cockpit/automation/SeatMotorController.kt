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
 * V15.92 副驾座椅四轴电动调节控制器（基于反编译核验的 ECARX / GlyCar functionId）：
 * - areaId = 4（副驾）
 * - 按住写入方向值开始移动，松手立即写入 0 停止
 * - 单次连续移动最长 15 秒自动保护停机
 * - 支持每轴独立方向反转（持久化）
 */
object SeatMotorController {
    private const val PREFS = "xyl_seat_motor_prefs"
    private const val AREA_PASSENGER = 4
    private const val MAX_HOLD_MS = 15_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeAxis: SeatAxis? = null
    private var safetyStopRunnable: Runnable? = null

    private val _statusText = MutableStateFlow("待机（按住按钮移动，松手即停）")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _movingAxis = MutableStateFlow<SeatAxis?>(null)
    val movingAxis: StateFlow<SeatAxis?> = _movingAxis.asStateFlow()

    private val _reversedMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val reversedMap: StateFlow<Map<String, Boolean>> = _reversedMap.asStateFlow()

    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _reversedMap.value = SeatAxis.values().associate { it.key to sp.getBoolean("rev_${it.key}", false) }
    }

    fun isReversed(context: Context, axis: SeatAxis): Boolean {
        ensureLoaded(context)
        return _reversedMap.value[axis.key] == true
    }

    fun toggleReversed(context: Context, axis: SeatAxis) {
        ensureLoaded(context)
        val next = !isReversed(context, axis)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("rev_${axis.key}", next)
            .apply()
        _reversedMap.value = _reversedMap.value.toMutableMap().apply { put(axis.key, next) }
        _statusText.value = "${axis.label}方向已${if (next) "反转" else "恢复默认"}"
    }

    fun startMove(context: Context, axis: SeatAxis, isDirA: Boolean): Boolean {
        ensureLoaded(context)
        val useDirA = if (isReversed(context, axis)) !isDirA else isDirA
        val value = if (useDirA) axis.dirAValue else axis.dirBValue
        val dirLabel = if (isDirA) axis.dirALabel else axis.dirBLabel

        // 切换轴前先停掉上一轴，防双电机冲突
        if (activeAxis != null && activeAxis != axis) {
            stopAxis(context, activeAxis!!)
        }

        val ok = writeFunctionValue(context, axis.functionId, AREA_PASSENGER, value)
        if (ok) {
            activeAxis = axis
            _movingAxis.value = axis
            _statusText.value = "副驾${axis.label}$dirLabel 中（松手停止）"
            scheduleSafetyStop(context, axis)
        } else {
            _statusText.value = "下发失败：未连接车控服务（请在实车测试）"
        }
        return ok
    }

    fun stopAxis(context: Context, axis: SeatAxis) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
        if (activeAxis == axis) {
            activeAxis = null
            _movingAxis.value = null
            _statusText.value = "已停止（${axis.label}）"
        }
    }

    fun stopAll(context: Context) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyStopRunnable = null
        SeatAxis.values().forEach { axis ->
            writeFunctionValue(context, axis.functionId, AREA_PASSENGER, 0)
        }
        activeAxis = null
        _movingAxis.value = null
        _statusText.value = "已发送全部停止指令"
    }

    private fun scheduleSafetyStop(context: Context, axis: SeatAxis) {
        safetyStopRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            stopAxis(context, axis)
            _statusText.value = "已达 15 秒安全上限，自动停止"
        }
        safetyStopRunnable = r
        mainHandler.postDelayed(r, MAX_HOLD_MS)
    }

    private fun writeFunctionValue(context: Context, functionId: Int, areaId: Int, value: Int): Boolean {
        // 1. 优先尝试 ECARX Car Function API（三参优先，两参兜底）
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

        // 2. 兜底尝试吉利 GlyCar setIntProperty
        return runCatching {
            val glyCls = Class.forName("com.geely.os.car.GlyCar")
            val glyObj = glyCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext) ?: return@runCatching false
            val m3 = glyObj.javaClass.getMethod("setIntProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            (m3.invoke(glyObj, functionId, areaId, value) as? Boolean) ?: true
        }.getOrDefault(false)
    }
}
