package com.xingyuel.cockpit.sound

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 5 路专业车载音频通道（TTS 与自定义音频共用此通道，默认导航，不打断听歌）
 */
enum class SoundAudioChannel(
    val id: String,
    val label: String,
    val usage: Int,
    val streamType: Int
) {
    ASSISTANT("assistant", "语音助手", AudioAttributes.USAGE_ASSISTANT, AudioManager.STREAM_NOTIFICATION),
    ASSISTANCE("assistance", "辅助", AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, AudioManager.STREAM_NOTIFICATION),
    NAVIGATION("navigation", "导航", AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioManager.STREAM_NOTIFICATION),
    MEDIA("media", "媒体", AudioAttributes.USAGE_MEDIA, AudioManager.STREAM_MUSIC),
    SYSTEM("system", "系统默认", AudioAttributes.USAGE_NOTIFICATION, AudioManager.STREAM_SYSTEM);

    companion object {
        fun fromId(id: String?): SoundAudioChannel =
            values().firstOrNull { it.id == id } ?: NAVIGATION
    }
}

/**
 * 单条事件的音源模式：内置高清语音 / 车机文字播报(TTS) / 自定义上传音频
 */
enum class SoundSourceMode(val id: String, val label: String) {
    BUILTIN("builtin", "内置"),
    TTS("tts", "文字"),
    CUSTOM_FILE("file", "音频");

    companion object {
        fun fromId(id: String?): SoundSourceMode =
            values().firstOrNull { it.id == id } ?: BUILTIN
    }
}

enum class SoundEvent(
    val id: String,
    val label: String,
    val fileBase: String,
    val category: String,
    val badge: String,
    val defaultTone: Int,
    val defaultText: String,
    val defaultEnabled: Boolean = true
) {
    // 换挡启动 (6)
    GEAR_D("gear_d", "D挡音效", "D", "换挡启动", "D", ToneGenerator.TONE_PROP_ACK, "已挂入D挡"),
    GEAR_N("gear_n", "N挡音效", "N", "换挡启动", "N", ToneGenerator.TONE_PROP_BEEP, "已挂入N挡"),
    GEAR_R("gear_r", "R挡音效", "R", "换挡启动", "R", ToneGenerator.TONE_PROP_BEEP2, "倒车请注意安全"),
    GEAR_P("gear_p", "P挡音效", "P", "换挡启动", "P", ToneGenerator.TONE_PROP_PROMPT, "已挂入P挡"),
    GEAR_M("gear_m", "M挡音效", "M", "换挡启动", "M", ToneGenerator.TONE_PROP_ACK, "已切换手动模式"),
    STARTUP("startup", "启动音效", "start", "换挡启动", "启", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "欢迎回来，祝您一路平安"),

    // 车门开启 (7)
    DOOR_OPEN("door_open", "主驾开门", "door_open", "车门开启", "主", ToneGenerator.TONE_PROP_BEEP, "主驾车门已打开"),
    DOOR_FR_OPEN_OCC("door_fr_open_occ", "副驾开门（有人）", "door_fr_open_occ", "车门开启", "副", ToneGenerator.TONE_PROP_BEEP, "副驾车门已打开"),
    DOOR_FR_OPEN_EMPTY("door_fr_open_empty", "副驾开门（无人）", "door_fr_open_empty", "车门开启", "空", ToneGenerator.TONE_PROP_BEEP, "副驾车门已打开"),
    DOOR_RL_OPEN("door_rl_open", "左后开门", "door_rl_open", "车门开启", "左", ToneGenerator.TONE_PROP_BEEP, "左后车门已打开"),
    DOOR_RR_OPEN("door_rr_open", "右后开门", "door_rr_open", "车门开启", "右", ToneGenerator.TONE_PROP_BEEP, "右后车门已打开"),
    TRUNK_OPEN("trunk_open", "后备箱打开", "trunk_open", "车门开启", "尾", ToneGenerator.TONE_PROP_BEEP, "后备箱已打开"),
    HOOD_OPEN("hood_open", "引擎盖打开", "hood_open", "车门开启", "前", ToneGenerator.TONE_PROP_BEEP, "前机舱盖已打开"),

    // 车门关闭 (7)
    DOOR_CLOSE("door_close", "主驾关门", "door_close", "车门关闭", "主", ToneGenerator.TONE_PROP_ACK, "主驾车门已关闭"),
    DOOR_FR_CLOSE_OCC("door_fr_close_occ", "副驾关门（有人）", "door_fr_close_occ", "车门关闭", "副", ToneGenerator.TONE_PROP_ACK, "副驾车门已关闭"),
    DOOR_FR_CLOSE_EMPTY("door_fr_close_empty", "副驾关门（无人）", "door_fr_close_empty", "车门关闭", "空", ToneGenerator.TONE_PROP_ACK, "副驾车门已关闭"),
    DOOR_RL_CLOSE("door_rl_close", "左后关门", "door_rl_close", "车门关闭", "左", ToneGenerator.TONE_PROP_ACK, "左后车门已关闭"),
    DOOR_RR_CLOSE("door_rr_close", "右后关门", "door_rr_close", "车门关闭", "右", ToneGenerator.TONE_PROP_ACK, "右后车门已关闭"),
    TRUNK_CLOSE("trunk_close", "后备箱关闭", "trunk_close", "车门关闭", "尾", ToneGenerator.TONE_PROP_ACK, "后备箱已关闭"),
    HOOD_CLOSE("hood_close", "引擎盖关闭", "hood_close", "车门关闭", "前", ToneGenerator.TONE_PROP_ACK, "前机舱盖已关闭"),

    // 未关提醒 (6)
    DOOR_ALERT("door_alert", "主驾门未关", "door_alert", "未关提醒", "主", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，主驾车门未关"),
    ALERT_FR("alert_fr", "副驾门未关", "alert_fr", "未关提醒", "副", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，副驾车门未关"),
    ALERT_RL("alert_rl", "左后门未关", "alert_rl", "未关提醒", "左", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，左后车门未关"),
    ALERT_RR("alert_rr", "右后门未关", "alert_rr", "未关提醒", "右", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，右后车门未关"),
    ALERT_TRUNK("alert_trunk", "后备箱未关", "alert_trunk", "未关提醒", "尾", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，后备箱未关闭"),
    ALERT_HOOD("alert_hood", "引擎盖未关", "alert_hood", "未关提醒", "前", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，引擎盖未关闭"),

    // 转向灯与双闪 (4)
    TURN_LEFT_ON("turn_left_on", "左转向灯开启", "turn_left_on", "转向灯与双闪", "左", ToneGenerator.TONE_PROP_BEEP, "左转向灯已开启", false),
    TURN_RIGHT_ON("turn_right_on", "右转向灯开启", "turn_right_on", "转向灯与双闪", "右", ToneGenerator.TONE_PROP_BEEP, "右转向灯已开启", false),
    HAZARD_ON("hazard_on", "双闪开启", "hazard_on", "转向灯与双闪", "闪", ToneGenerator.TONE_PROP_BEEP2, "双闪已开启，请注意安全", true),
    HAZARD_OFF("hazard_off", "双闪关闭", "hazard_off", "转向灯与双闪", "关", ToneGenerator.TONE_PROP_ACK, "双闪已关闭", false),

    // 红绿灯播报 (3) — 与高德/吉利原车导航红绿灯联动，支持独立开关、试听与自定义文案/MP3
    TRAFFIC_RED("traffic_red", "红灯提醒", "traffic_red", "红绿灯播报", "红", ToneGenerator.TONE_PROP_BEEP2, "前方红灯，请注意停车", false),
    TRAFFIC_GREEN("traffic_green", "绿灯通行", "traffic_green", "红绿灯播报", "绿", ToneGenerator.TONE_PROP_ACK, "前方绿灯，可以通行", false),
    TRAFFIC_YELLOW("traffic_yellow", "黄灯警示", "traffic_yellow", "红绿灯播报", "黄", ToneGenerator.TONE_PROP_BEEP, "前方黄灯，注意减速", false),

    // 胎压安全 (2)
    TPMS_LOW("tpms_low", "胎压偏低预警", "tpms_low", "胎压安全", "低", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，轮胎胎压偏低", true),
    TPMS_HIGH("tpms_high", "胎压偏高预警", "tpms_high", "胎压安全", "高", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，轮胎胎压偏高", true),

    // 到期提醒 (2) — 联动爱车档案年检/保险倒计时，支持自定义 3 个提前天数 + 当天必报 + 每日上限防刷屏
    INSURANCE_DUE("insurance_due", "保险到期提醒", "insurance_due", "到期提醒", "保", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "温馨提示，您的爱车保险即将到期，请及时续保", true),
    INSPECTION_DUE("inspection_due", "年检到期提醒", "inspection_due", "到期提醒", "检", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "温馨提示，您的爱车年检即将到期，请及时办理", true);

    companion object {
        val CATEGORIES = listOf("换挡启动", "车门开启", "车门关闭", "未关提醒", "转向灯与双闪", "红绿灯播报", "胎压安全", "到期提醒")
    }
}

/**
 * V15.7.0 双引擎车载语音播报与自定义提示音系统：
 * - 双引擎融合：同时支持「内置高清语音包」+「车机自带系统 TTS 文字播报」+「自定义 MP3/WAV 上传」
 * - 5 路专业音频通道：语音助手 / 辅助 / 导航（默认）/ 媒体 / 系统默认，支持一键试听当前通道音量
 * - 新增转向灯、双闪、实车四轮胎压异常自动预警
 */
class CustomSoundManager(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("xyl_sound_prefs", Context.MODE_PRIVATE)
    private var mediaPlayer: MediaPlayer? = null
    private var toneGenNav: ToneGenerator? = null
    private var toneGenMusic: ToneGenerator? = null

    private var tts: TextToSpeech? = null
    private val ttsCallbacks = ConcurrentHashMap<String, () -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    /** V15.31.0 自动区分手机端 vs 星越L车机端：手机端优先调用系统内置 TTS + 媒体通道 */
    val isCarHeadUnit: Boolean = run {
        val pmAuto = runCatching {
            appCtx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUTOMOTIVE)
        }.getOrDefault(false)
        val hw = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} ${android.os.Build.BOARD} ${android.os.Build.DEVICE}".lowercase(Locale.US)
        val isGeelyHw = hw.contains("geely") || hw.contains("ecarx") || hw.contains("kx11") || hw.contains("sa8155")
        val hasEcarxClass = runCatching { Class.forName("com.ecarx.xui.adaptapi.car.Car"); true }.getOrDefault(false)
        pmAuto || isGeelyHw || hasEcarxClass
    }

    private val _ttsStatusLabel = MutableStateFlow(if (isCarHeadUnit) "车机语音检测中..." else "系统 TTS 检测中...")
    val ttsStatusLabel: StateFlow<String> = _ttsStatusLabel.asStateFlow()

    @Volatile
    private var ttsInitGen = 0

    init {
        initCarTts()
    }

    /** 扫描系统已安装的所有 TTS 引擎（包名 -> 简称），优先排列常见中文引擎 */
    fun discoverInstalledTtsEngines(): List<Pair<String, String>> {
        val pm = appCtx.packageManager
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val services = runCatching { pm.queryIntentServices(intent, 0) }.getOrDefault(emptyList())
        val seen = LinkedHashSet<String>()
        val raw = mutableListOf<Pair<String, String>>()
        for (ri in services) {
            val pkg = ri.serviceInfo?.packageName ?: continue
            if (!seen.add(pkg)) continue
            val label = runCatching {
                ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            }.getOrDefault("")
            val shortName = simplifyTtsEngineName(pkg, label)
            raw.add(pkg to shortName)
        }
        val priorityKeys = listOf("iflytek", "baidu", "xiaomi", "miui", "huawei", "multitts", "google", "svox", "pico")
        return raw.sortedBy { (pkg, _) ->
            val low = pkg.lowercase(Locale.US)
            val idx = priorityKeys.indexOfFirst { low.contains(it) }
            if (idx >= 0) idx else 99
        }
    }

    private fun simplifyTtsEngineName(pkg: String, rawLabel: String): String {
        val low = pkg.lowercase(Locale.US)
        return when {
            low.contains("iflytek") -> "讯飞语音"
            low.contains("baidu") -> "百度语音"
            low.contains("xiaomi") || low.contains("miui") -> "小爱/小米TTS"
            low.contains("multitts") -> "MultiTTS"
            low.contains("google") -> "Google TTS"
            low.contains("svox") || low.contains("pico") -> "Pico TTS"
            rawLabel.isNotBlank() -> rawLabel.take(10)
            else -> pkg.substringAfterLast('.').take(10)
        }
    }

    private fun initCarTts() {
        val gen = ++ttsInitGen
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        val engines = discoverInstalledTtsEngines()
        val labelMap = engines.toMap()
        if (engines.isEmpty()) {
            // 仍尝试一次系统默认绑定（部分定制车机不公开标准 INTENT_ACTION_TTS_SERVICE）
            tryBindTtsCandidates(listOf(null), 0, gen, labelMap, discoveredCount = 0)
        } else {
            val candidates = listOf<String?>(null) + engines.map { it.first }
            tryBindTtsCandidates(candidates, 0, gen, labelMap, discoveredCount = engines.size)
        }
    }

    private fun tryBindTtsCandidates(
        candidates: List<String?>,
        index: Int,
        gen: Int,
        labelMap: Map<String, String>,
        discoveredCount: Int
    ) {
        if (gen != ttsInitGen) return
        val pkg = candidates.getOrNull(index)
        var instance: TextToSpeech? = null
        val listener = TextToSpeech.OnInitListener { status ->
            if (gen != ttsInitGen) {
                runCatching { instance?.shutdown() }
                return@OnInitListener
            }
            if (status == TextToSpeech.SUCCESS && instance != null) {
                tts = instance
                val langRes = runCatching {
                    val r1 = instance?.setLanguage(Locale.CHINA) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    if (r1 == TextToSpeech.LANG_MISSING_DATA || r1 == TextToSpeech.LANG_NOT_SUPPORTED) {
                        instance?.setLanguage(Locale.SIMPLIFIED_CHINESE) ?: r1
                    } else r1
                }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                val ok = langRes != TextToSpeech.LANG_MISSING_DATA && langRes != TextToSpeech.LANG_NOT_SUPPORTED
                instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null) {
                            ttsCallbacks.remove(utteranceId)?.let { cb -> mainHandler.post(cb) }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId != null) {
                            ttsCallbacks.remove(utteranceId)?.let { cb -> mainHandler.post(cb) }
                        }
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId != null) {
                            ttsCallbacks.remove(utteranceId)?.let { cb -> mainHandler.post(cb) }
                        }
                    }
                })
                val resolvedPkg = pkg ?: runCatching { instance?.defaultEngine }.getOrNull()
                val engineName = resolvedPkg?.let { labelMap[it] ?: simplifyTtsEngineName(it, "") }.orEmpty()
                _ttsReady.value = true
                _ttsStatusLabel.value = when {
                    engineName.isNotBlank() && ok -> "TTS 已就绪 · $engineName"
                    engineName.isNotBlank() -> "TTS 已就绪 · $engineName(默认)"
                    isCarHeadUnit -> if (ok) "车机中文语音已就绪" else "车机语音已就绪"
                    else -> if (ok) "系统中文 TTS 已就绪" else "系统 TTS 已就绪"
                }
            } else {
                runCatching { instance?.shutdown() }
                if (index + 1 < candidates.size) {
                    tryBindTtsCandidates(candidates, index + 1, gen, labelMap, discoveredCount)
                } else {
                    _ttsReady.value = false
                    _ttsStatusLabel.value = when {
                        discoveredCount == 0 -> "未安装系统 TTS 引擎 · 点此设置"
                        else -> "发现 $discoveredCount 个引擎未启用 · 点此重试"
                    }
                }
            }
        }
        runCatching {
            instance = if (pkg == null) TextToSpeech(appCtx, listener) else TextToSpeech(appCtx, listener, pkg)
        }.onFailure {
            if (index + 1 < candidates.size) {
                tryBindTtsCandidates(candidates, index + 1, gen, labelMap, discoveredCount)
            } else {
                _ttsReady.value = false
                _ttsStatusLabel.value = if (discoveredCount == 0) "未安装系统 TTS 引擎 · 点此设置" else "TTS 初始化失败 · 点此重试"
            }
        }
    }

    /** 手动触发重新扫描 TTS 引擎；若系统 0 引擎且允许跳转，则直接打开系统 TTS 设置页 */
    fun recheckTts(openSettingsIfEmpty: Boolean = true): String {
        val engines = discoverInstalledTtsEngines()
        _ttsStatusLabel.value = "正在扫描系统 TTS 引擎..."
        initCarTts()
        if (engines.isEmpty() && openSettingsIfEmpty) {
            val opened = openSystemTtsSettings()
            return if (opened) {
                "系统未安装 TTS 引擎，已打开系统设置（虚拟机可安装讯飞/MultiTTS）"
            } else {
                "当前系统未安装 TTS 引擎（精简版 ROM 可安装讯飞/MultiTTS 后点此重试）"
            }
        }
        return if (engines.isNotEmpty()) {
            "已扫描到 ${engines.size} 个 TTS 引擎（${engines.joinToString("/") { it.second }}），正在绑定..."
        } else {
            "正在重新检测系统 TTS 引擎..."
        }
    }

    fun openSystemTtsSettings(): Boolean {
        val intents = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (it in intents) {
            val ok = runCatching {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appCtx.startActivity(it)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun hasBuiltinRaw(@Suppress("UNUSED_PARAMETER") event: SoundEvent): Boolean = false

    private val fileCache = ConcurrentHashMap<SoundEvent, String>()
    @Volatile
    private var cacheInitialized = false

    var masterEnabled: Boolean
        get() = prefs.getBoolean("master_enabled", true)
        set(v) = prefs.edit().putBoolean("master_enabled", v).apply()

    var audioChannel: SoundAudioChannel
        get() {
            val saved = prefs.getString("audio_channel", null)
            if (saved != null) return SoundAudioChannel.fromId(saved)
            if (!isCarHeadUnit) return SoundAudioChannel.MEDIA
            return if (prefs.getBoolean("use_nav_channel", true)) SoundAudioChannel.NAVIGATION else SoundAudioChannel.MEDIA
        }
        set(v) {
            prefs.edit()
                .putString("audio_channel", v.id)
                .putBoolean("use_nav_channel", v == SoundAudioChannel.NAVIGATION)
                .apply()
        }

    var useNavChannel: Boolean
        get() = audioChannel == SoundAudioChannel.NAVIGATION
        set(v) {
            audioChannel = if (v) SoundAudioChannel.NAVIGATION else SoundAudioChannel.MEDIA
        }

    var doorAlertSeconds: Int
        get() = prefs.getInt("door_alert_seconds", 8).coerceIn(3, 60)
        set(v) = prefs.edit().putInt("door_alert_seconds", v.coerceIn(3, 60)).apply()

    // ── 年检 & 保险到期提醒规则（每项独立 3 个提前天数节点 + 到期当天必报 + 每日最多播报次数） ──
    fun getDueLeadDays(event: SoundEvent? = null): List<Int> {
        val g0 = prefs.getInt("due_lead_day_0", 15).coerceIn(1, 90)
        val g1 = prefs.getInt("due_lead_day_1", 10).coerceIn(1, 90)
        val g2 = prefs.getInt("due_lead_day_2", 5).coerceIn(1, 90)
        if (event == null) return listOf(g0, g1, g2)
        return listOf(
            prefs.getInt("due_lead_${event.id}_0", g0).coerceIn(1, 90),
            prefs.getInt("due_lead_${event.id}_1", g1).coerceIn(1, 90),
            prefs.getInt("due_lead_${event.id}_2", g2).coerceIn(1, 90)
        )
    }

    fun setDueLeadDay(slot: Int, days: Int) {
        if (slot !in 0..2) return
        prefs.edit().putInt("due_lead_day_$slot", days.coerceIn(1, 90)).apply()
    }

    fun setDueLeadDay(event: SoundEvent, slot: Int, days: Int) {
        if (slot !in 0..2) return
        prefs.edit().putInt("due_lead_${event.id}_$slot", days.coerceIn(1, 90)).apply()
    }

    var dueMaxPerDay: Int
        get() = prefs.getInt("due_max_per_day", 3).coerceIn(1, 5)
        set(v) = prefs.edit().putInt("due_max_per_day", v.coerceIn(1, 5)).apply()

    fun getDueMaxPerDay(event: SoundEvent): Int =
        prefs.getInt("due_max_${event.id}", dueMaxPerDay).coerceIn(1, 5)

    fun setDueMaxPerDay(event: SoundEvent, cap: Int) {
        prefs.edit().putInt("due_max_${event.id}", cap.coerceIn(1, 5)).apply()
    }

    private fun todayDateKey(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(java.util.Date())
    }

    fun getDuePlayedCountToday(event: SoundEvent): Int {
        val today = todayDateKey()
        val savedDate = prefs.getString("due_date_${event.id}", "")
        return if (savedDate == today) prefs.getInt("due_cnt_${event.id}", 0) else 0
    }

    private fun recordDuePlayedToday(event: SoundEvent) {
        val today = todayDateKey()
        val cur = getDuePlayedCountToday(event)
        prefs.edit()
            .putString("due_date_${event.id}", today)
            .putInt("due_cnt_${event.id}", cur + 1)
            .apply()
    }

    fun playWithDynamicText(event: SoundEvent, dynamicText: String, forcePreview: Boolean = false) {
        if (!forcePreview && (!masterEnabled || !isEventEnabled(event))) return
        val mode = getSourceMode(event)
        val customFile = findCustomFile(event)
        if (mode == SoundSourceMode.CUSTOM_FILE && customFile != null && customFile.exists()) {
            playFile(customFile)
            return
        }
        if (speakText(dynamicText)) return
        playBuiltInTone(event.defaultTone)
    }

    /**
     * 检查年检 & 保险倒计时并按规则播报：
     * - 命中 3 个提前天数节点之一，或到期当天 (0天) / 刚过期 (-3..-1天) 时触发
     * - 每项每天最多播报 dueMaxPerDay 次（默认 3 次），避免一天多次启动车机反复刷屏
     * 返回实际播报的提示语列表（供顶部胶囊同步显示）
     */
    fun checkAndAnnounceDueReminders(
        insuranceDaysLeft: Int?,
        inspectionDaysLeft: Int?,
        forceTest: Boolean = false
    ): List<String> {
        if (!masterEnabled && !forceTest) return emptyList()
        val spoken = mutableListOf<String>()

        fun handleOne(event: SoundEvent, label: String, actionVerb: String, daysLeft: Int?) {
            if (!forceTest && !isEventEnabled(event)) return
            if (daysLeft == null) return
            val leadSet = getDueLeadDays(event).toSet()
            val maxCnt = getDueMaxPerDay(event)
            val shouldTrigger = forceTest || (daysLeft == 0) || (daysLeft in -3..-1) || (daysLeft in leadSet)
            if (!shouldTrigger) return
            if (!forceTest && getDuePlayedCountToday(event) >= maxCnt) return

            val baseText = getCustomText(event)
            val msg = when {
                daysLeft < 0 -> "温馨提示，您的爱车${label}已超期 ${kotlin.math.abs(daysLeft)} 天，请尽快${actionVerb}"
                daysLeft == 0 -> "温馨提示，您的爱车${label}今天到期，请及时${actionVerb}"
                baseText != event.defaultText -> "${baseText}，还剩 ${daysLeft} 天"
                else -> "温馨提示，您的爱车${label}还有 ${daysLeft} 天到期，请及时${actionVerb}"
            }
            if (!forceTest) recordDuePlayedToday(event)
            spoken += msg
            playWithDynamicText(event, msg, forcePreview = forceTest)
        }

        handleOne(SoundEvent.INSURANCE_DUE, "保险", "续保", insuranceDaysLeft)
        handleOne(SoundEvent.INSPECTION_DUE, "年检", "办理", inspectionDaysLeft)
        return spoken
    }

    fun isEventEnabled(event: SoundEvent): Boolean =
        prefs.getBoolean("ev_${event.id}", event.defaultEnabled)

    fun setEventEnabled(event: SoundEvent, enabled: Boolean) {
        prefs.edit().putBoolean("ev_${event.id}", enabled).apply()
    }

    fun getCustomText(event: SoundEvent): String =
        prefs.getString("txt_${event.id}", null)?.takeIf { it.isNotBlank() } ?: event.defaultText

    fun setCustomText(event: SoundEvent, text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || clean == event.defaultText) {
            prefs.edit().remove("txt_${event.id}").apply()
        } else {
            prefs.edit().putString("txt_${event.id}", clean).apply()
        }
    }

    fun getSourceMode(event: SoundEvent): SoundSourceMode {
        val saved = prefs.getString("mode_${event.id}", null)
        if (saved != null) return SoundSourceMode.fromId(saved)
        return if (hasBuiltinRaw(event)) SoundSourceMode.BUILTIN else SoundSourceMode.TTS
    }

    fun setSourceMode(event: SoundEvent, mode: SoundSourceMode) {
        prefs.edit().putString("mode_${event.id}", mode.id).apply()
    }

    fun soundDirDisplay(): String = "/内部存储/XingyueL/Sound/"

    fun getPrimarySoundDir(): File {
        return com.xingyuel.cockpit.storage.BinzStorage.soundDir(appCtx)
    }

    fun refreshFileCache() {
        val dirs = listOfNotNull(
            com.xingyuel.cockpit.storage.BinzStorage.soundDir(appCtx),
            File("/sdcard/XingyueL/Sound"),
            runCatching { appCtx.getExternalFilesDir("Sound") }.getOrNull(),
            File(appCtx.filesDir, "Sound")
        )
        for (ev in SoundEvent.values()) {
            var foundPath = ""
            for (dir in dirs) {
                if (!dir.exists()) continue
                for (ext in listOf("mp3", "wav", "ogg")) {
                    val f = File(dir, "${ev.fileBase}.$ext")
                    if (f.exists() && f.length() > 100) {
                        foundPath = f.absolutePath
                        break
                    }
                }
                if (foundPath.isNotEmpty()) break
            }
            fileCache[ev] = foundPath
        }
        cacheInitialized = true
    }

    fun findCustomFile(event: SoundEvent): File? {
        if (!cacheInitialized) return null
        val path = fileCache[event].orEmpty()
        return if (path.isNotEmpty()) File(path) else null
    }

    fun testCurrentChannelVolume() {
        val ch = audioChannel
        if (!speakText("当前为${ch.label}播报通道，音量测试正常")) {
            playBuiltInTone(ToneGenerator.TONE_PROP_ACK)
        }
    }

    fun play(event: SoundEvent, forcePreview: Boolean = false) {
        if (!forcePreview && (!masterEnabled || !isEventEnabled(event))) return
        val mode = getSourceMode(event)
        val customFile = findCustomFile(event)

        when (mode) {
            SoundSourceMode.CUSTOM_FILE -> {
                if (customFile != null && customFile.exists()) {
                    playFile(customFile)
                    return
                }
                if (speakText(getCustomText(event))) return
                playBuiltInTone(event.defaultTone)
            }
            SoundSourceMode.TTS -> {
                if (speakText(getCustomText(event))) return
                playBuiltInTone(event.defaultTone)
            }
            SoundSourceMode.BUILTIN -> {
                if (customFile != null && customFile.exists()) {
                    playFile(customFile)
                    return
                }
                if (speakText(getCustomText(event))) return
                playBuiltInTone(event.defaultTone)
            }
        }
    }

    fun stopSpeaking() {
        ttsCallbacks.clear()
        runCatching { tts?.stop() }
    }

    fun speakText(text: String): Boolean = speakTextWithCallback(text, useCommAudio = false, onDone = null)

    fun speakTextWithCallback(
        text: String,
        useCommAudio: Boolean = false,
        onDone: (() -> Unit)? = null
    ): Boolean {
        val engine = tts ?: return false
        if (!_ttsReady.value || text.isBlank()) return false
        return runCatching {
            val usage: Int
            val stream: Int
            if (useCommAudio) {
                // AEC 回声消除模式：走通话语音通道，让硬件 DSP 精准消除多喇叭外放回声
                usage = AudioAttributes.USAGE_VOICE_COMMUNICATION
                stream = android.media.AudioManager.STREAM_VOICE_CALL
            } else {
                val ch = if (!isCarHeadUnit && prefs.getString("audio_channel", null) == null) {
                    SoundAudioChannel.MEDIA
                } else {
                    audioChannel
                }
                usage = ch.usage
                stream = ch.streamType
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            engine.setAudioAttributes(attrs)
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, stream)
            }
            val uttId = "binz_${System.currentTimeMillis()}"
            if (onDone != null) {
                ttsCallbacks[uttId] = onDone
            }
            val code = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, uttId)
            if (code != TextToSpeech.SUCCESS) {
                ttsCallbacks.remove(uttId)
                false
            } else {
                true
            }
        }.getOrDefault(false)
    }

    private fun buildAudioAttributes(): AudioAttributes {
        val ch = audioChannel
        return AudioAttributes.Builder()
            .setUsage(ch.usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun playFile(file: File) {
        runCatching {
            mediaPlayer?.release()
            val mp = MediaPlayer()
            mp.setAudioAttributes(buildAudioAttributes())
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { player ->
                runCatching { player.release() }
                if (mediaPlayer === player) mediaPlayer = null
            }
            mp.prepare()
            mp.start()
            mediaPlayer = mp
        }
    }


    private fun playBuiltInTone(tone: Int) {
        runCatching {
            val ch = audioChannel
            val tg = if (ch == SoundAudioChannel.MEDIA) {
                toneGenMusic ?: ToneGenerator(AudioManager.STREAM_MUSIC, 85).also { toneGenMusic = it }
            } else {
                toneGenNav ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85).also { toneGenNav = it }
            }
            tg.startTone(tone, 200)
        }
    }

    fun release() {
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { toneGenNav?.release() }
        toneGenNav = null
        runCatching { toneGenMusic?.release() }
        toneGenMusic = null
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
    }
}
