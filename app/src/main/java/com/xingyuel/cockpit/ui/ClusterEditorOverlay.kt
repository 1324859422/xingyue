package com.xingyuel.cockpit.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.R
import com.xingyuel.cockpit.automation.AutomationPrefs
import com.xingyuel.cockpit.bridge.AutoNaviBridge
import com.xingyuel.cockpit.bridge.MediaNotificationStore
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.cluster.ClusterLayoutStyle
import com.xingyuel.cockpit.cluster.ClusterSkin
import com.xingyuel.cockpit.cluster.ClusterSkinCatalog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ClusterWidgetKind(val label: String, val defaultW: Float, val defaultH: Float) {
    RPM_DIAL("转速指针", 0.22f, 0.58f),
    SPEED_DIAL("车速指针", 0.22f, 0.58f),
    MUSIC_LYRICS("音乐歌词", 0.32f, 0.38f),
    NAVI_MAP("地图导航", 0.25f, 0.24f),
    TPMS_MINI("胎压显示", 0.21f, 0.24f),
    FUEL_BAR("油量续航", 0.19f, 0.15f),
    CLOCK_TAG("数字时钟", 0.13f, 0.13f),
    COOLANT_TAG("水温显示", 0.13f, 0.13f),
    ACCENT_LINES("氛围线", 0.42f, 0.08f)
}

data class ClusterWidgetItem(
    val id: String,
    val kind: ClusterWidgetKind,
    val xFrac: Float, // 中心 X 归一化坐标 0..1 (对应 1920px)
    val yFrac: Float, // 中心 Y 归一化坐标 0..1 (对应 720px)
    val scale: Float = 1f,
    val accentHex: Long = 0xFFFF3B30,
    val visible: Boolean = true
)

object CustomClusterLayoutStore {
    private const val LEGACY_KEY = "custom_cluster_layout_v1"
    private const val SKIN_KEY_PREFIX = "custom_cluster_layout_v4_"

    @Volatile
    var revision: Int = 0
        private set

    fun defaultItems(): List<ClusterWidgetItem> =
        defaultItemsForSkin(ClusterSkinCatalog.builtInSkins.first())

    fun defaultItemsForSkin(skin: ClusterSkin): List<ClusterWidgetItem> {
        val accentHex = skin.accent.toArgb().toLong() and 0xFFFFFFFFL
        val secondaryHex = skin.secondary.toArgb().toLong() and 0xFFFFFFFFL
        val antiOcc = AutomationPrefs.current().clusterAntiOcclusion2021
        val isGuochao = skin.id == "guochao_red_gold"
        val isMechaBlueprint = skin.id == "mecha_blueprint_dark"
        val isMechaOther = skin.style == ClusterLayoutStyle.MECHA_WHITE && !isMechaBlueprint

        // V15.42.0 经 2021 星越L 1920x720 16个原厂元素像素级实测校验：全部 6 套内置仪表 OEM=0px / 自重叠=0px
        val rpmX = when {
            isGuochao -> 0.176f
            isMechaBlueprint -> 0.180f
            isMechaOther -> 0.190f
            else -> 0.185f
        }
        val rpmY = when {
            isGuochao -> 0.555f
            isMechaBlueprint -> 0.595f
            isMechaOther -> 0.410f
            else -> 0.405f
        }
        val spdX = when {
            isGuochao -> 0.778f
            isMechaBlueprint -> 0.765f
            isMechaOther -> 0.770f
            else -> 0.770f
        }
        val spdY = rpmY
        val dialScale = when {
            isGuochao -> 0.80f
            isMechaBlueprint -> 0.84f
            isMechaOther -> 0.82f
            else -> 0.84f
        }
        val musicY = when {
            isGuochao -> 0.460f
            isMechaBlueprint -> 0.355f
            isMechaOther -> 0.450f
            else -> 0.450f
        }
        val musicScale = when {
            isMechaBlueprint -> 0.76f
            else -> 0.90f
        }

        return listOf(
            ClusterWidgetItem("rpm", ClusterWidgetKind.RPM_DIAL, rpmX, rpmY, dialScale, accentHex, true),
            ClusterWidgetItem("speed", ClusterWidgetKind.SPEED_DIAL, spdX, spdY, dialScale, secondaryHex, true),
            ClusterWidgetItem("music", ClusterWidgetKind.MUSIC_LYRICS, 0.50f, musicY, musicScale, accentHex, true),
            ClusterWidgetItem("navi", ClusterWidgetKind.NAVI_MAP, 0.50f, 0.24f, 1.0f, 0xFF38BDF8L, false),
            ClusterWidgetItem("tpms", ClusterWidgetKind.TPMS_MINI, 0.50f, 0.82f, 0.95f, 0xFF34C759L, false),
            ClusterWidgetItem("fuel", ClusterWidgetKind.FUEL_BAR, 0.35f, 0.84f, 0.95f, 0xFFFF9500L, false),
            ClusterWidgetItem("clock", ClusterWidgetKind.CLOCK_TAG, 0.50f, 0.12f, 0.95f, 0xFFFFFFFFL, false),
            ClusterWidgetItem("coolant", ClusterWidgetKind.COOLANT_TAG, 0.65f, 0.84f, 0.95f, 0xFF5E5CE6L, false),
            ClusterWidgetItem("lines", ClusterWidgetKind.ACCENT_LINES, 0.50f, 0.74f, 1.0f, accentHex, false)
        )
    }

    fun load(context: Context): List<ClusterWidgetItem> =
        loadForSkin(context, ClusterSkinCatalog.builtInSkins.first())

    fun loadForSkin(context: Context, skin: ClusterSkin): List<ClusterWidgetItem> {
        val defaults = defaultItemsForSkin(skin)
        val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(SKIN_KEY_PREFIX + skin.id, null) ?: return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val parsed = mutableListOf<ClusterWidgetItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val kind = runCatching { ClusterWidgetKind.valueOf(obj.getString("kind")) }.getOrNull() ?: continue
                parsed.add(
                    ClusterWidgetItem(
                        id = obj.getString("id"),
                        kind = kind,
                        xFrac = obj.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        yFrac = obj.optDouble("y", 0.5).toFloat().coerceIn(0.06f, 0.94f),
                        scale = obj.optDouble("s", 1.0).toFloat().coerceIn(0.45f, 1.85f),
                        accentHex = obj.optLong("c", 0xFFFF3B30L),
                        visible = obj.optBoolean("v", true)
                    )
                )
            }
            if (parsed.isEmpty()) return defaults
            val existingKinds = parsed.map { it.kind }.toSet()
            val merged = parsed.toMutableList()
            defaults.forEach { def ->
                if (def.kind !in existingKinds) merged.add(def)
            }
            merged
        }.getOrElse { defaults }
    }

    fun save(context: Context, items: List<ClusterWidgetItem>) {
        saveForSkin(context, ClusterSkinCatalog.builtInSkins.first().id, items)
    }

    fun saveForSkin(context: Context, skinId: String, items: List<ClusterWidgetItem>) {
        val arr = JSONArray()
        items.forEach { it ->
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("kind", it.kind.name)
                    put("x", it.xFrac.toDouble())
                    put("y", it.yFrac.toDouble())
                    put("s", it.scale.toDouble())
                    put("c", it.accentHex)
                    put("v", it.visible)
                }
            )
        }
        context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(SKIN_KEY_PREFIX + skinId, arr.toString())
            .apply()
        revision++
    }

    fun resetForSkin(context: Context, skin: ClusterSkin): List<ClusterWidgetItem> {
        context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            .edit()
            .remove(SKIN_KEY_PREFIX + skin.id)
            .remove(LEGACY_KEY)
            .apply()
        revision++
        return defaultItemsForSkin(skin)
    }
}

private val EDITOR_COLORS = listOf(
    0xFFFF3B30L to "竞速红",
    0xFF00E5FFL to "冰晶青",
    0xFFFACC15L to "国潮金",
    0xFFFFFFFFL to "纯白",
    0xFFFF9500L to "琥珀橙",
    0xFF34C759L to "极光绿",
    0xFF8E7CFFL to "霓虹紫"
)

/**
 * V15.29.0 主题式模块化仪表编辑器（星越L 1920×720 8:3）
 * 每个仪表主题独立保存模块位置、缩放、配色与显隐：
 * 转速指针 / 车速指针 / 音乐歌词 / 地图导航 / 胎压显示 / 油量续航 / 数字时钟 / 水温显示 / 氛围线
 * 支持直接拖动 + 上下左右像素级微调，实时同步预览与 #2 实车仪表投射。
 */
@Composable
fun ClusterEditorOverlay(
    context: Context,
    skin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    modalBg: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    var items by remember(skin.id) { mutableStateOf(CustomClusterLayoutStore.loadForSkin(context, skin)) }
    var selectedId by remember(skin.id) {
        mutableStateOf(items.firstOrNull { it.visible }?.id ?: items.first().id)
    }
    var showSafeZones by remember { mutableStateOf(true) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    val skinBgBitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, skin.id, skin.customImagePath, skin.bgDrawableRes) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            when {
                skin.customImagePath != null -> {
                    val f = File(skin.customImagePath)
                    if (f.exists()) runCatching { BitmapFactory.decodeFile(skin.customImagePath)?.asImageBitmap() }.getOrNull() else null
                }
                skin.bgDrawableRes != null -> {
                    runCatching { BitmapFactory.decodeResource(context.resources, skin.bgDrawableRes)?.asImageBitmap() }.getOrNull()
                }
                else -> null
            }
        }
    }
    val skinOverlayBitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, skin.id, skin.overlayImagePath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val op = skin.overlayImagePath
            if (op != null && File(op).exists()) {
                runCatching { BitmapFactory.decodeFile(op)?.asImageBitmap() }.getOrNull()
            } else null
        }
    }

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
        targetValue = if (entered) 1f else 0.89f,
        animationSpec = if (entered) {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(185)
        },
        label = "editor_scale"
    )
    val panelAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (entered) 195 else 175),
        label = "editor_alpha"
    )

    val selected = items.firstOrNull { it.id == selectedId } ?: items.first()

    fun updateSelected(transform: (ClusterWidgetItem) -> ClusterWidgetItem) {
        items = items.map { if (it.id == selected.id) transform(it) else it }
    }

    fun nudgeSelected(dxFrac: Float, dyFrac: Float) {
        updateSelected {
            it.copy(
                xFrac = (it.xFrac + dxFrac).coerceIn(0.05f, 0.95f),
                yFrac = (it.yFrac + dyFrac).coerceIn(0.06f, 0.94f),
                visible = true
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        val screenHdp = LocalConfiguration.current.screenHeightDp
        val maxCanvasH = (screenHdp * 0.44f).dp.coerceIn(132.dp, 260.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 1080.dp)
                .fillMaxWidth(if (isCompact) 0.97f else 0.93f)
                .heightIn(max = (screenHdp * 0.94f).dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(22.dp))
                .background(modalBg)
                .border(1.dp, border, RoundedCornerShape(22.dp))
                .noRippleClickable {}
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 顶部标题栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "仪表编辑 · ${skin.title}",
                        color = textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "分层编辑：底图壁纸 → 独立功能层（长条/圆盘按主题真实形状渲染）→ 原厂对照层",
                        color = textSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (showSafeZones) accent.copy(alpha = 0.18f) else bgCard)
                            .border(1.dp, if (showSafeZones) accent else border, RoundedCornerShape(50))
                            .bubbleClickable { showSafeZones = !showSafeZones }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            if (showSafeZones) "原厂对照：开" else "原厂对照：关",
                            color = if (showSafeZones) accent else textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF28A745))
                            .bubbleClickable {
                                CustomClusterLayoutStore.saveForSkin(context, skin.id, items)
                                onSaved("已保存「${skin.title}」的模块布局")
                                requestDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("保存生效", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFEF4444))
                            .bubbleClickable { requestDismiss() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("关闭 ✕", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 1920×720 (8:3) 实景主题交互画布（横屏手机自动限高，确保底部方向微调与缩放栏完整露出）
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
            Box(
                modifier = Modifier
                    .heightIn(max = maxCanvasH)
                    .aspectRatio(1920f / 720f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(listOf(skin.bgStart, skin.bgEnd))
                    )
                    .border(1.5.dp, Color(0xFF2A3242), RoundedCornerShape(14.dp))
                    .onSizeChanged { canvasSize = it }
            ) {
                // 真实主题底图
                val bgBmp = skinBgBitmap
                if (bgBmp != null) {
                    Image(
                        bitmap = bgBmp,
                        contentDescription = skin.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 辅助网格 + 星越L原厂安全区参考框
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val gridColor = Color.White.copy(alpha = 0.08f)
                    for (i in 1..7) {
                        val x = w * i / 8f
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }
                    for (j in 1..3) {
                        val y = h * j / 4f
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }
                }

                // V15.42.0 2021 星越L 1920x720 精细原厂图标/数字轮廓对照层（无方格块）
                if (showSafeZones) {
                    Image(
                        painter = painterResource(id = R.drawable.xingyuel_2021_oem_overlay),
                        contentDescription = "2021 星越L 原厂遮挡参考层",
                        contentScale = ContentScale.FillBounds,
                        alpha = 0.82f,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 可自由拖动的小组件层（V15.45.0 严格按主题真实图层形状渲染：长条主题画斜切能量条，圆盘主题画圆表盘）
                val isBarSkin = skin.id == "mecha_blueprint_dark"
                val nav = AutoNaviBridge.latestGlobal
                val media = MediaNotificationStore.nowPlaying
                items.filter { it.visible }.forEach { item ->
                    val isSel = item.id == selectedId
                    val itemColor = Color(item.accentHex)
                    val effW = if (isBarSkin && (item.kind == ClusterWidgetKind.RPM_DIAL || item.kind == ClusterWidgetKind.SPEED_DIAL)) 0.275f else item.kind.defaultW
                    val effH = if (isBarSkin && (item.kind == ClusterWidgetKind.RPM_DIAL || item.kind == ClusterWidgetKind.SPEED_DIAL)) 0.165f else item.kind.defaultH
                    val wPx = (canvasSize.width * effW * item.scale).coerceAtLeast(36f)
                    val hPx = (canvasSize.height * effH * item.scale).coerceAtLeast(22f)
                    val leftPx = (canvasSize.width * item.xFrac - wPx / 2f).roundToInt()
                    val topPx = (canvasSize.height * item.yFrac - hPx / 2f).roundToInt()
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val wDp = with(density) { wPx.toDp() }
                    val hDp = with(density) { hPx.toDp() }

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(leftPx, topPx) }
                            .size(wDp, hDp)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (isSel) Modifier.border(2.dp, Color(0xFFFACC15), RoundedCornerShape(10.dp))
                                else Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                            )
                            .pointerInput(item.id, canvasSize) {
                                detectDragGestures(
                                    onDragStart = { selectedId = item.id },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (canvasSize.width > 1 && canvasSize.height > 1) {
                                            items = items.map { cur ->
                                                if (cur.id == item.id) {
                                                    cur.copy(
                                                        xFrac = (cur.xFrac + dragAmount.x / canvasSize.width).coerceIn(0.05f, 0.95f),
                                                        yFrac = (cur.yFrac + dragAmount.y / canvasSize.height).coerceIn(0.06f, 0.94f)
                                                    )
                                                } else cur
                                            }
                                        }
                                    }
                                )
                            }
                            .clickable { selectedId = item.id },
                        contentAlignment = Alignment.Center
                    ) {
                        when (item.kind) {
                            ClusterWidgetKind.RPM_DIAL -> if (isBarSkin) {
                                MiniEnergyBarPreview(
                                    color = itemColor,
                                    fraction = ((snapshot.rpm ?: 1800) / 8000f).coerceIn(0.08f, 1f),
                                    titleText = "${snapshot.rpm ?: 0} RPM",
                                    subText = "GEAR ${snapshot.gear} · THROTTLE ${snapshot.accelPercent?.toInt() ?: 0}%",
                                    flipRight = false
                                )
                            } else {
                                MiniDialPreview(
                                    color = itemColor,
                                    fraction = ((snapshot.rpm ?: 1800) / 8000f).coerceIn(0f, 1f),
                                    valueText = "${((snapshot.rpm ?: 0) / 1000f).let { String.format("%.1f", it) }}",
                                    unitText = "×1000rpm"
                                )
                            }
                            ClusterWidgetKind.SPEED_DIAL -> if (isBarSkin) {
                                MiniEnergyBarPreview(
                                    color = itemColor,
                                    fraction = ((snapshot.speedKmh ?: 0) / 240f).coerceIn(0.08f, 1f),
                                    titleText = "${snapshot.speedKmh ?: 0} KM/H",
                                    subText = "BRAKE ${snapshot.brakePercent?.toInt() ?: 0}% · STEER ${snapshot.steeringAngleRaw?.toInt() ?: 0}°",
                                    flipRight = true
                                )
                            } else {
                                MiniDialPreview(
                                    color = itemColor,
                                    fraction = ((snapshot.speedKmh ?: 0) / 240f).coerceIn(0f, 1f),
                                    valueText = "${snapshot.speedKmh ?: 0}",
                                    unitText = "km/h"
                                )
                            }
                            ClusterWidgetKind.MUSIC_LYRICS -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x880B1220))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = media.title.ifBlank { "♪ 音乐歌词模块" },
                                        color = itemColor,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = media.artist.ifBlank { "实时同步车机歌曲与歌词" },
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 7.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            ClusterWidgetKind.NAVI_MAP -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x990A1628))
                                        .border(1.dp, itemColor.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val road = nav.nextRoad.ifBlank { nav.curRoad.ifBlank { "前方直行 · 高德导航" } }
                                    val dist = if (nav.segRemainMeters > 0) "${nav.segRemainMeters}m" else "实时路况"
                                    Text("↱ $dist", color = itemColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                    Text(road, color = Color.White.copy(alpha = 0.88f), fontSize = 7.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            ClusterWidgetKind.TPMS_MINI -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x990B1520))
                                        .border(1.dp, itemColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 5.dp, vertical = 3.dp),
                                    verticalArrangement = Arrangement.SpaceEvenly,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    val fl = snapshot.tpmsFlBar?.let { String.format("%.1f", it) } ?: "2.4"
                                    val fr = snapshot.tpmsFrBar?.let { String.format("%.1f", it) } ?: "2.4"
                                    val rl = snapshot.tpmsRlBar?.let { String.format("%.1f", it) } ?: "2.3"
                                    val rr = snapshot.tpmsRrBar?.let { String.format("%.1f", it) } ?: "2.3"
                                    Text("胎压 Bar", color = itemColor, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text("$fl   $fr", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                    Text("$rl   $rr", color = Color.White.copy(alpha = 0.85f), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                            }
                            ClusterWidgetKind.FUEL_BAR -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x99121822))
                                        .border(1.dp, itemColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val rangeTxt = snapshot.rangeKm?.let { "${it}km" } ?: "--"
                                    Text("油量 ${snapshot.fuelPercent.toInt()}% · $rangeTxt", color = itemColor, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
                                        Box(Modifier.fillMaxWidth(((snapshot.fuelPercent.takeIf { it.isFinite() } ?: 0f) / 100f).coerceIn(0.05f, 1f)).fillMaxHeight().background(itemColor))
                                    }
                                }
                            }
                            ClusterWidgetKind.CLOCK_TAG -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x88101622))
                                        .border(1.dp, itemColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(clockText, color = itemColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                            }
                            ClusterWidgetKind.COOLANT_TAG -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x99121822))
                                        .border(1.dp, itemColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("水温 ${snapshot.coolantC ?: 88}°C", color = itemColor, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            ClusterWidgetKind.ACCENT_LINES -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(itemColor.copy(alpha = 0.88f)))
                                    Box(Modifier.fillMaxWidth().height(1.5.dp).background(itemColor.copy(alpha = 0.55f)))
                                }
                            }
                        }
                    }
                }
            }

            }

            // V15.71 信息框开关与添加条（支持随时给导入的皮肤加小地图、胎压、油量、时钟、水温、音乐等）
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "信息框:",
                    color = textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 2.dp)
                )
                items.forEach { it ->
                    val isSel = it.id == selectedId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                when {
                                    isSel -> accent
                                    it.visible -> accent.copy(alpha = 0.16f)
                                    else -> bgCard
                                }
                            )
                            .border(1.dp, if (it.visible || isSel) accent.copy(alpha = 0.5f) else border, RoundedCornerShape(50))
                            .bubbleClickable {
                                if (isSel) {
                                    items = items.map { cur -> if (cur.id == it.id) cur.copy(visible = !cur.visible) else cur }
                                } else {
                                    selectedId = it.id
                                    if (!it.visible) {
                                        items = items.map { cur -> if (cur.id == it.id) cur.copy(visible = true) else cur }
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (it.visible) "✓ ${it.kind.label}" else "+ ${it.kind.label}",
                            color = if (isSel) Color.White else if (it.visible) accent else textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 选中模块属性面板（上下左右微调 + 大小 + 配色 + 显隐 + 恢复默认）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "当前模块：${selected.kind.label}  ·  X ${(selected.xFrac * 1920).roundToInt()} / Y ${(selected.yFrac * 720).roundToInt()}  ·  缩放 ${(selected.scale * 100).roundToInt()}%",
                        color = textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        // 上下左右方向微调键
                        listOf(
                            "↑" to (0f to -0.015f),
                            "↓" to (0f to 0.015f),
                            "←" to (-0.012f to 0f),
                            "→" to (0.012f to 0f)
                        ).forEach { (arrow, delta) ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(modalBg)
                                    .border(1.dp, border, RoundedCornerShape(8.dp))
                                    .bubbleClickable { nudgeSelected(delta.first, delta.second) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(arrow, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(modalBg)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable { updateSelected { it.copy(visible = !it.visible) } }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(if (selected.visible) "隐藏" else "显示", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(modalBg)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable {
                                    items = CustomClusterLayoutStore.resetForSkin(context, skin)
                                    selectedId = items.first().id
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("恢复默认", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("大小", color = textSecondary, fontSize = 10.5.sp)
                    Slider(
                        value = selected.scale,
                        onValueChange = { s -> updateSelected { it.copy(scale = s.coerceIn(0.45f, 1.85f)) } },
                        valueRange = 0.45f..1.85f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        EDITOR_COLORS.forEach { (hex, _) ->
                            val c = Color(hex)
                            val active = (selected.accentHex and 0xFFFFFFFFL) == (hex and 0xFFFFFFFFL)
                            Box(
                                modifier = Modifier
                                    .size(if (active) 20.dp else 16.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(if (active) 2.dp else 1.dp, if (active) Color.White else Color.Gray.copy(alpha = 0.5f), CircleShape)
                                    .bubbleClickable { updateSelected { it.copy(accentHex = hex) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniDialPreview(
    color: Color,
    fraction: Float,
    valueText: String,
    unitText: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x660A101B)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            val d = minOf(size.width, size.height)
            val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val arcSize = Size(d, d)
            drawArc(
                color = Color.White.copy(alpha = 0.16f),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = 135f,
                sweepAngle = 270f * fraction.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 5.5f, cap = StrokeCap.Round)
            )
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rad = Math.toRadians((135.0 + 270.0 * fraction.coerceIn(0f, 1f)))
            val r = d * 0.42f
            drawLine(
                color = Color.White,
                start = Offset(cx, cy),
                end = Offset((cx + r * cos(rad)).toFloat(), (cy + r * sin(rad)).toFloat()),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 12.dp)) {
            Text(valueText, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(unitText, color = Color.White.copy(alpha = 0.72f), fontSize = 6.5.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MiniEnergyBarPreview(
    color: Color,
    fraction: Float,
    titleText: String,
    subText: String,
    flipRight: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66060D1A))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (flipRight) Alignment.End else Alignment.Start
    ) {
        Text(
            text = titleText,
            color = Color.White,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(9.dp)) {
            val segs = 12
            val gap = 2.dp.toPx()
            val segW = (size.width - gap * (segs - 1)) / segs
            val skew = 3.dp.toPx() * (if (flipRight) -1f else 1f)
            val activeCount = (fraction * segs).toInt().coerceIn(1, segs)
            for (i in 0 until segs) {
                val idx = if (flipRight) segs - 1 - i else i
                val x0 = i * (segW + gap)
                val lit = idx < activeCount
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x0 + skew.coerceAtLeast(0f), 0f)
                    lineTo(x0 + segW + skew.coerceAtLeast(0f), 0f)
                    lineTo(x0 + segW - skew.coerceAtMost(0f), size.height)
                    lineTo(x0 - skew.coerceAtMost(0f), size.height)
                    close()
                }
                drawPath(path, color = if (lit) color else color.copy(alpha = 0.22f))
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subText,
            color = Color(0xFF93C5FD),
            fontSize = 6.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
