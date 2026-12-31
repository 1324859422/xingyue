package com.xingyuel.cockpit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.link.LinkTransferCategory
import com.xingyuel.cockpit.link.LinkUiState

/**
 * V16.86 统一双机通道互传弹窗（音频 / 壁纸屏保 / 仪表表盘三端共用）：
 * - 发送给对方：选择本机对应格式文件 → 向对端发起接收申请 → 对端确认后自动传输并自动导入目标库
 * - 向对方申请接收：向对端发起文件索取申请 → 对端确认并选文件后回传至本机并自动导入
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.92f else 0.56f)
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(modalBg)
                .border(1.4.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                .noRippleClickable {}
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶栏：标题 + 双机通道状态胶囊 + 关闭
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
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
                        overflow = TextOverflow.Ellipsis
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
                        .clip(RoundedCornerShape(50))
                        .background(bgCard)
                        .border(1.dp, border, RoundedCornerShape(50))
                        .bubbleClickable { onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("关闭", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                                .height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(accent)
                                .bubbleClickable {
                                    onDismiss()
                                    onOpenLinkSettings()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("前往连接双机通道", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        if (!extraFallbackLabel.isNullOrBlank() && onExtraFallbackClick != null) {
                            Box(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(bgCard)
                                    .border(1.dp, border, RoundedCornerShape(50))
                                    .bubbleClickable {
                                        onDismiss()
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
                            .bubbleClickable { onRequestSend() }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("发送给对方", color = accent, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accent)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("申请发送", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                            .bubbleClickable { onRequestReceive() }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("向对方索取", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("申请接收", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                                        onDismiss()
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
