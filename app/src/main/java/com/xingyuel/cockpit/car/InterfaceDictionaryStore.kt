package com.xingyuel.cockpit.car

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class InterfaceDictEntry(
    val idHex: String,
    val constName: String,
    val zhMeaning: String,
    val category: String,
    val latestValue: String = "--",
    val updatedAt: String = "内置已验证"
)

/**
 * V13.0 实车接口数据字典持久化存储：
 * - 自动保存所有已验证 & 实车探测抓取到的接口 ID、英文常量名、中文大白话解释与最新实车读数
 * - 下次启动直接从本地读取，可在「接口中心 -> 已抓取数据字典」随时查阅
 */
object InterfaceDictionaryStore {
    private const val PREF_NAME = "xyl_iface_dict_v13"
    private const val KEY_JSON = "entries_json"

    private val defaultEntries = listOf(
        InterfaceDictEntry("0x100100", "SENSOR_CAR_SPEED", "实时车速（原始 m/s，×3.6 换算为 km/h）", "动力行驶"),
        InterfaceDictEntry("0x100900", "SENSOR_RPM_KX11", "发动机实时转速（RPM，用于启停判定与仪表）", "动力行驶"),
        InterfaceDictEntry("0x101400", "SENSOR_ACCEL_PEDAL", "油门踏板开合深度（0~100%）", "动力行驶"),
        InterfaceDictEntry("0x101300", "SENSOR_BRAKE_PEDAL", "刹车踏板制动深度（0~100%）", "动力行驶"),
        InterfaceDictEntry("0x101000", "SENSOR_STEERING_ANGLE", "方向盘实时转角（原始弧度，已转角度°）", "动力行驶"),
        InterfaceDictEntry("0x404500", "SENSOR_FUEL_PERCENTAGE", "剩余油量百分比（0~100%，含自动加油识别）", "油量保养"),
        InterfaceDictEntry("0x100600", "SENSOR_FUEL_LEVEL", "剩余油量体积（原始毫升 ml，÷1000 换算升）", "油量保养"),
        InterfaceDictEntry("0x100700", "SENSOR_ODOMETER", "车辆当前总里程（ODO，单位 km）", "油量保养"),
        InterfaceDictEntry("0x100800", "SENSOR_RANGE_KM", "当前剩余表显续航里程（km）", "油量保养"),
        InterfaceDictEntry("0x102400", "SENSOR_AVG_FUEL", "综合平均油耗（L/100km）", "油量保养"),
        InterfaceDictEntry("0x102700", "SENSOR_OIL_LEVEL", "发动机机油液位健康度（%）", "油量保养"),
        InterfaceDictEntry("0x403000", "SENSOR_MAINT_KM", "距离下次保养剩余里程（km）", "油量保养"),
        InterfaceDictEntry("0x403100", "SENSOR_MAINT_HOURS", "距离下次保养剩余时间（原始小时 ÷24 换算天）", "油量保养"),
        InterfaceDictEntry("0x100C00", "SENSOR_INDOOR_TEMP", "车内实时环境温度（°C）", "空调舒适"),
        InterfaceDictEntry("0x100B00", "SENSOR_AMBIENT_TEMP", "车外实时环境温度（°C）", "空调舒适"),
        InterfaceDictEntry("0x10030100", "HVAC_AIR_CIRCULATION", "空调内外循环切换（内循环 0x10030101 / 外循环 0x10030102）", "空调舒适"),
        InterfaceDictEntry("0x10040300", "HVAC_DEFROST_REAR", "后风挡与外后视镜除雾加热开关", "空调舒适"),
        InterfaceDictEntry("0x10050200", "HVAC_SEAT_HEATING", "主/副驾座椅加热挡位控制（关 / 1 / 2 / 3 档）", "空调舒适"),
        InterfaceDictEntry("0x10050100", "HVAC_SEAT_VENTILATION", "主驾座椅通风挡位控制（关 / 1 / 2 / 3 档）", "空调舒适"),
        InterfaceDictEntry("0x21020100", "BCM_TRUNK_COMMAND", "电动后备箱打开、中途急停与关闭控制", "车身控制"),
        InterfaceDictEntry("0x20060500", "SETTING_HDC_SWITCH", "陡坡缓降（HDC）辅助开关", "车身控制"),
        InterfaceDictEntry("0x200C0100", "WIPER_SERVICE_POSITION", "前雨刮维修/洗车防冻竖起位置", "车身控制")
    )

    fun loadAll(context: Context): List<InterfaceDictEntry> {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_JSON, null)
        val map = linkedMapOf<String, InterfaceDictEntry>()
        defaultEntries.forEach { map[it.idHex.lowercase()] = it }
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("idHex", "")
                    if (id.isNotBlank()) {
                        map[id.lowercase()] = InterfaceDictEntry(
                            idHex = id,
                            constName = o.optString("constName", ""),
                            zhMeaning = o.optString("zhMeaning", ""),
                            category = o.optString("category", "探测抓取"),
                            latestValue = o.optString("latestValue", "--"),
                            updatedAt = o.optString("updatedAt", "")
                        )
                    }
                }
            }
        }
        return map.values.toList()
    }

    fun recordValue(context: Context, idHex: String, valueText: String) {
        val list = loadAll(context).toMutableList()
        val nowStr = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date())
        val idx = list.indexOfFirst { it.idHex.equals(idHex, ignoreCase = true) }
        if (idx >= 0) {
            list[idx] = list[idx].copy(latestValue = valueText, updatedAt = nowStr)
            saveAll(context, list)
        }
    }

    fun upsertDiscovered(
        context: Context,
        entries: List<InterfaceDictEntry>
    ): Int {
        if (entries.isEmpty()) return 0
        val map = linkedMapOf<String, InterfaceDictEntry>()
        loadAll(context).forEach { map[it.idHex.lowercase()] = it }
        var added = 0
        entries.forEach { e ->
            val k = e.idHex.lowercase()
            val old = map[k]
            if (old == null) added++
            if (old == null || old.latestValue in setOf("全量探测", "未验证")) {
                map[k] = defaultEntries.firstOrNull { it.idHex.equals(k, true) } ?: e
            }
        }
        saveAll(context, map.values.toList())
        return added
    }

    private fun saveAll(context: Context, list: List<InterfaceDictEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("idHex", e.idHex)
                    put("constName", e.constName)
                    put("zhMeaning", e.zhMeaning)
                    put("category", e.category)
                    put("latestValue", e.latestValue)
                    put("updatedAt", e.updatedAt)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, arr.toString())
            .apply()
    }

    /** 根据抓取到的英文常量名自动生成通俗中文解释 */
    fun inferZhMeaning(constName: String): Pair<String, String> {
        val u = constName.uppercase(Locale.US)
        val tokens = u.split('_')
        val cat = when {
            u.startsWith("DM_FUNC_") -> "驾驶模式"
            u.contains("HVAC") || u.contains("TEMP") || u.contains("FAN") || "AC" in tokens || u.contains("BLOW") || u.contains("DEFROST") || u.contains("CIRC") || u.contains("SEAT") -> "空调舒适"
            u.contains("TIRE") || u.contains("TPMS") || u.contains("PRESSURE") -> "胎压底盘"
            u.contains("DOOR") || u.contains("TRUNK") || u.contains("HOOD") || u.contains("WIPER") || u.contains("LIGHT") || u.contains("WINDOW") -> "车身控制"
            u.contains("SPEED") || u.contains("RPM") || u.contains("GEAR") || u.contains("BRAKE") || u.contains("ACCEL") || u.contains("STEER") -> "动力行驶"
            u.contains("FUEL") || u.contains("ODO") || u.contains("MAINT") || u.contains("OIL") || u.contains("RANGE") -> "油量保养"
            else -> "实车探测"
        }
        val parts = mutableListOf<String>()
        if (u == "DM_FUNC_DRIVE_MODE_SELECT") parts.add("驾驶模式选择")
        if (u == "DM_FUNC_ECO_BUTTON") parts.add("经济模式按键")
        if (u.contains("HARD_KEY")) parts.add("实体按键")
        if (u.contains("POWER")) parts.add("总开关")
        if (u.contains("AUTO")) parts.add("自动模式")
        if (u.startsWith("HVAC_") && (u.contains("SYNC") || u.contains("DUAL"))) parts.add("双区同步")
        if (u.contains("TEMP")) parts.add("温度控制/读取")
        if (u.contains("FAN") || u.contains("BLOWER")) parts.add("空调风量")
        if (u.contains("BLOW") && u.contains("MODE")) parts.add("吹风模式")
        if (u.contains("CIRC") || u.contains("RECIRC")) parts.add("内外循环")
        if (u.contains("DEFROST") && u.contains("FRONT")) parts.add("前风挡除雾")
        else if (u.contains("DEFROST") && u.contains("REAR")) parts.add("后风挡除雾")
        else if (u.contains("DEFROST")) parts.add("除雾加热")
        if ("AC" in tokens && !u.contains("ACCEL")) parts.add("A/C 制冷")
        if ("ION" in tokens || u.contains("PM25") || u.contains("AQI") || u.contains("PURIF")) parts.add("空气净化/PM2.5")
        if (u.contains("SEAT") && u.contains("HEAT")) parts.add("座椅加热")
        if (u.contains("SEAT") && u.contains("VENT")) parts.add("座椅通风")
        if (u.contains("TIRE") || u.contains("TPMS")) parts.add("胎压监测")
        if (u.contains("DOOR")) parts.add("车门状态")
        if (u.contains("TRUNK") || u.contains("TAILGATE")) parts.add("电动后备箱")
        if (u.contains("HOOD") || u.contains("BONNET")) parts.add("引擎盖状态")
        if (u.contains("GEAR")) parts.add("挡位信号")
        if (u.contains("SPEED") && cat == "动力行驶") parts.add("车速信号")
        if (u.contains("RPM")) parts.add("发动机转速")
        if (u.contains("STEER")) parts.add("方向盘转角")
        if (u.contains("VIN")) parts.add("车辆车架号(VIN)")
        val meaning = if (parts.isEmpty()) "实车抓取接口（$constName）" else parts.distinct().joinToString(" · ")
        return meaning to cat
    }
}
