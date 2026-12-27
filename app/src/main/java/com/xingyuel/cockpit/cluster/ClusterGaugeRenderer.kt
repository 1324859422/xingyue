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
import kotlin.math.sin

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

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(bgBrush)
            .border(1.dp, Color.Black.copy(alpha = 0.06f), RoundedCornerShape(radius))
    ) {
        // 若为本地导入图片，铺满底层并加一层轻微柔暗罩保证读数清晰
        if (customBitmap != null) {
            Image(
                bitmap = customBitmap,
                contentDescription = skin.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 10.dp else 22.dp, vertical = if (compact) 7.dp else 14.dp)
        ) {
            // 顶部信息条
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(clockText, color = skin.textSecondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Medium)
                if (!compact) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = if (customBitmap != null) 0.22f else 0.72f))
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    ) {
                        Text(skin.title, color = if (customBitmap != null) Color.White else skin.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text("22°C 晴", color = skin.textSecondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Medium)
            }

            // 中部主体
            when (skin.style) {
                ClusterLayoutStyle.APPLE_CLEAN -> AppleCleanLayout(skin, animSpeed, animRpm, snapshot, compact)
                ClusterLayoutStyle.POINTER_DIAL -> PointerDialLayout(skin, animSpeed, animRpm, snapshot, compact)
                ClusterLayoutStyle.MECHA_WHITE -> MechaBarLayout(skin, animSpeed, animRpm, snapshot, compact)
                ClusterLayoutStyle.SUNNY_MINIMAL -> SunnyMinimalLayout(skin, snapshot, compact)
                ClusterLayoutStyle.SPLIT_PLAYFUL -> SplitPlayfulLayout(skin, snapshot, compact)
            }

            // 底部磨砂胶囊条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(if (compact) 8.dp else 12.dp))
                    .background(if (customBitmap != null) Color.Black.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.74f))
                    .padding(horizontal = if (compact) 8.dp else 16.dp, vertical = if (compact) 3.dp else 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("油量 ${String.format("%.0f", snapshot.fuelPercent)}% · ${String.format("%.1f", snapshot.fuelLiters)}L", color = skin.textPrimary, fontSize = if (compact) 7.sp else 11.sp, fontWeight = FontWeight.Medium)
                Text("电压 ${snapshot.voltage?.let { String.format("%.1f", it) + "V" } ?: "--"}", color = skin.textPrimary, fontSize = if (compact) 7.sp else 11.sp, fontWeight = FontWeight.Medium)
                Text("水温 ${snapshot.coolantC?.let { "${it}°C" } ?: "--"}", color = skin.textPrimary, fontSize = if (compact) 7.sp else 11.sp, fontWeight = FontWeight.Medium)
                Text("${snapshot.gear} 挡", color = if (customBitmap != null) Color(0xFF38BDF8) else skin.accent, fontSize = if (compact) 7.sp else 12.sp, fontWeight = FontWeight.Bold)
            }

            // 原厂安全镂空参考区
            if (showSafeZones && !compact) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val stroke = Stroke(width = 2f, pathEffect = dash)
                    drawRoundRect(
                        color = Color(0xFF007AFF).copy(alpha = 0.6f),
                        topLeft = Offset(size.width * 0.36f, size.height * 0.14f),
                        size = Size(size.width * 0.28f, size.height * 0.56f),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = stroke
                    )
                }
            }
        }
    }
}

@Composable
private fun AppleCleanLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 12.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge((speed / 220f).coerceIn(0f, 1f), (s.speedKmh?.toString() ?: "--"), "km/h", skin.accent, Color(0xFFCBD5E1).copy(alpha = 0.55f), skin.textPrimary, compact, false)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .border(1.dp, Color.Black.copy(alpha = 0.06f), RoundedCornerShape(50))
                    .padding(horizontal = if (compact) 10.dp else 22.dp, vertical = if (compact) 3.dp else 7.dp)
            ) {
                Text("${s.gear} 挡", color = skin.accent, fontWeight = FontWeight.Bold, fontSize = if (compact) 10.sp else 18.sp)
            }
            if (!compact) Text(if (s.ecarxAvailable) "ECARX 已连接" else "模拟 / OBD", color = skin.textSecondary, fontSize = 11.sp)
        }
        ArcGauge((rpm / 6500f).coerceIn(0f, 1f), (s.rpm?.toString() ?: "--"), "RPM", skin.secondary, Color(0xFFCBD5E1).copy(alpha = 0.55f), skin.textPrimary, compact, false)
    }
}

@Composable
private fun PointerDialLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 12.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge((rpm / 6500f).coerceIn(0f, 1f), (s.rpm?.toString() ?: "--"), "×1000 r/min", skin.accent, Color(0xFFCBD5E1).copy(alpha = 0.7f), skin.textPrimary, compact, true)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text((s.speedKmh?.toString() ?: "--"), color = skin.textPrimary, fontSize = if (compact) 22.sp else 56.sp, fontWeight = FontWeight.Bold)
            Text("km/h", color = skin.textSecondary, fontSize = if (compact) 7.sp else 12.sp, fontWeight = FontWeight.Medium)
        }
        ArcGauge((speed / 220f).coerceIn(0f, 1f), (s.speedKmh?.toString() ?: "--"), "km/h", skin.secondary, Color(0xFFCBD5E1).copy(alpha = 0.7f), skin.textPrimary, compact, true)
    }
}

@Composable
private fun MechaBarLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = if (compact) 14.dp else 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 22.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Text("RPM 转速", color = skin.accent, fontSize = if (compact) 7.sp else 11.sp, fontWeight = FontWeight.SemiBold)
            Box(modifier = Modifier.fillMaxWidth().height(if (compact) 6.dp else 12.dp).clip(RoundedCornerShape(50)).background(Color.White)) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((rpm / 6500f).coerceIn(0.05f, 1f)).clip(RoundedCornerShape(50)).background(skin.secondary))
            }
            Text((s.rpm?.toString() ?: "--"), color = skin.textPrimary, fontSize = if (compact) 10.sp else 18.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
            Text((s.speedKmh?.toString() ?: "--"), color = skin.textPrimary, fontSize = if (compact) 26.sp else 64.sp, fontWeight = FontWeight.Bold)
            Text("km/h · ${s.gear}", color = skin.accent, fontSize = if (compact) 8.sp else 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Text("车速能量", color = skin.accent, fontSize = if (compact) 7.sp else 11.sp, fontWeight = FontWeight.SemiBold)
            Box(modifier = Modifier.fillMaxWidth().height(if (compact) 6.dp else 12.dp).clip(RoundedCornerShape(50)).background(Color.White)) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((speed / 200f).coerceIn(0.04f, 1f)).clip(RoundedCornerShape(50)).background(skin.accent))
            }
            Text((s.voltage?.let { String.format("%.1f", it) + "V" } ?: "--"), color = skin.textPrimary, fontSize = if (compact) 10.sp else 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SunnyMinimalLayout(skin: ClusterSkin, s: VehicleSnapshot, compact: Boolean) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text((s.speedKmh?.toString() ?: "--"), color = skin.textPrimary, fontSize = if (compact) 28.sp else 72.sp, fontWeight = FontWeight.Bold)
        Text("km/h  ·  轻盈巡航  ·  ${s.rpm?.toString() ?: "--"} RPM", color = skin.textSecondary, fontSize = if (compact) 7.sp else 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SplitPlayfulLayout(skin: ClusterSkin, s: VehicleSnapshot, compact: Boolean) {
    Row(modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 12.dp else 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text((s.rpm?.toString() ?: "--"), color = skin.accent, fontSize = if (compact) 14.sp else 36.sp, fontWeight = FontWeight.Bold)
            Text("RPM", color = skin.textSecondary, fontSize = if (compact) 7.sp else 12.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.88f))
                .padding(horizontal = if (compact) 12.dp else 28.dp, vertical = if (compact) 4.dp else 10.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text((s.speedKmh?.toString() ?: "--"), color = Color(0xFF1C1917), fontSize = if (compact) 22.sp else 56.sp, fontWeight = FontWeight.Bold)
                Text("km/h · ${s.gear}", color = skin.secondary, fontSize = if (compact) 7.sp else 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text((s.voltage?.let { String.format("%.1f", it) + "V" } ?: "--"), color = skin.secondary, fontSize = if (compact) 14.sp else 36.sp, fontWeight = FontWeight.Bold)
            Text("电瓶电压", color = skin.textSecondary, fontSize = if (compact) 7.sp else 12.sp)
        }
    }
}

@Composable
private fun ArcGauge(
    progress: Float,
    valueText: String,
    labelText: String,
    arcColor: Color,
    trackColor: Color,
    textColor: Color,
    compact: Boolean,
    drawNeedle: Boolean
) {
    val sizeDp = if (compact) 66.dp else 156.dp
    Box(modifier = Modifier.size(sizeDp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = if (compact) 5.dp.toPx() else 11.dp.toPx()
            val inset = strokeW / 2f + 2f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val startAngle = 140f
            val sweepTotal = 260f

            drawArc(trackColor, startAngle, sweepTotal, false, Offset(inset, inset), arcSize, style = Stroke(strokeW, cap = StrokeCap.Round))
            drawArc(arcColor, startAngle, sweepTotal * progress, false, Offset(inset, inset), arcSize, style = Stroke(strokeW, cap = StrokeCap.Round))

            if (drawNeedle) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f - strokeW - 5f
                val angleRad = (startAngle + sweepTotal * progress) * (PI / 180.0)
                val tip = Offset(center.x + (radius * cos(angleRad)).toFloat(), center.y + (radius * sin(angleRad)).toFloat())
                drawLine(arcColor, center, tip, strokeWidth = if (compact) 2.5.dp.toPx() else 3.5.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(textColor, radius = if (compact) 2.5.dp.toPx() else 5.5.dp.toPx(), center = center)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (compact) 14.dp else 28.dp)) {
            if (!drawNeedle) {
                Text(valueText, color = textColor, fontSize = if (compact) 14.sp else 36.sp, fontWeight = FontWeight.Bold)
            }
            Text(labelText, color = textColor.copy(alpha = 0.7f), fontSize = if (compact) 6.sp else 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}
