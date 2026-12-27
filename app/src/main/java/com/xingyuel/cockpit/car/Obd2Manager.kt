package com.xingyuel.cockpit.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class PairedBtDevice(val name: String, val address: String)

data class ObdTelemetry(
    val speedKmh: Int? = null,
    val rpm: Int? = null,
    val coolantC: Int? = null,
    val voltage: Float? = null
)

/**
 * 标准蓝牙 ELM327 OBD2 只读采集器（绝不写车、不清除故障码）
 * 兜底方案：当车机未 root 或原厂接口读不到车速/转速/电压/水温时，插上几十元的 ELM327 蓝牙盒子即可直读。
 */
class Obd2Manager(private val context: Context) {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private var socket: BluetoothSocket? = null
    @Volatile
    var connectedDeviceName: String? = null
        private set

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<PairedBtDevice> {
        return try {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = mgr?.adapter ?: return emptyList()
            if (!adapter.isEnabled) return emptyList()
            adapter.bondedDevices.map { d ->
                PairedBtDevice(name = d.name ?: "未知蓝牙设备", address = d.address)
            }.sortedByDescending { it.name.contains("OBD", true) || it.name.contains("ELM", true) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun connectAndPoll(
        address: String,
        onStatus: (String) -> Unit,
        onData: (ObdTelemetry) -> Unit
    ) = withContext(Dispatchers.IO) {
        disconnect()
        try {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = mgr?.adapter ?: run {
                onStatus("未检测到蓝牙模块")
                return@withContext
            }
            val device: BluetoothDevice = adapter.getRemoteDevice(address)
            onStatus("正在连接 ${device.name ?: address}...")
            val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
            runCatching { adapter.cancelDiscovery() }
            s.connect()
            socket = s
            connectedDeviceName = device.name ?: address

            val out = s.outputStream
            val input = s.inputStream

            // 初始化 ELM327
            sendAt(out, input, "ATZ")
            delay(300)
            sendAt(out, input, "ATE0")
            sendAt(out, input, "ATL0")
            sendAt(out, input, "ATSP0")
            onStatus("OBD2 已连接：${connectedDeviceName}")

            while (isActive && s.isConnected) {
                val spdRaw = sendAt(out, input, "010D")
                val rpmRaw = sendAt(out, input, "010C")
                val tmpRaw = sendAt(out, input, "0105")
                val voltRaw = sendAt(out, input, "ATRV")

                onData(
                    ObdTelemetry(
                        speedKmh = parseSpeed(spdRaw),
                        rpm = parseRpm(rpmRaw),
                        coolantC = parseCoolant(tmpRaw),
                        voltage = parseVoltage(voltRaw)
                    )
                )
                delay(280)
            }
        } catch (e: Throwable) {
            onStatus("OBD2 连接中断：${e.message ?: "请检查盒子通电与蓝牙配对"}")
        } finally {
            disconnect()
        }
    }

    private fun sendAt(out: OutputStream, input: InputStream, cmd: String): String {
        out.write("$cmd".toByteArray())
        out.flush()
        val sb = StringBuilder()
        val buf = ByteArray(128)
        val deadline = System.currentTimeMillis() + 700
        while (System.currentTimeMillis() < deadline) {
            if (input.available() > 0) {
                val n = input.read(buf)
                if (n > 0) {
                    val chunk = String(buf, 0, n)
                    sb.append(chunk)
                    if (chunk.contains('>')) break
                }
            } else {
                Thread.sleep(20)
            }
        }
        return sb.toString()
    }

    private fun parseHexBytes(raw: String, prefix: String): List<Int>? {
        val clean = raw.replace("\s+".toRegex(), "").uppercase()
        val idx = clean.indexOf(prefix)
        if (idx < 0) return null
        val tail = clean.substring(idx + prefix.length)
        val out = mutableListOf<Int>()
        var i = 0
        while (i + 1 < tail.length && out.size < 2) {
            val v = tail.substring(i, i + 2).toIntOrNull(16) ?: break
            out.add(v)
            i += 2
        }
        return out
    }

    private fun parseSpeed(raw: String): Int? = parseHexBytes(raw, "410D")?.firstOrNull()

    private fun parseRpm(raw: String): Int? {
        val b = parseHexBytes(raw, "410C") ?: return null
        return if (b.size >= 2) ((b[0] * 256) + b[1]) / 4 else null
    }

    private fun parseCoolant(raw: String): Int? = parseHexBytes(raw, "4105")?.firstOrNull()?.minus(40)

    private fun parseVoltage(raw: String): Float? {
        val m = Regex("(\d+\.\d+)").find(raw) ?: return null
        return m.groupValues[1].toFloatOrNull()
    }

    fun disconnect() {
        runCatching { socket?.close() }
        socket = null
        connectedDeviceName = null
    }
}
