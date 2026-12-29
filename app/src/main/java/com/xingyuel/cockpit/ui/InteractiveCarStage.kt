package com.xingyuel.cockpit.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xingyuel.cockpit.R
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import java.io.File
import java.util.Locale

enum class CarZonePopup {
    NONE,
    SEAT,
    TRUNK,
    AUTOMATION
}

private enum class Car3DCameraPreset(val jsKey: String, val label: String) {
    EXTERIOR("exterior", "车外全景"),
    INTERIOR("interior", "进入车内"),
    TOP("top", "俯视全景"),
    REAR("rear", "车尾")
}

private class Car3DJsBridge(
    private val mainHandler: Handler,
    private val onZone: (String) -> Unit,
    private val onError: () -> Unit
) {
    @JavascriptInterface
    fun onZoneClick(zone: String) {
        mainHandler.post { onZone(zone) }
    }

    @JavascriptInterface
    fun onWebGLError(reason: String) {
        mainHandler.post { onError() }
    }
}

/**
 * V15.1.0 旗舰级真 3D 2021款吉利星越L（极光白外观 + 棕白双拼内饰）互动展台：
 * - 离线 Three.js WebGL 渲染：单指 360° 上下左右自由旋转、双指缩放、车外/车内/俯视/车尾四视角平滑飞行
 * - 精准 3D 射线点击：前风挡除雾（双向开关同步，仅亮前风挡绝不误亮机盖）、后风挡除雾、主副驾座椅、电动后备箱
 * - 实时动态物理反馈：车轮随车速旋转、前轮与方向盘联动、车速气流线、刹车高亮贯穿尾灯、转向灯闪烁、后备箱电动开启
 * - 零后台耗电：离开「实时监控」标签后自动 pause3D + destroy WebView，GPU/CPU 占用立即归零
 * - 支持热加载自定义高精度模型：将任意 GLB 放至 Download/binz_car.glb 即可自动替换
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun LiveCar3DStudioStage(
    snapshot: VehicleSnapshot,
    vhal: AdvancedVhalSnapshot,
    frontDefrostOn: Boolean,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onToggleFrontDefrost: () -> Unit,
    onToggleRearDefrost: () -> Unit,
    onOpenSeatPanel: () -> Unit,
    onOpenTrunkPanel: () -> Unit
) {
    val isCompact = LocalCompactLayout.current
    var cameraPreset by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR) }
    var nightStudio by remember { mutableStateOf(true) }
    var webGlFailed by remember { mutableStateOf(false) }
    var webPageReady by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestFrontDefrost by rememberUpdatedState(onToggleFrontDefrost)
    val latestRearDefrost by rememberUpdatedState(onToggleRearDefrost)
    val latestSeatPanel by rememberUpdatedState(onOpenSeatPanel)
    val latestTrunkPanel by rememberUpdatedState(onOpenTrunkPanel)

    val speed = snapshot.speedKmh ?: 0
    val rpm = snapshot.rpm ?: (vhal.vhalRpm ?: 0)
    val steer = snapshot.steeringAngleRaw ?: 0f
    val accel = snapshot.accelPercent ?: (vhal.accelPedalPct ?: 0f)
    val brake = snapshot.brakePercent ?: if (vhal.brakePedalOn == true) 75f else 0f
    val turnLeft = vhal.turnLeftOn == true
    val turnRight = vhal.turnRightOn == true

    // 实时同步车辆状态到 3D 展台（仅在页面加载完成后推送）
    LaunchedEffect(
        webPageReady, speed, rpm, steer, accel, brake,
        frontDefrostOn, snapshot.rearDefrostOn,
        snapshot.driverSeatHeat, snapshot.driverSeatVent, snapshot.passengerSeatHeat,
        snapshot.trunkOpen, turnLeft, turnRight, nightStudio
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!webPageReady || webGlFailed) return@LaunchedEffect
        val jsPayload = String.format(
            Locale.US,
            "{\"speed\":%d,\"rpm\":%d,\"steer\":%.1f,\"accel\":%.1f,\"brake\":%.1f," +
                "\"frontDefrost\":%b,\"rearDefrost\":%b,\"driverHeat\":%d,\"driverVent\":%d," +
                "\"passHeat\":%d,\"trunkOpen\":%b,\"turnLeft\":%b,\"turnRight\":%b,\"nightStudio\":%b}",
            speed, rpm, steer, accel, brake,
            frontDefrostOn, snapshot.rearDefrostOn,
            snapshot.driverSeatHeat, snapshot.driverSeatVent, snapshot.passengerSeatHeat,
            snapshot.trunkOpen, turnLeft, turnRight, nightStudio
        )
        wv.evaluateJavascript("window.updateCarState&&window.updateCarState($jsPayload);", null)
    }

    // 视角切换平滑飞行
    LaunchedEffect(webPageReady, cameraPreset) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!webPageReady || webGlFailed) return@LaunchedEffect
        wv.evaluateJavascript("window.setCameraPreset&&window.setCameraPreset('${cameraPreset.jsKey}');", null)
    }

    // 严格生命周期释放：离开实时监控页立即停止 3D 渲染并销毁 WebView
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.evaluateJavascript("window.pause3D&&window.pause3D();", null)
                webViewRef?.onPause()
                webViewRef?.loadUrl("about:blank")
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    val stageHeight = if (isCompact) 280.dp else 330.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF070D19))
            .border(1.dp, border, RoundedCornerShape(18.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeight)
        ) {
            if (!webGlFailed) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(AndroidColor.parseColor("#070D19"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = true
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            settings.setSupportZoom(false)
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false
                            overScrollMode = WebView.OVER_SCROLL_NEVER

                            // 允许在 3D 区域内自由上下左右旋转，不与页面纵向滚动冲突
                            setOnTouchListener { v, event ->
                                when (event.actionMasked) {
                                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                        v.parent?.requestDisallowInterceptTouchEvent(true)
                                    }
                                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                        v.parent?.requestDisallowInterceptTouchEvent(false)
                                    }
                                }
                                false
                            }

                            addJavascriptInterface(
                                Car3DJsBridge(
                                    mainHandler = mainHandler,
                                    onZone = { zone ->
                                        when (zone) {
                                            "front_windshield" -> latestFrontDefrost()
                                            "rear_windshield" -> latestRearDefrost()
                                            "seat_driver", "seat_pass" -> latestSeatPanel()
                                            "trunk" -> latestTrunkPanel()
                                        }
                                    },
                                    onError = { webGlFailed = true }
                                ),
                                "AndroidCar3D"
                            )

                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    webPageReady = true
                                    // 若用户放了自定义高精度模型 Download/binz_car.glb，自动热加载
                                    runCatching {
                                        val customGlb = File(
                                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                            "binz_car.glb"
                                        )
                                        if (customGlb.exists() && customGlb.canRead()) {
                                            view?.evaluateJavascript(
                                                "window.loadCustomGlb&&window.loadCustomGlb('file://${customGlb.absolutePath}');",
                                                null
                                            )
                                        }
                                    }
                                }
                            }

                            loadUrl("file:///android_asset/car3d.html")
                            webViewRef = this
                        }
                    }
                )
            } else {
                // WebGL 不可用时的平滑降级：直接展示极光白 + 棕白双拼影棚渲染图
                val fallbackRes = if (cameraPreset == Car3DCameraPreset.INTERIOR) {
                    R.drawable.car_xingyuel_int
                } else {
                    R.drawable.car_xingyuel_ext
                }
                Image(
                    painter = painterResource(id = fallbackRes),
                    contentDescription = "2021 吉利星越L 3D 展台",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 顶部渐变暗角 + 悬浮 HUD
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xCC060B16), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (speed > 0) Color(0xFF38BDF8) else Color(0xFF28A745))
                    )
                    Column {
                        Text(
                            text = "2021 星越L · 极光白 / 棕白双拼 3D",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${snapshot.gear}挡 · ${speed} km/h · ${rpm} RPM",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // 四视角切换 + 展厅光影切换
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Car3DCameraPreset.values().forEach { preset ->
                        val sel = cameraPreset == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) accent else Color(0x99111B2E))
                                .border(
                                    1.dp,
                                    if (sel) accent else Color.White.copy(alpha = 0.16f),
                                    RoundedCornerShape(50)
                                )
                                .bubbleClickable { cameraPreset = preset }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = preset.label,
                                color = if (sel) Color.White else Color(0xFFCBD5E1),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99111B2E))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .bubbleClickable { nightStudio = !nightStudio }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (nightStudio) "暗夜棚" else "明亮棚",
                            color = Color(0xFFFDE68A),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 底部渐变提示栏 + 快捷直控状态胶囊
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xDD060B16))
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "单指 360° 上下左右旋转 · 双指缩放 · 点前挡/座椅/车尾直控",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StageQuickChip(
                        label = if (frontDefrostOn) "前除雾 开" else "前除雾",
                        active = frontDefrostOn,
                        activeColor = Color(0xFFF59E0B),
                        onClick = onToggleFrontDefrost
                    )
                    StageQuickChip(
                        label = if (snapshot.rearDefrostOn) "后除雾 开" else "后除雾",
                        active = snapshot.rearDefrostOn,
                        activeColor = Color(0xFFF59E0B),
                        onClick = onToggleRearDefrost
                    )
                    val seatActive = snapshot.driverSeatHeat > 0 || snapshot.driverSeatVent > 0 || snapshot.passengerSeatHeat > 0
                    StageQuickChip(
                        label = if (seatActive) "座椅控制 ●" else "座椅控制",
                        active = seatActive,
                        activeColor = if (snapshot.driverSeatVent > 0 && snapshot.driverSeatHeat == 0) Color(0xFF0EA5E9) else Color(0xFFEF4444),
                        onClick = onOpenSeatPanel
                    )
                    StageQuickChip(
                        label = if (snapshot.trunkOpen) "后备箱 开" else "后备箱",
                        active = snapshot.trunkOpen,
                        activeColor = accent,
                        onClick = onOpenTrunkPanel
                    )
                }
            }
        }
    }
}

@Composable
private fun StageQuickChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) activeColor.copy(alpha = 0.88f) else Color(0xAA111B2E))
            .border(
                1.dp,
                if (active) activeColor else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(50)
            )
            .bubbleClickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFCBD5E1),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun CabinTempChip(
    isOutdoor: Boolean,
    tempC: Float?,
    bgCard: Color,
    border: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    val tempColor = when {
        tempC == null -> textSecondary
        tempC < 12f -> Color(0xFF38BDF8)
        tempC <= 26f -> Color(0xFF34D399)
        else -> Color(0xFFFB923C)
    }
    val label = if (isOutdoor) "车外" else "车内"
    val valueText = tempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--°C"
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(13.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            if (isOutdoor) {
                drawCircle(color = Color(0xFFFBBF24), radius = w * 0.24f, center = Offset(w * 0.38f, h * 0.36f))
                drawRoundRect(
                    color = tempColor,
                    topLeft = Offset(w * 0.24f, h * 0.54f),
                    size = Size(w * 0.64f, h * 0.28f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.14f, h * 0.14f)
                )
            } else {
                drawLine(tempColor, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.64f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = tempColor, radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.74f))
                drawCircle(color = tempColor.copy(alpha = 0.35f), radius = w * 0.44f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
        }
        Text(text = label, color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(text = valueText, color = tempColor, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
    }
}
