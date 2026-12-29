package com.xingyuel.cockpit.automation

import android.content.Context
import android.os.Environment
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

data class QnxProbeState(
    val busy: Boolean = false,
    val status: String = "未扫描（纯只读模式，绝不修改任何车机文件）",
    val connectedHost: String = "",
    val connectedUser: String = "",
    val kzbCount: Int = 0,
    val backupDir: String = "",
    val logs: List<String> = emptyList()
)

/**
 * 2021款星越L QNX 仪表纯只读扫描与备份工具（V14.8.3）
 *
 * 安全红线：
 * - 全程 100% 只读（严禁执行 mount -uw / rm / cp 写入 /apps / dd 等任何写操作）
 * - 仅用于探明 21 款 QNX 仪表目录结构，并将原厂 .kzb 文件原样备份到车机 Download 目录供离线分析。
 */
object QnxClusterProbe {
    private val executor = Executors.newSingleThreadExecutor()
    private val _state = MutableStateFlow(QnxProbeState())
    val state: StateFlow<QnxProbeState> = _state.asStateFlow()

    private val candidateHosts = listOf(
        "192.168.118.2",
        "192.168.118.1",
        "192.168.1.2",
        "172.16.0.2",
        "10.0.0.2"
    )

    private val candidateCredentials = listOf(
        "adit_jackd_server" to "",
        "root" to "",
        "root" to "root"
    )

    private fun appendLog(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$ts] $line"
        val cur = _state.value
        _state.value = cur.copy(logs = (cur.logs + entry).takeLast(120))
    }

    private fun resolveBackupDir(context: Context): File {
        val publicDir = runCatching {
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = File(dl, "binz_qnx_backup")
            if (!dir.exists()) dir.mkdirs()
            if (dir.exists() && dir.canWrite()) dir else null
        }.getOrNull()
        if (publicDir != null) return publicDir

        val appDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "binz_qnx_backup")
        if (!appDir.exists()) appDir.mkdirs()
        return appDir
    }

    private fun collectLocalInterfaces(): List<String> {
        val list = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        list.add("${nif.name}: ${addr.hostAddress}")
                    }
                }
            }
        }
        return list
    }

    private fun isTcpReachable(host: String, port: Int, timeoutMs: Int = 1500): Boolean {
        return runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    private fun openSshSession(): Triple<Session, String, String>? {
        val reachableHosts = mutableListOf<String>()
        for (h in candidateHosts) {
            if (isTcpReachable(h, 22, 1200)) {
                reachableHosts.add(h)
                appendLog("发现 22 端口开放: $h")
            }
        }
        if (reachableHosts.isEmpty()) {
            appendLog("默认候选 IP 的 22 端口均未响应")
            return null
        }
        for (h in reachableHosts) {
            for ((user, pass) in candidateCredentials) {
                try {
                    val session = JSch().getSession(user, h, 22)
                    session.setPassword(pass)
                    session.setConfig("StrictHostKeyChecking", "no")
                    session.setConfig("PreferredAuthentications", "password,none,keyboard-interactive")
                    session.timeout = 8000
                    session.connect(8000)
                    appendLog("SSH 只读连接成功: $user@$h")
                    return Triple(session, h, user)
                } catch (e: Exception) {
                    appendLog("尝试 $user@$h 失败: ${e.message?.take(60) ?: e.javaClass.simpleName}")
                }
            }
        }
        return null
    }

    private fun execReadOnly(session: Session, command: String, timeoutMs: Long = 10000L): String {
        var channel: ChannelExec? = null
        return try {
            channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(command)
            val out = ByteArrayOutputStream()
            val err = ByteArrayOutputStream()
            channel.outputStream = out
            channel.setErrStream(err)
            channel.connect(6000)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (!channel.isClosed && System.currentTimeMillis() < deadline) {
                Thread.sleep(60)
            }
            val std = out.toString("UTF-8").trim()
            val errStr = err.toString("UTF-8").trim()
            if (errStr.isBlank()) std else "$std\n[stderr] $errStr".trim()
        } catch (e: Exception) {
            "[exec error] ${e.message ?: e.javaClass.simpleName}"
        } finally {
            runCatching { channel?.disconnect() }
        }
    }

    /**
     * 第一步：纯只读扫描 QNX 仪表目录结构，导出 qnx_scan_report.txt
     */
    fun probeReadOnly(context: Context) {
        if (_state.value.busy) return
        val appCtx = context.applicationContext
        _state.value = _state.value.copy(
            busy = true,
            status = "正在只读扫描车机网络与 QNX 仪表目录...",
            logs = emptyList()
        )
        executor.execute {
            val outDir = resolveBackupDir(appCtx)
            val report = StringBuilder()
            report.appendLine("=== Binz QNX 仪表纯只读扫描报告 ===")
            report.appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            report.appendLine("说明: 全程仅执行只读查询，未挂载可写、未修改任何车机文件。")
            report.appendLine()

            val ifaces = collectLocalInterfaces()
            report.appendLine("[1] Android 本机网络接口:")
            if (ifaces.isEmpty()) {
                report.appendLine("  (未检测到非回环 IPv4 接口)")
            } else {
                ifaces.forEach {
                    report.appendLine("  $it")
                    appendLog("网卡 $it")
                }
            }
            report.appendLine()

            val conn = openSshSession()
            if (conn == null) {
                report.appendLine("[2] QNX SSH 连接结果: 未连通")
                val reportFile = File(outDir, "qnx_scan_report.txt")
                runCatching { reportFile.writeText(report.toString(), Charsets.UTF_8) }
                _state.value = _state.value.copy(
                    busy = false,
                    status = "未连上 QNX SSH（已保存网卡报告到 ${reportFile.name}）",
                    backupDir = outDir.absolutePath
                )
                return@execute
            }

            val (session, host, user) = conn
            try {
                val sysInfo = execReadOnly(session, "uname -a; id; hostname")
                report.appendLine("[2] QNX 系统信息 ($user@$host):")
                report.appendLine(sysInfo)
                report.appendLine()
                appendLog("系统: ${sysInfo.lineSequence().firstOrNull().orEmpty().take(70)}")

                val appsLs = execReadOnly(session, "ls -la /apps /apps/cluster 2>&1")
                report.appendLine("[3] /apps 与 /apps/cluster 目录:")
                report.appendLine(appsLs)
                report.appendLine()

                val kzbList = execReadOnly(
                    session,
                    "find /apps/cluster -maxdepth 6 -name '*.kzb' 2>/dev/null | head -n 100",
                    15000L
                )
                val fallbackKzb = if (kzbList.isBlank()) {
                    execReadOnly(session, "find /apps -maxdepth 6 -name '*.kzb' 2>/dev/null | head -n 100", 15000L)
                } else {
                    kzbList
                }
                val kzbLines = fallbackKzb.lineSequence().map { it.trim() }.filter { it.endsWith(".kzb") }.toList()
                report.appendLine("[4] 发现的 .kzb 仪表资源 (${kzbLines.size} 个):")
                if (kzbLines.isEmpty()) {
                    report.appendLine("  (未在 /apps 下发现 .kzb，补充扫描 /apps/cluster 文件清单)")
                    report.appendLine(execReadOnly(session, "find /apps/cluster -maxdepth 4 2>/dev/null | head -n 120", 12000L))
                } else {
                    kzbLines.forEach { report.appendLine("  $it") }
                }
                report.appendLine()
                appendLog("共发现 ${kzbLines.size} 个 .kzb 文件")

                val procInfo = execReadOnly(session, "ps -A 2>&1 | grep -iE 'cluster|hmi|kanzi|avm' | head -n 30")
                report.appendLine("[5] 仪表相关进程:")
                report.appendLine(procInfo)
                report.appendLine()

                val mountInfo = execReadOnly(session, "mount 2>&1 | head -n 25")
                report.appendLine("[6] 分区挂载状态(只读参考):")
                report.appendLine(mountInfo)

                val reportFile = File(outDir, "qnx_scan_report.txt")
                runCatching { reportFile.writeText(report.toString(), Charsets.UTF_8) }
                appendLog("报告已保存: ${reportFile.absolutePath}")

                _state.value = _state.value.copy(
                    busy = false,
                    status = "扫描完成：已连通 $host，发现 ${kzbLines.size} 个 .kzb 文件",
                    connectedHost = host,
                    connectedUser = user,
                    kzbCount = kzbLines.size,
                    backupDir = outDir.absolutePath
                )
            } finally {
                runCatching { session.disconnect() }
            }
        }
    }

    /**
     * 第二步：纯只读拉取原厂 .kzb 文件备份到车机 Download/binz_qnx_backup/files/
     */
    fun backupKzbFilesReadOnly(context: Context) {
        if (_state.value.busy) return
        val appCtx = context.applicationContext
        _state.value = _state.value.copy(
            busy = true,
            status = "正在纯只读拉取原厂 .kzb 备份...",
            logs = emptyList()
        )
        executor.execute {
            val outDir = resolveBackupDir(appCtx)
            val filesDir = File(outDir, "files").apply { if (!exists()) mkdirs() }
            val conn = openSshSession()
            if (conn == null) {
                _state.value = _state.value.copy(
                    busy = false,
                    status = "备份失败：未连上 QNX SSH",
                    backupDir = outDir.absolutePath
                )
                return@execute
            }

            val (session, host, user) = conn
            var sftp: ChannelSftp? = null
            try {
                val rawList = execReadOnly(
                    session,
                    "find /apps/cluster -maxdepth 6 -name '*.kzb' 2>/dev/null | head -n 40",
                    15000L
                ).ifBlank {
                    execReadOnly(session, "find /apps -maxdepth 6 -name '*.kzb' 2>/dev/null | head -n 40", 15000L)
                }
                val paths = rawList.lineSequence().map { it.trim() }.filter { it.endsWith(".kzb") }.toList()
                if (paths.isEmpty()) {
                    appendLog("未找到可备份的 .kzb 文件")
                    _state.value = _state.value.copy(
                        busy = false,
                        status = "已连上 $host，但未找到 .kzb 文件（请先看扫描报告）",
                        connectedHost = host,
                        connectedUser = user,
                        backupDir = outDir.absolutePath
                    )
                    return@execute
                }

                sftp = session.openChannel("sftp") as ChannelSftp
                sftp.connect(8000)

                val manifest = StringBuilder()
                manifest.appendLine("=== Binz QNX 原厂 .kzb 只读备份清单 ===")
                manifest.appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
                manifest.appendLine("主机: $user@$host")
                manifest.appendLine()

                var okCount = 0
                val maxSingleBytes = 60L * 1024L * 1024L
                for ((idx, remotePath) in paths.withIndex()) {
                    val attrs = runCatching { sftp.lstat(remotePath) }.getOrNull()
                    val size = attrs?.size ?: -1L
                    if (size > maxSingleBytes) {
                        appendLog("跳过超大文件(${size / 1024 / 1024}MB): $remotePath")
                        manifest.appendLine("[SKIP_LARGE] $remotePath ($size bytes)")
                        continue
                    }
                    val safeName = remotePath.trimStart('/').replace('/', '_')
                    val target = File(filesDir, safeName)
                    appendLog("[${idx + 1}/${paths.size}] 拉取 ${remotePath.substringAfterLast('/')} ...")
                    val pulled = runCatching {
                        sftp.get(remotePath, target.absolutePath)
                        true
                    }.getOrDefault(false)
                    if (pulled && target.exists()) {
                        okCount++
                        val cksum = execReadOnly(session, "cksum '$remotePath' 2>/dev/null", 6000L)
                        manifest.appendLine("[OK] $remotePath -> files/$safeName | size=${target.length()} | cksum=$cksum")
                    } else {
                        appendLog("拉取失败: $remotePath")
                        manifest.appendLine("[FAIL] $remotePath")
                    }
                }

                val manifestFile = File(outDir, "backup_manifest.txt")
                runCatching { manifestFile.writeText(manifest.toString(), Charsets.UTF_8) }
                appendLog("只读备份完成：成功 $okCount/${paths.size} 个")

                _state.value = _state.value.copy(
                    busy = false,
                    status = "原厂只读备份完成：$okCount/${paths.size} 个 .kzb 已存至 Download/binz_qnx_backup",
                    connectedHost = host,
                    connectedUser = user,
                    kzbCount = okCount,
                    backupDir = outDir.absolutePath
                )
            } catch (e: Exception) {
                appendLog("备份异常: ${e.message ?: e.javaClass.simpleName}")
                _state.value = _state.value.copy(
                    busy = false,
                    status = "备份异常：${e.message?.take(60) ?: e.javaClass.simpleName}",
                    backupDir = outDir.absolutePath
                )
            } finally {
                runCatching { sftp?.disconnect() }
                runCatching { session.disconnect() }
            }
        }
    }
}
