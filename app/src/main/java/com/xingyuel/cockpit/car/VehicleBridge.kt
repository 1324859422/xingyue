package com.xingyuel.cockpit.car

import android.content.Context
import com.geely.os.car.GlyCar
import com.geely.os.car.IGlyCar
import com.xingyuel.cockpit.bridge.ApiCallTracker

data class HvacLiveState(
    val powerOn: Boolean? = null,
    val acOn: Boolean? = null,
    val autoOn: Boolean? = null,
    val frontDefrostOn: Boolean? = null,
    val rearDefrostOn: Boolean? = null,
    val recirculationOn: Boolean? = null,
    val fanLevel: Int? = null,
    val driverTempC: Float? = null,
    val passTempC: Float? = null
)

data class VehicleSnapshot(
    val ecarxAvailable: Boolean = false,
    val statusMessage: String = "模拟模式（未检测到原厂 ECARX 服务）",
    val speedKmh: Int? = null,
    val rpm: Int? = null,
    val voltage: Float? = null,
    val coolantC: Int? = null,
    val indoorTempC: Float? = null,
    val ambientTempC: Float? = null,
    val brakePercent: Float? = null,
    val accelPercent: Float? = null,
    val rangeKm: Int? = null,
    val odoKm: Int? = null,
    val avgFuelL100: Float? = null,
    val maintKm: Int? = null,
    val maintDays: Int? = null,
    val oilLevelPct: Int? = null,
    val steeringAngleRaw: Float? = null,
    val fuelPercent: Float = 0f,
    val fuelLiters: Float = 0f,
    val gear: String = "P",
    val driverSeatHeat: Int = 0,
    val passengerSeatHeat: Int = 0,
    val driverSeatVent: Int = 0,
    val passengerSeatVent: Int = 0,
    val driverSeatMemory: Int = 0,
    val passengerSeatMemory: Int = 0,
    val steeringHeat: Int = 0,
    val recirculationOn: Boolean = false,
    val rearDefrostOn: Boolean = false,
    val hdcOn: Boolean = false,
    val wiperServiceOn: Boolean = false,
    val trunkState: Int = CarProperties.TRUNK_STATE_UNKNOWN,
    val trunkOpen: Boolean = false,
    val doorOpen: Boolean = false,
    val doorFlOpen: Boolean = false,
    val doorFrOpen: Boolean = false,
    val doorRlOpen: Boolean = false,
    val doorRrOpen: Boolean = false,
    val tpmsFlBar: Float? = null,
    val tpmsFrBar: Float? = null,
    val tpmsRlBar: Float? = null,
    val tpmsRrBar: Float? = null,
    val tpmsFlTempC: Int? = null,
    val tpmsFrTempC: Int? = null,
    val tpmsRlTempC: Int? = null,
    val tpmsRrTempC: Int? = null,
    val tpmsIsLive: Boolean = false
)

/**
 * 车控与实车传感器桥接层：
 * 1. 优先读取吉利 ECARX ISensor 实车数据（油量、续航、车速、室内/室外温度、刹车/油门深度、水温等）
 * 2. 尝试通过 AAOS CarPropertyManager 反射读取发动机转速与冷却液温度
 * 3. 支持原厂后备箱状态读取与「打开 / 中途暂停 / 关闭」完整控制
 */
class VehicleBridge(private val context: Context) {
    private var glyCar: IGlyCar? = null
    private var aaosPropManager: Any? = null
    private var pausedWhileClosing: Boolean = false
    val isConnected: Boolean
        get() = runCatching { glyCar?.isConnected == true }.getOrDefault(false)

    companion object {
        // 已在星越L 开源项目验证的 ECARX ISensor ID
        private const val SENSOR_CAR_SPEED = 0x100100
        private const val SENSOR_CAR_SPEED_IPK = 0x101A00
        private const val SENSOR_COOLANT_KX11 = 0x100F00
        private const val SENSOR_ACCEL_G = 0x101700
        private const val SENSOR_PM25_INDOOR = 0x100300
        private const val SENSOR_RPM_KX11 = 0x100900           // 2021款星越L实车验证发动机转速 (816 -> 750 rpm)
        private const val SENSOR_RPM = 0x100200                // 旧版兼容兜底
        private const val SENSOR_ODO = 0x100700                // 2021款星越L实车验证总里程 km (24401)
        private const val SENSOR_AVG_FUEL = 0x102400           // 2021款星越L实车验证平均油耗 L/100km (10.6->10.7)
        private const val SENSOR_OIL_LEVEL = 0x102700          // 2021款星越L实车验证机油液位 % (100)
        private const val SENSOR_MAINT_KM = 0x403000           // 2021款星越L实车验证保养剩余里程 km (5967)
        private const val SENSOR_MAINT_HOURS = 0x403100        // 2021款星越L实车验证保养剩余小时 (1488h = 62天)
        private const val SENSOR_MAINT_HOURS_ALT = 0x405200    // 备用保养剩余小时 (1488h = 62天)
        private const val SENSOR_STEERING_CAND = 0x101000      // 疑似方向盘转角 / 坡度候选 ID
        private const val SENSOR_FUEL_LEVEL = 0x100600         // 1050112 (部分固件返回毫升)
        private const val SENSOR_RANGE = 0x100800              // 1050624 总续航 km
        private const val SENSOR_COOLANT_TEMP = 0x100A00       // 冷却液水温
        private const val SENSOR_AMBIENT_TEMP = 0x100B00       // 室外温度
        private const val SENSOR_INDOOR_TEMP = 0x100C00        // 1051648 室内温度
        private const val SENSOR_BRAKE_DEPTH = 0x101300        // 1053440 刹车踏板深度
        private const val SENSOR_ACCEL_DEPTH = 0x101400        // 1053696 油门踏板深度
        private const val SENSOR_RANGE_FUEL = 0x101800         // 1054720 燃油续航 km
        private const val SENSOR_GEAR = 0x200200               // 挡位事件
        private const val SENSOR_DOOR_OPEN = 0x200400          // 车门开关事件（避开 0x200100 点火状态冲突）
        private const val SENSOR_FUEL_PERCENT = 0x404500       // 4211968 油量 %
        // V15.6.0 实车实锤 2021款星越L 四轮胎压(kPa)与四轮胎温(°C)
        private const val SENSOR_TPMS_FL_KPA = 0x500100        // 左前胎压 kPa (÷100 = bar)
        private const val SENSOR_TPMS_FR_KPA = 0x500200        // 右前胎压 kPa
        private const val SENSOR_TPMS_RL_KPA = 0x500300        // 左后胎压 kPa
        private const val SENSOR_TPMS_RR_KPA = 0x500400        // 右后胎压 kPa
        private const val SENSOR_TPMS_FL_TEMP = 0x500500       // 左前胎温 °C
        private const val SENSOR_TPMS_FR_TEMP = 0x500600       // 右前胎温 °C
        private const val SENSOR_TPMS_RL_TEMP = 0x500700       // 左后胎温 °C
        private const val SENSOR_TPMS_RR_TEMP = 0x500800       // 右后胎温 °C

        // AAOS VehiclePropertyIds 兜底
        private const val AAOS_ENGINE_RPM = 291504897
        private const val AAOS_PERF_VEHICLE_SPEED = 291504647
        private const val AAOS_COOLANT_TEMP = 291504901
    }

    fun tryConnect(): Boolean {
        initAaosPropertyManager()
        return try {
            val car = GlyCar.get(context.applicationContext)
            glyCar = car
            car != null && car.isConnected
        } catch (_: Throwable) {
            glyCar = null
            false
        }
    }

    private fun initAaosPropertyManager() {
        try {
            val carCls = Class.forName("android.car.Car")
            val createCar = carCls.getMethod("createCar", Context::class.java)
            val carObj = createCar.invoke(null, context.applicationContext) ?: return
            val getMgr = carCls.getMethod("getCarManager", String::class.java)
            aaosPropManager = getMgr.invoke(carObj, "property")
        } catch (_: Throwable) {
            aaosPropManager = null
        }
    }

    private fun readAaosFloat(propId: Int): Float? {
        val mgr = aaosPropManager ?: return null
        return try {
            val intType = java.lang.Integer.TYPE
            val m = mgr.javaClass.getMethod("getFloatProperty", intType, intType)
            for (area in intArrayOf(0, 0x10000000)) {
                val v = try { m.invoke(mgr, propId, area) as? Float } catch (_: Throwable) { null }
                if (v != null && !v.isNaN() && v > -900f) return v
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /** V14.0 尝试通过 AAOS VehiclePropertyIds.TIRE_PRESSURE (0x17600309) 读取四轮胎压 */
    private fun readAaosTirePressureBar(areaId: Int): Float? {
        val mgr = aaosPropManager ?: return null
        return try {
            val intType = java.lang.Integer.TYPE
            val m = mgr.javaClass.getMethod("getFloatProperty", intType, intType)
            val v = m.invoke(mgr, CarProperties.AAOS_TIRE_PRESSURE, areaId) as? Float ?: return null
            if (v.isNaN() || v.isInfinite() || v <= 0f) return null
            // kPa -> bar (标准胎压 200~320 kPa -> 2.0~3.2 bar；过滤吉利休眠占位值 3.50 bar)
            val bar = if (v > 20f) v / 100f else v
            if (bar in 0.5f..3.45f) bar else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun safeSensor(car: IGlyCar, id: Int, minVal: Float, maxVal: Float): Float? {
        val v = runCatching { car.getSensorValue(id) }.getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite()) return null
        if (v < minVal || v > maxVal) return null
        return v
    }

    /** 对比 0x101A00（仪表直读车速）与 0x100100（轮速 m/s），自动识别单位，让表显车速与原厂仪表 1:1 对齐 */
    private fun readClusterMatchedSpeedKmh(car: IGlyCar): Float? {
        val baseMs = safeSensor(car, SENSOR_CAR_SPEED, 0f, 90f)
            ?: readAaosFloat(AAOS_PERF_VEHICLE_SPEED)?.takeIf { it in 0f..90f }
        val ipkRaw = safeSensor(car, SENSOR_CAR_SPEED_IPK, 0f, 300f)
        if (ipkRaw != null) {
            val ipkKmh = when {
                baseMs != null && baseMs >= 1.0f -> {
                    // 若 ipkRaw 远大于 m/s 基准值，说明固件已直接输出 km/h；否则按 m/s × 3.6 换算
                    if (ipkRaw > baseMs * 2.1f) ipkRaw else ipkRaw * 3.6f
                }
                ipkRaw > 90f -> ipkRaw
                else -> ipkRaw * 3.6f
            }
            return ipkKmh.coerceIn(0f, 300f)
        }
        return baseMs?.let { (it * 3.6f).coerceIn(0f, 300f) }
    }

    private fun readRealGear(car: IGlyCar, fallback: String): String {
        val ev = runCatching { car.getSensorEvent(SENSOR_GEAR) }.getOrDefault(0)
        return when (ev) {
            0x200230 -> "P"
            0x200240 -> "R"
            0x200210 -> "N"
            0x200220 -> "D"
            in 0x200201..0x20020A -> "M${ev - 0x200200}"
            else -> when (ev and 0xFF) {
                0x30, 1 -> "P"
                0x40, 2 -> "R"
                0x10, 3 -> "N"
                0x20, 4 -> "D"
                else -> fallback
            }
        }
    }

    /** 仅读取方向盘转角单传感器（耗时 <0.3ms），供方向盘/前轮动态建模 30Hz 零延迟实时渲染 */
    fun readUltraFastSteeringDeg(): Float? {
        val car = glyCar
        if (car == null || !car.isConnected) return null
        return safeSensor(car, SENSOR_STEERING_CAND, -15f, 15f)
            ?.let { Math.toDegrees(it.toDouble()).toFloat() }
    }

    /**
     * V13.4 高频轻量刷新（100ms / 10Hz 丝滑模式）：
     * 仅读取车速、转速、油门、刹车、方向盘转角与挡位，耗时 <2ms，让实时监控与动态建模跟原厂仪表一样丝滑
     */
    fun readFastDrivingTelemetry(prev: VehicleSnapshot): VehicleSnapshot {
        val car = glyCar
        if (car == null || !car.isConnected) return prev
        val speedRaw = readClusterMatchedSpeedKmh(car)
        val rpmRaw = safeSensor(car, SENSOR_RPM_KX11, 0f, 9000f)
            ?: readAaosFloat(AAOS_ENGINE_RPM)?.takeIf { it in 0f..9000f }
        val steeringRaw = safeSensor(car, SENSOR_STEERING_CAND, -15f, 15f)?.let { Math.toDegrees(it.toDouble()).toFloat() }
        val brakeRaw = safeSensor(car, SENSOR_BRAKE_DEPTH, 0f, 100f)?.let { raw ->
            if (raw <= 1.5f) 0f else ((raw - 1.5f) / (48f - 1.5f) * 100f).coerceIn(0f, 100f)
        }
        val accelRaw = safeSensor(car, SENSOR_ACCEL_DEPTH, 0f, 100f)
        val gearStr = readRealGear(car, prev.gear)
        return prev.copy(
            ecarxAvailable = true,
            speedKmh = speedRaw?.let { kotlin.math.round(it).toInt() } ?: prev.speedKmh,
            rpm = rpmRaw?.toInt() ?: prev.rpm,
            steeringAngleRaw = steeringRaw ?: prev.steeringAngleRaw,
            brakePercent = brakeRaw ?: prev.brakePercent,
            accelPercent = accelRaw ?: prev.accelPercent,
            gear = gearStr
        )
    }

    fun readLiveTelemetry(prev: VehicleSnapshot): VehicleSnapshot {
        val car = glyCar
        if (car == null || !car.isConnected) return prev

        val (pct, liters) = readFuel(prev.fuelPercent)

        // 车速：优先读取 0x101A00 仪表表显车速（与原厂仪表 1:1 一致），自动对比 0x100100 识别 m/s 或 km/h
        val speedRaw = readClusterMatchedSpeedKmh(car)
        if (speedRaw != null) ApiCallTracker.markCalled("ecarx_speed")

        // 转速：优先读取 2021 款星越L 实车已验证的 0x100900，AAOS 与旧 ID 兜底
        val rpmRaw = safeSensor(car, SENSOR_RPM_KX11, 0f, 9000f)
            ?: readAaosFloat(AAOS_ENGINE_RPM)?.takeIf { it in 0f..9000f }
            ?: safeSensor(car, SENSOR_RPM, 0f, 9000f)
        val odoRaw = safeSensor(car, SENSOR_ODO, 1f, 999999f)
        val avgFuelRaw = safeSensor(car, SENSOR_AVG_FUEL, 0.5f, 40f)
        val oilLevelRaw = safeSensor(car, SENSOR_OIL_LEVEL, 0f, 100f)
        val maintKmRaw = safeSensor(car, SENSOR_MAINT_KM, 0f, 50000f)
        val maintHoursRaw = safeSensor(car, SENSOR_MAINT_HOURS, 1f, 20000f)
            ?: safeSensor(car, SENSOR_MAINT_HOURS_ALT, 1f, 20000f)
        val steeringRaw = safeSensor(car, SENSOR_STEERING_CAND, -15f, 15f)?.let { Math.toDegrees(it.toDouble()).toFloat() }

        // 水温（优先 2021 款星越L 实车已验证的 0x100F00）
        val coolantRaw = safeSensor(car, SENSOR_COOLANT_KX11, -30f, 150f)
            ?: safeSensor(car, SENSOR_COOLANT_TEMP, -30f, 150f)
            ?: readAaosFloat(AAOS_COOLANT_TEMP)?.takeIf { it in -30f..150f }

        // 室内 / 室外温度
        val indoorRaw = safeSensor(car, SENSOR_INDOOR_TEMP, -30f, 70f)
        val ambientRaw = safeSensor(car, SENSOR_AMBIENT_TEMP, -40f, 70f)

        // 刹车 / 油门踏板深度（2021款星越L实车校准：松脚自然余量约 1%，踩到底约 47~50%）
        val brakeRawUnscaled = safeSensor(car, SENSOR_BRAKE_DEPTH, 0f, 100f)
        val brakeRaw = brakeRawUnscaled?.let { raw ->
            if (raw <= 1.5f) 0f else ((raw - 1.5f) / (48f - 1.5f) * 100f).coerceIn(0f, 100f)
        }
        val accelRaw = safeSensor(car, SENSOR_ACCEL_DEPTH, 0f, 100f)

        // 续航里程
        val rangeRaw = safeSensor(car, SENSOR_RANGE_FUEL, 1f, 1800f)
            ?: safeSensor(car, SENSOR_RANGE, 1f, 1800f)

        // 四门独立状态读取（V14.1 实车确认 BCM_FUNC_DOOR 0x21020100 四门 0x1/0x4/0x10/0x40 实时返回 0/1）
        val dFlRaw = runCatching { car.getIntProperty(CarProperties.BCM_FUNC_DOOR, CarProperties.AREA_DOOR_FL) }.getOrNull()
        val dFrRaw = runCatching { car.getIntProperty(CarProperties.BCM_FUNC_DOOR, CarProperties.AREA_DOOR_FR) }.getOrNull()
        val dRlRaw = runCatching { car.getIntProperty(CarProperties.BCM_FUNC_DOOR, CarProperties.AREA_DOOR_RL) }.getOrNull()
        val dRrRaw = runCatching { car.getIntProperty(CarProperties.BCM_FUNC_DOOR, CarProperties.AREA_DOOR_RR) }.getOrNull()
        val doorFl = if (dFlRaw == 0 || dFlRaw == 1) { ApiCallTracker.markCalled("ecarx_door"); dFlRaw == 1 } else prev.doorFlOpen
        val doorFr = if (dFrRaw == 0 || dFrRaw == 1) { ApiCallTracker.markCalled("ecarx_door"); dFrRaw == 1 } else prev.doorFrOpen
        val doorRl = if (dRlRaw == 0 || dRlRaw == 1) { ApiCallTracker.markCalled("ecarx_door"); dRlRaw == 1 } else prev.doorRlOpen
        val doorRr = if (dRrRaw == 0 || dRrRaw == 1) { ApiCallTracker.markCalled("ecarx_door"); dRrRaw == 1 } else prev.doorRrOpen
        val anyDoorOpen = doorFl || doorFr || doorRl || doorRr

        // 后备箱实时状态
        val tState = runCatching { car.getIntProperty(CarProperties.TRUNK_STATE, CarProperties.AREA_TRUNK) }
            .getOrDefault(prev.trunkState)
        if (tState == CarProperties.TRUNK_STATE_STOP_DURING_CLOSE) pausedWhileClosing = true
        else if (tState == CarProperties.TRUNK_STATE_STOP_DURING_OPEN || tState == CarProperties.TRUNK_STATE_FULL_OPEN) pausedWhileClosing = false

        // 空调内外循环实时回读（兼容 0x10030101/0x10030102 及 1/0 编码）
        val liveCircRaw = runCatching { car.getIntProperty(CarProperties.AIR_CIRCULATION, 0) }
            .getOrNull()
            ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
            ?: runCatching { car.getIntProperty(CarProperties.AIR_CIRCULATION, 1) }
                .getOrNull()
                ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
        val liveRecirc = when (liveCircRaw) {
            CarProperties.CIRCULATION_INNER, 1 -> true
            CarProperties.CIRCULATION_OUTSIDE, 0 -> false
            else -> prev.recirculationOn
        }

        // 挡位解码（2021款星越L实车精确值：0x200230=P, 0x200240=R, 0x200210=N, 0x200220=D, 0x200201~0A=M1~M10）
        val gearStr = readRealGear(car, prev.gear)

        if (rpmRaw != null) ApiCallTracker.markCalled("ecarx_rpm")
        if (accelRaw != null) ApiCallTracker.markCalled("ecarx_accel")
        if (brakeRaw != null) ApiCallTracker.markCalled("ecarx_brake")
        if (steeringRaw != null) ApiCallTracker.markCalled("ecarx_steer")
        if (odoRaw != null) ApiCallTracker.markCalled("ecarx_odo")
        if (rangeRaw != null) ApiCallTracker.markCalled("ecarx_range")
        if (avgFuelRaw != null) ApiCallTracker.markCalled("ecarx_avg_fuel")
        if (oilLevelRaw != null) ApiCallTracker.markCalled("ecarx_oil")
        if (maintKmRaw != null || maintHoursRaw != null) ApiCallTracker.markCalled("ecarx_maint")
        if (indoorRaw != null || ambientRaw != null) ApiCallTracker.markCalled("ecarx_temp")
        // V15.26.0 实车四轮胎压(0x500100~0x500400 kPa->bar) + 胎温(0x500500~0x500800 °C)
        // 过滤熄火静置时的 TPMS 休眠哨兵值（星越L 休眠未唤醒时会吐出四轮 350kPa / 3.50 bar + 0°C），防止污染上次真实胎压缓存
        fun isValidRealBar(bar: Float?): Boolean = bar != null && bar in 0.6f..3.45f
        fun readTpmsBar(sensorId: Int): Float? {
            val kpa = runCatching { car.getSensorValue(sensorId) }.getOrNull() ?: return null
            if (kpa.isNaN() || kpa.isInfinite() || kpa < 60f || kpa >= 345f) return null
            return kpa / 100f
        }
        fun readTpmsTemp(sensorId: Int): Int? {
            val t = runCatching { car.getSensorValue(sensorId) }.getOrNull() ?: return null
            if (t.isNaN() || t.isInfinite() || t < -40f || t > 120f) return null
            return t.toInt()
        }
        val liveFlBar = readTpmsBar(SENSOR_TPMS_FL_KPA) ?: readAaosTirePressureBar(0x1)
        val liveFrBar = readTpmsBar(SENSOR_TPMS_FR_KPA) ?: readAaosTirePressureBar(0x2)
        val liveRlBar = readTpmsBar(SENSOR_TPMS_RL_KPA) ?: readAaosTirePressureBar(0x4)
        val liveRrBar = readTpmsBar(SENSOR_TPMS_RR_KPA) ?: readAaosTirePressureBar(0x8)
        val hasLiveTpms = liveFlBar != null || liveFrBar != null || liveRlBar != null || liveRrBar != null
        // 仅在胎压传感器真正唤醒（hasLiveTpms=true）时才采信实时胎温，避免休眠态的 0°C 覆盖上次真实胎温
        val liveFlTemp = if (hasLiveTpms) readTpmsTemp(SENSOR_TPMS_FL_TEMP) else null
        val liveFrTemp = if (hasLiveTpms) readTpmsTemp(SENSOR_TPMS_FR_TEMP) else null
        val liveRlTemp = if (hasLiveTpms) readTpmsTemp(SENSOR_TPMS_RL_TEMP) else null
        val liveRrTemp = if (hasLiveTpms) readTpmsTemp(SENSOR_TPMS_RR_TEMP) else null

        val tpmsSp = context.getSharedPreferences("binz_tpms_cache", Context.MODE_PRIVATE)
        if (hasLiveTpms) {
            tpmsSp.edit().apply {
                liveFlBar?.let { putFloat("fl_bar", it) }
                liveFrBar?.let { putFloat("fr_bar", it) }
                liveRlBar?.let { putFloat("rl_bar", it) }
                liveRrBar?.let { putFloat("rr_bar", it) }
                liveFlTemp?.let { putInt("fl_temp", it) }
                liveFrTemp?.let { putInt("fr_temp", it) }
                liveRlTemp?.let { putInt("rl_temp", it) }
                liveRrTemp?.let { putInt("rr_temp", it) }
                putLong("updated_ms", System.currentTimeMillis())
            }.apply()
        }
        fun cachedBar(key: String): Float? = if (tpmsSp.contains(key)) tpmsSp.getFloat(key, 0f).takeIf { isValidRealBar(it) } else null
        fun cachedTemp(key: String): Int? = if (tpmsSp.contains(key)) tpmsSp.getInt(key, -999).takeIf { it > -100 } else null

        val prevFl = prev.tpmsFlBar?.takeIf { isValidRealBar(it) }
        val prevFr = prev.tpmsFrBar?.takeIf { isValidRealBar(it) }
        val prevRl = prev.tpmsRlBar?.takeIf { isValidRealBar(it) }
        val prevRr = prev.tpmsRrBar?.takeIf { isValidRealBar(it) }
        val finalTpmsFlBar = liveFlBar ?: prevFl ?: cachedBar("fl_bar")
        val finalTpmsFrBar = liveFrBar ?: prevFr ?: cachedBar("fr_bar")
        val finalTpmsRlBar = liveRlBar ?: prevRl ?: cachedBar("rl_bar")
        val finalTpmsRrBar = liveRrBar ?: prevRr ?: cachedBar("rr_bar")
        val finalTpmsFlTemp = liveFlTemp ?: if (finalTpmsFlBar != null) (prev.tpmsFlTempC ?: cachedTemp("fl_temp")) else null
        val finalTpmsFrTemp = liveFrTemp ?: if (finalTpmsFrBar != null) (prev.tpmsFrTempC ?: cachedTemp("fr_temp")) else null
        val finalTpmsRlTemp = liveRlTemp ?: if (finalTpmsRlBar != null) (prev.tpmsRlTempC ?: cachedTemp("rl_temp")) else null
        val finalTpmsRrTemp = liveRrTemp ?: if (finalTpmsRrBar != null) (prev.tpmsRrTempC ?: cachedTemp("rr_temp")) else null

        return prev.copy(
            ecarxAvailable = true,
            statusMessage = "ECARX 实车已连",
            speedKmh = speedRaw?.let { kotlin.math.round(it).toInt() } ?: prev.speedKmh,
            rpm = rpmRaw?.toInt() ?: prev.rpm,
            coolantC = coolantRaw?.toInt() ?: prev.coolantC,
            indoorTempC = indoorRaw ?: prev.indoorTempC,
            ambientTempC = ambientRaw ?: prev.ambientTempC,
            brakePercent = brakeRaw ?: prev.brakePercent,
            accelPercent = accelRaw ?: prev.accelPercent,
            rangeKm = rangeRaw?.toInt() ?: prev.rangeKm,
            odoKm = odoRaw?.toInt() ?: prev.odoKm,
            avgFuelL100 = avgFuelRaw ?: prev.avgFuelL100,
            maintKm = maintKmRaw?.toInt() ?: prev.maintKm,
            maintDays = maintHoursRaw?.let { (it / 24f).toInt() } ?: prev.maintDays,
            oilLevelPct = oilLevelRaw?.toInt() ?: prev.oilLevelPct,
            steeringAngleRaw = steeringRaw ?: prev.steeringAngleRaw,
            fuelPercent = pct,
            fuelLiters = liters,
            gear = gearStr,
            trunkState = tState,
            recirculationOn = liveRecirc,
            trunkOpen = CarProperties.isTrunkOpen(tState),
            doorOpen = anyDoorOpen,
            doorFlOpen = doorFl,
            doorFrOpen = doorFr,
            doorRlOpen = doorRl,
            doorRrOpen = doorRr,
            tpmsFlBar = finalTpmsFlBar,
            tpmsFrBar = finalTpmsFrBar,
            tpmsRlBar = finalTpmsRlBar,
            tpmsRrBar = finalTpmsRrBar,
            tpmsFlTempC = finalTpmsFlTemp,
            tpmsFrTempC = finalTpmsFrTemp,
            tpmsRlTempC = finalTpmsRlTemp,
            tpmsRrTempC = finalTpmsRrTemp,
            tpmsIsLive = hasLiveTpms
        )
    }

    fun readLiveGearAndDoorRaw(): String {
        val car = glyCar
        if (car == null || !car.isConnected) return "• ECARX 未连接，无法读取实时原始值"
        val sb = StringBuilder()
        val gEv = runCatching { car.getSensorEvent(SENSOR_GEAR) }.getOrNull()
        val gVal = runCatching { car.getSensorValue(SENSOR_GEAR) }.getOrNull()
        val gHex = gEv?.let { "0x${Integer.toHexString(it).uppercase()}" } ?: "null"
        sb.appendLine("• 挡位 0x200200: event=$gHex ($gEv) | value=$gVal")
        val dEv = runCatching { car.getSensorEvent(SENSOR_DOOR_OPEN) }.getOrNull()
        val dHex = dEv?.let { "0x${Integer.toHexString(it).uppercase()}" } ?: "null"
        sb.appendLine("• 门控 0x200400: event=$dHex ($dEv)")
        val dAreas = listOf(0x0 to "ALL", 0x1 to "FL", 0x4 to "FR", 0x10 to "RL", 0x40 to "RR")
        val dSt = dAreas.joinToString(" ") { (a, n) -> "$n=${runCatching { car.getIntProperty(0x21021A00, a) }.getOrNull()}" }
        val dFn = dAreas.joinToString(" ") { (a, n) -> "$n=${runCatching { car.getIntProperty(0x21020100, a) }.getOrNull()}" }
        sb.appendLine("• BCM_FUNC_DOOR_STATUS(0x21021A00): $dSt")
        sb.appendLine("• BCM_FUNC_DOOR(0x21020100): $dFn")
        val tState = runCatching { car.getIntProperty(CarProperties.TRUNK_STATE, CarProperties.AREA_TRUNK) }.getOrNull()
        val tHex = tState?.let { "0x${Integer.toHexString(it).uppercase()}" } ?: "null"
        sb.appendLine("• 后备箱 0x2C020600: state=$tHex ($tState)")
        val spd = runCatching { car.getSensorValue(SENSOR_CAR_SPEED) }.getOrNull()
        val str = runCatching { car.getSensorValue(SENSOR_STEERING_CAND) }.getOrNull()
        sb.appendLine("• 车速 0x100100: raw=$spd m/s (${spd?.let { String.format("%.1f", it * 3.6f) } ?: "--"} km/h)")
        sb.appendLine("• 方向盘 0x101000: raw=$str rad (${str?.let { String.format("%.1f", Math.toDegrees(it.toDouble())) } ?: "--"}°)")
        return sb.toString().trim()
    }

    fun readFuel(fallbackPercent: Float = 0f): Pair<Float, Float> {
        val car = glyCar ?: return fallbackPercent to CarProperties.fuelLiters(0f, fallbackPercent)
        return try {
            val pct = car.getSensorValue(SENSOR_FUEL_PERCENT)
            ApiCallTracker.markCalled("ecarx_fuel_pct")
            ApiCallTracker.markCalled("ecarx_fuel_l")
            val litersRaw = car.getSensorValue(SENSOR_FUEL_LEVEL)
            val tankCap = car.getFuelTankCapacityLiters()
            val safePct = if (pct > 0f && pct <= 100f) pct else fallbackPercent
            val liters = CarProperties.fuelLiters(litersRaw, safePct, tankCap)
            safePct to liters
        } catch (_: Throwable) {
            fallbackPercent to CarProperties.fuelLiters(0f, fallbackPercent)
        }
    }

    /** 智能后备箱控制：正在开关途中再点自动发送暂停指令 TRUNK_PAUSE */
    fun toggleTrunkSmart(): String {
        val car = glyCar ?: return "模拟：后备箱切换"
        return try {
            val state = car.getIntProperty(CarProperties.TRUNK_STATE, CarProperties.AREA_TRUNK)
            val cmd = CarProperties.trunkCommand(state, pausedWhileClosing)
            if (cmd == CarProperties.TRUNK_PAUSE) {
                pausedWhileClosing = (state == CarProperties.TRUNK_STATE_MOVE_DOWN || state == CarProperties.TRUNK_STATE_MOVE_DOWN_BREAK)
            }
            car.setIntProperty(CarProperties.TRUNK_COMMAND, CarProperties.AREA_TRUNK, cmd)
            when (cmd) {
                CarProperties.TRUNK_OPEN -> "后备箱：正在打开"
                CarProperties.TRUNK_PAUSE -> "后备箱：已中途暂停"
                else -> "后备箱：正在关闭"
            }
        } catch (_: Throwable) {
            "后备箱指令发送失败"
        }
    }

    /** 直接发送后备箱指定指令（打开 / 暂停 / 关闭），兼容 KX11 多区域与 DOOR_CONTROL 通道 */
    fun setTrunkDirect(cmd: Int): Boolean {
        ApiCallTracker.markCalled("ecarx_trunk")
        val car = glyCar ?: return false
        val props = intArrayOf(CarProperties.TRUNK_COMMAND, 0x21021000) // BCM_FUNC_DOOR & BCM_FUNC_DOOR_CONTROL
        val areas = intArrayOf(CarProperties.AREA_TRUNK, 0x20000000, 0x0)
        for (p in props) {
            for (a in areas) {
                val ok = runCatching {
                    if (a == 0) car.setIntProperty(p, cmd) else car.setIntProperty(p, a, cmd)
                }.getOrDefault(false)
                if (ok) return true
            }
        }
        return false
    }

    /** 独立后备箱暂停指令，随时一键急停 */
    fun pauseTrunk(): Boolean {
        val car = glyCar ?: return false
        return runCatching {
            car.setIntProperty(CarProperties.TRUNK_COMMAND, CarProperties.AREA_TRUNK, CarProperties.TRUNK_PAUSE)
        }.getOrDefault(false)
    }

    fun setSeatLevel(propertyBase: Int, areaId: Int, level: Int): Boolean {
        if (propertyBase == CarProperties.SEAT_HEATING) ApiCallTracker.markCalled("ecarx_seat_heat")
        if (propertyBase == CarProperties.SEAT_VENTILATION) ApiCallTracker.markCalled("ecarx_seat_vent")
        val car = glyCar ?: return false
        return try {
            val encoded = CarProperties.encodeSeatLevel(propertyBase, level)
            if (areaId == 0) car.setIntProperty(propertyBase, encoded)
            else car.setIntProperty(propertyBase, areaId, encoded)
        } catch (_: Throwable) {
            false
        }
    }

    fun setSeatMemory(areaId: Int, index: Int): Boolean {
        val car = glyCar ?: return false
        // V14.2.1 实车测试确认主驾座椅记忆 1/2 对调：点位置1会执行位置2，因此主驾自动反转 (0<->1)
        val mappedIdx = if (areaId == CarProperties.AREA_SEAT_DRIVER && index in 0..1) 1 - index else index
        val profileValLegacy = CarProperties.seatProfileValue(mappedIdx)
        val kx11Slot = (mappedIdx + 1).coerceIn(1, 3)
        val kx11Enum = 0x2D400100 or kx11Slot
        // V14.1 优先尝试 2021 款星越L 实车 ISeat 记忆调用 ID (0x2D400200 / 0x2D400300)，再兜底旧版 0x2D500600
        val attempts = listOf(
            Triple(0x2D400200, areaId, kx11Enum),
            Triple(0x2D400200, areaId, kx11Slot),
            Triple(0x2D400300, areaId, kx11Enum),
            Triple(0x2D400300, areaId, kx11Slot),
            Triple(CarProperties.SEAT_POSITION_RESTORE, areaId, profileValLegacy),
            Triple(CarProperties.SEAT_POSITION_RESTORE, 0, profileValLegacy),
            Triple(CarProperties.SEAT_POSITION_RESTORE, 0x10000000, profileValLegacy)
        )
        for ((prop, area, value) in attempts) {
            val ok = runCatching {
                if (area == 0) car.setIntProperty(prop, value) else car.setIntProperty(prop, area, value)
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun setToggle(propertyId: Int, areaId: Int, value: Int): Boolean {
        if (propertyId == CarProperties.WIPER_SERVICE_POSITION) ApiCallTracker.markCalled("ecarx_wiper")
        if (propertyId == CarProperties.DEFROST_REAR) ApiCallTracker.markCalled("ecarx_defrost")
        if (propertyId == CarProperties.HDC_SWITCH) ApiCallTracker.markCalled("ecarx_hdc")
        if (propertyId == CarProperties.AIR_CIRCULATION) ApiCallTracker.markCalled("ecarx_circ")
        val car = glyCar ?: return false
        return try {
            val ok1 = runCatching {
                if (areaId == 0) car.setIntProperty(propertyId, value)
                else car.setIntProperty(propertyId, areaId, value)
            }.getOrDefault(false)
            if (ok1) return true
            // 兼容部分固件对内外循环/除霜使用不同 areaId
            if (propertyId == CarProperties.AIR_CIRCULATION) {
                val ok2 = runCatching { car.setIntProperty(propertyId, 1, value) }.getOrDefault(false)
                if (ok2) return true
                return runCatching { car.setIntProperty(propertyId, 0x10000000, value) }.getOrDefault(false)
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 专门修复 2021 款星越L 空调「内循环 -> 外循环」不响应问题：
     * 部分固件切内循环吃 0x10030101，但切回外循环需要 0x10030102 或 0 (OFF) 或带 global areaId。
     * 写入后立即回读校验，若车机仍停留在内循环则自动尝试备选编码。
     */
    fun setAirCirculation(inner: Boolean): Boolean {
        ApiCallTracker.markCalled("ecarx_circ")
        val car = glyCar ?: return false
        val primaryValues = if (inner) {
            intArrayOf(CarProperties.CIRCULATION_INNER, 1)
        } else {
            intArrayOf(CarProperties.CIRCULATION_OUTSIDE, 0, CarProperties.AIR_CIRCULATION)
        }
        val areas = intArrayOf(0, 1, 0x10000000)

        fun matchesDesired(): Boolean? {
            val cur = runCatching { car.getIntProperty(CarProperties.AIR_CIRCULATION, 0) }.getOrNull()
                ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
                ?: runCatching { car.getIntProperty(CarProperties.AIR_CIRCULATION, 1) }.getOrNull()
                    ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
                ?: return null
            return if (inner) {
                cur == CarProperties.CIRCULATION_INNER || cur == 1
            } else {
                cur == CarProperties.CIRCULATION_OUTSIDE || cur == 0
            }
        }

        var anyAccepted = false
        for (v in primaryValues) {
            for (area in areas) {
                val ok = runCatching {
                    if (area == 0) car.setIntProperty(CarProperties.AIR_CIRCULATION, v)
                    else car.setIntProperty(CarProperties.AIR_CIRCULATION, area, v)
                }.getOrDefault(false)
                if (ok) {
                    anyAccepted = true
                    val verified = matchesDesired()
                    if (verified == true) return true
                }
            }
        }
        return anyAccepted
    }

    /** 探测当前 2021 款星越L 实车固件支持的传感器数值，方便定位转速/车速/电压真实 ID */
    /**
     * V13.0 动态反射调用 ECARX IHvac 空调主控接口（电源 / A/C / AUTO / SYNC / 前除雾 / 温度 / 风量）
     * 自动在车机内置的 IHvac / GlyCarPropertyIds 类中匹配对应常量 ID，避免不同年款固件 ID 差异
     */
    fun setHvacDynamic(
        keywords: List<String>,
        intValue: Int? = null,
        floatValue: Float? = null,
        areaId: Int = 0
    ): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val car = glyCar ?: return false to "未连接实车 ECARX（已模拟更新界面）"
        val propId = resolveHvacConstant(keywords)
            ?: return false to "待实车探测此项空调 ID（可点右上角「探测空调接口」抓取）"
        val ok = runCatching {
            when {
                floatValue != null -> {
                    // IGlyCar 默认仅声明 setIntProperty，优先反射调用底层 float 写入，否则转为整数温度写入
                    val viaReflect = runCatching {
                        val m = car.javaClass.getMethod("setFloatProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                        (m.invoke(car, propId, if (areaId == 0) 0x10000000 else areaId, floatValue) as? Boolean) == true
                    }.getOrDefault(false)
                    if (viaReflect) true
                    else if (areaId == 0) car.setIntProperty(propId, floatValue.toInt())
                    else car.setIntProperty(propId, areaId, floatValue.toInt())
                }
                intValue != null -> {
                    val ok1 = if (areaId == 0) car.setIntProperty(propId, intValue)
                    else car.setIntProperty(propId, areaId, intValue)
                    if (ok1) true
                    else runCatching { car.setIntProperty(propId, 0x10000000, intValue) }.getOrDefault(false)
                }
                else -> false
            }
        }.getOrDefault(false)
        val hex = "0x" + Integer.toHexString(propId)
        return ok to if (ok) "已发送空调指令 ($hex)" else "指令已发 ($hex)，若未响应请点「探测空调接口」核对"
    }

    /** V14.0 直接写入实车已验证的精确 IHvac / 车身 / 驾驶模式 Property ID */
    fun setHvacExact(propId: Int, intValue: Int, areaId: Int = 0): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val car = glyCar ?: return false to "未连接实车 ECARX（已模拟更新界面）"
        val ok = runCatching {
            val ok1 = if (areaId == 0) car.setIntProperty(propId, intValue)
            else car.setIntProperty(propId, areaId, intValue)
            if (ok1) true
            else if (areaId == 0) runCatching { car.setIntProperty(propId, 0x10000000, intValue) }.getOrDefault(false)
            else runCatching { car.setIntProperty(propId, 0x10000000, intValue) }.getOrDefault(false)
        }.getOrDefault(false)
        val hex = "0x" + Integer.toHexString(propId).uppercase()
        return ok to if (ok) "已发送空调指令 ($hex)" else "已下发 ($hex)，若无响应请核对点火状态"
    }

    /** V14.3 反射调用原生 ECARX ICarFunction（兼容 setCustomizeFunctionValue float 写入温度） */
    private fun tryEcarxFunctionWriteFloat(propId: Int, areaId: Int, value: Float): Boolean {
        val car = glyCar ?: return false
        return runCatching {
            val fnField = car.javaClass.declaredFields.firstOrNull {
                it.type.name.contains("ICarFunction") || it.name.contains("function", ignoreCase = true)
            }?.apply { isAccessible = true }?.get(car)
                ?: car.javaClass.methods.firstOrNull { it.name == "getICarFunction" }?.invoke(car)
                ?: return false
            val m = fnField.javaClass.methods.firstOrNull {
                it.name == "setCustomizeFunctionValue" && it.parameterTypes.size == 3 &&
                    it.parameterTypes[2] == Float::class.javaPrimitiveType
            } ?: return false
            m.invoke(fnField, propId, areaId, value)
            true
        }.getOrDefault(false)
    }

    /** V14.7.2 反射获取原生 ECARX ICarFunction 对象 */
    private fun getEcarxCarFunction(): Any? {
        val car = glyCar ?: return null
        return runCatching {
            car.javaClass.declaredFields.firstOrNull {
                it.type.name.contains("ICarFunction") || it.name.contains("function", ignoreCase = true)
            }?.apply { isAccessible = true }?.get(car)
                ?: car.javaClass.methods.firstOrNull { it.name == "getICarFunction" }?.invoke(car)
        }.getOrNull()
    }

    /** V14.7.2 反射调用 ICarFunction.setFunctionValue / setCustomizeFunctionValue 写入整数挡位（用于空调风量等） */
    private fun tryEcarxFunctionWriteInt(propId: Int, areaId: Int, value: Int): Boolean {
        val fn = getEcarxCarFunction() ?: return false
        val methods = fn.javaClass.methods
        if (areaId == 0) {
            val m2 = methods.firstOrNull {
                it.name == "setFunctionValue" && it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            }
            if (m2 != null) {
                val r = runCatching { m2.invoke(fn, propId, value) }.getOrNull()
                if (r == true || (r == null && m2.returnType == Void.TYPE)) return true
            }
        }
        for (mName in arrayOf("setFunctionValue", "setCustomizeFunctionValue")) {
            val m3 = methods.firstOrNull {
                it.name == mName && it.parameterTypes.size == 3 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[2] == Int::class.javaPrimitiveType
            } ?: continue
            val r = runCatching { m3.invoke(fn, propId, areaId, value) }.getOrNull()
            if (r == true) return true
        }
        return false
    }

    /** V15.54 增强反射读取：同时尝试 1参/2参 getFunctionValue 与 getCustomizeFunctionValue，确保原车空调反向同步 */
    private fun tryEcarxFunctionReadInt(propId: Int, areaId: Int): Int? {
        val fn = getEcarxCarFunction() ?: return null
        val methods = fn.javaClass.methods
        if (areaId == 0) {
            val m1 = methods.firstOrNull {
                it.name == "getFunctionValue" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            val r1 = m1?.let { runCatching { it.invoke(fn, propId) }.getOrNull() } as? Int
            if (r1 != null && !CarProperties.isUnavailable(r1) && r1 >= 0) return r1
        }
        val m2 = methods.firstOrNull {
            it.name == "getFunctionValue" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }
        val r2 = m2?.let { runCatching { it.invoke(fn, propId, areaId) }.getOrNull() } as? Int
        if (r2 != null && !CarProperties.isUnavailable(r2) && r2 >= 0) return r2
        val mc = methods.firstOrNull {
            it.name == "getCustomizeFunctionValue" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }
        val rc = mc?.let { runCatching { it.invoke(fn, propId, areaId) }.getOrNull() }
        return when (rc) {
            is Int -> rc.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
            is Float -> rc.toInt().takeIf { !rc.isNaN() && it >= 0 }
            else -> null
        }
    }

    private fun tryEcarxFunctionReadFloat(propId: Int, areaId: Int): Float? {
        val fn = getEcarxCarFunction() ?: return null
        val methods = fn.javaClass.methods
        fun parseTemp(r: Any?): Float? = when (r) {
            is Float -> r.takeIf { !it.isNaN() && it in 15f..33f }
            is Double -> r.toFloat().takeIf { !it.isNaN() && it in 15f..33f }
            is Int -> when {
                r in 15..33 -> r.toFloat()
                r in 150..330 -> r / 10f
                else -> null
            }
            else -> null
        }
        val mCust = methods.firstOrNull {
            it.name == "getCustomizeFunctionValue" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }
        if (mCust != null) {
            parseTemp(runCatching { mCust.invoke(fn, propId, areaId) }.getOrNull())?.let { return it }
        }
        val mFn2 = methods.firstOrNull {
            it.name == "getFunctionValue" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }
        if (mFn2 != null) {
            parseTemp(runCatching { mFn2.invoke(fn, propId, areaId) }.getOrNull())?.let { return it }
        }
        return null
    }

    /** V15.49.1 增强实车空调双向实时同步：同时走 glyCar + ECARX ICarFunction 全分区读取（原厂改空调立刻同步） */
    fun readHvacLiveState(): HvacLiveState {
        val car = glyCar?.takeIf { it.isConnected }
        val defaultAreas = intArrayOf(0, Int.MIN_VALUE, 1, 0x10000000, 5, 4)

        fun readBool(propId: Int, areas: IntArray = defaultAreas): Boolean? {
            for (a in areas) {
                val fromCar = if (car != null) {
                    runCatching { car.getIntProperty(propId, a) }.getOrNull()
                        ?.takeIf { !CarProperties.isUnavailable(it) && (it == 0 || it == 1) }
                } else null
                val v = fromCar ?: tryEcarxFunctionReadInt(propId, a)
                if (v == 0) return false
                if (v == 1) return true
            }
            return null
        }

        fun readTemp(areas: IntArray): Float? {
            val getFloat = car?.let {
                runCatching {
                    it.javaClass.getMethod("getFloatProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                }.getOrNull()
            }
            for (a in areas) {
                if (car != null && getFloat != null) {
                    val fv = runCatching { getFloat.invoke(car, CarProperties.HVAC_FUNC_TEMP, a) as? Float }.getOrNull()
                    if (fv != null && !fv.isNaN() && fv in 15f..33f) return fv
                }
                if (car != null) {
                    val iv = runCatching { car.getIntProperty(CarProperties.HVAC_FUNC_TEMP, a) }.getOrNull()
                    val t = when {
                        iv != null && iv in 15..33 -> iv.toFloat()
                        iv != null && iv in 150..330 -> iv / 10f
                        else -> null
                    }
                    if (t != null) return t
                }
                val ef = tryEcarxFunctionReadFloat(CarProperties.HVAC_FUNC_TEMP, a)
                if (ef != null && ef in 15f..33f) return ef
            }
            return null
        }

        val fanAreas = listOf(0, Int.MIN_VALUE, 0x10000000, 1, 5, 4)
        val fanRaw = fanAreas.firstNotNullOfOrNull { a ->
            val fromCar = if (car != null) {
                runCatching { car.getIntProperty(CarProperties.HVAC_FUNC_FAN_SPEED, a) }.getOrNull()
                    ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
            } else null
            fromCar ?: tryEcarxFunctionReadInt(CarProperties.HVAC_FUNC_FAN_SPEED, a)
        }
        val fanLv = when {
            fanRaw == null -> null
            fanRaw == 0x10020100 -> 0
            fanRaw in 0x10020101..0x10020109 -> fanRaw - 0x10020100
            fanRaw in 0..9 -> fanRaw
            else -> null
        }

        val circRaw = listOf(0, Int.MIN_VALUE, 1, 0x10000000).firstNotNullOfOrNull { a ->
            val fromCar = if (car != null) {
                runCatching { car.getIntProperty(CarProperties.AIR_CIRCULATION, a) }.getOrNull()
                    ?.takeIf { !CarProperties.isUnavailable(it) && it >= 0 }
            } else null
            fromCar ?: tryEcarxFunctionReadInt(CarProperties.AIR_CIRCULATION, a)
        }
        val recirc = when (circRaw) {
            CarProperties.CIRCULATION_INNER, 1 -> true
            CarProperties.CIRCULATION_OUTSIDE, 0 -> false
            else -> null
        }

        val rawPower = readBool(CarProperties.HVAC_FUNC_POWER)
        val resolvedPower = rawPower ?: fanLv?.let { it > 0 }

        return HvacLiveState(
            powerOn = resolvedPower,
            acOn = readBool(CarProperties.HVAC_FUNC_AC),
            autoOn = readBool(CarProperties.HVAC_FUNC_AUTO),
            frontDefrostOn = run {
                val maxOn = readBool(CarProperties.HVAC_FUNC_DEFROST_FRONT_MAX)
                val stdOn = readBool(CarProperties.HVAC_FUNC_DEFROST_FRONT)
                when {
                    maxOn == true || stdOn == true -> true
                    maxOn == false || stdOn == false -> false
                    else -> null
                }
            },
            rearDefrostOn = readBool(CarProperties.DEFROST_REAR),
            recirculationOn = recirc,
            fanLevel = fanLv,
            driverTempC = readTemp(intArrayOf(1, 0x10000001, 5, 0)),
            passTempC = readTemp(intArrayOf(4, 0x10000004, 6))
        )
    }

    fun setHvacPower(on: Boolean): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val car = glyCar ?: return false to "未连接实车 ECARX（已模拟更新界面）"
        val v = if (on) 1 else 0
        val props = intArrayOf(CarProperties.HVAC_FUNC_POWER, CarProperties.HVAC_FUNC_POWER_VR)
        val areas = intArrayOf(0, 1, 0x10000000)
        for (p in props) {
            for (a in areas) {
                val ok = runCatching {
                    if (a == 0) car.setIntProperty(p, v) else car.setIntProperty(p, a, v)
                }.getOrDefault(false)
                if (ok) {
                    val hex = "0x" + Integer.toHexString(p).uppercase()
                    return true to (if (on) "已开启空调 ($hex)" else "已关闭空调 ($hex)")
                }
            }
        }
        return false to "空调开关暂未响应 (0x10010100)"
    }

    /** V14.2 精确设置主/副驾温度（实车确认 HVAC_FUNC_TEMP = 0x10060100，支持 float / int / x10 兜底） */
    fun setHvacTemp(areaId: Int, tempC: Float): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val car = glyCar ?: return false to "未连接实车 ECARX（已模拟更新界面）"
        val clamped = tempC.coerceIn(16f, 32f)
        val areas = intArrayOf(areaId, if (areaId == 1) 0x1 else 0x4, 0x10000000)
        val setFloatMethod = runCatching {
            car.javaClass.getMethod("setFloatProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
        }.getOrNull()
        for (a in areas.distinct()) {
            if (tryEcarxFunctionWriteFloat(CarProperties.HVAC_FUNC_TEMP, a, clamped)) {
                return true to "已调温至 ${String.format("%.1f°C", clamped)} (0x10060100)"
            }
            if (setFloatMethod != null) {
                val okF = runCatching {
                    (setFloatMethod.invoke(car, CarProperties.HVAC_FUNC_TEMP, a, clamped) as? Boolean) == true
                }.getOrDefault(false)
                if (okF) return true to "已调温至 ${String.format("%.1f°C", clamped)} (0x10060100)"
            }
            val okI = runCatching {
                car.setIntProperty(CarProperties.HVAC_FUNC_TEMP, a, clamped.toInt())
            }.getOrDefault(false)
            if (okI) return true to "已调温至 ${String.format("%.1f°C", clamped)} (0x10060100)"
            val ok10 = runCatching {
                car.setIntProperty(CarProperties.HVAC_FUNC_TEMP, a, (clamped * 10f).toInt())
            }.getOrDefault(false)
            if (ok10) return true to "已调温至 ${String.format("%.1f°C", clamped)} (0x10060100)"
        }
        return false to "温度指令暂未响应 (0x10060100)"
    }

    /** V14.2 单次双区同步：同步副驾温度到主驾，并发送 HVAC_FUNC_TEMP_DUAL / HVAC_FUNC_CLIMATE_ZONE */
    fun syncHvacZones(driverTempC: Float): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val (_, tMsg) = setHvacTemp(4, driverTempC)
        val car = glyCar ?: return false to "已同步界面温度（未连接实车）"
        val ok = runCatching {
            car.setIntProperty(CarProperties.HVAC_FUNC_TEMP_DUAL, 0)
                || car.setIntProperty(CarProperties.HVAC_FUNC_TEMP_DUAL, 0x10000000, 0)
                || car.setIntProperty(CarProperties.HVAC_FUNC_CLIMATE_ZONE, 0x10010501)
                || car.setIntProperty(CarProperties.HVAC_FUNC_CLIMATE_ZONE, 0x10000000, 0x10010501)
        }.getOrDefault(false)
        return ok to if (ok) "已同步副驾至 ${String.format("%.1f°C", driverTempC)}" else "已同步至 ${String.format("%.1f°C", driverTempC)} · $tMsg"
    }

    /** V14.7.2 精确控制风量挡位：同时尝试 ICarFunction.setFunctionValue / setCustomizeFunctionValue 与 setIntProperty，覆盖全区域与枚举/整数值 */
    fun setHvacFanLevel(level: Int): Pair<Boolean, String> {
        ApiCallTracker.markCalled("ecarx_hvac_main")
        val car = glyCar ?: return false to "未连接实车 ECARX（已模拟更新界面）"
        val lv = level.coerceIn(0, 9)
        val encoded = if (lv <= 0) CarProperties.HVAC_FUNC_FAN_SPEED else (CarProperties.HVAC_FUNC_FAN_SPEED + lv)
        val vals = if (lv <= 0) intArrayOf(CarProperties.HVAC_FUNC_FAN_SPEED, 0) else intArrayOf(encoded, lv)
        val areas = intArrayOf(0x10000000, 1, 0, Int.MIN_VALUE, 5, 4)
        val label = if (lv <= 0) "关闭" else "${lv}挡"
        // 1) 优先尝试原生 ICarFunction.setFunctionValue / setCustomizeFunctionValue
        for (v in vals) {
            for (a in areas) {
                if (tryEcarxFunctionWriteInt(CarProperties.HVAC_FUNC_FAN_SPEED, a, v)) {
                    val vTag = if (v == encoded && lv > 0) "enum" else "int"
                    com.xingyuel.cockpit.storage.ProcessLogStore.log("HVAC_FAN", "fn ok lv=$lv v=0x${Integer.toHexString(v)} area=0x${Integer.toHexString(a)}")
                    return true to "已调风量至 $label (fn·$vTag@0x${Integer.toHexString(a)})"
                }
            }
        }
        // 2) 兜底尝试 car.setIntProperty（2 参 + 3 参）
        for (v in vals) {
            for (a in areas) {
                val ok = if (a == 0) {
                    runCatching { car.setIntProperty(CarProperties.HVAC_FUNC_FAN_SPEED, v) }.getOrDefault(false) ||
                        runCatching { car.setIntProperty(CarProperties.HVAC_FUNC_FAN_SPEED, 0, v) }.getOrDefault(false)
                } else {
                    runCatching { car.setIntProperty(CarProperties.HVAC_FUNC_FAN_SPEED, a, v) }.getOrDefault(false)
                }
                if (ok) {
                    val vTag = if (v == encoded && lv > 0) "enum" else "int"
                    com.xingyuel.cockpit.storage.ProcessLogStore.log("HVAC_FAN", "prop ok lv=$lv v=0x${Integer.toHexString(v)} area=0x${Integer.toHexString(a)}")
                    return true to "已调风量至 $label (prop·$vTag@0x${Integer.toHexString(a)})"
                }
            }
        }
        com.xingyuel.cockpit.storage.ProcessLogStore.log("HVAC_FAN", "failed lv=$lv")
        return false to "风量指令暂未响应 (0x10020100)"
    }

    /** V14.0 实车驾驶模式切换（智能省油 ECO = 0x22010101） */
    fun setEcoDriveMode(enabled: Boolean): Pair<Boolean, String> {
        val car = glyCar ?: return false to "未连接实车 ECARX"
        val target = if (enabled) CarProperties.DRIVE_MODE_ECO else CarProperties.DRIVE_MODE_COMFORT
        val ok = runCatching {
            val r1 = car.setIntProperty(CarProperties.DM_FUNC_DRIVE_MODE_SELECT, target)
            if (r1) true
            else runCatching { car.setIntProperty(CarProperties.DM_FUNC_DRIVE_MODE_SELECT, 0x10000000, target) }.getOrDefault(false)
                || runCatching { car.setIntProperty(CarProperties.DM_FUNC_ECO_BUTTON, if (enabled) 1 else 0) }.getOrDefault(false)
        }.getOrDefault(false)
        return ok to if (ok) {
            if (enabled) "已切换智能省油 ECO (0x22010101)" else "已切换舒适模式 COMFORT (0x22010102)"
        } else "已保存偏好，实车暂未响应驾驶模式指令"
    }

    /** V14.0 实车天窗遮阳帘控制（0x20080100） */
    fun setSunshadeClose(close: Boolean): Pair<Boolean, String> {
        val car = glyCar ?: return false to "未连接实车 ECARX"
        val v = if (close) 1 else 0
        val ok = runCatching {
            car.setIntProperty(CarProperties.SETTING_FUNC_WINDOW_CLOSE_SUNCURTAIN, v)
                || car.setIntProperty(CarProperties.SETTING_FUNC_WINDOW_CLOSE_SUNCURTAIN, 0x10000000, v)
        }.getOrDefault(false)
        return ok to if (ok) (if (close) "已发送关闭遮阳帘指令" else "已发送开启遮阳帘指令") else "已保存偏好，实车暂未响应遮阳帘指令"
    }

    /** V14.0 实车保养里程与时间复位（0x20200100 / 0x20200200 / 0x20270F00） */
    fun resetMaintenance(): Pair<Boolean, String> {
        val car = glyCar ?: return false to "未连接实车 ECARX"
        var hit = 0
        val ids = listOf(
            CarProperties.SETTING_FUNC_MAINTENANCE_MILEAGE_RESET,
            CarProperties.SETTING_FUNC_MAINTENANCE_TIME_RESET,
            CarProperties.SETTING_FUNC_ENGINE_MAINTENANCE_TIME_RESET
        )
        for (pid in ids) {
            val ok = runCatching {
                car.setIntProperty(pid, 1) || car.setIntProperty(pid, 0x10000000, 1)
            }.getOrDefault(false)
            if (ok) hit++
        }
        return (hit > 0) to if (hit > 0) "已发送保养复位指令（成功 $hit/3 项）" else "保养复位指令未被车机接受（可能需点火或驻车档）"
    }

    private fun resolveHvacConstant(keywords: List<String>): Int? {
        val classes = listOf(
            "com.ecarx.xui.adaptapi.car.hvac.IHvac",
            "com.geely.os.car.GlyCarPropertyIds"
        )
        for (clsName in classes) {
            val found = runCatching {
                val cls = Class.forName(clsName)
                val candidates = cls.fields.filter { f ->
                    java.lang.reflect.Modifier.isStatic(f.modifiers) &&
                        f.type == Int::class.javaPrimitiveType &&
                        keywords.all { k -> f.name.contains(k, ignoreCase = true) }
                }.mapNotNull { f ->
                    val v = runCatching { f.getInt(null) }.getOrNull() ?: return@mapNotNull null
                    if (v < 0x100000) return@mapNotNull null // 过滤 0x1~0x4 等小枚举常量
                    f.name to v
                }
                (candidates.firstOrNull { it.first.contains("FUNC_", ignoreCase = true) }
                    ?: candidates.firstOrNull())?.second
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    fun probeRealCarSensors(): String {
        val car = glyCar
        if (car == null || !car.isConnected) return "ECARX 未连接，无法探测实车传感器"
        val items = listOf(
            "车速 0x100100" to 0x100100,
            "转速 0x100200" to 0x100200,
            "油量L 0x100600" to 0x100600,
            "总续航 0x100800" to 0x100800,
            "水温 0x100A00" to 0x100A00,
            "室外温 0x100B00" to 0x100B00,
            "车内温 0x100C00" to 0x100C00,
            "刹车深度 0x101300" to 0x101300,
            "油门深度 0x101400" to 0x101400,
            "油续航 0x101800" to 0x101800,
            "油量% 0x404500" to 0x404500
        )
        val sb = StringBuilder()
        sb.appendLine("ECARX 实车传感器实时读数：")
        for ((name, id) in items) {
            val valStr = runCatching {
                val f = car.getSensorValue(id)
                if (f.isNaN() || f.isInfinite()) "无效(NaN)" else String.format("%.2f", f)
            }.getOrElse { "读取异常" }
            sb.appendLine("• $name = $valStr")
        }
        // 额外探测 ECARX getIntProperty 常见胎压/保养/机油区间（四轮 areaId）
        val propHits = mutableListOf<String>()
        val wheelAreas = intArrayOf(0, 1, 2, 4, 8, 0x10000000)
        val extraPropRanges = listOf(
            0x21100000..0x21102000 step 0x100,
            0x21400000..0x21402000 step 0x100,
            0x21700000..0x21701000 step 0x100
        )
        for (pr in extraPropRanges) {
            for (pid in pr) {
                for (area in wheelAreas) {
                    val iv = runCatching { car.getIntProperty(pid, area) }.getOrNull()
                    if (iv != null && iv != 0 && iv != -1 && iv != Integer.MIN_VALUE && iv != Integer.MAX_VALUE && iv in -500..50000) {
                        val hex = String.format("0x%08X", pid)
                        propHits.add("$hex[a=$area]=$iv")
                        break
                    }
                }
            }
        }
        if (propHits.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【额外命中属性 ${propHits.size} 个】")
            propHits.take(24).chunked(2).forEach { pair ->
                sb.appendLine(pair.joinToString("  |  "))
            }
        }

        val aaosSpd = readAaosFloat(AAOS_PERF_VEHICLE_SPEED)
        val aaosRpm = readAaosFloat(AAOS_ENGINE_RPM)
        val aaosCool = readAaosFloat(AAOS_COOLANT_TEMP)
        sb.appendLine()
        sb.appendLine("AAOS 兜底通道：")
        sb.appendLine("• 车速(m/s) = ${aaosSpd ?: "无"}")
        sb.appendLine("• 转速(RPM) = ${aaosRpm ?: "无"}")
        sb.appendLine("• 水温(°C) = ${aaosCool ?: "无"}")
        return sb.toString().trim()
    }


    /**
     * 后台全量扫描星越L ECARX / OneOS 私有传感器 ID（仅在 IO 线程调用，不卡界面）
     * 自动过滤无效值（0、NaN、Infinity），并把命中结果保存到 /sdcard/XingyueL/sensor_scan.txt
     */
    fun scanRealCarSensorIds(): String {
        val car = glyCar
        if (car == null || !car.isConnected) return "ECARX 未连接，无法扫描实车传感器 ID"

        val ranges = listOf(
            0x100000..0x106000 step 0x100,
            0x200000..0x206000 step 0x100,
            0x300000..0x304000 step 0x100,
            0x400000..0x409000 step 0x100,
            0x500000..0x504000 step 0x100
        )
        val hits = mutableListOf<String>()
        val eventHits = mutableListOf<String>()
        for (range in ranges) {
            for (id in range) {
                val f = runCatching { car.getSensorValue(id) }.getOrNull()
                if (f != null && !f.isNaN() && !f.isInfinite() && f != 0f && f > -500f && f < 999999f) {
                    val hex = String.format("0x%06X", id)
                    val valStr = if (f % 1f == 0f) String.format("%.0f", f) else String.format("%.2f", f)
                    hits.add("$hex = $valStr")
                }
                if (id in 0x200000..0x304000) {
                    val ev = runCatching { car.getSensorEvent(id) }.getOrNull()
                    if (ev != null && ev > 0 && ev != 0xFF && ev != 255 && ev != -1) {
                        eventHits.add(String.format("0x%06X -> ev=0x%X(%d)", id, ev, ev))
                    }
                }
            }
        }
        val sb = StringBuilder()
        sb.appendLine("【已扫到 ${hits.size} 个有效实车数值】")
        if (hits.isEmpty()) {
            sb.appendLine("暂未扫到非零值（请确认已通电/挂P挡怠速后再点重新扫描）")
        } else {
            hits.chunked(2).forEach { pair ->
                sb.appendLine(pair.joinToString("   |   "))
            }
        }
        if (eventHits.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【已扫到 ${eventHits.size} 个有效实车事件传感器 (getSensorEvent)】")
            eventHits.chunked(2).forEach { pair ->
                sb.appendLine(pair.joinToString("   |   "))
            }
        }
        val aaosSpd = readAaosFloat(AAOS_PERF_VEHICLE_SPEED)
        val aaosRpm = readAaosFloat(AAOS_ENGINE_RPM)
        val aaosCool = readAaosFloat(AAOS_COOLANT_TEMP)
        sb.appendLine()
        sb.appendLine("【AAOS 兜底通道】")
        sb.appendLine("车速=${aaosSpd ?: "无"}  转速=${aaosRpm ?: "无"}  水温=${aaosCool ?: "无"}")

        val report = sb.toString().trim()
        // 顺手保存一份到车机存储方便导出
        runCatching {
            val dir = java.io.File("/sdcard/XingyueL")
            dir.mkdirs()
            java.io.File(dir, "sensor_scan.txt").writeText(report)
        }
        return report
    }

    fun release() {
        glyCar = null
        aaosPropManager = null
    }
}
