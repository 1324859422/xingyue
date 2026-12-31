package com.xingyuel.cockpit.cluster

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.xingyuel.cockpit.R
import com.xingyuel.cockpit.storage.BinzStorage
import com.xingyuel.cockpit.ui.ClusterWidgetItem
import com.xingyuel.cockpit.ui.ClusterWidgetKind
import com.xingyuel.cockpit.ui.CustomClusterLayoutStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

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
    val bgDrawableRes: Int? = null,
    val packDirPath: String? = null,
    val speedNeedlePath: String? = null,
    val rpmNeedlePath: String? = null,
    val overlayImagePath: String? = null,
    val author: String? = null
) {
    val isImported: Boolean get() = customImagePath != null || packDirPath != null
    val isResourcePack: Boolean get() = packDirPath != null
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
            id = "cyber_neon_purple",
            title = "赛博霓虹紫",
            subtitle = "暗夜紫黑 + 霓虹洋红/电光青 · 夜间超帅",
            style = ClusterLayoutStyle.MECHA_WHITE,
            bgStart = Color(0xFF0B0616),
            bgEnd = Color(0xFF1A0B2E),
            accent = Color(0xFFE879F9),
            secondary = Color(0xFF22D3EE),
            textPrimary = Color(0xFFFAF5FF),
            textSecondary = Color(0xFFC084FC)
        ),
        ClusterSkin(
            id = "cyber_gold_stealth",
            title = "黑金战甲 HUD",
            subtitle = "曜石炭黑 + 琥珀金/钛银 · 至尊旗舰质感",
            style = ClusterLayoutStyle.MECHA_WHITE,
            bgStart = Color(0xFF09090B),
            bgEnd = Color(0xFF1C1917),
            accent = Color(0xFFF59E0B),
            secondary = Color(0xFF94A3B8),
            textPrimary = Color(0xFFFEFCE8),
            textSecondary = Color(0xFFFCD34D)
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
            id = "dual_emerald_gt",
            title = "翡翠 GT 双圆",
            subtitle = "墨绿碳纤 + 翡翠绿/钛白双指针",
            style = ClusterLayoutStyle.POINTER_DIAL,
            bgStart = Color(0xFF041410),
            bgEnd = Color(0xFF0A2920),
            accent = Color(0xFF10B981),
            secondary = Color(0xFF34D399),
            textPrimary = Color(0xFFECFDF5),
            textSecondary = Color(0xFF6EE7B7)
        ),
        ClusterSkin(
            id = "dual_amber_retro",
            title = "机械琥珀双圆",
            subtitle = "经典德系黑棕 + 暖琥珀橙红双指针",
            style = ClusterLayoutStyle.POINTER_DIAL,
            bgStart = Color(0xFF110C08),
            bgEnd = Color(0xFF24180F),
            accent = Color(0xFFF97316),
            secondary = Color(0xFFEF4444),
            textPrimary = Color(0xFFFFF7ED),
            textSecondary = Color(0xFFFDBA74)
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
        ),
        ClusterSkin(
            id = "apple_porcelain_light",
            title = "极简瓷白双环",
            subtitle = "日间高对比瓷白 + 苹果蓝双环",
            style = ClusterLayoutStyle.APPLE_CLEAN,
            bgStart = Color(0xFFF8FAFC),
            bgEnd = Color(0xFFE2E8F0),
            accent = Color(0xFF007AFF),
            secondary = Color(0xFFFF3B30),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569)
        ),
        ClusterSkin(
            id = "sunny_aurora_cruise",
            title = "极光轻巡航",
            subtitle = "深空极光绿青 · 纯净大数字巡航模式",
            style = ClusterLayoutStyle.SUNNY_MINIMAL,
            bgStart = Color(0xFF041C24),
            bgEnd = Color(0xFF0B3B3C),
            accent = Color(0xFF2DD4BF),
            secondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFF0FDFA),
            textSecondary = Color(0xFF99F6E4)
        ),
        ClusterSkin(
            id = "split_citrus_pop",
            title = "活力橙柠分屏",
            subtitle = "暖阳渐变 + 悬浮白色车速胶囊卡片",
            style = ClusterLayoutStyle.SPLIT_PLAYFUL,
            bgStart = Color(0xFFFEF3C7),
            bgEnd = Color(0xFFFCE7F3),
            accent = Color(0xFFF97316),
            secondary = Color(0xFFE11D48),
            textPrimary = Color(0xFF1C1917),
            textSecondary = Color(0xFF78716C)
        )
    )

    private fun parseColorHex(raw: String?, fallback: Color): Color {
        if (raw.isNullOrBlank()) return fallback
        return runCatching {
            Color(android.graphics.Color.parseColor(raw.trim()))
        }.getOrDefault(fallback)
    }

    private fun findImage(dir: File, baseNames: List<String>): File? {
        val exts = listOf("png", "jpg", "jpeg", "webp")
        for (name in baseNames) {
            for (ext in exts) {
                val f = File(dir, "$name.$ext")
                if (f.exists() && f.isFile && f.length() > 0L) return f
            }
        }
        return null
    }

    /** 从资源包文件夹解析 ClusterSkin（支持 skin.json + bg.png + 可选指针/遮罩 PNG） */
    private fun loadPackFromDir(dir: File, fallbackId: String): ClusterSkin? {
        if (!dir.exists() || !dir.isDirectory) return null
        val jsonFile = File(dir, "skin.json")
        val meta = if (jsonFile.exists()) {
            runCatching { JSONObject(jsonFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else null

        val bgFile = meta?.optString("bg")?.takeIf { it.isNotBlank() }?.let { File(dir, it) }?.takeIf { it.exists() }
            ?: findImage(dir, listOf("bg", "background", "cover"))
            ?: return null

        val speedNeedle = meta?.optString("needle_speed")?.takeIf { it.isNotBlank() }?.let { File(dir, it) }?.takeIf { it.exists() }
            ?: findImage(dir, listOf("needle_speed"))
        val rpmNeedle = meta?.optString("needle_rpm")?.takeIf { it.isNotBlank() }?.let { File(dir, it) }?.takeIf { it.exists() }
            ?: findImage(dir, listOf("needle_rpm"))
        val overlayFile = meta?.optString("overlay")?.takeIf { it.isNotBlank() }?.let { File(dir, it) }?.takeIf { it.exists() }
            ?: findImage(dir, listOf("overlay", "mask"))

        val styleName = meta?.optString("style", ClusterLayoutStyle.POINTER_DIAL.name) ?: ClusterLayoutStyle.POINTER_DIAL.name
        val style = runCatching { ClusterLayoutStyle.valueOf(styleName) }.getOrDefault(ClusterLayoutStyle.POINTER_DIAL)

        val id = meta?.optString("id")?.takeIf { it.isNotBlank() } ?: fallbackId
        val title = meta?.optString("title")?.takeIf { it.isNotBlank() } ?: dir.name
        val author = meta?.optString("author")?.takeIf { it.isNotBlank() }
        val subtitle = meta?.optString("subtitle")?.takeIf { it.isNotBlank() }
            ?: ("资源包皮肤" + (if (author != null) " · $author" else ""))

        return ClusterSkin(
            id = id,
            title = title,
            subtitle = subtitle,
            style = style,
            bgStart = parseColorHex(meta?.optString("bgStart"), Color(0xFF0F172A)),
            bgEnd = parseColorHex(meta?.optString("bgEnd"), Color(0xFF1E293B)),
            accent = parseColorHex(meta?.optString("accent"), Color(0xFF38BDF8)),
            secondary = parseColorHex(meta?.optString("secondary"), Color(0xFFF43F5E)),
            textPrimary = parseColorHex(meta?.optString("textPrimary"), Color.White),
            textSecondary = parseColorHex(meta?.optString("textSecondary"), Color(0xFFCBD5E1)),
            customImagePath = bgFile.absolutePath,
            packDirPath = dir.absolutePath,
            speedNeedlePath = speedNeedle?.absolutePath,
            rpmNeedlePath = rpmNeedle?.absolutePath,
            overlayImagePath = overlayFile?.absolutePath,
            author = author
        )
    }

    fun loadAllSkins(context: Context): List<ClusterSkin> {
        val custom = loadCustomSkins(context)
        return builtInSkins + custom
    }

    fun loadCustomSkins(context: Context): List<ClusterSkin> {
        val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, "[]") ?: "[]"
        val list = mutableListOf<ClusterSkin>()
        val seenIds = mutableSetOf<String>()
        val seenDirs = mutableSetOf<String>()

        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val packDir = o.optString("packDir", "")
                if (packDir.isNotEmpty()) {
                    val dir = File(packDir)
                    val loaded = loadPackFromDir(dir, o.optString("id", "pack_$i"))
                    if (loaded != null && seenIds.add(loaded.id)) {
                        seenDirs.add(dir.absolutePath)
                        list.add(loaded)
                    }
                    continue
                }
                val path = o.optString("path", "")
                if (path.isNotEmpty() && File(path).exists()) {
                    val styleName = o.optString("style", ClusterLayoutStyle.POINTER_DIAL.name)
                    val style = runCatching { ClusterLayoutStyle.valueOf(styleName) }.getOrDefault(ClusterLayoutStyle.POINTER_DIAL)
                    val id = o.optString("id", "custom_$i")
                    if (seenIds.add(id)) {
                        list.add(
                            ClusterSkin(
                                id = id,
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
        }

        // 同时自动扫描 binzxy/仪表皮肤/ 下直接拷入的独立皮肤包文件夹
        runCatching {
            val clusterRoot = BinzStorage.clusterDir(context)
            clusterRoot.listFiles()?.forEach { child ->
                if (child.isDirectory && child.absolutePath !in seenDirs) {
                    val pack = loadPackFromDir(child, "dir_${child.name}")
                    if (pack != null && seenIds.add(pack.id)) {
                        seenDirs.add(child.absolutePath)
                        list.add(pack)
                    }
                }
            }
        }
        return list
    }

    /** 导入完整皮肤资源包 (.zip)，安全解压至 binzxy/仪表皮肤/<id>/，并自动写入默认信息框布局 */
    fun importSkinPackZip(context: Context, uri: Uri): ClusterSkin? {
        return runCatching {
            val clusterRoot = BinzStorage.clusterDir(context)
            val id = "pack_${System.currentTimeMillis()}"
            val targetDir = File(clusterRoot, id)
            targetDir.mkdirs()

            val canonicalTarget = targetDir.canonicalPath
            var extractedAny = false
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/')
                        if (!entry.isDirectory && name.isNotBlank() && !name.contains("__MACOSX")) {
                            val outFile = File(targetDir, name)
                            if (outFile.canonicalPath.startsWith(canonicalTarget + File.separator)) {
                                outFile.parentFile?.mkdirs()
                                outFile.outputStream().use { out -> zis.copyTo(out) }
                                extractedAny = true
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: return null

            if (!extractedAny) {
                targetDir.deleteRecursively()
                return null
            }

            // 如果 zip 里多套了一层目录（例如 my_skin/skin.json），自动定位到实际目录
            var effectiveDir = targetDir
            val directHasContent = File(targetDir, "skin.json").exists() ||
                findImage(targetDir, listOf("bg", "background", "cover")) != null
            if (!directHasContent) {
                val sub = targetDir.listFiles()?.firstOrNull { it.isDirectory }
                if (sub != null) effectiveDir = sub
            }

            val skin = loadPackFromDir(effectiveDir, id) ?: run {
                targetDir.deleteRecursively()
                return null
            }

            // 如果 skin.json 携带了默认 widgets 信息框布局，自动应用一次（后续仍可在编辑器里自由拖动修改）
            val jsonFile = File(effectiveDir, "skin.json")
            if (jsonFile.exists()) {
                runCatching {
                    val meta = JSONObject(jsonFile.readText(Charsets.UTF_8))
                    val wArr = meta.optJSONArray("widgets")
                    if (wArr != null && wArr.length() > 0) {
                        val items = mutableListOf<ClusterWidgetItem>()
                        for (i in 0 until wArr.length()) {
                            val obj = wArr.getJSONObject(i)
                            val kind = runCatching { ClusterWidgetKind.valueOf(obj.getString("kind")) }.getOrNull() ?: continue
                            items.add(
                                ClusterWidgetItem(
                                    id = obj.optString("id", kind.name.lowercase()),
                                    kind = kind,
                                    xFrac = obj.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                                    yFrac = obj.optDouble("y", 0.5).toFloat().coerceIn(0.06f, 0.94f),
                                    scale = obj.optDouble("s", 1.0).toFloat().coerceIn(0.45f, 1.85f),
                                    accentHex = obj.optLong("c", 0xFF38BDF8L),
                                    visible = obj.optBoolean("v", true)
                                )
                            )
                        }
                        if (items.isNotEmpty()) {
                            CustomClusterLayoutStore.saveForSkin(context, skin.id, items)
                        }
                    }
                }
            }

            val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            val arr = runCatching { JSONArray(prefs.getString(PREF_KEY, "[]") ?: "[]") }.getOrDefault(JSONArray())
            arr.put(
                JSONObject().apply {
                    put("id", skin.id)
                    put("title", skin.title)
                    put("packDir", effectiveDir.absolutePath)
                    put("style", skin.style.name)
                }
            )
            prefs.edit().putString(PREF_KEY, arr.toString()).apply()
            skin
        }.getOrNull()
    }

    fun saveImportedSkin(context: Context, uri: Uri, title: String, style: ClusterLayoutStyle): ClusterSkin? {
        return runCatching {
            val dir = BinzStorage.clusterDir(context)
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

    /** 删除已导入的自定义仪表皮肤（兼容单图皮肤与 .zip 资源包文件夹） */
    fun deleteImportedSkin(context: Context, skinId: String): Boolean {
        return runCatching {
            val targetSkin = loadCustomSkins(context).firstOrNull { it.id == skinId }
            if (targetSkin?.packDirPath != null) {
                val packDir = File(targetSkin.packDirPath)
                val clusterRoot = BinzStorage.clusterDir(context)
                // 如果解压时多了一层壳目录，顺手清理外层 pack_xxx
                val parent = packDir.parentFile
                runCatching { packDir.deleteRecursively() }
                if (parent != null && parent.canonicalPath != clusterRoot.canonicalPath && parent.name.startsWith("pack_") && parent.listFiles().isNullOrEmpty()) {
                    runCatching { parent.deleteRecursively() }
                }
            }
            val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            val arr = runCatching { JSONArray(prefs.getString(PREF_KEY, "[]") ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            var removed = targetSkin?.packDirPath != null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("id") == skinId) {
                    val path = o.optString("path", "")
                    if (path.isNotEmpty()) runCatching { File(path).delete() }
                    val pDir = o.optString("packDir", "")
                    if (pDir.isNotEmpty()) runCatching { File(pDir).deleteRecursively() }
                    removed = true
                } else {
                    next.put(o)
                }
            }
            prefs.edit().putString(PREF_KEY, next.toString()).apply()
            removed
        }.getOrDefault(false)
    }
}
