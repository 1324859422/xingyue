package com.xingyuel.cockpit.cluster

import android.os.IBinder
import android.os.Parcel

/**
 * 吉利星越L / ECARX DIM 主驾仪表飞屏通道开关（V12.3 严格校验版）
 * - 校验 binder.transact() 布尔返回值（避免服务未处理该事务码却误报成功）
 * - diagnose() 记录开启前/后 tx10 状态回读，精准判断开关是否真正生效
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

    private fun getNamedBinder(serviceName: String): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, serviceName) as? IBinder
    } catch (_: Throwable) {
        null
    }

    fun isAvailable(): Boolean =
        getNamedBinder("dimprotocol") != null ||
            getNamedBinder("ecarx_multidisplay") != null ||
            getBinder() != null

    fun getStatus(): Boolean? {
        val binder = getBinder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            val handled = binder.transact(GET_PROJECT_SCREEN_STATUS, data, reply, 0)
            if (!handled) {
                lastError = "tx10 返回 false（服务未处理）"
                return null
            }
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
            val handled = binder.transact(NOTIFY_PROJECT_SCREEN_SWITCH, data, reply, 0)
            if (!handled) {
                lastError = "tx9 返回 false（服务未处理）"
                return false
            }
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
        val before = getStatus()
        sb.appendLine("• 开启前(tx10): ${before?.let { if (it) "开" else "关" } ?: "读取失败 ($lastError)"}")
        val ok = setProjection(true)
        sb.appendLine("• 调用开启(tx9): ${if (ok) "已受理" else "失败 ($lastError)"}")
        val after = getStatus()
        sb.appendLine("• 开启后(tx10): ${after?.let { if (it) "开" else "关" } ?: "读取失败 ($lastError)"}")
        return sb.toString().trim()
    }
}
