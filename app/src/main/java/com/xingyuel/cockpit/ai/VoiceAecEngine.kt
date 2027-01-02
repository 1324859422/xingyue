package com.xingyuel.cockpit.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * V15.32.0 内置硬件级回声消除 (AEC) + 降噪 (NS) + 播报中语音打断引擎
 * - 优先启用 Android 原生 AcousticEchoCanceler + NoiseSuppressor + AudioSource.VOICE_COMMUNICATION
 * - 搭配 AudioManager.MODE_IN_COMMUNICATION 扬声器免提模式，利用车机/手机 DSP 实时抵消多喇叭外放回声
 * - 在 AI 朗读回复期间监听回声消除后的人声能量，检测到车主开口即触发打断（立即静音并切入语音识别）
 */
class VoiceAecEngine(context: Context) {
    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    val aecHardwareAvailable: Boolean = runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)
    val nsHardwareAvailable: Boolean = runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)

    private val running = AtomicBoolean(false)
    @Volatile
    private var monitorThread: Thread? = null
    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var activeAec: AcousticEchoCanceler? = null
    @Volatile
    private var activeNs: NoiseSuppressor? = null

    @Volatile
    private var inCommMode = false
    private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    private var prevSpeakerphone: Boolean = false

    @Volatile
    var aecAttached: Boolean = false
        private set

    fun statusLabel(): String = when {
        aecHardwareAvailable && nsHardwareAvailable -> "AEC 回声消除 + 降噪就绪"
        aecHardwareAvailable -> "AEC 回声消除已就绪"
        else -> "软件防串音保护就绪"
    }

    fun enterCommunicationMode() {
        val am = audioManager ?: return
        if (inCommMode) return
        runCatching {
            prevAudioMode = am.mode
            @Suppress("DEPRECATION")
            prevSpeakerphone = am.isSpeakerphoneOn
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = true
            inCommMode = true
        }
    }

    fun exitCommunicationMode() {
        val am = audioManager ?: return
        if (!inCommMode) return
        inCommMode = false
        val restoreMode = prevAudioMode
        val restoreSpk = prevSpeakerphone
        Thread({
            runCatching {
                am.mode = restoreMode
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = restoreSpk
            }
        }, "BinzAec-Exit").start()
    }

    @SuppressLint("MissingPermission")
    fun startBargeInMonitor(
        enableAec: Boolean,
        onVoiceInterrupt: () -> Unit
    ) {
        stopBargeInMonitor()
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return

        val bufSize = (minBuf * 2).coerceAtLeast(3200)
        val source = if (enableAec) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }

        val record = runCatching {
            AudioRecord(
                source,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            )
        }.getOrNull() ?: return

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return
        }

        activeRecord = record
        val sessionId = record.audioSessionId

        if (enableAec && aecHardwareAvailable) {
            activeAec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = true
                }
            }.getOrNull()
            aecAttached = activeAec?.enabled == true
        } else {
            aecAttached = false
        }

        if (enableAec && nsHardwareAvailable) {
            activeNs = runCatching {
                NoiseSuppressor.create(sessionId)?.apply {
                    enabled = true
                }
            }.getOrNull()
        }

        running.set(true)
        monitorThread = Thread {
            val frame = ShortArray(960) // 60ms @ 16kHz
            var hotFrames = 0
            val startAt = System.currentTimeMillis()
            // 阈值：有硬件 AEC 时灵敏度更高；无硬件 AEC 时提高阈值防喇叭误触发
            val rmsThreshold = if (aecAttached) 2100.0 else 4200.0
            try {
                record.startRecording()
                while (running.get()) {
                    val read = record.read(frame, 0, frame.size)
                    if (read <= 0) continue
                    // 前 480ms 让 DSP 回声消除模型收敛，避免播报起音瞬间误判
                    if (System.currentTimeMillis() - startAt < 480L) continue
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = frame[i].toDouble()
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read)
                    if (rms >= rmsThreshold) {
                        hotFrames++
                        if (hotFrames >= 4) { // 约 240ms 持续人声，确认是车主主动打断
                            running.set(false)
                            mainHandler.post { onVoiceInterrupt() }
                            break
                        }
                    } else {
                        hotFrames = (hotFrames - 1).coerceAtLeast(0)
                    }
                }
            } catch (_: Throwable) {
                // ignore stop race
            } finally {
                releaseAudioObjects()
            }
        }.apply {
            name = "BinzAecMonitor"
            isDaemon = true
            start()
        }
    }

    fun stopBargeInMonitor() {
        running.set(false)
        releaseAudioObjects()
        monitorThread = null
    }

    private fun releaseAudioObjects() {
        val aec = activeAec
        activeAec = null
        runCatching { aec?.release() }

        val ns = activeNs
        activeNs = null
        runCatching { ns?.release() }

        val rec = activeRecord
        activeRecord = null
        runCatching {
            if (rec?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        }
        runCatching { rec?.release() }
        aecAttached = false
    }

    fun release() {
        stopBargeInMonitor()
        exitCommunicationMode()
    }
}
