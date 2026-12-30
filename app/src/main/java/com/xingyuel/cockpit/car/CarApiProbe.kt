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
        val tpmsKw = listOf("TIRE", "TPMS", "PRESSURE", "WHEEL", "TYRE", "BAR", "KPA", "PSI")
        sb.appendLine("【AAOS 胎压常量扫描】")
        sb.append(dumpStaticIntConstants("android.car.VehiclePropertyIds", tpmsKw))
        sb.appendLine("【ECARX 全包胎压深度扫描】")
        listOf(
            "com.ecarx.xui.adaptapi.car.sensor.ISensor",
            "com.ecarx.xui.adaptapi.car.vehicle.IVehicle",
            "com.ecarx.xui.adaptapi.car.vehicle.IBcm",
            "com.ecarx.xui.adaptapi.car.vehicle.IWarning",
            "com.ecarx.xui.adaptapi.car.vehicle.ICarInfo",
            "com.ecarx.xui.adaptapi.car.diagnostics.IDiagnosticMonitor",
            "com.ecarx.xui.adaptapi.car.diagnostics.IDtcManager",
            "com.ecarx.xui.adaptapi.car.base.ICarFunction",
            "com.geely.os.car.GlyCarPropertyIds"
        ).forEach { clsName ->
            sb.append(dumpStaticIntConstants(clsName, tpmsKw))
        }
        sb.appendLine("【V14.5.1 扩展胎压/底盘/信息接口深度扫描】")
        val extraTpmsClasses = listOf(
            "com.ecarx.xui.adaptapi.car.sensor.ISensorEvent",
            "com.ecarx.xui.adaptapi.car.vehicle.ISafety",
            "com.ecarx.xui.adaptapi.car.vehicle.ISetting",
            "com.ecarx.xui.adaptapi.car.vehicle.IDriveMode",
            "com.ecarx.xui.adaptapi.car.vehicle.IAdas",
            "com.ecarx.xui.adaptapi.car.vehicle.IParking",
            "com.ecarx.xui.adaptapi.car.vehicle.IHybrid",
            "com.ecarx.xui.adaptapi.car.vehicle.IInfo",
            "com.ecarx.xui.adaptapi.car.diagnostics.IDiagnostics",
            "com.ecarx.xui.adaptapi.car.ICarInfo",
            "com.ecarx.xui.adaptapi.car.privateservice.IPrivateService",
            "com.ecarx.xui.adaptapi.car.vehicle.ISystem",
            "com.geely.os.car.GlyCar",
            "com.geely.os.car.GlyCarInfo",
            "android.car.hardware.CarSensorManager",
            "android.car.hardware.CarInfoManager"
        )
        extraTpmsClasses.forEach { clsName ->
            runCatching {
                val cls = Class.forName(clsName)
                val fields = cls.fields
                    .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    .filter { f -> tpmsKw.any { k -> f.name.contains(k, ignoreCase = true) } }
                    .sortedBy { it.name }
                val methods = cls.methods
                    .filter { m -> tpmsKw.any { k -> m.name.contains(k, ignoreCase = true) } }
                    .map { it.name }
                    .distinct()
                    .sorted()
                if (fields.isNotEmpty() || methods.isNotEmpty()) {
                    sb.appendLine("• $clsName")
                    fields.forEach { f ->
                        val v = runCatching { f.getInt(null) }.getOrNull()
                        if (v != null) sb.appendLine("  ${f.name} = 0x${Integer.toHexString(v)} ($v)")
                    }
                    if (methods.isNotEmpty()) {
                        sb.appendLine("  methods: ${methods.joinToString(", ")}")
                    }
                }
            }
        }
        sb.appendLine("【V14.5.1 DIM 飞屏模式枚举与方法扫描】")
        val dimClasses = listOf(
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction",
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction\$IDimMenuInteraction",
            "com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction",
            "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction",
            "com.ecarx.xui.adaptapi.diminteraction.IMediaInteraction",
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction\$NaviMode",
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction\$PresentationType",
            "ecarx.dimprotocol.IDIMProtocolService",
            "ecarx.dimprotocol.IDIMProtocolService\$Stub"
        )
        val dimKw = listOf("MODE", "NAVI", "DIM", "PRESENT", "CARD", "FULL", "SCREEN", "TYPE", "SWITCH")
        dimClasses.forEach { clsName ->
            runCatching {
                val cls = Class.forName(clsName)
                val fields = cls.fields
                    .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    .filter { f -> dimKw.any { k -> f.name.contains(k, ignoreCase = true) } }
                    .sortedBy { it.name }
                if (fields.isNotEmpty()) {
                    sb.appendLine("• $clsName (枚举)")
                    fields.take(45).forEach { f ->
                        val v = runCatching { f.getInt(null) }.getOrNull()
                        if (v != null) sb.appendLine("  ${f.name} = $v (0x${Integer.toHexString(v)})")
                    }
                }
                val methods = cls.declaredMethods
                    .filter { m -> dimKw.any { k -> m.name.contains(k, ignoreCase = true) } }
                    .map { "${it.name}(${it.parameterTypes.joinToString(",") { p -> p.simpleName }})" }
                    .distinct()
                    .sorted()
                if (methods.isNotEmpty()) {
                    sb.appendLine("• $clsName (方法)")
                    methods.take(30).forEach { sb.appendLine("  $it") }
                }
            }
        }
        sb.appendLine("【ISensor 常用传感器全量】")
        sb.append(dumpStaticIntConstants("com.ecarx.xui.adaptapi.car.sensor.ISensor", kw))
        return sb.toString().trim()
    }

    /** V13.0 扫描星越L ECARX 空调（IHvac）接口常量并自动存入带中文解释的数据字典 */
    fun probeHvacSection(context: Context): String {
        val sb = StringBuilder()
        sb.appendLine("【ECARX 空调（IHvac）接口探测与字典入库】")
        val kw = listOf("HVAC", "TEMP", "FAN", "POWER", "AUTO", "AC", "BLOW", "DEFROST", "CIRC", "SYNC", "DUAL", "ION", "PM25", "SEAT")
        val targets = listOf(
            "com.ecarx.xui.adaptapi.car.hvac.IHvac",
            "com.geely.os.car.GlyCarPropertyIds"
        )
        val discovered = mutableListOf<InterfaceDictEntry>()
        val nowStr = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date())
        targets.forEach { clsName ->
            runCatching {
                val cls = Class.forName(clsName)
                val fields = cls.fields
                    .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    .filter { f -> kw.any { k -> f.name.contains(k, ignoreCase = true) } }
                    .sortedBy { it.name }
                sb.appendLine("• $clsName（命中 ${fields.size} 项）")
                fields.take(60).forEach { f ->
                    val v = runCatching { f.getInt(null) }.getOrNull() ?: return@forEach
                    val hex = "0x" + Integer.toHexString(v)
                    val (zh, cat) = InterfaceDictionaryStore.inferZhMeaning(f.name)
                    sb.appendLine("  $hex | ${f.name} -> $zh")
                    discovered.add(
                        InterfaceDictEntry(
                            idHex = hex,
                            constName = f.name,
                            zhMeaning = zh,
                            category = cat,
                            latestValue = "已探测",
                            updatedAt = nowStr
                        )
                    )
                }
            }.onFailure {
                sb.appendLine("• $clsName: 当前设备未内置此系统类（请在星越L实车上点探测）")
            }
        }
        val added = InterfaceDictionaryStore.upsertDiscovered(context, discovered)
        sb.appendLine("已自动保存 ${discovered.size} 条接口解释到「接口中心 -> 已抓取数据字典」（本次新增 $added 条）")
        return sb.toString().trim()
    }


    /** V13.8.3 一键全量扫描星越L 空调/驾驶模式/遮阳帘/座椅/保养接口（过滤小枚举，优先保留 0x10xxxxxx+ 真实属性 ID） */
    fun probeFullVehicleInterfaces(context: Context): String {
        val sb = StringBuilder()
        sb.appendLine("【星越L 全量车控接口扫描（属性 ID >= 0x100000）】")
        val targetClasses = listOf(
            "com.ecarx.xui.adaptapi.car.hvac.IHvac",
            "com.ecarx.xui.adaptapi.car.vehicle.IVehicle",
            "com.ecarx.xui.adaptapi.car.vehicle.IBcm",
            "com.ecarx.xui.adaptapi.car.vehicle.IDriveMode",
            "com.ecarx.xui.adaptapi.car.vehicle.ISunroof",
            "com.ecarx.xui.adaptapi.car.vehicle.ISeat",
            "com.ecarx.xui.adaptapi.car.vehicle.IChassis",
            "com.ecarx.xui.adaptapi.car.vehicle.IMaintenance",
            "com.ecarx.xui.adaptapi.car.vehicle.IWarning"
        )
        val kw = listOf(
            "HVAC", "POWER", "AUTO", "SYNC", "DUAL", "TEMP", "FAN", "AC", "DEFROST", "CIRC",
            "ECO", "DRIVE_MODE", "DRIVING", "SUNSHADE", "SUNROOF", "SHADE", "CURTAIN",
            "SEAT", "HEAT", "VENT", "WELCOME", "MEMORY", "MAINT", "SERVICE", "OIL", "WIPER", "DOOR", "TRUNK", "TIRE", "TPMS"
        )
        val discovered = mutableListOf<InterfaceDictEntry>()
        val nowStr = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date())
        targetClasses.forEach { clsName ->
            runCatching {
                val cls = Class.forName(clsName)
                val fields = cls.fields
                    .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    .mapNotNull { f ->
                        val v = runCatching { f.getInt(null) }.getOrNull() ?: return@mapNotNull null
                        if (v < 0x100000) return@mapNotNull null // 过滤 0x1~0x4 等小枚举常量
                        if (!kw.any { k -> f.name.contains(k, ignoreCase = true) }) return@mapNotNull null
                        f.name to v
                    }
                    .sortedBy { it.first }
                if (fields.isNotEmpty()) {
                    sb.appendLine("• $clsName（真实属性 ${fields.size} 项）")
                    fields.take(400).forEach { (name, v) ->
                        val hex = "0x" + Integer.toHexString(v).uppercase()
                        sb.appendLine("  $name = $hex")
                        val (zh, cat) = InterfaceDictionaryStore.inferZhMeaning(name)
                        discovered.add(
                            InterfaceDictEntry(
                                idHex = hex,
                                constName = name,
                                zhMeaning = zh,
                                category = cat,
                                latestValue = "全量探测",
                                updatedAt = nowStr
                            )
                        )
                    }
                }
            }
        }
        val added = InterfaceDictionaryStore.upsertDiscovered(context, discovered)
        sb.appendLine("已自动入库 ${discovered.size} 条真实属性 ID（本次新增 $added 条）")

        // V15.5.0 全量深度探测：反射枚举车机全部在线 ECARX 系统服务方法 + 隐藏接口类（含胎压/音频/360/诊断/副驾屏）
        sb.appendLine()
        sb.appendLine("【V15.5.0 全量车机在线服务深度探测】")
        val deepBinders = listOf(
            "ecarxcar_service" to "ecarx.car.IECarXCar",
            "dtcnl" to "ecarx.dtcnl.IDtcnlService",
            "ecarx_audio_service" to "com.ecarx.car.audio.manager.IEcarxAudio",
            "avm_service" to "ecarx.avmservice.IAvmService",
            "pas" to "ecarx.pas.IPasService",
            "psd" to "ecarx.psd.IPsdService",
            "csd" to "ecarx.csd.ICsdService",
            "powersomeip" to "ecarx.car.IECarXCarPower",
            "notify" to "ecarx.notify.IEcarxNotifyService",
            "tcam" to "ecarx.tcam.ITcamService"
        )
        deepBinders.forEach { (svcName, ifaceName) ->
            val online = runCatching {
                val sm = Class.forName("android.os.ServiceManager")
                val b = sm.getMethod("getService", String::class.java).invoke(null, svcName)
                b != null
            }.getOrDefault(false)
            val cls = runCatching { Class.forName(ifaceName) }.getOrNull()
            if (cls != null) {
                val methods = cls.declaredMethods.map { m ->
                    val ps = m.parameterTypes.joinToString(",") { it.simpleName }
                    "${m.name}($ps) -> ${m.returnType.simpleName}"
                }.sorted()
                sb.appendLine("• $svcName [$ifaceName] 在线=$online（${methods.size} 个方法）")
                methods.take(45).forEach { sb.appendLine("  $it") }
            } else {
                sb.appendLine("• $svcName [$ifaceName] 在线=$online（客户端接口类未直接暴露）")
            }
        }

        sb.appendLine()
        sb.appendLine("【V15.5.0 AdaptAPI 隐藏子模块与胎压/诊断全扫描】")
        val hiddenClasses = listOf(
            "com.ecarx.xui.adaptapi.car.Car",
            "com.ecarx.xui.adaptapi.car.ICar",
            "com.ecarx.xui.adaptapi.car.vehicle.ISafety",
            "com.ecarx.xui.adaptapi.car.vehicle.IAmbienceLight",
            "com.ecarx.xui.adaptapi.car.vehicle.IHev",
            "com.ecarx.xui.adaptapi.car.vehicle.ICharging",
            "com.ecarx.xui.adaptapi.car.vehicle.IPas",
            "com.ecarx.xui.adaptapi.car.vehicle.IAvm",
            "com.ecarx.xui.adaptapi.car.vehicle.IAdas",
            "com.ecarx.xui.adaptapi.car.vehicle.ITpms",
            "com.ecarx.xui.adaptapi.car.diagnostics.IDiagnosticMonitor",
            "com.ecarx.xui.adaptapi.car.diagnostics.IDtcManager",
            "com.ecarx.xui.adaptapi.car.sensor.ISensor",
            "com.ecarx.xui.adaptapi.audio.Audio",
            "com.ecarx.xui.adaptapi.audio.IAudio"
        )
        hiddenClasses.forEach { clsName ->
            val cls = runCatching { Class.forName(clsName) }.getOrNull()
            if (cls != null) {
                val ms = cls.declaredMethods.map { m ->
                    val ps = m.parameterTypes.joinToString(",") { it.simpleName }
                    "${m.name}($ps)->${m.returnType.simpleName}"
                }.sorted()
                val fs = cls.fields
                    .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    .mapNotNull { f ->
                        val v = runCatching { f.getInt(null) }.getOrNull() ?: return@mapNotNull null
                        if (v < 0x100000) return@mapNotNull null
                        "${f.name}=0x${Integer.toHexString(v).uppercase()}"
                    }.sorted()
                sb.appendLine("• $clsName: 方法=${ms.size}, 属性常量=${fs.size}")
                if (ms.isNotEmpty()) sb.appendLine("  方法: " + ms.take(25).joinToString(" | "))
                if (fs.isNotEmpty() && (clsName.contains("Tpms") || clsName.contains("Diagnostic") || clsName.contains("Safety") || clsName.contains("Audio"))) {
                    sb.appendLine("  常量: " + fs.take(30).joinToString(" | "))
                }
            }
        }
        return sb.toString().trim()
    }

    fun saveFullReport(context: Context, reportText: String): String {
        val dirs = listOfNotNull(
            com.xingyuel.cockpit.storage.BinzStorage.captureDir(context),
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
