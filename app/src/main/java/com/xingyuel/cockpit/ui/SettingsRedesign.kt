package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 供设置页弹窗使用的精简应用条目（避免与 MainActivity 内部类循环耦合） */
data class SettingsAppChoice(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap? = null
)

/**
 * 现代 CarPlay / HyperOS 风格分组设置卡片容器：
 * 醒目彩色圆标 + 清晰分组标题 + 柔和圆角卡片
 */
@Composable
fun SettingsGroupCard(
    badge: String,
    badgeColor: Color,
    title: String,
    subtitle: String? = null,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(badgeColor.copy(alpha = 0.18f))
                        .border(1.dp, badgeColor.copy(alpha = 0.38f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badge, color = badgeColor, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(title, color = textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            trailing?.invoke()
        }
        content()
    }
}

/** 分组内统一的开关行 */
@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) accent.copy(alpha = 0.11f) else bgCard)
            .border(1.dp, if (checked) accent.copy(alpha = 0.45f) else border, RoundedCornerShape(12.dp))
            .bubbleClickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // 自绘极简胶囊开关，响应更快更跟手
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(50))
                .background(if (checked) accent else border.copy(alpha = 0.85f))
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/** 分组内统一的点击操作行（右侧带箭头/胶囊文字） */
@Composable
fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    accent: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    highlightAction: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .bubbleClickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (highlightAction) accent else accent.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = actionLabel,
                color = if (highlightAction) Color.White else accent,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * 独立居中弹窗：管理开机自启应用（彻底告别设置页右侧大面积遮挡！）
 * 严格遵循规范：无系统 Dialog、无水波纹发灰背景、丝滑弹性开关动画。
 */
@Composable
fun AutoStartAppsOverlay(
    apps: List<SettingsAppChoice>,
    selectedPkgs: Set<String>,
    skipIfRunning: Boolean,
    onTogglePkg: (String) -> Unit,
    onToggleSkipRunning: () -> Unit,
    onTestRun: () -> Unit,
    modalBg: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onDismiss: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    var onlySelected by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    val animScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { entered = true }

    fun requestDismiss() {
        if (dismissing) return
        dismissing = true
        entered = false
        animScope.launch {
            delay(200L)
            onDismiss()
        }
    }

    val panelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.88f,
        animationSpec = if (entered) {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(190)
        },
        label = "autostart_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (entered) 200 else 180),
        label = "autostart_alpha"
    )

    val filtered = remember(apps, selectedPkgs, onlySelected) {
        if (onlySelected) apps.filter { it.packageName in selectedPkgs } else apps
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.94f else 0.76f)
                .fillMaxHeight(if (isCompact) 0.84f else 0.80f)
                .widthIn(max = 780.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(22.dp))
                .background(modalBg)
                .border(1.5.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("开机自启应用（已选 ${selectedPkgs.size}）", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("勾选后，车机通电启动会自动帮你打开（如高德、网易云）", color = textSecondary, fontSize = 10.5.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFEF4444))
                        .bubbleClickable { requestDismiss() }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text("关闭 ✕", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (onlySelected) accent else bgCard)
                        .border(1.dp, if (onlySelected) accent else border, RoundedCornerShape(50))
                        .bubbleClickable { onlySelected = !onlySelected }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (onlySelected) "仅看已选 (${selectedPkgs.size})" else "显示全部 (${apps.size})",
                        color = if (onlySelected) Color.White else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (skipIfRunning) accent.copy(alpha = 0.16f) else bgCard)
                        .border(1.dp, if (skipIfRunning) accent else border, RoundedCornerShape(50))
                        .bubbleClickable { onToggleSkipRunning() }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (skipIfRunning) "已运行跳过：开" else "已运行跳过：关",
                        color = if (skipIfRunning) accent else textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .bubbleClickable { onTestRun() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("试跑一次", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgCard),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无勾选应用，点击上方「显示全部」即可挑选", color = textSecondary, fontSize = 12.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (isCompact) 3 else 5),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val picked = app.packageName in selectedPkgs
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (picked) accent.copy(alpha = 0.14f) else bgCard)
                                .border(1.2.dp, if (picked) accent else border, RoundedCornerShape(12.dp))
                                .bubbleClickable { onTogglePkg(app.packageName) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Box(modifier = Modifier.align(Alignment.Center)) {
                                    AppMiniIcon(icon = app.icon, sizeDp = 28)
                                }
                                if (picked) {
                                    Text(
                                        "✓",
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    )
                                }
                            }
                            Text(
                                app.label,
                                color = if (picked) accent else textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
