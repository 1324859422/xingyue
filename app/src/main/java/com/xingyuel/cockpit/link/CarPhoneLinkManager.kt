package com.xingyuel.cockpit.link

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.net.Uri
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.ui.CockpitBannerBus
import com.xingyuel.cockpit.ui.CockpitBannerTone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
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

data class DiscoveredWifiPeer(
    val ip: String,
    val role: String,
    val deviceName: String,
    val lastSeenMs: Long
) {
    val displayLabel: String
        get() {
            val tag = if (role == "car") "车机端" else "手机端"
            return if (deviceName.isNotBlank()) "$tag · $deviceName ($ip)" else "$tag · $ip"
        }
}

data class TransferLogItem(
    val time: String,
    val direction: String,
    val channel: String,
    val fileName: String,
    val sizeText: String,
    val ok: Boolean,
    val note: String = "",
    val filePath: String = ""
)

enum class LinkTransferCategory(
    val id: String,
    val label: String,
    val shortLabel: String,
    val formatHint: String
) {
    AUDIO("audio", "音频文件", "音频", "支持 MP3 / WAV / M4A / OGG，接收后自动进入音频目录"),
    WALLPAPER("wallpaper", "壁纸与屏保", "壁纸/MP4", "支持 JPG / PNG / WebP 图片；视频屏保仅支持 MP4 格式"),
    CLUSTER("cluster", "仪表表盘", "表盘", "支持 .zip 表盘皮肤包或 JPG / PNG 表盘背景图"),
    GENERAL("general", "文件", "文件", "支持任意常见文件，保存到 binzxy / 传输文件");

    companion object {
        fun fromId(id: String?): LinkTransferCategory =
            values().firstOrNull { it.id == id } ?: GENERAL
    }
}

data class LastTransferredFile(
    val fileName: String,
    val filePath: String,
    val sizeText: String,
    val direction: String, // "接收" / "发送"
    val channel: String,   // "WiFi" / "蓝牙"
    val time: String,
    val category: String = "general",
    val autoImportNote: String = ""
)

data class PendingIncomingOffer(
    val offerId: String,
    val fileName: String,
    val fileSize: Long,
    val sizeText: String,
    val senderRole: String,
    val senderIp: String,
    val channel: String, // "WiFi" / "蓝牙"
    val category: String = "general"
)

data class PendingIncomingPullRequest(
    val reqId: String,
    val category: String,
    val senderRole: String,
    val senderIp: String,
    val channel: String // "WiFi" / "蓝牙"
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
    val steeringAngleRaw: Float? = null,
    val tpmsFl: Float? = null,
    val tpmsFr: Float? = null,
    val tpmsRl: Float? = null,
    val tpmsRr: Float? = null,
    val tpmsFlTempC: Int? = null,
    val tpmsFrTempC: Int? = null,
    val tpmsRlTempC: Int? = null,
    val tpmsRrTempC: Int? = null,
    val tpmsIsLive: Boolean? = null,
    val fuelPct: Float? = null,
    val fuelLiters: Float? = null,
    val rangeKm: Int? = null,
    val odoKm: Int? = null,
    val avgFuelL100: Float? = null,
    val oilLevelPct: Int? = null,
    val maintKm: Int? = null,
    val maintDays: Int? = null,
    val indoorC: Float? = null,
    val ambientC: Float? = null,
    val coolantC: Int? = null,
    val voltage: Float? = null,
    val accelPct: Float? = null,
    val brakePct: Float? = null,
    val doorOpen: Boolean? = null,
    val doorFlOpen: Boolean? = null,
    val doorFrOpen: Boolean? = null,
    val doorRlOpen: Boolean? = null,
    val doorRrOpen: Boolean? = null,
    val trunkOpen: Boolean? = null,
    val fuelNoData: Boolean = false,
    val driverSeatHeat: Int? = null,
    val driverSeatVent: Int? = null,
    val passSeatHeat: Int? = null,
    val passSeatVent: Int? = null
)

data class LinkUiState(
    val enabled: Boolean = false,
    val role: LinkRole = LinkRole.CAR_SENDER,
    val localIp: String = "",
    val httpPort: Int = 8088,
    val targetIp: String = "",
    val wifiListening: Boolean = false,
    val wifiConnecting: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiScanning: Boolean = false,
    val discoveredWifiPeers: List<DiscoveredWifiPeer> = emptyList(),
    val btAvailable: Boolean = false,
    val btPermissionMissing: Boolean = false,
    val btListening: Boolean = false,
    val btConnecting: Boolean = false,
    val btConnected: Boolean = false,
    val btSelectedName: String = "",
    val btSelectedAddress: String = "",
    val btPairedDevices: List<PairedBtItem> = emptyList(),
    val syncFields: LinkSyncFields = LinkSyncFields(),
    val lastSyncTimeMs: Long = 0L,
    val received: ReceivedTelemetryView? = null,
    val transferLogs: List<TransferLogItem> = emptyList(),
    val pendingIncomingOffer: PendingIncomingOffer? = null,
    val pendingIncomingPull: PendingIncomingPullRequest? = null,
    val lastCompletedFile: LastTransferredFile? = null,
    val pendingOutgoingHint: String = "",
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
    private const val UDP_DISCOVER_PORT = 8089
    private const val TELEMETRY_TCP_PORT = 8090
    private const val FAST_PUSH_MIN_INTERVAL_MS = 50L       // Wi-Fi 变化即推，最高 20Hz
    private const val FAST_PUSH_WIFI_IDLE_MS = 100L         // Wi-Fi 稳态 10Hz 刷新
    private const val FAST_PUSH_BT_IDLE_MS = 250L           // 蓝牙稳态 4Hz，避免 SPP 缓冲写爆阻塞
    private const val LOW_FREQ_INTERVAL_MS = 1500L          // 油量/温度/胎压/车门 1.5s 刷一次
    private const val TCP_BACKOFF_MS = 5000L                // :8090 不可达时退避 5s，避免每帧卡 600ms
    private const val UDP_MAGIC = "BINZ_LINK_HELLO:"
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val PREF_NAME = "xyl_link_prefs"
    private const val MAX_BT_FILE_BYTES = 50L * 1024L * 1024L
    private val instanceId: String = UUID.randomUUID().toString().take(10)
    private val pendingOutgoingFiles = ConcurrentHashMap<String, File>()
    private val pendingOutgoingCategories = ConcurrentHashMap<String, String>()
    private val acceptedIncomingCategories = ConcurrentHashMap<String, String>()

    private val _state = MutableStateFlow(LinkUiState())
    val state: StateFlow<LinkUiState> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
    private val btServerRunning = AtomicBoolean(false)
    private val scanInFlight = AtomicBoolean(false)
    private var appCtx: Context? = null
    private var httpServer: ServerSocket? = null
    private var telemetryServer: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var btServer: BluetoothServerSocket? = null
    @Volatile private var btSocket: BluetoothSocket? = null
    @Volatile private var telemetryClientSocket: Socket? = null
    @Volatile var onRemoteControlCommand: ((cmd: String, value: String) -> Unit)? = null

    fun sendControlCommand(cmd: String, value: String) {
        if (cmd.isBlank()) return
        val payload = JSONObject()
            .put("ctrlCmd", cmd)
            .put("ctrlVal", value)
            .put("ts", System.currentTimeMillis())
            .toString()
        Thread({
            // 优先通过蓝牙直传（低延迟无锁冲突）
            val sentBt = writeBtLine(payload)
            // 同时尝试 WiFi HTTP POST /api/control
            val peerIp = _state.value.targetIp.trim().ifBlank { telemetryClientIp.trim() }
            if (!sentBt && peerIp.isNotBlank()) {
                runCatching {
                    val conn = (URL("http://$peerIp:$HTTP_PORT/api/control").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 2000
                        readTimeout = 2000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    conn.responseCode
                    conn.disconnect()
                }
            }
        }, "BinzLink-CtrlCmd").start()
    }
    @Volatile private var telemetryClientWriter: BufferedOutputStream? = null
    @Volatile private var telemetryClientIp: String = ""
    @Volatile private var tcpBackoffUntilMs: Long = 0L
    @Volatile private var lastWebJsonUpdateMs: Long = 0L
    private val telemetryClientLock = Any()
    private val fastPushLock = Object()
    @Volatile private var fastPushDirty = false
    @Volatile private var latestSnapshotProvider: (() -> VehicleSnapshot)? = null
    @Volatile private var lastWifiOkMs: Long = 0L
    @Volatile private var lastBtOkMs: Long = 0L
    @Volatile private var lastTelemetryJsonForWeb: String = "{}"
    private val mergedWebJsonLock = Any()
    private val mergedWebJson = JSONObject()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
    private val timeFmtLock = Any()
    private val btIoLock = Any()
    @Volatile private var httpWorkerPool: java.util.concurrent.ExecutorService? = null
    @Volatile private var latestSnapshotRef: VehicleSnapshot? = null

    fun updateSnapshot(snapshot: VehicleSnapshot) {
        val prev = latestSnapshotRef
        latestSnapshotRef = snapshot
        if (prev == null ||
            prev.speedKmh != snapshot.speedKmh ||
            prev.rpm != snapshot.rpm ||
            prev.gear != snapshot.gear ||
            kotlin.math.abs((prev.steeringAngleRaw ?: 0f) - (snapshot.steeringAngleRaw ?: 0f)) >= 0.3f ||
            kotlin.math.abs((prev.accelPercent ?: 0f) - (snapshot.accelPercent ?: 0f)) >= 0.4f ||
            kotlin.math.abs((prev.brakePercent ?: 0f) - (snapshot.brakePercent ?: 0f)) >= 0.4f
        ) {
            fastPushDirty = true
            synchronized(fastPushLock) {
                fastPushLock.notifyAll()
            }
        }
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }.getOrDefault(false)
    }

    fun hasBluetoothScanPermission(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }.getOrDefault(false)
    }

    fun hasNearbyWifiPermission(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }.getOrDefault(false)
    }

    fun missingLinkPermissions(context: Context): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!hasBluetoothConnectPermission(context)) list.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (!hasBluetoothScanPermission(context)) list.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!hasNearbyWifiPermission(context)) list.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        return list.toTypedArray()
    }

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
        val btPermOk = hasBluetoothConnectPermission(context)
        _state.update { it.copy(
            enabled = savedEnabled,
            role = savedRole,
            localIp = resolveLocalIp(context),
            targetIp = savedTargetIp,
            btSelectedName = savedBtName,
            btSelectedAddress = savedBtAddr,
            btPermissionMissing = !btPermOk,
            btAvailable = btPermOk && isBluetoothEnabled(),
            btPairedDevices = if (btPermOk) queryPairedBluetooth() else emptyList(),
            syncFields = fields,
            statusHint = if (savedEnabled) "正在监听通道..." else "通道已关闭"
        ) }
        if (savedEnabled) {
            startServices()
        }
    }

    fun getInboxDir(context: Context): File =
        com.xingyuel.cockpit.storage.BinzStorage.transferDir(context)

    private fun getAllLocalIps(): Set<String> {
        val set = mutableSetOf("127.0.0.1")
        runCatching {
            val en = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (en.hasMoreElements()) {
                val nif = en.nextElement()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address) {
                        addr.hostAddress?.let { if (it.isNotBlank()) set.add(it) }
                    }
                }
            }
        }
        return set
    }

    fun setEnabled(context: Context, enable: Boolean) {
        appCtx = context.applicationContext
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", enable).apply()
        val btPermOk = hasBluetoothConnectPermission(context)
        _state.update { it.copy(
            enabled = enable,
            localIp = resolveLocalIp(context),
            btPermissionMissing = !btPermOk,
            btAvailable = btPermOk && isBluetoothEnabled(),
            btPairedDevices = if (btPermOk) queryPairedBluetooth() else emptyList(),
            statusHint = if (enable) "通道已开启，正在搜索附近同 Wi-Fi / 蓝牙设备..." else "通道已关闭"
        ) }
        if (enable) {
            startServices()
            scanWifiPeers(context)
        } else {
            stopServices()
        }
    }

    fun setRole(context: Context, role: LinkRole) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("role", role.id).apply()
        _state.update { it.copy(role = role) }
        if (_state.value.enabled) {
            Thread { sendUdpBeacon() }.start()
        }
    }

    fun setTargetIp(context: Context, ip: String) {
        val cleaned = ip.trim().removePrefix("http://").removePrefix("https://").substringBefore("/").substringBefore(":")
        if (cleaned.isNotBlank() && cleaned in getAllLocalIps()) {
            _state.update { it.copy(statusHint = "不能填本机自己的 IP（$cleaned），请填另一台设备的 IP") }
            return
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("target_ip", cleaned).apply()
        _state.update { it.copy(targetIp = cleaned) }
    }

    fun selectWifiPeer(context: Context, peer: DiscoveredWifiPeer) {
        setTargetIp(context, peer.ip)
        testWifiConnection()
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
        _state.update { it.copy(syncFields = fields) }
    }

    fun refreshDevices(context: Context) {
        val btPermOk = hasBluetoothConnectPermission(context)
        _state.update { it.copy(
            localIp = resolveLocalIp(context),
            btPermissionMissing = !btPermOk,
            btAvailable = btPermOk && isBluetoothEnabled(),
            btPairedDevices = if (btPermOk) queryPairedBluetooth() else emptyList()
        ) }
        if (btPermOk && running.get() && !btServerRunning.get()) {
            Thread({ runBtServerLoop() }, "BinzLink-BTServer").start()
        }
    }

    fun onBluetoothPermissionGranted(context: Context) {
        refreshDevices(context)
        _state.update { it.copy(statusHint = "蓝牙权限已授予，已刷新配对设备") }
    }

    fun selectBtDevice(context: Context, item: PairedBtItem) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("bt_name", item.name)
            .putString("bt_addr", item.address)
            .apply()
        _state.update { it.copy(
            btSelectedName = item.name,
            btSelectedAddress = item.address
        ) }
    }

    @Volatile
    private var scanCancelled: Boolean = false

    fun stopWifiScan() {
        scanCancelled = true
    }

    fun scanWifiPeers(context: Context) {
        if (!scanInFlight.compareAndSet(false, true)) return
        scanCancelled = false
        val localIp = resolveLocalIp(context)
        _state.update { it.copy(
            localIp = localIp,
            wifiScanning = true,
            statusHint = "正在扫描同一 Wi-Fi 下的 Binz 小助手..."
        ) }
        Thread({
            try {
                // 1. 先发一轮 UDP 局域网广播
                sendUdpBeacon()
                // 1.5 热点直连优化：优先探活默认网关 IP（手机开热点/车机开热点时网关即对端，秒连）
                val gwIp = getGatewayIp(context)
                if (!scanCancelled && gwIp.isNotBlank() && gwIp != localIp) {
                    probePeerPing(gwIp, 450)?.let { recordDiscoveredPeer(it) }
                }
                // 2. 并发快速探测同网段 /24 的 :8088/api/ping（即使路由器禁了广播也能扫到）
                if (!scanCancelled && localIp.count { it == '.' } == 3) {
                    val prefix = localIp.substringBeforeLast('.')
                    val pool = Executors.newFixedThreadPool(12)
                    try {
                        for (host in 1..254) {
                            if (scanCancelled) break
                            val candidate = "$prefix.$host"
                            if (candidate == localIp) continue
                            pool.submit {
                                if (scanCancelled) return@submit
                                val info = probePeerPing(candidate, 260)
                                if (info != null) {
                                    recordDiscoveredPeer(info)
                                }
                            }
                        }
                        pool.shutdown()
                        pool.awaitTermination(4500L, TimeUnit.MILLISECONDS)
                    } finally {
                        pool.shutdownNow()
                    }
                }
                val found = _state.value.discoveredWifiPeers.size
                _state.update { it.copy(
                    wifiScanning = false,
                    statusHint = if (found > 0) "已发现 $found 台局域网设备，点一下即可直连" else "未发现附近开启通道的设备（请确认同一 Wi-Fi/热点 且关闭 VPN）"
                ) }
            } catch (_: Exception) {
                _state.update { it.copy(wifiScanning = false) }
            } finally {
                scanInFlight.set(false)
            }
        }, "BinzLink-WifiScan").start()
    }

    fun testWifiConnection() {
        val ip = _state.value.targetIp.trim()
        if (ip.isBlank()) {
            _state.update { it.copy(statusHint = "请先扫描选择设备，或输入对端 Wi-Fi IP") }
            return
        }
        _state.update { it.copy(wifiConnecting = true, statusHint = "正在与 $ip:$HTTP_PORT 握手...") }
        Thread {
            val (ok, reason) = pingWifiWithReason(ip)
            if (ok) {
                lastWifiOkMs = System.currentTimeMillis()
                _state.update { it.copy(
                    wifiConnecting = false,
                    wifiConnected = true,
                    statusHint = "✓ Wi-Fi 握手成功，通道已联通 ($ip)"
                ) }
                CockpitBannerBus.show("Wi-Fi 已连接 ($ip)", CockpitBannerTone.SUCCESS)
            } else {
                val msg = "Wi-Fi 连接失败 ($ip): $reason"
                _state.update { it.copy(
                    wifiConnecting = false,
                    wifiConnected = false,
                    statusHint = msg
                ) }
                CockpitBannerBus.show(msg, CockpitBannerTone.ERROR)
            }
        }.start()
    }

    @SuppressLint("MissingPermission")
    fun connectBluetooth() {
        val ctx = appCtx
        if (ctx != null && !hasBluetoothConnectPermission(ctx)) {
            _state.update { it.copy(
                btPermissionMissing = true,
                statusHint = "缺少蓝牙连接权限，请先点击「授予蓝牙权限」"
            ) }
            CockpitBannerBus.show("缺少蓝牙连接权限，请先授予附近设备权限", CockpitBannerTone.INFO)
            return
        }
        val addr = _state.value.btSelectedAddress
        if (addr.isBlank()) {
            _state.update { it.copy(statusHint = "请先选择一个已配对蓝牙设备") }
            return
        }
        if (!isBluetoothEnabled()) {
            _state.update { it.copy(statusHint = "蓝牙未开启") }
            return
        }
        _state.update { it.copy(btConnecting = true, statusHint = "正在与蓝牙 ${_state.value.btSelectedName} 握手...") }
        Thread {
            try {
                closeBtSocket()
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: run {
                    _state.update { it.copy(btConnecting = false) }
                    return@Thread
                }
                val device: BluetoothDevice = adapter.getRemoteDevice(addr)
                if (ctx == null || hasBluetoothScanPermission(ctx)) {
                    runCatching { adapter.cancelDiscovery() }
                }
                val sock = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                sock.connect()
                synchronized(btIoLock) {
                    btSocket = sock
                }
                lastBtOkMs = System.currentTimeMillis()
                _state.update { it.copy(
                    btConnecting = false,
                    btConnected = true,
                    statusHint = "✓ 蓝牙握手成功：${_state.value.btSelectedName}"
                ) }
                CockpitBannerBus.show("蓝牙已连接：${_state.value.btSelectedName}", CockpitBannerTone.SUCCESS)
                runBtReaderLoop(sock)
            } catch (e: SecurityException) {
                _state.update { it.copy(
                    btConnecting = false,
                    btConnected = false,
                    btPermissionMissing = true,
                    statusHint = "缺少蓝牙权限，请点击「授予蓝牙权限」"
                ) }
                CockpitBannerBus.show("缺少蓝牙权限，请先授予蓝牙连接权限", CockpitBannerTone.ERROR)
            } catch (e: Throwable) {
                closeBtSocket()
                val errMsg = "蓝牙连接失败：${e.message ?: e.javaClass.simpleName}"
                _state.update { it.copy(
                    btConnecting = false,
                    btConnected = false,
                    statusHint = errMsg
                ) }
                CockpitBannerBus.show(errMsg, CockpitBannerTone.ERROR)
            }
        }.start()
    }

    fun clearLastCompletedFile() {
        _state.update { it.copy(lastCompletedFile = null) }
    }

    fun disconnectBluetooth() {
        closeBtSocket()
        _state.update { it.copy(btConnecting = false, btConnected = false, statusHint = "已断开蓝牙连接") }
    }

    fun sendFile(context: Context, file: File, category: String = "general") {
        if (!file.exists() || !file.isFile) {
            appendLog("发送", "-", file.name, "0 B", false, "文件不存在")
            return
        }
        val st = _state.value
        val catObj = LinkTransferCategory.fromId(category)
        val sizeStr = formatSize(file.length())
        val offerId = UUID.randomUUID().toString().take(8)
        pendingOutgoingFiles[offerId] = file
        pendingOutgoingCategories[offerId] = catObj.id
        _state.update { it.copy(
            pendingOutgoingHint = "等待对方确认接收${catObj.shortLabel}：${file.name} ($sizeStr)",
            statusHint = "已向对方发起${catObj.shortLabel}发送申请：${file.name}，等待确认..."
        ) }
        val offerJson = JSONObject()
            .put("id", offerId)
            .put("name", file.name)
            .put("size", file.length())
            .put("role", st.role.id)
            .put("category", catObj.id)
            .toString()

        Thread {
            // 1. 优先通过 Wi-Fi 发送接收请求
            if (st.wifiConnected && st.targetIp.isNotBlank() && st.targetIp !in getAllLocalIps()) {
                if (postJsonWifi(st.targetIp, "/api/offer", offerJson)) {
                    return@Thread
                }
            }
            // 2. 兜底通过蓝牙发送接收请求
            val sock = btSocket
            if (st.btConnected && sock != null && sock.isConnected) {
                if (file.length() > MAX_BT_FILE_BYTES) {
                    pendingOutgoingFiles.remove(offerId)
                    appendLog("发送", "蓝牙", file.name, sizeStr, false, "文件大于 50MB，请改用 Wi-Fi")
                    _state.update { it.copy(pendingOutgoingHint = "", statusHint = "文件过大，建议连接 Wi-Fi 传输") }
                    return@Thread
                }
                val sent = runCatching {
                    synchronized(btIoLock) {
                        sock.outputStream.write("OFFER:$offerJson\n".toByteArray(Charsets.UTF_8))
                        sock.outputStream.flush()
                    }
                    true
                }.getOrDefault(false)
                if (sent) return@Thread
            }
            pendingOutgoingFiles.remove(offerId)
            appendLog("发送", "-", file.name, sizeStr, false, "无可用已连接通道")
            _state.update { it.copy(pendingOutgoingHint = "", statusHint = "请先连接 Wi-Fi 或蓝牙通道后再发送文件") }
        }.start()
    }

    fun requestFileFromPeer(category: String = "general"): Boolean {
        val st = _state.value
        val catObj = LinkTransferCategory.fromId(category)
        if (!st.isAnyConnected) {
            _state.update { it.copy(statusHint = "请先连接 Wi-Fi 或蓝牙双机通道") }
            return false
        }
        val reqId = UUID.randomUUID().toString().take(8)
        val reqJson = JSONObject()
            .put("id", reqId)
            .put("category", catObj.id)
            .put("role", st.role.id)
            .toString()
        _state.update { it.copy(
            pendingOutgoingHint = "已向对方申请接收「${catObj.label}」，等待对方选文件发送...",
            statusHint = "已向对方发送「${catObj.label}」接收申请，等待对方确认..."
        ) }
        Thread {
            if (st.wifiConnected && st.targetIp.isNotBlank() && st.targetIp !in getAllLocalIps()) {
                if (postJsonWifi(st.targetIp, "/api/pull_req", reqJson)) return@Thread
            }
            val sock = btSocket
            if (st.btConnected && sock != null && sock.isConnected) {
                val sent = runCatching {
                    synchronized(btIoLock) {
                        sock.outputStream.write("PULL_REQ:$reqJson\n".toByteArray(Charsets.UTF_8))
                        sock.outputStream.flush()
                    }
                    true
                }.getOrDefault(false)
                if (sent) return@Thread
            }
            _state.update { it.copy(pendingOutgoingHint = "", statusHint = "申请发送失败，请检查双机通道连接") }
        }.start()
        return true
    }

    fun respondIncomingPull(accept: Boolean) {
        val req = _state.value.pendingIncomingPull ?: return
        val catObj = LinkTransferCategory.fromId(req.category)
        _state.update { it.copy(
            pendingIncomingPull = null,
            statusHint = if (accept) "请选择要发送给对方的${catObj.label}" else "已暂不发送${catObj.label}"
        ) }
        if (!accept) {
            val replyJson = JSONObject()
                .put("id", req.reqId)
                .put("category", req.category)
                .put("accept", false)
                .toString()
            Thread {
                if (req.channel == "WiFi" && req.senderIp.isNotBlank() && req.senderIp !in getAllLocalIps()) {
                    postJsonWifi(req.senderIp, "/api/pull_reply", replyJson)
                } else {
                    btSocket?.let { s ->
                        if (s.isConnected) {
                            runCatching {
                                synchronized(btIoLock) {
                                    s.outputStream.write("PULL_REPLY:$replyJson\n".toByteArray(Charsets.UTF_8))
                                    s.outputStream.flush()
                                }
                            }
                        }
                    }
                }
            }.start()
        }
    }

    private fun handlePullReply(jsonStr: String) {
        runCatching {
            val j = JSONObject(jsonStr)
            val accept = j.optBoolean("accept", false)
            val catObj = LinkTransferCategory.fromId(j.optString("category", "general"))
            if (!accept) {
                _state.update { it.copy(
                    pendingOutgoingHint = "",
                    statusHint = "对方暂未发送${catObj.label}"
                ) }
            }
        }
    }

    private fun handleReceivedFileAutoImport(ctx: Context, dest: File, category: String): String {
        val cat = LinkTransferCategory.fromId(category)
        val ext = dest.extension.lowercase(Locale.US)
        return when (cat) {
            LinkTransferCategory.AUDIO -> {
                runCatching {
                    val soundDir = com.xingyuel.cockpit.storage.BinzStorage.soundDir(ctx)
                    if (!soundDir.exists()) soundDir.mkdirs()
                    val dst = File(soundDir, dest.name)
                    dest.copyTo(dst, overwrite = true)
                    "已存入语音播报音频库"
                }.getOrDefault("已保存到传输目录")
            }
            LinkTransferCategory.WALLPAPER -> {
                val nonMp4Videos = setOf("mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "3gp", "ts")
                if (ext in nonMp4Videos) {
                    "已保存文件（注：视频屏保仅支持 MP4，该格式暂不可设为屏保）"
                } else {
                    val r = com.xingyuel.cockpit.wallpaper.WallpaperStore.importUriToLibrary(ctx, Uri.fromFile(dest))
                    if (r.isSuccess) "已自动导入「壁纸与屏保」素材库" else "已保存到传输目录"
                }
            }
            LinkTransferCategory.CLUSTER -> {
                val imported = when {
                    ext == "zip" -> com.xingyuel.cockpit.cluster.ClusterSkinCatalog.importSkinPackZip(ctx, Uri.fromFile(dest)) != null
                    ext in setOf("jpg", "jpeg", "png", "webp") -> com.xingyuel.cockpit.cluster.ClusterSkinCatalog.saveImportedSkin(
                        ctx,
                        Uri.fromFile(dest),
                        dest.nameWithoutExtension.take(16).ifBlank { "双机导入表盘" },
                        com.xingyuel.cockpit.cluster.ClusterLayoutStyle.POINTER_DIAL
                    ) != null
                    else -> false
                }
                if (imported) "已自动导入「仪表表盘」列表" else "已保存到传输目录"
            }
            LinkTransferCategory.GENERAL -> ""
        }
    }

    fun respondIncomingOffer(accept: Boolean) {
        val offer = _state.value.pendingIncomingOffer ?: return
        if (accept) {
            acceptedIncomingCategories[offer.fileName] = offer.category
        }
        _state.update { it.copy(
            pendingIncomingOffer = null,
            statusHint = if (accept) "已同意接收：${offer.fileName}，等待传输..." else "已拒绝接收：${offer.fileName}"
        ) }
        val replyJson = JSONObject()
            .put("id", offer.offerId)
            .put("accept", accept)
            .toString()
        Thread {
            if (offer.channel == "WiFi" && offer.senderIp.isNotBlank() && offer.senderIp !in getAllLocalIps()) {
                postJsonWifi(offer.senderIp, "/api/offer_reply", replyJson)
            } else {
                btSocket?.let { s ->
                    if (s.isConnected) {
                        runCatching {
                            synchronized(btIoLock) {
                                s.outputStream.write("OFFER_REPLY:$replyJson\n".toByteArray(Charsets.UTF_8))
                                s.outputStream.flush()
                            }
                        }
                    }
                }
            }
        }.start()
    }

    private fun handleOfferReply(jsonStr: String, preferChannel: String) {
        runCatching {
            val j = JSONObject(jsonStr)
            val offerId = j.optString("id")
            val accept = j.optBoolean("accept", false)
            val file = pendingOutgoingFiles.remove(offerId) ?: return
            val catId = pendingOutgoingCategories.remove(offerId) ?: "general"
            val sizeStr = formatSize(file.length())
            if (!accept) {
                appendLog("发送", preferChannel, file.name, sizeStr, false, "对方已拒绝")
                _state.update { it.copy(
                    pendingOutgoingHint = "",
                    statusHint = "对方已拒绝接收：${file.name}"
                ) }
                return
            }
            _state.update { it.copy(
                pendingOutgoingHint = "对方已确认，正在发送：${file.name}...",
                statusHint = "对方已确认接收，正在传输：${file.name}..."
            ) }
            Thread {
                val st = _state.value
                var ok = false
                var ch = preferChannel
                if (st.wifiConnected && st.targetIp.isNotBlank() && st.targetIp !in getAllLocalIps()) {
                    ok = sendFileWifi(st.targetIp, file, catId)
                    if (ok) ch = "WiFi"
                }
                if (!ok) {
                    val sock = btSocket
                    if (st.btConnected && sock != null && sock.isConnected && file.length() <= MAX_BT_FILE_BYTES) {
                        ok = sendFileBt(sock, file)
                        if (ok) ch = "蓝牙"
                    }
                }
                appendLog("发送", ch, file.name, sizeStr, ok, if (ok) "" else "传输失败", if (ok) file.absolutePath else "")
                val nowStr = synchronized(timeFmtLock) { timeFmt.format(Date()) }
                _state.update { it.copy(
                    pendingOutgoingHint = "",
                    lastCompletedFile = if (ok) LastTransferredFile(file.name, file.absolutePath, sizeStr, "发送", ch, nowStr, catId) else it.lastCompletedFile,
                    statusHint = if (ok) "✓ 已通过 $ch 发送完成：${file.name}" else "文件传输失败：${file.name}"
                ) }
            }.start()
        }
    }

    private fun postJsonWifi(ip: String, path: String, json: String): Boolean = runCatching {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val conn = (URL("http://$ip:$HTTP_PORT$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500
            readTimeout = 2500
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

    private fun startServices() {
        if (!running.compareAndSet(false, true)) return

        // 1. HTTP 局域网监听服务 (:8088, 0.0.0.0, reuseAddress)
        Thread({
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                try {
                    ss.bind(InetSocketAddress("0.0.0.0", HTTP_PORT))
                } catch (firstErr: Throwable) {
                    runCatching { Thread.sleep(260L) }
                    ss.bind(InetSocketAddress("0.0.0.0", HTTP_PORT))
                }
                val pool = Executors.newFixedThreadPool(8)
                httpWorkerPool = pool
                httpServer = ss
                _state.update { it.copy(wifiListening = true) }
                while (running.get() && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        if (!running.get() || ss.isClosed) break
                        continue
                    }
                    runCatching {
                        pool.submit {
                            try {
                                handleHttpClient(client)
                            } catch (_: Throwable) {
                                runCatching { client.close() }
                            }
                        }
                    }.onFailure { runCatching { client.close() } }
                }
            } catch (e: Throwable) {
                _state.update { it.copy(statusHint = "Wi-Fi 监听启动失败：${e.message}") }
            } finally {
                runCatching { httpWorkerPool?.shutdownNow() }
                httpWorkerPool = null
                _state.update { it.copy(wifiListening = false) }
            }
        }, "BinzLink-HTTP").start()

        // 2. UDP 局域网自动发现监听 (:8089)
        Thread({
            runUdpDiscoveryListener()
        }, "BinzLink-UDP").start()

        // 3. 蓝牙 SPP 服务端监听
        Thread({
            runBtServerLoop()
        }, "BinzLink-BTServer").start()

        // 3.5 高频车况长连接 TCP 服务端 (:8090, tcpNoDelay=true, 逐行 JSON)
        Thread({
            runTelemetryTcpServer()
        }, "BinzLink-FastTCP").start()

        // 4. 心跳 + 广播线程（与高频车况推送彻底解耦，避免 ping 超时阻塞油门/转向刷新）
        Thread({
            var lastPingMs = 0L
            var lastBeaconMs = 0L
            while (running.get()) {
                try {
                val now = System.currentTimeMillis()
                val st = _state.value

                val wifiAlive = (now - lastWifiOkMs) < 7000L
                val btAlive = btSocket?.isConnected == true && (now - lastBtOkMs) < 12000L
                if (st.wifiConnected != wifiAlive || st.btConnected != btAlive) {
                    _state.update { it.copy(wifiConnected = wifiAlive, btConnected = btAlive) }
                }

                // 每 3s 广播本机存在（便于另一端自动出现可选设备）
                if (now - lastBeaconMs >= 3000L) {
                    lastBeaconMs = now
                    sendUdpBeacon()
                    pruneStalePeers(now)
                }

                // 每 2.5s 自动探测 Wi-Fi & BT 心跳
                if (now - lastPingMs >= 2500L) {
                    lastPingMs = now
                    if (st.targetIp.isNotBlank()) {
                        if (pingWifiWithReason(st.targetIp).first) {
                            lastWifiOkMs = System.currentTimeMillis()
                            if (!_state.value.wifiConnected) {
                                _state.update { it.copy(wifiConnected = true) }
                            }
                        }
                    }
                    if (st.btConnected) {
                        writeBtLine("PING\n")
                    }
                }

                Thread.sleep(300L)
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    runCatching { Thread.sleep(300L) }
                }
            }
        }, "BinzLink-Heartbeat").start()

        // 5. 独立高频车况推送线程：
        //    - Wi-Fi TCP :8090 (tcpNoDelay=true)：变化即推（min 50ms = 20Hz），稳态 100ms (10Hz)
        //    - Wi-Fi HTTP 回退 / 蓝牙 SPP：限频 >=250ms (4Hz)，防止短连接/RFCOMM 缓冲写爆导致车机卡死
        //    - 低频数据（油量/温度/胎压/车门/电瓶）每 1500ms 附带一次
        Thread({
            var lastPushMs = 0L
            var lastLowFreqMs = 0L
            var lastUiTickMs = 0L
            while (running.get()) {
                try {
                    val st = _state.value
                    val canPushWifi = st.wifiConnected && st.targetIp.isNotBlank()
                    val tcpAllowed = canPushWifi && System.currentTimeMillis() >= tcpBackoffUntilMs
                    val idleInterval = if (tcpAllowed) FAST_PUSH_WIFI_IDLE_MS else FAST_PUSH_BT_IDLE_MS
                    val nowWait = System.currentTimeMillis()
                    val elapsed = nowWait - lastPushMs
                    val minWait = if (fastPushDirty && tcpAllowed) FAST_PUSH_MIN_INTERVAL_MS else idleInterval
                    val remain = (minWait - elapsed).coerceAtLeast(0L)
                    if (remain > 0L) {
                        synchronized(fastPushLock) {
                            runCatching { fastPushLock.wait(remain.coerceAtMost(idleInterval)) }
                        }
                        continue
                    }
                    if (!running.get()) break

                    if (st.role == LinkRole.CAR_SENDER && (canPushWifi || st.btConnected)) {
                        val snap = latestSnapshotRef
                        if (snap != null) {
                            val now = System.currentTimeMillis()
                            val includeLow = (now - lastLowFreqMs) >= LOW_FREQ_INTERVAL_MS
                            lastPushMs = now
                            fastPushDirty = false
                            if (includeLow) lastLowFreqMs = now

                            val json = buildTelemetryJson(snap, st.syncFields, includeLowFreq = includeLow).toString()
                            if (now - lastWebJsonUpdateMs >= 350L) {
                                lastWebJsonUpdateMs = now
                                updateMergedWebJson(json)
                            }

                            var sentAny = false
                            if (canPushWifi) {
                                val sentTcp = if (now >= tcpBackoffUntilMs) pushTelemetryTcp(st.targetIp, json) else false
                                if (sentTcp) {
                                    lastWifiOkMs = System.currentTimeMillis()
                                    sentAny = true
                                } else if (pushTelemetryWifi(st.targetIp, json)) {
                                    lastWifiOkMs = System.currentTimeMillis()
                                    sentAny = true
                                }
                            }
                            if (!sentAny && st.btConnected) {
                                sentAny = writeBtLine("DATA:$json\n")
                            }
                            // 发送端大幅降频刷新 lastSyncTimeMs（每 2s 一次），避免根 Composable 频繁全量重组卡顿
                            if (sentAny && now - lastUiTickMs >= 2000L) {
                                lastUiTickMs = now
                                _state.update { it.copy(lastSyncTimeMs = now) }
                            }
                        }
                    } else {
                        lastPushMs = System.currentTimeMillis()
                        synchronized(fastPushLock) {
                            runCatching { fastPushLock.wait(350L) }
                        }
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    // 兜底捕获任何传感器 NaN / JSON / 网络异常，绝不允许推送线程闪退整App
                    runCatching { Thread.sleep(250L) }
                }
            }
        }, "BinzLink-FastPush").start()
    }

    private fun stopServices() {
        running.set(false)
        synchronized(fastPushLock) { fastPushLock.notifyAll() }
        runCatching { httpServer?.close() }
        httpServer = null
        runCatching { telemetryServer?.close() }
        telemetryServer = null
        closeTelemetryClient()
        runCatching { httpWorkerPool?.shutdownNow() }
        httpWorkerPool = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        runCatching { btServer?.close() }
        btServer = null
        closeBtSocket()
        _state.update { it.copy(
            wifiListening = false,
            wifiConnected = false,
            wifiScanning = false,
            btListening = false,
            btConnected = false
        ) }
    }

    private fun closeTelemetryClient() {
        synchronized(telemetryClientLock) {
            runCatching { telemetryClientWriter?.close() }
            runCatching { telemetryClientSocket?.close() }
            telemetryClientWriter = null
            telemetryClientSocket = null
            telemetryClientIp = ""
        }
    }

    private fun runTelemetryTcpServer() {
        try {
            val ss = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", TELEMETRY_TCP_PORT))
            }
            telemetryServer = ss
            while (running.get() && !ss.isClosed) {
                val client = try {
                    ss.accept()
                } catch (_: Throwable) {
                    if (!running.get() || ss.isClosed) break
                    continue
                }
                Thread({
                    client.use { s ->
                        runCatching {
                            s.tcpNoDelay = true
                            s.soTimeout = 15000
                            val remoteIp = s.inetAddress?.hostAddress ?: ""
                            if (remoteIp.isNotBlank() && remoteIp !in getAllLocalIps()) {
                                lastWifiOkMs = System.currentTimeMillis()
                                val curTarget = _state.value.targetIp
                                if (curTarget.isBlank() || !_state.value.wifiConnected) {
                                    _state.update { it.copy(targetIp = remoteIp, wifiConnected = true) }
                                }
                            }
                            val ins = BufferedInputStream(s.getInputStream())
                            while (running.get() && !s.isClosed) {
                                val line = readLineAscii(ins) ?: break
                                if (line.isBlank()) continue
                                lastWifiOkMs = System.currentTimeMillis()
                                parseAndStoreTelemetry(line, "WiFi")
                            }
                        }
                    }
                }, "BinzLink-FastTCP-In").start()
            }
        } catch (_: Throwable) {
        }
    }

    private fun pushTelemetryTcp(ip: String, json: String): Boolean {
        synchronized(telemetryClientLock) {
            return try {
                var writer = telemetryClientWriter
                var sock = telemetryClientSocket
                if (sock == null || sock.isClosed || !sock.isConnected || telemetryClientIp != ip || writer == null) {
                    runCatching { writer?.close() }
                    runCatching { sock?.close() }
                    val s = Socket()
                    s.tcpNoDelay = true
                    s.keepAlive = true
                    s.sendBufferSize = 8192
                    s.connect(InetSocketAddress(ip, TELEMETRY_TCP_PORT), 600)
                    sock = s
                    writer = BufferedOutputStream(s.getOutputStream(), 1024)
                    telemetryClientSocket = s
                    telemetryClientWriter = writer
                    telemetryClientIp = ip
                }
                writer.write(json.toByteArray(Charsets.UTF_8))
                writer.write('\n'.code)
                writer.flush()
                tcpBackoffUntilMs = 0L
                true
            } catch (_: Throwable) {
                runCatching { telemetryClientWriter?.close() }
                runCatching { telemetryClientSocket?.close() }
                telemetryClientWriter = null
                telemetryClientSocket = null
                telemetryClientIp = ""
                tcpBackoffUntilMs = System.currentTimeMillis() + TCP_BACKOFF_MS
                false
            }
        }
    }

    private fun runUdpDiscoveryListener() {
        try {
            val ds = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(UDP_DISCOVER_PORT))
            }
            udpSocket = ds
            val buf = ByteArray(1024)
            while (running.get() && !ds.isClosed) {
                val pkt = DatagramPacket(buf, buf.size)
                ds.receive(pkt)
                val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                if (!msg.startsWith(UDP_MAGIC)) continue
                val senderIp = pkt.address?.hostAddress.orEmpty()
                if (senderIp.isBlank() || senderIp in getAllLocalIps()) continue
                runCatching {
                    val j = JSONObject(msg.removePrefix(UDP_MAGIC))
                    if (j.optString("id") == instanceId) return@runCatching
                    val peer = DiscoveredWifiPeer(
                        ip = senderIp,
                        role = j.optString("role", "phone"),
                        deviceName = j.optString("name", ""),
                        lastSeenMs = System.currentTimeMillis()
                    )
                    recordDiscoveredPeer(peer)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun sendUdpBeacon() {
        runCatching {
            val myIp = appCtx?.let { resolveLocalIp(it) } ?: _state.value.localIp
            if (myIp.isNotBlank() && myIp != _state.value.localIp) {
                _state.update { it.copy(localIp = myIp) }
            }
            val payload = UDP_MAGIC + JSONObject()
                .put("id", instanceId)
                .put("role", _state.value.role.id)
                .put("name", Build.MODEL.orEmpty().take(18))
                .put("port", HTTP_PORT)
                .toString()
            val bytes = payload.toByteArray(Charsets.UTF_8)
            DatagramSocket().use { ds ->
                ds.broadcast = true
                val targets = mutableListOf("255.255.255.255")
                if (myIp.count { it == '.' } == 3) {
                    targets.add(myIp.substringBeforeLast('.') + ".255")
                }
                targets.distinct().forEach { dst ->
                    runCatching {
                        ds.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(dst), UDP_DISCOVER_PORT))
                    }
                }
            }
        }
    }

    private fun probePeerPing(ip: String, timeoutMs: Int): DiscoveredWifiPeer? = runCatching {
        val conn = (URL("http://$ip:$HTTP_PORT/api/ping").openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
        }
        val code = conn.responseCode
        if (code != 200) {
            conn.disconnect()
            return null
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val j = JSONObject(body)
        if (!j.optBoolean("ok", false) || j.optString("id") == instanceId) return null
        DiscoveredWifiPeer(
            ip = ip,
            role = j.optString("role", "phone"),
            deviceName = j.optString("name", ""),
            lastSeenMs = System.currentTimeMillis()
        )
    }.getOrNull()

    private fun recordDiscoveredPeer(peer: DiscoveredWifiPeer) {
        synchronized(this) {
            val cur = _state.value.discoveredWifiPeers.filterNot { it.ip == peer.ip }
            _state.update { it.copy(
                discoveredWifiPeers = (listOf(peer) + cur).sortedBy { it.ip }
            ) }
        }
    }

    private fun pruneStalePeers(now: Long) {
        val cur = _state.value.discoveredWifiPeers
        val kept = cur.filter { now - it.lastSeenMs < 30000L }
        if (kept.size != cur.size) {
            _state.update { it.copy(discoveredWifiPeers = kept) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun runBtServerLoop() {
        val ctx = appCtx
        if (ctx != null && !hasBluetoothConnectPermission(ctx)) return
        if (!isBluetoothEnabled()) return
        if (!btServerRunning.compareAndSet(false, true)) return
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
            val ss = adapter.listenUsingInsecureRfcommWithServiceRecord("BinzCockpitLink", SPP_UUID)
            btServer = ss
            _state.update { it.copy(btListening = true) }
            while (running.get()) {
                val incoming = ss.accept() ?: break
                closeBtSocket()
                synchronized(btIoLock) {
                    btSocket = incoming
                }
                lastBtOkMs = System.currentTimeMillis()
                val devName = runCatching { incoming.remoteDevice?.name }.getOrNull() ?: "蓝牙设备"
                _state.update { it.copy(
                    btConnected = true,
                    btSelectedName = devName,
                    statusHint = "蓝牙已接入：$devName"
                ) }
                runBtReaderLoop(incoming)
            }
        } catch (_: Throwable) {
        } finally {
            btServerRunning.set(false)
            _state.update { it.copy(btListening = false) }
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
                        writeBtLine("PONG\n")
                    }
                    line == "PONG" -> Unit
                    line.startsWith("DATA:") -> {
                        val jsonStr = line.removePrefix("DATA:").trim()
                        parseAndStoreTelemetry(jsonStr, "蓝牙")
                    }
                    line.startsWith("OFFER:") -> {
                        val jsonStr = line.removePrefix("OFFER:").trim()
                        runCatching {
                            val j = JSONObject(jsonStr)
                            val sz = j.optLong("size", 0L)
                            _state.update { it.copy(
                                pendingIncomingOffer = PendingIncomingOffer(
                                    offerId = j.optString("id"),
                                    fileName = sanitizeFileName(j.optString("name", "file.bin")),
                                    fileSize = sz,
                                    sizeText = formatSize(sz),
                                    senderRole = j.optString("role", "phone"),
                                    senderIp = "",
                                    channel = "蓝牙",
                                    category = j.optString("category", "general")
                                )
                            ) }
                        }
                    }
                    line.startsWith("OFFER_REPLY:") -> {
                        handleOfferReply(line.removePrefix("OFFER_REPLY:").trim(), "蓝牙")
                    }
                    line.startsWith("PULL_REQ:") -> {
                        runCatching {
                            val j = JSONObject(line.removePrefix("PULL_REQ:").trim())
                            _state.update { it.copy(
                                pendingIncomingPull = PendingIncomingPullRequest(
                                    reqId = j.optString("id"),
                                    category = j.optString("category", "general"),
                                    senderRole = j.optString("role", "phone"),
                                    senderIp = "",
                                    channel = "蓝牙"
                                )
                            ) }
                        }
                    }
                    line.startsWith("PULL_REPLY:") -> {
                        handlePullReply(line.removePrefix("PULL_REPLY:").trim())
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
                            val sz = formatSize(size)
                            val catId = acceptedIncomingCategories.remove(safe) ?: "general"
                            val importNote = handleReceivedFileAutoImport(ctx, dest, catId)
                            appendLog("接收", "蓝牙", safe, sz, true, importNote, dest.absolutePath)
                            val nowStr = synchronized(timeFmtLock) { timeFmt.format(Date()) }
                            _state.update { it.copy(
                                pendingOutgoingHint = "",
                                lastCompletedFile = LastTransferredFile(safe, dest.absolutePath, sz, "接收", "蓝牙", nowStr, catId, importNote),
                                statusHint = if (importNote.isNotBlank()) "✓ 蓝牙接收 $safe · $importNote" else "✓ 已通过蓝牙接收：$safe"
                            ) }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            if (btSocket == sock) {
                closeBtSocket()
                _state.update { it.copy(btConnected = false) }
            }
        }
    }

    private fun writeBtLine(line: String): Boolean {
        synchronized(btIoLock) {
            val s = btSocket ?: return false
            if (!s.isConnected) return false
            return try {
                s.outputStream.write(line.toByteArray(Charsets.UTF_8))
                s.outputStream.flush()
                true
            } catch (_: Throwable) {
                runCatching { s.close() }
                if (btSocket == s) {
                    btSocket = null
                    _state.update { it.copy(btConnected = false) }
                }
                false
            }
        }
    }

    private fun closeBtSocket() {
        synchronized(btIoLock) {
            runCatching { btSocket?.close() }
            btSocket = null
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { s ->
            try {
                s.tcpNoDelay = true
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
                if (remoteIp.isNotBlank() && remoteIp !in getAllLocalIps()) {
                    val curTarget = _state.value.targetIp
                    if (curTarget.isBlank() || !_state.value.wifiConnected) {
                        _state.update { it.copy(targetIp = remoteIp, wifiConnected = true) }
                    }
                }

                when {
                    method == "GET" && path == "/api/ping" -> {
                        val body = JSONObject()
                            .put("ok", true)
                            .put("id", instanceId)
                            .put("role", _state.value.role.id)
                            .put("name", Build.MODEL.orEmpty().take(18))
                            .put("ver", "15.62")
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
                    method == "POST" && path == "/api/control" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(16 * 1024L))
                        val j = runCatching { JSONObject(buf.toString("UTF-8")) }.getOrNull()
                        val cmd = j?.optString("ctrlCmd").orEmpty()
                        val value = j?.optString("ctrlVal").orEmpty()
                        if (cmd.isNotBlank()) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                runCatching { onRemoteControlCommand?.invoke(cmd, value) }
                            }
                        }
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
                    method == "POST" && path == "/api/offer" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(32 * 1024L))
                        val j = JSONObject(buf.toString("UTF-8"))
                        val sz = j.optLong("size", 0L)
                        _state.update { it.copy(
                            pendingIncomingOffer = PendingIncomingOffer(
                                offerId = j.optString("id"),
                                fileName = sanitizeFileName(j.optString("name", "file.bin")),
                                fileSize = sz,
                                sizeText = formatSize(sz),
                                senderRole = j.optString("role", "phone"),
                                senderIp = remoteIp,
                                channel = "WiFi",
                                category = j.optString("category", "general")
                            )
                        ) }
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/offer_reply" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(32 * 1024L))
                        handleOfferReply(buf.toString("UTF-8"), "WiFi")
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/pull_req" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(32 * 1024L))
                        val j = JSONObject(buf.toString("UTF-8"))
                        _state.update { it.copy(
                            pendingIncomingPull = PendingIncomingPullRequest(
                                reqId = j.optString("id"),
                                category = j.optString("category", "general"),
                                senderRole = j.optString("role", "phone"),
                                senderIp = remoteIp,
                                channel = "WiFi"
                            )
                        ) }
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/pull_reply" -> {
                        val buf = ByteArrayOutputStream()
                        copyExactBytes(ins, buf, contentLength.coerceAtMost(32 * 1024L))
                        handlePullReply(buf.toString("UTF-8"))
                        writeHttpResponse(out, 200, "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                    }
                    method == "POST" && path == "/api/upload" -> {
                        val ctx = appCtx ?: return
                        val rawName = queryParam(query, "name") ?: "upload_${System.currentTimeMillis()}.bin"
                        val safe = sanitizeFileName(rawName)
                        val catId = queryParam(query, "cat") ?: acceptedIncomingCategories.remove(safe) ?: "general"
                        val dest = File(getInboxDir(ctx), safe)
                        FileOutputStream(dest).use { fos ->
                            copyExactBytes(ins, fos, contentLength)
                        }
                        val sz = formatSize(dest.length())
                        val importNote = handleReceivedFileAutoImport(ctx, dest, catId)
                        appendLog("接收", "WiFi", safe, sz, true, importNote, dest.absolutePath)
                        val nowStr = synchronized(timeFmtLock) { timeFmt.format(Date()) }
                        _state.update { it.copy(
                            pendingOutgoingHint = "",
                            lastCompletedFile = LastTransferredFile(safe, dest.absolutePath, sz, "接收", "WiFi", nowStr, catId, importNote),
                            statusHint = if (importNote.isNotBlank()) "✓ Wi-Fi 接收 $safe · $importNote" else "✓ 已通过 Wi-Fi 接收：$safe"
                        ) }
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
        <input id="f" type="file"><button onclick="up()">上传到设备</button>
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
        load();setInterval(load,200);
        </script></body></html>
    """.trimIndent()

    private fun pingWifiWithReason(ip: String): Pair<Boolean, String> {
        if (ip in getAllLocalIps()) return false to "不能连接本机自己的 IP"
        return try {
            val conn = (URL("http://$ip:$HTTP_PORT/api/ping").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1800
                readTimeout = 1800
                requestMethod = "GET"
            }
            val code = conn.responseCode
            val body = if (code == 200) runCatching { conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault("") else ""
            conn.disconnect()
            if (code == 200) {
                val peerId = runCatching { JSONObject(body).optString("id") }.getOrDefault("")
                if (peerId == instanceId) false to "这是本机自己的地址，请填对端 IP" else true to "OK"
            } else {
                false to "HTTP $code"
            }
        } catch (e: Exception) {
            false to (e.message ?: e.javaClass.simpleName)
        }
    }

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

    private fun sendFileWifi(ip: String, file: File, category: String = "general"): Boolean = runCatching {
        val enc = URLEncoder.encode(file.name, "UTF-8")
        val catEnc = URLEncoder.encode(category, "UTF-8")
        val conn = (URL("http://$ip:$HTTP_PORT/api/upload?name=$enc&cat=$catEnc").openConnection() as HttpURLConnection).apply {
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
        synchronized(btIoLock) {
            val out = BufferedOutputStream(sock.outputStream)
            out.write("FILE:$safe:${file.length()}\n".toByteArray(Charsets.UTF_8))
            FileInputStream(file).use { fis -> fis.copyTo(out) }
            out.flush()
        }
        true
    }.getOrDefault(false)

    private fun updateMergedWebJson(jsonStr: String) {
        runCatching {
            val inc = JSONObject(jsonStr)
            synchronized(mergedWebJsonLock) {
                val keys = inc.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    mergedWebJson.put(k, inc.get(k))
                }
                lastTelemetryJsonForWeb = mergedWebJson.toString()
            }
        }
    }

    private fun putFiniteDouble(j: JSONObject, key: String, value: Float) {
        val d = value.toDouble()
        if (d.isFinite()) {
            j.put(key, d)
        }
    }

    private fun optFiniteFloat(j: JSONObject, key: String, fallback: Float?): Float? {
        if (!j.has(key) || j.isNull(key)) return fallback
        val d = j.optDouble(key, Double.NaN)
        return if (d.isFinite()) d.toFloat() else fallback
    }

    private fun buildTelemetryJson(
        snap: VehicleSnapshot,
        f: LinkSyncFields,
        includeLowFreq: Boolean = true
    ): JSONObject {
        val j = JSONObject().put("ts", System.currentTimeMillis())
        if (f.driving) {
            snap.speedKmh?.takeIf { it in 0..400 }?.let { j.put("speed", it) }
            snap.rpm?.takeIf { it in 0..12000 }?.let { j.put("rpm", it) }
            j.put("gear", snap.gear)
            snap.steeringAngleRaw?.let { putFiniteDouble(j, "steer", it) }
        }
        // 油门/刹车属于高频驾驶数据，跟随 driving/power 即时推送
        if (f.power || f.driving) {
            snap.accelPercent?.takeIf { it.isFinite() }?.let { putFiniteDouble(j, "accelPct", it.coerceIn(0f, 100f)) }
            snap.brakePercent?.takeIf { it.isFinite() }?.let { putFiniteDouble(j, "brakePct", it.coerceIn(0f, 100f)) }
        }
        if (includeLowFreq) {
            if (f.tpms) {
                snap.tpmsFlBar?.let { putFiniteDouble(j, "tpmsFl", it) }
                snap.tpmsFrBar?.let { putFiniteDouble(j, "tpmsFr", it) }
                snap.tpmsRlBar?.let { putFiniteDouble(j, "tpmsRl", it) }
                snap.tpmsRrBar?.let { putFiniteDouble(j, "tpmsRr", it) }
                snap.tpmsFlTempC?.let { j.put("tpmsFlT", it) }
                snap.tpmsFrTempC?.let { j.put("tpmsFrT", it) }
                snap.tpmsRlTempC?.let { j.put("tpmsRlT", it) }
                snap.tpmsRrTempC?.let { j.put("tpmsRrT", it) }
                j.put("tpmsLive", snap.tpmsIsLive)
            }
            if (f.fuel) {
                var hasAnyFuelField = false
                if (snap.fuelPercent.isFinite() && snap.fuelPercent in 0.1f..100f) {
                    j.put("fuelPct", snap.fuelPercent.toDouble())
                    hasAnyFuelField = true
                }
                if (snap.fuelLiters.isFinite() && snap.fuelLiters in 0.1f..120f) {
                    j.put("fuelL", snap.fuelLiters.toDouble())
                    hasAnyFuelField = true
                }
                snap.rangeKm?.takeIf { it in 1..2000 }?.let {
                    j.put("rangeKm", it)
                    hasAnyFuelField = true
                }
                snap.odoKm?.takeIf { it in 1..999999 }?.let {
                    j.put("odoKm", it)
                    hasAnyFuelField = true
                }
                snap.avgFuelL100?.takeIf { it.isFinite() && it in 0.1f..60f }?.let {
                    j.put("avgFuel", it.toDouble())
                    hasAnyFuelField = true
                }
                snap.oilLevelPct?.takeIf { it in 0..100 }?.let {
                    j.put("oilPct", it)
                    hasAnyFuelField = true
                }
                snap.maintKm?.takeIf { it in 0..100000 }?.let {
                    j.put("maintKm", it)
                    hasAnyFuelField = true
                }
                snap.maintDays?.takeIf { it in 0..1500 }?.let {
                    j.put("maintDays", it)
                    hasAnyFuelField = true
                }
                // 未启动/未抓到油量数据时仅标记暂缺，不发送无效值，等有真实数据时自动恢复发送
                if (!hasAnyFuelField) {
                    j.put("fuelNoData", true)
                } else {
                    j.put("fuelNoData", false)
                }
            }
            if (f.temp) {
                snap.indoorTempC?.let { putFiniteDouble(j, "indoorC", it) }
                snap.ambientTempC?.let { putFiniteDouble(j, "ambientC", it) }
                snap.coolantC?.let { j.put("coolantC", it) }
            }
            if (f.power) {
                snap.voltage?.let { putFiniteDouble(j, "voltage", it) }
            }
            if (f.status) {
                j.put("doorOpen", snap.doorOpen)
                j.put("doorFl", snap.doorFlOpen)
                j.put("doorFr", snap.doorFrOpen)
                j.put("doorRl", snap.doorRlOpen)
                j.put("doorRr", snap.doorRrOpen)
                j.put("trunkOpen", snap.trunkOpen)
                j.put("seatHd", snap.driverSeatHeat.coerceIn(0, 3))
                j.put("seatVd", snap.driverSeatVent.coerceIn(0, 3))
                j.put("seatHp", snap.passengerSeatHeat.coerceIn(0, 3))
                j.put("seatVp", snap.passengerSeatVent.coerceIn(0, 3))
            }
        }
        return j
    }

    private fun parseAndStoreTelemetry(jsonStr: String, channel: String) {
        runCatching {
            val j = JSONObject(jsonStr)
            val ctrlCmd = j.optString("ctrlCmd")
            if (ctrlCmd.isNotBlank()) {
                val ctrlVal = j.optString("ctrlVal")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching { onRemoteControlCommand?.invoke(ctrlCmd, ctrlVal) }
                }
                return@runCatching
            }
            updateMergedWebJson(jsonStr)
            val nowMs = System.currentTimeMillis()
            _state.update { cur ->
                val prev = cur.received ?: ReceivedTelemetryView()
                val nextFuelNoData = if (j.has("fuelNoData")) j.optBoolean("fuelNoData", false) else prev.fuelNoData
                val view = prev.copy(
                    timestampMs = j.optLong("ts", nowMs),
                    sourceChannel = channel,
                    speedKmh = if (j.has("speed")) j.optInt("speed") else prev.speedKmh,
                    rpm = if (j.has("rpm")) j.optInt("rpm") else prev.rpm,
                    gear = if (j.has("gear")) j.optString("gear") else prev.gear,
                    steeringAngleRaw = optFiniteFloat(j, "steer", prev.steeringAngleRaw),
                    tpmsFl = optFiniteFloat(j, "tpmsFl", prev.tpmsFl),
                    tpmsFr = optFiniteFloat(j, "tpmsFr", prev.tpmsFr),
                    tpmsRl = optFiniteFloat(j, "tpmsRl", prev.tpmsRl),
                    tpmsRr = optFiniteFloat(j, "tpmsRr", prev.tpmsRr),
                    tpmsFlTempC = if (j.has("tpmsFlT")) j.optInt("tpmsFlT") else prev.tpmsFlTempC,
                    tpmsFrTempC = if (j.has("tpmsFrT")) j.optInt("tpmsFrT") else prev.tpmsFrTempC,
                    tpmsRlTempC = if (j.has("tpmsRlT")) j.optInt("tpmsRlT") else prev.tpmsRlTempC,
                    tpmsRrTempC = if (j.has("tpmsRrT")) j.optInt("tpmsRrT") else prev.tpmsRrTempC,
                    tpmsIsLive = if (j.has("tpmsLive")) j.optBoolean("tpmsLive") else prev.tpmsIsLive,
                    fuelPct = optFiniteFloat(j, "fuelPct", prev.fuelPct)?.takeIf { it in 0f..100f } ?: prev.fuelPct,
                    fuelLiters = optFiniteFloat(j, "fuelL", prev.fuelLiters)?.takeIf { it in 0f..120f } ?: prev.fuelLiters,
                    rangeKm = if (j.has("rangeKm")) j.optInt("rangeKm").takeIf { it in 1..2000 } ?: prev.rangeKm else prev.rangeKm,
                    odoKm = if (j.has("odoKm")) j.optInt("odoKm").takeIf { it in 1..999999 } ?: prev.odoKm else prev.odoKm,
                    avgFuelL100 = optFiniteFloat(j, "avgFuel", prev.avgFuelL100)?.takeIf { it in 0.1f..60f } ?: prev.avgFuelL100,
                    oilLevelPct = if (j.has("oilPct")) j.optInt("oilPct").takeIf { it in 0..100 } ?: prev.oilLevelPct else prev.oilLevelPct,
                    maintKm = if (j.has("maintKm")) j.optInt("maintKm").takeIf { it in 0..100000 } ?: prev.maintKm else prev.maintKm,
                    maintDays = if (j.has("maintDays")) j.optInt("maintDays").takeIf { it in 0..1500 } ?: prev.maintDays else prev.maintDays,
                    indoorC = optFiniteFloat(j, "indoorC", prev.indoorC),
                    ambientC = optFiniteFloat(j, "ambientC", prev.ambientC),
                    coolantC = if (j.has("coolantC")) j.optInt("coolantC") else prev.coolantC,
                    voltage = optFiniteFloat(j, "voltage", prev.voltage),
                    accelPct = optFiniteFloat(j, "accelPct", prev.accelPct)?.coerceIn(0f, 100f),
                    brakePct = optFiniteFloat(j, "brakePct", prev.brakePct)?.coerceIn(0f, 100f),
                    doorOpen = if (j.has("doorOpen")) j.optBoolean("doorOpen") else prev.doorOpen,
                    doorFlOpen = if (j.has("doorFl")) j.optBoolean("doorFl") else prev.doorFlOpen,
                    doorFrOpen = if (j.has("doorFr")) j.optBoolean("doorFr") else prev.doorFrOpen,
                    doorRlOpen = if (j.has("doorRl")) j.optBoolean("doorRl") else prev.doorRlOpen,
                    doorRrOpen = if (j.has("doorRr")) j.optBoolean("doorRr") else prev.doorRrOpen,
                    trunkOpen = if (j.has("trunkOpen")) j.optBoolean("trunkOpen") else prev.trunkOpen,
                    fuelNoData = if (j.has("fuelPct")) false else nextFuelNoData,
                    driverSeatHeat = if (j.has("seatHd")) j.optInt("seatHd").coerceIn(0, 3) else prev.driverSeatHeat,
                    driverSeatVent = if (j.has("seatVd")) j.optInt("seatVd").coerceIn(0, 3) else prev.driverSeatVent,
                    passSeatHeat = if (j.has("seatHp")) j.optInt("seatHp").coerceIn(0, 3) else prev.passSeatHeat,
                    passSeatVent = if (j.has("seatVp")) j.optInt("seatVp").coerceIn(0, 3) else prev.passSeatVent
                )
                cur.copy(
                    received = view,
                    lastSyncTimeMs = nowMs
                )
            }
        }
    }

    fun openTransferredFile(context: Context, filePath: String) {
        val f = if (filePath.isNotBlank()) File(filePath) else null
        if (f == null || !f.exists()) {
            CockpitBannerBus.show("文件位于：binzxy / 传输文件（请用文件管理器查看）", CockpitBannerTone.INFO)
            return
        }
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                f
            )
            val ext = f.extension.lowercase(Locale.US)
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            CockpitBannerBus.show("已保存：${f.name}（binzxy / 传输文件）", CockpitBannerTone.INFO)
        }
    }

    private fun appendLog(dir: String, channel: String, name: String, size: String, ok: Boolean, note: String = "", filePath: String = "") {
        val item = TransferLogItem(
            time = synchronized(timeFmtLock) { timeFmt.format(Date()) },
            direction = dir,
            channel = channel,
            fileName = name,
            sizeText = size,
            ok = ok,
            note = note,
            filePath = filePath
        )
        _state.update { it.copy(
            transferLogs = (listOf(item) + _state.value.transferLogs).take(15)
        ) }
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
        // 1. 优先读取 Wi-Fi / 热点网卡（解决手机开热点时 WifiManager 返回 0、误拿到移动数据 10.x.x.x 的问题）
        runCatching {
            val wifiOrAp = mutableListOf<String>()
            val lanOthers = mutableListOf<String>()
            val en = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (en.hasMoreElements()) {
                val nif = en.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val n = nif.name.orEmpty().lowercase(Locale.US)
                if (n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("dummy")) continue
                val isWifiOrAp = n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap") || n.startsWith("eth")
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress.orEmpty()
                        if (ip.isBlank() || ip.startsWith("198.18.") || ip.startsWith("169.254.")) continue
                        if (isWifiOrAp) wifiOrAp.add(ip) else lanOthers.add(ip)
                    }
                }
            }
            wifiOrAp.firstOrNull { it.startsWith("192.168.") }?.let { return it }
            wifiOrAp.firstOrNull()?.let { return it }
            lanOthers.firstOrNull { it.startsWith("192.168.") }?.let { return it }
        }
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wm?.connectionInfo?.ipAddress ?: 0
            if (ip != 0) {
                return "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
            }
        }
        return ""
    }

    /** V17.24 获取当前 Wi-Fi/热点默认网关 IP（对方开热点时网关即为对端地址） */
    fun getGatewayIp(context: Context): String = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val gw = wm?.dhcpInfo?.gateway ?: 0
        if (gw != 0) {
            "${gw and 0xff}.${gw shr 8 and 0xff}.${gw shr 16 and 0xff}.${gw shr 24 and 0xff}"
        } else ""
    }.getOrDefault("")

    /**
     * V17.24 上车网络三选一互斥开关：
     * - "wifi"    : 关闭热点，开启 Wi-Fi
     * - "hotspot" : 关闭 Wi-Fi，尝试开启热点（支持 ADB/系统反射，失败则提示手动打开）
     * - "off"     : 不自动改动网络
     */
    fun applyAutoNetMode(context: Context, mode: String, showFeedback: Boolean = false) {
        val app = context.applicationContext
        Thread({
            when (mode) {
                "wifi" -> {
                    setHotspotEnabledReflect(app, false)
                    val ok = runCatching {
                        val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                        @Suppress("DEPRECATION")
                        wm?.setWifiEnabled(true) == true
                    }.getOrDefault(false)
                    if (!ok) {
                        runCatching {
                            kotlinx.coroutines.runBlocking {
                                com.xingyuel.cockpit.adb.LocalAdbClient(app).setWifiEnabled(true)
                            }
                        }
                    }
                    if (showFeedback) {
                        CockpitBannerBus.show("已设为上车自动开启 Wi-Fi（互斥关闭热点）")
                    }
                }
                "hotspot" -> {
                    runCatching {
                        val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                        @Suppress("DEPRECATION")
                        wm?.setWifiEnabled(false)
                    }
                    val ok = setHotspotEnabledReflect(app, true)
                    if (showFeedback) {
                        CockpitBannerBus.show(
                            if (ok) "已设为上车自动开启热点（互斥关闭 Wi-Fi）"
                            else "已尝试开启热点；若系统限制权限请手动开启车机/手机热点，连接后将自动直连",
                            if (ok) CockpitBannerTone.SUCCESS else CockpitBannerTone.INFO
                        )
                    }
                }
                else -> {
                    if (showFeedback) CockpitBannerBus.show("已关闭上车自动开关 Wi-Fi / 热点")
                }
            }
            // 保稳错峰：网络切换后缓冲 1.5s 再刷新 IP 并探活网关/UDP 广播
            if (mode == "wifi" || mode == "hotspot") {
                runCatching { Thread.sleep(1500L) }
                val ip = resolveLocalIp(app)
                _state.update { it.copy(localIp = ip) }
                if (ip.isNotBlank()) scanWifiPeers(app)
            }
        }, "BinzLink-AutoNet").start()
    }

    /** V17.24 保稳错峰自动启动：延迟 5s 再执行网络模式与网关探活，避免抢占老车机开机 CPU */
    fun startAutoNetDeferred(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        val mode = prefs.getString("auto_net_mode", null)
            ?: if (prefs.getBoolean("auto_wifi_on", false)) "wifi" else "off"
        com.xingyuel.cockpit.automation.AutomationPrefs.init(app)
        val autoBt = com.xingyuel.cockpit.automation.AutomationPrefs.current().autoEnableBluetooth
        if (mode == "off" && !autoBt) return
        Thread({
            runCatching { Thread.sleep(5000L) }
            if (autoBt) {
                val btOk = runCatching {
                    val adapter = BluetoothAdapter.getDefaultAdapter()
                    if (adapter != null && !adapter.isEnabled) {
                        @Suppress("DEPRECATION")
                        adapter.enable()
                    } else true
                }.getOrDefault(false)
                val btEnabledNow = runCatching { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true }.getOrDefault(false)
                if (!btEnabledNow) {
                    val adbBt = runCatching {
                        kotlinx.coroutines.runBlocking {
                            com.xingyuel.cockpit.adb.LocalAdbClient(app).execShell("svc bluetooth enable").ok
                        }
                    }.getOrDefault(false)
                    com.xingyuel.cockpit.storage.ProcessLogStore.log("AUTO_NET", "自启蓝牙: adapter=$btOk adb=$adbBt")
                } else {
                    com.xingyuel.cockpit.storage.ProcessLogStore.log("AUTO_NET", "自启蓝牙: 已开启")
                }
            }
            if (mode != "off") {
                com.xingyuel.cockpit.storage.ProcessLogStore.log("AUTO_NET", "执行自启网络模式: $mode")
                applyAutoNetMode(app, mode, showFeedback = false)
            }
        }, "BinzLink-AutoNetBoot").start()
    }

    private fun setHotspotEnabledReflect(context: Context, enable: Boolean): Boolean {
        // 1. 尝试 ConnectivityManager.startTethering / stopTethering（Android 7-9 系统/ADB 权限）
        val okCm = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) ?: return@runCatching false
            if (enable) {
                val cbClass = Class.forName("android.net.ConnectivityManager\$OnStartTetheringCallback")
                val m = cm.javaClass.getMethod("startTethering", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, cbClass)
                m.invoke(cm, 0, false, null)
                true
            } else {
                val m = cm.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType)
                m.invoke(cm, 0)
                true
            }
        }.getOrDefault(false)
        if (okCm) return true
        // 2. 尝试旧版 WifiManager.setWifiApEnabled 反射（Android 7/8/部分车机 ROM）
        return runCatching {
            val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return@runCatching false
            val m = wm.javaClass.getMethod("setWifiApEnabled", android.net.wifi.WifiConfiguration::class.java, Boolean::class.javaPrimitiveType)
            m.invoke(wm, null, enable) == true
        }.getOrDefault(false)
    }
}
