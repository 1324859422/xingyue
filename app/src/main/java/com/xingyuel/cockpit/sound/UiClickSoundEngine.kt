package com.xingyuel.cockpit.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * V15.8.0 全局按键点击音效风格（纯内存 PCM 实时合成，零延迟、免音频资源依赖）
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
    private const val SAMPLE_RATE = 24000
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
        // 后台预生成 4 套超短 PCM 波形（总计 < 12KB）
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
        if (forceStyle == null && now - lastPlayMs < 42L) return
        lastPlayMs = now

        executor.execute {
            runCatching {
                val samples = pcmCache[target] ?: synthPcm(target).also { pcmCache[target] = it }
                val bytes = samples.size * 2
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val fmt = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(bytes.coerceAtLeast(1024))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((samples.size * 1000L / SAMPLE_RATE) + 18L)
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun synthPcm(style: TapSoundStyle): ShortArray {
        val durationSec = when (style) {
            TapSoundStyle.WATER_DROP -> 0.048
            TapSoundStyle.MECHANICAL -> 0.024
            TapSoundStyle.SCI_FI -> 0.055
            TapSoundStyle.WOOD_SOFT -> 0.062
            TapSoundStyle.OFF -> 0.01
        }
        val n = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val v = when (style) {
                TapSoundStyle.WATER_DROP -> {
                    val freq = 860.0 + 620.0 * (t / durationSec)
                    val env = exp(-t * 68.0) * (1.0 - exp(-t * 900.0))
                    sin(2.0 * PI * freq * t) * env * 0.55
                }
                TapSoundStyle.MECHANICAL -> {
                    val env = exp(-t * 170.0)
                    (sin(2.0 * PI * 2400.0 * t) * 0.5 + sin(2.0 * PI * 920.0 * t) * 0.5) * env * 0.58
                }
                TapSoundStyle.SCI_FI -> {
                    val freq = 1480.0 - 520.0 * (t / durationSec)
                    val env = exp(-t * 54.0) * (1.0 - exp(-t * 800.0))
                    (sin(2.0 * PI * freq * t) * 0.72 + sin(2.0 * PI * freq * 1.5 * t) * 0.28) * env * 0.50
                }
                TapSoundStyle.WOOD_SOFT -> {
                    val env = exp(-t * 52.0) * (1.0 - exp(-t * 700.0))
                    (sin(2.0 * PI * 520.0 * t) * 0.78 + sin(2.0 * PI * 1040.0 * t) * 0.22) * env * 0.62
                }
                TapSoundStyle.OFF -> 0.0
            }
            out[i] = (v.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }
}
