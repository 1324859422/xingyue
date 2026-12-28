package com.xingyuel.cockpit.telemetry

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class CurveMetric(
    val id: String,
    val label: String,
    val unit: String,
    val minVal: Float,
    val maxVal: Float,
    val colorHex: Long,
    val defaultEnabled: Boolean
) {
    SPEED("speed", "车速", "km/h", 0f, 120f, 0xFF007AFF, true),
    THROTTLE("throttle", "油门开合", "%", 0f, 100f, 0xFFFF6B35, true),
    BRAKE("brake", "刹车强度", "%", 0f, 100f, 0xFFFF3B30, true),
    RPM("rpm", "发动机转速", "RPM", 0f, 5000f, 0xFFAF52DE, false),
    STEERING("steering", "方向盘转角", "°", -180f, 180f, 0xFF00C7BE, false),
    COOLANT("coolant", "平均油耗", "L", 4f, 18f, 0xFFFF9500, false),
    CABIN_TEMP("cabin", "车内温度", "°C", 0f, 40f, 0xFF34C759, false),
    OUTDOOR_TEMP("outdoor", "车外温度", "°C", -15f, 45f, 0xFF32ADE6, false),
    VOLTAGE("voltage", "机油液位", "%", 0f, 100f, 0xFF00B4D8, false),
    TRAFFIC("traffic", "网络流量", "KB/s", 0f, 800f, 0xFF5856D6, false)
}

data class TelemetrySample(
    val ts: Long,
    val speedKmh: Float,
    val trafficKbps: Float,
    val coolantC: Float,
    val brakePercent: Float,
    val cabinTempC: Float,
    val voltageV: Float,
    val rpm: Float,
    val throttlePercent: Float = 0f,
    val steeringDeg: Float = 0f,
    val outdoorTempC: Float = 0f
) {
    fun valueOf(metric: CurveMetric): Float = when (metric) {
        CurveMetric.SPEED -> speedKmh
        CurveMetric.THROTTLE -> throttlePercent
        CurveMetric.TRAFFIC -> trafficKbps
        CurveMetric.COOLANT -> coolantC
        CurveMetric.BRAKE -> brakePercent
        CurveMetric.CABIN_TEMP -> cabinTempC
        CurveMetric.OUTDOOR_TEMP -> outdoorTempC
        CurveMetric.VOLTAGE -> voltageV
        CurveMetric.RPM -> rpm
        CurveMetric.STEERING -> steeringDeg
    }
}

class TelemetryHistoryStore(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("xyl_telemetry_prefs", Context.MODE_PRIVATE)
    private val file = File(appCtx.filesDir, "telemetry_history.json")
    private val lock = Any()
    private val samples = ArrayList<TelemetrySample>(MAX_SAMPLES)
    private var lastSaveMs: Long = 0L

    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION_DAYS, 3).coerceIn(1, 7)
        set(value) {
            val safe = value.coerceIn(1, 7)
            prefs.edit().putInt(KEY_RETENTION_DAYS, safe).apply()
            synchronized(lock) {
                pruneExpiredLocked(System.currentTimeMillis())
                saveToDiskLocked()
            }
        }

    /** 持久化保存用户勾选的曲线，切页面或重启车机不重置 */
    fun loadSelectedCurves(): Set<CurveMetric> {
        val saved = prefs.getStringSet(KEY_SELECTED_CURVES, null)
            ?: return CurveMetric.values().filter { it.defaultEnabled }.toSet()
        val mapped = CurveMetric.values().filter { it.id in saved }.toSet()
        return if (mapped.isEmpty()) setOf(CurveMetric.SPEED, CurveMetric.THROTTLE, CurveMetric.BRAKE) else mapped
    }

    fun saveSelectedCurves(curves: Set<CurveMetric>) {
        prefs.edit().putStringSet(KEY_SELECTED_CURVES, curves.map { it.id }.toSet()).apply()
    }

    /** 持久化保存折叠状态 */
    fun loadCollapsedCurves(): Set<CurveMetric> {
        val saved = prefs.getStringSet(KEY_COLLAPSED_CURVES, null) ?: return emptySet()
        return CurveMetric.values().filter { it.id in saved }.toSet()
    }

    fun saveCollapsedCurves(collapsed: Set<CurveMetric>) {
        prefs.edit().putStringSet(KEY_COLLAPSED_CURVES, collapsed.map { it.id }.toSet()).apply()
    }

    init {
        synchronized(lock) {
            loadFromDiskLocked()
            pruneExpiredLocked(System.currentTimeMillis())
        }
    }

    fun append(sample: TelemetrySample) {
        synchronized(lock) {
            samples.add(sample)
            pruneExpiredLocked(sample.ts)
            if (sample.ts - lastSaveMs >= SAVE_INTERVAL_MS) {
                saveToDiskLocked()
                lastSaveMs = sample.ts
            }
        }
    }

    fun getSamples(windowMs: Long): List<TelemetrySample> = synchronized(lock) {
        val now = System.currentTimeMillis()
        pruneExpiredLocked(now)
        if (windowMs <= 0L) return ArrayList(samples)
        val cutoff = now - windowMs
        samples.filter { it.ts >= cutoff }
    }

    fun count(): Int = synchronized(lock) { samples.size }
    fun storageKb(): Int = if (file.exists()) ((file.length() + 1023L) / 1024L).toInt() else 0

    fun clearAll() {
        synchronized(lock) {
            samples.clear()
            runCatching { if (file.exists()) file.delete() }
        }
    }

    fun flush() {
        synchronized(lock) { saveToDiskLocked() }
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val cutoff = nowMs - retentionDays * 86_400_000L
        var dropCount = 0
        while (dropCount < samples.size && samples[dropCount].ts < cutoff) dropCount++
        if (dropCount > 0) samples.subList(0, dropCount).clear()
        if (samples.size > MAX_SAMPLES) samples.subList(0, samples.size - MAX_SAMPLES).clear()
    }

    private fun loadFromDiskLocked() {
        if (!file.exists()) return
        runCatching {
            val arr = JSONArray(file.readText())
            samples.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                samples.add(
                    TelemetrySample(
                        ts = o.optLong("t", 0L),
                        speedKmh = o.optDouble("s", 0.0).toFloat(),
                        trafficKbps = o.optDouble("n", 0.0).toFloat(),
                        coolantC = o.optDouble("c", 0.0).toFloat(),
                        brakePercent = o.optDouble("b", 0.0).toFloat(),
                        cabinTempC = o.optDouble("i", 0.0).toFloat(),
                        voltageV = o.optDouble("v", 0.0).toFloat(),
                        rpm = o.optDouble("r", 0.0).toFloat(),
                        throttlePercent = o.optDouble("th", 0.0).toFloat(),
                        steeringDeg = o.optDouble("st", 0.0).toFloat(),
                        outdoorTempC = o.optDouble("ot", 0.0).toFloat()
                    )
                )
            }
        }
    }

    private fun saveToDiskLocked() {
        runCatching {
            val arr = JSONArray()
            for (s in samples) {
                arr.put(
                    JSONObject()
                        .put("t", s.ts)
                        .put("s", s.speedKmh.toDouble())
                        .put("n", s.trafficKbps.toDouble())
                        .put("c", s.coolantC.toDouble())
                        .put("b", s.brakePercent.toDouble())
                        .put("i", s.cabinTempC.toDouble())
                        .put("v", s.voltageV.toDouble())
                        .put("r", s.rpm.toDouble())
                        .put("th", s.throttlePercent.toDouble())
                        .put("st", s.steeringDeg.toDouble())
                        .put("ot", s.outdoorTempC.toDouble())
                )
            }
            file.writeText(arr.toString())
        }
    }

    companion object {
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_SELECTED_CURVES = "selected_curves"
        private const val KEY_COLLAPSED_CURVES = "collapsed_curves"
        private const val MAX_SAMPLES = 1200
        private const val SAVE_INTERVAL_MS = 15_000L
    }
}
