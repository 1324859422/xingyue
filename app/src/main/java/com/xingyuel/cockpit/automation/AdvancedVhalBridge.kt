package com.xingyuel.cockpit.automation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.IBinder
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 2021款吉利星越L (kx11_high) 高阶原厂接口反射桥接器：
 * 纯标准反射调用（零 Root / 零 SO 注入 / 零 QNX 二进制修改），
 * 在手机或无 ECARX 环境中安全返回 null / false，绝不崩溃。
 */
data class AdvancedVhalSnapshot(
    val connected: Boolean = false,
    val actualGearNum: Int? = null,        // 1..8 表示 D1..D8 物理挡位
    val handbrakeOn: Boolean? = null,      // 手刹 (557850632 < 0.5)
    val autoHoldOn: Boolean? = null,       // AutoHold 指示灯 (557884957 > 1.0)
    val accelPedalPct: Float? = null,      // 油门开度 0..100% (559947208 / 256f)
    val brakePedalOn: Boolean? = null,     // 刹车状态 (557855126)
    val fuelPercentVhal: Float? = null,    // VHAL 油量百分比 (561024422)
    val oilTempC: Float? = null,           // 机油温度 ℃ (557843469 / 291504900)
    val oilLevelRaw: Float? = null,        // 机油液位 (557843470 / 289407747)
    val vhalRpm: Int? = null,              // VHAL 转速兜底 (559809745 / 557850019)
    val doorFlOpen: Boolean? = null,       // 主驾门 (557873268 != 2.0)
    val doorFrOpen: Boolean? = null,       // 副驾门 (557873275 != 2.0)
    val doorRlOpen: Boolean? = null,       // 左后门 (557873269 != 2.0)
    val doorRrOpen: Boolean? = null,       // 右后门 (557873276 != 2.0)
    val trunkOpenVhal: Boolean? = null,    // 后备箱 (557850628 != 2.0)
    val lowBeamOn: Boolean? = null,        // 近光灯 (557873480)
    val highBeamOn: Boolean? = null,       // 远光灯 (557873478)
    val turnLeftOn: Boolean? = null,       // 左转向灯
    val turnRightOn: Boolean? = null,      // 右转向灯
    val avm360Active: Boolean? = null,     // 360 全景状态 (587399424)
    val passengerScreenOn: Boolean? = null,// 副驾屏状态 (539495936: 1=ON亮屏, 0=OFF息屏)
    val ignitionState: Int? = null,        // 点火状态 (2097408)
    val gearRaw: Int? = null,              // 挡位枚举 (2097664)
    val ambientNight: Boolean? = null,     // 环境光感是否黑夜
    val vin: String? = null                // 车架号
)

object AdvancedVhalBridge {
    // ── ECARX ISensor IDs ──
    const val SENSOR_IGNITION = 2097408            // 0x200100
    const val IGNITION_OFF_1 = 2097410             // 0x200102
    const val IGNITION_OFF_2 = 2097411             // 0x200103
    const val IGNITION_DRIVING = 2097415           // 0x200107

    const val SENSOR_GEAR = 2097664                // 0x200200
    const val GEAR_PARK = 2097712
    const val GEAR_REVERSE = 2097728
    const val GEAR_NEUTRAL = 2097680
    const val GEAR_DRIVE = 2097696

    const val SENSOR_AMBIENT_DAYNIGHT = 2100992    // 0x200F00 (2100993=DAY, 2100994=NIGHT)
    const val SENSOR_AMBIENT_DAYNIGHT_ALT = 2101248// 0x201000 (2100993=DAY, 2100994=NIGHT)
    const val SENSOR_TWILIGHT = 2101008            // 0x200F10 (2100992=DAY, 2100993=NIGHT)
    const val DAY_VALUE = 2100993
    const val NIGHT_VALUE = 2100994
    const val TWILIGHT_DAY = 2100992
    const val TWILIGHT_NIGHT = 2100993

    const val SENSOR_FUEL_LEVEL = 1050112          // 0x100600 (bitMode quirk: 0<f<1e-20f -> bits/1000)
    const val SENSOR_RANGE = 1050624               // 0x100800
    const val SENSOR_RPM = 1050880                 // 0x100900
    const val SENSOR_TEMP_OUTDOOR = 1051392        // 0x100B00
    const val SENSOR_TEMP_INDOOR = 1051648         // 0x100C00
    const val SENSOR_DIM_CAR_SPEED = 1055232       // 0x101A00 (m/s * 3.6)
    const val SENSOR_SEAT_OCCUPIED = 2110464       // 2110210 = occupied

    // ── ECARX ICarFunction IDs ──
    const val FUNC_DAY_NIGHT_MODE = 538247424      // 0x20150100
    const val DAY_NIGHT_DAY = 538247425
    const val DAY_NIGHT_NIGHT = 538247426
    const val DAY_NIGHT_AUTO = 538247427

    const val FUNC_PASSENGER_SCREEN = 539495936    // 0x20280200 (1=ON亮屏, 0=OFF息屏)
    const val FUNC_AVM_360 = 587399424             // 0x23030100 (1=ON, 0=OFF)
    const val FUNC_TURN_LEFT = 553980160
    const val FUNC_TURN_RIGHT = 553980416
    const val ZONE_GLOBAL = Int.MIN_VALUE          // 0x80000000

    // ── CarSignalManager Raw IDs ──
    const val SIG_LOW_BEAM = 557873480
    const val SIG_HIGH_BEAM = 557873478
    const val SIG_NIGHT_MODE = 287310855
    const val SIG_TURN_LEFT = 557873487
    const val SIG_TURN_RIGHT = 557873488
    const val VHAL_AAOS_TURN_SIGNAL = 289408008    // 标准 AAOS TURN_SIGNAL_STATE (1=右, 2=左, 3=双闪)

    // ── IECarXCarProperty IDs ──
    const val PROP_PT_GEAR_ACT = 557874368         // D1..D8 (0..8)

    // ── HIDL VHAL IDs ──
    const val VHAL_HANDBRAKE = 557850632
    const val VHAL_AUTOHOLD_LAMP = 557884957
    const val VHAL_ACCEL_PEDAL = 559947208
    const val VHAL_BRAKE_PEDAL = 557855126
    const val VHAL_FUEL_PERCENT = 561024422
    const val VHAL_OIL_TEMP_1 = 557843469
    const val VHAL_OIL_TEMP_2 = 291504900
    const val VHAL_OIL_LEVEL_1 = 557843470
    const val VHAL_OIL_LEVEL_2 = 289407747
    const val VHAL_DOOR_FL = 557873268
    const val VHAL_DOOR_FR = 557873275
    const val VHAL_DOOR_RL = 557873269
    const val VHAL_DOOR_RR = 557873276
    const val VHAL_DOOR_TRUNK = 557850628
    const val VHAL_RPM_DIRECT = 559809745
    const val VHAL_RPM_HALF = 557850019

    @Volatile private var initialized = false
    @Volatile private var iCar: Any? = null
    @Volatile private var iSensor: Any? = null
    @Volatile private var iCarFunction: Any? = null
    @Volatile private var carSignalManager: Any? = null
    @Volatile private var ecarxCarProperty: Any? = null
    @Volatile private var vhalService: Any? = null

    fun ensureInit(context: Context): Boolean {
        if (initialized && (iSensor != null || iCarFunction != null || vhalService != null)) {
            return true
        }
        synchronized(this) {
            if (initialized && (iSensor != null || iCarFunction != null || vhalService != null)) {
                return true
            }
            val appCtx = context.applicationContext
            // 1. ECARX AdaptAPI Car.create(ctx)
            runCatching {
                val carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
                val createMethod = carCls.getMethod("create", Context::class.java)
                val carObj = createMethod.invoke(null, appCtx)
                iCar = carObj
                if (carObj != null) {
                    iSensor = runCatching { carObj.javaClass.getMethod("getSensorManager").invoke(carObj) }.getOrNull()
                    iCarFunction = runCatching { carObj.javaClass.getMethod("getICarFunction").invoke(carObj) }.getOrNull()
                }
            }
            // 2. Reflection CarSignalManager from ICarFunction.mVehicleHelper.mAbsVehicleList[0].mCarSignalManager
            if (carSignalManager == null && iCarFunction != null) {
                carSignalManager = resolveCarSignalManager(iCarFunction!!)
            }
            // 3. IECarXCarProperty (for D1..D8 actual gear)
            if (ecarxCarProperty == null) {
                ecarxCarProperty = resolveEcarxCarProperty()
            }
            // 4. HIDL VHAL IVehicle.getService("default", true)
            if (vhalService == null) {
                vhalService = resolveHidlVhal()
            }
            initialized = true
            return iSensor != null || iCarFunction != null || vhalService != null || ecarxCarProperty != null
        }
    }

    private fun resolveCarSignalManager(funcObj: Any): Any? {
        return runCatching {
            val helperField = findFieldRecursive(funcObj.javaClass, "mVehicleHelper") ?: return null
            helperField.isAccessible = true
            val helper = helperField.get(funcObj) ?: return null
            val listField = findFieldRecursive(helper.javaClass, "mAbsVehicleList") ?: return null
            listField.isAccessible = true
            val list = listField.get(helper) as? List<*> ?: return null
            val first = list.firstOrNull() ?: return null
            val sigField = findFieldRecursive(first.javaClass, "mCarSignalManager") ?: return null
            sigField.isAccessible = true
            sigField.get(first)
        }.getOrNull()
    }

    private fun findFieldRecursive(cls: Class<*>?, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching { return cur.getDeclaredField(name) }
            cur = cur.superclass
        }
        return null
    }

    private fun resolveEcarxCarProperty(): Any? {
        return runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "com.ecarx.car") as? IBinder ?: return null
            val stubCls = Class.forName("com.ecarx.car.IECarXCar\$Stub")
            val asInterface = stubCls.getMethod("asInterface", IBinder::class.java)
            val carSvc = asInterface.invoke(null, binder) ?: return null
            val getCarService = carSvc.javaClass.getMethod("getCarService", String::class.java)
            getCarService.invoke(carSvc, "car_signal")
        }.getOrNull()
    }

    private fun resolveHidlVhal(): Any? {
        return runCatching {
            val cls = Class.forName("android.hardware.automotive.vehicle.V2_0.IVehicle")
            val m = cls.getMethod("getService", String::class.java, Boolean::class.javaPrimitiveType)
            m.invoke(null, "default", true)
        }.getOrNull()
    }

    // ── 读取封装 ──
    fun getSensorEvent(sensorId: Int): Int? {
        val s = iSensor ?: return null
        return runCatching {
            val m = s.javaClass.getMethod("getSensorEvent", Int::class.javaPrimitiveType)
            val res = m.invoke(s, sensorId)
            when (res) {
                is Int -> if (res == -1) null else res
                else -> null
            }
        }.getOrNull()
    }

    fun getSensorLatestFloat(sensorId: Int): Float? {
        val s = iSensor ?: return null
        return runCatching {
            val m = s.javaClass.getMethod("getSensorLatestValue", Int::class.javaPrimitiveType)
            val res = m.invoke(s, sensorId)
            val f = when (res) {
                is Float -> res
                is Double -> res.toFloat()
                is Number -> res.toFloat()
                else -> return null
            }
            if (!f.isFinite()) return null
            if (sensorId == SENSOR_FUEL_LEVEL && f > 0f && f < 1e-20f) {
                f.toRawBits() / 1000f
            } else f
        }.getOrNull()
    }

    fun getFunctionValue(funcId: Int, zone: Int = ZONE_GLOBAL): Int? {
        val fn = iCarFunction ?: return null
        return runCatching {
            val m = fn.javaClass.getMethod("getFunctionValue", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            val res = m.invoke(fn, funcId, zone) as? Int
            if (res != null && res != 0xFF) res else null
        }.getOrElse {
            runCatching {
                val m1 = fn.javaClass.getMethod("getFunctionValue", Int::class.javaPrimitiveType)
                val res = m1.invoke(fn, funcId) as? Int
                if (res != null && res != 0xFF) res else null
            }.getOrNull()
        }
    }

    fun setFunctionValue(funcId: Int, value: Int, zone: Int = ZONE_GLOBAL): Boolean {
        val fn = iCarFunction ?: return false
        val ok2 = runCatching {
            val m = fn.javaClass.getMethod(
                "setFunctionValue",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            val res = m.invoke(fn, funcId, zone, value)
            (res as? Boolean) ?: true
        }.getOrDefault(false)
        if (ok2) return true
        return runCatching {
            val m = fn.javaClass.getMethod(
                "setFunctionValue",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            val res = m.invoke(fn, funcId, value)
            (res as? Boolean) ?: true
        }.getOrDefault(false)
    }

    private fun getSignalInt(propId: Int): Int? {
        val sm = carSignalManager ?: return null
        return runCatching {
            val m = sm.javaClass.getMethod("getIntProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            m.invoke(sm, propId, 0) as? Int
        }.getOrElse {
            runCatching {
                val m1 = sm.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val res = m1.invoke(sm, propId, 0)
                when (res) {
                    is Int -> res
                    is Number -> res.toInt()
                    else -> null
                }
            }.getOrNull()
        }
    }

    private fun getActualGearD1ToD8(): Int? {
        val prop = ecarxCarProperty ?: return null
        for (zone in intArrayOf(0, 1)) {
            val v = runCatching {
                val m = prop.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val obj = m.invoke(prop, PROP_PT_GEAR_ACT, zone) ?: return@runCatching null
                when (obj) {
                    is Number -> obj.toInt()
                    else -> {
                        val valField = findFieldRecursive(obj.javaClass, "value")
                        if (valField != null) {
                            valField.isAccessible = true
                            (valField.get(obj) as? Number)?.toInt()
                        } else null
                    }
                }
            }.getOrNull()
            if (v != null && v in 1..8) return v
        }
        return null
    }

    private fun readVhalPropValue(propId: Int, areaId: Int = 0): Float? {
        val vh = vhalService ?: return null
        return runCatching {
            val reqCls = Class.forName("android.hardware.automotive.vehicle.V2_0.VehiclePropValue")
            val req = reqCls.getDeclaredConstructor().newInstance()
            reqCls.getField("prop").setInt(req, propId)
            reqCls.getField("areaId").setInt(req, areaId)
            val holder = arrayOfNulls<Any>(1)
            val cbCls = Class.forName("android.hardware.automotive.vehicle.V2_0.IVehicle\$getCallback")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                cbCls.classLoader,
                arrayOf(cbCls)
            ) { _, method, args ->
                if (method.name == "onValues" && args != null && args.size >= 2) {
                    val status = (args[0] as? Int) ?: -1
                    if (status == 0) holder[0] = args[1]
                }
                null
            }
            val getM: Method = vh.javaClass.getMethod("get", reqCls, cbCls)
            getM.invoke(vh, req, proxy)
            val propVal = holder[0] ?: return null
            val vObj = reqCls.getField("value").get(propVal) ?: return null
            val floatVec = vObj.javaClass.getField("floatValues").get(vObj) as? List<*>
            if (!floatVec.isNullOrEmpty()) {
                val f = (floatVec[0] as? Number)?.toFloat()
                if (f != null && f.isFinite()) return f
            }
            val intVec = vObj.javaClass.getField("int32Values").get(vObj) as? List<*>
            if (!intVec.isNullOrEmpty()) {
                val i = (intVec[0] as? Number)?.toFloat()
                if (i != null && i.isFinite()) return i
            }
            val byteVec = vObj.javaClass.getField("bytes").get(vObj) as? List<*>
            if (propId == VHAL_FUEL_PERCENT && byteVec != null && byteVec.size >= 8) {
                val arr = ByteArray(8) { idx -> (byteVec[idx] as? Number)?.toByte() ?: 0 }
                val bb = ByteBuffer.wrap(arr).order(ByteOrder.LITTLE_ENDIAN)
                val avail = bb.int
                val pct = bb.int
                if (avail == 1 && pct in 0..100) return pct.toFloat()
            }
            null
        }.getOrNull()
    }

    // ── 便捷状态判断与控制 ──
    fun getIgnitionState(context: Context): Int? {
        ensureInit(context)
        return getSensorEvent(SENSOR_IGNITION)
    }

    fun getGearRaw(context: Context): Int? {
        ensureInit(context)
        return getSensorEvent(SENSOR_GEAR)
    }

    fun isNightBySensor(context: Context): Boolean? {
        ensureInit(context)
        val s1 = getSensorEvent(SENSOR_AMBIENT_DAYNIGHT)
        if (s1 == NIGHT_VALUE) return true
        if (s1 == DAY_VALUE) return false
        val s2 = getSensorEvent(SENSOR_AMBIENT_DAYNIGHT_ALT)
        if (s2 == NIGHT_VALUE) return true
        if (s2 == DAY_VALUE) return false
        val tw = getSensorEvent(SENSOR_TWILIGHT)
        if (tw == TWILIGHT_NIGHT) return true
        if (tw == TWILIGHT_DAY) return false
        val low = getSignalInt(SIG_LOW_BEAM)
        if (low != null) return low > 0
        return null
    }

    fun isAvm360Active(context: Context): Boolean? {
        ensureInit(context)
        val v = getFunctionValue(FUNC_AVM_360, 0) ?: getFunctionValue(FUNC_AVM_360, ZONE_GLOBAL)
        return when (v) {
            1 -> true
            0 -> false
            else -> null
        }
    }

    @Volatile private var lastAvmWriteMs: Long = 0L
    @Volatile private var lastAvmWriteState: Boolean? = null
    @Volatile private var workingAvmZone: Int? = null
    private const val AVM_WRITE_COOLDOWN_MS = 2500L

    fun setAvm360(context: Context, on: Boolean): Boolean {
        ensureInit(context)
        val activeNow = isAvm360Active(context)
        if (activeNow == on) {
            com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(on)
            if (!on) SteeringAngle360Controller.resetState()
            return true
        }
        val now = System.currentTimeMillis()
        if (lastAvmWriteState == on && (now - lastAvmWriteMs) < AVM_WRITE_COOLDOWN_MS) {
            return false
        }
        lastAvmWriteMs = now
        lastAvmWriteState = on

        val v = if (on) 1 else 0
        // V17.12 保守单写策略：记住上次成功的 zone，避免双写卡死亿咖通 360 泊车服务
        val preferredZone = workingAvmZone ?: 0
        val ok = if (setFunctionValue(FUNC_AVM_360, v, preferredZone)) {
            workingAvmZone = preferredZone
            true
        } else if (workingAvmZone == null) {
            val altZone = if (preferredZone == 0) ZONE_GLOBAL else 0
            if (setFunctionValue(FUNC_AVM_360, v, altZone)) {
                workingAvmZone = altZone
                true
            } else false
        } else false

        if (ok) {
            com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(on)
        } else if (!on) {
            // 即使底层写失败，用户明确请求关闭时也清理本地状态，避免永远卡在「360中」
            com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(false)
        }
        if (!on) {
            SteeringAngle360Controller.resetState()
        }
        return ok
    }

    fun launchAvm360(context: Context): Boolean {
        // 先检测原车 360（含转向灯自动弹出的 360）是否已经打开；已打开直接跳过，绝不重复写入/拉起
        if (isAvm360Active(context) == true) {
            com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(true)
            return true
        }
        val vhalOk = setAvm360(context, true)
        if (vhalOk) {
            // V17.15 实车开机后 VHAL setFunction 可能仅返回 IPC 成功但泊车服务未就绪；等待确认一次，未拉起则兜底拉起 Activity
            runCatching { Thread.sleep(650L) }
            if (isAvm360Active(context) == true) {
                com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(true)
                return true
            }
        }
        val started = runCatching {
            val intent = Intent().apply {
                component = ComponentName("com.ecarx.parking", "com.ecarx.parking.MainAvmActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) {
            com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(true)
        }
        return started || vhalOk
    }

    fun toggleAvm360(context: Context, fallbackCurrentlyOn: Boolean = false): Boolean {
        val activeNow = isAvm360Active(context) ?: fallbackCurrentlyOn
        return if (activeNow) {
            setAvm360(context, false)
            false
        } else {
            launchAvm360(context)
        }
    }

    fun setDayNightMode(context: Context, night: Boolean): Boolean {
        ensureInit(context)
        val v = if (night) DAY_NIGHT_NIGHT else DAY_NIGHT_DAY
        return setFunctionValue(FUNC_DAY_NIGHT_MODE, v, ZONE_GLOBAL) ||
            setFunctionValue(FUNC_DAY_NIGHT_MODE, v, 0)
    }

    fun setPassengerScreen(context: Context, on: Boolean): Boolean {
        ensureInit(context)
        // V15.26.0 实车视频 35835.mp4 确认修正（2021款星越L kx11_high：1 = 点亮开启，0 = 息屏关闭）
        val v = if (on) 1 else 0
        return setFunctionValue(FUNC_PASSENGER_SCREEN, v, ZONE_GLOBAL) ||
            setFunctionValue(FUNC_PASSENGER_SCREEN, v, 0)
    }

    private fun readEcarxPropertyInt(propId: Int): Int? {
        val prop = ecarxCarProperty ?: return null
        for (zone in intArrayOf(0, 1, ZONE_GLOBAL)) {
            val v = runCatching {
                val m = prop.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val obj = m.invoke(prop, propId, zone) ?: return@runCatching null
                when (obj) {
                    is Number -> obj.toInt()
                    else -> {
                        val valField = findFieldRecursive(obj.javaClass, "value")
                        if (valField != null) {
                            valField.isAccessible = true
                            (valField.get(obj) as? Number)?.toInt()
                        } else null
                    }
                }
            }.getOrNull()
            if (v != null && v != -1 && v != 0xFF) return v
        }
        return null
    }

    /**
     * V15.27.0 实车左右转向灯 4 路全通道读取：
     * 1) ECARX ICarFunction (双 zone: ZONE_GLOBAL / 0)
     * 2) CarSignalManager (SIG_TURN_LEFT / SIG_TURN_RIGHT)
     * 3) HIDL VHAL (557873487 / 557873488 + 标准 AAOS TURN_SIGNAL_STATE 289408008)
     * 4) IECarXCarProperty 兜底
     */
    fun readTurnSignals(context: Context): Pair<Boolean?, Boolean?> {
        ensureInit(context)
        val tlRaw = getFunctionValue(FUNC_TURN_LEFT, ZONE_GLOBAL)
            ?: getFunctionValue(FUNC_TURN_LEFT, 0)
            ?: getSignalInt(SIG_TURN_LEFT)
            ?: readVhalPropValue(SIG_TURN_LEFT, 0)?.toInt()
            ?: readEcarxPropertyInt(SIG_TURN_LEFT)
        val trRaw = getFunctionValue(FUNC_TURN_RIGHT, ZONE_GLOBAL)
            ?: getFunctionValue(FUNC_TURN_RIGHT, 0)
            ?: getSignalInt(SIG_TURN_RIGHT)
            ?: readVhalPropValue(SIG_TURN_RIGHT, 0)?.toInt()
            ?: readEcarxPropertyInt(SIG_TURN_RIGHT)

        var leftOn = tlRaw?.let { it > 0 && it != 0xFF }
        var rightOn = trRaw?.let { it > 0 && it != 0xFF }

        if (leftOn == null && rightOn == null) {
            val aaosTurn = readVhalPropValue(VHAL_AAOS_TURN_SIGNAL, 0)?.toInt()
                ?: getSignalInt(VHAL_AAOS_TURN_SIGNAL)
            if (aaosTurn != null && aaosTurn in 0..3) {
                rightOn = (aaosTurn and 1) != 0
                leftOn = (aaosTurn and 2) != 0
            }
        }
        return leftOn to rightOn
    }

    fun readSnapshot(context: Context): AdvancedVhalSnapshot {
        ensureInit(context)
        val hasAny = iSensor != null || iCarFunction != null || vhalService != null || ecarxCarProperty != null
        if (!hasAny) return AdvancedVhalSnapshot(connected = false)

        val handbrakeRaw = readVhalPropValue(VHAL_HANDBRAKE, 0)
        val autoHoldRaw = readVhalPropValue(VHAL_AUTOHOLD_LAMP, 0)
        val accelRaw = readVhalPropValue(VHAL_ACCEL_PEDAL, 0)
        val brakeRaw = readVhalPropValue(VHAL_BRAKE_PEDAL, 0)
        val fuelPctRaw = readVhalPropValue(VHAL_FUEL_PERCENT, 1)
        val oilTempRaw = readVhalPropValue(VHAL_OIL_TEMP_1, 0) ?: readVhalPropValue(VHAL_OIL_TEMP_2, 0)
        val oilLevelRaw = readVhalPropValue(VHAL_OIL_LEVEL_1, 0) ?: readVhalPropValue(VHAL_OIL_LEVEL_2, 0)
        val rpmDirect = readVhalPropValue(VHAL_RPM_DIRECT, 0)
        val rpmHalf = readVhalPropValue(VHAL_RPM_HALF, 1)

        val fl = readVhalPropValue(VHAL_DOOR_FL, 0)
        val fr = readVhalPropValue(VHAL_DOOR_FR, 0)
        val rl = readVhalPropValue(VHAL_DOOR_RL, 0)
        val rr = readVhalPropValue(VHAL_DOOR_RR, 0)
        val tr = readVhalPropValue(VHAL_DOOR_TRUNK, 0)

        val (turnLeftResolved, turnRightResolved) = readTurnSignals(context)
        val lowBeamVal = getSignalInt(SIG_LOW_BEAM) ?: readVhalPropValue(SIG_LOW_BEAM, 0)?.toInt()
        val highBeamVal = getSignalInt(SIG_HIGH_BEAM) ?: readVhalPropValue(SIG_HIGH_BEAM, 0)?.toInt()
        val psd = getFunctionValue(FUNC_PASSENGER_SCREEN, ZONE_GLOBAL) ?: getFunctionValue(FUNC_PASSENGER_SCREEN, 0)
        val avm = getFunctionValue(FUNC_AVM_360, 0) ?: getFunctionValue(FUNC_AVM_360, ZONE_GLOBAL)

        val vinStr = runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            val v = sp.getMethod("get", String::class.java, String::class.java)
                .invoke(null, "persist.device.vin", "") as? String
            v?.takeIf { it.isNotBlank() }
        }.getOrNull()

        return AdvancedVhalSnapshot(
            connected = true,
            actualGearNum = getActualGearD1ToD8(),
            handbrakeOn = handbrakeRaw?.let { it < 0.5f },
            autoHoldOn = autoHoldRaw?.let { it > 1.0f },
            accelPedalPct = accelRaw?.let { (it / 256f).coerceIn(0f, 100f) },
            brakePedalOn = brakeRaw?.let { it > 0.5f },
            fuelPercentVhal = fuelPctRaw?.takeIf { it in 0f..100f },
            oilTempC = oilTempRaw?.takeIf { it in -40f..180f },
            oilLevelRaw = oilLevelRaw,
            vhalRpm = when {
                rpmDirect != null && rpmDirect in 0f..9000f -> rpmDirect.toInt()
                rpmHalf != null && rpmHalf in 0f..18000f -> (rpmHalf / 2f).toInt()
                else -> null
            },
            doorFlOpen = fl?.let { it != 2.0f },
            doorFrOpen = fr?.let { it != 2.0f },
            doorRlOpen = rl?.let { it != 2.0f },
            doorRrOpen = rr?.let { it != 2.0f },
            trunkOpenVhal = tr?.let { it != 2.0f },
            lowBeamOn = lowBeamVal?.let { it > 0 },
            highBeamOn = highBeamVal?.let { it > 0 },
            turnLeftOn = turnLeftResolved,
            turnRightOn = turnRightResolved,
            avm360Active = avm?.let { it == 1 },
            passengerScreenOn = when (psd) {
                1 -> true
                0 -> false
                else -> null
            },
            ignitionState = getSensorEvent(SENSOR_IGNITION),
            gearRaw = getSensorEvent(SENSOR_GEAR),
            ambientNight = isNightBySensor(context),
            vin = vinStr
        )
    }
}
