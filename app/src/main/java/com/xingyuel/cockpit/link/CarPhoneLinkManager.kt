package com.xingyuel.cockpit.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.net.wifi.WifiManager
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class LinkRole(val id: String, val label: String) {
    CAR_SENDER("car", "车机发送端"),
    PHONE_RECEIVER("phone", "手机接收端");

    companion object {
        fun fromId(id: String?): LinkRole = if (id == "phone") PHONE_RECEIVER else CAR_SENDER
    }
}

data class PairedBtItem(
    val name: String,
    val address: String
)

data class TransferLogItem(
    val time: String,
    val direction: String, // "发送" / "接收"
    val channel: String,   // "WiFi" / "蓝牙"
    val fileName: String,
    val sizeText: String,
    val ok: Boolean,
    val note: String = ""
)

data class LinkSyncFields(
    val driving: Boolean = true,
    val tpms: Boolean = true,
    val fuel: Boolean = true,
    val temp: Boolean = true,
    val power: Boolean = true,
    val status: Boolean = true
)

data class ReceivedTelemetryView(
    val timestampMs: Long = 0L,
    val sourceChannel: String = "",
    val speedKmh: Int? = null,
    val rpm: Int? = null,
    val gear: String? = null,
    val tpmsFl: Float? = null,
    val tpmsFr: Float? = null,
    val tpmsRl: Float? = null,
    val tpmsRr: Float? = null,
    val fuelPct: Float? = null,
    val rangeKm: Int? = null,
    val odoKm: Int? = null,
    val indoorC: Float? = null,
    val ambientC: Float? = null,
    val coolantC: Int? = null,
    val voltage: Float? = null,
    val accelPct: Float? = null,
    val brakePct: Float? = null,
    val doorOpen: Boolean? = null,
    val trunkOpen: Boolean? = null
)

data class LinkUiState(
    val enabled: Boolean = false,
    val role: LinkRole = LinkRole.CAR_SENDER,
    val localIp: String = "",
    val httpPort: Int = 8088,
    val targetIp: String = "",
    val wifiListening: Boolean = false,
    val wifiConnected: Boolean = false,
    val btAvailable: Boolean = false,
    val btListening: Boolean = false,
    val btConnected: Boolean = false,
    val btSelectedName: String = "",
    val btSelectedAddress: String = "",
    val btPairedDevices: List<PairedBtItem> = emptyList(),
    val syncFields: LinkSyncFields = LinkSyncFields(),
    val lastSyncTimeMs: Long = 0L,
    val received: ReceivedTelemetryView? = null,
    val transferLogs: List<TransferLogItem> = emptyList(),
    val statusHint: String = "通道已关闭"
) {
    val activeChannelLabel: String?
        get() = when {
            wifiConnected && btConnected -> "WiFi+蓝牙"
            wifiConnected -> "WiFi"
            btConnected -> "蓝牙"
            else -> null
        }

    val isAnyConnected: Boolean
        get() = wifiConnected || btConnected
}

object CarPhoneLinkManager {
    const val HTTP_PORT = 8088
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val PREF_NAME = "xyl_link_prefs"
    private const val MAX_BT_FILE_BYTES = 50L * 1024L * 1024L

    private val _state = MutableStateFlow(LinkUiState())
    val state: StateFlow<LinkUiState> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
    private var appCtx: Context? = null
    private var httpServer: ServerSocket? = null
    private var btServer: BluetoothServerSocket? = null
    @Volatile private var btSocket: BluetoothSocket? = null
    @Volatile private var latestSnapshotProvider: (() -> VehicleSnapshot)? = null
    @Volatile private var lastWifiOkMs: Long = 0L
    @Volatile private var lastBtOkMs: Long = 0L
    @Volatile private var lastTelemetryJsonForWeb: String = "{}"

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)

    fun init(context: Context, snapshotProvider: () -> VehicleSnapshot) {
        appCtx = context.applicationContext
        latestSnapshotProvider = snapshotProvider
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val savedEnabled = prefs.getBoolean("enabled", false)
        val savedRole = LinkRole.fromId(prefs.getString("role", "car"))
        val savedTargetIp = prefs.getString("target_ip", "") ?: ""
        val savedBtName = prefs.getString("bt_name", "") ?: ""
        val savedBtAddr = prefs.getString("bt_addr", "") ?: ""
        val fields = LinkSyncFields(
            driving = prefs.getBoolean("sf_driving", true),
            tpms = prefs.getBoolean("sf_tpms", true),
            fuel = prefs.getBoolean("sf_fuel", true),
            temp = prefs.getBoolean("sf_temp", true),
            power = prefs.getBoolean("sf_power", true),
            status = prefs.getBoolean("sf_status", true)
        )
        _state.value = _state.value.copy(
            enabled = savedEnabled,
            role = savedRole,
            localIp = resolveLocalIp(context),
            targetIp = savedTargetIp,
            btSelectedName = savedBtName,
            btSelectedAddress = savedBtAddr,
            btAvailable = isBluetoothEnabled(),
            btPairedDevices = queryPairedBluetooth(),
            syncFields = fields,
            statusHint = if (savedEnabled) "正在监听通道..." else "通道已关闭"
        )
        if (savedEnabled) {
            startServices()
        }
    }

    fun getInboxDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "transfer_inbox")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun setEnabled(context: Context, enable: Boolean) {
        appCtx = context.applicationContext
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", enable).apply()
        _state.value = _state.value.copy(
            enabled = enable,
            localIp = resolveLocalIp(context),
            btAvailable = isBluetoothEnabled(),
            btPairedDevices = queryPairedBluetooth(),
            statusHint = if (enable) "通道已开启，等待对端连接..." else "通道已关闭"
        )
        if (enable) startServices() else stopServices()
    }

    fun setRole(context: Context, role: LinkRole) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("role", role.id).apply()
        _state.value = _state.value.copy(role = role)
    }

    fun setTargetIp(context: Context, ip: String) {
        val cleaned = ip.trim().removePrefix("http://").removePrefix("https://").substringBefore("/").substringBefore(":")
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("target_ip", cleaned).apply()
        _state.value = _state.value.copy(targetIp = cleaned)
    }

    fun updateSyncFields(context: Context, fields: LinkSyncFields) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("sf_driving", fields.driving)
            .putBoolean("sf_tpms", fields.tpms)
            .putBoolean("sf_fuel", fields.fuel)
            .putBoolean("sf_temp", fields.temp)
            .putBoolean("sf_power", fields.power)
            .putBoolean("sf_status", fields.status)
            .apply()
        _state.value = _state.value.copy(syncFields = fields)
    }

    fun refreshDevices(context: Context) {
        _state.value = _state.value.copy(
            localIp = resolveLocalIp(context),
            btAvailable = isBluetoothEnabled(),
            btPairedDevices = queryPairedBluetooth()
        )
    }

    fun selectBtDevice(context: Context, item: PairedBtItem) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("bt_name", item.name)
            .putString("bt_addr", item.address)
            .apply()
        _state.value = _state.value.copy(
            btSelectedName = item.name,
            btSelectedAddress = item.address
        )
    }

    fun testWifiConnection() {
        val ip = _state.value.targetIp.trim()
        if (ip.isBlank()) {
            _state.value = _state.value.copy(statusHint = "请先输入对端 Wi-Fi IP 地址")
            return
        }
        _state.value = _state.value.copy(statusHint = "正在检测 Wi-Fi 通道 $ip:$HTTP_PORT ...")
        Thread {
            val ok = pingWifi(ip)
            if (ok) {
                lastWifiOkMs = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    wifiConnected = true,
                    statusHint = "Wi-Fi 通道已联通 ($ip)"
                )
            } else {
                _state.value = _state.value.copy(
                    wifiConnected = false,
                    statusHint = "Wi-Fi 通道未响应 ($ip:$HTTP_PORT)"
                )
            }
        }.start()
    }

    @SuppressLint("MissingPermission")
    fun connectBluetooth() {
        val addr = _state.value.btSelectedAddress
        if (addr.isBlank()) {
            _state.value = _state.value.copy(statusHint = "请先选择一个已配对蓝牙设备")
            return
        }
        if (!isBluetoothEnabled()) {
            _state.value = _state.value.copy(statusHint = "蓝牙未开启或未授予权限")
            return
        }
        _state.value = _state.value.copy(statusHint = "正在连接蓝牙 ${_state.value.btSelectedName}...")
        Thread {
            try {
                closeBtSocket()
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: return@Thread
                val device: BluetoothDevice = adapter.getRemoteDevice(addr)
                runCatching { adapter.cancelDiscovery() }
                val sock = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                sock.connect()
                btSocket = sock
                lastBtOkMs = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    btConnected = true,
                    statusHint = "蓝牙通道已连接：${_state.value.btSelectedName}"
                )
                runBtReaderLoop(sock)
            } catch (e: SecurityException) {
                _state.value = _state.value.copy(
                    btConnected = false,
                    statusHint = "缺少蓝牙权限，请在系统设置中授权"
                )
            } catch (e: Exception) {
                closeBtSocket()
                _state.value = _state.value.copy(
                    btConnected = false,
                    statusHint = "蓝牙连接失败：${e.message ?: "请确认对端已开启通道"}"
                )
            }
        }.start()
    }

    fun disconnectBluetooth() {
        closeBtSocket()
        _state.value = _state.value.copy(btConnected = false, statusHint = "已断开蓝牙连接")
    }

    fun sendFile(context: Context, file: File) {
        if (!file.exists() || !file.isFile) {
            appendLog("发送", "-", file.name, "0 B", false, "文件不存在")
            return
        }
        val st = _state.value
        val sizeStr = formatSize(file.length())
        Thread {
            // 优先使用 Wi-Fi 局域网传输
            if (st.wifiConnected && st.targetIp.isNotBlank()) {
                val ok = sendFileWifi(st.targetIp, file)
                if (ok) {
                    appendLog("发送", "WiFi", file.name, sizeStr, true)
                    _state.value = _state.value.copy(statusHint = "已通过 Wi-Fi 发送：${file.name}")
                    return@Thread
                }
            }
            // 兜底使用蓝牙 SPP 传输
            val sock = btSocket
            if (st.btConnected && sock != null && sock.isConnected) {
                if (file.length() > MAX_BT_FILE_BYTES) {
                    appendLog("发送", "蓝牙", file.name, sizeStr, false, "文件大于 50MB，请改用 Wi-Fi")
                    _state.value = _state.value.copy(statusHint = "文件过大，建议连接 Wi-Fi 传输")
                    return@Thread
                }
                val ok = sendFileBt(sock, file)
                appendLog("发送", "蓝牙", file.name, sizeStr, ok, if (ok) "" else "写入失败")
                _state.value = _state.value.copy(
                    statusHint = if (ok) "已通过蓝牙发送：${file.name}" else "蓝牙发送失败"
                )
                return@Thread
            }
            appendLog("发送", "-", file.name, sizeStr, false, "无可用已连接通道")
            _state.value = _state.value.copy(statusHint = "请先连接 Wi-Fi 或蓝牙通道后再发送文件")
        }.start()
    }

    private fun startServices() {
        if (!running.compareAndSet(false, true)) return
        // 1. HTTP 局域网监听服务 (:8088)
        Thread({
            try {
                val ss = ServerSocket(HTTP_PORT)
                httpServer = ss
                _state.value = _state.value.copy(wifiListening = true)
                while (running.get() && !ss.isClosed) {
                    val client = ss.accept()
                    Thread { handleHttpClient(client) }.start()
                }
            } catch (_: Exception) {
            } finally {
                _state.value = _state.value.copy(wifiListening = false)
            }
        }, "BinzLink-HTTP").start()

        // 2. 蓝牙 SPP 服务端监听
        Thread({
            runBtServerLoop()
        }, "BinzLink-BTServer").start()

        // 3. 心跳与选择性车况定时推送线程
        Thread({
            var lastPingMs = 0L
            var lastPushMs = 0L
            while (running.get()) {
                val now = System.currentTimeMillis()
                val st = _state.value

                // 判定通道在线超时（6s 无响应则标记断开）
                val wifiAlive = (now - lastWifiOkMs) < 7000L
                val btAlive = btSocket?.isConnected == true && (now - lastBtOkMs) < 12000L
                if (st.wifiConnected != wifiAlive || st.btConnected != btAlive) {
                    _state.value = _state.value.copy(wifiConnected = wifiAlive, btConnected = btAlive)
                }

                // 每 2.5s 自动探测 Wi-Fi & BT 心跳
                if (now - lastPingMs >= 2500L) {
                    lastPingMs = now
                    if (st.targetIp.isNotBlank()) {
                        if (pingWifi(st.targetIp)) {
                            lastWifiOkMs = System.currentTimeMillis()
                            if (!_state.value.wifiConnected) {
                                _state.value = _state.value.copy(wifiConnected = true)
                            }
                        }
                    }
                    btSocket?.let { s ->
                        if (s.isConnected) {
                            runCatching {
                                synchronized(s) {
                                    s.outputStream.write("PING\n".toByteArray(Charsets.UTF_8))
                                    s.outputStream.flush()
                                }
                            }
                        }
                    }
                }

                // 车机发送端：每 1.2s 推送所选车况数据
                if (_state.value.role == LinkRole.CAR_SENDER && now - lastPushMs >= 1200L) {
                    lastPushMs = now
                    val snap = latestSnapshotProvider?.invoke()
                    if (snap != null) {
                        val json = buildTelemetryJson(snap, _state.value.syncFields).toString()
                        lastTelemetryJsonForWeb = json
                        var sentAny = false
                        if (_state.value.wifiConnected && _state.value.targetIp.isNotBlank()) {
                            if (pushTelemetryWifi(_state.value.targetIp, json)) {
                                lastWifiOkMs = System.currentTimeMillis()
                                sentAny = true
                            }
                        }
                        if (!sentAny) {
                            btSocket?.let { s ->
                                if (s.isConnected && _state.value.btConnected) {
                                    runCatching {
                                        synchronized(s) {
                                            s.outputStream.write("DATA:$json\n".toByteArray(Charsets.UTF_8))
                                            s.outputStream.flush()
                                        }
                                        sentAny = true
                                    }
                                }
                            }
                        }
                        if (sentAny) {
                            _state.value = _state.value.copy(lastSyncTimeMs = System.currentTimeMillis())
                        }
                    }
                }

                try {
                    Thread.sleep(600L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "BinzLink-Heartbeat").start()
    }

    private fun stopServices() {
        running.set(false)
        runCatching { httpServer?.close() }
        httpServer = null
        runCatching { btServer?.close() }
        btServer = null
        closeBtSocket()
        _state.value = _state.value.copy(
            wifiListening = false,
            wifiConnected = false,
            btListening = false,
            btConnected = false
        )
    }

    @SuppressLint("MissingPermission")
    private fun runBtServerLoop() {
        if (!isBluetoothEnabled()) return
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
            val ss = adapter.listenUsingInsecureRfcommWithServiceRecord("BinzCockpitLink", SPP_UUID)
            btServer = ss
            _state.value = _state.value.copy(btListening = true)
            while (running.get()) {
                val incoming = ss.accept() ?: break
                closeBtSocket()
                btSocket = incoming
                lastBtOkMs = System.currentTimeMillis()
                val devName = runCatching { incoming.remoteDevice?.name }.getOrNull() ?: "蓝牙设备"
                _state.value = _state.value.copy(
                    btConnected = true,
                    btSelectedName = devName,
                    statusHint = "蓝牙已接入：$devName"
                )
                runBtReaderLoop(incoming)
            }
        } catch (_: Exception) {
        } finally {
            _state.value = _state.value.copy(btListening = false)
        }
    }

    private fun runBtReaderLoop(sock: BluetoothSocket) {
        try {
            val ins = BufferedInputStream(sock.inputStream)
            while (running.get() && sock.isConnected) {
                val line = readLineAscii(ins) ?: break
                lastBtOkMs = System.currentTimeMillis()
                when {
                    line == "PING" -> {
                        synchronized(sock) {
                            sock.outputStream.write("PONG\n".toByteArray(Charsets.UTF_8))
                            sock.outputStream.flush()
                        }
                    }
                    line == "PONG" -> Unit
                    line.startsWith("DATA:") -> {
                        val jsonStr = line.removePrefix("DATA:").trim()
                        parseAndStoreTelemetry(jsonStr, "蓝牙")
                    }
                    line.startsWith("FILE:") -> {
                        val parts = line.split(":", limit = 3)
                        val rawName = parts.getOrNull(1) ?: "file.bin"
                        val size = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                        val ctx = appCtx
                        if (ctx != null && size in 1..MAX_BT_FILE_BYTES) {
                            val safe = sanitizeFileName(rawName)
                            val dest = File(getInboxDir(ctx), safe)
                            FileOutputStream(dest).use { fos ->
                                copyExactBytes(ins, fos, size)
                            }
                            appendLog("接收", "蓝牙", safe, formatSize(size), true)
                            _state.value = _state.value.copy(statusHint = "已通过蓝牙接收：$safe")
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            if (btSocket == sock) {
                closeBtSocket()
                _state.value = _state.value.copy(btConnected = false)
            }
        }
    }

    private fun closeBtSocket() {
        runCatching { btSocket?.close() }
        btSocket = null
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 15000
                val ins = BufferedInputStream(s.getInputStream())
                val out = BufferedOutputStream(s.getOutputStream())
                val reqLine = readLineAscii(ins) ?: return
                val parts = reqLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase(Locale.US)
                val fullPath = parts[1]
                val path = fullPath.substringBefore("?")
                val query = fullPath.substringAfter("?", "")
                var contentLength = 0L
                while (true) {
                    val h = readLineAscii(ins) ?: break
                    if (h.isEmpty()) break
                    if (h.lowercase(Locale.US).startsWith("content-length:")) {
                        contentLength = h.substringAfter(":").trim().toLongOrNull() ?: 0L
                    }
                }
                lastWifiOkMs = System.currentTimeMillis()
                val remoteIp = s.inetAddress?.hostAddress ?: ""
                if (remoteIp.isNotBlank() && remoteIp != "127.0.0.1" && _state.value.targetIp.isBlank()) {
                    _state.value = _state.value.copy(targetIp = remoteIp)
                }

                when {
                    method == "GET" && path == "/api/ping" -> {
                        val body = JSONObject()
                            .put("ok", true)
                            .put("role", _state.value.role.id)
                            .put("ver", "15.55")
                            .put("ts", System.currentTimeMillis())
                            .toString()
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "/api/telemetry" -> {
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", lastTelemetryJsonForWeb.toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/telemetry" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(256 * 1024L))
                        val txt = buf.toString("UTF-8")
                        parseAndStoreTelemetry(txt, "WiFi")
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "/api/files" -> {
                        val ctx = appCtx
                        val arr = JSONArray()
                        if (ctx != null) {
                            getInboxDir(ctx).listFiles()?.sortedByDescending { it.lastModified() }?.forEach { f ->
                                arr.put(JSONObject().put("name", f.name).put("size", f.length()))
                            }
                        }
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/upload" -> {
                        val ctx = appCtx ?: return
                        val rawName = queryParam(query, "name") ?: "upload_${System.currentTimeMillis()}.bin"
                        val safe = sanitizeFileName(rawName)
                        val dest = File(getInboxDir(ctx), safe)
                        FileOutputStream(dest).use { fos ->
                            copyExactBytes(ins, fos, contentLength)
                        }
                        appendLog("接收", "WiFi", safe, formatSize(dest.length()), true)
                        _state.value = _state.value.copy(statusHint = "已通过 Wi-Fi 接收：$safe")
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true,"name":"$safe"}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "/api/download" -> {
                        val ctx = appCtx ?: return
                        val name = sanitizeFileName(queryParam(query, "name") ?: "")
                        val target = File(getInboxDir(ctx), name)
                        if (target.exists() && target.isFile) {
                            val header = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/octet-stream\r\n" +
                                "Content-Disposition: attachment; filename=\"${URLEncoder.encode(name, "UTF-8")}\"\r\n" +
                                "Content-Length: ${target.length()}\r\n" +
                                "Connection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.UTF_8))
                            FileInputStream(target).use { fis -> fis.copyTo(out) }
                            out.flush()
                        } else {
                            writeHttpResponse(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(Charsets.UTF_8))
                        }
                    }
                    method == "GET" && path == "/" -> {
                        val html = buildWebPortalHtml()
                        writeHttpResponse(out, 200, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    }
                    else -> {
                        writeHttpResponse(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(Charsets.UTF_8))
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun buildWebPortalHtml(): String = """
        <!doctype html>
        <html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Binz小助手 局域网互传</title>
        <style>
        body{font-family:sans-serif;background:#0f172a;color:#e2e8f0;padding:18px;margin:0}
        .card{background:#1e293b;border-radius:14px;padding:16px;margin-bottom:14px}
        h2{margin:0 0 10px;font-size:18px;color:#38bdf8}
        button{background:#0ea5e9;color:#fff;border:0;border-radius:10px;padding:10px 16px;font-weight:bold}
        a{color:#7dd3fc}
        </style></head><body>
        <div class="card"><h2>Binz小助手 · Wi-Fi 互传通道</h2>
        <input id="f" type="file"><button onclick="up()">上传到车机</button>
        <p id="st" style="font-size:13px;color:#94a3b8"></p></div>
        <div class="card"><h2>已收文件</h2><div id="ls">加载中...</div></div>
        <div class="card"><h2>实时车况 JSON</h2><pre id="tm" style="font-size:12px;white-space:pre-wrap">{}</pre></div>
        <script>
        async function up(){const f=document.getElementById('f').files[0];if(!f)return;
        document.getElementById('st').innerText='上传中...';
        const r=await fetch('/api/upload?name='+encodeURIComponent(f.name),{method:'POST',body:f});
        document.getElementById('st').innerText=r.ok?'上传成功：'+f.name:'上传失败';load();}
        async function load(){const r=await fetch('/api/files');const arr=await r.json();
        document.getElementById('ls').innerHTML=arr.map(x=>'<div><a href="/api/download?name='+encodeURIComponent(x.name)+'">'+x.name+'</a> ('+Math.round(x.size/1024)+' KB)</div>').join('')||'暂无文件';
        const t=await fetch('/api/telemetry');document.getElementById('tm').innerText=await t.text();}
        load();setInterval(load,2500);
        </script></body></html>
    """.trimIndent()

    private fun pingWifi(ip: String): Boolean = runCatching {
        val conn = (URL("http://$ip:$HTTP_PORT/api/ping").openConnection() as HttpURLConnection).apply {
            connectTimeout = 1500
            readTimeout = 1500
            requestMethod = "GET"
        }
        val code = conn.responseCode
        conn.disconnect()
        code == 200
    }.getOrDefault(false)

    private fun pushTelemetryWifi(ip: String, json: String): Boolean = runCatching {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val conn = (URL("http://$ip:$HTTP_PORT/api/telemetry").openConnection() as HttpURLConnection).apply {
            connectTimeout = 1500
            readTimeout = 1500
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setFixedLengthStreamingMode(bytes.size)
        }
        conn.outputStream.use { it.write(bytes) }
        val code = conn.responseCode
        conn.disconnect()
        code == 200
    }.getOrDefault(false)

    private fun sendFileWifi(ip: String, file: File): Boolean = runCatching {
        val enc = URLEncoder.encode(file.name, "UTF-8")
        val conn = (URL("http://$ip:$HTTP_PORT/api/upload?name=$enc").openConnection() as HttpURLConnection).apply {
            connectTimeout = 3000
            readTimeout = 30000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            setFixedLengthStreamingMode(file.length())
        }
        conn.outputStream.use { out ->
            FileInputStream(file).use { fis -> fis.copyTo(out) }
        }
        val code = conn.responseCode
        conn.disconnect()
        code == 200
    }.getOrDefault(false)

    private fun sendFileBt(sock: BluetoothSocket, file: File): Boolean = runCatching {
        val safe = sanitizeFileName(file.name)
        synchronized(sock) {
            val out = BufferedOutputStream(sock.outputStream)
            out.write("FILE:$safe:${file.length()}\n".toByteArray(Charsets.UTF_8))
            FileInputStream(file).use { fis -> fis.copyTo(out) }
            out.flush()
        }
        true
    }.getOrDefault(false)

    private fun buildTelemetryJson(snap: VehicleSnapshot, f: LinkSyncFields): JSONObject {
        val j = JSONObject().put("ts", System.currentTimeMillis())
        if (f.driving) {
            snap.speedKmh?.let { j.put("speed", it) }
            snap.rpm?.let { j.put("rpm", it) }
            j.put("gear", snap.gear)
        }
        if (f.tpms) {
            snap.tpmsFlBar?.let { j.put("tpmsFl", it.toDouble()) }
            snap.tpmsFrBar?.let { j.put("tpmsFr", it.toDouble()) }
            snap.tpmsRlBar?.let { j.put("tpmsRl", it.toDouble()) }
            snap.tpmsRrBar?.let { j.put("tpmsRr", it.toDouble()) }
        }
        if (f.fuel) {
            j.put("fuelPct", snap.fuelPercent.toDouble())
            snap.rangeKm?.let { j.put("rangeKm", it) }
            snap.odoKm?.let { j.put("odoKm", it) }
        }
        if (f.temp) {
            snap.indoorTempC?.let { j.put("indoorC", it.toDouble()) }
            snap.ambientTempC?.let { j.put("ambientC", it.toDouble()) }
            snap.coolantC?.let { j.put("coolantC", it) }
        }
        if (f.power) {
            snap.voltage?.let { j.put("voltage", it.toDouble()) }
            snap.accelPercent?.let { j.put("accelPct", it.toDouble()) }
            snap.brakePercent?.let { j.put("brakePct", it.toDouble()) }
        }
        if (f.status) {
            j.put("doorOpen", snap.doorOpen)
            j.put("trunkOpen", snap.trunkOpen)
        }
        return j
    }

    private fun parseAndStoreTelemetry(jsonStr: String, channel: String) {
        runCatching {
            val j = JSONObject(jsonStr)
            lastTelemetryJsonForWeb = jsonStr
            val view = ReceivedTelemetryView(
                timestampMs = j.optLong("ts", System.currentTimeMillis()),
                sourceChannel = channel,
                speedKmh = if (j.has("speed")) j.optInt("speed") else null,
                rpm = if (j.has("rpm")) j.optInt("rpm") else null,
                gear = if (j.has("gear")) j.optString("gear") else null,
                tpmsFl = if (j.has("tpmsFl")) j.optDouble("tpmsFl").toFloat() else null,
                tpmsFr = if (j.has("tpmsFr")) j.optDouble("tpmsFr").toFloat() else null,
                tpmsRl = if (j.has("tpmsRl")) j.optDouble("tpmsRl").toFloat() else null,
                tpmsRr = if (j.has("tpmsRr")) j.optDouble("tpmsRr").toFloat() else null,
                fuelPct = if (j.has("fuelPct")) j.optDouble("fuelPct").toFloat() else null,
                rangeKm = if (j.has("rangeKm")) j.optInt("rangeKm") else null,
                odoKm = if (j.has("odoKm")) j.optInt("odoKm") else null,
                indoorC = if (j.has("indoorC")) j.optDouble("indoorC").toFloat() else null,
                ambientC = if (j.has("ambientC")) j.optDouble("ambientC").toFloat() else null,
                coolantC = if (j.has("coolantC")) j.optInt("coolantC") else null,
                voltage = if (j.has("voltage")) j.optDouble("voltage").toFloat() else null,
                accelPct = if (j.has("accelPct")) j.optDouble("accelPct").toFloat() else null,
                brakePct = if (j.has("brakePct")) j.optDouble("brakePct").toFloat() else null,
                doorOpen = if (j.has("doorOpen")) j.optBoolean("doorOpen") else null,
                trunkOpen = if (j.has("trunkOpen")) j.optBoolean("trunkOpen") else null
            )
            _state.value = _state.value.copy(
                received = view,
                lastSyncTimeMs = System.currentTimeMillis()
            )
        }
    }

    private fun appendLog(dir: String, channel: String, name: String, size: String, ok: Boolean, note: String = "") {
        val item = TransferLogItem(
            time = timeFmt.format(Date()),
            direction = dir,
            channel = channel,
            fileName = name,
            sizeText = size,
            ok = ok,
            note = note
        )
        _state.value = _state.value.copy(
            transferLogs = (listOf(item) + _state.value.transferLogs).take(15)
        )
    }

    private fun writeHttpResponse(out: OutputStream, code: Int, contentType: String, body: ByteArray) {
        val statusText = if (code == 200) "OK" else "Not Found"
        val hdr = "HTTP/1.1 $code $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun readLineAscii(ins: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = ins.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun copyExactBytes(ins: InputStream, out: OutputStream, count: Long) {
        val buf = ByteArray(8192)
        var rem = count
        while (rem > 0) {
            val toRead = minOf(buf.size.toLong(), rem).toInt()
            val n = ins.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            rem -= n
        }
    }

    private fun queryParam(query: String, key: String): String? {
        query.split("&").forEach { pair ->
            val k = pair.substringBefore("=")
            if (k == key) return runCatching { URLDecoder.decode(pair.substringAfter("=", ""), "UTF-8") }.getOrNull()
        }
        return null
    }

    private fun sanitizeFileName(raw: String): String {
        val clean = raw.substringAfterLast('/').substringAfterLast('\\').replace(Regex("""[<>:"|?*\x00-\x1F]"""), "_").trim()
        return clean.ifBlank { "file_${System.currentTimeMillis()}.bin" }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    @SuppressLint("MissingPermission")
    private fun isBluetoothEnabled(): Boolean = runCatching {
        BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun queryPairedBluetooth(): List<PairedBtItem> = runCatching {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        adapter.bondedDevices.orEmpty().map {
            PairedBtItem(name = it.name?.ifBlank { it.address } ?: it.address, address = it.address)
        }.sortedBy { it.name }
    }.getOrDefault(emptyList())

    private fun resolveLocalIp(context: Context): String {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wm?.connectionInfo?.ipAddress ?: 0
            if (ip != 0) {
                return "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
            }
        }
        runCatching {
            val en = NetworkInterface.getNetworkInterfaces()
            while (en.hasMoreElements()) {
                val nif = en.nextElement()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress.orEmpty()
                    }
                }
            }
        }
        return ""
    }
}
