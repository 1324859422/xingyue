package com.xingyuel.cockpit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.*

/**
 * V15.92 主/副驾座椅可视化建模与副驾四轴电动调节面板：
 * 优先照顾 1920x720 车机横屏（左主驾 / 右副驾双栏），手机竖屏自动上下堆叠。
 */
@Composable
fun DualSeatModelingSection(
    driverHeat: Int,
    driverVent: Int,
    passHeat: Int,
    passVent: Int,
    onSetDriverHeat: (Int) -> Unit,
    onSetDriverVent: (Int) -> Unit,
    onSetPassHeat: (Int) -> Unit,
    onSetPassVent: (Int) -> Unit,
    onRecallDriverMemory: (Int) -> Unit,
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    val motorStatus by SeatMotorController.statusText.collectAsState()
    val movingAxis by SeatMotorController.movingAxis.collectAsState()
    val reversedMap by SeatMotorController.reversedMap.collectAsState()

    LaunchedEffect(context) {
        SeatMotorController.ensureLoaded(context)
    }
    DisposableEffect(context) {
        onDispose { SeatMotorController.stopAll(context) }
    }

    val driverCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard)
                .border(1.dp, border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("主驾座椅（左）", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text("原车座椅记忆", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SeatSilhouetteCanvas(
                    heatLevel = driverHeat,
                    ventLevel = driverVent,
                    moving = false,
                    accent = accent,
                    modifier = Modifier.size(width = 76.dp, height = 88.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    SeatGearRow("加热", driverHeat, Color(0xFFEF4444), bgPanel, border, textSecondary, onSetDriverHeat)
                    SeatGearRow("通风", driverVent, Color(0xFF38BDF8), bgPanel, border, textSecondary, onSetDriverVent)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..2).forEach { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgPanel)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable { onRecallDriverMemory(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("记忆 ${idx + 1}", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    val passengerCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(bgCard)
                .border(1.dp, if (movingAxis != null) accent else border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("副驾座椅（右）· 四轴电动", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    motorStatus,
                    color = if (movingAxis != null) Color(0xFF4ADE80) else textSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SeatSilhouetteCanvas(
                    heatLevel = passHeat,
                    ventLevel = passVent,
                    moving = movingAxis != null,
                    accent = accent,
                    modifier = Modifier.size(width = 76.dp, height = 88.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    SeatGearRow("加热", passHeat, Color(0xFFEF4444), bgPanel, border, textSecondary, onSetPassHeat)
                    SeatGearRow("通风", passVent, Color(0xFF38BDF8), bgPanel, border, textSecondary, onSetPassVent)
                }
            }
            // 四轴按住移动 / 松手写 0 停止
            SeatAxis.values().toList().chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { axis ->
                        val rev = reversedMap[axis.key] == true
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgPanel)
                                .border(1.dp, if (movingAxis == axis) accent else border, RoundedCornerShape(10.dp))
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(axis.label, color = textSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    if (rev) "已反转" else "反转",
                                    color = if (rev) Color(0xFFFDE68A) else accent,
                                    fontSize = 9.sp,
                                    modifier = Modifier.clickable { SeatMotorController.toggleReversed(context, axis) }
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SeatHoldButton(
                                    label = axis.dirALabel,
                                    accent = accent,
                                    bg = Color.Black.copy(alpha = 0.25f),
                                    onPress = { SeatMotorController.startMove(context, axis, true) },
                                    onRelease = { SeatMotorController.stopAxis(context, axis) },
                                    modifier = Modifier.weight(1f)
                                )
                                SeatHoldButton(
                                    label = axis.dirBLabel,
                                    accent = accent,
                                    bg = Color.Black.copy(alpha = 0.25f),
                                    onPress = { SeatMotorController.startMove(context, axis, false) },
                                    onRelease = { SeatMotorController.stopAxis(context, axis) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFDC2626))
                    .clickable { SeatMotorController.stopAll(context) },
                contentAlignment = Alignment.Center
            ) {
                Text("立即停止全部调节", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }

    if (isPortrait) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            driverCard(Modifier.fillMaxWidth())
            passengerCard(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            driverCard(Modifier.weight(0.9f))
            passengerCard(Modifier.weight(1.35f))
        }
    }
}

@Composable
private fun SeatHoldButton(
    label: String,
    accent: Color,
    bg: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (pressed) accent else bg)
            .border(1.dp, if (pressed) accent else accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPress()
                        try {
                            awaitRelease()
                        } finally {
                            pressed = false
                            onRelease()
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (pressed) Color(0xFF031526) else Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SeatGearRow(
    label: String,
    level: Int,
    activeColor: Color,
    bgPanel: Color,
    border: Color,
    textSecondary: Color,
    onSelect: (Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
        (0..3).forEach { lv ->
            val sel = level == lv
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) activeColor.copy(alpha = 0.28f) else bgPanel)
                    .border(1.dp, if (sel) activeColor else border, RoundedCornerShape(8.dp))
                    .clickable { onSelect(lv) },
                contentAlignment = Alignment.Center
            ) {
                Text(if (lv == 0) "关" else "$lv", color = if (sel) activeColor else textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SeatSilhouetteCanvas(
    heatLevel: Int,
    ventLevel: Int,
    moving: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val glow = when {
            heatLevel > 0 -> Color(0xFFEF4444).copy(alpha = 0.25f + heatLevel * 0.14f)
            ventLevel > 0 -> Color(0xFF38BDF8).copy(alpha = 0.25f + ventLevel * 0.14f)
            moving -> Color(0xFF22C55E).copy(alpha = 0.35f)
            else -> accent.copy(alpha = 0.12f)
        }
        val stroke = when {
            heatLevel > 0 -> Color(0xFFEF4444)
            ventLevel > 0 -> Color(0xFF38BDF8)
            moving -> Color(0xFF4ADE80)
            else -> accent.copy(alpha = 0.65f)
        }
        // 头枕
        drawRoundRect(glow, Offset(w * 0.20f, h * 0.06f), Size(w * 0.20f, h * 0.16f), CornerRadius(8f, 8f))
        drawRoundRect(stroke, Offset(w * 0.20f, h * 0.06f), Size(w * 0.20f, h * 0.16f), CornerRadius(8f, 8f), style = Stroke(2.4f))
        // 靠背
        drawRoundRect(glow, Offset(w * 0.16f, h * 0.25f), Size(w * 0.20f, h * 0.45f), CornerRadius(10f, 10f))
        drawRoundRect(stroke, Offset(w * 0.16f, h * 0.25f), Size(w * 0.20f, h * 0.45f), CornerRadius(10f, 10f), style = Stroke(2.6f))
        // 坐垫
        drawRoundRect(glow, Offset(w * 0.22f, h * 0.64f), Size(w * 0.60f, h * 0.17f), CornerRadius(10f, 10f))
        drawRoundRect(stroke, Offset(w * 0.22f, h * 0.64f), Size(w * 0.60f, h * 0.17f), CornerRadius(10f, 10f), style = Stroke(2.6f))
        // 底座滑轨
        drawLine(stroke.copy(alpha = 0.65f), Offset(w * 0.18f, h * 0.89f), Offset(w * 0.82f, h * 0.89f), strokeWidth = 4f, cap = StrokeCap.Round)
    }
}

/**
 * V15.92 智能辅助三合一卡片（红绿灯语音播报 + 方向盘转角自学习 360 + 多功能旋钮接管）。
 */
@Composable
fun SmartDrivingAssistSection(
    bgPanel: Color,
    bgCard: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    val context = LocalContext.current
    val isPortrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    val tlCfg by TrafficLightVoiceNotifier.config.collectAsState()
    val stCfg by SteeringAngle360Controller.config.collectAsState()
    val stLearning by SteeringAngle360Controller.learning.collectAsState()
    val stAngle by SteeringAngle360Controller.currentAbsAngle.collectAsState()
    val knobOn by KnobModeController.enabled.collectAsState()

    LaunchedEffect(context) {
        TrafficLightVoiceNotifier.ensureLoaded(context)
        SteeringAngle360Controller.ensureLoaded(context)
        KnobModeController.ensureLoaded(context)
    }

    val tlCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, if (tlCfg.enabled) Color(0xFF22C55E).copy(alpha = 0.5f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("红绿灯语音播报", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                SmallTogglePill(if (tlCfg.enabled) "已开启" else "已关闭", tlCfg.enabled, accent) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(enabled = !it.enabled) }
                }
            }
            Text("优先读 GeelyNaviBridge 红/绿/黄灯态，兜底高德标准广播，6 秒防重复冷却。", color = textSecondary, fontSize = 9.5.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallTogglePill("红灯", tlCfg.speakRed, Color(0xFFEF4444)) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(speakRed = !it.speakRed) }
                }
                SmallTogglePill("绿灯", tlCfg.speakGreen, Color(0xFF22C55E)) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(speakGreen = !it.speakGreen) }
                }
                SmallTogglePill("黄灯", tlCfg.speakYellow, Color(0xFFF59E0B)) {
                    TrafficLightVoiceNotifier.update(context) { it.copy(speakYellow = !it.speakYellow) }
                }
            }
        }
    }

    val steer360Card: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, if (stCfg.enabled) accent.copy(alpha = 0.6f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("方向盘转角自动弹 360", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                SmallTogglePill(if (stCfg.enabled) "已开启" else "已关闭", stCfg.enabled, accent) {
                    SteeringAngle360Controller.update(context) { it.copy(enabled = !it.enabled) }
                }
            }
            Text("当前转角 ${stAngle}° · 触发 ≥ ${stCfg.triggerAngleDeg}° · 回正 ≤ ${(stCfg.triggerAngleDeg - stCfg.hysteresisDeg).coerceAtLeast(5)}°（含防抖余量）· ≤ ${stCfg.maxSpeedKmh}km/h", color = textSecondary, fontSize = 9.5.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (stLearning) Color(0xFF16A34A) else accent.copy(alpha = 0.2f))
                        .border(1.dp, if (stLearning) Color(0xFF16A34A) else accent, RoundedCornerShape(9.dp))
                        .clickable {
                            if (stLearning) {
                                val saved = SteeringAngle360Controller.saveLearnedAngle(context)
                                CockpitBannerBus.show("已保存触发角度：${saved}°")
                            } else {
                                SteeringAngle360Controller.startLearning()
                                CockpitBannerBus.show("请转动方向盘到目标角度后再点保存")
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (stLearning) "保存当前角度 (${stAngle}°)" else "开始抓取角度",
                        color = if (stLearning) Color.White else accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (stLearning) {
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(bgPanel)
                            .border(1.dp, border, RoundedCornerShape(9.dp))
                            .clickable { SteeringAngle360Controller.cancelLearning() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = textSecondary, fontSize = 10.5.sp)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStepper("防抖余量", "${stCfg.hysteresisDeg}°", bgPanel, border, textPrimary, textSecondary,
                    onMinus = { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg - 5) } },
                    onPlus = { SteeringAngle360Controller.update(context) { it.copy(hysteresisDeg = it.hysteresisDeg + 5) } },
                    modifier = Modifier.weight(1f)
                )
                MiniStepper("最高车速", "${stCfg.maxSpeedKmh}", bgPanel, border, textPrimary, textSecondary,
                    onMinus = { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh - 5) } },
                    onPlus = { SteeringAngle360Controller.update(context) { it.copy(maxSpeedKmh = it.maxSpeedKmh + 5) } },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    val knobCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(bgCard)
                .border(1.dp, if (knobOn) accent.copy(alpha = 0.6f) else border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("多功能旋钮接管（300001 / 300002）", color = textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                SmallTogglePill(if (knobOn) "已接管" else "原车默认", knobOn, accent) {
                    KnobModeController.setEnabled(context, !knobOn)
                }
            }
            Text("左右旋转弹出中控半透明卡片：在「音量 / 温度 / 风量 / 驾驶模式」间切换，停留 1 秒自动锁定调节，3.5 秒后淡出。", color = textSecondary, fontSize = 9.5.sp)
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isPortrait) {
            tlCard(Modifier.fillMaxWidth())
            steer360Card(Modifier.fillMaxWidth())
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                tlCard(Modifier.weight(1f))
                steer360Card(Modifier.weight(1.2f))
            }
        }
        knobCard(Modifier.fillMaxWidth())
    }
}

@Composable
fun KnobModeFloatingOverlay(
    state: KnobOverlayState,
    accent: Color,
    onDismiss: () -> Unit
) {
    if (!state.visible) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.18f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 260.dp, max = 380.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xE60B1D33))
                .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KnobMode.values().forEach { mode ->
                    val active = state.selectedMode == mode
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                            .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(mode.shortIcon, color = if (active) accent else Color.White.copy(alpha = 0.65f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        Text(mode.label, color = if (active) Color.White else Color.White.copy(alpha = 0.65f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                if (state.lockedInMode) "${state.selectedMode.label} · ${state.valueText}" else "选择：${state.selectedMode.label}（${state.valueText}）",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SmallTogglePill(label: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) color.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.22f))
            .border(1.dp, if (on) color else Color.White.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = if (on) color else Color.White.copy(alpha = 0.65f), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun MiniStepper(
    label: String,
    valueText: String,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(9.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("-", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clickable { onMinus() }.padding(horizontal = 6.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = textSecondary, fontSize = 8.5.sp)
            Text(valueText, color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
        Text("+", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clickable { onPlus() }.padding(horizontal = 6.dp))
    }
}
