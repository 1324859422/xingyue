package com.xingyuel.cockpit.cluster

import android.os.IBinder
import android.os.Parcel

/**
 * 吉利星越L / ECARX DIM 主驾仪表飞屏通道开关
 * 参考开源项目 DiPlay-GeeLy 实现：向系统服务 DimNaviService 发送
 * notifyDimProjectScreenSwitch(1/0) 指令，让主驾仪表盘把 Android Display #2
 * 切到前台全屏显示（否则会被原厂蓝色智驾图层挡在后面，只露出右侧小框）。
 */
object GeelyDimProjection {
    private const val SERVICE = "DimNaviService"
    private const val DESCRIPTOR = "ecarx.dimprotocol.custom.service.IDimNaviService"
    private const val NOTIFY_PROJECT_SCREEN_SWITCH = 9
    private const val GET_PROJECT_SCREEN_STATUS = 10

    private fun getBinder(): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, SERVICE) as? IBinder
    } catch (_: Throwable) {
        null
    }

    fun isAvailable(): Boolean = getBinder() != null

    fun getStatus(): Boolean? {
        val binder = getBinder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            binder.transact(GET_PROJECT_SCREEN_STATUS, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setProjection(on: Boolean): Boolean {
        val binder = getBinder() ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(if (on) 1 else 0)
            binder.transact(NOTIFY_PROJECT_SCREEN_SWITCH, data, reply, 0)
            reply.readException()
            true
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
