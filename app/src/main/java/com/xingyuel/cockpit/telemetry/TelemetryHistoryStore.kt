package com.xingyuel.cockpit.telemetry

import android.content.Context
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class CurveMetric(
    val title: String,
    val unit: String,
    val color: Color,
    val minVal: Float,
    val maxVal: Float
) {
    SPEED("车速曲线", "km/h", Color(0xFF007AFF), 0f, 180f),
    TRAFFIC("网络流量", "KB/s", Color(0xFF5856D6), 0f, 500f),
    COOLANT("水温曲线", "°C", Color(0xFFFF9500), 40f, 120f),
    BRAKE("刹车强度", "%", Color(0xFFFF3B30), 0f, 100f),
    CABIN_TEMP("室内温度", "°C", Color(0xFF34C759), 10f, 40f),
    VOLTAGE("电瓶电压", "V", Color(0xFF00C7BE), 10f, 16f),
    RPM("发动机转速", "RPM", Color(0xFFAF52DE), 0f, 6500f)
}

data class TelemetrySample(
    val timestampMs: Long,
    val speedKmh: Float,
    val trafficKbps: Float,
    val coolantC: Float,
    val brakePct: Float,
    val cabinTempC: Float,
    val voltage: Float,
    val rpm: Float
) {
    fun valueOf(metric: CurveMetric): Float = when (metric) {
        CurveMetric.SPEED -> speedKmh
        CurveMetric.TRAFFIC -> trafficKbps
        CurveMetric.COOLANT -> coolantC
        CurveMetric.BRAKE -> brakePct
        CurveMetric.CABIN_TEMP -> cabinTempC
        CurveMetric.VOLTAGE -> voltage
        CurveMetric.RPM -> rpm
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("t", timestampMs)
        put("s", speedKmh.toDouble())
        put("f", trafficKbps.toDouble())
        put("c", coolantC.toDouble())
        put("b", brakePct.toDouble())
        put("i", cabinTempC.toDouble())
        put("v", voltage.toDouble())
        put("r", rpm.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject): TelemetrySample = TelemetrySample(
            timestampMs = o.optLong("t", 0L),
            speedKmh = o.optDouble("s", 0.0).toFloat(),
            trafficKbps = o.optDouble("f", 0.0).toFloat(),
            coolantC = o.optDouble("c", 86.0).toFloat(),
            brakePct = o.optDouble("b", 0.0).toFloat(),
            cabinTempC = o.optDouble("i", 22.0).toFloat(),
            voltage = o.optDouble("v", 12.6).toFloat(),
            rpm = o.optDouble("r", 820.0).toFloat()
        )
    }
}

/**
 * 轻量级曲线历史存储器：
 * - 支持按天数自动清理（默认保留 3 天，可在 1/3/7 天间切换）
 * - 内存与磁盘双重上限（最多 1200 条记录，文件体积稳定控制在 ~120 KB 以内，不占车机内存）
 */
class TelemetryHistoryStore(private val context: Context) {

    companion object {
        private const val FILE_NAME = "telemetry_history.json"
        private const val PREF_RETENTION_DAYS = "curve_retention_days"
        private const val MAX_SAMPLES = 1200
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }

    private val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, FILE_NAME)
    private val records = ArrayList<TelemetrySample>()
    private var writesSinceFlush = 0

    var retentionDays: Int
        get() = prefs.getInt(PREF_RETENTION_DAYS, 3).coerceIn(1, 7)
        set(value) {
            prefs.edit().putInt(PREF_RETENTION_DAYS, value.coerceIn(1, 7)).apply()
            pruneAndSave()
        }

    init {
        loadFromDisk()
    }

    @Synchronized
    fun addSample(sample: TelemetrySample) {
        records.add(sample)
        pruneInMemory()
        writesSinceFlush++
        if (writesSinceFlush >= 6) {
            writesSinceFlush = 0
            saveToDisk()
        }
    }

    @Synchronized
    fun getSamples(windowMs: Long): List<TelemetrySample> {
        pruneInMemory()
        if (windowMs <= 0L) return records.toList()
        val cutoff = System.currentTimeMillis() - windowMs
        return records.filter { it.timestampMs >= cutoff }
    }

    @Synchronized
    fun totalCount(): Int = records.size

    @Synchronized
    fun fileSizeKb(): Int = if (file.exists()) ((file.length() + 1023) / 1024).toInt() else 0

    @Synchronized
    fun clearAll() {
        records.clear()
        runCatching { if (file.exists()) file.delete() }
    }

    @Synchronized
    fun flush() {
        pruneInMemory()
        saveToDisk()
    }

    @Synchronized
    private fun pruneAndSave() {
        pruneInMemory()
        saveToDisk()
    }

    private fun pruneInMemory() {
        val cutoff = System.currentTimeMillis() - retentionDays * DAY_MS
        if (records.isNotEmpty() && records.first().timestampMs < cutoff) {
            records.removeAll { it.timestampMs < cutoff }
        }
        while (records.size > MAX_SAMPLES) {
            records.removeAt(0)
        }
    }

    private fun loadFromDisk() {
        runCatching {
            if (!file.exists()) return
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                records.add(TelemetrySample.fromJson(arr.getJSONObject(i)))
            }
            pruneInMemory()
        }
    }

    private fun saveToDisk() {
        runCatching {
            val arr = JSONArray()
            for (r in records) arr.put(r.toJson())
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
