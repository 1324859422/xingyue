package com.xingyuel.cockpit.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.URI
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/**
 * 豆包实时语音官方 Duplex 协议配置（对应官方 python3.7_duplex_demo / go1.24_duplex_demo / web_duplex_demo）。
 * 端点：wss://openspeech.bytedance.com/api/v3/duplex/realtime/dialogue
 * 鉴权：X-Api-Key: <apiKey>（UTF-8 JSON 文本帧）
 */
data class DoubaoVoiceOption(
    val id: String,
    val label: String,
    val desc: String
)

data class DoubaoRealtimeConfig(
    val wsUrl: String = DEFAULT_WS_URL,
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val speaker: String = DEFAULT_SPEAKER,
    val hardwareAecEnabled: Boolean = true,
    val voiceCommPlayback: Boolean = false,
    val enableMusic: Boolean = false,
    val enableLoudnessNorm: Boolean = true,
    val systemRole: String = "你是星越L车载语音助手Binz，请用自然简短、亲切的口语中文回复驾驶员。"
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank()

    companion object {
        const val DEFAULT_WS_URL = "wss://openspeech.bytedance.com/api/v3/duplex/realtime/dialogue"
        const val DEFAULT_MODEL = "1.2.6.1"
        const val DEFAULT_SPEAKER = "zh_female_xiaohe_jupiter_bigtts"

        // 来自官方 web_duplex_demo/static/index.html 的全部内置音色
        val OFFICIAL_VOICES = listOf(
            DoubaoVoiceOption("zh_female_xiaohe_jupiter_bigtts", "小荷女声", "温柔自然（默认）"),
            DoubaoVoiceOption("zh_female_vv_jupiter_bigtts", "VV 女声", "活力甜美"),
            DoubaoVoiceOption("zh_male_yunzhou_jupiter_bigtts", "云舟男声", "沉稳磁性"),
            DoubaoVoiceOption("zh_male_xiaotian_jupiter_bigtts", "小天男声", "阳光清朗"),
            DoubaoVoiceOption("saturn_zh_female_aojiaonvyou_tob", "傲娇女友", "精品克隆音色")
        )
    }
}

object DoubaoRealtimeConfigStore {
    private const val PREFS = "binz_doubao_rt"

    fun load(context: Context): DoubaoRealtimeConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedUrl = p.getString("ws_url", null)?.trim().orEmpty()
        val resolvedUrl = if (savedUrl.isEmpty() || savedUrl == "wss://openspeech.bytedance.com/api/v3/realtime/dialogue") {
            DoubaoRealtimeConfig.DEFAULT_WS_URL
        } else {
            savedUrl
        }
        return DoubaoRealtimeConfig(
            wsUrl = resolvedUrl,
            apiKey = p.getString("api_key", "") ?: "",
            model = p.getString("model", DoubaoRealtimeConfig.DEFAULT_MODEL)
                ?.takeIf { it.isNotBlank() } ?: DoubaoRealtimeConfig.DEFAULT_MODEL,
            speaker = p.getString("speaker", DoubaoRealtimeConfig.DEFAULT_SPEAKER)
                ?.takeIf { it.isNotBlank() } ?: DoubaoRealtimeConfig.DEFAULT_SPEAKER,
            hardwareAecEnabled = p.getBoolean("hw_aec", true),
            voiceCommPlayback = p.getBoolean("voice_comm_playback", false),
            enableMusic = p.getBoolean("enable_music", false),
            enableLoudnessNorm = p.getBoolean("enable_loudness_norm", true),
            systemRole = p.getString("system_role", null)?.takeIf { it.isNotBlank() }
                ?: "你是星越L车载语音助手Binz，请用自然简短、亲切的口语中文回复驾驶员。"
        )
    }

    fun save(context: Context, cfg: DoubaoRealtimeConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ws_url", cfg.wsUrl.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_WS_URL })
            .putString("api_key", cfg.apiKey.trim())
            .putString("model", cfg.model.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_MODEL })
            .putString("speaker", cfg.speaker.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_SPEAKER })
            .putBoolean("hw_aec", cfg.hardwareAecEnabled)
            .putBoolean("voice_comm_playback", cfg.voiceCommPlayback)
            .putBoolean("enable_music", cfg.enableMusic)
            .putBoolean("enable_loudness_norm", cfg.enableLoudnessNorm)
            .putString("system_role", cfg.systemRole.trim().ifBlank { "你是星越L车载语音助手Binz，请用自然简短、亲切的口语中文回复驾驶员。" })
            .apply()
    }
}

enum class RealtimeCallState {
    IDLE, CONNECTING, ACTIVE, ERROR
}

/**
 * 豆包端到端实时语音大模型（官方 V3 JSON Duplex 全双工协议）客户端。
 * 零额外第三方依赖：基于 JDK SSLSocket 实现 RFC-6455 JSON 文本帧 WebSocket + AudioRecord/AudioTrack 独立播放队列。
 */
class DoubaoRealtimeVoiceClient(
    private val onStateChange: (RealtimeCallState, String) -> Unit,
    private val onUserTranscript: (String) -> Unit,
    private val onAssistantText: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private val sessionReady = AtomicBoolean(false)
    private val eventSeq = AtomicInteger(0)
    private val audioBytesReceived = AtomicLong(0L)
    private val playQueue = LinkedBlockingQueue<ByteArray>(400)
    private val writeLock = Any()
    private val rng = SecureRandom()

    @Volatile private var socket: SSLSocket? = null
    @Volatile private var outStream: OutputStream? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var audioManager: AudioManager? = null
    @Volatile private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    @Volatile private var prevSpeakerOn: Boolean = false
    @Volatile private var audioModeChanged: Boolean = false
    @Volatile private var activeCfg: DoubaoRealtimeConfig = DoubaoRealtimeConfig()
    @Volatile private var currentSessionId: String = ""

    private fun nextEventId(): String = "event_${eventSeq.incrementAndGet()}"

    private fun postState(state: RealtimeCallState, hint: String) {
        mainHandler.post { onStateChange(state, hint) }
    }

    private fun postError(msg: String) {
        mainHandler.post { onError(msg) }
    }

    fun start(cfg: DoubaoRealtimeConfig, context: Context? = null) {
        if (running.getAndSet(true)) return
        sessionReady.set(false)
        eventSeq.set(0)
        audioBytesReceived.set(0L)
        playQueue.clear()
        activeCfg = cfg
        audioManager = context?.applicationContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        currentSessionId = UUID.randomUUID().toString()
        postState(RealtimeCallState.CONNECTING, "正在连接豆包实时语音...")

        thread(name = "doubao-rt-main") {
            try {
                val uri = URI(cfg.wsUrl.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_WS_URL })
                val host = uri.host ?: throw IllegalArgumentException("WebSocket 地址无效")
                val port = if (uri.port > 0) uri.port else 443
                val path = (uri.rawPath?.takeIf { it.isNotBlank() } ?: "/") +
                    (uri.rawQuery?.let { "?$it" } ?: "")

                val sslSocket = SSLSocketFactory.getDefault().createSocket(host, port) as SSLSocket
                sslSocket.soTimeout = 30000
                socket = sslSocket
                val out = sslSocket.outputStream
                val input = DataInputStream(BufferedInputStream(sslSocket.inputStream, 32768))
                outStream = out

                // 1. RFC-6455 WebSocket 握手（官方 Duplex 使用 X-Api-Key）
                val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
                val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
                val req = buildString {
                    append("GET $path HTTP/1.1\r\n")
                    append("Host: $host:$port\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Key: $wsKey\r\n")
                    append("Sec-WebSocket-Version: 13\r\n")
                    append("X-Api-Key: ${cfg.apiKey.trim()}\r\n")
                    append("\r\n")
                }
                out.write(req.toByteArray(Charsets.UTF_8))
                out.flush()

                val statusLine = readHttpLine(input)
                var logId = ""
                var contentLen = 0
                while (true) {
                    val line = readHttpLine(input)
                    if (line.isEmpty()) break
                    val lower = line.lowercase()
                    if (lower.startsWith("x-tt-logid:")) logId = line.substringAfter(":").trim()
                    if (lower.startsWith("content-length:")) contentLen = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
                if (!statusLine.contains("101")) {
                    val extra = if (contentLen in 1..2048) {
                        val b = ByteArray(contentLen)
                        runCatching { input.readFully(b); String(b, Charsets.UTF_8).trim() }.getOrDefault("")
                    } else ""
                    val detail = listOf(statusLine, if (logId.isNotBlank()) "logid=$logId" else "", extra)
                        .filter { it.isNotBlank() }.joinToString(" | ")
                    throw IllegalStateException("握手失败：$detail")
                }

                // 2. 配置外放路由 + 初始化 24kHz 单声道 16bit PCM 播放线程（与接收线程解耦）
                applyAudioRouting()
                initAudioTrack()
                thread(name = "doubao-rt-play") { runPlayLoop() }

                // 3. 发送官方 session.create
                val createEvent = JSONObject().apply {
                    put("type", "session.create")
                    put("event_id", nextEventId())
                    put("session", JSONObject().apply {
                        put("id", currentSessionId)
                        put("model", cfg.model.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_MODEL })
                        put("instructions", cfg.systemRole)
                        put("audio", JSONObject().apply {
                            put("input", JSONObject().apply {
                                put("format", JSONObject().apply {
                                    put("type", "pcm")
                                    put("rate", INPUT_SAMPLE_RATE)
                                })
                            })
                            put("output", JSONObject().apply {
                                put("format", JSONObject().apply {
                                    put("type", "pcm_s16le")
                                    put("rate", OUTPUT_SAMPLE_RATE)
                                })
                                put("voice", cfg.speaker.trim().ifBlank { DoubaoRealtimeConfig.DEFAULT_SPEAKER })
                            })
                        })
                    })
                    put("extension", JSONObject().apply {
                        put("asr", JSONObject().apply { put("extra", JSONObject()) })
                        put("tts", JSONObject().apply { put("extra", JSONObject()) })
                        put("dialog", JSONObject().apply {
                            put("extra", JSONObject().apply {
                                put("enable_loudness_norm", cfg.enableLoudnessNorm)
                                put("enable_music", cfg.enableMusic)
                            })
                        })
                    })
                }
                sendJson(createEvent)

                // 4. 读取下行 JSON 事件循环（非阻塞）
                val textBuffer = StringBuilder()
                val fragBuffer = ByteArrayOutputStream()
                var fragOpcode = 0

                while (running.get()) {
                    val frame = readWsFrame(input) ?: break
                    when (frame.opcode) {
                        0x8 -> break // Close
                        0x9 -> sendControlFrame(0xA, frame.payload) // Ping -> Pong
                        0xA -> continue // Pong
                        0x1, 0x2, 0x0 -> {
                            val data: ByteArray
                            val effectiveOp: Int
                            if (frame.opcode == 0x0) {
                                fragBuffer.write(frame.payload)
                                if (!frame.fin) continue
                                data = fragBuffer.toByteArray()
                                effectiveOp = fragOpcode
                                fragBuffer.reset()
                                fragOpcode = 0
                            } else if (!frame.fin) {
                                fragOpcode = frame.opcode
                                fragBuffer.reset()
                                fragBuffer.write(frame.payload)
                                continue
                            } else {
                                data = frame.payload
                                effectiveOp = frame.opcode
                            }

                            if (effectiveOp == 0x1 || effectiveOp == 0x2) {
                                val jsonStr = String(data, Charsets.UTF_8)
                                val shouldExit = handleServerEvent(jsonStr, textBuffer)
                                if (shouldExit) break
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                if (running.get()) {
                    val msg = e.message ?: e.javaClass.simpleName
                    postError("实时语音异常：$msg")
                    postState(RealtimeCallState.ERROR, "连接断开")
                }
            } finally {
                cleanupResources()
                val wasRunning = running.getAndSet(false)
                sessionReady.set(false)
                if (wasRunning) {
                    postState(RealtimeCallState.IDLE, "待机中")
                }
            }
        }
    }

    fun stop() {
        val wasRunning = running.getAndSet(false)
        sessionReady.set(false)
        playQueue.clear()
        if (!wasRunning) return
        thread(name = "doubao-rt-stop") {
            try {
                if (outStream != null) {
                    val closeEvent = JSONObject().apply {
                        put("type", "session.close")
                        put("event_id", nextEventId())
                    }
                    sendJson(closeEvent)
                    sendControlFrame(0x8, ByteArray(0))
                }
            } catch (_: Throwable) {
            } finally {
                cleanupResources()
                postState(RealtimeCallState.IDLE, "已挂断")
            }
        }
    }

    private fun sendGreeting() {
        runCatching {
            val speechId = UUID.randomUUID().toString()
            sendJson(JSONObject().apply {
                put("type", "speech_text_buffer.append")
                put("event_id", nextEventId())
                put("speech_id", speechId)
                put("text", "你好，我是Binz，")
            })
            sendJson(JSONObject().apply {
                put("type", "speech_text_buffer.commit")
                put("event_id", nextEventId())
                put("speech_id", speechId)
                put("text", "可以开始说话了。")
            })
        }
    }

    private fun handleServerEvent(jsonStr: String, assistantBuf: StringBuilder): Boolean {
        val obj = try {
            JSONObject(jsonStr)
        } catch (_: Throwable) {
            return false
        }
        when (obj.optString("type")) {
            "session.created" -> {
                if (!sessionReady.getAndSet(true)) {
                    postState(RealtimeCallState.ACTIVE, "已接通 · 正在开场...")
                    sendGreeting()
                    thread(name = "doubao-rt-mic") { runMicLoop() }
                }
            }
            "session.closed" -> return true
            "conversation.item.input_audio_transcription.started" -> {
                // 非阻塞打断：只清空待播队列，不反复 pause/flush 防止 AudioTrack 卡静音
                playQueue.clear()
                postState(RealtimeCallState.ACTIVE, "正在听你说话...")
            }
            "conversation.item.input_audio_transcription.completed" -> {
                val transcript = obj.optString("transcript").ifBlank { obj.optString("text") }.trim()
                if (transcript.isNotEmpty()) {
                    mainHandler.post { onUserTranscript(transcript) }
                }
                postState(RealtimeCallState.ACTIVE, "思考回复中...")
            }
            "response.output_text.delta" -> {
                val delta = obj.optString("delta")
                if (delta.isNotEmpty()) assistantBuf.append(delta)
            }
            "response.output_text.done" -> {
                val finalText = obj.optString("text").ifBlank { assistantBuf.toString() }.trim()
                assistantBuf.setLength(0)
                if (finalText.isNotEmpty()) {
                    mainHandler.post { onAssistantText(finalText) }
                }
            }
            "response.output_audio.started" -> {
                postState(RealtimeCallState.ACTIVE, "正在播报语音回复...")
            }
            "response.output_audio.delta" -> {
                val b64 = obj.optString("delta")
                if (b64.isNotEmpty()) {
                    try {
                        val pcm = Base64.decode(b64, Base64.DEFAULT)
                        if (pcm.isNotEmpty()) {
                            val total = audioBytesReceived.addAndGet(pcm.size.toLong())
                            if (total == pcm.size.toLong()) {
                                postState(RealtimeCallState.ACTIVE, "已收到语音流，正在播放...")
                            }
                            if (!playQueue.offer(pcm)) {
                                playQueue.poll()
                                playQueue.offer(pcm)
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            "response.output_audio.done" -> {
                postState(RealtimeCallState.ACTIVE, "实时通话中 · 边说边听")
            }
            "error" -> {
                val errObj = obj.optJSONObject("error")
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message").takeIf { it.isNotBlank() }
                    ?: obj.opt("error")?.toString()
                    ?: "服务端返回错误"
                postError("豆包实时语音错误：$errMsg")
                return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun applyAudioRouting() {
        val am = audioManager ?: return
        runCatching {
            if (activeCfg.voiceCommPlayback) {
                prevAudioMode = am.mode
                prevSpeakerOn = am.isSpeakerphoneOn
                audioModeChanged = true
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = true
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreAudioRouting() {
        val am = audioManager ?: return
        if (!audioModeChanged) return
        audioModeChanged = false
        runCatching {
            am.isSpeakerphoneOn = prevSpeakerOn
            am.mode = prevAudioMode
        }
    }

    @SuppressLint("MissingPermission")
    private fun runMicLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(MIC_CHUNK_BYTES * 2)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (e: Throwable) {
            postError("麦克风初始化失败：${e.message}")
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            postError("麦克风不可用，请检查录音权限")
            return
        }
        audioRecord = rec
        if (activeCfg.hardwareAecEnabled) {
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                }
            }
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
                }
            }
        }
        val buf = ByteArray(MIC_CHUNK_BYTES)
        try {
            rec.startRecording()
            while (running.get() && sessionReady.get()) {
                val n = rec.read(buf, 0, buf.size)
                val evenLen = n and 1.inv()
                if (evenLen > 0) {
                    val b64 = Base64.encodeToString(buf, 0, evenLen, Base64.NO_WRAP)
                    val ev = JSONObject().apply {
                        put("type", "input_audio_buffer.append")
                        put("audio", b64)
                    }
                    sendJson(ev)
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { rec.stop() }
            runCatching { rec.release() }
            if (audioRecord === rec) audioRecord = null
        }
    }

    private fun initAudioTrack() {
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(OUTPUT_SAMPLE_RATE / 4 * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (activeCfg.voiceCommPlayback) AudioAttributes.USAGE_VOICE_COMMUNICATION
                        else AudioAttributes.USAGE_MEDIA
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        audioTrack = track
    }

    private fun runPlayLoop() {
        while (running.get()) {
            val pcm = try {
                playQueue.poll(120, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue
            val track = audioTrack ?: continue
            try {
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                track.write(pcm, 0, pcm.size)
            } catch (_: Throwable) {
            }
        }
    }

    private fun cleanupResources() {
        playQueue.clear()
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null
        restoreAudioRouting()
        runCatching { socket?.close() }
        socket = null
        outStream = null
    }

    private fun sendJson(obj: JSONObject) {
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        sendWsFrame(opcode = 0x1, payload = bytes)
    }

    private fun sendControlFrame(opcode: Int, payload: ByteArray) {
        sendWsFrame(opcode = opcode, payload = payload)
    }

    private fun sendWsFrame(opcode: Int, payload: ByteArray) {
        val out = outStream ?: return
        val mask = ByteArray(4).also { rng.nextBytes(it) }
        val len = payload.size
        synchronized(writeLock) {
            out.write(0x80 or (opcode and 0x0F))
            when {
                len < 126 -> out.write(0x80 or len)
                len < 65536 -> {
                    out.write(0x80 or 126)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(0x80 or 127)
                    val l = len.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((l shr shift) and 0xFF).toInt())
                    }
                }
            }
            out.write(mask)
            val masked = ByteArray(len)
            for (i in 0 until len) {
                masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            out.write(masked)
            out.flush()
        }
    }

    private class WsFrame(val fin: Boolean, val opcode: Int, val payload: ByteArray)

    private fun readWsFrame(input: DataInputStream): WsFrame? {
        val b0 = input.read()
        if (b0 < 0) return null
        val b1 = input.read()
        if (b1 < 0) return null
        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var payloadLen = (b1 and 0x7F).toLong()
        if (payloadLen == 126L) {
            payloadLen = input.readUnsignedShort().toLong()
        } else if (payloadLen == 127L) {
            payloadLen = input.readLong()
        }
        val maskKey = if (masked) ByteArray(4).also { input.readFully(it) } else null
        val payload = ByteArray(payloadLen.toInt())
        if (payload.isNotEmpty()) {
            input.readFully(payload)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }
        }
        return WsFrame(fin, opcode, payload)
    }

    private fun readHttpLine(input: DataInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    companion object {
        private const val INPUT_SAMPLE_RATE = 16000
        private const val OUTPUT_SAMPLE_RATE = 24000
        private const val MIC_CHUNK_BYTES = 640
    }
}

/**
 * V15.87 全局实时通话管理器（进程级单例）：
 * 切换首页看板 / 实时监控 / 仪表投射 / 车控开关等其他页面时不再挂断通话。
 */
object DoubaoRealtimeCallManager {
    private val _callState = MutableStateFlow(RealtimeCallState.IDLE)
    val callState: StateFlow<RealtimeCallState> = _callState.asStateFlow()

    private val _statusHint = MutableStateFlow("待机中")
    val statusHint: StateFlow<String> = _statusHint.asStateFlow()

    @Volatile private var appContextRef: Context? = null
    @Volatile private var uiOnUserTranscript: ((String) -> Unit)? = null
    @Volatile private var uiOnAssistantText: ((String) -> Unit)? = null
    @Volatile private var uiOnError: ((String) -> Unit)? = null

    val isActive: Boolean
        get() = _callState.value == RealtimeCallState.CONNECTING || _callState.value == RealtimeCallState.ACTIVE

    private val client = DoubaoRealtimeVoiceClient(
        onStateChange = { state, hint ->
            val wasActive = isActive
            _callState.value = state
            if (wasActive != isActive) {
                val music = com.xingyuel.cockpit.music.UnifiedMusicController
                if (isActive) music.onVoiceCallStarted() else music.onVoiceCallEnded()
            }
            _statusHint.value = hint
        },
        onUserTranscript = { txt ->
            if (txt.isNotBlank()) {
                val handled = AiVoiceSessionManager.dispatchGlobalIntentIfMatched(txt)
                val uiCb = uiOnUserTranscript
                if (uiCb != null) {
                    uiCb.invoke(txt)
                } else {
                    val ctx = appContextRef
                    val msg = AiChatMessage(
                        id = System.currentTimeMillis(),
                        isUser = true,
                        content = txt,
                        actionNote = if (handled) "已执行语音指令" else null
                    )
                    if (ctx != null) AiVoiceSessionManager.appendMessage(ctx, msg)
                    else AiVoiceSessionManager.appendMessageIfLoaded(msg)
                }
            }
        },
        onAssistantText = { txt ->
            if (txt.isNotBlank()) {
                val uiCb = uiOnAssistantText
                if (uiCb != null) {
                    uiCb.invoke(txt)
                } else {
                    val ctx = appContextRef
                    val msg = AiChatMessage(
                        id = System.currentTimeMillis() + 1L,
                        isUser = false,
                        content = txt
                    )
                    if (ctx != null) AiVoiceSessionManager.appendMessage(ctx, msg)
                    else AiVoiceSessionManager.appendMessageIfLoaded(msg)
                }
            }
        },
        onError = { err -> uiOnError?.invoke(err) }
    )

    fun bindUiCallbacks(
        onUserTranscript: (String) -> Unit,
        onAssistantText: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        uiOnUserTranscript = onUserTranscript
        uiOnAssistantText = onAssistantText
        uiOnError = onError
    }

    fun unbindUiCallbacks() {
        uiOnUserTranscript = null
        uiOnAssistantText = null
        uiOnError = null
    }

    fun start(cfg: DoubaoRealtimeConfig, context: Context? = null): Boolean {
        if (context != null) appContextRef = context.applicationContext
        if (!cfg.isConfigured) return false
        client.start(cfg, context)
        return true
    }

    fun stop() {
        client.stop()
    }
}
