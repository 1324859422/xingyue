package com.xingyuel.cockpit.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.xingyuel.cockpit.R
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

    // 胎压安全 (2)
    TPMS_LOW("tpms_low", "胎压偏低预警", "tpms_low", "胎压安全", "低", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，轮胎胎压偏低", true),
    TPMS_HIGH("tpms_high", "胎压偏高预警", "tpms_high", "胎压安全", "高", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, "请注意，轮胎胎压偏高", true);

    companion object {
        val CATEGORIES = listOf("换挡启动", "车门开启", "车门关闭", "未关提醒", "转向灯与双闪", "胎压安全")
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
    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private val _ttsStatusLabel = MutableStateFlow("车机语音初始化中...")
    val ttsStatusLabel: StateFlow<String> = _ttsStatusLabel.asStateFlow()

    init {
        initCarTts()
    }

    private fun initCarTts() {
        runCatching {
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val langRes = runCatching { tts?.setLanguage(Locale.CHINA) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                    val ok = langRes != TextToSpeech.LANG_MISSING_DATA && langRes != TextToSpeech.LANG_NOT_SUPPORTED
                    _ttsReady.value = true
                    _ttsStatusLabel.value = if (ok) "车机中文语音已就绪" else "车机语音已就绪（默认音色）"
                } else {
                    _ttsReady.value = false
                    _ttsStatusLabel.value = "车机无 TTS，使用内置高清语音"
                }
            }
        }.onFailure {
            _ttsReady.value = false
            _ttsStatusLabel.value = "使用内置高清语音包"
        }
    }

    fun hasBuiltinRaw(event: SoundEvent): Boolean = builtinRawRes(event) != null

    private fun builtinRawRes(event: SoundEvent): Int? = when (event) {
        SoundEvent.GEAR_D -> R.raw.snd_gear_d
        SoundEvent.GEAR_N -> R.raw.snd_gear_n
        SoundEvent.GEAR_R -> R.raw.snd_gear_r
        SoundEvent.GEAR_P -> R.raw.snd_gear_p
        SoundEvent.GEAR_M -> R.raw.snd_gear_m
        SoundEvent.STARTUP -> R.raw.snd_startup
        SoundEvent.DOOR_OPEN -> R.raw.snd_door_open
        SoundEvent.DOOR_FR_OPEN_OCC -> R.raw.snd_door_fr_open_occ
        SoundEvent.DOOR_FR_OPEN_EMPTY -> R.raw.snd_door_fr_open_empty
        SoundEvent.DOOR_RL_OPEN -> R.raw.snd_door_rl_open
        SoundEvent.DOOR_RR_OPEN -> R.raw.snd_door_rr_open
        SoundEvent.TRUNK_OPEN -> R.raw.snd_trunk_open
        SoundEvent.HOOD_OPEN -> R.raw.snd_hood_open
        SoundEvent.DOOR_CLOSE -> R.raw.snd_door_close
        SoundEvent.DOOR_FR_CLOSE_OCC -> R.raw.snd_door_fr_close_occ
        SoundEvent.DOOR_FR_CLOSE_EMPTY -> R.raw.snd_door_fr_close_empty
        SoundEvent.DOOR_RL_CLOSE -> R.raw.snd_door_rl_close
        SoundEvent.DOOR_RR_CLOSE -> R.raw.snd_door_rr_close
        SoundEvent.TRUNK_CLOSE -> R.raw.snd_trunk_close
        SoundEvent.HOOD_CLOSE -> R.raw.snd_hood_close
        SoundEvent.DOOR_ALERT -> R.raw.snd_door_alert
        SoundEvent.ALERT_FR -> R.raw.snd_alert_fr
        SoundEvent.ALERT_RL -> R.raw.snd_alert_rl
        SoundEvent.ALERT_RR -> R.raw.snd_alert_rr
        SoundEvent.ALERT_TRUNK -> R.raw.snd_alert_trunk
        SoundEvent.ALERT_HOOD -> R.raw.snd_alert_hood
        else -> null
    }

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
        get() = prefs.getInt("door_alert_seconds", 8).coerceIn(5, 15)
        set(v) = prefs.edit().putInt("door_alert_seconds", v.coerceIn(5, 15)).apply()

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
        val sdDir = File("/sdcard/XingyueL/Sound")
        return if (sdDir.exists() || sdDir.mkdirs()) {
            sdDir
        } else {
            val ext = appCtx.getExternalFilesDir("Sound") ?: File(appCtx.filesDir, "Sound")
            ext.mkdirs()
            ext
        }
    }

    fun refreshFileCache() {
        val dirs = listOfNotNull(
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
            playRawRes(R.raw.snd_startup) || run { playBuiltInTone(ToneGenerator.TONE_PROP_ACK); true }
        }
    }

    fun play(event: SoundEvent, forcePreview: Boolean = false) {
        if (!forcePreview && (!masterEnabled || !isEventEnabled(event))) return
        val mode = getSourceMode(event)
        val customFile = findCustomFile(event)
        val rawRes = builtinRawRes(event)

        when (mode) {
            SoundSourceMode.CUSTOM_FILE -> {
                if (customFile != null && customFile.exists()) {
                    playFile(customFile)
                    return
                }
                if (rawRes != null && playRawRes(rawRes)) return
                if (speakText(getCustomText(event))) return
                playBuiltInTone(event.defaultTone)
            }
            SoundSourceMode.TTS -> {
                if (speakText(getCustomText(event))) return
                if (rawRes != null && playRawRes(rawRes)) return
                playBuiltInTone(event.defaultTone)
            }
            SoundSourceMode.BUILTIN -> {
                if (customFile != null && customFile.exists()) {
                    playFile(customFile)
                    return
                }
                if (rawRes != null && playRawRes(rawRes)) return
                if (speakText(getCustomText(event))) return
                playBuiltInTone(event.defaultTone)
            }
        }
    }

    fun speakText(text: String): Boolean {
        val engine = tts ?: return false
        if (!_ttsReady.value || text.isBlank()) return false
        return runCatching {
            val ch = audioChannel
            val attrs = AudioAttributes.Builder()
                .setUsage(ch.usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            engine.setAudioAttributes(attrs)
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, ch.streamType)
            }
            val code = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "binz_${System.currentTimeMillis()}")
            code == TextToSpeech.SUCCESS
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

    private fun playRawRes(resId: Int): Boolean {
        return runCatching {
            mediaPlayer?.release()
            val afd = appCtx.resources.openRawResourceFd(resId) ?: return false
            val mp = MediaPlayer()
            mp.setAudioAttributes(buildAudioAttributes())
            afd.use {
                mp.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            mp.setOnCompletionListener { player ->
                runCatching { player.release() }
                if (mediaPlayer === player) mediaPlayer = null
            }
            mp.prepare()
            mp.start()
            mediaPlayer = mp
            true
        }.getOrDefault(false)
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
