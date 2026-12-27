package com.xingyuel.cockpit.cluster

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 动态仪表渲染器：支持 5 种截然不同的风格（双环、机械指针表盘、机甲蓝白条形、晴空极简、双色分屏）
 */
@Composable
fun ClusterDashboardView(
    skin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val animSpeed by animateFloatAsState(
        targetValue = snapshot.speedKmh.toFloat(),
        animationSpec = tween(durationMillis = 220),
        label = "speed"
    )
    val animRpm by animateFloatAsState(
        targetValue = snapshot.rpm.toFloat(),
        animationSpec = tween(durationMillis = 220),
        label = "rpm"
    )

    val bgBrush = when (skin.style) {
        ClusterLayoutStyle.SPLIT_PLAYFUL -> Brush.horizontalGradient(listOf(skin.bgStart, skin.bgEnd))
        else -> Brush.linearGradient(listOf(skin.bgStart, skin.bgEnd))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (compact) 10.dp else 14.dp))
            .background(bgBrush)
            .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 8.dp else 12.dp)
    ) {
        // 顶部细微状态条（时间 + 温度）
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(clockText, color = skin.textSecondary, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Medium)
            Text(skin.title, color = skin.textSecondary, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Medium)
            Text("22°C 晴", color = skin.textSecondary, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Medium)
        }

        // 中部主体：按风格渲染不同造型
        when (skin.style) {
            ClusterLayoutStyle.POINTER_DIAL -> PointerDialLayout(skin, animSpeed, animRpm, snapshot, compact)
            ClusterLayoutStyle.MECHA_BAR -> MechaBarLayout(skin, animSpeed, animRpm, snapshot, compact)
            ClusterLayoutStyle.SUNNY_MINIMAL -> SunnyMinimalLayout(skin, snapshot, compact)
            ClusterLayoutStyle.SPLIT_PLAYFUL -> SplitPlayfulLayout(skin, snapshot, compact)
            ClusterLayoutStyle.DUAL_RING -> DualRingLayout(skin, animSpeed, animRpm, snapshot, compact)
        }

        // 底部精简信息条（油量、电压、水温、挡位）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = if (skin.textPrimary == Color(0xFF0F172A)) 0.08f else 0.25f))
                .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = if (compact) 3.dp else 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("油量 ${String.format("%.0f", snapshot.fuelPercent)}% (${String.format("%.1f", snapshot.fuelLiters)}L)", color = skin.textPrimary, fontSize = if (compact) 8.sp else 11.sp, fontWeight = FontWeight.Medium)
            Text("电压 ${String.format("%.1f", snapshot.voltage)}V", color = skin.textPrimary, fontSize = if (compact) 8.sp else 11.sp, fontWeight = FontWeight.Medium)
            Text("水温 ${snapshot.coolantC}°C", color = skin.textPrimary, fontSize = if (compact) 8.sp else 11.sp, fontWeight = FontWeight.Medium)
            Text("挡位 ${snapshot.gear}", color = skin.accent, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DualRingLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 14.dp else 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge(
            progress = (speed / 220f).coerceIn(0f, 1f),
            valueText = "${s.speedKmh}",
            labelText = "KM/H 车速",
            arcColor = skin.accent,
            trackColor = skin.textSecondary.copy(alpha = 0.22f),
            textColor = skin.textPrimary,
            compact = compact,
            drawNeedle = false
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(skin.accent)
                    .padding(horizontal = if (compact) 10.dp else 20.dp, vertical = if (compact) 3.dp else 6.dp)
            ) {
                Text("${s.gear} 挡", color = Color(0xFF06101B), fontWeight = FontWeight.Black, fontSize = if (compact) 11.sp else 18.sp)
            }
            if (!compact) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(if (s.ecarxAvailable) "ECARX 实车" else "模拟演示", color = skin.textSecondary, fontSize = 11.sp)
            }
        }
        ArcGauge(
            progress = (rpm / 6500f).coerceIn(0f, 1f),
            valueText = "${s.rpm}",
            labelText = "RPM 转速",
            arcColor = skin.secondary,
            trackColor = skin.textSecondary.copy(alpha = 0.22f),
            textColor = skin.textPrimary,
            compact = compact,
            drawNeedle = false
        )
    }
}

@Composable
private fun PointerDialLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 14.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ArcGauge(
            progress = (rpm / 6500f).coerceIn(0f, 1f),
            valueText = "${s.rpm}",
            labelText = "RPM",
            arcColor = skin.accent,
            trackColor = skin.textSecondary.copy(alpha = 0.25f),
            textColor = skin.textPrimary,
            compact = compact,
            drawNeedle = true
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${s.speedKmh}", color = skin.textPrimary, fontSize = if (compact) 24.sp else 54.sp, fontWeight = FontWeight.Black)
            Text("KM/H", color = skin.textSecondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Bold)
        }
        ArcGauge(
            progress = (speed / 220f).coerceIn(0f, 1f),
            valueText = "${s.speedKmh}",
            labelText = "KM/H",
            arcColor = skin.secondary,
            trackColor = skin.textSecondary.copy(alpha = 0.25f),
            textColor = skin.textPrimary,
            compact = compact,
            drawNeedle = true
        )
    }
}

@Composable
private fun MechaBarLayout(skin: ClusterSkin, speed: Float, rpm: Float, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = if (compact) 16.dp else 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 20.dp)
    ) {
        // 左侧机甲装饰能量块
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Text("ENERGY / RPM", color = skin.accent, fontSize = if (compact) 7.sp else 10.sp, fontWeight = FontWeight.Bold)
            Box(modifier = Modifier.fillMaxWidth().height(if (compact) 6.dp else 14.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.7f))) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((rpm / 6500f).coerceIn(0.05f, 1f)).background(skin.secondary))
            }
            Text("${s.rpm} RPM", color = skin.textPrimary, fontSize = if (compact) 9.sp else 14.sp, fontWeight = FontWeight.Bold)
        }
        // 中间大字数字
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
            Text("${s.speedKmh}", color = skin.textPrimary, fontSize = if (compact) 28.sp else 64.sp, fontWeight = FontWeight.Black)
            Text("KM/H · ${s.gear}", color = skin.accent, fontSize = if (compact) 9.sp else 13.sp, fontWeight = FontWeight.Bold)
        }
        // 右侧速度条
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Text("SPEED LIMIT", color = skin.accent, fontSize = if (compact) 7.sp else 10.sp, fontWeight = FontWeight.Bold)
            Box(modifier = Modifier.fillMaxWidth().height(if (compact) 6.dp else 14.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.7f))) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth((speed / 200f).coerceIn(0.04f, 1f)).background(skin.accent))
            }
            Text("${s.coolantC}°C / ${String.format("%.1f", s.voltage)}V", color = skin.textPrimary, fontSize = if (compact) 8.sp else 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SunnyMinimalLayout(skin: ClusterSkin, s: VehicleSnapshot, compact: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("${s.speedKmh}", color = skin.textPrimary, fontSize = if (compact) 30.sp else 70.sp, fontWeight = FontWeight.Black)
        Text("KM/H · 轻盈巡航 · ${s.rpm} RPM", color = skin.textSecondary, fontSize = if (compact) 8.sp else 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SplitPlayfulLayout(skin: ClusterSkin, s: VehicleSnapshot, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxSize().padding(vertical = if (compact) 14.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${s.rpm}", color = skin.accent, fontSize = if (compact) 16.sp else 38.sp, fontWeight = FontWeight.Black)
            Text("RPM", color = skin.textSecondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.85f))
                .padding(horizontal = if (compact) 12.dp else 26.dp, vertical = if (compact) 4.dp else 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${s.speedKmh}", color = skin.textPrimary, fontSize = if (compact) 24.sp else 58.sp, fontWeight = FontWeight.Black)
                Text("KM/H · ${s.gear}", color = skin.secondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${String.format("%.1f", s.voltage)}V", color = skin.secondary, fontSize = if (compact) 16.sp else 38.sp, fontWeight = FontWeight.Black)
            Text("电瓶电压", color = skin.textSecondary, fontSize = if (compact) 8.sp else 12.sp, fontWeight = FontWeight.Bold)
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
    val sizeDp = if (compact) 74.dp else 166.dp
    Box(modifier = Modifier.size(sizeDp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = if (compact) 6.dp.toPx() else 12.dp.toPx()
            val inset = strokeW / 2f + 2f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val startAngle = 140f
            val sweepTotal = 260f

            // 底轨
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            // 进度弧
            drawArc(
                color = arcColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // 机械指针模式
            if (drawNeedle) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f - strokeW - 6f
                val angleDeg = startAngle + sweepTotal * progress
                val angleRad = angleDeg * (PI / 180.0)
                val tip = Offset(
                    x = center.x + (radius * cos(angleRad)).toFloat(),
                    y = center.y + (radius * sin(angleRad)).toFloat()
                )
                drawLine(color = arcColor, start = center, end = tip, strokeWidth = if (compact) 2.5.dp.toPx() else 4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = textColor, radius = if (compact) 3.dp.toPx() else 6.dp.toPx(), center = center)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (compact) 16.dp else 30.dp)) {
            if (!drawNeedle) {
                Text(valueText, color = textColor, fontSize = if (compact) 15.sp else 36.sp, fontWeight = FontWeight.Black)
            }
            Text(labelText, color = textColor.copy(alpha = 0.7f), fontSize = if (compact) 6.sp else 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
