package com.xingyuel.cockpit.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * V15.11.0 全局按键点击音效引擎：
 * 改用 USAGE_MEDIA 通道 + minBufferSize 静音尾垫（解决小米澎湃OS与星越L车机静音触控流导致完全没声音的问题）。
 */
enum class TapSoundStyle(val id: String, val label: String) {
    OFF("off", "关闭"),
    WATER_DROP("water", "水滴轻触"),
    MECHANICAL("mech", "机械微动"),
    SCI_FI("scifi", "科技脉冲"),
    WOOD_SOFT("wood", "柔和咚声");

    companion object {
        fun fromId(id: String?): TapSoundStyle =
            values().firstOrNull { it.id == id } ?: WATER_DROP
    }
}

object UiClickSoundEngine {
    private const val SAMPLE_RATE = 44100
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BinzTapSound").apply { isDaemon = true }
    }
    private val pcmCache = HashMap<TapSoundStyle, ShortArray>()

    @Volatile
    private var appCtx: Context? = null

    private val _style = MutableStateFlow(TapSoundStyle.WATER_DROP)
    val style: StateFlow<TapSoundStyle> = _style.asStateFlow()

    @Volatile
    private var lastPlayMs = 0L

    fun init(context: Context) {
        if (appCtx != null) return
        appCtx = context.applicationContext
        val sp = appCtx!!.getSharedPreferences("xyl_sound_prefs", Context.MODE_PRIVATE)
        _style.value = TapSoundStyle.fromId(sp.getString("tap_sound_style", TapSoundStyle.WATER_DROP.id))
        executor.execute {
            TapSoundStyle.values().filter { it != TapSoundStyle.OFF }.forEach { s ->
                pcmCache[s] = synthPcm(s)
            }
        }
    }

    fun setStyle(style: TapSoundStyle, preview: Boolean = true) {
        _style.value = style
        appCtx?.getSharedPreferences("xyl_sound_prefs", Context.MODE_PRIVATE)
            ?.edit()?.putString("tap_sound_style", style.id)?.apply()
        if (preview && style != TapSoundStyle.OFF) {
            play(forceStyle = style)
        }
    }

    fun play(forceStyle: TapSoundStyle? = null) {
        val target = forceStyle ?: _style.value
        if (target == TapSoundStyle.OFF) return
        val now = System.currentTimeMillis()
        if (forceStyle == null && now - lastPlayMs < 40L) return
        lastPlayMs = now

        executor.execute {
            runCatching {
                val raw = pcmCache[target] ?: synthPcm(target).also { pcmCache[target] = it }
                val minBufBytes = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)
                val targetSamples = maxOf(raw.size, minBufBytes / 2 + 1024)
                val padded = ShortArray(targetSamples)
                System.arraycopy(raw, 0, padded, 0, raw.size)

                // 使用 USAGE_MEDIA，确保在车机与手机静音/震动模式下依然清晰发声
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val fmt = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val track = AudioTrack(
                    attrs,
                    fmt,
                    padded.size * 2,
                    AudioTrack.MODE_STATIC,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                track.write(padded, 0, padded.size)
                track.play()
                val playMs = (raw.size * 1000L / SAMPLE_RATE) + 45L
                Thread.sleep(playMs.coerceIn(70L, 220L))
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun synthPcm(style: TapSoundStyle): ShortArray {
        val durationSec = when (style) {
            TapSoundStyle.WATER_DROP -> 0.075
            TapSoundStyle.MECHANICAL -> 0.045
            TapSoundStyle.SCI_FI -> 0.085
            TapSoundStyle.WOOD_SOFT -> 0.090
            TapSoundStyle.OFF -> 0.01
        }
        val n = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val v = when (style) {
                TapSoundStyle.WATER_DROP -> {
                    val freq = 760.0 + 720.0 * (t / durationSec)
                    val env = exp(-t * 42.0) * (1.0 - exp(-t * 950.0))
                    sin(2.0 * PI * freq * t) * env * 0.88
                }
                TapSoundStyle.MECHANICAL -> {
                    val env = exp(-t * 95.0) * (1.0 - exp(-t * 1400.0))
                    (sin(2.0 * PI * 2100.0 * t) * 0.52 + sin(2.0 * PI * 860.0 * t) * 0.48) * env * 0.90
                }
                TapSoundStyle.SCI_FI -> {
                    val freq = 1520.0 - 620.0 * (t / durationSec)
                    val env = exp(-t * 36.0) * (1.0 - exp(-t * 850.0))
                    (sin(2.0 * PI * freq * t) * 0.72 + sin(2.0 * PI * freq * 1.5 * t) * 0.28) * env * 0.82
                }
                TapSoundStyle.WOOD_SOFT -> {
                    val env = exp(-t * 34.0) * (1.0 - exp(-t * 720.0))
                    (sin(2.0 * PI * 480.0 * t) * 0.76 + sin(2.0 * PI * 960.0 * t) * 0.24) * env * 0.92
                }
                TapSoundStyle.OFF -> 0.0
            }
            out[i] = (v.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }
}
