package com.xingyuel.cockpit.adb

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

data class AdbExecResult(
    val ok: Boolean,
    val output: String
)

/**
 * 纯 Kotlin 本机无线 ADB 自连引擎（连接 127.0.0.1:5555）。
 * - 车机工程模式开启无线 ADB 后，无需电脑或 Root，App 内部直连本机 adbd
 * - 自动生成并持久化 2048-bit RSA 密钥，车机弹窗点一次“始终允许”后永久免授权
 * - 用于解锁全局系统亮度、系统级音乐方控按键、修复 WiFi 感叹号、工程模式、禁 OTA、多 App 自启等
 */
class LocalAdbClient(context: Context) {
    private val appCtx = context.applicationContext
    private val ioLock = Any()

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: OutputStream? = null
    private var nextLocalId: Int = 1

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var statusText: String = "未连接（需车机开启无线 ADB）"
        private set

    companion object {
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257

        private const val ADB_VERSION = 0x01000000
        private const val MAX_DATA = 256 * 1024

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private val SHA1_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
        )
    }

    suspend fun connect(host: String = "127.0.0.1", port: Int = 5555): Boolean = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            closeLocked()
            try {
                statusText = "正在连接 $host:$port..."
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 2500)
                s.soTimeout = 12000
                socket = s
                input = DataInputStream(s.getInputStream())
                output = s.getOutputStream()

                val keyPair = loadOrCreateKeyPair()
                val banner = "host::features=shell_v2,cmd\u0000".toByteArray(Charsets.UTF_8)
                writePacketLocked(A_CNXN, ADB_VERSION, MAX_DATA, banner)

                var sentSignature = false
                for (attempt in 0 until 6) {
                    val pkt = readPacketLocked() ?: break
                    when (pkt.cmd) {
                        A_CNXN -> {
                            isConnected = true
                            statusText = "本机 ADB 已连接"
                            return@withContext true
                        }
                        A_AUTH -> {
                            if (pkt.arg0 == AUTH_TOKEN) {
                                if (!sentSignature) {
                                    val sig = signToken(keyPair, pkt.payload)
                                    writePacketLocked(A_AUTH, AUTH_SIGNATURE, 0, sig)
                                    sentSignature = true
                                } else {
                                    statusText = "请在弹窗点「允许调试」..."
                                    val pubBytes = encodeAdbPublicKey(keyPair.public as RSAPublicKey)
                                    writePacketLocked(A_AUTH, AUTH_RSAPUBLICKEY, 0, pubBytes)
                                }
                            }
                        }
                    }
                }
                closeLocked()
                statusText = "连接超时（请确认无线 ADB 已开）"
                false
            } catch (e: Throwable) {
                closeLocked()
                statusText = "未连上本机 ADB（5555端口未开）"
                false
            }
        }
    }

    fun disconnect() {
        synchronized(ioLock) {
            closeLocked()
            statusText = "已断开本机 ADB"
        }
    }

    suspend fun execShell(command: String): AdbExecResult = withContext(Dispatchers.IO) {
        synchronized(ioLock) {
            if (!isConnected || socket == null || socket?.isClosed == true) {
                return@withContext AdbExecResult(false, "ADB 未连接")
            }
            try {
                val localId = nextLocalId++
                val dest = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
                writePacketLocked(A_OPEN, localId, 0, dest)

                val outBuf = ByteArrayOutputStream()
                var remoteId = 0
                val deadline = System.currentTimeMillis() + 6000L

                while (System.currentTimeMillis() < deadline) {
                    val pkt = readPacketLocked() ?: break
                    when (pkt.cmd) {
                        A_OKAY -> {
                            if (pkt.arg1 == localId) remoteId = pkt.arg0
                        }
                        A_WRTE -> {
                            if (pkt.arg1 == localId) {
                                remoteId = pkt.arg0
                                outBuf.write(pkt.payload)
                                writePacketLocked(A_OKAY, localId, remoteId, ByteArray(0))
                            }
                        }
                        A_CLSE -> {
                            if (pkt.arg1 == localId) {
                                if (remoteId != 0) {
                                    runCatching { writePacketLocked(A_CLSE, localId, remoteId, ByteArray(0)) }
                                }
                                break
                            }
                        }
                    }
                }
                AdbExecResult(true, outBuf.toString("UTF-8").trim())
            } catch (e: Throwable) {
                closeLocked()
                statusText = "ADB 连接已断开"
                AdbExecResult(false, e.message ?: "执行失败")
            }
        }
    }

    // ───── 车机高频 ADB 指令封装 ─────

    suspend fun setSystemBrightness(level0to255: Int): Boolean {
        val v = level0to255.coerceIn(10, 255)
        val cmd = listOf(
            "settings put system screen_brightness_mode 0",
            "settings put system screen_brightness $v",
            "settings put system screen_brightness_for_vr $v 2>/dev/null || true",
            "settings put global screen_brightness $v 2>/dev/null || true",
            "settings put system dim_brightness $v 2>/dev/null || true"
        ).joinToString(" && ")
        val r = execShell(cmd)
        return r.ok
    }

    suspend fun sendKeyEvent(keyCode: Int): Boolean {
        val r = execShell("input keyevent $keyCode")
        return r.ok
    }

    suspend fun fixWifiCaptivePortal(fix: Boolean): Boolean {
        val cmd = if (fix) {
            "settings put global captive_portal_detection_enabled 0 && settings put global captive_portal_mode 0"
        } else {
            "settings put global captive_portal_detection_enabled 1 && settings put global captive_portal_mode 1"
        }
        return execShell(cmd).ok
    }

    suspend fun openDeveloperSettings(): Boolean {
        return execShell("am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS").ok
    }

    suspend fun openEngineeringMode(): Boolean {
        val candidates = listOf(
            "com.ecarx.engineeringmodel/.MainActivity",
            "com.ecarx.engineeringmodel/.EngineeringActivity",
            "ecarx.debugtools/.tbox.tBoxActMain",
            "ecarx.debugtools/.MainActivity",
            "com.ecarx.engineer/.MainActivity",
            "com.geely.engineer/.MainActivity",
            "com.ecarx.engmode/.MainActivity",
            "com.geely.engineeringmode/.MainActivity",
            "com.ecarx.debug/.MainActivity",
            "com.android.settings/.DevelopmentSettings"
        )
        for (comp in candidates) {
            val r = execShell("am start -n $comp 2>&1")
            if (r.ok && !r.output.contains("Error", ignoreCase = true) && !r.output.contains("does not exist", ignoreCase = true) && !r.output.contains("Exception", ignoreCase = true)) {
                return true
            }
        }
        for (pkg in listOf("com.ecarx.engineeringmodel", "ecarx.debugtools", "com.ecarx.engineer", "com.geely.engineer")) {
            val r = execShell("monkey -p $pkg -c android.intent.category.LAUNCHER 1 2>&1")
            if (r.ok && r.output.contains("Events injected", ignoreCase = true)) return true
        }
        return false
    }

    suspend fun grantOverlayPermission(pkg: String): Boolean {
        execShell("appops set --user 0 $pkg SYSTEM_ALERT_WINDOW allow 2>/dev/null || true")
        execShell("cmd appops set --user 0 $pkg SYSTEM_ALERT_WINDOW allow 2>/dev/null || true")
        execShell("pm grant $pkg android.permission.SYSTEM_ALERT_WINDOW 2>/dev/null || true")
        return execShell("appops set $pkg SYSTEM_ALERT_WINDOW allow").ok
    }

    suspend fun grantWriteSettings(pkg: String): Boolean {
        execShell("appops set --user 0 $pkg WRITE_SETTINGS allow 2>/dev/null || true")
        execShell("cmd appops set --user 0 $pkg WRITE_SETTINGS allow 2>/dev/null || true")
        return execShell("appops set $pkg WRITE_SETTINGS allow").ok
    }

    suspend fun grantAccessibilityService(pkg: String, serviceClass: String): Boolean {
        val full = "$pkg/$serviceClass"
        val cur = execShell("settings get secure enabled_accessibility_services").output.trim()
        val next = when {
            cur.isBlank() || cur == "null" -> full
            cur.contains(full) -> cur
            else -> "$cur:$full"
        }
        return execShell("settings put secure enabled_accessibility_services '$next' && settings put secure accessibility_enabled 1").ok
    }

    suspend fun grantNotificationListener(pkg: String, serviceClass: String): Boolean {
        val full = "$pkg/$serviceClass"
        execShell("cmd notification allow_listener $full 2>/dev/null || true")
        val cur = execShell("settings get secure enabled_notification_listeners").output.trim()
        val next = when {
            cur.isBlank() || cur == "null" -> full
            cur.contains(full) -> cur
            else -> "$cur:$full"
        }
        return execShell("settings put secure enabled_notification_listeners '$next'").ok
    }

    suspend fun setDefaultHomeActivity(pkg: String, activityClass: String): Boolean {
        val r = execShell("cmd package set-home-activity $pkg/$activityClass 2>&1")
        return r.ok && !r.output.contains("Error", ignoreCase = true) && !r.output.contains("Exception", ignoreCase = true)
    }

    suspend fun launchAppInBackground(pkg: String, returnPkg: String): Boolean {
        // 先后台启动目标播放器，再立刻把 Binz小助手 切回前台避免打扰驾驶
        val ok = execShell("monkey -p $pkg -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 && sleep 0.6 && am start -n $returnPkg/.MainActivity >/dev/null 2>&1").ok
        return ok
    }

    suspend fun forceShowToastOrCheckEng(): String {
        val r = execShell("pm list packages | grep -iE 'engineer|engmode|debug|ecarx.*set|geely.*set'")
        return if (r.ok && r.output.isNotBlank()) r.output else "未发现可匹配的工程模式包名"
    }

    suspend fun setOtaEnabled(enabled: Boolean): Boolean {
        val action = if (enabled) "enable" else "disable-user --user 0"
        // 常见吉利/亿咖通 OTA 更新服务包名（不存在的会自动忽略不报错）
        val pkgs = listOf("com.ecarx.ota", "com.geely.ota", "com.ecarx.fota")
        val cmd = pkgs.joinToString("; ") { "pm $action $it 2>/dev/null || true" }
        return execShell(cmd).ok
    }

    suspend fun isProcessRunning(pkg: String): Boolean {
        val r = execShell("pidof $pkg")
        return r.ok && r.output.isNotBlank()
    }

    suspend fun launchAppViaAdb(pkg: String): Boolean {
        return execShell("monkey -p $pkg -c android.intent.category.LAUNCHER 1").ok
    }

    suspend fun setWifiEnabled(enabled: Boolean): Boolean {
        return execShell(if (enabled) "svc wifi enable" else "svc wifi disable").ok
    }

    suspend fun setSystemNightMode(mode: String): Boolean {
        // mode: "yes" | "no" | "auto"
        return execShell("cmd uimode night $mode").ok
    }

    suspend fun goHome(): Boolean {
        return execShell("input keyevent 3").ok
    }

    // ───── 底层 ADB 协议收发与 RSA 密钥管理 ─────

    private data class AdbPacket(val cmd: Int, val arg0: Int, val arg1: Int, val payload: ByteArray)

    private fun writePacketLocked(cmd: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val os = output ?: return
        var sum = 0
        for (b in payload) sum += (b.toInt() and 0xFF)
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd)
            .putInt(arg0)
            .putInt(arg1)
            .putInt(payload.size)
            .putInt(sum)
            .putInt(cmd.inv())
            .array()
        os.write(header)
        if (payload.isNotEmpty()) os.write(payload)
        os.flush()
    }

    private fun readPacketLocked(): AdbPacket? {
        val dis = input ?: return null
        val header = ByteArray(24)
        dis.readFully(header)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val len = bb.int
        bb.int // checksum
        bb.int // magic
        val payload = if (len > 0 && len <= MAX_DATA * 2) {
            ByteArray(len).also { dis.readFully(it) }
        } else {
            ByteArray(0)
        }
        return AdbPacket(cmd, arg0, arg1, payload)
    }

    private fun closeLocked() {
        isConnected = false
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    private fun loadOrCreateKeyPair(): KeyPair {
        val privFile = File(appCtx.filesDir, "adb_key.pkcs8")
        val pubFile = File(appCtx.filesDir, "adb_key.x509")
        if (privFile.exists() && pubFile.exists()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                return KeyPair(pub, priv)
            }
        }
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        runCatching {
            privFile.writeBytes(kp.private.encoded)
            pubFile.writeBytes(kp.public.encoded)
        }
        return kp
    }

    private fun signToken(kp: KeyPair, token: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, kp.private)
        cipher.update(SHA1_PREFIX)
        return cipher.doFinal(token)
    }

    private fun encodeAdbPublicKey(pub: RSAPublicKey): ByteArray {
        val keySizeWords = 64
        val r32 = BigInteger.ZERO.setBit(32)
        var n = pub.modulus
        val r = BigInteger.ZERO.setBit(keySizeWords * 32)
        var rr = r.modPow(BigInteger.valueOf(2), n)
        val rem = n.remainder(r32)
        val n0inv = rem.modInverse(r32).negate().toInt()

        val nWords = IntArray(keySizeWords)
        val rrWords = IntArray(keySizeWords)
        for (i in 0 until keySizeWords) {
            val drRr = rr.divideAndRemainder(r32)
            rr = drRr[0]
            rrWords[i] = drRr[1].toInt()

            val drN = n.divideAndRemainder(r32)
            n = drN[0]
            nWords[i] = drN[1].toInt()
        }

        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(keySizeWords)
        buf.putInt(n0inv)
        for (w in nWords) buf.putInt(w)
        for (w in rrWords) buf.putInt(w)
        buf.putInt(pub.publicExponent.toInt())

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 xingyuel@cockpit\u0000".toByteArray(Charsets.UTF_8)
    }
}
