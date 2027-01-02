package com.xingyuel.cockpit.link

import android.os.SystemClock
import com.xingyuel.cockpit.car.CarProperties as Prop
import com.xingyuel.cockpit.car.VehicleBridge
import com.xingyuel.cockpit.music.UnifiedMusicController as Player
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 临时会话仅保存在内存。遥控和普通车况、文件传输不共用报文。 */
object CabinRemote {
    private const val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seen = mutableSetOf<String>()
    val code = MutableStateFlow("")
    val status = MutableStateFlow("")
    val verified = MutableStateFlow(false)
    val feedback = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    @Volatile var bridge: VehicleBridge? = null
    @Volatile private var expiry = 0L
    @Volatile private var reply: CompletableDeferred<String>? = null
    private var timer: Job? = null
    private val executing = java.util.concurrent.atomic.AtomicBoolean()

    @Synchronized fun clear() {
        timer?.cancel()
        code.value = ""
        verified.value = false
        status.value = ""
        expiry = 0L
        reply?.cancel()
        seen.clear()
        feedback.value = ""
    }

    @Synchronized fun pair(input: String = "") {
        val st = CarPhoneLinkManager.state.value
        if (!st.enabled) return
        val key = if (st.role == LinkRole.CAR_SENDER)
            CharArray(16) { alphabet[random.nextInt(alphabet.length)] }.concatToString()
        else input.uppercase().filterNot { it.isWhitespace() || it == '-' }
        if (key.length != 16 || !key.all { it in alphabet }) {
            feedback.value = "请输入车机显示的 16 位配对码"
            return
        }
        clear()
        expiry = SystemClock.elapsedRealtime() + 3600000
        code.value = key
        timer = worker.launch { delay(3600000); if (code.value == key) clear() }
        if (st.role == LinkRole.PHONE_RECEIVER) send("status","")
    }

    private fun crypt(secret: String, text: String, encrypt: Boolean): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val data = if (encrypt) text.toByteArray() else Base64.getDecoder().decode(text)
        val iv = if (encrypt) ByteArray(12).also(random::nextBytes) else data.copyOfRange(0,12)
        val key = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()),"AES")
        cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, key, GCMParameterSpec(128,iv))
        return if (encrypt) Base64.getEncoder().encodeToString(iv + cipher.doFinal(data))
        else String(cipher.doFinal(data,12,data.size-12), Charsets.UTF_8)
    }

    fun send(command: String, value: String, silent: Boolean = false) {
        if (command != "status" && !verified.value) return
        val st = CarPhoneLinkManager.state.value
        val key = code.value
        if (!st.enabled || st.role != LinkRole.PHONE_RECEIVER || key.isEmpty() || !busy.compareAndSet(false,true)) return
        if (!silent) feedback.value = "等待车机回执…"
        worker.launch {
            val pending = CompletableDeferred<String>()
            reply = pending
            try {
                val id = java.util.UUID.randomUUID().toString()
                val packet = crypt(key, "CMD|$id|${System.currentTimeMillis()}|$command|$value", true)
                val wifi = st.wifiConnected && st.targetIp.isNotBlank()
                val result = if (wifi) {
                    val conn = URL("http://${st.targetIp}:${st.httpPort}/api/control").openConnection() as HttpURLConnection
                    try {
                        conn.instanceFollowRedirects = false
                        conn.requestMethod = "POST"
                        conn.connectTimeout = 1400
                        conn.readTimeout = 4000
                        conn.doOutput = true
                        conn.setFixedLengthStreamingMode(packet.length)
                        conn.outputStream.use { it.write(packet.toByteArray()) }
                        check(conn.responseCode == 200)
                        conn.inputStream.use {
                            val bytes = ByteArray(conn.contentLength.takeIf { n -> n in 1..4096 } ?: error("length"))
                            java.io.DataInputStream(it).readFully(bytes)
                            String(bytes, Charsets.UTF_8)
                        }
                    } finally { conn.disconnect() }
                } else {
                    check(st.btConnected && CarPhoneLinkManager.writeControl("CTRL:$packet"))
                    withTimeout(5000) { pending.await() }
                }
                val plain = crypt(key,result,false)
                check(plain.startsWith("ACK|$id|"))
                if (code.value == key) {
                    verified.value = true
                    val message = plain.substringAfter("ACK|$id|")
                    if (command == "status") status.value = message
                    if (!silent) feedback.value = (if (wifi) "Wi-Fi · " else "蓝牙 · ") +
                        if (command == "status") "已验证车机" else message
                }
            } catch (_: Exception) {
                if (code.value == key) {
                    if (command == "status") {
                        status.value = ""
                        verified.value = false
                    }
                    feedback.value = "未收到确认 · 检查连接、配对码和两端时间，请勿重复点击"
                }
            } finally {
                reply = null
                busy.value = false
            }
        }
    }

    fun bluetooth(line: String) {
        if (line.startsWith("ACK:")) reply?.complete(line.removePrefix("ACK:"))
        else worker.launch {
            handle(line.removePrefix("CTRL:"))?.let { CarPhoneLinkManager.writeControl("ACK:$it") }
        }
    }

    private fun armed(key: String): Boolean {
        val st = CarPhoneLinkManager.state.value
        return st.enabled && st.role == LinkRole.CAR_SENDER && key.isNotBlank() &&
            code.value == key && SystemClock.elapsedRealtime() < expiry
    }

    fun handle(packet: String): String? {
        val key = code.value
        if (!armed(key) || packet.length !in 40..1024 || !executing.compareAndSet(false,true)) return null
        try {
            val parts = runCatching { crypt(key,packet,false) }.getOrNull()?.split('|') ?: return null
            if (parts.size != 5 || parts[0] != "CMD") return null
            val id = parts[1]
            val time = parts[2].toLongOrNull() ?: return null
            val now = System.currentTimeMillis()
            synchronized(this) {
                if (!armed(key) || time !in (now-30000)..(now+30000) || seen.size >= 4096 || !seen.add(id)) return null
            }
            val message = runCatching { execute(parts[3],parts[4]) }.getOrDefault("车机接口异常")
            if (!armed(key)) return null
            feedback.value = message
            return crypt(key,"ACK|$id|$message",true)
        } finally { executing.set(false) }
    }

    private fun execute(cmd: String, value: String): String {
        val car = bridge ?: return "车机界面未就绪"
        if (cmd in listOf("prev","toggle","next")) {
            val key = when (cmd) {
                "prev" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            val state = Player.state.value
            if (!state.externalSelected && state.currentTrack == null) return "请先在车机选曲"
            if (!Player.routeExternalKey(key)) when (cmd) {
                "prev" -> Player.playPrev()
                "next" -> Player.playNext()
                else -> Player.togglePlayPause()
            }
            return "已转交播放器"
        }
        if (cmd == "status") {
            val song = Player.state.value.let { if (it.externalSelected) it.selectedExternalLabel else it.currentTrack?.title }
            val h = if (car.isConnected) car.readHvacLiveState() else null
            fun seat(area: Int): String {
                val heat = car.getSeatLevelForRemote(Prop.SEAT_HEATING,area)
                val vent = car.getSeatLevelForRemote(Prop.SEAT_VENTILATION,area)
                return "热${if (heat < 0) "—" else heat} / 风${if (vent < 0) "—" else vent}"
            }
            val seats = if (h == null) "" else "\n座椅  主驾 ${seat(Prop.AREA_SEAT_DRIVER)}   副驾 ${seat(Prop.AREA_SEAT_PASSENGER)}"
            return (if (h == null) "已配对 · 车辆接口未连接" else
                "主驾 ${h.driverTempC ?: "—"}°  副驾 ${h.passTempC ?: "—"}°  风量 ${h.fanLevel ?: "—"}") +
                seats + (song?.let { "\n音乐  ${it.take(32)}" } ?: "")
        }
        if (!car.isConnected) return "车辆接口未连接"
        val n = value.toIntOrNull() ?: return "无效数值"
        val ok = when {
            cmd == "power" && n in 0..1 -> car.setHvacPower(n == 1).first
            cmd == "ac" && n in 0..1 -> car.setHvacExact(Prop.HVAC_FUNC_AC,n).first
            cmd == "fan" && n in 1..9 -> car.setHvacFanLevel(n).first
            cmd in listOf("tempD","tempP") && n in 32..60 ->
                car.setHvacTemp(if (cmd == "tempD") Prop.AREA_SEAT_DRIVER else Prop.AREA_SEAT_PASSENGER,n/2f).first
            cmd in listOf("heatD","ventD","heatP","ventP") && n in 0..3 -> {
                val area = if (cmd.endsWith("D")) Prop.AREA_SEAT_DRIVER else Prop.AREA_SEAT_PASSENGER
                val heat = cmd.startsWith("heat")
                val other = if (heat) Prop.SEAT_VENTILATION else Prop.SEAT_HEATING
                val target = if (heat) Prop.SEAT_HEATING else Prop.SEAT_VENTILATION
                if (n > 0 && car.getSeatLevelForRemote(other,area) > 0 && !car.setSeatLevel(other,area,0))
                    return "无法关闭互斥挡位"
                car.setSeatLevel(target,area,n)
            }
            else -> return "不支持的指令或范围"
        }
        return if (ok) "车机接口已接受 · 请核对实际状态" else "车机接口未接受指令"
    }
}
