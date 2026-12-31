package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.xingyuel.cockpit.sound.UiClickSoundEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 全局自适应紧凑布局标记（手机竖屏或星越L车机分屏窄窗时自动为 true） */
val LocalCompactLayout = staticCompositionLocalOf { false }

/**
 * 气泡式弹性点击反馈：按下时柔和缩放，松开时带果冻弹簧回弹，无需系统 Toast 弹窗即可感知点中！
 */
fun Modifier.bubbleClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bubble_scale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "bubble_alpha"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = pressAlpha
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                runCatching { UiClickSoundEngine.play() }
                onClick()
            }
        )
}

/** V15.8.0 顶部居中灵动岛式磨砂胶囊反馈总控（全面替代原生白色 Toast，永不堆积、不遮挡弹窗） */
enum class CockpitBannerTone { SUCCESS, INFO, ERROR }

data class CockpitBannerMessage(
    val id: Long,
    val text: String,
    val tone: CockpitBannerTone
)

object CockpitBannerBus {
    private val _items = MutableStateFlow<List<CockpitBannerMessage>>(emptyList())
    val items: StateFlow<List<CockpitBannerMessage>> = _items.asStateFlow()

    private val _interactionHeld = MutableStateFlow(false)
    val interactionHeld: StateFlow<Boolean> = _interactionHeld.asStateFlow()
    private var holdCounter = 0
    private var seq = 0L

    fun setInteractionHold(holding: Boolean) {
        holdCounter = if (holding) (holdCounter + 1) else (holdCounter - 1).coerceAtLeast(0)
        _interactionHeld.value = holdCounter > 0
    }

    fun show(rawText: String, tone: CockpitBannerTone? = null) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val inferred = tone ?: when {
            clean.contains("失败") || clean.contains("未响应") || clean.contains("错误") || clean.contains("无法") || clean.contains("异常") ->
                CockpitBannerTone.ERROR
            clean.contains("取消") || clean.contains("请确认") || clean.contains("未连接") || clean.contains("需在") ||
                clean.contains("已暂停") || clean.contains("未内置") || clean.contains("未配置") || clean.contains("未启用") ||
                clean.contains("未授予") || clean.contains("缺少") || clean.contains("待填") || clean.contains("请先") ||
                clean.contains("请点") || clean.contains("白名单") ->
                CockpitBannerTone.INFO
            else -> CockpitBannerTone.SUCCESS
        }
        seq += 1L
        // V16.3 禁止提示叠罗汉：单槽位平滑覆盖，同一时间只显示 1 条
        _items.value = listOf(CockpitBannerMessage(id = seq, text = clean, tone = inferred))
    }

    fun dismiss(id: Long? = null) {
        _items.value = if (id == null) emptyList() else _items.value.filterNot { it.id == id }
    }
}

/** 无水波纹/无发灰点击（专用于弹窗外部半透明遮罩，彻底消除长按或点击空白处发灰闪烁） */
fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    this.clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick
    )
}

/**
 * 语义化档位渐进色阶（1/2/3 档按功能强弱变色）：
 * - 加热：暖黄 -> 活力橙 -> 炽热红
 * - 通风/吹风：微风浅青 -> 冰蓝中风 -> 深蓝强风
 */
fun heatLevelColor(level: Int): Color = when (level) {
    1 -> Color(0xFFF59E0B) // 浅暖黄橙
    2 -> Color(0xFFF97316) // 活力橙
    3 -> Color(0xFFEF4444) // 炽热红
    else -> Color(0xFF475569)
}

fun ventLevelColor(level: Int): Color = when (level) {
    1 -> Color(0xFF38BDF8) // 微风浅青
    2 -> Color(0xFF0EA5E9) // 清爽冰蓝
    3 -> Color(0xFF2563EB) // 强风深蓝
    else -> Color(0xFF475569)
}

enum class CockpitUiStyle(
    val id: String,
    val label: String,
    val subtitle: String,
    val swatchColors: List<Color>
) {
    CARPLAY(
        id = "carplay",
        label = "经典 CarPlay",
        subtitle = "极简中性 · 18dp 均衡圆角",
        swatchColors = listOf(Color(0xFFEEF1F5), Color(0xFF3B82F6))
    ),
    ICE_BLUE(
        id = "iceblue",
        label = "冰蓝轻盈",
        subtitle = "冷冽钢蓝 · 14dp 利落切角",
        swatchColors = listOf(Color(0xFFDCE7F5), Color(0xFF4A78B5))
    ),
    AURORA(
        id = "aurora",
        label = "弥散流光",
        subtitle = "磨砂浮层 · 24dp 柔光玻璃",
        swatchColors = listOf(Color(0xFF8EA870), Color(0xFFC48B5C))
    ),
    FOREST_MIST(
        id = "forest",
        label = "青岚森屿",
        subtitle = "北欧鼠尾草 · 20dp 静谧质感",
        swatchColors = listOf(Color(0xFF9EC5B9), Color(0xFF2D6A62))
    ),
    SUNSET_ROSE(
        id = "sunset",
        label = "落日霞光",
        subtitle = "低饱和暮粉 · 22dp 氛围座舱",
        swatchColors = listOf(Color(0xFFDDB7B5), Color(0xFFB55D63))
    ),
    DARK_KNIGHT(
        id = "dark_knight",
        label = "黑武士战斗风",
        subtitle = "哑光碳纤 · 10dp 机甲硬朗",
        swatchColors = listOf(Color(0xFF15171C), Color(0xFFC84349))
    ),
    DEEP_BLUE(
        id = "deep_blue",
        label = "深蓝科技",
        subtitle = "午夜深海蓝 · 16dp 护眼座舱",
        swatchColors = listOf(Color(0xFF0E1B30), Color(0xFF5FA8D3))
    ),
    KAWAII_CREAM(
        id = "kawaii",
        label = "软萌卡哇伊",
        subtitle = "丝绒干枯粉 · 26dp 奶油气泡",
        swatchColors = listOf(Color(0xFFF3DCE5), Color(0xFFC97896))
    );

    companion object {
        fun fromId(id: String?): CockpitUiStyle =
            entries.firstOrNull { it.id == id } ?: DEEP_BLUE
    }
}

data class CockpitPalette(
    val style: CockpitUiStyle,
    val isDark: Boolean,
    val bgMain: Color,
    val bgBrush: Brush,
    val bgPanel: Color,
    val bgCard: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val green: Color,
    val greenSoft: Color,
    val orange: Color,
    val orangeSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val navActiveBg: Color,
    val navActiveText: Color,
    val mediaCardBrush: Brush,
    val mediaTextPrimary: Color,
    val mediaTextSecondary: Color,
    val mediaLyricActive: Color,
    val mediaBtnBg: Color,
    val mediaPrimaryBtnBg: Color,
    val mediaPrimaryBtnText: Color,
    val volFillBrush: Brush,
    val modalBg: Color,
    val modalTextPrimary: Color,
    val modalTextSecondary: Color,
    val modalItemBg: Color,
    val telemetryTileBrushes: List<Brush>,
    val telemetryTileLightText: Boolean,
    val cardCornerDp: Int,
    val borderWidthDp: Float = 1f,
    val useMonoNums: Boolean = false
)

fun resolveCockpitPalette(style: CockpitUiStyle, dark: Boolean): CockpitPalette {
    return when (style) {
        CockpitUiStyle.CARPLAY -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFEEF2F7),
                    bgBrush = Brush.verticalGradient(listOf(Color(0xFFEEF2F7), Color(0xFFE9EEF5))),
                    bgPanel = Color(0xFFFFFFFF),
                    bgCard = Color(0xFFF4F6FA),
                    border = Color(0xFFE2E6EE),
                    textPrimary = Color(0xFF1D1D1F),
                    textSecondary = Color(0xFF6E6E73),
                    accent = Color(0xFF007AFF),
                    accentSoft = Color(0x1E007AFF),
                    green = Color(0xFF28A745),
                    greenSoft = Color(0x2234C759),
                    orange = Color(0xFFFF6B35),
                    orangeSoft = Color(0x22FF6B35),
                    danger = Color(0xFFFF3B30),
                    dangerSoft = Color(0x22FF3B30),
                    navActiveBg = Color(0x1E007AFF),
                    navActiveText = Color(0xFF007AFF),
                    mediaCardBrush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFFFF))),
                    mediaTextPrimary = Color(0xFF1D1D1F),
                    mediaTextSecondary = Color(0xFF6E6E73),
                    mediaLyricActive = Color(0xFF007AFF),
                    mediaBtnBg = Color(0xFFF4F6FA),
                    mediaPrimaryBtnBg = Color(0xFF007AFF),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF007AFF))),
                    modalBg = Color(0xFFFFFFFF),
                    modalTextPrimary = Color(0xFF1D1D1F),
                    modalTextSecondary = Color(0xFF6E6E73),
                    modalItemBg = Color(0xFFF4F6FA),
                    telemetryTileBrushes = List(4) { Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFFFF))) },
                    telemetryTileLightText = false,
                    cardCornerDp = 18
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF0F1116),
                    bgBrush = Brush.verticalGradient(listOf(Color(0xFF0F1116), Color(0xFF141821))),
                    bgPanel = Color(0xFF1B1F27),
                    bgCard = Color(0xFF242933),
                    border = Color(0xFF323846),
                    textPrimary = Color(0xFFF5F5F7),
                    textSecondary = Color(0xFF9CA3AF),
                    accent = Color(0xFF0A84FF),
                    accentSoft = Color(0x2E0A84FF),
                    green = Color(0xFF30D158),
                    greenSoft = Color(0x2830D158),
                    orange = Color(0xFFFF7A45),
                    orangeSoft = Color(0x28FF7A45),
                    danger = Color(0xFFFF453A),
                    dangerSoft = Color(0x28FF453A),
                    navActiveBg = Color(0x2E0A84FF),
                    navActiveText = Color(0xFF4DA3FF),
                    mediaCardBrush = Brush.verticalGradient(listOf(Color(0xFF1B1F27), Color(0xFF1B1F27))),
                    mediaTextPrimary = Color(0xFFF5F5F7),
                    mediaTextSecondary = Color(0xFF9CA3AF),
                    mediaLyricActive = Color(0xFF4DA3FF),
                    mediaBtnBg = Color(0xFF242933),
                    mediaPrimaryBtnBg = Color(0xFF0A84FF),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF0A84FF))),
                    modalBg = Color(0xFF1B1F27),
                    modalTextPrimary = Color(0xFFF5F5F7),
                    modalTextSecondary = Color(0xFF9CA3AF),
                    modalItemBg = Color(0xFF242933),
                    telemetryTileBrushes = List(4) { Brush.verticalGradient(listOf(Color(0xFF1B1F27), Color(0xFF1B1F27))) },
                    telemetryTileLightText = false,
                    cardCornerDp = 18
                )
            }
        }

        CockpitUiStyle.ICE_BLUE -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFEAF2FF),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFFE6F0FF), Color(0xFFF4F8FF), Color(0xFFECF3FE))),
                    bgPanel = Color(0xF5FFFFFF),
                    bgCard = Color(0xFFF1F6FF),
                    border = Color(0x2E3B82F6),
                    textPrimary = Color(0xFF132242),
                    textSecondary = Color(0xFF5B6F99),
                    accent = Color(0xFF2563EB),
                    accentSoft = Color(0x1E2563EB),
                    green = Color(0xFF10B981),
                    greenSoft = Color(0x2010B981),
                    orange = Color(0xFFF97316),
                    orangeSoft = Color(0x20F97316),
                    danger = Color(0xFFEF4444),
                    dangerSoft = Color(0x20EF4444),
                    navActiveBg = Color(0xFF2563EB),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFEFF6FF))),
                    mediaTextPrimary = Color(0xFF132242),
                    mediaTextSecondary = Color(0xFF5B6F99),
                    mediaLyricActive = Color(0xFF2563EB),
                    mediaBtnBg = Color(0xFFEAF2FF),
                    mediaPrimaryBtnBg = Color(0xFF2563EB),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF60A5FA), Color(0xFF2563EB))),
                    modalBg = Color(0xF8F7FAFF),
                    modalTextPrimary = Color(0xFF132242),
                    modalTextSecondary = Color(0xFF5B6F99),
                    modalItemBg = Color(0xFFFFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFFEFF6FF), Color(0xFFDBEAFE))),
                        Brush.linearGradient(listOf(Color(0xFFF5F3FF), Color(0xFFEDE9FE))),
                        Brush.linearGradient(listOf(Color(0xFFFFF7ED), Color(0xFFFFEDD5))),
                        Brush.linearGradient(listOf(Color(0xFFECFDF5), Color(0xFFD1FAE5)))
                    ),
                    telemetryTileLightText = false,
                    cardCornerDp = 20
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF0A1428),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF091326), Color(0xFF0F1E3A), Color(0xFF0B162C))),
                    bgPanel = Color(0xE6132442),
                    bgCard = Color(0xFF1B3057),
                    border = Color(0x3B60A5FA),
                    textPrimary = Color(0xFFEEF5FF),
                    textSecondary = Color(0xFF8FB0E0),
                    accent = Color(0xFF3B82F6),
                    accentSoft = Color(0x333B82F6),
                    green = Color(0xFF34D399),
                    greenSoft = Color(0x2834D399),
                    orange = Color(0xFFFB923C),
                    orangeSoft = Color(0x28FB923C),
                    danger = Color(0xFFF87171),
                    dangerSoft = Color(0x28F87171),
                    navActiveBg = Color(0xFF2563EB),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF162A4D), Color(0xFF1E3A6E))),
                    mediaTextPrimary = Color(0xFFEEF5FF),
                    mediaTextSecondary = Color(0xFF93B4E4),
                    mediaLyricActive = Color(0xFF60A5FA),
                    mediaBtnBg = Color(0xFF1E355E),
                    mediaPrimaryBtnBg = Color(0xFF3B82F6),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF2563EB))),
                    modalBg = Color(0xF511203B),
                    modalTextPrimary = Color(0xFFEEF5FF),
                    modalTextSecondary = Color(0xFF8FB0E0),
                    modalItemBg = Color(0xFF1B3057),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF1D4ED8))),
                        Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFF6D28D9))),
                        Brush.linearGradient(listOf(Color(0xFF9A3412), Color(0xFFC2410C))),
                        Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF047857)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 20
                )
            }
        }

        CockpitUiStyle.AURORA -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFF4F1EA),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFFF3F6E8), Color(0xFFF5F1EB), Color(0xFFF8EDF2))),
                    bgPanel = Color(0xEBFFFDFA),
                    bgCard = Color(0xFFF3EFE6),
                    border = Color(0xCCE7E2D8),
                    textPrimary = Color(0xFF18181B),
                    textSecondary = Color(0xFF64635F),
                    accent = Color(0xFF18181B),
                    accentSoft = Color(0x1818181B),
                    green = Color(0xFF16A34A),
                    greenSoft = Color(0x2884CC16),
                    orange = Color(0xFFEA580C),
                    orangeSoft = Color(0x28FB923C),
                    danger = Color(0xFFE11D48),
                    dangerSoft = Color(0x24E11D48),
                    navActiveBg = Color(0xFF18181B),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF242E1D), Color(0xFF3E3621), Color(0xFF522D21))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xE6FFFFFF),
                    mediaLyricActive = Color(0xFFBEF264),
                    mediaBtnBg = Color(0x44000000),
                    mediaPrimaryBtnBg = Color(0xFFD9F99D),
                    mediaPrimaryBtnText = Color(0xFF18181B),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF84CC16), Color(0xFFEA580C))),
                    modalBg = Color(0xEB3B402D),
                    modalTextPrimary = Color.White,
                    modalTextSecondary = Color(0xCCFFFFFF),
                    modalItemBg = Color(0x24FFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF65A30D), Color(0xFF16A34A))),
                        Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEA580C))),
                        Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFFBE123C))),
                        Brush.linearGradient(listOf(Color(0xFF0D9488), Color(0xFF0284C7)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 22
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF111214),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF131912), Color(0xFF141315), Color(0xFF1B1316))),
                    bgPanel = Color(0xE01F2124),
                    bgCard = Color(0xFF2B2D32),
                    border = Color(0x28FFFFFF),
                    textPrimary = Color(0xFFFAFAF9),
                    textSecondary = Color(0xFFA8A29E),
                    accent = Color(0xFF65A30D),
                    accentSoft = Color(0x2E84CC16),
                    green = Color(0xFF84CC16),
                    greenSoft = Color(0x2884CC16),
                    orange = Color(0xFFFB923C),
                    orangeSoft = Color(0x28FB923C),
                    danger = Color(0xFFFB7185),
                    dangerSoft = Color(0x28FB7185),
                    navActiveBg = Color(0xFFF5F5F4),
                    navActiveText = Color(0xFF18181B),
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF2A361F), Color(0xFF4B3D24), Color(0xFF5D2F27))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xCCFFFFFF),
                    mediaLyricActive = Color(0xFFD9F99D),
                    mediaBtnBg = Color(0x26FFFFFF),
                    mediaPrimaryBtnBg = Color(0xFFBEF264),
                    mediaPrimaryBtnText = Color(0xFF18181B),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFBEF264), Color(0xFFFB923C))),
                    modalBg = Color(0xF02E3424),
                    modalTextPrimary = Color.White,
                    modalTextSecondary = Color(0xCCFFFFFF),
                    modalItemBg = Color(0x22FFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF4D7C0F), Color(0xFF15803D))),
                        Brush.linearGradient(listOf(Color(0xFFD97706), Color(0xFFC2410C))),
                        Brush.linearGradient(listOf(Color(0xFFE11D48), Color(0xFF9F1239))),
                        Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF0369A1)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 22
                )
            }
        }

        CockpitUiStyle.FOREST_MIST -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFEDF5F2),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFFE6F4EF), Color(0xFFF1F7F5), Color(0xFFE8F1EE))),
                    bgPanel = Color(0xF5FFFFFF),
                    bgCard = Color(0xFFEEF6F3),
                    border = Color(0x2B0F766E),
                    textPrimary = Color(0xFF12302B),
                    textSecondary = Color(0xFF52736C),
                    accent = Color(0xFF0F766E),
                    accentSoft = Color(0x1E0F766E),
                    green = Color(0xFF059669),
                    greenSoft = Color(0x22059669),
                    orange = Color(0xFFD97706),
                    orangeSoft = Color(0x22D97706),
                    danger = Color(0xFFDC2626),
                    dangerSoft = Color(0x20DC2626),
                    navActiveBg = Color(0xFF0F766E),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF0F3D38), Color(0xFF115E59))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xCCF0FDFA),
                    mediaLyricActive = Color(0xFF5EEAD4),
                    mediaBtnBg = Color(0x26FFFFFF),
                    mediaPrimaryBtnBg = Color(0xFF5EEAD4),
                    mediaPrimaryBtnText = Color(0xFF0F2F2B),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF5EEAD4), Color(0xFF14B8A6))),
                    modalBg = Color(0xF8F2FBF8),
                    modalTextPrimary = Color(0xFF12302B),
                    modalTextSecondary = Color(0xFF52736C),
                    modalItemBg = Color(0xFFFFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFFCCFBF1), Color(0xFF99F6E4))),
                        Brush.linearGradient(listOf(Color(0xFFD1FAE5), Color(0xFFA7F3D0))),
                        Brush.linearGradient(listOf(Color(0xFFFEF3C7), Color(0xFFFDE68A))),
                        Brush.linearGradient(listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD)))
                    ),
                    telemetryTileLightText = false,
                    cardCornerDp = 20
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF0A1715),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF081412), Color(0xFF0F211E))),
                    bgPanel = Color(0xE8132A26),
                    bgCard = Color(0xFF1B3A35),
                    border = Color(0x362DD4BF),
                    textPrimary = Color(0xFFECFDF5),
                    textSecondary = Color(0xFF8AB5AC),
                    accent = Color(0xFF0D9488),
                    accentSoft = Color(0x2B14B8A6),
                    green = Color(0xFF34D399),
                    greenSoft = Color(0x2834D399),
                    orange = Color(0xFFFBBF24),
                    orangeSoft = Color(0x28FBBF24),
                    danger = Color(0xFFF87171),
                    dangerSoft = Color(0x28F87171),
                    navActiveBg = Color(0xFF14B8A6),
                    navActiveText = Color(0xFF042F2E),
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF0D332E), Color(0xFF134E4A))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xCCCCFBF1),
                    mediaLyricActive = Color(0xFF5EEAD4),
                    mediaBtnBg = Color(0x24FFFFFF),
                    mediaPrimaryBtnBg = Color(0xFF2DD4BF),
                    mediaPrimaryBtnText = Color(0xFF042F2E),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF5EEAD4), Color(0xFF0D9488))),
                    modalBg = Color(0xF5102622),
                    modalTextPrimary = Color(0xFFECFDF5),
                    modalTextSecondary = Color(0xFF8AB5AC),
                    modalItemBg = Color(0xFF1B3A35),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF115E59), Color(0xFF0F766E))),
                        Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF047857))),
                        Brush.linearGradient(listOf(Color(0xFF92400E), Color(0xFFB45309))),
                        Brush.linearGradient(listOf(Color(0xFF075985), Color(0xFF0369A1)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 20
                )
            }
        }

        CockpitUiStyle.SUNSET_ROSE -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFFBF2F0),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFFFFF1F2), Color(0xFFFFF7ED), Color(0xFFFDF2F8))),
                    bgPanel = Color(0xF5FFFFFF),
                    bgCard = Color(0xFFFFF3F0),
                    border = Color(0x2BE11D48),
                    textPrimary = Color(0xFF33151F),
                    textSecondary = Color(0xFF835562),
                    accent = Color(0xFFE11D48),
                    accentSoft = Color(0x1CE11D48),
                    green = Color(0xFF10B981),
                    greenSoft = Color(0x2010B981),
                    orange = Color(0xFFEA580C),
                    orangeSoft = Color(0x22EA580C),
                    danger = Color(0xFFBE123C),
                    dangerSoft = Color(0x22BE123C),
                    navActiveBg = Color(0xFFE11D48),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF9F1239), Color(0xFFE11D48), Color(0xFFF97316))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xD6FFFFFF),
                    mediaLyricActive = Color(0xFFFEF08A),
                    mediaBtnBg = Color(0x2BFFFFFF),
                    mediaPrimaryBtnBg = Color.White,
                    mediaPrimaryBtnText = Color(0xFF9F1239),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFF43F5E), Color(0xFFEA580C))),
                    modalBg = Color(0xF8FFF5F5),
                    modalTextPrimary = Color(0xFF33151F),
                    modalTextSecondary = Color(0xFF835562),
                    modalItemBg = Color(0xFFFFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFFFFE4E6), Color(0xFFFECDD3))),
                        Brush.linearGradient(listOf(Color(0xFFFFEDD5), Color(0xFFFED7AA))),
                        Brush.linearGradient(listOf(Color(0xFFFCE7F3), Color(0xFFFBCFE8))),
                        Brush.linearGradient(listOf(Color(0xFFDCFCE7), Color(0xFFBBF7D0)))
                    ),
                    telemetryTileLightText = false,
                    cardCornerDp = 22
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF171215),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF161114), Color(0xFF1E1619), Color(0xFF191412))),
                    bgPanel = Color(0xEC241B1E),
                    bgCard = Color(0xFF2F2327),
                    border = Color(0x30C78288),
                    textPrimary = Color(0xFFF6F0F0),
                    textSecondary = Color(0xFFB59EA2),
                    accent = Color(0xFFC97B80),
                    accentSoft = Color(0x28C97B80),
                    green = Color(0xFF4CA885),
                    greenSoft = Color(0x244CA885),
                    orange = Color(0xFFD1936B),
                    orangeSoft = Color(0x24D1936B),
                    danger = Color(0xFFD1666F),
                    dangerSoft = Color(0x24D1666F),
                    navActiveBg = Color(0xFFB05F66),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF3E2228), Color(0xFF563036), Color(0xFF4D3226))),
                    mediaTextPrimary = Color(0xFFFBF5F5),
                    mediaTextSecondary = Color(0xCCD8C2C4),
                    mediaLyricActive = Color(0xFFEBD2B0),
                    mediaBtnBg = Color(0x24FFFFFF),
                    mediaPrimaryBtnBg = Color(0xFFD9A39F),
                    mediaPrimaryBtnText = Color(0xFF241317),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFD18A8E), Color(0xFFB8795B))),
                    modalBg = Color(0xF521191C),
                    modalTextPrimary = Color(0xFFF6F0F0),
                    modalTextSecondary = Color(0xFFB59EA2),
                    modalItemBg = Color(0xFF2F2327),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF3B2429), Color(0xFF4B2D32))),
                        Brush.linearGradient(listOf(Color(0xFF3D2A21), Color(0xFF4E3528))),
                        Brush.linearGradient(listOf(Color(0xFF342433), Color(0xFF422D40))),
                        Brush.linearGradient(listOf(Color(0xFF1F312D), Color(0xFF273E38)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 22
                )
            }
        }

        // ===== V14.8.0 默认主题：深蓝科技风（统一深海蓝主视觉 · 护眼不花哨） =====
        CockpitUiStyle.DEEP_BLUE -> {
            if (dark) {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF060D1A),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF050B16), Color(0xFF0A1730), Color(0xFF071122))),
                    bgPanel = Color(0xF00D1B33),
                    bgCard = Color(0xFF132544),
                    border = Color(0x3D38BDF8),
                    textPrimary = Color(0xFFF1F5F9),
                    textSecondary = Color(0xFF94A3B8),
                    accent = Color(0xFF38BDF8),
                    accentSoft = Color(0x2638BDF8),
                    green = Color(0xFF22C55E),
                    greenSoft = Color(0x2422C55E),
                    orange = Color(0xFFF59E0B),
                    orangeSoft = Color(0x26F59E0B),
                    danger = Color(0xFFEF4444),
                    dangerSoft = Color(0x28EF4444),
                    navActiveBg = Color(0x282563EB),
                    navActiveText = Color(0xFF7DD3FC),
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF0D1E3A), Color(0xFF122C54), Color(0xFF0A182E))),
                    mediaTextPrimary = Color(0xFFF8FAFC),
                    mediaTextSecondary = Color(0xB893C5FD),
                    mediaLyricActive = Color(0xFF38BDF8),
                    mediaBtnBg = Color(0x1E38BDF8),
                    mediaPrimaryBtnBg = Color(0xFF2563EB),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF2563EB))),
                    modalBg = Color(0xF50B162B),
                    modalTextPrimary = Color(0xFFF1F5F9),
                    modalTextSecondary = Color(0xFF94A3B8),
                    modalItemBg = Color(0xFF142747),
                    telemetryTileBrushes = List(4) {
                        Brush.linearGradient(listOf(Color(0xFF0F203D), Color(0xFF142A4E)))
                    },
                    telemetryTileLightText = true,
                    cardCornerDp = 16
                )
            } else {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFECF3FC),
                    bgBrush = Brush.verticalGradient(listOf(Color(0xFFECF3FC), Color(0xFFE0ECFA))),
                    bgPanel = Color(0xFFFFFFFF),
                    bgCard = Color(0xFFF1F6FD),
                    border = Color(0xFFCBDCF2),
                    textPrimary = Color(0xFF0F172A),
                    textSecondary = Color(0xFF475569),
                    accent = Color(0xFF0284C7),
                    accentSoft = Color(0x1A0284C7),
                    green = Color(0xFF16A34A),
                    greenSoft = Color(0x1F16A34A),
                    orange = Color(0xFFD97706),
                    orangeSoft = Color(0x1FD97706),
                    danger = Color(0xFFDC2626),
                    dangerSoft = Color(0x1FDC2626),
                    navActiveBg = Color(0x1C0284C7),
                    navActiveText = Color(0xFF0369A1),
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF0F7FF))),
                    mediaTextPrimary = Color(0xFF0F172A),
                    mediaTextSecondary = Color(0xFF475569),
                    mediaLyricActive = Color(0xFF0284C7),
                    mediaBtnBg = Color(0xFFE6F0FB),
                    mediaPrimaryBtnBg = Color(0xFF0284C7),
                    mediaPrimaryBtnText = Color.White,
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF0284C7))),
                    modalBg = Color(0xFFFFFFFF),
                    modalTextPrimary = Color(0xFF0F172A),
                    modalTextSecondary = Color(0xFF475569),
                    modalItemBg = Color(0xFFF1F6FD),
                    telemetryTileBrushes = List(4) {
                        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF4F8FE)))
                    },
                    telemetryTileLightText = false,
                    cardCornerDp = 16
                )
            }
        }

        // ===== NEW #6：黑武士战斗风（哑光碳纤黑 + 低饱和战机红 · 10dp 利落切角） =====
        CockpitUiStyle.DARK_KNIGHT -> {
            CockpitPalette(
                style = style, isDark = true,
                bgMain = Color(0xFF0C0D10),
                bgBrush = Brush.linearGradient(listOf(Color(0xFF0B0C0F), Color(0xFF141114), Color(0xFF0E0F13))),
                bgPanel = Color(0xF215171C),
                bgCard = Color(0xFF1E2128),
                border = Color(0x3DC84349),
                textPrimary = Color(0xFFECEEF2),
                textSecondary = Color(0xFF8E96A4),
                accent = Color(0xFFC84349),
                accentSoft = Color(0x28C84349),
                green = Color(0xFF4AA87A),
                greenSoft = Color(0x224AA87A),
                orange = Color(0xFFD07A48),
                orangeSoft = Color(0x22D07A48),
                danger = Color(0xFFD04A50),
                dangerSoft = Color(0x28D04A50),
                navActiveBg = Color(0xFFB53B41),
                navActiveText = Color.White,
                mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF181216), Color(0xFF2E171D), Color(0xFF151820))),
                mediaTextPrimary = Color(0xFFF3F4F6),
                mediaTextSecondary = Color(0xCCCFB4B8),
                mediaLyricActive = Color(0xFFD87A7E),
                mediaBtnBg = Color(0x22FFFFFF),
                mediaPrimaryBtnBg = Color(0xFFB53B41),
                mediaPrimaryBtnText = Color.White,
                volFillBrush = Brush.verticalGradient(listOf(Color(0xFFC97858), Color(0xFFB53B41))),
                modalBg = Color(0xF5121318),
                modalTextPrimary = Color(0xFFECEEF2),
                modalTextSecondary = Color(0xFF8E96A4),
                modalItemBg = Color(0xFF1E2128),
                telemetryTileBrushes = listOf(
                    Brush.linearGradient(listOf(Color(0xFF1D2027), Color(0xFF271B1F))),
                    Brush.linearGradient(listOf(Color(0xFF26171C), Color(0xFF381C22))),
                    Brush.linearGradient(listOf(Color(0xFF1E1D26), Color(0xFF291D26))),
                    Brush.linearGradient(listOf(Color(0xFF152220), Color(0xFF1B2C29)))
                ),
                telemetryTileLightText = true,
                cardCornerDp = 10,
                borderWidthDp = 1.2f,
                useMonoNums = true
            )
        }

        // ===== NEW #7：软萌卡哇伊风（草莓奶昔 + 马卡龙棉花糖） =====
        CockpitUiStyle.KAWAII_CREAM -> {
            if (!dark) {
                CockpitPalette(
                    style = style, isDark = false,
                    bgMain = Color(0xFFFFF5F8),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFFFFF0F6), Color(0xFFFFFBF0), Color(0xFFF3F0FF))),
                    bgPanel = Color(0xFAFFFFFF),
                    bgCard = Color(0xFFFFF2F7),
                    border = Color(0x40FF6B9D),
                    textPrimary = Color(0xFF4A2538),
                    textSecondary = Color(0xFF9D6B84),
                    accent = Color(0xFFFF6B9D),
                    accentSoft = Color(0x24FF6B9D),
                    green = Color(0xFF10B981),
                    greenSoft = Color(0x2434D399),
                    orange = Color(0xFFF59E0B),
                    orangeSoft = Color(0x28FBBF24),
                    danger = Color(0xFFF43F5E),
                    dangerSoft = Color(0x24F43F5E),
                    navActiveBg = Color(0xFFFF6B9D),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFFEF5A92), Color(0xFFE970A8), Color(0xFFA86BF5))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xF2FFFFFF),
                    mediaLyricActive = Color(0xFFFFF59D),
                    mediaBtnBg = Color(0x454E0E2E),
                    mediaPrimaryBtnBg = Color.White,
                    mediaPrimaryBtnText = Color(0xFFDB2777),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFFF4D8D), Color(0xFFC026D3))),
                    modalBg = Color(0xFAFFF6FA),
                    modalTextPrimary = Color(0xFF4A2538),
                    modalTextSecondary = Color(0xFF9D6B84),
                    modalItemBg = Color(0xFFFFFFFF),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFFFFE4EF), Color(0xFFFFCCE0))),
                        Brush.linearGradient(listOf(Color(0xFFFEF3C7), Color(0xFFFDE68A))),
                        Brush.linearGradient(listOf(Color(0xFFEDE9FE), Color(0xFFDDD6FE))),
                        Brush.linearGradient(listOf(Color(0xFFD1FAE5), Color(0xFFA7F3D0)))
                    ),
                    telemetryTileLightText = false,
                    cardCornerDp = 26
                )
            } else {
                CockpitPalette(
                    style = style, isDark = true,
                    bgMain = Color(0xFF1B151B),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF1D151D), Color(0xFF1A1722), Color(0xFF20161D))),
                    bgPanel = Color(0xEC271E26),
                    bgCard = Color(0xFF332732),
                    border = Color(0x36C98FA7),
                    textPrimary = Color(0xFFF5ECF0),
                    textSecondary = Color(0xFFBFA1B0),
                    accent = Color(0xFFC9809E),
                    accentSoft = Color(0x28C9809E),
                    green = Color(0xFF56B090),
                    greenSoft = Color(0x2456B090),
                    orange = Color(0xFFD6A86E),
                    orangeSoft = Color(0x24D6A86E),
                    danger = Color(0xFFD17386),
                    dangerSoft = Color(0x24D17386),
                    navActiveBg = Color(0xFFB86F8D),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF47273B), Color(0xFF582E47), Color(0xFF3F2B56))),
                    mediaTextPrimary = Color(0xFFFBF5F8),
                    mediaTextSecondary = Color(0xD8D7C0CD),
                    mediaLyricActive = Color(0xFFEBD9A2),
                    mediaBtnBg = Color(0x351F101A),
                    mediaPrimaryBtnBg = Color(0xFFE2B8C9),
                    mediaPrimaryBtnText = Color(0xFF2E1724),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFD18AA8), Color(0xFF966BB5))),
                    modalBg = Color(0xF5241C23),
                    modalTextPrimary = Color(0xFFF5ECF0),
                    modalTextSecondary = Color(0xFFBFA1B0),
                    modalItemBg = Color(0xFF332732),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF442737), Color(0xFF573145))),
                        Brush.linearGradient(listOf(Color(0xFF423222), Color(0xFF543F2A))),
                        Brush.linearGradient(listOf(Color(0xFF35284A), Color(0xFF44335E))),
                        Brush.linearGradient(listOf(Color(0xFF1F3831), Color(0xFF27473E)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 26
                )
            }
        }
    }
}

/**
 * 全局 iOS 级丝滑物理动效规范（仅驱动 graphicsLayer，绝不在动画帧内触发重型布局重算）
 */
object CockpitMotion {
    fun <T> expandSpec() = spring<T>(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessLow
    )

    fun popoverEnter(origin: TransformOrigin = TransformOrigin(0.5f, 0f)) =
        fadeIn(tween(180)) + scaleIn(
            initialScale = 0.90f,
            transformOrigin = origin,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
        )

    fun popoverExit(origin: TransformOrigin = TransformOrigin(0.5f, 0f)) =
        fadeOut(tween(140)) + scaleOut(
            targetScale = 0.94f,
            transformOrigin = origin,
            animationSpec = tween(140)
        )

    fun tabTransform(): ContentTransform =
        (fadeIn(tween(180)) + slideInHorizontally(tween(200)) { it / 16 })
            .togetherWith(fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { -it / 18 })

    fun navTabTransform(): ContentTransform =
        (fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 28 })
            .togetherWith(fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 32 })

    fun modalEnter() =
        fadeIn(tween(200)) + scaleIn(
            initialScale = 0.92f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
        )

    fun modalExit() =
        fadeOut(tween(150)) + scaleOut(
            targetScale = 0.95f,
            animationSpec = tween(150)
        )

    fun sheetEnter() =
        fadeIn(tween(200)) + slideInVertically(
            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
        ) { it / 10 }

    fun sheetExit() =
        fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 12 }
}

enum class AsyncBtnState { IDLE, LOADING, SUCCESS, ERROR }

/**
 * 全局统一异步操作三态加载按钮：
 * - 点击瞬间 Q 弹缩放反馈
 * - LOADING 态平滑淡入转圈 + 文案切换并自动禁用防连点
 * - SUCCESS / ERROR 态丝滑切换语义色与前缀符号
 */
@Composable
fun StatusPillButton(
    text: String,
    state: AsyncBtnState = AsyncBtnState.IDLE,
    loadingText: String = "处理中…",
    successText: String? = null,
    errorText: String? = null,
    accent: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val isLoading = state == AsyncBtnState.LOADING
    val tint = when (state) {
        AsyncBtnState.IDLE, AsyncBtnState.LOADING -> accent
        AsyncBtnState.SUCCESS -> Color(0xFF10B981)
        AsyncBtnState.ERROR -> Color(0xFFEF4444)
    }
    val bgColor = when {
        filled && state != AsyncBtnState.LOADING -> tint
        filled && state == AsyncBtnState.LOADING -> tint.copy(alpha = 0.75f)
        state == AsyncBtnState.SUCCESS -> Color(0x1E10B981)
        state == AsyncBtnState.ERROR -> Color(0x1EEF4444)
        else -> bgCard
    }
    val contentColor = if (filled) Color.White else when (state) {
        AsyncBtnState.IDLE -> textPrimary
        AsyncBtnState.LOADING -> tint
        AsyncBtnState.SUCCESS -> Color(0xFF10B981)
        AsyncBtnState.ERROR -> Color(0xFFEF4444)
    }
    val label = when (state) {
        AsyncBtnState.IDLE -> text
        AsyncBtnState.LOADING -> loadingText
        AsyncBtnState.SUCCESS -> successText ?: "✓ $text"
        AsyncBtnState.ERROR -> errorText ?: "! $text"
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.dp, if (filled) tint else tint.copy(alpha = 0.48f), RoundedCornerShape(999.dp))
            .bubbleClickable(enabled = !isLoading) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = state to label,
            transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(120))) },
            label = "status_pill_btn"
        ) { (st, lbl) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (st == AsyncBtnState.LOADING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        color = contentColor,
                        strokeWidth = 2.dp
                    )
                }
                Text(
                    text = lbl,
                    color = contentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

