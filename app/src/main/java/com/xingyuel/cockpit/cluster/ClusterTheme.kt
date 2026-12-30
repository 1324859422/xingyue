package com.xingyuel.cockpit.cluster

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.xingyuel.cockpit.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class ClusterLayoutStyle {
    APPLE_CLEAN,     // 苹果极简清新白
    POINTER_DIAL,    // 彩绘双指针表盘（保留原厂上中下安全区）
    MECHA_WHITE,     // 蓝白科幻能量条
    SUNNY_MINIMAL,   // 晴空治愈风景
    SPLIT_PLAYFUL    // 暖黄粉活力分屏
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
    val customImagePath: String? = null,
    val bgDrawableRes: Int? = null
) {
    val isImported: Boolean get() = customImagePath != null
}

object ClusterSkinCatalog {
    const val CUSTOM_THEME_DIR = "/GalaxyLink/Theme"
    private const val PREF_KEY = "custom_skins_json"

    val builtInSkins: List<ClusterSkin> = listOf(
        ClusterSkin(
            id = "guochao_red_gold",
            title = "国潮红金双圆",
            subtitle = "暖宣红梅金框双指针 · 朱门推开入场动画",
            style = ClusterLayoutStyle.POINTER_DIAL,
            bgStart = Color(0xFFFBF3E4),
            bgEnd = Color(0xFFF3E2C7),
            accent = Color(0xFFC81E1E),
            secondary = Color(0xFFB45309),
            textPrimary = Color(0xFF451A03),
            textSecondary = Color(0xFF92400E),
            bgDrawableRes = R.drawable.cluster_bg_guochao
        ),
        ClusterSkin(
            id = "mecha_blueprint_dark",
            title = "星际机甲蓝图",
            subtitle = "白蓝机甲 + 全息线框 · 电光斜切能量条",
            style = ClusterLayoutStyle.MECHA_WHITE,
            bgStart = Color(0xFF04070D),
            bgEnd = Color(0xFF0A1424),
            accent = Color(0xFF38BDF8),
            secondary = Color(0xFFEF4444),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF7DD3FC),
            bgDrawableRes = R.drawable.cluster_bg_mecha
        ),
        ClusterSkin(
            id = "cyber_step_dark",
            title = "阶梯赛博黑",
            subtitle = "深黑底 + 银白/竞速红 · 不刺眼",
            style = ClusterLayoutStyle.MECHA_WHITE,
            bgStart = Color(0xFF0A0D14),
            bgEnd = Color(0xFF141B29),
            accent = Color(0xFFFF3B30),
            secondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8)
        ),
        ClusterSkin(
            id = "dual_blue_dark",
            title = "经典双圆蓝",
            subtitle = "深海黑蓝 + 霓虹电光蓝双表盘",
            style = ClusterLayoutStyle.POINTER_DIAL,
            bgStart = Color(0xFF050914),
            bgEnd = Color(0xFF0D1B3E),
            accent = Color(0xFF2563EB),
            secondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFEFF6FF),
            textSecondary = Color(0xFF93C5FD)
        ),
        ClusterSkin(
            id = "track_red_dark",
            title = "红色赛道透视",
            subtitle = "碳黑底 + 炽红/琥珀战斗风格",
            style = ClusterLayoutStyle.MECHA_WHITE,
            bgStart = Color(0xFF0C0A0C),
            bgEnd = Color(0xFF220A0E),
            accent = Color(0xFFEF4444),
            secondary = Color(0xFFF59E0B),
            textPrimary = Color(0xFFFFF1F2),
            textSecondary = Color(0xFFFCA5A5)
        ),
        ClusterSkin(
            id = "horizon_cyan_dark",
            title = "居中海天青",
            subtitle = "午夜蓝 + 冰青高对比极简仪表",
            style = ClusterLayoutStyle.APPLE_CLEAN,
            bgStart = Color(0xFF06131F),
            bgEnd = Color(0xFF0B253A),
            accent = Color(0xFF06B6D4),
            secondary = Color(0xFF34D399),
            textPrimary = Color(0xFFECFEFF),
            textSecondary = Color(0xFF67E8F9)
        )
    )

    fun loadAllSkins(context: Context): List<ClusterSkin> {
        val custom = loadCustomSkins(context)
        return builtInSkins + custom
    }

    fun loadCustomSkins(context: Context): List<ClusterSkin> {
        val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, "[]") ?: "[]"
        val list = mutableListOf<ClusterSkin>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val path = o.optString("path", "")
                if (path.isNotEmpty() && File(path).exists()) {
                    val styleName = o.optString("style", ClusterLayoutStyle.POINTER_DIAL.name)
                    val style = runCatching { ClusterLayoutStyle.valueOf(styleName) }.getOrDefault(ClusterLayoutStyle.POINTER_DIAL)
                    list.add(
                        ClusterSkin(
                            id = o.optString("id", "custom_$i"),
                            title = o.optString("title", "自定义仪表"),
                            subtitle = "本地导入图片皮肤 · " + if (style == ClusterLayoutStyle.POINTER_DIAL) "双指针叠加" else "极简数字叠加",
                            style = style,
                            bgStart = Color(0xFF111827),
                            bgEnd = Color(0xFF1E293B),
                            accent = Color(0xFF007AFF),
                            secondary = Color(0xFFFF3B30),
                            textPrimary = Color.White,
                            textSecondary = Color(0xFFE2E8F0),
                            customImagePath = path
                        )
                    )
                }
            }
        }
        return list
    }

    fun saveImportedSkin(context: Context, uri: Uri, title: String, style: ClusterLayoutStyle): ClusterSkin? {
        return runCatching {
            val dir = com.xingyuel.cockpit.storage.BinzStorage.clusterDir(context)
            val id = "custom_${System.currentTimeMillis()}"
            val outFile = File(dir, "$id.jpg")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                outFile.outputStream().use { out -> inp.copyTo(out) }
            } ?: return null

            val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            val arr = runCatching { JSONArray(prefs.getString(PREF_KEY, "[]") ?: "[]") }.getOrDefault(JSONArray())
            val obj = JSONObject().apply {
                put("id", id)
                put("title", title.ifBlank { "自定义仪表" })
                put("path", outFile.absolutePath)
                put("style", style.name)
            }
            arr.put(obj)
            prefs.edit().putString(PREF_KEY, arr.toString()).apply()

            loadCustomSkins(context).firstOrNull { it.id == id }
        }.getOrNull()
    }

    /** 删除已导入的自定义仪表皮肤并同步清理本地图片文件 */
    fun deleteImportedSkin(context: Context, skinId: String): Boolean {
        return runCatching {
            val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            val arr = runCatching { JSONArray(prefs.getString(PREF_KEY, "[]") ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            var removed = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("id") == skinId) {
                    val path = o.optString("path", "")
                    if (path.isNotEmpty()) runCatching { File(path).delete() }
                    removed = true
                } else {
                    next.put(o)
                }
            }
            if (removed) {
                prefs.edit().putString(PREF_KEY, next.toString()).apply()
            }
            removed
        }.getOrDefault(false)
    }
}
