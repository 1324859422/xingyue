package com.xingyuel.cockpit.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

enum class CarZonePopup {
    NONE,
    SEAT,
    TRUNK,
    AUTOMATION
}

private enum class Car3DCameraPreset(val label: String, val yaw: Float, val pitch: Float, val dist: Float, val lookX: Float, val lookY: Float) {
    EXTERIOR("车外全景", 0.62f, 0.28f, 6.2f, 0f, 0.78f),
    INTERIOR("进入车内", -1.54f, 0.20f, 2.25f, 0.35f, 1.05f),
    TOP("俯视全景", 0.02f, 1.24f, 6.5f, 0f, 0.72f),
    REAR("车尾", -2.55f, 0.28f, 5.8f, -0.25f, 0.84f)
}

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class Face3D(
    val pts: List<Vec3>,
    val baseColor: Color,
    val alpha: Float = 1f,
    val emissive: Color? = null,
    val emissiveStrength: Float = 0f,
    val zone: String? = null,
    val doubleSided: Boolean = false
)

private data class ProjectedFace(
    val screenPts: List<Offset>,
    val depth: Float,
    val fillColor: Color,
    val strokeColor: Color?,
    val zone: String?
)

/**
 * V15.4.0 100% 原生 GPU 加速真 3D 2021款吉利星越L（极光白外观 + 棕白双拼内饰）互动展台：
 * - 零 WebView、零黑屏、0ms 秒开，兼容 Android 9 (8155) 与 Android 17 (小米 17 Pro Max)
 * - 默认模式：左右滑动 360° 丝滑旋转车身，上下滑动直接顺畅翻页查看下方数据，绝不卡住滚动！
 * - 开启「上下仰俯」后可单指上下左右自由 360° 全向旋转；支持 4 视角平滑飞行（车外/车内/俯视/车尾）+ 暗夜/明亮展厅
 * - 精准 3D 投影点击：前风挡除雾（仅亮前风挡绝不误亮机盖）、后风挡除雾、主副驾座椅、电动后备箱
 * - 离开「实时监控」自动停止动画协程，后台占用归零
 */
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
    var freeOrbit2D by remember { mutableStateOf(false) }

    var targetYaw by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR.yaw) }
    var targetPitch by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR.pitch) }
    var targetDist by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR.dist) }
    var targetLookX by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR.lookX) }
    var targetLookY by remember { mutableStateOf(Car3DCameraPreset.EXTERIOR.lookY) }

    val animYaw by animateFloatAsState(targetYaw, spring(dampingRatio = 0.85f, stiffness = 180f), label = "c3d_yaw")
    val animPitch by animateFloatAsState(targetPitch, spring(dampingRatio = 0.85f, stiffness = 180f), label = "c3d_pitch")
    val animDist by animateFloatAsState(targetDist, spring(dampingRatio = 0.85f, stiffness = 160f), label = "c3d_dist")
    val animLookX by animateFloatAsState(targetLookX, spring(dampingRatio = 0.85f, stiffness = 160f), label = "c3d_lx")
    val animLookY by animateFloatAsState(targetLookY, spring(dampingRatio = 0.85f, stiffness = 160f), label = "c3d_ly")
    val trunkOpenFrac by animateFloatAsState(if (snapshot.trunkOpen) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 140f), label = "c3d_trunk")

    val speed = snapshot.speedKmh ?: 0
    val rpm = snapshot.rpm ?: (vhal.vhalRpm ?: 0)
    val steer = snapshot.steeringAngleRaw ?: 0f
    val brake = snapshot.brakePercent ?: if (vhal.brakePedalOn == true) 75f else 0f
    val turnLeft = vhal.turnLeftOn == true
    val turnRight = vhal.turnRightOn == true

    // 轻量 30fps 驱动时钟（离开实时监控页自动销毁停止，后台 0 占用）
    var animTimeSec by remember { mutableStateOf(0f) }
    var wheelRot by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(33L)
            animTimeSec += 0.033f
            if (speed > 0) {
                wheelRot += (speed / 3.6f) * 0.033f * 2.4f
            }
        }
    }

    // 缓存当前帧投影后的可点击区域，确保点击精准命中
    val hitRegions = remember { mutableStateListOf<Pair<String, List<Offset>>>() }

    val latestFrontDefrost by rememberUpdatedState(onToggleFrontDefrost)
    val latestRearDefrost by rememberUpdatedState(onToggleRearDefrost)
    val latestSeatPanel by rememberUpdatedState(onOpenSeatPanel)
    val latestTrunkPanel by rememberUpdatedState(onOpenTrunkPanel)

    val stageHeight = if (isCompact) 212.dp else 232.dp
    val bgTop = if (nightStudio) Color(0xFF0A1324) else Color(0xFF1D3354)
    val bgBot = if (nightStudio) Color(0xFF050A14) else Color(0xFF101F36)

    val moodColor = when {
        snapshot.driverSeatHeat > 0 || snapshot.passengerSeatHeat > 0 || frontDefrostOn -> Color(0xFFFB923C)
        snapshot.driverSeatVent > 0 -> Color(0xFF0EA5E9)
        else -> Color(0xFF38BDF8)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
            .border(1.dp, border, RoundedCornerShape(18.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeight)
        ) {
            // 原生 GPU 加速 3D 渲染画布
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            // 从前到后（列表末尾是最前面绘制的）命中检测
                            val hit = hitRegions.asReversed().firstOrNull { (_, poly) ->
                                pointInPolygon(tap, poly)
                            }?.first
                            when (hit) {
                                "front_windshield" -> latestFrontDefrost()
                                "rear_windshield" -> latestRearDefrost()
                                "seat_driver", "seat_pass" -> latestSeatPanel()
                                "trunk" -> latestTrunkPanel()
                            }
                        }
                    }
                    .then(
                        if (freeOrbit2D) {
                            Modifier.pointerInput(true) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    targetYaw -= drag.x * 0.0095f
                                    targetPitch = (targetPitch + drag.y * 0.0075f).coerceIn(-0.06f, 1.38f)
                                }
                            }
                        } else {
                            // 默认仅消费横向拖拽用于 360° 旋转，纵向手势完全放行给外层页面滚动！
                            Modifier.pointerInput(false) {
                                detectHorizontalDragGestures { change, dragX ->
                                    change.consume()
                                    targetYaw -= dragX * 0.0095f
                                }
                            }
                        }
                    )
            ) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.55f
                val fov = minOf(w, h) * 1.18f

                // 相机位置
                val cosP = cos(animPitch)
                val sinP = sin(animPitch)
                val cosY = cos(animYaw)
                val sinY = sin(animYaw)
                val camX = animLookX + animDist * cosP * cosY
                val camY = (animLookY + animDist * sinP).coerceAtLeast(0.28f)
                val camZ = animLookZ(0f) + animDist * cosP * sinY

                // 相机基向量 (Right, Up, Forward)
                val fwd = normalize3(Vec3(animLookX - camX, animLookY - camY, -camZ))
                val worldUp = Vec3(0f, 1f, 0f)
                val right = normalize3(cross3(fwd, worldUp))
                val camUp = cross3(right, fwd)

                fun project(p: Vec3): Pair<Offset, Float>? {
                    val rx = p.x - camX
                    val ry = p.y - camY
                    val rz = p.z - camZ
                    val zCam = rx * fwd.x + ry * fwd.y + rz * fwd.z
                    if (zCam < 0.25f) return null
                    val xCam = rx * right.x + ry * right.y + rz * right.z
                    val yCam = rx * camUp.x + ry * camUp.y + rz * camUp.z
                    val sx = cx + (xCam / zCam) * fov
                    val sy = cy - (yCam / zCam) * fov
                    return Offset(sx, sy) to zCam
                }

                // 1) 展厅地面光环与柔和车底阴影
                drawShowroomFloor(
                    project = ::project,
                    moodColor = moodColor,
                    speed = speed,
                    animTime = animTimeSec,
                    nightStudio = nightStudio
                )

                // 2) 构建 2021 款吉利星越L 3D 网格（极光白外观 + 棕白双拼内饰 + 动画部件）
                val faces = buildXingyueL3DMesh(
                    frontDefrostOn = frontDefrostOn,
                    rearDefrostOn = snapshot.rearDefrostOn,
                    driverSeatHeat = snapshot.driverSeatHeat,
                    driverSeatVent = snapshot.driverSeatVent,
                    passSeatHeat = snapshot.passengerSeatHeat,
                    trunkOpenFrac = trunkOpenFrac,
                    brakeOn = brake > 5f,
                    turnLeft = turnLeft,
                    turnRight = turnRight,
                    steerDeg = steer,
                    wheelRot = wheelRot,
                    animTime = animTimeSec,
                    nightStudio = nightStudio
                )

                // 3) 3D 投影 + 光照着色 + 深度排序
                val lightDir = normalize3(Vec3(0.55f, 0.85f, 0.45f))
                val rimDir = normalize3(Vec3(-0.6f, 0.4f, -0.7f))
                val projected = ArrayList<ProjectedFace>(faces.size)

                for (f in faces) {
                    if (f.pts.size < 3) continue
                    val p0 = f.pts[0]; val p1 = f.pts[1]; val p2 = f.pts[2]
                    val e1 = Vec3(p1.x - p0.x, p1.y - p0.y, p1.z - p0.z)
                    val e2 = Vec3(p2.x - p0.x, p2.y - p0.y, p2.z - p0.z)
                    var normal = normalize3(cross3(e1, e2))

                    // 背面剔除（单面多边形）
                    val toCam = Vec3(camX - p0.x, camY - p0.y, camZ - p0.z)
                    val facing = dot3(normal, toCam)
                    if (!f.doubleSided && facing <= -0.02f) continue
                    if (facing < 0f) normal = Vec3(-normal.x, -normal.y, -normal.z)

                    val screenPts = ArrayList<Offset>(f.pts.size)
                    var depthSum = 0f
                    var valid = true
                    for (pt in f.pts) {
                        val pr = project(pt)
                        if (pr == null) { valid = false; break }
                        screenPts.add(pr.first)
                        depthSum += pr.second
                    }
                    if (!valid) continue

                    val diff = max(0f, dot3(normal, lightDir))
                    val rim = max(0f, dot3(normal, rimDir)) * 0.25f
                    val amb = if (nightStudio) 0.46f else 0.62f
                    val shade = (amb + diff * 0.56f + rim).coerceIn(0.32f, 1.15f)

                    var r = (f.baseColor.red * shade).coerceIn(0f, 1f)
                    var g = (f.baseColor.green * shade).coerceIn(0f, 1f)
                    var b = (f.baseColor.blue * shade).coerceIn(0f, 1f)
                    if (f.emissive != null && f.emissiveStrength > 0f) {
                        val es = f.emissiveStrength.coerceIn(0f, 1f)
                        r = (r * (1f - es * 0.55f) + f.emissive.red * es).coerceIn(0f, 1f)
                        g = (g * (1f - es * 0.55f) + f.emissive.green * es).coerceIn(0f, 1f)
                        b = (b * (1f - es * 0.55f) + f.emissive.blue * es).coerceIn(0f, 1f)
                    }

                    val fill = Color(r, g, b, f.alpha)
                    val edgeCol = if (f.alpha < 0.7f) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.14f)
                    projected.add(ProjectedFace(screenPts, depthSum / f.pts.size, fill, edgeCol, f.zone))
                }

                // 远到近绘制（Painter's Algorithm）
                projected.sortByDescending { it.depth }

                hitRegions.clear()
                for (pf in projected) {
                    val path = Path().apply {
                        moveTo(pf.screenPts[0].x, pf.screenPts[0].y)
                        for (i in 1 until pf.screenPts.size) {
                            lineTo(pf.screenPts[i].x, pf.screenPts[i].y)
                        }
                        close()
                    }
                    drawPath(path = path, color = pf.fillColor)
                    pf.strokeColor?.let {
                        drawPath(path = path, color = it, style = Stroke(width = 1.dp.toPx()))
                    }
                    if (pf.zone != null) {
                        hitRegions.add(pf.zone to pf.screenPts)
                    }
                }

                // 4) 前风挡除雾暖金热浪条纹（仅亮前风挡，绝不误亮机盖！）
                if (frontDefrostOn) {
                    val pulse = 0.55f + 0.35f * sin(animTimeSec * 4.5f)
                    for (zOff in listOf(-0.42f, -0.21f, 0f, 0.21f, 0.42f)) {
                        val pBot = project(Vec3(1.12f, 1.12f + 0.03f * sin(animTimeSec * 4f + zOff), zOff))
                        val pTop = project(Vec3(0.68f, 1.50f + 0.03f * sin(animTimeSec * 4f + zOff), zOff))
                        if (pBot != null && pTop != null) {
                            drawLine(
                                color = Color(0xFFFBBF24).copy(alpha = pulse),
                                start = pBot.first,
                                end = pTop.first,
                                strokeWidth = 2.6.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                // 5) 行驶风切气流线（仅在车速 > 0 时出现）
                if (speed > 1) {
                    val windAlpha = (speed / 130f).coerceIn(0.15f, 0.65f)
                    for (wi in 0 until 6) {
                        val phase = ((animTimeSec * (1.2f + speed / 45f) + wi * 0.37f) % 1f)
                        val xHead = 2.6f - phase * 5.4f
                        val yH = 0.62f + (wi % 3) * 0.34f
                        val zS = if (wi % 2 == 0) 1.18f else -1.18f
                        val pa = project(Vec3(xHead, yH, zS))
                        val pb = project(Vec3(xHead + 0.65f, yH, zS))
                        if (pa != null && pb != null) {
                            drawLine(
                                color = Color(0xFF7DD3FC).copy(alpha = windAlpha * (1f - abs(phase - 0.5f) * 1.6f).coerceIn(0f, 1f)),
                                start = pa.first,
                                end = pb.first,
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }

            // 顶部悬浮 HUD：车辆信息 + 四视角平滑飞行 + 仰俯模式/展厅光影
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xBB060B16), Color.Transparent)))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (speed > 0) Color(0xFF38BDF8) else Color(0xFF22C55E))
                    )
                    Column {
                        Text(
                            text = "2021 星越L · 极光白 / 棕白双拼 3D",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${snapshot.gear}挡 · $speed km/h · $rpm RPM",
                            color = Color(0xFF94A3B8),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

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
                                .border(1.dp, if (sel) accent else Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                .bubbleClickable {
                                    cameraPreset = preset
                                    targetYaw = preset.yaw
                                    targetPitch = preset.pitch
                                    targetDist = preset.dist
                                    targetLookX = preset.lookX
                                    targetLookY = preset.lookY
                                }
                                .padding(horizontal = 8.dp, vertical = 3.5.dp)
                        ) {
                            Text(
                                text = preset.label,
                                color = if (sel) Color.White else Color(0xFFCBD5E1),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (freeOrbit2D) Color(0xFF0EA5E9) else Color(0x99111B2E))
                            .border(1.dp, if (freeOrbit2D) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .bubbleClickable { freeOrbit2D = !freeOrbit2D }
                            .padding(horizontal = 8.dp, vertical = 3.5.dp)
                    ) {
                        Text(
                            text = if (freeOrbit2D) "全向锁屏" else "上下仰俯",
                            color = if (freeOrbit2D) Color.White else Color(0xFF93C5FD),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99111B2E))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .bubbleClickable { nightStudio = !nightStudio }
                            .padding(horizontal = 7.dp, vertical = 3.5.dp)
                    ) {
                        Text(
                            text = if (nightStudio) "暗夜棚" else "明亮棚",
                            color = Color(0xFFFDE68A),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 底部快捷状态与手势引导栏
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC050A14))))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (freeOrbit2D) "全向 360° 自由旋转中 · 点「全向锁屏」恢复上下翻页" else "左右滑 360° 旋转 · 上下滑看下方数据 · 点前挡/座椅/车尾直控",
                    color = Color(0xFF94A3B8),
                    fontSize = 9.5.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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

private fun animLookZ(v: Float) = v
private fun dot3(a: Vec3, b: Vec3) = a.x * b.x + a.y * b.y + a.z * b.z
private fun cross3(a: Vec3, b: Vec3) = Vec3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
private fun normalize3(v: Vec3): Vec3 {
    val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-5f)
    return Vec3(v.x / len, v.y / len, v.z / len)
}

private fun pointInPolygon(p: Offset, poly: List<Offset>): Boolean {
    if (poly.size < 3) return false
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val pi = poly[i]
        val pj = poly[j]
        val intersect = ((pi.y > p.y) != (pj.y > p.y)) &&
            (p.x < (pj.x - pi.x) * (p.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-5f } ?: 1e-5f) + pi.x)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}

private fun DrawScope.drawShowroomFloor(
    project: (Vec3) -> Pair<Offset, Float>?,
    moodColor: Color,
    speed: Int,
    animTime: Float,
    nightStudio: Boolean
) {
    // 发光展台圆环（外圈 + 内圈）
    for ((radius, alpha, strokeDp) in listOf(Triple(2.85f, 0.42f, 2.2f), Triple(2.38f, 0.18f, 1.2f))) {
        val ringPath = Path()
        var started = false
        val segs = 44
        for (i in 0..segs) {
            val ang = (i.toFloat() / segs) * (2f * PI.toFloat())
            val pr = project(Vec3(cos(ang) * radius, 0.01f, sin(ang) * radius)) ?: continue
            if (!started) {
                ringPath.moveTo(pr.first.x, pr.first.y)
                started = true
            } else {
                ringPath.lineTo(pr.first.x, pr.first.y)
            }
        }
        if (started) {
            drawPath(ringPath, color = moodColor.copy(alpha = alpha), style = Stroke(width = strokeDp.dp.toPx()))
        }
    }

    // 车底阴影多边形
    val shadowPts = listOf(
        Vec3(2.25f, 0.02f, -1.05f), Vec3(2.25f, 0.02f, 1.05f),
        Vec3(-2.25f, 0.02f, 1.05f), Vec3(-2.25f, 0.02f, -1.05f)
    ).mapNotNull { project(it)?.first }
    if (shadowPts.size == 4) {
        val sp = Path().apply {
            moveTo(shadowPts[0].x, shadowPts[0].y)
            shadowPts.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        drawPath(sp, color = Color.Black.copy(alpha = if (nightStudio) 0.56f else 0.36f))
    }

    // 路面动感虚线（随车速向后流动）
    val roadOffset = if (speed > 0) (animTime * (speed / 12f)) % 1.4f else 0f
    for (i in -3..3) {
        val x0 = i * 1.4f - roadOffset
        for (zLane in listOf(-1.55f, 1.55f)) {
            val a = project(Vec3(x0, 0.015f, zLane))
            val b = project(Vec3(x0 + 0.65f, 0.015f, zLane))
            if (a != null && b != null) {
                drawLine(
                    color = moodColor.copy(alpha = if (speed > 0) 0.32f else 0.14f),
                    start = a.first,
                    end = b.first,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun addBoxFaces(
    out: MutableList<Face3D>,
    cx: Float, cy: Float, cz: Float,
    sx: Float, sy: Float, sz: Float,
    color: Color,
    alpha: Float = 1f,
    emissive: Color? = null,
    emissiveStrength: Float = 0f,
    zone: String? = null
) {
    val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
    val v000 = Vec3(cx - hx, cy - hy, cz - hz)
    val v100 = Vec3(cx + hx, cy - hy, cz - hz)
    val v110 = Vec3(cx + hx, cy + hy, cz - hz)
    val v010 = Vec3(cx - hx, cy + hy, cz - hz)
    val v001 = Vec3(cx - hx, cy - hy, cz + hz)
    val v101 = Vec3(cx + hx, cy - hy, cz + hz)
    val v111 = Vec3(cx + hx, cy + hy, cz + hz)
    val v011 = Vec3(cx - hx, cy + hy, cz + hz)
    // 6 faces (outward normals)
    out.add(Face3D(listOf(v100, v101, v111, v110), color, alpha, emissive, emissiveStrength, zone)) // +X front
    out.add(Face3D(listOf(v001, v000, v010, v011), color, alpha, emissive, emissiveStrength, zone)) // -X rear
    out.add(Face3D(listOf(v010, v110, v111, v011), color, alpha, emissive, emissiveStrength, zone)) // +Y top
    out.add(Face3D(listOf(v001, v101, v100, v000), color, alpha, emissive, emissiveStrength, zone)) // -Y bottom
    out.add(Face3D(listOf(v001, v011, v111, v101), color, alpha, emissive, emissiveStrength, zone)) // +Z right
    out.add(Face3D(listOf(v100, v110, v010, v000), color, alpha, emissive, emissiveStrength, zone)) // -Z left
}

private fun buildXingyueL3DMesh(
    frontDefrostOn: Boolean,
    rearDefrostOn: Boolean,
    driverSeatHeat: Int,
    driverSeatVent: Int,
    passSeatHeat: Int,
    trunkOpenFrac: Float,
    brakeOn: Boolean,
    turnLeft: Boolean,
    turnRight: Boolean,
    steerDeg: Float,
    wheelRot: Float,
    animTime: Float,
    nightStudio: Boolean
): List<Face3D> {
    val faces = ArrayList<Face3D>(140)
    val pearlWhite = Color(0xFFF3F6FA)
    val pearlSide = Color(0xFFE8EEF5)
    val darkTrim = Color(0xFF1A2230)
    val chrome = Color(0xFFCBD5E1)
    val glassCol = Color(0xFF1E3A5F)
    val cognac = Color(0xFF965630)
    val ivory = Color(0xFFF2EFE8)
    val tailRed = Color(0xFFEF4444)
    val amber = Color(0xFFF59E0B)

    // 1) 棕白双拼内饰（主副驾座椅 + 后排 + 中控台 + 米级三联屏 + 方向盘）
    // 中控台与米级三联屏
    addBoxFaces(faces, 0.80f, 0.98f, 0f, 0.36f, 0.24f, 1.34f, cognac)
    addBoxFaces(faces, 0.62f, 1.09f, 0f, 0.04f, 0.14f, 1.18f, Color(0xFF0F172A), emissive = Color(0xFF38BDF8), emissiveStrength = 0.65f)
    addBoxFaces(faces, 0.16f, 0.78f, 0f, 1.10f, 0.26f, 0.26f, ivory)

    // 主驾座椅（-Z）
    val drvEm = when {
        driverSeatHeat > 0 -> heatLevelColor(driverSeatHeat)
        driverSeatVent > 0 -> ventLevelColor(driverSeatVent)
        else -> null
    }
    val drvStr = when {
        driverSeatHeat > 0 -> 0.35f + driverSeatHeat * 0.18f
        driverSeatVent > 0 -> 0.32f + driverSeatVent * 0.18f
        else -> 0f
    }
    addBoxFaces(faces, 0.08f, 0.76f, -0.38f, 0.48f, 0.14f, 0.42f, cognac, emissive = drvEm, emissiveStrength = drvStr, zone = "seat_driver")
    addBoxFaces(faces, -0.14f, 1.04f, -0.38f, 0.14f, 0.52f, 0.40f, ivory, emissive = drvEm, emissiveStrength = drvStr, zone = "seat_driver")
    addBoxFaces(faces, -0.16f, 1.36f, -0.38f, 0.10f, 0.16f, 0.22f, cognac, zone = "seat_driver")

    // 副驾座椅（+Z）
    val passEm = if (passSeatHeat > 0) heatLevelColor(passSeatHeat) else null
    val passStr = if (passSeatHeat > 0) 0.35f + passSeatHeat * 0.18f else 0f
    addBoxFaces(faces, 0.08f, 0.76f, 0.38f, 0.48f, 0.14f, 0.42f, cognac, emissive = passEm, emissiveStrength = passStr, zone = "seat_pass")
    addBoxFaces(faces, -0.14f, 1.04f, 0.38f, 0.14f, 0.52f, 0.40f, ivory, emissive = passEm, emissiveStrength = passStr, zone = "seat_pass")
    addBoxFaces(faces, -0.16f, 1.36f, 0.38f, 0.10f, 0.16f, 0.22f, cognac, zone = "seat_pass")

    // 后排棕白双拼座椅
    addBoxFaces(faces, -0.86f, 0.78f, 0f, 0.46f, 0.14f, 1.24f, cognac)
    addBoxFaces(faces, -1.10f, 1.06f, 0f, 0.14f, 0.48f, 1.24f, ivory)

    // 2) 极光白车身主体（雕塑感分层 SUV 轮廓）
    addBoxFaces(faces, 0.0f, 0.36f, 0f, 4.30f, 0.16f, 1.80f, darkTrim) // 下包围
    addBoxFaces(faces, 0.04f, 0.72f, 0f, 4.36f, 0.58f, 1.76f, pearlWhite) // 下半车身
    // 引擎盖隆起（流线前倾）
    faces.add(Face3D(
        listOf(Vec3(1.18f, 1.06f, -0.78f), Vec3(2.22f, 0.96f, -0.72f), Vec3(2.22f, 0.96f, 0.72f), Vec3(1.18f, 1.06f, 0.78f)),
        pearlWhite
    ))
    // 吉利直瀑镀铬格栅 + LED 日行灯
    addBoxFaces(faces, 2.24f, 0.75f, 0f, 0.06f, 0.30f, 1.02f, chrome)
    addBoxFaces(faces, 2.26f, 0.75f, 0f, 0.04f, 0.24f, 0.92f, darkTrim)
    for (hz in listOf(-0.68f, 0.68f)) {
        addBoxFaces(faces, 2.22f, 0.86f, hz, 0.10f, 0.10f, 0.32f, Color.White, emissive = Color(0xFFE0F2FE), emissiveStrength = 0.85f)
        val blinkOn = ((animTime * 2.5f).toInt() % 2 == 0)
        val tOn = if (hz < 0) (turnLeft && blinkOn) else (turnRight && blinkOn)
        if (tOn) {
            addBoxFaces(faces, 2.24f, 0.78f, hz, 0.08f, 0.05f, 0.22f, amber, emissive = amber, emissiveStrength = 1f)
        }
    }

    // 车顶（极光白 + 半透全景天窗）
    addBoxFaces(faces, -0.34f, 1.59f, 0f, 2.02f, 0.07f, 1.38f, pearlSide)
    faces.add(Face3D(
        listOf(Vec3(0.45f, 1.63f, -0.52f), Vec3(0.45f, 1.63f, 0.52f), Vec3(-1.10f, 1.63f, 0.52f), Vec3(-1.10f, 1.63f, -0.52f)),
        glassCol, alpha = 0.55f, doubleSided = true
    ))

    // 3) 前挡风玻璃（精准斜切面，带前除雾暖金发光，绝不碰机盖！）
    val fDefEm = if (frontDefrostOn) Color(0xFFF59E0B) else null
    val fDefStr = if (frontDefrostOn) 0.55f + 0.25f * sin(animTime * 4f) else 0f
    faces.add(Face3D(
        pts = listOf(
            Vec3(1.18f, 1.04f, -0.72f),
            Vec3(1.18f, 1.04f, 0.72f),
            Vec3(0.62f, 1.56f, 0.64f),
            Vec3(0.62f, 1.56f, -0.64f)
        ),
        baseColor = glassCol,
        alpha = if (frontDefrostOn) 0.66f else 0.44f,
        emissive = fDefEm,
        emissiveStrength = fDefStr,
        zone = "front_windshield",
        doubleSided = true
    ))

    // 两侧车窗（半透明，可透视棕白双拼内饰）+ A/B/C/D 柱
    for (sz in listOf(-0.74f, 0.74f)) {
        val topZ = if (sz < 0) -0.66f else 0.66f
        faces.add(Face3D(
            pts = listOf(
                Vec3(1.10f, 1.04f, sz),
                Vec3(-1.55f, 1.04f, sz),
                Vec3(-1.32f, 1.56f, topZ),
                Vec3(0.62f, 1.56f, topZ)
            ),
            baseColor = glassCol,
            alpha = 0.36f,
            doubleSided = true
        ))
        // 后视镜
        addBoxFaces(faces, 0.74f, 1.08f, if (sz < 0) -0.96f else 0.96f, 0.16f, 0.10f, 0.18f, pearlWhite)
    }

    // 4) 电动后备箱（带顶部铰链掀开动画 + 后风挡除雾 + 贯穿式 LED 尾灯）
    val hingeX = -1.36f
    val hingeY = 1.57f
    val openRad = trunkOpenFrac * 0.92f
    fun rotTrunk(p: Vec3): Vec3 {
        val dx = p.x - hingeX
        val dy = p.y - hingeY
        val c = cos(-openRad)
        val s = sin(-openRad)
        return Vec3(hingeX + dx * c - dy * s, hingeY + dx * s + dy * c, p.z)
    }

    // 后风挡玻璃（可点击开关后除雾）
    val rDefEm = if (rearDefrostOn) Color(0xFFF59E0B) else null
    val rDefStr = if (rearDefrostOn) 0.58f + 0.22f * sin(animTime * 4f) else 0f
    faces.add(Face3D(
        pts = listOf(
            rotTrunk(Vec3(-1.38f, 1.55f, -0.62f)),
            rotTrunk(Vec3(-1.38f, 1.55f, 0.62f)),
            rotTrunk(Vec3(-2.06f, 1.04f, 0.70f)),
            rotTrunk(Vec3(-2.06f, 1.04f, -0.70f))
        ),
        baseColor = glassCol,
        alpha = if (rearDefrostOn) 0.68f else 0.48f,
        emissive = rDefEm,
        emissiveStrength = rDefStr,
        zone = "rear_windshield",
        doubleSided = true
    ))

    // 后备箱极光白尾门（可点击控制后备箱）
    faces.add(Face3D(
        pts = listOf(
            rotTrunk(Vec3(-2.08f, 1.04f, -0.74f)),
            rotTrunk(Vec3(-2.08f, 1.04f, 0.74f)),
            rotTrunk(Vec3(-2.16f, 0.48f, 0.74f)),
            rotTrunk(Vec3(-2.16f, 0.48f, -0.74f))
        ),
        baseColor = pearlWhite,
        zone = "trunk",
        doubleSided = true
    ))

    // 贯穿式 LED 尾灯（刹车时高亮暴亮）
    val tailStr = if (brakeOn) 1.0f else if (nightStudio) 0.72f else 0.45f
    faces.add(Face3D(
        pts = listOf(
            rotTrunk(Vec3(-2.15f, 0.95f, -0.74f)),
            rotTrunk(Vec3(-2.15f, 0.95f, 0.74f)),
            rotTrunk(Vec3(-2.18f, 0.84f, 0.74f)),
            rotTrunk(Vec3(-2.18f, 0.84f, -0.74f))
        ),
        baseColor = tailRed,
        emissive = tailRed,
        emissiveStrength = tailStr,
        zone = "trunk",
        doubleSided = true
    ))

    // 5) 四个 3D 多幅合金车轮（带转向与车速转动）
    val steerRad = (steerDeg / 450f * 0.42f).coerceIn(-0.42f, 0.42f)
    val wheelPositions = listOf(
        Triple(1.32f, -0.90f, true),
        Triple(1.32f, 0.90f, true),
        Triple(-1.30f, -0.90f, false),
        Triple(-1.30f, 0.90f, false)
    )
    for ((wx, wz, isFront) in wheelPositions) {
        val yawW = if (isFront) steerRad else 0f
        val cyW = 0.37f
        val rTire = 0.36f
        val rRim = 0.23f
        val segs = 10
        val tirePts = ArrayList<Vec3>(segs)
        val rimPts = ArrayList<Vec3>(segs)
        val zFace = if (wz > 0) wz + 0.08f else wz - 0.08f
        for (k in 0 until segs) {
            val a = wheelRot + (k.toFloat() / segs) * (2f * PI.toFloat())
            val lx = cos(a) * rTire
            val ly = sin(a) * rTire
            val rx = lx * cos(yawW)
            val rz = lx * sin(yawW)
            tirePts.add(Vec3(wx + rx, cyW + ly, zFace + rz))
            val rlx = cos(a) * rRim
            val rly = sin(a) * rRim
            rimPts.add(Vec3(wx + rlx * cos(yawW), cyW + rly, zFace + (if (wz > 0) 0.015f else -0.015f) + rlx * sin(yawW)))
        }
        faces.add(Face3D(tirePts, Color(0xFF141820), doubleSided = true))
        faces.add(Face3D(rimPts, Color(0xFFCBD5E1), doubleSided = true))
    }

    return faces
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
            .border(1.dp, if (active) activeColor else Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
            .bubbleClickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFCBD5E1),
            fontSize = 9.5.sp,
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
                    cornerRadius = CornerRadius(h * 0.14f, h * 0.14f)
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
