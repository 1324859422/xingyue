package com.xingyuel.cockpit.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import java.io.File

enum class SoundEvent(val id: String, val label: String, val fileBase: String, val defaultTone: Int) {
    GEAR_D("gear_d", "挂入 D 挡", "D", ToneGenerator.TONE_PROP_ACK),
    GEAR_R("gear_r", "挂入 R 挡", "R", ToneGenerator.TONE_PROP_BEEP2),
    GEAR_N("gear_n", "挂入 N 挡", "N", ToneGenerator.TONE_PROP_BEEP),
    GEAR_P("gear_p", "挂入 P 挡", "P", ToneGenerator.TONE_PROP_PROMPT),
    STARTUP("startup", "启动欢迎音", "start", ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD)
}

/**
 * 换挡与启动自定义提示音引擎：
 * 1. 优先读取车机存储 /sdcard/XingyueL/Sound/ 下的自定义 mp3 / wav（如 D.mp3、R.wav）
 * 2. 若未放入自定义音频，自动使用内置清脆提示音，开机即可直接试听与使用
 * 3. 支持导航通道 / 媒体通道切换
 */
class CustomSoundManager(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("xyl_sound_prefs", Context.MODE_PRIVATE)
    private var mediaPlayer: MediaPlayer? = null

    var masterEnabled: Boolean
        get() = prefs.getBoolean("master_enabled", true)
        set(v) = prefs.edit().putBoolean("master_enabled", v).apply()

    var useNavChannel: Boolean
        get() = prefs.getBoolean("use_nav_channel", true)
        set(v) = prefs.edit().putBoolean("use_nav_channel", v).apply()

    fun isEventEnabled(event: SoundEvent): Boolean = prefs.getBoolean("ev_${event.id}", true)

    fun setEventEnabled(event: SoundEvent, enabled: Boolean) {
        prefs.edit().putBoolean("ev_${event.id}", enabled).apply()
    }

    fun soundDirDisplay(): String = "/内部存储/XingyueL/Sound/"

    fun findCustomFile(event: SoundEvent): File? {
        val dirs = listOfNotNull(
            File("/sdcard/XingyueL/Sound"),
            appCtx.getExternalFilesDir("Sound")
        )
        for (dir in dirs) {
            for (ext in listOf("mp3", "wav", "ogg")) {
                val f = File(dir, "${event.fileBase}.$ext")
                if (f.exists() && f.length() > 100) return f
            }
        }
        return null
    }

    fun play(event: SoundEvent, forcePreview: Boolean = false) {
        if (!forcePreview && (!masterEnabled || !isEventEnabled(event))) return
        val custom = findCustomFile(event)
        if (custom != null) {
            playFile(custom)
        } else {
            playBuiltInTone(event.defaultTone)
        }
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

    private fun playBuiltInTone(tone: Int) {
        runCatching {
            val stream = if (useNavChannel) AudioManager.STREAM_NOTIFICATION else AudioManager.STREAM_MUSIC
            val tg = ToneGenerator(stream, 85)
            tg.startTone(tone, 180)
        }
    }

    fun release() {
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }
}
