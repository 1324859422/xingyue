package com.xingyuel.cockpit.cluster

import androidx.compose.ui.graphics.Color

enum class ClusterLayoutStyle {
    DUAL_RING,       // 经典科技双环
    POINTER_DIAL,    // 传统双圆指针表盘（视频同款布局）
    MECHA_BAR,       // 机甲风蓝白科幻条形
    SUNNY_MINIMAL,   // 暖阳晴空极简风景
    SPLIT_PLAYFUL    // 双色分屏卡通风（视频同款配色）
}

data class ClusterSkin(
    val id: String,
    val title: String,
    val subtitle: String,
    val style: ClusterLayoutStyle,
    val bgStart: Color,
    val bgEnd: Color,
    val accent: Color,
    val secondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val customImagePath: String? = null
)

object ClusterSkinCatalog {
    const val CUSTOM_THEME_DIR = "/GalaxyLink/Theme"

    val builtInSkins: List<ClusterSkin> = listOf(
        ClusterSkin(
            id = "tech_blue",
            title = "科技蓝光双环",
            subtitle = "日常夜间 · 深空蓝青",
            style = ClusterLayoutStyle.DUAL_RING,
            bgStart = Color(0xFF060B14),
            bgEnd = Color(0xFF0C1829),
            accent = Color(0xFF00D4FF),
            secondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFF94A3B8)
        ),
        ClusterSkin(
            id = "pointer_sport",
            title = "彩绘双指针表盘",
            subtitle = "经典机械指针 · 高对比",
            style = ClusterLayoutStyle.POINTER_DIAL,
            bgStart = Color(0xFFF1F5F9),
            bgEnd = Color(0xFFE2E8F0),
            accent = Color(0xFFFF4D2E),
            secondary = Color(0xFF2563EB),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569)
        ),
        ClusterSkin(
            id = "mecha_white",
            title = "机甲蓝白 HUD",
            subtitle = "科幻简洁 · 斜切能量条",
            style = ClusterLayoutStyle.MECHA_BAR,
            bgStart = Color(0xFFEFF6FF),
            bgEnd = Color(0xFFDBEAFE),
            accent = Color(0xFF1D4ED8),
            secondary = Color(0xFFEF4444),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF334155)
        ),
        ClusterSkin(
            id = "sunny_minimal",
            title = "晴空极简风景",
            subtitle = "通透治愈 · 轻盈数字",
            style = ClusterLayoutStyle.SUNNY_MINIMAL,
            bgStart = Color(0xFF38BDF8),
            bgEnd = Color(0xFFDCFCE7),
            accent = Color(0xFF0369A1),
            secondary = Color(0xFF16A34A),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF334155)
        ),
        ClusterSkin(
            id = "split_playful",
            title = "双色活力分屏",
            subtitle = "暖黄粉撞色 · 中央大速显",
            style = ClusterLayoutStyle.SPLIT_PLAYFUL,
            bgStart = Color(0xFFFACC15),
            bgEnd = Color(0xFFF472B6),
            accent = Color(0xFF7C2D12),
            secondary = Color(0xFFBE185D),
            textPrimary = Color(0xFF1C1917),
            textSecondary = Color(0xFF44403C)
        )
    )
}
