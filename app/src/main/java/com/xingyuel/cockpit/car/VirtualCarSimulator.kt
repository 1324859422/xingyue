package com.xingyuel.cockpit.car

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.sin

enum class SimScenario(val label: String, val desc: String) {
    PARKED_NO_DATA("熄火空包", "转速0/车速0/P挡，模拟未点火无油量胎压"),
    AUTO_DRIVE("自动试驾", "平滑加减速/油门/刹车/方向盘 10Hz 联调"),
    STRESS_EDGE("边界压测", "注入临界值/0/NaN，验证手机防闪退"),
    MANUAL("手动遥控", "自由拖动滑条与开关副驾门")
}

data class VirtualSimState(
    val enabled: Boolean = false,
    val scenario: SimScenario = SimScenario.AUTO_DRIVE,
    val emptyFuel: Boolean = false,
    val emptyTpms: Boolean = true,
    val speedKmh: Int = 42,
    val rpm: Int = 1850,
    val accelPct: Float = 28f,
    val brakePct: Float = 0f,
    val steeringDeg: Float = 0f,
    val fuelPct: Float = 62f,
    val gear: String = "D",
    val doorFrOpen: Boolean = false,
    val doorFlOpen: Boolean = false,
    val trunkOpen: Boolean = false
)

/**
 * V16.83 虚拟车机模拟器（双机联调专用）：
 * 仅在未连接实车 VHAL 时生效，供 A 手机（选车机端）向 B 手机（选手机端）推送真实感/边界测试数据。
 */
object VirtualCarSimulator {
    private val _state = MutableStateFlow(VirtualSimState())
    val state: StateFlow<VirtualSimState> = _state.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
    }

    fun selectScenario(scenario: SimScenario) {
        _state.update { it.copy(scenario = scenario, enabled = true) }
    }

    fun update(block: (VirtualSimState) -> VirtualSimState) {
        _state.update(block)
    }

    fun applyTo(base: VehicleSnapshot, tick: Int): VehicleSnapshot {
        val st = _state.value
        return when (st.scenario) {
            SimScenario.PARKED_NO_DATA -> {
                base.copy(
                    ecarxAvailable = true,
                    statusMessage = "模拟车机 · 熄火待机（空包）",
                    speedKmh = 0,
                    rpm = 0,
                    gear = "P",
                    steeringAngleRaw = 0f,
                    accelPercent = 0f,
                    brakePercent = 0f,
                    fuelPercent = if (st.emptyFuel) 0f else st.fuelPct,
                    fuelLiters = if (st.emptyFuel) 0f else (st.fuelPct / 100f * 55f),
                    rangeKm = if (st.emptyFuel) null else (st.fuelPct * 6.5f).toInt(),
                    avgFuelL100 = if (st.emptyFuel) null else 8.2f,
                    oilLevelPct = if (st.emptyFuel) null else 92,
                    tpmsIsLive = !st.emptyTpms,
                    tpmsFlBar = if (st.emptyTpms) null else 2.4f,
                    tpmsFrBar = if (st.emptyTpms) null else 2.4f,
                    tpmsRlBar = if (st.emptyTpms) null else 2.3f,
                    tpmsRrBar = if (st.emptyTpms) null else 2.3f,
                    doorFrOpen = st.doorFrOpen,
                    doorFlOpen = st.doorFlOpen,
                    trunkOpen = st.trunkOpen,
                    doorOpen = st.doorFrOpen || st.doorFlOpen || st.trunkOpen
                )
            }

            SimScenario.AUTO_DRIVE -> {
                val rad = tick * 0.14
                val wave = ((sin(rad) + 1.0) * 0.5).toFloat() // 0..1
                val speed = (wave * 92f).toInt()
                val accel = if (sin(rad + 0.35) > 0) (wave * 68f).coerceIn(0f, 100f) else 0f
                val brake = if (accel == 0f && speed > 5) ((1f - wave) * 42f).coerceIn(0f, 100f) else 0f
                val rpm = (780 + speed * 32 + (accel * 18f).toInt()).coerceIn(750, 6200)
                val steer = (sin(tick * 0.11) * 180.0).toFloat()
                val fuel = if (st.emptyFuel) 0f else (st.fuelPct - (tick % 600) * 0.01f).coerceIn(5f, 100f)
                base.copy(
                    ecarxAvailable = true,
                    statusMessage = "模拟车机 · 自动试驾中",
                    speedKmh = speed,
                    rpm = rpm,
                    gear = if (speed == 0) "P" else "D",
                    steeringAngleRaw = steer,
                    accelPercent = accel,
                    brakePercent = brake,
                    fuelPercent = fuel,
                    fuelLiters = if (st.emptyFuel) 0f else (fuel / 100f * 55f),
                    rangeKm = if (st.emptyFuel) null else (fuel * 6.8f).toInt(),
                    avgFuelL100 = if (st.emptyFuel) null else 7.9f,
                    oilLevelPct = if (st.emptyFuel) null else 95,
                    tpmsIsLive = !st.emptyTpms,
                    tpmsFlBar = if (st.emptyTpms) null else 2.4f,
                    tpmsFrBar = if (st.emptyTpms) null else 2.4f,
                    tpmsRlBar = if (st.emptyTpms) null else 2.3f,
                    tpmsRrBar = if (st.emptyTpms) null else 2.3f,
                    ambientTempC = 21.5f,
                    indoorTempC = 22.0f,
                    coolantC = 88,
                    voltage = 13.8f,
                    doorFrOpen = st.doorFrOpen,
                    doorFlOpen = st.doorFlOpen,
                    trunkOpen = st.trunkOpen,
                    doorOpen = st.doorFrOpen || st.doorFlOpen || st.trunkOpen
                )
            }

            SimScenario.STRESS_EDGE -> {
                val mode = tick % 4
                base.copy(
                    ecarxAvailable = true,
                    statusMessage = "模拟车机 · 边界压测 #$mode",
                    speedKmh = when (mode) { 0 -> 0; 1 -> 220; 2 -> 88; else -> 12 },
                    rpm = when (mode) { 0 -> 0; 1 -> 6800; 2 -> 3200; else -> 800 },
                    gear = when (mode) { 0 -> "P"; 1 -> "D"; 2 -> "R"; else -> "N" },
                    steeringAngleRaw = when (mode) { 0 -> Float.NaN; 1 -> 540f; 2 -> -540f; else -> 0f },
                    accelPercent = when (mode) { 0 -> Float.NaN; 1 -> 100f; 2 -> 0f; else -> 45f },
                    brakePercent = when (mode) { 0 -> 100f; 1 -> Float.POSITIVE_INFINITY; 2 -> 0f; else -> 20f },
                    fuelPercent = when (mode) { 0 -> Float.NaN; 1 -> 0f; 2 -> 100f; else -> st.fuelPct },
                    fuelLiters = when (mode) { 0 -> Float.NaN; 1 -> 0f; 2 -> 55f; else -> st.fuelPct * 0.55f },
                    rangeKm = when (mode) { 0 -> null; 1 -> -1; 2 -> 680; else -> 0 },
                    avgFuelL100 = when (mode) { 0 -> Float.NaN; 1 -> 0f; 2 -> 9.8f; else -> null },
                    oilLevelPct = if (mode == 0) null else 90,
                    tpmsIsLive = mode != 0 && !st.emptyTpms,
                    tpmsFlBar = if (mode == 0) Float.NaN else 2.4f,
                    tpmsFrBar = if (mode == 0) null else 2.4f,
                    tpmsRlBar = if (mode == 0) null else 2.3f,
                    tpmsRrBar = if (mode == 0) null else 2.3f,
                    doorFrOpen = st.doorFrOpen,
                    doorFlOpen = st.doorFlOpen,
                    trunkOpen = st.trunkOpen,
                    doorOpen = st.doorFrOpen || st.doorFlOpen || st.trunkOpen
                )
            }

            SimScenario.MANUAL -> {
                val fuel = if (st.emptyFuel) 0f else st.fuelPct.coerceIn(0f, 100f)
                base.copy(
                    ecarxAvailable = true,
                    statusMessage = "模拟车机 · 手动遥控",
                    speedKmh = st.speedKmh.coerceIn(0, 260),
                    rpm = st.rpm.coerceIn(0, 8000),
                    gear = st.gear,
                    steeringAngleRaw = st.steeringDeg.coerceIn(-540f, 540f),
                    accelPercent = st.accelPct.coerceIn(0f, 100f),
                    brakePercent = st.brakePct.coerceIn(0f, 100f),
                    fuelPercent = fuel,
                    fuelLiters = if (st.emptyFuel) 0f else (fuel / 100f * 55f),
                    rangeKm = if (st.emptyFuel) null else (fuel * 6.5f).toInt(),
                    avgFuelL100 = if (st.emptyFuel) null else 8.1f,
                    oilLevelPct = if (st.emptyFuel) null else 94,
                    tpmsIsLive = !st.emptyTpms,
                    tpmsFlBar = if (st.emptyTpms) null else 2.4f,
                    tpmsFrBar = if (st.emptyTpms) null else 2.4f,
                    tpmsRlBar = if (st.emptyTpms) null else 2.3f,
                    tpmsRrBar = if (st.emptyTpms) null else 2.3f,
                    ambientTempC = 20.0f,
                    indoorTempC = 22.0f,
                    coolantC = 86,
                    voltage = 12.6f,
                    doorFrOpen = st.doorFrOpen,
                    doorFlOpen = st.doorFlOpen,
                    trunkOpen = st.trunkOpen,
                    doorOpen = st.doorFrOpen || st.doorFlOpen || st.trunkOpen
                )
            }
        }
    }
}
