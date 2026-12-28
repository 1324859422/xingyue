package com.xingyuel.cockpit.car

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class RefuelRecord(
    val dateText: String,
    val addedLiters: Float,
    val afterPercent: Int
)

data class TripSummaryState(
    val elapsedSeconds: Int = 0,
    val maxSpeedKmh: Int = 0,
    val distanceKm: Float = 0f,
    val estimatedFuelLiters: Float = 0f,
    val smoothnessScore: Int = 98,
    val hardBrakeCount: Int = 0
)

data class CarProfileState(
    val modelName: String = "正在识别车机型号...",
    val hardwareSpec: String = "首次启动自动检测系统与硬件信息",
    val vinCode: String = "",
    val odometerKm: Int = 0,
    val nextMaintenanceKm: Int = 0,
    val maintenanceIntervalKm: Int = 10000,
    val inspectionDate: String = "",   // yyyy-MM-dd，留空表示未设置
    val insuranceDate: String = "",    // yyyy-MM-dd（投保日期），留空表示未设置
    val inspectionDaysLeft: Int? = null,
    val insuranceDaysLeft: Int? = null,
    val autoRefuelEnabled: Boolean = true,
    val lastRefuelText: String = "油量单次上升 ≥12% 时自动记录，无需手动输入"
)

/**
 * V13.0 行程自动小计 + 油量突增自动加油检测 + 爱车档案实车持久化
 * - 总里程与保养里程默认归零，连上实车 ECARX 自动同步并落盘
 * - 车机型号、系统固件号、芯片/内存与车架号（VIN）仅首次启动自动探测并永久缓存，下次直接读取
 * - 保险/年检支持年月日点选并自动按天倒计时
 */
class TripAndProfileStore(private val context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("xyl_profile_v13", Context.MODE_PRIVATE)
    private var lastObservedFuelPct: Float = -1f
    private var lastTickMs: Long = System.currentTimeMillis()

    fun loadProfile(): CarProfileState {
        // 首次启动自动探测硬件、系统版本号与车架号并永久缓存；下次直接读缓存
        if (!prefs.getBoolean("identity_cached", false)) {
            detectAndCacheVehicleIdentity(force = false)
        }
        val model = prefs.getString("cached_model", "未识别设备") ?: "未识别设备"
        val spec = prefs.getString("cached_spec", "点击右上角「重新检测」获取系统版本") ?: ""
        val vin = prefs.getString("cached_vin", "") ?: ""
        val inspDate = prefs.getString("insp_date", "") ?: ""
        val insDate = prefs.getString("ins_date", "") ?: ""
        return CarProfileState(
            modelName = model,
            hardwareSpec = spec,
            vinCode = vin,
            odometerKm = prefs.getInt("odo_km", 0),
            nextMaintenanceKm = prefs.getInt("next_maint_km", 0),
            inspectionDate = inspDate,
            insuranceDate = insDate,
            inspectionDaysLeft = computeDaysUntilNextCycle(inspDate, cycleYears = 2),
            insuranceDaysLeft = computeDaysUntilNextCycle(insDate, cycleYears = 1),
            autoRefuelEnabled = prefs.getBoolean("auto_refuel", true),
            lastRefuelText = prefs.getString(
                "last_refuel",
                "油量单次上升 ≥12% 时自动记录，无需手动输入"
            ) ?: "油量单次上升 ≥12% 时自动记录"
        )
    }

    /** 首次启动自动探测（或手动点「重新检测」刷新）设备/车机型号、系统版本、内存与车架号 VIN */
    fun detectAndCacheVehicleIdentity(force: Boolean = true, adbVinHint: String? = null): CarProfileState {
        val device = Build.DEVICE.orEmpty()
        val model = Build.MODEL.orEmpty()
        val displayId = readSysProp("ro.build.display.id").ifBlank { Build.DISPLAY.orEmpty() }
        val isGeelyKx11 = device.contains("kx11", ignoreCase = true) ||
            model.contains("kx11", ignoreCase = true) ||
            displayId.contains("kx11", ignoreCase = true)

        val cores = Runtime.getRuntime().availableProcessors()
        val totalRamGb = runCatching {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            String.format(Locale.US, "%.1fGB RAM", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
        }.getOrDefault("-- RAM")

        val resolvedModel = when {
            isGeelyKx11 -> "吉利星越L (${device.ifBlank { "kx11_high" }})"
            model.isNotBlank() -> "$model (${device.ifBlank { Build.BRAND }})"
            else -> "Android 车机设备"
        }
        val shortBuild = displayId.take(36).ifBlank { "未知固件" }
        val resolvedSpec = "Android ${Build.VERSION.RELEASE} · ${cores}核 · $totalRamGb · 系统版本 $shortBuild"

        val existingVin = prefs.getString("cached_vin", "").orEmpty()
        val detectedVin = when {
            !adbVinHint.isNullOrBlank() && adbVinHint.length >= 10 -> adbVinHint.trim()
            else -> probeVinSafely().ifBlank { if (force) existingVin else "" }
        }

        prefs.edit()
            .putBoolean("identity_cached", true)
            .putString("cached_model", resolvedModel)
            .putString("cached_spec", resolvedSpec)
            .apply {
                if (detectedVin.isNotBlank()) putString("cached_vin", detectedVin)
            }
            .apply()

        return loadProfile()
    }

    private fun readSysProp(key: String): String {
        return runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            val m = sp.getMethod("get", String::class.java, String::class.java)
            (m.invoke(null, key, "") as? String)?.trim().orEmpty()
        }.getOrDefault("")
    }

    /** 依次尝试 ECARX Device API -> SystemProperties 探测车架号（安全反射，绝不崩溃） */
    private fun probeVinSafely(): String {
        // 1. ECARX Device.create(ctx).getVin()
        runCatching {
            val cls = Class.forName("com.ecarx.xui.adaptapi.device.Device")
            val dev = cls.getMethod("create", Context::class.java).invoke(null, appCtx)
            if (dev != null) {
                for (mName in listOf("getVin", "getVehicleVin")) {
                    val v = runCatching { dev.javaClass.getMethod(mName).invoke(dev) as? String }.getOrNull()
                    if (!v.isNullOrBlank() && v.length >= 10 && !v.equals("unknown", ignoreCase = true)) {
                        return v.trim()
                    }
                }
            }
        }
        // 2. 常见车机系统属性
        for (prop in listOf("persist.sys.vin", "persist.ecarx.vin", "ro.ecarx.vin", "ro.vehicle.vin", "sys.car.vin")) {
            val v = readSysProp(prop)
            if (v.length >= 10 && !v.equals("unknown", ignoreCase = true)) return v
        }
        return ""
    }

    fun saveVin(vin: String) {
        prefs.edit().putString("cached_vin", vin.trim().uppercase(Locale.US)).apply()
    }

    fun syncLiveOdometerAndMaint(liveOdoKm: Int?, liveMaintKm: Int?) {
        val editor = prefs.edit()
        var changed = false
        if (liveOdoKm != null && liveOdoKm > 0 && liveOdoKm != prefs.getInt("odo_km", 0)) {
            editor.putInt("odo_km", liveOdoKm)
            changed = true
        }
        if (liveMaintKm != null && liveMaintKm >= 0 && liveOdoKm != null && liveOdoKm > 0) {
            val target = liveOdoKm + liveMaintKm
            if (target != prefs.getInt("next_maint_km", 0)) {
                editor.putInt("next_maint_km", target)
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    fun saveOdometer(km: Int) {
        val safe = km.coerceIn(0, 999999)
        val nextMaint = if (safe > 0) ((safe / 10000) + 1) * 10000 else 0
        prefs.edit().putInt("odo_km", safe).putInt("next_maint_km", nextMaint).apply()
    }

    fun markMaintenanceDone(currentKm: Int) {
        val next = currentKm + 10000
        prefs.edit().putInt("next_maint_km", next).apply()
    }

    fun saveInsuranceDate(year: Int, month: Int, day: Int) {
        val text = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        prefs.edit().putString("ins_date", text).apply()
    }

    fun saveInspectionDate(year: Int, month: Int, day: Int) {
        val text = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        prefs.edit().putString("insp_date", text).apply()
    }

    private fun computeDaysUntilNextCycle(dateStr: String, cycleYears: Int): Int? {
        if (dateStr.isBlank()) return null
        val parts = dateStr.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        val target = Calendar.getInstance().apply {
            set(Calendar.YEAR, y + cycleYears)
            set(Calendar.MONTH, (m - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, d.coerceIn(1, 28))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }
        val now = Calendar.getInstance()
        // 若已超过一年/两年周期，自动滚算到下一个有效周期，或显示 0 天（已到期）
        val diffMs = target.timeInMillis - now.timeInMillis
        return TimeUnit.MILLISECONDS.toDays(diffMs).toInt().coerceAtLeast(0)
    }

    fun loadParkingLocation(): Pair<String, String> {
        val floor = prefs.getString("park_floor", "B2") ?: "B2"
        val zone = prefs.getString("park_zone", "A区") ?: "A区"
        return floor to zone
    }

    fun saveParkingLocation(floor: String, zone: String) {
        prefs.edit()
            .putString("park_floor", floor)
            .putString("park_zone", zone)
            .putLong("park_ts", System.currentTimeMillis())
            .apply()
    }

    fun loadParkingStartMs(): Long = prefs.getLong("park_ts", System.currentTimeMillis() - 42 * 60_000L)

    fun onTelemetryTick(
        prevTrip: TripSummaryState,
        speedKmh: Int,
        fuelPercent: Float,
        brakePercent: Float
    ): Pair<TripSummaryState, RefuelRecord?> {
        val now = System.currentTimeMillis()
        val dtSec = ((now - lastTickMs).coerceIn(200L, 5000L)) / 1000f
        lastTickMs = now

        var refuelRecord: RefuelRecord? = null
        if (lastObservedFuelPct >= 0f && fuelPercent - lastObservedFuelPct >= 12f && speedKmh <= 5) {
            val deltaLiters = ((fuelPercent - lastObservedFuelPct) / 100f) * 55f
            val dateStr = SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(Date(now))
            refuelRecord = RefuelRecord(dateStr, deltaLiters, fuelPercent.toInt())
            val summary = "$dateStr 自动识别加油约 ${String.format("%.1f", deltaLiters)}L（油量升至 ${fuelPercent.toInt()}%）"
            prefs.edit().putString("last_refuel", summary).apply()
        }
        if (fuelPercent > 0f) {
            lastObservedFuelPct = fuelPercent
        }

        val addedKm = if (speedKmh > 1) (speedKmh * dtSec / 3600f) else 0f
        val newDist = prevTrip.distanceKm + addedKm
        val estFuel = newDist * 0.082f
        val hardBrake = brakePercent >= 75f && speedKmh >= 25
        val newHardCount = prevTrip.hardBrakeCount + if (hardBrake) 1 else 0
        val score = (100 - newHardCount * 3).coerceIn(60, 100)

        val nextTrip = prevTrip.copy(
            elapsedSeconds = prevTrip.elapsedSeconds + if (speedKmh > 0) 1 else 0,
            maxSpeedKmh = maxOf(prevTrip.maxSpeedKmh, speedKmh),
            distanceKm = newDist,
            estimatedFuelLiters = estFuel,
            hardBrakeCount = newHardCount,
            smoothnessScore = score
        )
        return nextTrip to refuelRecord
    }
}
