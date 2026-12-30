package com.xingyuel.cockpit.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CarApiNote(
    val name: String,
    val status: String, // "OK" | "FAIL" | "INFO"
    val detail: String,
    val updatedAt: String
)

/**
 * V15.52 实车接口经验本（本地持久化 JSON）
 * - 预置 2021 款星越 L (kx11_high) 已实车验证过的包名、接口与踩坑记录
 * - AI 在实车排查中通过 [[CMD:SAVE_NOTE:名称|OK/FAIL|结论]] 自动追加或更新
 * - 每次对话自动注入系统提示词，所有模型共享记忆，越测越聪明
 */
object CarApiKnowledgeStore {
    private const val FILE_NAME = "car_api_knowledge.json"
    private const val MAX_NOTES = 60

    private fun nowStr(): String = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())

    private fun builtInDefaults(): List<CarApiNote> {
        val t = "预置"
        return listOf(
            CarApiNote("车型与屏幕", "INFO", "2021款吉利星越L(kx11_high), SA8155, Android 9/API 28, 中控1920x720@160dpi, 仪表推荐#2槽位", t),
            CarApiNote("原厂地图", "OK", "包名 com.geely.map (uid:1000, v100.304.003); 车主另装有高德地图车机版", t),
            CarApiNote("原厂屏保", "OK", "包名 com.geely.screensaver (uid:1000, v1.0.20260402G); 无障碍已精确匹配接管", t),
            CarApiNote("原厂语音助手", "INFO", "com.baidu.che.codriver (uid:1000) 与 AI语音助手 com.baidu.dueros.assistant (uid:10050)", t),
            CarApiNote("副驾屏开关", "OK", "FUNC_PASSENGER_SCREEN=539495936 (0x20280200), ZONE_GLOBAL; 1=亮屏开启, 0=息屏关闭", t),
            CarApiNote("360全景影像", "OK", "FUNC_AVM_360=587399424 (0x23030100), 1=开启, 0=关闭", t),
            CarApiNote("DIM仪表投射", "OK", "启动投射需先发 DIM 0 复位等待约260ms，再切 M3(1..4) 激活；画幅固定720p(cropMode=0)", t),
            CarApiNote("四轮胎压与胎温", "OK", "胎压 0x500100~0x500400 (kPa->Bar), 胎温 0x500500~0x500800 (°C)", t),
            CarApiNote("空调状态读取", "INFO", "需同时轮询 glyCar 与 ECARX ICarFunction(含 getCustomizeFunctionValue 浮点温度) 与 ZONE_GLOBAL", t),
            CarApiNote("系统语音识别", "FAIL", "车机已精简 Android SpeechRecognizer；必须走直连麦克风 AudioRecord + 云端免费 SenseVoiceSmall ASR", t),
            CarApiNote("点火自动智能省油", "OK", "已实车验证可用，打开该开关后确实会自动开启智能省油模式", t)
        )
    }

    private fun file(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun loadAll(context: Context): List<CarApiNote> {
        val f = file(context)
        if (!f.exists()) {
            val defaults = builtInDefaults()
            saveAll(context, defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = mutableListOf<CarApiNote>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name").trim()
                val detail = o.optString("detail").trim()
                if (name.isNotBlank() && detail.isNotBlank()) {
                    out.add(
                        CarApiNote(
                            name = name,
                            status = o.optString("status", "INFO").trim().uppercase(Locale.US),
                            detail = detail,
                            updatedAt = o.optString("updatedAt", "").trim()
                        )
                    )
                }
            }
            if (out.isEmpty()) builtInDefaults() else out
        }.getOrElse { builtInDefaults() }
    }

    private fun saveAll(context: Context, list: List<CarApiNote>) {
        runCatching {
            val arr = JSONArray()
            list.takeLast(MAX_NOTES).forEach { n ->
                arr.put(
                    JSONObject().apply {
                        put("name", n.name)
                        put("status", n.status)
                        put("detail", n.detail)
                        put("updatedAt", n.updatedAt)
                    }
                )
            }
            file(context).writeText(arr.toString(2), Charsets.UTF_8)
        }
    }

    fun upsertNote(context: Context, rawName: String, rawStatus: String, rawDetail: String): CarApiNote? {
        val name = rawName.trim()
        val detail = rawDetail.trim()
        if (name.isBlank() || detail.isBlank()) return null
        val status = when (rawStatus.trim().uppercase(Locale.US)) {
            "OK", "PASS", "可用", "成功" -> "OK"
            "FAIL", "ERR", "ERROR", "不可用", "失败" -> "FAIL"
            else -> "INFO"
        }
        val note = CarApiNote(name = name, status = status, detail = detail, updatedAt = nowStr())
        val current = loadAll(context).toMutableList()
        val idx = current.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        if (idx >= 0) {
            current[idx] = note
        } else {
            current.add(note)
        }
        saveAll(context, current)
        return note
    }

    fun resetToDefaults(context: Context): List<CarApiNote> {
        val defaults = builtInDefaults()
        saveAll(context, defaults)
        return defaults
    }

    fun buildPromptSummary(context: Context): String {
        val notes = loadAll(context)
        if (notes.isEmpty()) return ""
        return buildString {
            appendLine("【实车已验证接口经验本（请优先遵循，勿重复踩坑）】")
            notes.forEach { n ->
                appendLine("- [${n.status}] ${n.name}: ${n.detail}")
            }
        }.trim()
    }

    fun exportText(context: Context): String {
        val notes = loadAll(context)
        return buildString {
            appendLine("=== 2021星越L 实车接口经验本（共 ${notes.size} 条）===")
            notes.forEach { n ->
                appendLine("[${n.status}] ${n.name} (${n.updatedAt})：${n.detail}")
            }
        }.trim()
    }
}
