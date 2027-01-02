package com.xingyuel.cockpit.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * V15.48.0 云端语音识别配置（默认硅基流动免费 FunAudioLLM/SenseVoiceSmall）
 * 兼容所有 OpenAI /v1/audio/transcriptions multipart/form-data 接口。
 */
data class CloudAsrConfig(
    val apiKey: String = "",
    val endpointUrl: String = DEFAULT_ENDPOINT,
    val model: String = DEFAULT_MODEL
) {
    val isReady: Boolean get() = apiKey.isNotBlank() && endpointUrl.isNotBlank() && model.isNotBlank()

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.siliconflow.cn/v1/audio/transcriptions"
        const val DEFAULT_MODEL = "FunAudioLLM/SenseVoiceSmall"
    }
}

object CloudAsrConfigStore {
    private const val PREFS = "xyl_ai_prefs"
    private const val KEY_API_KEY = "cloud_asr_api_key"
    private const val KEY_ENDPOINT = "cloud_asr_endpoint"
    private const val KEY_MODEL = "cloud_asr_model"

    fun load(context: Context): CloudAsrConfig {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return CloudAsrConfig(
            apiKey = sp.getString(KEY_API_KEY, "").orEmpty().trim(),
            endpointUrl = sp.getString(KEY_ENDPOINT, CloudAsrConfig.DEFAULT_ENDPOINT)
                .orEmpty().trim().ifEmpty { CloudAsrConfig.DEFAULT_ENDPOINT },
            model = sp.getString(KEY_MODEL, CloudAsrConfig.DEFAULT_MODEL)
                .orEmpty().trim().ifEmpty { CloudAsrConfig.DEFAULT_MODEL }
        )
    }

    fun save(context: Context, cfg: CloudAsrConfig) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, cfg.apiKey.trim())
            .putString(KEY_ENDPOINT, cfg.endpointUrl.trim().ifEmpty { CloudAsrConfig.DEFAULT_ENDPOINT })
            .putString(KEY_MODEL, cfg.model.trim().ifEmpty { CloudAsrConfig.DEFAULT_MODEL })
            .apply()
    }
}

/**
 * 直连车机麦克风（AudioRecord + AEC + NS）+ 轻量 RMS 语音活动检测（VAD）自动断句录音器。
 * 绕开 2021 款星越 L 缺失的 Android 系统 SpeechRecognizer 服务，实现免提连续对话。
 */
class MicVadRecorder(context: Context) {
    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    @Volatile
    private var workerThread: Thread? = null
    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var activeAec: AcousticEchoCanceler? = null
    @Volatile
    private var activeNs: NoiseSuppressor? = null

    val isRecording: Boolean get() = running.get()

    @SuppressLint("MissingPermission")
    fun start(
        enableAec: Boolean,
        onListeningStarted: () -> Unit,
        onSpeechDetected: () -> Unit,
        onUtteranceCaptured: (wavBytes: ByteArray) -> Unit,
        onSilenceTimeout: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onError("缺少麦克风权限")
            return
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("车机麦克风缓冲区初始化失败")
            return
        }

        val bufSize = (minBuf * 2).coerceAtLeast(3200)
        val source = if (enableAec && runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)) {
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
        }.getOrNull() ?: run {
            onError("无法打开车机麦克风")
            return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            onError("车机麦克风初始化失败")
            return
        }

        activeRecord = record
        val sessionId = record.audioSessionId
        if (enableAec && runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)) {
            activeAec = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
        }
        if (enableAec && runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)) {
            activeNs = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
        }

        running.set(true)
        workerThread = Thread {
            val frameSamples = 960 // 60ms @ 16kHz
            val frame = ShortArray(frameSamples)
            val preRollLimit = 6 // ~360ms 预卷，避免吞掉第一个字
            val preRoll = ArrayDeque<ShortArray>(preRollLimit)
            val pcmOut = ByteArrayOutputStream(sampleRate * 2 * 4)

            val startThreshold = if (activeAec?.enabled == true) 1150.0 else 1450.0
            val keepThreshold = startThreshold * 0.65
            val waitStartTimeoutMs = 8500L
            val endSilenceMs = 1100L
            val maxUtteranceMs = 18000L
            val minUtteranceBytes = sampleRate * 2 / 3 // 至少 ~0.33s

            var speechStarted = false
            var speechStartAt = 0L
            var lastVoiceAt = 0L
            var hotFrames = 0
            val listenStartAt = System.currentTimeMillis()
            var delivered = false

            try {
                record.startRecording()
                mainHandler.post { if (running.get()) onListeningStarted() }

                while (running.get()) {
                    val read = record.read(frame, 0, frame.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = frame[i].toDouble()
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read)
                    val now = System.currentTimeMillis()

                    if (!speechStarted) {
                        val copy = frame.copyOf(read)
                        if (preRoll.size >= preRollLimit) preRoll.removeFirst()
                        preRoll.addLast(copy)

                        if (rms >= startThreshold) {
                            hotFrames++
                            if (hotFrames >= 2) {
                                speechStarted = true
                                speechStartAt = now
                                lastVoiceAt = now
                                while (preRoll.isNotEmpty()) {
                                    writeShortsLe(pcmOut, preRoll.removeFirst())
                                }
                                mainHandler.post { if (running.get()) onSpeechDetected() }
                            }
                        } else {
                            hotFrames = (hotFrames - 1).coerceAtLeast(0)
                            if (now - listenStartAt >= waitStartTimeoutMs) {
                                running.set(false)
                                delivered = true
                                mainHandler.post { onSilenceTimeout() }
                                break
                            }
                        }
                    } else {
                        writeShortsLe(pcmOut, frame, read)
                        if (rms >= keepThreshold) {
                            lastVoiceAt = now
                        }
                        if (now - lastVoiceAt >= endSilenceMs || now - speechStartAt >= maxUtteranceMs) {
                            running.set(false)
                            delivered = true
                            val pcm = pcmOut.toByteArray()
                            if (pcm.size >= minUtteranceBytes) {
                                val wav = buildWavBytes(pcm, sampleRate, 1, 16)
                                mainHandler.post { onUtteranceCaptured(wav) }
                            } else {
                                mainHandler.post { onSilenceTimeout() }
                            }
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!delivered && running.get()) {
                    mainHandler.post { onError(t.message ?: "录音异常") }
                }
            } finally {
                running.set(false)
                releaseAudio()
            }
        }.apply {
            name = "BinzMicVadRecorder"
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        workerThread = null
        Thread({ releaseAudio() }, "BinzVad-Release").start()
    }

    private fun releaseAudio() {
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
    }

    private fun writeShortsLe(out: ByteArrayOutputStream, data: ShortArray, count: Int = data.size) {
        for (i in 0 until count) {
            val s = data[i].toInt()
            out.write(s and 0xFF)
            out.write((s shr 8) and 0xFF)
        }
    }

    private fun buildWavBytes(
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalDataLen = pcmData.size + 36
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        writeIntLe(header, 4, totalDataLen)
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        writeIntLe(header, 16, 16)
        writeShortLe(header, 20, 1) // PCM
        writeShortLe(header, 22, channels)
        writeIntLe(header, 24, sampleRate)
        writeIntLe(header, 28, byteRate)
        writeShortLe(header, 32, blockAlign)
        writeShortLe(header, 34, bitsPerSample)
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        writeIntLe(header, 40, pcmData.size)

        return ByteArray(44 + pcmData.size).also {
            System.arraycopy(header, 0, it, 0, 44)
            System.arraycopy(pcmData, 0, it, 44, pcmData.size)
        }
    }

    private fun writeIntLe(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLe(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }
}

object CloudAsrClient {
    private val SENSE_VOICE_TAG_REGEX = Regex("""<\|[^|]+\|>""")

    suspend fun transcribe(cfg: CloudAsrConfig, wavBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        if (!cfg.isReady) {
            return@withContext Result.failure(IllegalStateException("请先在「AI 设置 → 功能与按键」填入语音识别 API Key"))
        }
        runCatching {
            val boundary = "----BinzAsr${UUID.randomUUID().toString().replace("-", "")}"
            val conn = (URL(cfg.endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 20000
                doOutput = true
                useCaches = false
                setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(conn.outputStream).use { out ->
                // model field
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
                out.write(cfg.model.trim().toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n")

                // file field
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\n")
                out.writeBytes("Content-Type: audio/wav\r\n\r\n")
                out.write(wavBytes)
                out.writeBytes("\r\n")

                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                val hint = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                        ?.ifBlank { JSONObject(body).optString("message") }
                }.getOrNull().orEmpty()
                throw IllegalStateException("语音识别失败($code)${if (hint.isNotBlank()) "：$hint" else ""}")
            }

            val rawText = runCatching {
                JSONObject(body).optString("text", "")
            }.getOrDefault("").ifBlank { body }

            rawText.replace(SENSE_VOICE_TAG_REGEX, "").trim()
        }
    }
}
