package com.xingyuel.cockpit.car

import android.content.Context
import com.geely.os.car.GlyCar
import com.geely.os.car.IGlyCar

data class VehicleSnapshot(
    val ecarxAvailable: Boolean = false,
    val statusMessage: String = "模拟模式（未检测到原厂 ECARX 服务）",
    val speedKmh: Int = 0,
    val rpm: Int = 820,
    val voltage: Float = 12.6f,
    val coolantC: Int = 86,
    val fuelPercent: Float = 68f,
    val fuelLiters: Float = 42.2f,
    val gear: String = "P",
    val driverSeatHeat: Int = 0,
    val passengerSeatHeat: Int = 0,
    val driverSeatVent: Int = 0,
    val passengerSeatVent: Int = 0,
    val driverSeatMemory: Int = 0,
    val passengerSeatMemory: Int = 0,
    val steeringHeat: Int = 0,
    val recirculationOn: Boolean = false,
    val rearDefrostOn: Boolean = false,
    val hdcOn: Boolean = false,
    val wiperServiceOn: Boolean = false,
    val trunkOpen: Boolean = false
)

/**
 * 车控桥接层：优先尝试连接亿咖通 GlyCar API，连不上（如手机/模拟器/无系统权限）时自动降级为模拟数据，绝不闪退。
 */
class VehicleBridge(private val context: Context) {
    private var glyCar: IGlyCar? = null
    var isConnected: Boolean = false
        private set

    fun tryConnect(): Boolean {
        return try {
            val car = GlyCar.get(context.applicationContext)
            glyCar = car
            isConnected = car != null && car.isConnected
            isConnected
        } catch (_: Throwable) {
            glyCar = null
            isConnected = false
            false
        }
    }

    fun readFuel(fallbackPercent: Float = 68f): Pair<Float, Float> {
        val car = glyCar ?: return fallbackPercent to CarProperties.fuelLiters(0f, fallbackPercent)
        return try {
            val pct = car.getSensorValue(CarProperties.SENSOR_FUEL_PERCENTAGE)
            val litersRaw = car.getSensorValue(CarProperties.SENSOR_FUEL_LEVEL)
            val tankCap = car.getFuelTankCapacityLiters()
            val safePct = if (pct > 0f) pct else fallbackPercent
            val liters = CarProperties.fuelLiters(litersRaw, safePct, tankCap)
            safePct to liters
        } catch (_: Throwable) {
            fallbackPercent to CarProperties.fuelLiters(0f, fallbackPercent)
        }
    }

    fun setSeatLevel(propertyBase: Int, areaId: Int, level: Int): Boolean {
        val car = glyCar ?: return false
        return try {
            val encoded = CarProperties.encodeSeatLevel(propertyBase, level)
            if (areaId == 0) car.setIntProperty(propertyBase, encoded)
            else car.setIntProperty(propertyBase, areaId, encoded)
        } catch (_: Throwable) {
            false
        }
    }

    fun setSeatMemory(areaId: Int, index: Int): Boolean {
        val car = glyCar ?: return false
        return try {
            car.setIntProperty(CarProperties.SEAT_POSITION_RESTORE, areaId, CarProperties.seatProfileValue(index))
        } catch (_: Throwable) {
            false
        }
    }

    fun setToggle(propertyId: Int, areaId: Int, value: Int): Boolean {
        val car = glyCar ?: return false
        return try {
            if (areaId == 0) car.setIntProperty(propertyId, value)
            else car.setIntProperty(propertyId, areaId, value)
        } catch (_: Throwable) {
            false
        }
    }

    fun release() {
        glyCar = null
        isConnected = false
    }
}
