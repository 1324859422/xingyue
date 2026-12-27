package com.xingyuel.cockpit.car

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val modelName: String = "2021款 星越L 2.0TD DCT EVO 两驱尊贵型",
    val hardwareSpec: String = "高通 SA8155 · 8核 · 7GB RAM · Android 9 (kx11_high)",
    val odometerKm: Int = 36820,
    val nextMaintenanceKm: Int = 40000,
    val maintenanceIntervalKm: Int = 10000,
    val inspectionDaysLeft: Int = 148,
    val insuranceDaysLeft: Int = 92,
    val autoRefuelEnabled: Boolean = true,
    val lastRefuelText: String = "暂未检测到新加油记录（油量突增≥12%自动记录）"
)

/**
 * 行程自动小计 + 油量突增自动加油检测 + 爱车档案持久化
 */
class TripAndProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("xyl_profile_v8", Context.MODE_PRIVATE)
    private var lastObservedFuelPct: Float = -1f
    private var lastTickMs: Long = System.currentTimeMillis()

    fun loadProfile(): CarProfileState {
        return CarProfileState(
            odometerKm = prefs.getInt("odo_km", 36820),
            nextMaintenanceKm = prefs.getInt("next_maint_km", 40000),
            inspectionDaysLeft = prefs.getInt("insp_days", 148),
            insuranceDaysLeft = prefs.getInt("ins_days", 92),
            autoRefuelEnabled = prefs.getBoolean("auto_refuel", true),
            lastRefuelText = prefs.getString(
                "last_refuel",
                "油量单次上升 ≥12% 时自动记录，无需手动输入"
            ) ?: "油量单次上升 ≥12% 时自动记录"
        )
    }

    fun saveOdometer(km: Int) {
        val safe = km.coerceIn(0, 999999)
        val nextMaint = ((safe / 10000) + 1) * 10000
        prefs.edit().putInt("odo_km", safe).putInt("next_maint_km", nextMaint).apply()
    }

    fun markMaintenanceDone(currentKm: Int) {
        val next = currentKm + 10000
        prefs.edit().putInt("next_maint_km", next).apply()
    }

    fun updateCountdowns(inspDays: Int, insDays: Int) {
        prefs.edit()
            .putInt("insp_days", inspDays.coerceIn(0, 730))
            .putInt("ins_days", insDays.coerceIn(0, 366))
            .apply()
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

    /**
     * 每秒调用一次：自动统计本次行程时间、最高车速、估算油耗，并自动检测加油事件
     */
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
        val estFuel = newDist * 0.082f // 2.0T 综合约 8.2L/100km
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
