package com.xingyuel.cockpit.ai

import android.content.Context
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AiProvider(
    val id: String,
    val label: String,
    val defaultEndpoint: String,
    val defaultModel: String,
    val keyHint: String
) {
    DEEPSEEK(
        id = "deepseek",
        label = "DeepSeek",
        defaultEndpoint = "https://api.deepseek.com/v1/chat/completions",
        defaultModel = "deepseek-chat",
        keyHint = "填入 DeepSeek 平台 API Key (sk-...)"
    ),
    DOUBAO(
        id = "doubao",
        label = "豆包方舟",
        defaultEndpoint = "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
        defaultModel = "doubao-1-5-pro-32k-250115",
        keyHint = "填入火山引擎方舟 API Key（模型栏可填 ep-xxx 接入点）"
    ),
    QWEN(
        id = "qwen",
        label = "通义千问",
        defaultEndpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        defaultModel = "qwen-plus",
        keyHint = "填入阿里云百炼 DashScope API Key (sk-...)"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义兼容",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini",
        keyHint = "填入任意 OpenAI 兼容接口 API Key"
    );

    companion object {
        fun fromId(id: String?): AiProvider =
            values().firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

data class AiConfig(
    val providerId: String = AiProvider.DEEPSEEK.id,
    val apiKey: String = "",
    val endpointUrl: String = AiProvider.DEEPSEEK.defaultEndpoint,
    val model: String = AiProvider.DEEPSEEK.defaultModel,
    val autoSpeakReply: Boolean = true,
    val carControlEnabled: Boolean = true,
    val customPrompt: String = ""
) {
    val provider: AiProvider get() = AiProvider.fromId(providerId)
}

data class AiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val content: String,
    val actionNote: String? = null,
    val timeText: String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
)

data class AiReply(
    val displayText: String,
    val commands: List<String>
)

object AiConfigStore {
    private const val PREFS = "xyl_ai_prefs"

    fun load(context: Context): AiConfig {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pid = sp.getString("provider_id", AiProvider.DEEPSEEK.id) ?: AiProvider.DEEPSEEK.id
        val provider = AiProvider.fromId(pid)
        return AiConfig(
            providerId = provider.id,
            apiKey = sp.getString("key_${provider.id}", "") ?: "",
            endpointUrl = sp.getString("url_${provider.id}", provider.defaultEndpoint)
                ?.takeIf { it.isNotBlank() } ?: provider.defaultEndpoint,
            model = sp.getString("model_${provider.id}", provider.defaultModel)
                ?.takeIf { it.isNotBlank() } ?: provider.defaultModel,
            autoSpeakReply = sp.getBoolean("auto_speak", true),
            carControlEnabled = sp.getBoolean("car_control", true),
            customPrompt = sp.getString("custom_prompt", "") ?: ""
        )
    }

    fun switchProvider(context: Context, provider: AiProvider): AiConfig {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putString("provider_id", provider.id).apply()
        return load(context)
    }

    fun save(context: Context, config: AiConfig) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit()
            .putString("provider_id", config.providerId)
            .putString("key_${config.providerId}", config.apiKey.trim())
            .putString("url_${config.providerId}", config.endpointUrl.trim())
            .putString("model_${config.providerId}", config.model.trim())
            .putBoolean("auto_speak", config.autoSpeakReply)
            .putBoolean("car_control", config.carControlEnabled)
            .putString("custom_prompt", config.customPrompt.trim())
            .apply()
    }
}

object AiAssistantClient {
    private val CMD_REGEX = Regex("\\[\\[CMD:([^\\]]+)\\]\\]")

    suspend fun sendChat(
        config: AiConfig,
        history: List<AiChatMessage>,
        userText: String,
        snapshot: VehicleSnapshot
    ): Result<AiReply> = withContext(Dispatchers.IO) {
        val key = config.apiKey.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先在左侧填入 ${config.provider.label} 的 API Key"))
        }
        val endpoint = config.endpointUrl.trim().ifBlank { config.provider.defaultEndpoint }
        val modelName = config.model.trim().ifBlank { config.provider.defaultModel }

        runCatching {
            val messages = JSONArray()
            messages.put(JSONObject().apply {
                put("role", "system")
                put("content", buildSystemPrompt(config, snapshot))
            })
            history.takeLast(8).forEach { msg ->
                messages.put(JSONObject().apply {
                    put("role", if (msg.isUser) "user" else "assistant")
                    put("content", msg.content)
                })
            }
            messages.put(JSONObject().apply {
                put("role", "user")
                put("content", userText.trim())
            })

            val bodyJson = JSONObject().apply {
                put("model", modelName)
                put("messages", messages)
                put("temperature", 0.65)
                put("max_tokens", 512)
                put("stream", false)
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $key")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(bodyJson.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            conn.disconnect()

            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(respText).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                val friendly = when (code) {
                    401 -> "API Key 无效或未授权 (401)"
                    402 -> "账号余额不足，请前往平台充值 (402)"
                    404 -> "模型名称或接口地址不正确 (404)"
                    429 -> "请求太频繁或额度已用完 (429)"
                    else -> "接口返回错误 HTTP $code"
                }
                throw IllegalStateException(if (errMsg.isNotBlank()) "$friendly：$errMsg" else friendly)
            }

            val root = JSONObject(respText)
            val choices = root.optJSONArray("choices")
            val rawContent = choices
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()

            if (rawContent.isBlank()) {
                throw IllegalStateException("AI 返回内容为空，请稍后重试")
            }

            val cmds = if (config.carControlEnabled) {
                CMD_REGEX.findAll(rawContent).map { it.groupValues[1].trim() }.toList()
            } else {
                emptyList()
            }
            val cleanText = CMD_REGEX.replace(rawContent, "").trim().ifBlank { "好的，已为你执行。" }
            AiReply(displayText = cleanText, commands = cmds)
        }
    }

    private fun buildSystemPrompt(config: AiConfig, s: VehicleSnapshot): String {
        val sb = StringBuilder()
        sb.append("你是「Binz小助手」内置的 2021 款吉利星越L 车载 AI 语音助手。回答简洁、自然、口语化，适合在开车时语音朗读（尽量控制在 2~4 句话内，不要输出 Markdown 星号或复杂符号）。\n")
        if (config.customPrompt.isNotBlank()) {
            sb.append("用户补充人设要求：").append(config.customPrompt.trim()).append("\n")
        }
        sb.append("当前车辆实时状态：")
        sb.append("车速 ${s.speedKmh ?: 0} km/h，")
        sb.append("转速 ${s.rpm ?: 0} rpm，")
        sb.append("挡位 ${s.gear}，")
        sb.append("油量 ${s.fuelPercent.toInt()}%，")
        sb.append("剩余续航 ${s.rangeKm?.let { "${it}km" } ?: "未知"}，")
        sb.append("水温 ${s.coolantC?.let { "${it}°C" } ?: "未知"}，")
        sb.append("车外温度 ${s.ambientTempC?.let { "${it.toInt()}°C" } ?: "未知"}，")
        sb.append("胎压(Bar) 前左=${s.tpmsFlBar?.let { String.format("%.2f", it) } ?: "--"} 前右=${s.tpmsFrBar?.let { String.format("%.2f", it) } ?: "--"} 后左=${s.tpmsRlBar?.let { String.format("%.2f", it) } ?: "--"} 后右=${s.tpmsRrBar?.let { String.format("%.2f", it) } ?: "--"}，")
        sb.append("主驾加热${s.driverSeatHeat}档/通风${s.driverSeatVent}档，")
        sb.append("副驾加热${s.passengerSeatHeat}档/通风${s.passengerSeatVent}档。\n")

        if (config.carControlEnabled) {
            sb.append(
                """
                当用户明确要求控制车辆或导航时，请在回复末尾附带对应指令标签（可多个），系统会自动执行：
                - 开关副驾屏：[[CMD:PASSENGER_SCREEN:ON]] 或 [[CMD:PASSENGER_SCREEN:OFF]]
                - 开关空调：[[CMD:HVAC_POWER:ON]] 或 [[CMD:HVAC_POWER:OFF]]
                - 调节空调温度(16~32)：[[CMD:HVAC_TEMP:23]]
                - 主驾座椅加热/通风(0关闭,1~3档)：[[CMD:SEAT_HEAT_DRIVER:2]] / [[CMD:SEAT_VENT_DRIVER:2]]
                - 副驾座椅加热/通风(0关闭,1~3档)：[[CMD:SEAT_HEAT_PASS:2]] / [[CMD:SEAT_VENT_PASS:2]]
                - 高德导航：[[CMD:NAVI_HOME]] / [[CMD:NAVI_COMPANY]] / [[CMD:NAVI_GAS]]
                - 仪表投射：[[CMD:CLUSTER_CAST:ON]] / [[CMD:CLUSTER_CAST:OFF]]
                - 音乐控制：[[CMD:PLAY_PAUSE]] / [[CMD:NEXT_TRACK]] / [[CMD:PREV_TRACK]]
                仅在用户确实发出控制请求时输出标签，闲聊或查车况不要输出标签。
                """.trimIndent()
            )
        }
        return sb.toString()
    }
}
