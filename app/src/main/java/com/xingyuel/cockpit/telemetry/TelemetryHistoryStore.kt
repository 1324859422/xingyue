package com.xingyuel.cockpit.telemetry

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.Locale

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
    private val csvFile = File(appCtx.filesDir, "telemetry_history.csv")
    private val legacyJsonFile = File(appCtx.filesDir, "telemetry_history.json")
    private val lock = Any()
    private val samples = ArrayList<TelemetrySample>(4096)
    private val pendingDiskRows = ArrayList<TelemetrySample>(64)
    private var lastStoredTs: Long = 0L
    private var lastSaveMs: Long = 0L

    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION_DAYS, 3).coerceIn(1, 7)
        set(value) {
            val safe = value.coerceIn(1, 7)
            prefs.edit().putInt(KEY_RETENTION_DAYS, safe).apply()
            synchronized(lock) {
                pruneExpiredLocked(System.currentTimeMillis())
                rewriteFullCsvLocked()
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
            val pruned = pruneExpiredLocked(System.currentTimeMillis())
            if (pruned) rewriteFullCsvLocked()
        }
    }

    /**
     * V13.4 多天持久化引擎：
     * - 永久历史按 5 秒/点 自动落盘（本回合实时曲线仍在内存中 1 秒/点），
     *   25,000 点可完整保存约 35 小时连续驾驶，轻松覆盖 3~7 天早晚通勤行程！
     * - 采用紧凑 CSV 追加写入，车机突然断电也不会丢早晨行程。
     */
    fun append(sample: TelemetrySample) {
        synchronized(lock) {
            if (lastStoredTs > 0L && (sample.ts - lastStoredTs) < APPEND_MIN_INTERVAL_MS) {
                return
            }
            samples.add(sample)
            pendingDiskRows.add(sample)
            lastStoredTs = sample.ts
            val pruned = pruneExpiredLocked(sample.ts)
            if (pruned) {
                rewriteFullCsvLocked()
                lastSaveMs = sample.ts
            } else if (sample.ts - lastSaveMs >= SAVE_INTERVAL_MS || pendingDiskRows.size >= 10) {
                appendPendingCsvLocked()
                lastSaveMs = sample.ts
            }
        }
    }

    fun getSamples(windowMs: Long): List<TelemetrySample> = synchronized(lock) {
        val now = System.currentTimeMillis()
        if (pruneExpiredLocked(now)) {
            rewriteFullCsvLocked()
        }
        if (windowMs <= 0L) return ArrayList(samples)
        val cutoff = now - windowMs
        samples.filter { it.ts >= cutoff }
    }

    fun count(): Int = synchronized(lock) { samples.size }

    fun storageKb(): Int {
        val bytes = when {
            csvFile.exists() -> csvFile.length()
            legacyJsonFile.exists() -> legacyJsonFile.length()
            else -> 0L
        }
        return ((bytes + 1023L) / 1024L).toInt()
    }

    fun clearAll() {
        synchronized(lock) {
            samples.clear()
            pendingDiskRows.clear()
            lastStoredTs = 0L
            runCatching { if (csvFile.exists()) csvFile.delete() }
            runCatching { if (legacyJsonFile.exists()) legacyJsonFile.delete() }
        }
    }

    fun flush() {
        synchronized(lock) {
            if (pendingDiskRows.isNotEmpty()) {
                appendPendingCsvLocked()
            }
        }
    }

    private fun pruneExpiredLocked(nowMs: Long): Boolean {
        val cutoff = nowMs - retentionDays * 86_400_000L
        var dropCount = 0
        while (dropCount < samples.size && samples[dropCount].ts < cutoff) dropCount++
        var changed = false
        if (dropCount > 0) {
            samples.subList(0, dropCount).clear()
            changed = true
        }
        if (samples.size > MAX_SAMPLES) {
            samples.subList(0, samples.size - MAX_SAMPLES).clear()
            changed = true
        }
        return changed
    }

    private fun loadFromDiskLocked() {
        samples.clear()
        pendingDiskRows.clear()
        if (csvFile.exists()) {
            runCatching {
                csvFile.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.isEmpty()) return@forEach
                        val p = line.split(',')
                        if (p.size >= 8) {
                            val ts = p[0].toLongOrNull() ?: return@forEach
                            samples.add(
                                TelemetrySample(
                                    ts = ts,
                                    speedKmh = p[1].toFloatOrNull() ?: 0f,
                                    trafficKbps = p[2].toFloatOrNull() ?: 0f,
                                    coolantC = p[3].toFloatOrNull() ?: 0f,
                                    brakePercent = p[4].toFloatOrNull() ?: 0f,
                                    cabinTempC = p[5].toFloatOrNull() ?: 0f,
                                    voltageV = p[6].toFloatOrNull() ?: 0f,
                                    rpm = p[7].toFloatOrNull() ?: 0f,
                                    throttlePercent = p.getOrNull(8)?.toFloatOrNull() ?: 0f,
                                    steeringDeg = p.getOrNull(9)?.toFloatOrNull() ?: 0f,
                                    outdoorTempC = p.getOrNull(10)?.toFloatOrNull() ?: 0f
                                )
                            )
                        }
                    }
                }
            }
            lastStoredTs = samples.lastOrNull()?.ts ?: 0L
            return
        }

        // 兼容旧版 telemetry_history.json 自动无损迁移到 CSV
        if (legacyJsonFile.exists()) {
            runCatching {
                val arr = JSONArray(legacyJsonFile.readText())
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
                if (samples.isNotEmpty()) {
                    rewriteFullCsvLocked()
                }
                legacyJsonFile.delete()
            }
            lastStoredTs = samples.lastOrNull()?.ts ?: 0L
        }
    }

    private fun formatCsvLine(s: TelemetrySample): String = String.format(
        Locale.US,
        "%d,%.1f,%.1f,%.1f,%.1f,%.1f,%.1f,%.0f,%.1f,%.1f,%.1f\n",
        s.ts, s.speedKmh, s.trafficKbps, s.coolantC, s.brakePercent,
        s.cabinTempC, s.voltageV, s.rpm, s.throttlePercent, s.steeringDeg, s.outdoorTempC
    )

    private fun appendPendingCsvLocked() {
        if (pendingDiskRows.isEmpty()) return
        runCatching {
            OutputStreamWriter(FileOutputStream(csvFile, true), StandardCharsets.UTF_8).use { w ->
                for (s in pendingDiskRows) {
                    w.write(formatCsvLine(s))
                }
                w.flush()
            }
            pendingDiskRows.clear()
        }
    }

    private fun rewriteFullCsvLocked() {
        runCatching {
            val tmp = File(appCtx.filesDir, "telemetry_history.csv.tmp")
            OutputStreamWriter(FileOutputStream(tmp, false), StandardCharsets.UTF_8).use { w ->
                for (s in samples) {
                    w.write(formatCsvLine(s))
                }
                w.flush()
            }
            if (csvFile.exists()) csvFile.delete()
            tmp.renameTo(csvFile)
            pendingDiskRows.clear()
        }
    }

    companion object {
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_SELECTED_CURVES = "selected_curves"
        private const val KEY_COLLAPSED_CURVES = "collapsed_curves"
        private const val MAX_SAMPLES = 25_000
        private const val APPEND_MIN_INTERVAL_MS = 5_000L
        private const val SAVE_INTERVAL_MS = 15_000L
    }
}
