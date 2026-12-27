package com.xingyuel.cockpit.cluster

import android.os.IBinder
import android.os.Parcel

/**
 * 吉利星越L / ECARX DIM 主驾仪表飞屏通道开关（V12.2 诊断增强版）
 * 参考开源项目 DiPlay：向系统服务 DimNaviService 发送
 * notifyDimProjectScreenSwitch(1/0) 指令（事务码 9），让主驾仪表盘把 Android Display #2
 * 切到前台全屏显示（否则会被原厂蓝色智驾图层挡在后面，只露出右侧放歌小框）。
 */
object GeelyDimProjection {
    private const val SERVICE = "DimNaviService"
    private const val DESCRIPTOR = "ecarx.dimprotocol.custom.service.IDimNaviService"
    private const val NOTIFY_PROJECT_SCREEN_SWITCH = 9
    private const val GET_PROJECT_SCREEN_STATUS = 10

    @Volatile
    var lastError: String = ""
        private set

    private fun getBinder(): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, SERVICE) as? IBinder
    } catch (t: Throwable) {
        lastError = "ServiceManager 异常: ${t.javaClass.simpleName}: ${t.message}"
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
            val v = reply.readInt() != 0
            lastError = ""
            v
        } catch (t: Throwable) {
            lastError = "tx10 失败: ${t.javaClass.simpleName}: ${t.message}"
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setProjection(on: Boolean): Boolean {
        val binder = getBinder()
        if (binder == null) {
            if (lastError.isBlank()) lastError = "未找到系统服务 $SERVICE"
            return false
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(if (on) 1 else 0)
            binder.transact(NOTIFY_PROJECT_SCREEN_SWITCH, data, reply, 0)
            reply.readException()
            lastError = ""
            true
        } catch (t: Throwable) {
            lastError = "tx9 失败: ${t.javaClass.simpleName}: ${t.message}"
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun diagnose(): String {
        val sb = StringBuilder()
        val binder = getBinder()
        sb.appendLine("【DIM 飞屏通道诊断】")
        if (binder == null) {
            sb.appendLine("• $SERVICE: 未找到")
            if (lastError.isNotBlank()) sb.appendLine("• 原因: $lastError")
            return sb.toString().trim()
        }
        val desc = runCatching { binder.interfaceDescriptor }.getOrDefault("unknown")
        sb.appendLine("• $SERVICE: 已找到")
        sb.appendLine("• 实际接口: $desc")
        val status = getStatus()
        sb.appendLine("• 当前开关(tx10): ${status?.let { if (it) "开" else "关" } ?: "读取失败 ($lastError)"}")
        val ok = setProjection(true)
        sb.appendLine("• 尝试开启(tx9): ${if (ok) "成功" else "失败 ($lastError)"}")
        return sb.toString().trim()
    }
}
