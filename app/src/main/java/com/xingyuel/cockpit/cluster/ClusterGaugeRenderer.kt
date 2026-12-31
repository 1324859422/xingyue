package com.xingyuel.cockpit.cluster

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * V9 自适应无拉伸表盘渲染器：
 * - 顶栏 + weight(1f) 中部主体 + 底部状态条严格分层，杜绝底部文字被遮挡
 * - 所有圆弧表盘严格锁定 1:1 正圆（min(width, height)），无论缩略图、弹窗、投射预览还是全屏绝不拉伸压扁
 */
@Composable
fun ClusterDashboardView(
    skin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showSafeZones: Boolean = false
) {
    val animSpeed by animateFloatAsState(
        targetValue = (snapshot.speedKmh ?: 0).toFloat(),
        animationSpec = tween(durationMillis = 220),
        label = "speed"
    )
    val animRpm by animateFloatAsState(
        targetValue = (snapshot.rpm ?: 0).toFloat(),
        animationSpec = tween(durationMillis = 220),
        label = "rpm"
    )

    val customBitmap = remember(skin.customImagePath) {
        skin.customImagePath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }

    val bgBrush = when (skin.style) {
        ClusterLayoutStyle.SPLIT_PLAYFUL -> Brush.horizontalGradient(listOf(skin.bgStart, skin.bgEnd))
        else -> Brush.linearGradient(listOf(skin.bgStart, skin.bgEnd))
    }

    val radius = if (compact) 12.dp else 20.dp

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(bgBrush)
            .border(1.dp, Color.Black.copy(alpha = 0.06f), RoundedCornerShape(radius))
    ) {
        // 按实际容器高度动态比例系数，确保各种屏幕/弹窗尺寸下字体与表盘严格协调
        val isSmall = compact || maxHeight < 175.dp || maxWidth < 340.dp
        val scale = (min(maxWidth.value / 540f, maxHeight.value / 220f)).coerceIn(0.45f, 1.45f)

        if (customBitmap != null) {
            Image(
                bitmap = customBitmap,
                contentDescription = skin.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.24f)))
        }

        val isLightBg = (skin.bgStart.red * 0.299f + skin.bgStart.green * 0.587f + skin.bgStart.blue * 0.114f) > 0.55f
        val capsuleFrostBg = when {
            customBitmap != null -> Color.Black.copy(alpha = 0.44f)
            isLightBg -> Color.White.copy(alpha = 0.78f)
            else -> Color.Black.copy(alpha = 0.38f)
        }
        val titleFrostBg = when {
            customBitmap != null -> Color.Black.copy(alpha = 0.36f)
            isLightBg -> Color.White.copy(alpha = 0.72f)
            else -> Color.White.copy(alpha = 0.10f)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isSmall) 10.dp else 18.dp, vertical = if (isSmall) 6.dp else 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. 顶部信息条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(clockText, color = skin.textSecondary, fontSize = (10f * scale).coerceIn(8f, 13f).sp, fontWeight = FontWeight.Medium)
                if (!isSmall) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(titleFrostBg)
                            .border(0.8.dp, skin.accent.copy(alpha = 0.32f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(skin.title, color = if (customBitmap != null) Color.White else skin.textSecondary, fontSize = (10f * scale).coerceIn(9f, 12f).sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text("22°C 晴", color = skin.textSecondary, fontSize = (10f * scale).coerceIn(8f, 13f).sp, fontWeight = FontWeight.Medium)
            }

            // 2. 中部主体区（独立 weight(1f)，绝不与上下条重叠）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = if (isSmall) 2.dp else 6.dp),
                contentAlignment = Alignment.Center
            ) {
                when (skin.style) {
                    ClusterLayoutStyle.APPLE_CLEAN -> AppleCleanLayout(skin, animSpeed, animRpm, snapshot, scale, isSmall)
                    ClusterLayoutStyle.POINTER_DIAL -> PointerDialLayout(skin, animSpeed, animRpm, snapshot, scale, isSmall)
                    ClusterLayoutStyle.MECHA_WHITE -> MechaBarLayout(skin, animSpeed, animRpm, snapshot, scale, isSmall)
                    ClusterLayoutStyle.SUNNY_MINIMAL -> SunnyMinimalLayout(skin, snapshot, scale)
                    ClusterLayoutStyle.SPLIT_PLAYFUL -> SplitPlayfulLayout(skin, snapshot, scale, isSmall)
                }

                // 原厂安全镂空参考区（仅限居中空白区，不遮挡左右表盘）
                if (showSafeZones && !isSmall) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        val stroke = Stroke(width = 2f, pathEffect = dash)
                        val boxW = (size.width * 0.24f).coerceAtMost(size.height * 1.1f)
                        val boxH = size.height * 0.78f
                        drawRoundRect(
                            color = Color(0xFF007AFF).copy(alpha = 0.55f),
                            topLeft = Offset((size.width - boxW) / 2f, (size.height - boxH) / 2f),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(14f, 14f),
                            style = stroke
                        )
                    }
                }
            }

            // 3. 底部磨砂胶囊条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (isSmall) 7.dp else 12.dp))
                    .background(capsuleFrostBg)
                    .padding(horizontal = if (isSmall) 8.dp else 14.dp, vertical = if (isSmall) 3.dp else 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fs = (9.5f * scale).coerceIn(7f, 12f).sp
                Text("油量 ${String.format("%.0f", snapshot.fuelPercent)}% · ${String.format("%.1f", snapshot.fuelLiters)}L", color = skin.textPrimary, fontSize = fs, fontWeight = FontWeight.Medium)
                Text("机油 ${snapshot.oilLevelPct?.let { "${it}%" } ?: "--"}", color = skin.textPrimary, fontSize = fs, fontWeight = FontWeight.Medium)
                Text("油耗 ${snapshot.avgFuelL100?.let { String.format("%.1f", it) } ?: "--"}", color = skin.textPrimary, fontSize = fs, fontWeight = FontWeight.Medium)
                Text("${snapshot.gear} 挡", color = if (customBitmap != null) Color(0xFF38BDF8) else skin.accent, fontSize = fs, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AppleCleanLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, scale: Float, isSmall: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge(
            progress = (speed / 220f).coerceIn(0f, 1f),
            valueText = s.speedKmh?.toString() ?: "--",
            unitText = "km/h",
            activeColor = skin.accent,
            trackColor = Color(0xFFCBD5E1).copy(alpha = 0.55f),
            textColor = skin.textPrimary,
            scale = scale,
            pointerMode = false,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        Column(
            modifier = Modifier.weight(0.7f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isSmall) 2.dp else 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .border(1.dp, Color.Black.copy(alpha = 0.06f), RoundedCornerShape(50))
                    .padding(horizontal = (16f * scale).coerceIn(8f, 22f).dp, vertical = (5f * scale).coerceIn(2f, 8f).dp)
            ) {
                Text("${s.gear} 挡", color = skin.accent, fontWeight = FontWeight.Bold, fontSize = (15f * scale).coerceIn(9f, 20f).sp)
            }
            if (!isSmall) {
                Text(if (s.ecarxAvailable) "ECARX 已连" else "模拟 / OBD", color = skin.textSecondary, fontSize = (10f * scale).coerceIn(8f, 12f).sp)
            }
        }
        ArcGauge(
            progress = (rpm / 6500f).coerceIn(0f, 1f),
            valueText = s.rpm?.toString() ?: "--",
            unitText = "RPM",
            activeColor = skin.secondary,
            trackColor = Color(0xFFCBD5E1).copy(alpha = 0.55f),
            textColor = skin.textPrimary,
            scale = scale,
            pointerMode = false,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

@Composable
private fun PointerDialLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, scale: Float, isSmall: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge(
            progress = (rpm / 6500f).coerceIn(0f, 1f),
            valueText = s.rpm?.toString() ?: "--",
            unitText = "×1000 r/min",
            activeColor = skin.accent,
            trackColor = Color(0xFFCBD5E1).copy(alpha = 0.7f),
            textColor = skin.textPrimary,
            scale = scale,
            pointerMode = true,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        Column(modifier = Modifier.weight(0.7f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s.speedKmh?.toString() ?: "--", color = skin.textPrimary, fontSize = (38f * scale).coerceIn(18f, 56f).sp, fontWeight = FontWeight.Bold)
            Text("km/h", color = skin.textSecondary, fontSize = (10f * scale).coerceIn(7f, 13f).sp, fontWeight = FontWeight.Medium)
        }
        ArcGauge(
            progress = (speed / 220f).coerceIn(0f, 1f),
            valueText = s.speedKmh?.toString() ?: "--",
            unitText = "km/h",
            activeColor = skin.secondary,
            trackColor = Color(0xFFCBD5E1).copy(alpha = 0.7f),
            textColor = skin.textPrimary,
            scale = scale,
            pointerMode = true,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

@Composable
private fun MechaBarLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, scale: Float, isSmall: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isSmall) 8.dp else 18.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (isSmall) 3.dp else 6.dp)) {
            Text("RPM 转速", color = skin.accent, fontSize = (9.5f * scale).coerceIn(7f, 12f).sp, fontWeight = FontWeight.SemiBold)
            Box(modifier = Modifier.fillMaxWidth().height((9f * scale).coerceIn(5f, 12f).dp).clip(RoundedCornerShape(50)).background(skin.textPrimary.copy(alpha = 0.16f))) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((rpm / 6500f).coerceIn(0.05f, 1f)).clip(RoundedCornerShape(50)).background(skin.secondary))
            }
            Text(s.rpm?.toString() ?: "--", color = skin.textPrimary, fontSize = (15f * scale).coerceIn(10f, 20f).sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
            Text(s.speedKmh?.toString() ?: "--", color = skin.textPrimary, fontSize = (42f * scale).coerceIn(20f, 62f).sp, fontWeight = FontWeight.Bold)
            Text("km/h · ${s.gear}", color = skin.accent, fontSize = (10f * scale).coerceIn(7.5f, 13f).sp, fontWeight = FontWeight.SemiBold)
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(if (isSmall) 3.dp else 6.dp)) {
            Text("车速能量", color = skin.accent, fontSize = (9.5f * scale).coerceIn(7f, 12f).sp, fontWeight = FontWeight.SemiBold)
            Box(modifier = Modifier.fillMaxWidth().height((9f * scale).coerceIn(5f, 12f).dp).clip(RoundedCornerShape(50)).background(skin.textPrimary.copy(alpha = 0.16f))) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((speed / 200f).coerceIn(0.04f, 1f)).clip(RoundedCornerShape(50)).background(skin.accent))
            }
            Text(s.voltage?.let { String.format("%.1f", it) + "V" } ?: "--", color = skin.textPrimary, fontSize = (15f * scale).coerceIn(10f, 20f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SunnyMinimalLayout(skin: ClusterSkin, s: VehicleSnapshot, scale: Float) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(s.speedKmh?.toString() ?: "--", color = skin.textPrimary, fontSize = (48f * scale).coerceIn(22f, 68f).sp, fontWeight = FontWeight.Bold)
        Text("km/h · 轻盈巡航 · ${s.rpm?.toString() ?: "--"} RPM", color = skin.textSecondary, fontSize = (10.5f * scale).coerceIn(7.5f, 13f).sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SplitPlayfulLayout(skin: ClusterSkin, s: VehicleSnapshot, scale: Float, isSmall: Boolean) {
    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s.rpm?.toString() ?: "--", color = skin.accent, fontSize = (24f * scale).coerceIn(12f, 36f).sp, fontWeight = FontWeight.Bold)
            Text("RPM", color = skin.textSecondary, fontSize = (9.5f * scale).coerceIn(7f, 12f).sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(if (isSmall) 12.dp else 18.dp))
                .background(Color.White.copy(alpha = 0.88f))
                .padding(horizontal = (20f * scale).coerceIn(10f, 28f).dp, vertical = (7f * scale).coerceIn(3f, 10f).dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.speedKmh?.toString() ?: "--", color = Color(0xFF1C1917), fontSize = (38f * scale).coerceIn(18f, 54f).sp, fontWeight = FontWeight.Bold)
                Text("km/h · ${s.gear}", color = skin.secondary, fontSize = (10f * scale).coerceIn(7f, 12f).sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s.oilLevelPct?.let { "${it}%" } ?: "--", color = skin.secondary, fontSize = (24f * scale).coerceIn(12f, 36f).sp, fontWeight = FontWeight.Bold)
            Text("机油液位", color = skin.textSecondary, fontSize = (9.5f * scale).coerceIn(7f, 12f).sp)
        }
    }
}

/**
 * 严格 1:1 正圆表盘：diameter = min(width, height)，彻底杜绝任何拉伸或压扁！
 */
@Composable
private fun ArcGauge(
    progress: Float,
    valueText: String,
    unitText: String,
    activeColor: Color,
    trackColor: Color,
    textColor: Color,
    scale: Float,
    pointerMode: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = (12f * scale).coerceIn(5f, 18f)
            val diameter = (min(size.width, size.height) - strokeW * 1.4f).coerceAtLeast(24f)
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            val startAngle = 140f
            val sweepTotal = 260f

            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            if (pointerMode) {
                val angleDeg = startAngle + sweepTotal * progress.coerceIn(0f, 1f)
                val angleRad = angleDeg * PI / 180.0
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = diameter * 0.36f
                val endX = cx + (cos(angleRad) * r).toFloat()
                val endY = cy + (sin(angleRad) * r).toFloat()
                drawLine(
                    color = activeColor,
                    start = Offset(cx, cy),
                    end = Offset(endX, endY),
                    strokeWidth = (strokeW * 0.42f).coerceIn(2.5f, 6f),
                    cap = StrokeCap.Round
                )
                drawCircle(color = textColor, radius = (strokeW * 0.48f).coerceIn(3f, 7f), center = Offset(cx, cy))
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = if (pointerMode) Modifier.align(Alignment.BottomCenter).padding(bottom = (8f * scale).coerceIn(3f, 14f).dp) else Modifier
        ) {
            if (!pointerMode) {
                Text(
                    text = valueText,
                    color = textColor,
                    fontSize = (24f * scale).coerceIn(12f, 34f).sp,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = valueText,
                    color = textColor,
                    fontSize = (15f * scale).coerceIn(9f, 22f).sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = unitText,
                color = textColor.copy(alpha = 0.85f),
                fontSize = (9.5f * scale).coerceIn(7.5f, 12f).sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
