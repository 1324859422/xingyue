package com.xingyuel.cockpit.cluster

import android.content.Context
import android.os.IBinder
import android.os.Parcel

/**
 * 2021款 吉利星越L / ECARX DIM 主驾仪表飞屏通道（实车 probe_report.txt 适配版）
 *
 * 实车探测结果：
 * - DimNaviService: 未找到
 * - dimprotocol [ecarx.dimprotocol.IDIMProtocolService]: 已找到（tx12=setNaviMode, tx13=getNaviMode）
 * - com.ecarx.xui.adaptapi.diminteraction.DimInteraction: 已加载
 *   - setPresentationToDimSwitch(int, String, String, boolean)
 *   - getDimMenuInteraction().switchNaviMode(int)
 */
object GeelyDimProjection {
    private const val SVC_DIM_PROTOCOL = "dimprotocol"
    private const val DESC_DIM_PROTOCOL = "ecarx.dimprotocol.IDIMProtocolService"
    private const val TX_DIM_PROTOCOL_SET_NAVI_MODE = 12
    private const val TX_DIM_PROTOCOL_GET_NAVI_MODE = 13

    private const val SVC_DIM_NAVI = "DimNaviService"
    private const val DESC_DIM_NAVI = "ecarx.dimprotocol.custom.service.IDimNaviService"
    private const val TX_NAVI_SWITCH = 9
    private const val TX_NAVI_STATUS = 10

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var lastChannel: String = ""
        private set

    private fun getNamedBinder(serviceName: String): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, serviceName) as? IBinder
    } catch (_: Throwable) {
        null
    }

    fun isAvailable(): Boolean =
        getNamedBinder(SVC_DIM_PROTOCOL) != null ||
            getNamedBinder("ecarx_multidisplay") != null ||
            getNamedBinder(SVC_DIM_NAVI) != null ||
            runCatching { Class.forName("com.ecarx.xui.adaptapi.diminteraction.DimInteraction"); true }.getOrDefault(false)

    private fun tryDimInteraction(context: Context?, on: Boolean): Boolean {
        if (context == null) return false
        return try {
            val dimCls = Class.forName("com.ecarx.xui.adaptapi.diminteraction.DimInteraction")
            val dim = dimCls.getMethod("create", Context::class.java).invoke(null, context.applicationContext)
                ?: return false
            var ok = false
            // 1. 尝试官方 setPresentationToDimSwitch(int type, String pkg, String tag, boolean show)
            runCatching {
                val m = dimCls.getMethod(
                    "setPresentationToDimSwitch",
                    Int::class.javaPrimitiveType,
                    String::class.java,
                    String::class.java,
                    Boolean::class.javaPrimitiveType
                )
                m.invoke(dim, 1, context.packageName, "BinzCockpit", on)
                ok = true
                lastChannel = "DimInteraction.setPresentationToDimSwitch"
            }
            // 2. 尝试 getDimMenuInteraction().switchNaviMode(int)（1=全屏飞屏, 0=常规）
            runCatching {
                val menu = dimCls.getMethod("getDimMenuInteraction").invoke(dim)
                if (menu != null) {
                    val res = menu.javaClass.getMethod("switchNaviMode", Int::class.javaPrimitiveType)
                        .invoke(menu, if (on) 1 else 0)
                    if (res == true) {
                        ok = true
                        if (lastChannel.isBlank()) lastChannel = "DimMenuInteraction.switchNaviMode"
                    }
                }
            }
            if (ok) lastError = ""
            ok
        } catch (t: Throwable) {
            lastError = "DimInteraction 异常: ${t.javaClass.simpleName}: ${t.message}"
            false
        }
    }

    private fun tryDimProtocolBinder(on: Boolean): Boolean {
        val binder = getNamedBinder(SVC_DIM_PROTOCOL) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_DIM_PROTOCOL)
            data.writeInt(if (on) 1 else 0)
            val handled = binder.transact(TX_DIM_PROTOCOL_SET_NAVI_MODE, data, reply, 0)
            if (!handled) {
                lastError = "dimprotocol tx12 返回 false"
                return false
            }
            reply.readException()
            lastError = ""
            lastChannel = "dimprotocol.setNaviMode"
            true
        } catch (t: Throwable) {
            lastError = "dimprotocol tx12 失败: ${t.javaClass.simpleName}: ${t.message}"
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun tryDimNaviBinder(on: Boolean): Boolean {
        val binder = getNamedBinder(SVC_DIM_NAVI) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_DIM_NAVI)
            data.writeInt(if (on) 1 else 0)
            val handled = binder.transact(TX_NAVI_SWITCH, data, reply, 0)
            if (!handled) {
                lastError = "DimNaviService tx9 返回 false"
                return false
            }
            reply.readException()
            lastError = ""
            lastChannel = "DimNaviService.tx9"
            true
        } catch (t: Throwable) {
            lastError = "DimNaviService tx9 失败: ${t.javaClass.simpleName}: ${t.message}"
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun getStatus(): Boolean? {
        // 优先读 dimprotocol.getNaviMode (tx13)
        getNamedBinder(SVC_DIM_PROTOCOL)?.let { binder ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(DESC_DIM_PROTOCOL)
                if (binder.transact(TX_DIM_PROTOCOL_GET_NAVI_MODE, data, reply, 0)) {
                    reply.readException()
                    return reply.readInt() != 0
                }
            } catch (_: Throwable) {
            } finally {
                reply.recycle()
                data.recycle()
            }
        }
        // 兜底 DimNaviService
        val binder = getNamedBinder(SVC_DIM_NAVI) ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_DIM_NAVI)
            if (!binder.transact(TX_NAVI_STATUS, data, reply, 0)) return null
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setProjection(on: Boolean, context: Context? = null): Boolean {
        lastChannel = ""
        val errs = mutableListOf<String>()
        if (tryDimInteraction(context, on)) return true
        if (lastError.isNotBlank()) errs.add(lastError)

        if (tryDimProtocolBinder(on)) return true
        if (lastError.isNotBlank()) errs.add(lastError)

        if (tryDimNaviBinder(on)) return true
        if (lastError.isNotBlank()) errs.add(lastError)

        lastError = if (errs.isEmpty()) "未找到可用 DIM 飞屏通道" else errs.joinToString("；")
        return false
    }

    fun diagnose(): String {
        val sb = StringBuilder()
        sb.appendLine("【DIM 飞屏通道诊断（2021 星越L 适配）】")
        sb.appendLine("• dimprotocol: ${if (getNamedBinder(SVC_DIM_PROTOCOL) != null) "在线" else "未找到"}")
        sb.appendLine("• ecarx_multidisplay: ${if (getNamedBinder("ecarx_multidisplay") != null) "在线" else "未找到"}")
        sb.appendLine("• DimNaviService: ${if (getNamedBinder(SVC_DIM_NAVI) != null) "在线" else "未找到"}")
        val mode = getStatus()
        sb.appendLine("• 当前 NaviMode: ${mode?.let { if (it) "开启(1)" else "关闭(0)" } ?: "未读取到"}")
        return sb.toString().trim()
    }
}
