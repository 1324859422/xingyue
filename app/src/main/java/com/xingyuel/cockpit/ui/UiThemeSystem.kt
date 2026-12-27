package com.xingyuel.cockpit.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

enum class CockpitUiStyle(
    val id: String,
    val label: String,
    val subtitle: String,
    val swatchColors: List<Color>
) {
    CARPLAY(
        id = "carplay",
        label = "经典 CarPlay",
        subtitle = "苹果车机极简风",
        swatchColors = listOf(Color(0xFFF4F6FA), Color(0xFF007AFF))
    ),
    ICE_BLUE(
        id = "iceblue",
        label = "冰蓝轻盈",
        subtitle = "通透科技 · 彩色数据卡",
        swatchColors = listOf(Color(0xFFDBEAFE), Color(0xFF2563EB))
    ),
    AURORA(
        id = "aurora",
        label = "弥散流光",
        subtitle = "毛玻璃浮窗 · 渐变光影",
        swatchColors = listOf(Color(0xFFA3E635), Color(0xFFFB923C))
    ),
    FOREST_MIST(
        id = "forest",
        label = "青岚森屿",
        subtitle = "北欧静谧 · 松绿质感",
        swatchColors = listOf(Color(0xFFA7F3D0), Color(0xFF0F766E))
    ),
    SUNSET_ROSE(
        id = "sunset",
        label = "落日霞光",
        subtitle = "暖金暮色 · 氛围座舱",
        swatchColors = listOf(Color(0xFFFBCFE8), Color(0xFFE11D48))
    );

    companion object {
        fun fromId(id: String?): CockpitUiStyle =
            entries.firstOrNull { it.id == id } ?: CARPLAY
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
    val cardCornerDp: Int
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
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF2D3824), Color(0xFF53482B), Color(0xFF6E3B2B))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xCCFFFFFF),
                    mediaLyricActive = Color(0xFFD9F99D),
                    mediaBtnBg = Color(0x2BFFFFFF),
                    mediaPrimaryBtnBg = Color.White,
                    mediaPrimaryBtnText = Color(0xFF18181B),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFBEF264), Color(0xFFFB923C))),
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
                    accent = Color(0xFFA3E635),
                    accentSoft = Color(0x2EA3E635),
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
                    accent = Color(0xFF2DD4BF),
                    accentSoft = Color(0x2B2DD4BF),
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
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFFB7185))),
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
                    bgMain = Color(0xFF1A0F14),
                    bgBrush = Brush.linearGradient(listOf(Color(0xFF180D12), Color(0xFF241219), Color(0xFF1E1310))),
                    bgPanel = Color(0xE82A161E),
                    bgCard = Color(0xFF3A1F2A),
                    border = Color(0x36FB7185),
                    textPrimary = Color(0xFFFFF1F2),
                    textSecondary = Color(0xFFC99CA7),
                    accent = Color(0xFFFB7185),
                    accentSoft = Color(0x2EFB7185),
                    green = Color(0xFF34D399),
                    greenSoft = Color(0x2834D399),
                    orange = Color(0xFFFB923C),
                    orangeSoft = Color(0x28FB923C),
                    danger = Color(0xFFF43F5E),
                    dangerSoft = Color(0x28F43F5E),
                    navActiveBg = Color(0xFFE11D48),
                    navActiveText = Color.White,
                    mediaCardBrush = Brush.linearGradient(listOf(Color(0xFF881337), Color(0xFFBE123C), Color(0xFFC2410C))),
                    mediaTextPrimary = Color.White,
                    mediaTextSecondary = Color(0xD0FFFFFF),
                    mediaLyricActive = Color(0xFFFEF08A),
                    mediaBtnBg = Color(0x28FFFFFF),
                    mediaPrimaryBtnBg = Color(0xFFFEF08A),
                    mediaPrimaryBtnText = Color(0xFF4C0519),
                    volFillBrush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFFB7185))),
                    modalBg = Color(0xF529151D),
                    modalTextPrimary = Color(0xFFFFF1F2),
                    modalTextSecondary = Color(0xFFC99CA7),
                    modalItemBg = Color(0xFF3A1F2A),
                    telemetryTileBrushes = listOf(
                        Brush.linearGradient(listOf(Color(0xFF9F1239), Color(0xFFBE123C))),
                        Brush.linearGradient(listOf(Color(0xFF9A3412), Color(0xFFC2410C))),
                        Brush.linearGradient(listOf(Color(0xFF86198F), Color(0xFFA21CAF))),
                        Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF047857)))
                    ),
                    telemetryTileLightText = true,
                    cardCornerDp = 22
                )
            }
        }
    }
}
