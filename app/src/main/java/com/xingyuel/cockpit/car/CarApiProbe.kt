package com.xingyuel.cockpit.car

import android.content.Context
import android.os.IBinder
import java.io.File
import java.lang.reflect.Modifier

data class UnifiedProbeReport(
    val clusterTab: String,
    val gearDoorTab: String,
    val tpmsSensorTab: String,
    val adbTab: String,
    val savedPath: String
)

/**
 * 2021款星越L（KX11 / ECARX Android 9）统一反射探测与实车校准工具（V12.5）
 * 纯只读反射车机系统自带的 ECARX / OneOS / Framework 类，不修改任何系统状态：
 * 1. 飞屏与多屏接口（IDIMProtocolService / IEcarxMultidisplay / DimInteraction）
 * 2. 挡位与四门/尾箱/引擎盖常量 + 实时原始十六进制读数
 * 3. 胎压/胎温及全车传感器常量（ISensor / IBcm / IVehicle / ITpms）
 */
object CarApiProbe {

    private fun getServiceBinder(name: String): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, name) as? IBinder
    } catch (_: Throwable) {
        null
    }

    private fun dumpClassMethodsAndTx(className: String, maxMethods: Int = 40): String {
        val cls = runCatching { Class.forName(className) }.getOrNull()
            ?: return "• $className: 未加载\n"
        val sb = StringBuilder()
        sb.appendLine("【$className】")

        // 1. TRANSACTION_* 常量
        val txFields = cls.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && (it.name.startsWith("TRANSACTION_") || it.name.contains("DESCRIPTOR")) }
            .sortedBy { it.name }
        if (txFields.isNotEmpty()) {
            txFields.take(40).forEach { f ->
                val v = runCatching {
                    f.isAccessible = true
                    f.get(null)
                }.getOrNull()
                sb.appendLine("  ${f.name} = $v")
            }
        }

        // 2. 方法签名
        val methods = cls.declaredMethods
            .filter { !it.isSynthetic && !it.name.startsWith("access$") && it.name != "asInterface" && it.name != "asBinder" && it.name != "onTransact" }
            .sortedBy { it.name }
        if (methods.isNotEmpty()) {
            methods.take(maxMethods).forEach { m ->
                val params = m.parameterTypes.joinToString(",") { it.simpleName }
                sb.appendLine("  ${m.name}($params) -> ${m.returnType.simpleName}")
            }
            if (methods.size > maxMethods) {
                sb.appendLine("  ... 共 ${methods.size} 个方法")
            }
        }
        return sb.toString()
    }

    private fun dumpStaticIntConstants(className: String, keywords: List<String>, maxItems: Int = 55): String {
        val cls = runCatching { Class.forName(className) }.getOrNull()
            ?: return "• $className: 未加载\n"
        val sb = StringBuilder()
        val matched = cls.fields
            .filter { Modifier.isStatic(it.modifiers) && (it.type == Int::class.javaPrimitiveType || it.type == Int::class.java) }
            .filter { f ->
                val u = f.name.uppercase()
                keywords.isEmpty() || keywords.any { kw -> u.contains(kw) }
            }
            .sortedBy { it.name }
        sb.appendLine("【$className】（命中 ${matched.size} 项）")
        if (matched.isEmpty()) {
            sb.appendLine("  (无匹配常量)")
            return sb.toString()
        }
        matched.take(maxItems).forEach { f ->
            val v = runCatching { f.getInt(null) }.getOrNull()
            val hex = v?.let { "0x${Integer.toHexString(it).uppercase()}" } ?: "?"
            sb.appendLine("  ${f.name} = $hex ($v)")
        }
        if (matched.size > maxItems) {
            sb.appendLine("  ... 其余 ${matched.size - maxItems} 项已写入报告文件")
        }
        return sb.toString()
    }

    fun probeClusterSection(): String {
        val sb = StringBuilder()
        sb.appendLine("【系统飞屏服务在线检查】")
        listOf("dimprotocol", "ecarx_multidisplay", "DimNaviService").forEach { name ->
            val b = getServiceBinder(name)
            val desc = b?.let { runCatching { it.interfaceDescriptor }.getOrDefault("?") }
            sb.appendLine("• $name: ${if (b != null) "已找到 [$desc]" else "未找到"}")
        }
        sb.appendLine()
        sb.append(dumpClassMethodsAndTx("ecarx.dimprotocol.IDIMProtocolService\$Stub"))
        sb.append(dumpClassMethodsAndTx("ecarx.dimprotocol.IDIMProtocolService"))
        sb.append(dumpClassMethodsAndTx("ecarx.multidisplay.IEcarxMultidisplay\$Stub"))
        sb.append(dumpClassMethodsAndTx("ecarx.multidisplay.IEcarxMultidisplay"))
        sb.append(dumpClassMethodsAndTx("com.ecarx.xui.adaptapi.diminteraction.DimInteraction"))
        sb.append(dumpClassMethodsAndTx("com.ecarx.xui.adaptapi.diminteraction.INaviInteraction"))
        sb.append(dumpClassMethodsAndTx("com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction"))
        return sb.toString().trim()
    }

    fun readLiveGearDoorSnapshot(bridge: VehicleBridge): String {
        val sb = StringBuilder()
        sb.appendLine("【实时挡位 / 门控原始值（切换挡位或开关门后点刷新）】")
        sb.appendLine(bridge.readLiveGearAndDoorRaw())
        return sb.toString().trim()
    }

    fun probeGearDoorSection(bridge: VehicleBridge): String {
        val sb = StringBuilder()
        sb.appendLine(readLiveGearDoorSnapshot(bridge))
        sb.appendLine()
        val kw = listOf("GEAR", "DOOR", "TRUNK", "HOOD", "TAILGATE", "BONNET", "SEAT", "OCCUP", "BELT")
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.sensor.ISensorEvent", kw))
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.vehicle.IBcm", kw))
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.vehicle.IVehicle", kw))
        sb.append(dumpStaticIntConstants("com.geely.os.car.GlyCarPropertyIds", kw))
        return sb.toString().trim()
    }

    fun probeTpmsSensorSection(): String {
        val sb = StringBuilder()
        val kw = listOf("TIRE", "TPMS", "PRESSURE", "WHEEL", "STEER", "SPEED", "GEAR", "DOOR", "TEMP")
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.sensor.ISensor", kw))
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.vehicle.IVehicle", listOf("TIRE", "TPMS", "PRESSURE", "WHEEL")))
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.vehicle.IBcm", listOf("TIRE", "TPMS", "PRESSURE", "WHEEL")))
        sb.append(dumpStaticIntConstants("com.geely.os.car.GlyCarPropertyIds", listOf("TIRE", "TPMS", "PRESSURE", "WHEEL")))
        return sb.toString().trim()
    }

    fun saveFullReport(context: Context, reportText: String): String {
        val dirs = listOfNotNull(
            File("/sdcard/XingyueL"),
            runCatching { context.getExternalFilesDir(null) }.getOrNull(),
            context.filesDir
        )
        for (d in dirs) {
            val ok = runCatching {
                if (!d.exists()) d.mkdirs()
                val f = File(d, "probe_report.txt")
                f.writeText(reportText, Charsets.UTF_8)
                f.absolutePath
            }.getOrNull()
            if (ok != null) return ok
        }
        return ""
    }
}
