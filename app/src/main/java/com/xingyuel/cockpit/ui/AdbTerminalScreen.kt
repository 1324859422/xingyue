package com.xingyuel.cockpit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.adb.LocalAdbClient
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdbLogEntry(
    val id: Long = System.nanoTime(),
    val timeText: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
    val source: String = "手动",
    val command: String,
    val ok: Boolean,
    val output: String
)

object AdbTerminalStore {
    private const val PREFS = "xyl_adb_prefs"
    private const val KEY_AI_ALLOW = "allow_ai_adb_shell"

    private val BLOCKED_PATTERNS = listOf(
        "rm -rf / ",
        "rm -rf /*",
        "rm -rf /system",
        "rm -rf /data",
        "mkfs",
        "dd if=",
        "reboot bootloader",
        "factory_reset",
        "master_clear"
    )

    fun isAiAllowed(ctx: Context): Boolean =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AI_ALLOW, true)

    fun setAiAllowed(ctx: Context, allow: Boolean) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AI_ALLOW, allow).apply()
    }

    fun isDangerousCommand(cmd: String): Boolean {
        val norm = cmd.trim().lowercase(Locale.US)
        if (norm == "rm -rf /" || norm == "rm -rf /*") return true
        return BLOCKED_PATTERNS.any { norm.contains(it) }
    }
}

/**
 * V15.40.0 本机 ADB 终端（支持手动输入执行 + 实时返回回显 + 豆包 AI 联动执行）
 */
@Composable
fun AdbTerminalScreen(
    adbClient: LocalAdbClient,
    adbConnected: Boolean,
    logs: List<AdbLogEntry>,
    onAppendLog: (AdbLogEntry) -> Unit,
    onClearLogs: () -> Unit,
    onReconnectAdb: () -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    accent: Color,
    accentSoft: Color,
    textPrimary: Color,
    textSecondary: Color,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var cmdInput by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var allowAiAdb by remember { mutableStateOf(AdbTerminalStore.isAiAllowed(context)) }

    fun copyText(label: String, content: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, content))
        onToast("已复制到剪贴板")
    }

    fun runCommand(raw: String, source: String = "手动") {
        val cmd = raw.trim()
        if (cmd.isBlank() || running) return
        if (AdbTerminalStore.isDangerousCommand(cmd)) {
            onAppendLog(
                AdbLogEntry(
                    source = source,
                    command = cmd,
                    ok = false,
                    output = "【安全拦截】检测到高危破坏性命令，已禁止执行。"
                )
            )
            onToast("已拦截高危 ADB 命令")
            return
        }
        running = true
        scope.launch {
            val res = runCatching { adbClient.execShell(cmd) }
                .getOrElse { e ->
                    com.xingyuel.cockpit.adb.AdbExecResult(
                        ok = false,
                        output = "执行异常：${e.javaClass.simpleName}: ${e.message ?: "请检查无线 ADB 连接"}"
                    )
                }
            running = false
            onAppendLog(
                AdbLogEntry(
                    source = source,
                    command = cmd,
                    ok = res.ok,
                    output = res.output.ifBlank { if (res.ok) "（执行成功，无文本输出）" else "（执行失败，无返回信息）" }
                )
            )
        }
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. 顶部连接状态 + 快捷操作栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (adbConnected) Color(0xFF22C55E) else Color(0xFFF59E0B))
                )
                Column {
                    Text(
                        if (adbConnected) "ADB 终端 · 已连接本机 5555" else "ADB 终端 · 未连接（点击右侧重连）",
                        color = textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(adbClient.statusText, color = textSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentSoft)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .bubbleClickable { onReconnectAdb() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("重连", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable {
                            if (logs.isEmpty()) onToast("当前没有可复制的输出")
                            else {
                                val all = logs.joinToString("\n\n") { "[${it.timeText}][${it.source}] $ ${it.command}\n${it.output}" }
                                copyText("adb_logs", all)
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("复制全部", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable { onClearLogs() }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("清屏", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2. 允许豆包 AI 操控 ADB 开关
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bgCard)
                .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 11.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("允许豆包 AI 执行 ADB 命令", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                Text("在 AI 助手直接说“帮我查分辨率/亮度/已装应用”，结果会同步回显在下方", color = textSecondary, fontSize = 9.5.sp)
            }
            Switch(
                checked = allowAiAdb,
                onCheckedChange = {
                    allowAiAdb = it
                    AdbTerminalStore.setAiAllowed(context, it)
                    onToast(if (it) "已允许豆包 AI 调用 ADB" else "已关闭豆包 AI 的 ADB 权限")
                }
            )
        }

        // 3. 命令输入与执行栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgCard)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = textPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (cmdInput.isEmpty()) {
                            Text(
                                "输入 shell 命令（无需写 adb shell），如：wm size",
                                color = textSecondary.copy(alpha = 0.7f),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                )
            }
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (running || cmdInput.isBlank()) accent.copy(alpha = 0.45f) else accent)
                    .bubbleClickable {
                        val toRun = cmdInput
                        cmdInput = ""
                        runCommand(toRun, source = "手动")
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (running) "执行中" else "执行", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        // 4. 常用车机快捷命令条
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "查屏幕ID" to "dumpsys display | grep -E \"mDisplayId=|DisplayDeviceInfo\"",
                "查分辨率" to "wm size; wm density",
                "已装应用" to "pm list packages -3",
                "查亮度" to "settings get system screen_brightness",
                "顶层界面" to "dumpsys activity activities | grep mResumedActivity",
                "系统版本" to "getprop ro.build.display.id",
                "查IP" to "ip addr show wlan0 | grep inet",
                "查内存" to "free -h"
            ).forEach { (label, cmd) ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(999.dp))
                        .bubbleClickable { runCommand(cmd, source = "快捷") }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(label, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 5. 终端实时输出回显区（深色等宽控制台）
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0B1120))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (logs.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "$ 等待执行命令...",
                            color = Color(0xFF64748B),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            "支持手动输入、点上方快捷按钮，或直接在「AI助手」让豆包替你执行并回显结果。",
                            color = Color(0xFF475569),
                            fontSize = 10.sp
                        )
                    }
                }
            } else {
                items(logs, key = { it.id }) { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF111827))
                            .border(1.dp, if (entry.ok) Color(0xFF1E293B) else Color(0x55EF4444), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (entry.ok) "OK" else "ERR",
                                    color = if (entry.ok) Color(0xFF22C55E) else Color(0xFFEF4444),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    "[${entry.source} · ${entry.timeText}]",
                                    color = Color(0xFF64748B),
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                "复制",
                                color = Color(0xFF38BDF8),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    copyText("adb_entry", "$ ${entry.command}\n${entry.output}")
                                }
                            )
                        }
                        Text(
                            "$ ${entry.command}",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            entry.output,
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
