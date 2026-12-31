package com.xingyuel.cockpit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingyuel.cockpit.link.LinkTransferCategory
import com.xingyuel.cockpit.link.LinkUiState

/**
 * V16.88 统一双机通道互传弹窗（音频 / 壁纸屏保 / 仪表表盘三端共用）：
 * - 使用独立顶层 Dialog 窗口承载，彻底隔绝底层侧边导航栏与「一键导入」等按钮的点击穿透
 * - 外部遮罩静默吞掉误触，仅点「关闭」或系统返回键关闭，且带防连点保护
 */
@Composable
fun DualLinkTransferModal(
    category: LinkTransferCategory,
    linkState: LinkUiState,
    modalBg: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    accentSoft: Color,
    onRequestSend: () -> Unit,
    onRequestReceive: () -> Unit,
    onOpenLinkSettings: () -> Unit,
    extraFallbackLabel: String? = null,
    onExtraFallbackClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    val connected = linkState.isAnyConnected
    val connLabel = linkState.activeChannelLabel ?: "未连接"
    var dismissing by remember { mutableStateOf(false) }
    val safeDismiss: () -> Unit = {
        if (!dismissing) {
            dismissing = true
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = safeDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .noRippleClickable {}
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 620.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(modalBg)
                    .border(1.4.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 顶栏：标题 + 双机通道状态胶囊 + 加大热区关闭按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (connected) accent else Color(0xFFF59E0B))
                        )
                        Text(
                            text = "双机互传 · ${category.label}",
                            color = textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (connected) accentSoft else Color(0x24F59E0B))
                                .border(
                                    1.dp,
                                    if (connected) accent.copy(alpha = 0.5f) else Color(0x88F59E0B),
                                    RoundedCornerShape(50)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (connected) "已连 $connLabel" else "通道未连",
                                color = if (connected) accent else Color(0xFFF59E0B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(bgCard)
                            .border(1.dp, border, RoundedCornerShape(50))
                            .bubbleClickable { safeDismiss() }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "关闭",
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 格式提示条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = category.formatHint,
                        color = textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                // 未连接时给出醒目引导卡；已连接时并排展示「发送给对方」与「申请接收」
                if (!connected) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x1AF59E0B))
                            .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "当前尚未连接车机 ↔ 手机双机通道",
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "请先在双机通道中连接同一 Wi-Fi（推荐，速度快）或蓝牙，连接后即可直接互传并自动导入${category.label}。",
                            color = textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(accent)
                                    .bubbleClickable {
                                        safeDismiss()
                                        onOpenLinkSettings()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("前往连接双机通道", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            if (!extraFallbackLabel.isNullOrBlank() && onExtraFallbackClick != null) {
                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(bgCard)
                                        .border(1.dp, border, RoundedCornerShape(50))
                                        .bubbleClickable {
                                            safeDismiss()
                                            onExtraFallbackClick()
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(extraFallbackLabel, color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    val sendCard: @Composable (Modifier) -> Unit = { mod ->
                        Column(
                            modifier = mod
                                .clip(RoundedCornerShape(16.dp))
                                .background(accentSoft)
                                .border(1.2.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                                .bubbleClickable {
                                    if (!dismissing) {
                                        dismissing = true
                                        onRequestSend()
                                    }
                                }
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("发送给对方", color = accent, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f, fill = false))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(accent)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("申请发送", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            Text(
                                text = "选择本机${category.shortLabel}，向对方发起接收确认，同意后自动传过去并入库。",
                                color = textSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                    }
                    val recvCard: @Composable (Modifier) -> Unit = { mod ->
                        Column(
                            modifier = mod
                                .clip(RoundedCornerShape(16.dp))
                                .background(bgCard)
                                .border(1.2.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .bubbleClickable {
                                    if (!dismissing) {
                                        onRequestReceive()
                                    }
                                }
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("向对方索取", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f, fill = false))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(accent.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("申请接收", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            Text(
                                text = "向对方弹出选文件申请，对方选好${category.shortLabel}确认后直接传回本机并入库。",
                                color = textSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                    }

                    if (isCompact) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            sendCard(Modifier.fillMaxWidth())
                            recvCard(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            sendCard(Modifier.weight(1f))
                            recvCard(Modifier.weight(1f))
                        }
                    }

                    val liveHint = linkState.pendingOutgoingHint.ifBlank { linkState.statusHint }
                    if (liveHint.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgCard)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = liveHint,
                                color = textSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!extraFallbackLabel.isNullOrBlank() && onExtraFallbackClick != null) {
                                Text(
                                    text = extraFallbackLabel,
                                    color = accent,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .bubbleClickable {
                                            safeDismiss()
                                            onExtraFallbackClick()
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
