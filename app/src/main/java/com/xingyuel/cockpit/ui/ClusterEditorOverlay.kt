package com.xingyuel.cockpit.ui

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ClusterWidgetKind(val label: String, val defaultW: Float, val defaultH: Float) {
    RPM_DIAL("转速表", 0.24f, 0.64f),
    SPEED_DIAL("车速表", 0.24f, 0.64f),
    ACCENT_LINES("氛围线", 0.44f, 0.08f),
    TPMS_MINI("胎压", 0.16f, 0.22f),
    FUEL_BAR("油量/续航", 0.18f, 0.16f),
    CLOCK_TAG("数字时钟", 0.14f, 0.14f),
    COOLANT_TAG("水温", 0.12f, 0.12f)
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
    private const val KEY = "custom_cluster_layout_v1"

    fun defaultItems(): List<ClusterWidgetItem> = listOf(
        ClusterWidgetItem("rpm", ClusterWidgetKind.RPM_DIAL, 0.22f, 0.50f, 1.0f, 0xFFFF3B30, true),
        ClusterWidgetItem("speed", ClusterWidgetKind.SPEED_DIAL, 0.78f, 0.50f, 1.0f, 0xFF00E5FF, true),
        ClusterWidgetItem("lines", ClusterWidgetKind.ACCENT_LINES, 0.50f, 0.72f, 1.0f, 0xFFFF3B30, true),
        ClusterWidgetItem("tpms", ClusterWidgetKind.TPMS_MINI, 0.50f, 0.52f, 0.90f, 0xFF34C759, false),
        ClusterWidgetItem("fuel", ClusterWidgetKind.FUEL_BAR, 0.50f, 0.85f, 0.95f, 0xFFFF9500, false),
        ClusterWidgetItem("clock", ClusterWidgetKind.CLOCK_TAG, 0.50f, 0.16f, 0.95f, 0xFFFFFFFF, false),
        ClusterWidgetItem("coolant", ClusterWidgetKind.COOLANT_TAG, 0.50f, 0.34f, 0.90f, 0xFF5E5CE6, false)
    )

    fun load(context: Context): List<ClusterWidgetItem> {
        val raw = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE).getString(KEY, null)
            ?: return defaultItems()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<ClusterWidgetItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val kind = ClusterWidgetKind.valueOf(obj.getString("kind"))
                list.add(
                    ClusterWidgetItem(
                        id = obj.getString("id"),
                        kind = kind,
                        xFrac = obj.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        yFrac = obj.optDouble("y", 0.5).toFloat().coerceIn(0.08f, 0.92f),
                        scale = obj.optDouble("s", 1.0).toFloat().coerceIn(0.45f, 1.85f),
                        accentHex = obj.optLong("c", 0xFFFF3B30),
                        visible = obj.optBoolean("v", true)
                    )
                )
            }
            if (list.isEmpty()) defaultItems() else list
        }.getOrElse { defaultItems() }
    }

    fun save(context: Context, items: List<ClusterWidgetItem>) {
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
            .putString(KEY, arr.toString())
            .apply()
    }
}

private val EDITOR_COLORS = listOf(
    0xFFFF3B30L to "竞速红",
    0xFF00E5FFL to "冰晶青",
    0xFFFFFFFFL to "纯白",
    0xFFFF9500L to "琥珀橙",
    0xFF34C759L to "极光绿",
    0xFF8E7CFFL to "霓虹紫"
)

/**
 * 2021款 星越L 1920×720（8:3）自由表盘编辑器（居中全应用浮层，无系统 Dialog）
 * 可开关原厂安全区虚线参考底图，拖动/缩放/换色/显隐各个表盘组件并持久化保存。
 */
@Composable
fun ClusterEditorOverlay(
    context: Context,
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
    var items by remember { mutableStateOf(CustomClusterLayoutStore.load(context)) }
    var selectedId by remember { mutableStateOf(items.firstOrNull { it.visible }?.id ?: items.first().id) }
    var showSafeZones by remember { mutableStateOf(true) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f * panelAlpha))
            .noRippleClickable { requestDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.96f else 0.92f)
                .widthIn(max = 1040.dp)
                .graphicsLayer {
                    scaleX = panelScale
                    scaleY = panelScale
                    alpha = panelAlpha
                }
                .clip(RoundedCornerShape(22.dp))
                .background(modalBg)
                .border(1.dp, border, RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 顶部标题栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "自由表盘编辑器 · 星越L 1920×720",
                        color = textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "按住组件直接拖动摆位；虚线框为原厂数字安全镂空区（建议避开）",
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
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            if (showSafeZones) "安全区：开" else "安全区：关",
                            color = if (showSafeZones) accent else textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF28A745))
                            .bubbleClickable {
                                CustomClusterLayoutStore.save(context, items)
                                onSaved("已保存自定义表盘布局（1920×720）")
                                requestDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("保存", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFEF4444))
                            .bubbleClickable { requestDismiss() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("关闭 ✕", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 1920×720 (8:3) 交互画布
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1920f / 720f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF07090E))
                    .border(1.5.dp, Color(0xFF2A3242), RoundedCornerShape(14.dp))
                    .onSizeChanged { canvasSize = it }
            ) {
                // 背景网格 + 星越L原厂安全区参考框
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // 极细辅助网格
                    val gridColor = Color.White.copy(alpha = 0.05f)
                    for (i in 1..7) {
                        val x = w * i / 8f
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }
                    for (j in 1..3) {
                        val y = h * j / 4f
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }
                    if (showSafeZones) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        val zoneStroke = Stroke(width = 1.6f, pathEffect = dash)
                        val zColor = Color(0xAA38BDF8)
                        // 左上时间区
                        drawRoundRect(zColor, Offset(w * 0.03f, h * 0.05f), Size(w * 0.14f, h * 0.14f), CornerRadius(8f, 8f), style = zoneStroke)
                        // 正中大字车速 + ADAS 区
                        drawRoundRect(zColor, Offset(w * 0.37f, h * 0.07f), Size(w * 0.26f, h * 0.28f), CornerRadius(12f, 12f), style = zoneStroke)
                        // 右上车外温度区
                        drawRoundRect(zColor, Offset(w * 0.83f, h * 0.05f), Size(w * 0.14f, h * 0.14f), CornerRadius(8f, 8f), style = zoneStroke)
                        // 左下转速小条/总里程区
                        drawRoundRect(zColor, Offset(w * 0.03f, h * 0.81f), Size(w * 0.28f, h * 0.14f), CornerRadius(8f, 8f), style = zoneStroke)
                        // 右下续航/水温/挡位区
                        drawRoundRect(zColor, Offset(w * 0.65f, h * 0.81f), Size(w * 0.32f, h * 0.14f), CornerRadius(8f, 8f), style = zoneStroke)
                    }
                }

                // 原厂数字文字水印（开启安全区时显示）
                if (showSafeZones) {
                    Text(clockText, color = Color(0x887DD3FC), fontSize = 9.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp))
                    Text("原厂车速 / 智能领航", color = Color(0x887DD3FC), fontSize = 9.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                    Text(snapshot.ambientTempC?.let { "${it.roundToInt()}°C" } ?: "24°C", color = Color(0x887DD3FC), fontSize = 9.sp, modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 8.dp))
                    Text("原厂里程 / 小转速", color = Color(0x887DD3FC), fontSize = 8.5.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 7.dp))
                    Text("原厂续航 / 水温 / 挡位", color = Color(0x887DD3FC), fontSize = 8.5.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 7.dp))
                }

                // 可自由拖动的小组件层
                items.filter { it.visible }.forEach { item ->
                    val isSel = item.id == selectedId
                    val itemColor = Color(item.accentHex)
                    val wPx = (canvasSize.width * item.kind.defaultW * item.scale).coerceAtLeast(32f)
                    val hPx = (canvasSize.height * item.kind.defaultH * item.scale).coerceAtLeast(18f)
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
                                if (isSel) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
                                else Modifier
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
                                                        yFrac = (cur.yFrac + dragAmount.y / canvasSize.height).coerceIn(0.08f, 0.92f)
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
                            ClusterWidgetKind.RPM_DIAL -> MiniDialPreview(
                                color = itemColor,
                                fraction = ((snapshot.rpm ?: 1800) / 6000f).coerceIn(0f, 1f),
                                valueText = "${((snapshot.rpm ?: 0) / 1000f).let { String.format("%.1f", it) }}",
                                unitText = "×1000rpm"
                            )
                            ClusterWidgetKind.SPEED_DIAL -> MiniDialPreview(
                                color = itemColor,
                                fraction = ((snapshot.speedKmh ?: 0) / 260f).coerceIn(0f, 1f),
                                valueText = "${snapshot.speedKmh ?: 0}",
                                unitText = "km/h"
                            )
                            ClusterWidgetKind.ACCENT_LINES -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(itemColor.copy(alpha = 0.88f)))
                                    Box(Modifier.fillMaxWidth().height(1.5.dp).background(itemColor.copy(alpha = 0.55f)))
                                }
                            }
                            ClusterWidgetKind.TPMS_MINI -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color(0x66121822)).border(1.dp, itemColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("胎压 2.4 Bar", color = itemColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            ClusterWidgetKind.FUEL_BAR -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().background(Color(0x66121822)).border(1.dp, itemColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text("油量 ${snapshot.fuelPercent.toInt()}%", color = itemColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
                                        Box(Modifier.fillMaxWidth((snapshot.fuelPercent / 100f).coerceIn(0.05f, 1f)).fillMaxHeight().background(itemColor))
                                    }
                                }
                            }
                            ClusterWidgetKind.CLOCK_TAG -> {
                                Text(clockText, color = itemColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            ClusterWidgetKind.COOLANT_TAG -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color(0x66121822)).border(1.dp, itemColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("水温 ${snapshot.coolantC ?: 88}°C", color = itemColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // 组件显隐快速切换条
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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

            // 选中组件属性面板（大小 / 配色 / 显隐 / 坐标 / 重置）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgCard)
                    .border(1.dp, border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "当前组件：${selected.kind.label}  ·  X ${(selected.xFrac * 1920).roundToInt()} / Y ${(selected.yFrac * 720).roundToInt()}  ·  缩放 ${(selected.scale * 100).roundToInt()}%",
                        color = textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(modalBg)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable { updateSelected { it.copy(visible = !it.visible) } }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(if (selected.visible) "隐藏" else "显示", color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(modalBg)
                                .border(1.dp, border, RoundedCornerShape(50))
                                .bubbleClickable {
                                    items = CustomClusterLayoutStore.defaultItems()
                                    selectedId = items.first().id
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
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
                            val active = selected.accentHex == hex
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
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
            // 指针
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
            Text(unitText, color = Color.White.copy(alpha = 0.65f), fontSize = 6.5.sp, maxLines = 1)
        }
    }
}
