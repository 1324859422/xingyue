package com.xingyuel.cockpit.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import com.xingyuel.cockpit.R
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class SoundEvent(
    val id: String,
    val label: String,
    val fileBase: String,
    val category: String,
    val badge: String,
    val defaultTone: Int
) {
    // 换挡启动 (6)
    GEAR_D("gear_d", "D挡音效", "D", "换挡启动", "D", ToneGenerator.TONE_PROP_ACK),
    GEAR_N("gear_n", "N挡音效", "N", "换挡启动", "N", ToneGenerator.TONE_PROP_BEEP),
    GEAR_R("gear_r", "R挡音效", "R", "换挡启动", "R", ToneGenerator.TONE_PROP_BEEP2),
    GEAR_P("gear_p", "P挡音效", "P", "换挡启动", "P", ToneGenerator.TONE_PROP_PROMPT),
    GEAR_M("gear_m", "M挡音效", "M", "换挡启动", "M", ToneGenerator.TONE_PROP_ACK),
    STARTUP("startup", "启动音效", "start", "换挡启动", "启", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),

    // 车门开启 (7)
    DOOR_OPEN("door_open", "主驾开门", "door_open", "车门开启", "主", ToneGenerator.TONE_PROP_BEEP),
    DOOR_FR_OPEN_OCC("door_fr_open_occ", "副驾开门（有人）", "door_fr_open_occ", "车门开启", "副", ToneGenerator.TONE_PROP_BEEP),
    DOOR_FR_OPEN_EMPTY("door_fr_open_empty", "副驾开门（无人）", "door_fr_open_empty", "车门开启", "空", ToneGenerator.TONE_PROP_BEEP),
    DOOR_RL_OPEN("door_rl_open", "左后开门", "door_rl_open", "车门开启", "左", ToneGenerator.TONE_PROP_BEEP),
    DOOR_RR_OPEN("door_rr_open", "右后开门", "door_rr_open", "车门开启", "右", ToneGenerator.TONE_PROP_BEEP),
    TRUNK_OPEN("trunk_open", "后备箱打开", "trunk_open", "车门开启", "尾", ToneGenerator.TONE_PROP_BEEP),
    HOOD_OPEN("hood_open", "引擎盖打开", "hood_open", "车门开启", "前", ToneGenerator.TONE_PROP_BEEP),

    // 车门关闭 (7)
    DOOR_CLOSE("door_close", "主驾关门", "door_close", "车门关闭", "主", ToneGenerator.TONE_PROP_ACK),
    DOOR_FR_CLOSE_OCC("door_fr_close_occ", "副驾关门（有人）", "door_fr_close_occ", "车门关闭", "副", ToneGenerator.TONE_PROP_ACK),
    DOOR_FR_CLOSE_EMPTY("door_fr_close_empty", "副驾关门（无人）", "door_fr_close_empty", "车门关闭", "空", ToneGenerator.TONE_PROP_ACK),
    DOOR_RL_CLOSE("door_rl_close", "左后关门", "door_rl_close", "车门关闭", "左", ToneGenerator.TONE_PROP_ACK),
    DOOR_RR_CLOSE("door_rr_close", "右后关门", "door_rr_close", "车门关闭", "右", ToneGenerator.TONE_PROP_ACK),
    TRUNK_CLOSE("trunk_close", "后备箱关闭", "trunk_close", "车门关闭", "尾", ToneGenerator.TONE_PROP_ACK),
    HOOD_CLOSE("hood_close", "引擎盖关闭", "hood_close", "车门关闭", "前", ToneGenerator.TONE_PROP_ACK),

    // 未关提醒 (6)
    DOOR_ALERT("door_alert", "主驾门未关", "door_alert", "未关提醒", "主", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),
    ALERT_FR("alert_fr", "副驾门未关", "alert_fr", "未关提醒", "副", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),
    ALERT_RL("alert_rl", "左后门未关", "alert_rl", "未关提醒", "左", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),
    ALERT_RR("alert_rr", "右后门未关", "alert_rr", "未关提醒", "右", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),
    ALERT_TRUNK("alert_trunk", "后备箱未关", "alert_trunk", "未关提醒", "尾", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD),
    ALERT_HOOD("alert_hood", "引擎盖未关", "alert_hood", "未关提醒", "前", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD);

    companion object {
        val CATEGORIES = listOf("换挡启动", "车门开启", "车门关闭", "未关提醒")
    }
}

/**
 * 换挡、开关门、未关提醒与启动自定义提示音引擎（V12.1 分类全量语音版）：
 * - 内置全部 26 条中文语音（换挡启动 6 + 车门开启 7 + 车门关闭 7 + 未关提醒 6）。
 * - 自定义音频扫描结果做内存缓存 + 后台刷新，杜绝进入「音效提示」页面卡顿。
 * - 复用 ToneGenerator 单例，杜绝连续点击试听泄漏底层音频句柄。
 */
class CustomSoundManager(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("xyl_sound_prefs", Context.MODE_PRIVATE)
    private var mediaPlayer: MediaPlayer? = null
    private var toneGenNav: ToneGenerator? = null
    private var toneGenMusic: ToneGenerator? = null

    private fun builtinRawRes(event: SoundEvent): Int? = when (event) {
        // 换挡启动
        SoundEvent.GEAR_D -> R.raw.snd_gear_d
        SoundEvent.GEAR_N -> R.raw.snd_gear_n
        SoundEvent.GEAR_R -> R.raw.snd_gear_r
        SoundEvent.GEAR_P -> R.raw.snd_gear_p
        SoundEvent.GEAR_M -> R.raw.snd_gear_m
        SoundEvent.STARTUP -> R.raw.snd_startup
        // 车门开启
        SoundEvent.DOOR_OPEN -> R.raw.snd_door_open
        SoundEvent.DOOR_FR_OPEN_OCC -> R.raw.snd_door_fr_open_occ
        SoundEvent.DOOR_FR_OPEN_EMPTY -> R.raw.snd_door_fr_open_empty
        SoundEvent.DOOR_RL_OPEN -> R.raw.snd_door_rl_open
        SoundEvent.DOOR_RR_OPEN -> R.raw.snd_door_rr_open
        SoundEvent.TRUNK_OPEN -> R.raw.snd_trunk_open
        SoundEvent.HOOD_OPEN -> R.raw.snd_hood_open
        // 车门关闭
        SoundEvent.DOOR_CLOSE -> R.raw.snd_door_close
        SoundEvent.DOOR_FR_CLOSE_OCC -> R.raw.snd_door_fr_close_occ
        SoundEvent.DOOR_FR_CLOSE_EMPTY -> R.raw.snd_door_fr_close_empty
        SoundEvent.DOOR_RL_CLOSE -> R.raw.snd_door_rl_close
        SoundEvent.DOOR_RR_CLOSE -> R.raw.snd_door_rr_close
        SoundEvent.TRUNK_CLOSE -> R.raw.snd_trunk_close
        SoundEvent.HOOD_CLOSE -> R.raw.snd_hood_close
        // 未关提醒
        SoundEvent.DOOR_ALERT -> R.raw.snd_door_alert
        SoundEvent.ALERT_FR -> R.raw.snd_alert_fr
        SoundEvent.ALERT_RL -> R.raw.snd_alert_rl
        SoundEvent.ALERT_RR -> R.raw.snd_alert_rr
        SoundEvent.ALERT_TRUNK -> R.raw.snd_alert_trunk
        SoundEvent.ALERT_HOOD -> R.raw.snd_alert_hood
    }

    private val fileCache = ConcurrentHashMap<SoundEvent, String>()
    @Volatile
    private var cacheInitialized = false

    var masterEnabled: Boolean
        get() = prefs.getBoolean("master_enabled", true)
        set(v) = prefs.edit().putBoolean("master_enabled", v).apply()

    var useNavChannel: Boolean
        get() = prefs.getBoolean("use_nav_channel", true)
        set(v) = prefs.edit().putBoolean("use_nav_channel", v).apply()

    var doorAlertSeconds: Int
        get() = prefs.getInt("door_alert_seconds", 8).coerceIn(5, 15)
        set(v) = prefs.edit().putInt("door_alert_seconds", v.coerceIn(5, 15)).apply()

    fun isEventEnabled(event: SoundEvent): Boolean = prefs.getBoolean("ev_${event.id}", true)

    fun setEventEnabled(event: SoundEvent, enabled: Boolean) {
        prefs.edit().putBoolean("ev_${event.id}", enabled).apply()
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

    /** 后台线程扫描一次音频目录，更新内存缓存 */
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

    /** O(1) 内存读取缓存结果，UI 线程零磁盘 I/O，丝滑不卡顿 */
    fun findCustomFile(event: SoundEvent): File? {
        if (!cacheInitialized) {
            return null
        }
        val path = fileCache[event].orEmpty()
        return if (path.isNotEmpty()) File(path) else null
    }

    fun play(event: SoundEvent, forcePreview: Boolean = false) {
        if (!forcePreview && (!masterEnabled || !isEventEnabled(event))) return
        val custom = findCustomFile(event)
        if (custom != null && custom.exists()) {
            playFile(custom)
            return
        }
        val resId = builtinRawRes(event)
        if (resId != null && playRawRes(resId)) {
            return
        }
        playBuiltInTone(event.defaultTone)
    }

    private fun playFile(file: File) {
        runCatching {
            mediaPlayer?.release()
            val mp = MediaPlayer()
            val usage = if (useNavChannel) {
                AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
            } else {
                AudioAttributes.USAGE_MEDIA
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { it.release() }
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
            val usage = if (useNavChannel) {
                AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
            } else {
                AudioAttributes.USAGE_MEDIA
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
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
            val tg = if (useNavChannel) {
                toneGenNav ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85).also { toneGenNav = it }
            } else {
                toneGenMusic ?: ToneGenerator(AudioManager.STREAM_MUSIC, 85).also { toneGenMusic = it }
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
    }
}
