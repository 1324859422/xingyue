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
        defaultModel = "doubao-seed-2-2-turbo-261215",
        keyHint = "填入火山引擎方舟 API Key（只需填一次秘钥）"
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


data class AiModelPreset(
    val modelId: String,
    val label: String,
    val isCustom: Boolean = false
)

object AiModelPresets {
    fun builtInFor(provider: AiProvider): List<AiModelPreset> = when (provider) {
        AiProvider.DOUBAO -> listOf(
            AiModelPreset("doubao-seed-2-2-turbo-261215", "Seed-2.2-Turbo ★推荐"),
            AiModelPreset("doubao-1-5-pro-32k-250115", "豆包 1.5-Pro"),
            AiModelPreset("doubao-1-5-lite-32k-250115", "豆包 1.5-Lite 极速"),
            AiModelPreset("deepseek-v3-250324", "方舟 DeepSeek-V3"),
            AiModelPreset("deepseek-r1-250120", "方舟 DeepSeek-R1")
        )
        AiProvider.DEEPSEEK -> listOf(
            AiModelPreset("deepseek-chat", "DeepSeek-V3 ★推荐"),
            AiModelPreset("deepseek-reasoner", "DeepSeek-R1 思考")
        )
        AiProvider.QWEN -> listOf(
            AiModelPreset("qwen-plus", "Qwen-Plus ★推荐"),
            AiModelPreset("qwen-turbo", "Qwen-Turbo 极速"),
            AiModelPreset("qwen-max", "Qwen-Max 旗舰")
        )
        AiProvider.CUSTOM -> listOf(
            AiModelPreset("gpt-4o-mini", "GPT-4o-mini ★通用"),
            AiModelPreset("gpt-4o", "GPT-4o 旗舰"),
            AiModelPreset("moonshot-v1-8k", "Kimi (Moonshot)"),
            AiModelPreset("glm-4-flash", "智谱 GLM-4-Flash"),
            AiModelPreset("Qwen/Qwen2.5-7B-Instruct", "硅基流动 Qwen2.5"),
            AiModelPreset("deepseek/deepseek-chat", "OpenRouter DeepSeek")
        )
    }

    fun recommendedEndpointForCustomModel(modelId: String): String? = when (modelId) {
        "gpt-4o-mini", "gpt-4o" -> "https://api.openai.com/v1/chat/completions"
        "moonshot-v1-8k" -> "https://api.moonshot.cn/v1/chat/completions"
        "glm-4-flash" -> "https://open.bigmodel.cn/api/paas/v4/chat/completions"
        "Qwen/Qwen2.5-7B-Instruct" -> "https://api.siliconflow.cn/v1/chat/completions"
        "deepseek/deepseek-chat" -> "https://openrouter.ai/api/v1/chat/completions"
        else -> null
    }
}


data class AiSavedProfile(
    val id: String,
    val name: String,
    val providerId: String,
    val apiKey: String,
    val endpointUrl: String,
    val model: String
) {
    val provider: AiProvider get() = AiProvider.fromId(providerId)
}

object AiProfileStore {
    private const val PREFS = "xyl_ai_prefs"
    private const val KEY_PROFILES = "saved_ai_profiles_v1"
    private const val KEY_ACTIVE_ID = "active_ai_profile_id"

    fun loadAll(context: Context): List<AiSavedProfile> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<AiSavedProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id").trim()
                val key = obj.optString("key").trim()
                if (id.isNotBlank() && key.isNotBlank()) {
                    val pid = obj.optString("provider", AiProvider.DOUBAO.id)
                    val p = AiProvider.fromId(pid)
                    list.add(
                        AiSavedProfile(
                            id = id,
                            name = obj.optString("name").trim().ifBlank { "${p.label} · ${obj.optString("model", p.defaultModel).take(14)}" },
                            providerId = p.id,
                            apiKey = key,
                            endpointUrl = obj.optString("url", p.defaultEndpoint).ifBlank { p.defaultEndpoint },
                            model = obj.optString("model", p.defaultModel).ifBlank { p.defaultModel }
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun getActiveId(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_ID, null)

    fun setActiveId(context: Context, id: String?) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE_ID, id).apply()
    }

    fun saveProfile(context: Context, name: String, config: AiConfig): Pair<AiSavedProfile, List<AiSavedProfile>> {
        val p = config.provider
        val cleanName = name.trim().ifBlank { "${p.label} · ${config.model.take(12)}" }
        val existing = loadAll(context).toMutableList()
        val matchIdx = existing.indexOfFirst { it.name == cleanName }
        val item = AiSavedProfile(
            id = if (matchIdx >= 0) existing[matchIdx].id else "prof_${System.currentTimeMillis()}",
            name = cleanName,
            providerId = config.providerId,
            apiKey = config.apiKey.trim(),
            endpointUrl = config.endpointUrl.trim().ifBlank { p.defaultEndpoint },
            model = config.model.trim().ifBlank { p.defaultModel }
        )
        if (matchIdx >= 0) {
            existing[matchIdx] = item
        } else {
            existing.add(item)
        }
        persist(context, existing)
        setActiveId(context, item.id)
        return item to existing
    }

    fun updateProfile(context: Context, id: String, name: String, config: AiConfig): Pair<AiSavedProfile, List<AiSavedProfile>> {
        val p = config.provider
        val cleanName = name.trim().ifBlank { "${p.label} · ${config.model.take(12)}" }
        val existing = loadAll(context).toMutableList()
        val matchIdx = existing.indexOfFirst { it.id == id }
        val item = AiSavedProfile(
            id = if (matchIdx >= 0) id else "prof_${System.currentTimeMillis()}",
            name = cleanName,
            providerId = config.providerId,
            apiKey = config.apiKey.trim(),
            endpointUrl = config.endpointUrl.trim().ifBlank { p.defaultEndpoint },
            model = config.model.trim().ifBlank { p.defaultModel }
        )
        if (matchIdx >= 0) {
            existing[matchIdx] = item
        } else {
            existing.add(item)
        }
        persist(context, existing)
        setActiveId(context, item.id)
        return item to existing
    }

    fun removeProfile(context: Context, id: String): List<AiSavedProfile> {
        val next = loadAll(context).filterNot { it.id == id }
        persist(context, next)
        if (getActiveId(context) == id) setActiveId(context, next.firstOrNull()?.id)
        return next
    }

    private fun persist(context: Context, list: List<AiSavedProfile>) {
        val arr = JSONArray()
        list.forEach { it ->
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("provider", it.providerId)
                put("key", it.apiKey)
                put("url", it.endpointUrl)
                put("model", it.model)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROFILES, arr.toString()).apply()
    }
}

data class AiConfig(
    val providerId: String = AiProvider.DEEPSEEK.id,
    val apiKey: String = "",
    val endpointUrl: String = AiProvider.DEEPSEEK.defaultEndpoint,
    val model: String = AiProvider.DEEPSEEK.defaultModel,
    val autoSpeakReply: Boolean = true,
    val carControlEnabled: Boolean = true,
    val continuousMode: Boolean = true,
    val aecEnabled: Boolean = true,
    val bargeInEnabled: Boolean = true,
    val fastNoThinking: Boolean = true,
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

/**
 * V15.88 本地聊天记录持久化（跨页面切换与重启 App 不丢失，仅在用户点「清空」时删除）。
 */
object AiChatHistoryStore {
    private const val PREFS = "xyl_ai_prefs"
    private const val KEY_HISTORY = "chat_history_v1"
    private const val MAX_MESSAGES = 120

    fun defaultWelcome(): List<AiChatMessage> = listOf(
        AiChatMessage(
            id = 1L,
            isUser = false,
            content = "你好！我是 Binz AI 副驾助手。上方状态胶囊可一眼看清「对话模型 / 语音识别 / 实时通话 / 麦克风」是否就绪，点未就绪项可一键直达配置。"
        )
    )

    fun load(context: Context): List<AiChatMessage> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null).orEmpty()
        if (raw.isBlank()) return defaultWelcome()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<AiChatMessage>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val content = o.optString("content", "")
                if (content.isBlank()) continue
                list.add(
                    AiChatMessage(
                        id = o.optLong("id", System.currentTimeMillis() + i),
                        isUser = o.optBoolean("isUser", false),
                        content = content,
                        actionNote = o.optString("actionNote", "").takeIf { it.isNotBlank() },
                        timeText = o.optString("timeText", "")
                    )
                )
            }
            if (list.isEmpty()) defaultWelcome() else list
        }.getOrDefault(defaultWelcome())
    }

    fun save(context: Context, list: List<AiChatMessage>) {
        val trimmed = if (list.size > MAX_MESSAGES) list.takeLast(MAX_MESSAGES) else list
        val arr = JSONArray()
        trimmed.forEach { msg ->
            arr.put(JSONObject().apply {
                put("id", msg.id)
                put("isUser", msg.isUser)
                put("content", msg.content)
                put("actionNote", msg.actionNote ?: "")
                put("timeText", msg.timeText)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HISTORY)
            .apply()
    }
}

data class AiTurnUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val cachedTokens: Int = 0
)

data class AiUsageStats(
    val todayDate: String = "",
    val todayTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L,
    val cachedTokens: Long = 0L,
    val requestCount: Int = 0,
    val lastTurnTokens: Int = 0,
    val quotaTotalTokens: Long = 500_000L,
    val officialBalanceText: String = ""
) {
    val remainingTokens: Long
        get() = (quotaTotalTokens - totalTokens).coerceAtLeast(0L)

    val usedPercent: Float
        get() = if (quotaTotalTokens > 0L) (totalTokens.toFloat() / quotaTotalTokens.toFloat()).coerceIn(0f, 1f) else 0f

    fun estimateCostYuan(provider: AiProvider): Double {
        val uncachedIn = (promptTokens - cachedTokens).coerceAtLeast(0L)
        return when (provider) {
            AiProvider.DOUBAO -> (uncachedIn * 3.0 + cachedTokens * 0.15 + completionTokens * 15.0) / 1_000_000.0
            AiProvider.DEEPSEEK -> (uncachedIn * 2.0 + cachedTokens * 0.5 + completionTokens * 8.0) / 1_000_000.0
            AiProvider.QWEN -> (uncachedIn * 0.8 + cachedTokens * 0.16 + completionTokens * 2.0) / 1_000_000.0
            AiProvider.CUSTOM -> (totalTokens * 2.0) / 1_000_000.0
        }
    }
}

object AiUsageStore {
    private const val PREFS = "xyl_ai_usage_prefs"

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun load(context: Context, providerId: String): AiUsageStats {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedDate = sp.getString("date_$providerId", "") ?: ""
        val today = todayKey()
        val todayTok = if (savedDate == today) sp.getLong("today_$providerId", 0L) else 0L
        return AiUsageStats(
            todayDate = today,
            todayTokens = todayTok,
            totalTokens = sp.getLong("total_$providerId", 0L),
            promptTokens = sp.getLong("prompt_$providerId", 0L),
            completionTokens = sp.getLong("comp_$providerId", 0L),
            cachedTokens = sp.getLong("cached_$providerId", 0L),
            requestCount = sp.getInt("reqs_$providerId", 0),
            lastTurnTokens = sp.getInt("last_$providerId", 0),
            quotaTotalTokens = sp.getLong("quota_$providerId", 500_000L).coerceAtLeast(10_000L),
            officialBalanceText = sp.getString("bal_$providerId", "") ?: ""
        )
    }

    fun recordTurn(context: Context, providerId: String, usage: AiTurnUsage): AiUsageStats {
        val cur = load(context, providerId)
        val today = todayKey()
        val next = cur.copy(
            todayDate = today,
            todayTokens = cur.todayTokens + usage.totalTokens.toLong(),
            totalTokens = cur.totalTokens + usage.totalTokens.toLong(),
            promptTokens = cur.promptTokens + usage.promptTokens.toLong(),
            completionTokens = cur.completionTokens + usage.completionTokens.toLong(),
            cachedTokens = cur.cachedTokens + usage.cachedTokens.toLong(),
            requestCount = cur.requestCount + 1,
            lastTurnTokens = usage.totalTokens
        )
        save(context, providerId, next)
        return next
    }

    fun setQuota(context: Context, providerId: String, quotaTokens: Long): AiUsageStats {
        val next = load(context, providerId).copy(quotaTotalTokens = quotaTokens.coerceAtLeast(10_000L))
        save(context, providerId, next)
        return next
    }

    fun setOfficialBalance(context: Context, providerId: String, text: String): AiUsageStats {
        val next = load(context, providerId).copy(officialBalanceText = text)
        save(context, providerId, next)
        return next
    }

    fun reset(context: Context, providerId: String): AiUsageStats {
        val cur = load(context, providerId)
        val next = AiUsageStats(
            todayDate = todayKey(),
            quotaTotalTokens = cur.quotaTotalTokens,
            officialBalanceText = cur.officialBalanceText
        )
        save(context, providerId, next)
        return next
    }

    private fun save(context: Context, providerId: String, s: AiUsageStats) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("date_$providerId", s.todayDate)
            .putLong("today_$providerId", s.todayTokens)
            .putLong("total_$providerId", s.totalTokens)
            .putLong("prompt_$providerId", s.promptTokens)
            .putLong("comp_$providerId", s.completionTokens)
            .putLong("cached_$providerId", s.cachedTokens)
            .putInt("reqs_$providerId", s.requestCount)
            .putInt("last_$providerId", s.lastTurnTokens)
            .putLong("quota_$providerId", s.quotaTotalTokens)
            .putString("bal_$providerId", s.officialBalanceText)
            .apply()
    }
}

data class AiReply(
    val displayText: String,
    val commands: List<String>,
    val usage: AiTurnUsage = AiTurnUsage()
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
            continuousMode = sp.getBoolean("continuous_mode", true),
            aecEnabled = sp.getBoolean("aec_enabled", true),
            bargeInEnabled = sp.getBoolean("barge_in_enabled", true),
            fastNoThinking = sp.getBoolean("fast_no_thinking", true),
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
            .putBoolean("continuous_mode", config.continuousMode)
            .putBoolean("aec_enabled", config.aecEnabled)
            .putBoolean("barge_in_enabled", config.bargeInEnabled)
            .putBoolean("fast_no_thinking", config.fastNoThinking)
            .putString("custom_prompt", config.customPrompt.trim())
            .apply()
    }

    fun loadCustomModels(context: Context, providerId: String): List<AiModelPreset> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("custom_models_$providerId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<AiModelPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val mid = obj.optString("id").trim()
                if (mid.isNotBlank()) {
                    val lbl = obj.optString("label").trim().ifBlank { mid }
                    list.add(AiModelPreset(modelId = mid, label = lbl, isCustom = true))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun addCustomModel(context: Context, providerId: String, modelId: String, label: String): List<AiModelPreset> {
        val cleanId = modelId.trim()
        if (cleanId.isBlank()) return loadCustomModels(context, providerId)
        val cleanLabel = label.trim().ifBlank { cleanId }
        val current = loadCustomModels(context, providerId).filterNot { it.modelId == cleanId }
        val next = current + AiModelPreset(cleanId, cleanLabel, isCustom = true)
        saveCustomModels(context, providerId, next)
        return next
    }

    fun removeCustomModel(context: Context, providerId: String, modelId: String): List<AiModelPreset> {
        val next = loadCustomModels(context, providerId).filterNot { it.modelId == modelId }
        saveCustomModels(context, providerId, next)
        return next
    }

    private fun saveCustomModels(context: Context, providerId: String, list: List<AiModelPreset>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.modelId)
                put("label", item.label)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("custom_models_$providerId", arr.toString())
            .apply()
    }
}

object AiAssistantClient {
    private val CMD_REGEX = Regex("\\[\\[CMD:([^\\]]+)\\]\\]")
    private val SEED_TOOL_REGEX = Regex("<seed:tool_call>[\\s\\S]*?</seed:tool_call>", RegexOption.IGNORE_CASE)
    private val SEED_FUNC_NAME_REGEX = Regex("name=\"(?:CMD:)?([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val STRAY_XML_REGEX = Regex("</?(?:seed:tool_call|function|parameter)[^>]*>", RegexOption.IGNORE_CASE)

    suspend fun sendChat(
        config: AiConfig,
        history: List<AiChatMessage>,
        userText: String,
        snapshot: VehicleSnapshot,
        knowledgeText: String = ""
    ): Result<AiReply> = withContext(Dispatchers.IO) {
        val localMusicReply = com.xingyuel.cockpit.music.AiMusicCommandRouter.tryHandleLocal(userText)
        if (localMusicReply != null) {
            return@withContext Result.success(
                AiReply(
                    displayText = localMusicReply,
                    commands = emptyList()
                )
            )
        }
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
                put("content", buildSystemPrompt(config, snapshot, knowledgeText))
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
                if (config.fastNoThinking && config.provider == AiProvider.DOUBAO && modelName.contains("seed", ignoreCase = true)) {
                    put("thinking", JSONObject().apply { put("type", "disabled") })
                }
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
                val list = mutableListOf<String>()
                CMD_REGEX.findAll(rawContent).forEach { list.add(it.groupValues[1].trim()) }
                // V15.54 兼容豆包 Seed-2.2 原生 XML <seed:tool_call><function name="CMD:...">
                SEED_TOOL_REGEX.findAll(rawContent).forEach { m ->
                    val inner = m.value
                    SEED_FUNC_NAME_REGEX.findAll(inner).forEach { fm ->
                        val fnCmd = fm.groupValues[1].substringBefore("</").trim()
                        if (fnCmd.isNotBlank() && !list.contains(fnCmd)) list.add(fnCmd)
                    }
                }
                list
            } else {
                emptyList()
            }
            val usageObj = root.optJSONObject("usage")
            val promptTok = usageObj?.optInt("prompt_tokens", 0) ?: 0
            val compTok = usageObj?.optInt("completion_tokens", 0) ?: 0
            val totalTok = usageObj?.optInt("total_tokens", promptTok + compTok) ?: (promptTok + compTok)
            val cachedTok = usageObj?.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0) ?: 0
            val cleanText = rawContent
                .let { CMD_REGEX.replace(it, "") }
                .let { SEED_TOOL_REGEX.replace(it, "") }
                .let { STRAY_XML_REGEX.replace(it, "") }
                .trim()
                .ifBlank { "好的，已为你执行。" }
            AiReply(
                displayText = cleanText,
                commands = cmds,
                usage = AiTurnUsage(
                    promptTokens = promptTok,
                    completionTokens = compTok,
                    totalTokens = totalTok,
                    cachedTokens = cachedTok
                )
            )
        }
    }

    suspend fun fetchDeepSeekBalance(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先填入 DeepSeek API Key"))
        }
        runCatching {
            val conn = (URL("https://api.deepseek.com/user/balance").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Authorization", "Bearer $key")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            conn.disconnect()
            if (code !in 200..299) {
                throw IllegalStateException("查询失败 HTTP $code")
            }
            val root = JSONObject(text)
            val infos = root.optJSONArray("balance_infos")
            val first = infos?.optJSONObject(0)
            val cur = first?.optString("currency", "CNY") ?: "CNY"
            val total = first?.optString("total_balance", "--") ?: "--"
            val avail = root.optBoolean("is_available", true)
            val sym = if (cur == "CNY") "¥" else "$cur "
            if (avail) "可用余额：$sym$total" else "余额已耗尽 ($sym$total)"
        }
    }

    private fun buildSystemPrompt(config: AiConfig, s: VehicleSnapshot, knowledgeText: String = ""): String {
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
                - 本机 ADB Shell（支持自动回传输出并多步排查；查端口/屏幕/包名/焦点窗口时直接输出，不要带 adb shell 前缀）：[[CMD:ADB_SHELL:命令内容]]
                - 实车接口与诊断（会自动回传真实数据给你总结）：
                  * 扫描实车传感器 ID：[[CMD:SCAN_SENSORS]]
                  * 读取空调全分区实时状态与副驾屏开关状态：[[CMD:TEST_HVAC]]
                  * 检测 DIM 仪表投射通道、屏幕列表与原厂包名(com.geely.screensaver/com.geely.map)：[[CMD:TEST_DIM]]
                  * 保存新验证的接口/包名/端口结论到经验本（格式 名称|OK或FAIL或INFO|结论）：[[CMD:SAVE_NOTE:名称|OK|具体结论]]
                  * 读取全部已保存经验本：[[CMD:READ_NOTES]]
                - 控制本软件自身（可直接执行，不要用 ADB 去查）：
                  * 切换日间/夜间/自动主题：[[CMD:APP_THEME:LIGHT]] / [[CMD:APP_THEME:NIGHT]] / [[CMD:APP_THEME:AUTO]]
                  * 切换界面页面：[[CMD:OPEN_TAB:HOME|LIVE|CLUSTER|WALLPAPER|CHARTS|CONTROL|SOUND|AI|PROFILE|ADB]]
                  * 切换 DIM 仪表挡位(1~4)：[[CMD:DIM_MODE:2]]
                  * 立即开启自定义屏保：[[CMD:SCREENSAVER]]
                  * 一键清理车机内存：[[CMD:CLEAN_MEMORY]]
                  * 检查软件更新：[[CMD:CHECK_UPDATE]]
                - 严格只使用 [[CMD:...]] 纯文本格式，禁止输出 <seed:tool_call> 或 XML 标签！
                仅在用户确实发出控制请求时输出标签，闲聊或查车况不要输出标签。
                """.trimIndent()
            )
        }
        if (knowledgeText.isNotBlank()) {
            sb.appendLine()
            sb.appendLine(knowledgeText)
        }
        return sb.toString()
    }
}
