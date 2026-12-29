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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AdvancedVhalSnapshot
import com.xingyuel.cockpit.car.VehicleSnapshot
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

/**
 * V15.5.0 原生 GPU 雕塑级 3D 吉利星越L 渲染引擎（纯 Compose Canvas 3D）：
 * 1. 0 延迟启动、绝不黑屏、不占满屏幕，默认左右滑 360° 旋转、上下滑顺畅滚动页面
 * 2. DPI 无关阻尼触控（px / density 转 dp），120Hz 高刷手机与车机手感完全一致
 * 3. 多截面放样流线车身（极光白珠光金属渐变 + 能量音弦直瀑格栅 + 贯穿式LED尾灯 + 14边圆柱多辐轮毂 + 棕白双拼三联屏座舱）
 * 4. 精准 3D 多边形命中检测（点前挡除雾、座椅区弹出控温、车尾控制电动尾门）
 */

enum class CarZonePopup { NONE, SEAT, TRUNK, AUTOMATION }

private enum class StageCameraPreset(
    val label: String,
    val yaw: Float,
    val pitch: Float,
    val dist: Float,
    val lookY: Float,
    val lookZ: Float
) {
    EXTERIOR("车外全景", 0.62f, 0.28f, 6.2f, 0.72f, 0.0f),
    INTERIOR("进入车内", 0.14f, 0.12f, 2.25f, 1.04f, 0.12f),
    TOP("俯视全景", 0.0f, 1.24f, 6.9f, 0.55f, 0.0f),
    REAR("车尾", 2.74f, 0.26f, 5.9f, 0.74f, -0.25f)
}

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class Face3D(
    val pts: List<Vec3>,
    val baseColor: Color,
    val alpha: Float = 1f,
    val specular: Float = 0.25f,
    val unlit: Boolean = false,
    val strokeColor: Color? = null,
    val strokeWidth: Float = 0.7f,
    val hitZone: String? = null,
    val doubleSided: Boolean = false
)

private data class ProjectedFace(
    val pts: List<Offset>,
    val depth: Float,
    val fillColor: Color,
    val strokeColor: Color?,
    val strokeWidth: Float,
    val hitZone: String?
)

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
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    var preset by remember { mutableStateOf(StageCameraPreset.EXTERIOR) }
    var studioBright by remember { mutableStateOf(false) }
    var freePitchMode by remember { mutableStateOf(false) }

    var yawTarget by remember { mutableStateOf(StageCameraPreset.EXTERIOR.yaw) }
    var pitchTarget by remember { mutableStateOf(StageCameraPreset.EXTERIOR.pitch) }
    var distTarget by remember { mutableStateOf(StageCameraPreset.EXTERIOR.dist) }
    var lookYTarget by remember { mutableStateOf(StageCameraPreset.EXTERIOR.lookY) }
    var lookZTarget by remember { mutableStateOf(StageCameraPreset.EXTERIOR.lookZ) }

    val animYaw by animateFloatAsState(
        targetValue = yawTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 240f),
        label = "car3d_yaw"
    )
    val animPitch by animateFloatAsState(
        targetValue = pitchTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 240f),
        label = "car3d_pitch"
    )
    val animDist by animateFloatAsState(
        targetValue = distTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 220f),
        label = "car3d_dist"
    )
    val animLookY by animateFloatAsState(
        targetValue = lookYTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 220f),
        label = "car3d_looky"
    )
    val animLookZ by animateFloatAsState(
        targetValue = lookZTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 220f),
        label = "car3d_lookz"
    )
    val animTrunk by animateFloatAsState(
        targetValue = if (snapshot.trunkOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 170f),
        label = "car3d_trunk"
    )

    var wheelSpin by remember { mutableStateOf(0f) }
    var pulsePhase by remember { mutableStateOf(0f) }
    LaunchedEffect(snapshot.speedKmh, frontDefrostOn, snapshot.rearDefrostOn, vhal.turnLeftOn, vhal.turnRightOn) {
        while (true) {
            delay(33L)
            val spdVal = (snapshot.speedKmh ?: 0).toFloat()
            if (spdVal > 0.4f) {
                wheelSpin = (wheelSpin + spdVal * 0.011f) % (2f * PI.toFloat())
            }
            pulsePhase = (pulsePhase + 0.08f) % (2f * PI.toFloat())
        }
    }

    val latestFaces = remember { mutableStateOf<List<ProjectedFace>>(emptyList()) }

    fun applyPreset(target: StageCameraPreset) {
        preset = target
        yawTarget = target.yaw
        pitchTarget = target.pitch
        distTarget = target.dist
        lookYTarget = target.lookY
        lookZTarget = target.lookZ
    }

    val isInterior = preset == StageCameraPreset.INTERIOR || animDist < 3.1f
    val brakeOn = (vhal.brakePedalOn == true) || ((snapshot.brakePercent ?: 0f) > 5f)
    val displayRpm = if ((vhal.vhalRpm ?: 0) > 0) (vhal.vhalRpm ?: 0) else (snapshot.rpm ?: 0)
    val seatActive = snapshot.driverSeatHeat > 0 || snapshot.driverSeatVent > 0 || snapshot.passengerSeatHeat > 0
    val stageHeight = if (isCompact) 216.dp else 236.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(stageHeight)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (studioBright) {
                    Brush.verticalGradient(listOf(Color(0xFF1F2B42), Color(0xFF151E30), Color(0xFF0E1524)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF0A1120), Color(0xFF0C1527), Color(0xFF070C17)))
                }
            )
            .border(1.dp, border.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
    ) {
        // 100% 原生 GPU 雕塑级 3D 渲染画布（DPI 归一化阻尼，手机 120Hz 与车机手感一致）
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(freePitchMode, density) {
                    if (freePitchMode) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val dpX = dragAmount.x / density
                            val dpY = dragAmount.y / density
                            yawTarget -= dpX * 0.0080f
                            pitchTarget = (pitchTarget + dpY * 0.0058f).coerceIn(0.06f, 1.38f)
                        }
                    } else {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val dpX = dragAmount / density
                            yawTarget -= dpX * 0.0080f
                        }
                    }
                }
                .pointerInput(frontDefrostOn, snapshot.rearDefrostOn) {
                    detectTapGestures { tap ->
                        val faces = latestFaces.value
                        for (i in faces.indices.reversed()) {
                            val f = faces[i]
                            if (f.hitZone != null && pointInPolygon(tap, f.pts)) {
                                when (f.hitZone) {
                                    "front_defrost" -> onToggleFrontDefrost()
                                    "rear_defrost" -> onToggleRearDefrost()
                                    "seat" -> onOpenSeatPanel()
                                    "trunk" -> onOpenTrunkPanel()
                                }
                                break
                            }
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val cx = w * 0.50f
            val cy = h * 0.54f
            val fov = min(w, h) * 1.48f

            // 摄影棚柔和顶光 + 地面椭圆聚光灯
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (studioBright) Color(0x467DD3FC) else Color(0x3238BDF8),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy * 1.08f),
                    radius = min(w, h) * 0.86f
                ),
                radius = min(w, h) * 0.86f,
                center = Offset(cx, cy * 1.08f)
            )

            // 相机坐标系
            val cosP = cos(animPitch)
            val sinP = sin(animPitch)
            val cosY = cos(animYaw)
            val sinY = sin(animYaw)
            val camX = animDist * cosP * sinY
            val camY = animLookY + animDist * sinP
            val camZ = animLookZ + animDist * cosP * cosY

            val forward = normalize3(Vec3(-camX, animLookY - camY, animLookZ - camZ))
            val worldUp = Vec3(0f, 1f, 0f)
            val right = normalize3(cross3(forward, worldUp))
            val up = cross3(right, forward)

            fun project(p: Vec3): Pair<Offset, Float>? {
                val dx = p.x - camX
                val dy = p.y - camY
                val dz = p.z - camZ
                val vx = dx * right.x + dy * right.y + dz * right.z
                val vy = dx * up.x + dy * up.y + dz * up.z
                val vz = dx * forward.x + dy * forward.y + dz * forward.z
                if (vz < 0.16f) return null
                val scale = fov / vz
                return Offset(cx + vx * scale, cy - vy * scale) to vz
            }

            // 摄影棚地面光晕转盘 + 柔和车底投影
            val ringR = 2.95f
            val ringSegs = 48
            val ringPts = (0 until ringSegs).mapNotNull { i ->
                val a = i * (2f * PI.toFloat() / ringSegs)
                project(Vec3(cos(a) * ringR, 0.01f, sin(a) * ringR))?.first
            }
            if (ringPts.size >= 16) {
                val ringPath = Path().apply {
                    moveTo(ringPts[0].x, ringPts[0].y)
                    for (i in 1 until ringPts.size) lineTo(ringPts[i].x, ringPts[i].y)
                    close()
                }
                drawPath(
                    path = ringPath,
                    color = if (studioBright) Color(0x4560A5FA) else Color(0x3038BDF8),
                    style = Stroke(width = 1.6f)
                )
            }
            // 内圈柔和投影椭圆（让车贴地不悬浮）
            val shadowPts = (0 until 28).mapNotNull { i ->
                val a = i * (2f * PI.toFloat() / 28f)
                project(Vec3(cos(a) * 1.18f, 0.015f, sin(a) * 2.52f))?.first
            }
            if (shadowPts.size >= 12) {
                val sp = Path().apply {
                    moveTo(shadowPts[0].x, shadowPts[0].y)
                    for (i in 1 until shadowPts.size) lineTo(shadowPts[i].x, shadowPts[i].y)
                    close()
                }
                drawPath(path = sp, color = Color.Black.copy(alpha = if (studioBright) 0.42f else 0.56f))
            }

            // 构建雕塑级 2021 款吉利星越L 3D 网格
            val faces = buildSculptedXingyueL3DMesh(
                isInterior = isInterior,
                steerRad = ((snapshot.steeringAngleRaw ?: 0f) * 0.012f).coerceIn(-0.45f, 0.45f),
                wheelSpin = wheelSpin,
                trunkOpenFrac = animTrunk,
                frontDefrostOn = frontDefrostOn,
                rearDefrostOn = snapshot.rearDefrostOn,
                brakeOn = brakeOn,
                turnLeft = (vhal.turnLeftOn == true) && sin(pulsePhase * 2.6f) > 0f,
                turnRight = (vhal.turnRightOn == true) && sin(pulsePhase * 2.6f) > 0f,
                driverHeat = snapshot.driverSeatHeat,
                driverVent = snapshot.driverSeatVent,
                passHeat = snapshot.passengerSeatHeat,
                pulse = 0.5f + 0.5f * sin(pulsePhase * 1.4f)
            )

            // 主光 + 轮廓逆光（赋予极光白金属漆立体高光与丝滑过渡）
            val keyLight = normalize3(Vec3(0.45f, 0.85f, 0.58f))
            val rimLight = normalize3(Vec3(-0.62f, 0.35f, -0.70f))
            val projected = ArrayList<ProjectedFace>(faces.size)

            for (face in faces) {
                if (face.pts.size < 3) continue
                val p0 = face.pts[0]
                val p1 = face.pts[1]
                val p2 = face.pts[2]
                val normal = normalize3(cross3(
                    Vec3(p1.x - p0.x, p1.y - p0.y, p1.z - p0.z),
                    Vec3(p2.x - p0.x, p2.y - p0.y, p2.z - p0.z)
                ))
                val toCam = normalize3(Vec3(camX - p0.x, camY - p0.y, camZ - p0.z))
                val ndotV = dot3(normal, toCam)
                if (!face.doubleSided && ndotV < -0.10f) continue

                val screenPts = ArrayList<Offset>(face.pts.size)
                var depthSum = 0f
                var ok = true
                for (pt in face.pts) {
                    val pr = project(pt)
                    if (pr == null) {
                        ok = false; break
                    }
                    screenPts.add(pr.first)
                    depthSum += pr.second
                }
                if (!ok) continue

                val fillColor = if (face.unlit) {
                    face.baseColor.copy(alpha = face.alpha)
                } else {
                    val effN = if (ndotV < 0f) Vec3(-normal.x, -normal.y, -normal.z) else normal
                    val diffKey = max(0f, dot3(effN, keyLight))
                    val diffRim = max(0f, dot3(effN, rimLight)) * 0.24f
                    val halfVec = normalize3(Vec3(keyLight.x + toCam.x, keyLight.y + toCam.y, keyLight.z + toCam.z))
                    val spec = max(0f, dot3(effN, halfVec)).pow(18f) * face.specular
                    val amb = if (studioBright) 0.54f else 0.42f
                    val shade = (amb + diffKey * 0.58f + diffRim).coerceIn(0.32f, 1.12f)
                    Color(
                        red = (face.baseColor.red * shade + spec).coerceIn(0f, 1f),
                        green = (face.baseColor.green * shade + spec * 1.02f).coerceIn(0f, 1f),
                        blue = (face.baseColor.blue * shade + spec * 1.08f).coerceIn(0f, 1f),
                        alpha = face.alpha
                    )
                }

                projected.add(
                    ProjectedFace(
                        pts = screenPts,
                        depth = depthSum / face.pts.size,
                        fillColor = fillColor,
                        strokeColor = face.strokeColor,
                        strokeWidth = face.strokeWidth,
                        hitZone = face.hitZone
                    )
                )
            }

            // 画家算法由远到近排序
            projected.sortByDescending { it.depth }
            latestFaces.value = projected

            for (pf in projected) {
                val path = Path().apply {
                    moveTo(pf.pts[0].x, pf.pts[0].y)
                    for (i in 1 until pf.pts.size) lineTo(pf.pts[i].x, pf.pts[i].y)
                    close()
                }
                drawPath(path = path, color = pf.fillColor)
                pf.strokeColor?.let { sc ->
                    drawPath(path = path, color = sc, style = Stroke(width = pf.strokeWidth))
                }
            }

            // 前挡风玻璃专属除雾热浪动效（精准覆盖前挡玻璃）
            if (frontDefrostOn && !isInterior) {
                for (lane in -1..1) {
                    val x = lane * 0.34f
                    val wave = sin(pulsePhase * 2.2f + lane) * 0.045f
                    val s = project(Vec3(x + wave, 1.00f, 0.96f))?.first
                    val e = project(Vec3(x - wave, 1.38f, 0.56f))?.first
                    if (s != null && e != null) {
                        drawLine(
                            color = Color(0xE8F97316),
                            start = s,
                            end = e,
                            strokeWidth = 3.2f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // 左上角车辆标识与实时状态
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22C55E))
            )
            Column {
                Text(
                    text = "2021 星越L · 极光白 / 棕白双拼 3D",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${snapshot.gear}挡 · ${snapshot.speedKmh ?: 0} km/h · $displayRpm RPM",
                    color = Color(0xFFB4C5E4),
                    fontSize = 9.5.sp
                )
            }
        }

        // 右上角视角切换 + 仰俯开关 + 灯光切换
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StageCameraPreset.values().forEach { item ->
                val active = preset == item
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) accent else Color(0xAA111827))
                        .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                        .noRippleClickable { applyPreset(item) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = item.label,
                        color = if (active) Color.White else Color(0xFFD6E2F5),
                        fontSize = 9.5.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (freePitchMode) Color(0xFF0EA5E9) else Color(0xAA111827))
                    .border(
                        1.dp,
                        if (freePitchMode) Color(0xFF7DD3FC) else Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(999.dp)
                    )
                    .noRippleClickable { freePitchMode = !freePitchMode }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (freePitchMode) "仰俯开" else "上下仰俯",
                    color = if (freePitchMode) Color.White else Color(0xFF93C5FD),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (studioBright) Color(0xCC334155) else Color(0xAA111827))
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .noRippleClickable { studioBright = !studioBright }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (studioBright) "明亮棚" else "暗夜棚",
                    color = Color(0xFFFDE68A),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 左下角交互提示
        Text(
            text = if (freePitchMode) "自由360°上下左右旋转 · 再次点「仰俯开」恢复页面滚动"
            else "左右滑 360° 旋转 · 上下滑顺畅看下方数据 · 点前挡/座椅/车尾直控",
            color = Color(0xFF9BB0D3),
            fontSize = 9.5.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        // 右下角快捷触控胶囊
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            StageQuickChip("前除雾", frontDefrostOn, Color(0xFFF97316), onToggleFrontDefrost)
            StageQuickChip("后除雾", snapshot.rearDefrostOn, Color(0xFF38BDF8), onToggleRearDefrost)
            StageQuickChip("座椅控制", seatActive, Color(0xFFF59E0B), onOpenSeatPanel)
            StageQuickChip("后备箱", snapshot.trunkOpen, accent, onOpenTrunkPanel)
        }
    }
}

private fun dot3(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

private fun cross3(a: Vec3, b: Vec3): Vec3 = Vec3(
    a.y * b.z - a.z * b.y,
    a.z * b.x - a.x * b.z,
    a.x * b.y - a.y * b.x
)

private fun normalize3(v: Vec3): Vec3 {
    val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-5f)
    return Vec3(v.x / len, v.y / len, v.z / len)
}

private fun pointInPolygon(p: Offset, poly: List<Offset>): Boolean {
    if (poly.size < 3) return false
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val xi = poly[i].x; val yi = poly[i].y
        val xj = poly[j].x; val yj = poly[j].y
        val intersect = ((yi > p.y) != (yj > p.y)) &&
            (p.x < (xj - xi) * (p.y - yi) / ((yj - yi).let { if (abs(it) < 1e-5f) 1e-5f else it }) + xi)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}

/**
 * 在两排横截面环之间生成平滑放样曲面（告别方块积木感）
 */
private fun addLoftRing(
    out: MutableList<Face3D>,
    ringA: List<Vec3>,
    ringB: List<Vec3>,
    color: Color,
    alpha: Float = 1f,
    specular: Float = 0.38f,
    strokeColor: Color? = null,
    hitZone: String? = null
) {
    val n = min(ringA.size, ringB.size)
    for (i in 0 until n - 1) {
        out.add(
            Face3D(
                pts = listOf(ringA[i], ringA[i + 1], ringB[i + 1], ringB[i]),
                baseColor = color,
                alpha = alpha,
                specular = specular,
                strokeColor = strokeColor,
                strokeWidth = 0.55f,
                hitZone = hitZone,
                doubleSided = true
            )
        )
    }
}

private fun addBoxFaces(
    out: MutableList<Face3D>,
    cx: Float, cy: Float, cz: Float,
    sx: Float, sy: Float, sz: Float,
    color: Color,
    alpha: Float = 1f,
    specular: Float = 0.28f,
    unlit: Boolean = false,
    strokeColor: Color? = null,
    hitZone: String? = null
) {
    val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
    val v0 = Vec3(cx - hx, cy - hy, cz - hz)
    val v1 = Vec3(cx + hx, cy - hy, cz - hz)
    val v2 = Vec3(cx + hx, cy + hy, cz - hz)
    val v3 = Vec3(cx - hx, cy + hy, cz - hz)
    val v4 = Vec3(cx - hx, cy - hy, cz + hz)
    val v5 = Vec3(cx + hx, cy - hy, cz + hz)
    val v6 = Vec3(cx + hx, cy + hy, cz + hz)
    val v7 = Vec3(cx - hx, cy + hy, cz + hz)

    val quads = listOf(
        listOf(v4, v5, v6, v7),
        listOf(v1, v0, v3, v2),
        listOf(v0, v4, v7, v3),
        listOf(v5, v1, v2, v6),
        listOf(v3, v7, v6, v2),
        listOf(v0, v1, v5, v4)
    )
    for (q in quads) {
        out.add(
            Face3D(
                pts = q,
                baseColor = color,
                alpha = alpha,
                specular = specular,
                unlit = unlit,
                strokeColor = strokeColor,
                hitZone = hitZone
            )
        )
    }
}

/**
 * 真正 14 边圆柱 3D 轮毂（深灰橡胶胎面 + 胎壁 + 银灰五辐星形轮圈 + 刹车盘）
 */
private fun addSculptedWheel(
    out: MutableList<Face3D>,
    wx: Float,
    wy: Float,
    wz: Float,
    radius: Float,
    width: Float,
    steer: Float,
    spin: Float
) {
    val segs = 14
    val halfW = width * 0.5f
    val rimR = radius * 0.64f
    val hubR = radius * 0.18f
    val isRight = wx > 0f
    val outSign = if (isRight) 1f else -1f

    val cs = cos(steer); val sn = sin(steer)
    fun toWorld(lx: Float, ly: Float, lz: Float): Vec3 {
        val rx = lx * cs + lz * sn
        val rz = -lx * sn + lz * cs
        return Vec3(wx + rx, wy + ly, wz + rz)
    }

    val tireRubber = Color(0xFF1A202C)
    val tireWall = Color(0xFF232B38)
    val alloySilver = Color(0xFFDCE4F0)
    val alloyDark = Color(0xFF475569)
    val brakeDisc = Color(0xFF94A3B8)

    val outerPts = ArrayList<Vec3>(segs)
    val innerPts = ArrayList<Vec3>(segs)
    val rimOuterPts = ArrayList<Vec3>(segs)

    for (i in 0 until segs) {
        val a = spin + i * (2f * PI.toFloat() / segs)
        val ca = cos(a); val sa = sin(a)
        outerPts.add(toWorld(outSign * halfW, sa * radius, ca * radius))
        innerPts.add(toWorld(-outSign * halfW, sa * radius, ca * radius))
        rimOuterPts.add(toWorld(outSign * (halfW + 0.008f), sa * rimR, ca * rimR))
    }

    // 胎面圆环
    for (i in 0 until segs) {
        val ni = (i + 1) % segs
        out.add(
            Face3D(
                pts = listOf(outerPts[i], outerPts[ni], innerPts[ni], innerPts[i]),
                baseColor = tireRubber,
                specular = 0.08f,
                doubleSided = true
            )
        )
        // 外侧橡胶胎壁环
        out.add(
            Face3D(
                pts = listOf(outerPts[i], outerPts[ni], rimOuterPts[ni], rimOuterPts[i]),
                baseColor = tireWall,
                specular = 0.14f,
                doubleSided = true
            )
        )
    }

    // 内凹暗色刹车盘底面
    val discPts = (0 until segs).map { i ->
        val a = spin + i * (2f * PI.toFloat() / segs)
        toWorld(outSign * (halfW - 0.02f), sin(a) * rimR * 0.92f, cos(a) * rimR * 0.92f)
    }
    out.add(Face3D(discPts, alloyDark, specular = 0.25f, doubleSided = true))

    // 金属五辐星形轮辐（随车速旋转）
    for (s in 0 until 5) {
        val a0 = spin + s * (2f * PI.toFloat() / 5f)
        val aL = a0 - 0.13f
        val aR = a0 + 0.13f
        val spoke = listOf(
            toWorld(outSign * (halfW + 0.014f), sin(aL) * hubR, cos(aL) * hubR),
            toWorld(outSign * (halfW + 0.014f), sin(aR) * hubR, cos(aR) * hubR),
            toWorld(outSign * (halfW + 0.012f), sin(a0 + 0.07f) * rimR, cos(a0 + 0.07f) * rimR),
            toWorld(outSign * (halfW + 0.012f), sin(a0 - 0.07f) * rimR, cos(a0 - 0.07f) * rimR)
        )
        out.add(Face3D(spoke, alloySilver, specular = 0.65f, doubleSided = true))
    }

    // 中心轮毂盖
    val hubPts = (0 until 8).map { i ->
        val a = spin + i * (2f * PI.toFloat() / 8f)
        toWorld(outSign * (halfW + 0.018f), sin(a) * hubR, cos(a) * hubR)
    }
    out.add(Face3D(hubPts, brakeDisc, specular = 0.72f, doubleSided = true))
}

private fun buildSculptedXingyueL3DMesh(
    isInterior: Boolean,
    steerRad: Float,
    wheelSpin: Float,
    trunkOpenFrac: Float,
    frontDefrostOn: Boolean,
    rearDefrostOn: Boolean,
    brakeOn: Boolean,
    turnLeft: Boolean,
    turnRight: Boolean,
    driverHeat: Int,
    driverVent: Int,
    passHeat: Int,
    pulse: Float
): List<Face3D> {
    val faces = ArrayList<Face3D>(340)

    // 2021 款星越L 极光白珠光金属漆 + 棕白双拼豪华内饰配色
    val pearlWhite = Color(0xFFF0F4FA)
    val pearlLower = Color(0xFFDCE4F0)
    val darkCladding = Color(0xFF1A2230)
    val chromeSilver = Color(0xFFE2E8F0)
    val glassTint = Color(0xFF20344E)
    val glassAlpha = if (isInterior) 0.14f else 0.56f
    val bodyAlpha = if (isInterior) 0.22f else 1f
    val cognacLeather = Color(0xFFA05B32)
    val ivoryLeather = Color(0xFFF3ECE1)
    val dashDark = Color(0xFF171E2C)

    // =========================================================================
    // 1. 棕白双拼内饰座舱（先构筑，外部透视和进入车内均清晰可见）
    // =========================================================================
    // 座舱底板与中控通道
    addBoxFaces(faces, 0f, 0.36f, -0.05f, 1.56f, 0.06f, 2.58f, Color(0xFF262D3B), specular = 0.10f)
    addBoxFaces(faces, 0f, 0.56f, 0.22f, 0.30f, 0.28f, 1.48f, cognacLeather, specular = 0.22f)
    // 电子档把 + 银色中控饰条
    addBoxFaces(faces, 0f, 0.76f, 0.52f, 0.08f, 0.11f, 0.12f, chromeSilver, specular = 0.65f)

    // 星越L 标志性米级三联屏中控台（棕白双拼台面 + 贯通发光三联屏）
    addBoxFaces(faces, 0f, 0.80f, 0.94f, 1.62f, 0.28f, 0.40f, dashDark, specular = 0.20f)
    addBoxFaces(faces, 0f, 0.68f, 0.86f, 1.56f, 0.10f, 0.34f, ivoryLeather, specular = 0.18f)
    // 三联屏发光玻璃面板（仪表 + 中控 + 副驾娱乐屏）
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(-0.70f, 0.82f, 0.73f), Vec3(0.70f, 0.82f, 0.73f),
                Vec3(0.70f, 0.98f, 0.76f), Vec3(-0.70f, 0.98f, 0.76f)
            ),
            baseColor = Color(0xFF1E3A5F),
            unlit = true,
            strokeColor = Color(0xFF38BDF8),
            strokeWidth = 1.4f,
            doubleSided = true
        )
    )
    // 方向盘（左舵主驾 x = -0.44）
    val swSegs = 12
    val swPts = (0 until swSegs).map { i ->
        val a = steerRad + i * (2f * PI.toFloat() / swSegs)
        Vec3(-0.44f + cos(a) * 0.17f, 0.92f + sin(a) * 0.17f, 0.64f)
    }
    for (i in 0 until swSegs) {
        val ni = (i + 1) % swSegs
        faces.add(
            Face3D(
                pts = listOf(
                    swPts[i], swPts[ni],
                    Vec3(swPts[ni].x, swPts[ni].y, swPts[ni].z + 0.03f),
                    Vec3(swPts[i].x, swPts[i].y, swPts[i].z + 0.03f)
                ),
                baseColor = Color(0xFF1F2937),
                doubleSided = true
            )
        )
    }
    addBoxFaces(faces, -0.44f, 0.92f, 0.66f, 0.11f, 0.09f, 0.05f, cognacLeather)

    // 前排棕白真皮包裹座椅（带侧翼 + 头枕 + 温控发光反馈）
    val driverColor = when {
        driverHeat > 0 -> Color(0xFFF97316)
        driverVent > 0 -> Color(0xFF38BDF8)
        else -> ivoryLeather
    }
    val passColor = if (passHeat > 0) Color(0xFFF97316) else ivoryLeather

    fun addLuxurySeat(sx: Float, sz: Float, insertColor: Color) {
        // 坐垫棕色侧翼 + 象牙白打孔中心
        addBoxFaces(faces, sx, 0.52f, sz + 0.05f, 0.50f, 0.14f, 0.52f, cognacLeather, hitZone = "seat")
        addBoxFaces(faces, sx, 0.59f, sz + 0.05f, 0.34f, 0.04f, 0.42f, insertColor, unlit = insertColor != ivoryLeather, hitZone = "seat")
        // 靠背棕色侧翼 + 象牙白中心
        addBoxFaces(faces, sx, 0.88f, sz - 0.17f, 0.48f, 0.56f, 0.13f, cognacLeather, hitZone = "seat")
        addBoxFaces(faces, sx, 0.88f, sz - 0.10f, 0.32f, 0.44f, 0.04f, insertColor, unlit = insertColor != ivoryLeather, hitZone = "seat")
        // 头枕
        addBoxFaces(faces, sx, 1.25f, sz - 0.18f, 0.22f, 0.18f, 0.11f, ivoryLeather, hitZone = "seat")
    }
    addLuxurySeat(-0.44f, 0.12f, driverColor)
    addLuxurySeat(0.44f, 0.12f, passColor)

    // 后排棕白双拼真皮座椅
    addBoxFaces(faces, 0f, 0.54f, -0.78f, 1.38f, 0.16f, 0.52f, cognacLeather, hitZone = "seat")
    addBoxFaces(faces, 0f, 0.62f, -0.76f, 1.12f, 0.04f, 0.42f, ivoryLeather, hitZone = "seat")
    addBoxFaces(faces, 0f, 0.92f, -1.04f, 1.38f, 0.54f, 0.14f, cognacLeather, hitZone = "seat")
    addBoxFaces(faces, 0f, 0.92f, -0.96f, 1.12f, 0.42f, 0.04f, ivoryLeather, hitZone = "seat")
    addBoxFaces(faces, -0.44f, 1.26f, -1.05f, 0.22f, 0.16f, 0.10f, ivoryLeather, hitZone = "seat")
    addBoxFaces(faces, 0.44f, 1.26f, -1.05f, 0.22f, 0.16f, 0.10f, ivoryLeather, hitZone = "seat")

    // =========================================================================
    // 2. 多截面放样流线车身（极光白珠光曲面：宽肩线 + 流畅机盖 + 溜背感 D 柱）
    // =========================================================================
    // 每个横截面由 7 个对称点构成（从左裙边 -> 左腰线 -> 左肩棱 -> 车顶/机盖中脊 -> 右肩棱 -> 右腰线 -> 右裙边）
    fun bodyStation(z: Float, sillW: Float, waistW: Float, shoulderW: Float, sillY: Float, waistY: Float, topY: Float, crownLift: Float): List<Vec3> = listOf(
        Vec3(-sillW, sillY, z),
        Vec3(-waistW, waistY, z),
        Vec3(-shoulderW, topY, z),
        Vec3(0f, topY + crownLift, z),
        Vec3(shoulderW, topY, z),
        Vec3(waistW, waistY, z),
        Vec3(sillW, sillY, z)
    )

    // 下车身 9 个流线截面（车头 z=+2.36 -> 车尾 z=-2.32）
    val stFrontTip = bodyStation(2.36f, 0.68f, 0.78f, 0.68f, 0.30f, 0.58f, 0.74f, 0.03f)
    val stFrontBumper = bodyStation(2.14f, 0.86f, 0.95f, 0.86f, 0.26f, 0.66f, 0.84f, 0.05f)
    val stFrontWheel = bodyStation(1.52f, 0.91f, 0.99f, 0.91f, 0.24f, 0.72f, 0.91f, 0.05f)
    val stCowl = bodyStation(1.06f, 0.90f, 0.98f, 0.91f, 0.24f, 0.74f, 0.95f, 0.04f)
    val stMidCabin = bodyStation(0.00f, 0.90f, 0.98f, 0.91f, 0.24f, 0.75f, 0.96f, 0.03f)
    val stRearDoor = bodyStation(-1.05f, 0.90f, 0.98f, 0.91f, 0.24f, 0.76f, 0.97f, 0.03f)
    val stRearWheel = bodyStation(-1.54f, 0.91f, 0.99f, 0.91f, 0.25f, 0.78f, 0.99f, 0.04f)
    val stRearCorner = bodyStation(-2.12f, 0.85f, 0.94f, 0.85f, 0.28f, 0.76f, 1.00f, 0.03f)
    val stRearTip = bodyStation(-2.32f, 0.70f, 0.80f, 0.72f, 0.34f, 0.74f, 0.98f, 0.02f)

    // 引擎盖与车头流线曲面（纯展示，不再误触除雾）
    addLoftRing(faces, stFrontTip, stFrontBumper, pearlWhite, bodyAlpha, specular = 0.45f)
    addLoftRing(faces, stFrontBumper, stFrontWheel, pearlWhite, bodyAlpha, specular = 0.48f)
    addLoftRing(faces, stFrontWheel, stCowl, pearlWhite, bodyAlpha, specular = 0.48f)

    // 侧面车身腰线（车门区域，只画左右两侧，中间留空给驾驶舱内饰）
    fun addSidePanelsOnly(rA: List<Vec3>, rB: List<Vec3>, hit: String? = null) {
        // 左侧裙边 + 腰线
        faces.add(Face3D(listOf(rA[0], rA[1], rB[1], rB[0]), pearlLower, bodyAlpha, specular = 0.30f, hitZone = hit, doubleSided = true))
        faces.add(Face3D(listOf(rA[1], rA[2], rB[2], rB[1]), pearlWhite, bodyAlpha, specular = 0.48f, hitZone = hit, doubleSided = true))
        // 右侧腰线 + 裙边
        faces.add(Face3D(listOf(rA[4], rA[5], rB[5], rB[4]), pearlWhite, bodyAlpha, specular = 0.48f, hitZone = hit, doubleSided = true))
        faces.add(Face3D(listOf(rA[5], rA[6], rB[6], rB[5]), pearlLower, bodyAlpha, specular = 0.30f, hitZone = hit, doubleSided = true))
    }
    addSidePanelsOnly(stCowl, stMidCabin, hit = "seat")
    addSidePanelsOnly(stMidCabin, stRearDoor, hit = "seat")
    addSidePanelsOnly(stRearDoor, stRearWheel, hit = "seat")
    addSidePanelsOnly(stRearWheel, stRearCorner, hit = "trunk")
    addLoftRing(faces, stRearCorner, stRearTip, pearlWhite, bodyAlpha, specular = 0.42f, hitZone = "trunk")

    // 黑色下护板侧裙与前后保险杠下唇
    addBoxFaces(faces, 0f, 0.22f, 2.26f, 1.56f, 0.12f, 0.26f, darkCladding, bodyAlpha, specular = 0.15f)
    addBoxFaces(faces, 0f, 0.24f, -2.22f, 1.54f, 0.14f, 0.24f, darkCladding, bodyAlpha, specular = 0.15f, hitZone = "trunk")
    addBoxFaces(faces, -0.92f, 0.23f, 0.0f, 0.06f, 0.11f, 2.22f, darkCladding, bodyAlpha, specular = 0.15f)
    addBoxFaces(faces, 0.92f, 0.23f, 0.0f, 0.06f, 0.11f, 2.22f, darkCladding, bodyAlpha, specular = 0.15f)
    // 双边镀铬排气饰口
    addBoxFaces(faces, -0.52f, 0.25f, -2.34f, 0.22f, 0.07f, 0.04f, chromeSilver, bodyAlpha, specular = 0.72f, hitZone = "trunk")
    addBoxFaces(faces, 0.52f, 0.25f, -2.34f, 0.22f, 0.07f, 0.04f, chromeSilver, bodyAlpha, specular = 0.72f, hitZone = "trunk")

    // =========================================================================
    // 3. 流线座舱温室（38°大倾角前挡风玻璃 + 拱形全景天窗 + 溜背 D 柱 + 尾翼）
    // =========================================================================
    // 前挡风玻璃（精准绑定前除雾触控）
    val wsColor = if (frontDefrostOn) Color(0xFFF97316) else glassTint
    val wsAlpha = if (frontDefrostOn) (0.52f + 0.16f * pulse) else glassAlpha
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(-0.84f, 0.96f, 1.04f), Vec3(0.84f, 0.96f, 1.04f),
                Vec3(0.70f, 1.50f, 0.42f), Vec3(-0.70f, 1.50f, 0.42f)
            ),
            baseColor = wsColor,
            alpha = wsAlpha,
            specular = 0.65f,
            unlit = frontDefrostOn,
            strokeColor = if (frontDefrostOn) Color(0xFFFDBA74) else Color(0x55E2E8F0),
            strokeWidth = if (frontDefrostOn) 1.6f else 0.9f,
            hitZone = "front_defrost",
            doubleSided = true
        )
    )

    // 极光白拱形车顶框 + 大尺寸熏黑全景天窗
    val roofFront = listOf(Vec3(-0.70f, 1.50f, 0.42f), Vec3(0f, 1.55f, 0.42f), Vec3(0.70f, 1.50f, 0.42f))
    val roofMid = listOf(Vec3(-0.69f, 1.54f, -0.45f), Vec3(0f, 1.59f, -0.45f), Vec3(0.69f, 1.54f, -0.45f))
    val roofRear = listOf(Vec3(-0.66f, 1.48f, -1.68f), Vec3(0f, 1.52f, -1.68f), Vec3(0.66f, 1.48f, -1.68f))
    val roofSpoiler = listOf(Vec3(-0.64f, 1.45f, -1.96f), Vec3(0f, 1.48f, -1.96f), Vec3(0.64f, 1.45f, -1.96f))

    addLoftRing(faces, roofFront, roofMid, pearlWhite, bodyAlpha, specular = 0.50f)
    addLoftRing(faces, roofMid, roofRear, pearlWhite, bodyAlpha, specular = 0.50f)
    addLoftRing(faces, roofRear, roofSpoiler, pearlWhite, bodyAlpha, specular = 0.45f, hitZone = "trunk")

    // 全景玻璃天窗（车顶略微抬高 0.015 避免 Z 冲突）
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(-0.54f, 1.56f, 0.26f), Vec3(0.54f, 1.56f, 0.26f),
                Vec3(0.52f, 1.56f, -1.36f), Vec3(-0.52f, 1.56f, -1.36f)
            ),
            baseColor = Color(0xFF0F1B2D),
            alpha = if (isInterior) 0.16f else 0.88f,
            specular = 0.72f,
            strokeColor = Color(0x5594A3B8),
            doubleSided = true
        )
    )
    // 车顶银色行李架纵轨
    addBoxFaces(faces, -0.64f, 1.55f, -0.60f, 0.04f, 0.04f, 1.90f, chromeSilver, bodyAlpha, specular = 0.65f)
    addBoxFaces(faces, 0.64f, 1.55f, -0.60f, 0.04f, 0.04f, 1.90f, chromeSilver, bodyAlpha, specular = 0.65f)
    // 鲨鱼鳍天线
    addBoxFaces(faces, 0f, 1.56f, -1.56f, 0.05f, 0.08f, 0.18f, pearlWhite, bodyAlpha)

    // 侧窗玻璃（左/右通透侧窗 + 镀铬窗线）
    val sideWindowL = listOf(
        Vec3(-0.86f, 0.96f, 0.98f), Vec3(-0.71f, 1.49f, 0.40f),
        Vec3(-0.67f, 1.47f, -1.62f), Vec3(-0.85f, 0.99f, -1.92f)
    )
    val sideWindowR = listOf(
        Vec3(0.86f, 0.96f, 0.98f), Vec3(0.85f, 0.99f, -1.92f),
        Vec3(0.67f, 1.47f, -1.62f), Vec3(0.71f, 1.49f, 0.40f)
    )
    faces.add(Face3D(sideWindowL, glassTint, alpha = glassAlpha, specular = 0.58f, strokeColor = Color(0x70CBD5E1), hitZone = "seat", doubleSided = true))
    faces.add(Face3D(sideWindowR, glassTint, alpha = glassAlpha, specular = 0.58f, strokeColor = Color(0x70CBD5E1), hitZone = "seat", doubleSided = true))

    // 熏黑 B/C 柱
    addBoxFaces(faces, -0.80f, 1.24f, -0.18f, 0.04f, 0.50f, 0.11f, Color(0xFF141B26), bodyAlpha)
    addBoxFaces(faces, 0.80f, 1.24f, -0.18f, 0.04f, 0.50f, 0.11f, Color(0xFF141B26), bodyAlpha)
    addBoxFaces(faces, -0.78f, 1.24f, -1.16f, 0.04f, 0.48f, 0.11f, Color(0xFF141B26), bodyAlpha)
    addBoxFaces(faces, 0.78f, 1.24f, -1.16f, 0.04f, 0.48f, 0.11f, Color(0xFF141B26), bodyAlpha)

    // 流线后视镜（极光白外壳 + 黑底座）
    addBoxFaces(faces, -1.03f, 0.99f, 0.62f, 0.18f, 0.11f, 0.15f, pearlWhite, bodyAlpha, specular = 0.48f)
    addBoxFaces(faces, 1.03f, 0.99f, 0.62f, 0.18f, 0.11f, 0.15f, pearlWhite, bodyAlpha, specular = 0.48f)
    // 门把手镀铬饰条
    addBoxFaces(faces, -0.97f, 0.84f, 0.10f, 0.03f, 0.035f, 0.18f, chromeSilver, bodyAlpha)
    addBoxFaces(faces, 0.97f, 0.84f, 0.10f, 0.03f, 0.035f, 0.18f, chromeSilver, bodyAlpha)
    addBoxFaces(faces, -0.97f, 0.85f, -0.82f, 0.03f, 0.035f, 0.18f, chromeSilver, bodyAlpha)
    addBoxFaces(faces, 0.97f, 0.85f, -0.82f, 0.03f, 0.035f, 0.18f, chromeSilver, bodyAlpha)

    // =========================================================================
    // 4. 2021 星越L 标志性前脸：能量音弦直瀑镀铬格栅 + 矩阵 LED 大灯
    // =========================================================================
    // 熏黑格栅底框
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(-0.56f, 0.42f, 2.35f), Vec3(0.56f, 0.42f, 2.35f),
                Vec3(0.64f, 0.74f, 2.30f), Vec3(-0.64f, 0.74f, 2.30f)
            ),
            baseColor = Color(0xFF0E131D),
            alpha = bodyAlpha,
            strokeColor = chromeSilver,
            strokeWidth = 1.6f,
            doubleSided = true
        )
    )
    // 11 条直瀑式镀铬格栅竖条
    for (i in -5..5) {
        val gx = i * 0.105f
        addBoxFaces(faces, gx, 0.58f, 2.34f, 0.018f, 0.28f, 0.025f, chromeSilver, bodyAlpha, specular = 0.82f)
    }
    // 中央吉利盾徽
    addBoxFaces(faces, 0f, 0.60f, 2.37f, 0.10f, 0.11f, 0.025f, Color(0xFF1E293B), bodyAlpha, strokeColor = chromeSilver)

    // 犀利矩阵 LED 大灯 + 能量脉冲三段式日行灯
    val drlColor = Color(0xFFF0F9FF)
    val leftLightColor = if (turnLeft) Color(0xFFF59E0B) else drlColor
    val rightLightColor = if (turnRight) Color(0xFFF59E0B) else drlColor
    // 左大灯
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(-0.66f, 0.68f, 2.29f), Vec3(-0.88f, 0.73f, 2.16f),
                Vec3(-0.88f, 0.82f, 2.12f), Vec3(-0.64f, 0.77f, 2.26f)
            ),
            baseColor = leftLightColor,
            unlit = true,
            strokeColor = Color(0x9938BDF8),
            doubleSided = true
        )
    )
    // 右大灯
    faces.add(
        Face3D(
            pts = listOf(
                Vec3(0.66f, 0.68f, 2.29f), Vec3(0.64f, 0.77f, 2.26f),
                Vec3(0.88f, 0.82f, 2.12f), Vec3(0.88f, 0.73f, 2.16f)
            ),
            baseColor = rightLightColor,
            unlit = true,
            strokeColor = Color(0x9938BDF8),
            doubleSided = true
        )
    )

    // =========================================================================
    // 5. 铰链电动尾门 + 后挡风玻璃除雾 + 星越L 贯穿式 LED 尾灯
    // =========================================================================
    val hingeY = 1.46f
    val hingeZ = -1.90f
    val openAngle = trunkOpenFrac * 1.05f
    val cosT = cos(openAngle); val sinT = sin(openAngle)
    fun rotTrunk(p: Vec3): Vec3 {
        val dy = p.y - hingeY
        val dz = p.z - hingeZ
        return Vec3(p.x, hingeY + dy * cosT - dz * sinT, hingeZ + dy * sinT + dz * cosT)
    }

    // 后挡风玻璃（绑定后除雾）
    val rwColor = if (rearDefrostOn) Color(0xFF38BDF8) else glassTint
    val rwAlpha = if (rearDefrostOn) (0.55f + 0.15f * pulse) else glassAlpha
    faces.add(
        Face3D(
            pts = listOf(
                rotTrunk(Vec3(-0.64f, 1.45f, -1.92f)),
                rotTrunk(Vec3(0.64f, 1.45f, -1.92f)),
                rotTrunk(Vec3(0.78f, 1.00f, -2.26f)),
                rotTrunk(Vec3(-0.78f, 1.00f, -2.26f))
            ),
            baseColor = rwColor,
            alpha = rwAlpha,
            specular = 0.62f,
            unlit = rearDefrostOn,
            strokeColor = if (rearDefrostOn) Color(0xFFBAE6FD) else Color(0x55E2E8F0),
            strokeWidth = if (rearDefrostOn) 1.5f else 0.8f,
            hitZone = "rear_defrost",
            doubleSided = true
        )
    )

    // 电动尾门主体
    faces.add(
        Face3D(
            pts = listOf(
                rotTrunk(Vec3(-0.78f, 1.00f, -2.26f)),
                rotTrunk(Vec3(0.78f, 1.00f, -2.26f)),
                rotTrunk(Vec3(0.74f, 0.44f, -2.33f)),
                rotTrunk(Vec3(-0.74f, 0.44f, -2.33f))
            ),
            baseColor = pearlWhite,
            alpha = bodyAlpha,
            specular = 0.45f,
            hitZone = "trunk",
            doubleSided = true
        )
    )

    // 贯穿式 LED 尾灯（踩刹车高亮鲜红）
    val tailColor = if (brakeOn) Color(0xFFFF1E38) else Color(0xFFDC2626)
    faces.add(
        Face3D(
            pts = listOf(
                rotTrunk(Vec3(-0.80f, 0.90f, -2.30f)),
                rotTrunk(Vec3(0.80f, 0.90f, -2.30f)),
                rotTrunk(Vec3(0.80f, 0.98f, -2.28f)),
                rotTrunk(Vec3(-0.80f, 0.98f, -2.28f))
            ),
            baseColor = tailColor,
            unlit = true,
            strokeColor = if (brakeOn) Color(0xFFFCA5A5) else null,
            hitZone = "trunk",
            doubleSided = true
        )
    )
    // 后尾转向灯角
    if (turnLeft) {
        faces.add(
            Face3D(
                pts = listOf(
                    rotTrunk(Vec3(-0.84f, 0.84f, -2.28f)), rotTrunk(Vec3(-0.62f, 0.84f, -2.31f)),
                    rotTrunk(Vec3(-0.62f, 0.90f, -2.31f)), rotTrunk(Vec3(-0.84f, 0.90f, -2.28f))
                ),
                baseColor = Color(0xFFF59E0B), unlit = true, doubleSided = true
            )
        )
    }
    if (turnRight) {
        faces.add(
            Face3D(
                pts = listOf(
                    rotTrunk(Vec3(0.62f, 0.84f, -2.31f)), rotTrunk(Vec3(0.84f, 0.84f, -2.28f)),
                    rotTrunk(Vec3(0.84f, 0.90f, -2.28f)), rotTrunk(Vec3(0.62f, 0.90f, -2.31f))
                ),
                baseColor = Color(0xFFF59E0B), unlit = true, doubleSided = true
            )
        )
    }

    // =========================================================================
    // 6. 四条 14 边圆柱五辐合金轮毂（前轮随方向盘转向，四轮随车速滚动）
    // =========================================================================
    val wheelPos = listOf(
        Triple(-0.92f, 0.38f, 1.48f),
        Triple(0.92f, 0.38f, 1.48f),
        Triple(-0.92f, 0.38f, -1.48f),
        Triple(0.92f, 0.38f, -1.48f)
    )
    wheelPos.forEachIndexed { idx, (wx, wy, wz) ->
        addSculptedWheel(
            out = faces,
            wx = wx,
            wy = wy,
            wz = wz,
            radius = 0.38f,
            width = 0.26f,
            steer = if (idx < 2) steerRad else 0f,
            spin = wheelSpin
        )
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
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) activeColor.copy(alpha = 0.90f) else Color(0xB80F172A))
            .border(1.dp, if (active) activeColor else Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .noRippleClickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFD6E2F5),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * 车控页顶部：车外 / 车内温度小胶囊（独立保留，供 ControlScreen 调用）
 */
@Composable
fun CabinTempChip(
    isOutdoor: Boolean,
    tempC: Float?,
    bgCard: Color,
    border: Color,
    textSecondary: Color
) {
    val label = if (isOutdoor) "车外" else "车内"
    val valueText = tempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--°C"
    val tint = if (isOutdoor) Color(0xFF38BDF8) else Color(0xFFFB923C)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgCard)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(13.dp)) {
            val w = size.width
            val h = size.height
            if (isOutdoor) {
                drawCircle(tint, radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.5f))
                for (i in 0 until 6) {
                    val a = i * (PI / 3.0)
                    val sx = w * 0.5f + cos(a).toFloat() * w * 0.30f
                    val sy = h * 0.5f + sin(a).toFloat() * h * 0.30f
                    val ex = w * 0.5f + cos(a).toFloat() * w * 0.45f
                    val ey = h * 0.5f + sin(a).toFloat() * h * 0.45f
                    drawLine(tint, Offset(sx, sy), Offset(ex, ey), strokeWidth = 1.4f, cap = StrokeCap.Round)
                }
            } else {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.36f, h * 0.14f),
                    size = Size(w * 0.28f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = Stroke(width = 1.5f)
                )
                drawCircle(tint, radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.74f))
            }
        }
        Text(
            text = "$label $valueText",
            color = textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
