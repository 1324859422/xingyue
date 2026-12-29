package com.xingyuel.cockpit.automation

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class GeelyNaviSnapshot(
    val bound: Boolean = false,
    val navigating: Boolean = false,
    val cruising: Boolean = false,
    val curRoadName: String = "",
    val nextRoadName: String = "",
    val turnIcon: Int = 0,
    val routeRemainDisM: Int = 0,
    val routeRemainTimeSec: Int = 0,
    val segRemainDisM: Int = 0,
    val limitedSpeed: Int = 0,
    val cameraSpeed: Int = 0,
    val laneEnabled: Boolean = false,
    val laneSummary: String = "",
    val tmcStatus: String = "",
    val trafficLightStatus: Int = 0,   // 2=红, 5=绿, 8=黄
    val trafficLightCountdown: Int = 0,
    val trafficLightDir: Int = 0,
    val lastUpdatedMs: Long = 0L
)

/**
 * 原车吉利高德导航联动桥接器（纯标准 AIDL 反射 / 广播监听，零 Root / 零 SO 注入）：
 * - 绑定 com.geely.map 的 com.autonavi.amapauto.aidl.json_protocol_service
 * - 同时监听标准广播 AUTONAVI_STANDARD_BROADCAST_SEND (KEY_TYPE=10019)
 * - 解析 30200 / 30201 / 30407 / 30424 / 30435 / 80189 / 80194 JSON 协议
 */
object GeelyNaviBridge {
    private const val PKG_GEELY_MAP = "com.geely.map"
    private const val ACTION_JSON_PROTOCOL = "com.autonavi.amapauto.aidl.json_protocol_service"
    private const val ACTION_AMAP_BROADCAST = "AUTONAVI_STANDARD_BROADCAST_SEND"

    private val _snapshot = MutableStateFlow(GeelyNaviSnapshot())
    val snapshot: StateFlow<GeelyNaviSnapshot> = _snapshot.asStateFlow()

    @Volatile private var started = false
    private var appContext: Context? = null
    private var serviceConn: ServiceConnection? = null
    private var broadcastReceiver: BroadcastReceiver? = null
    private var jsonServiceObj: Any? = null
    private var receiverStubObj: Any? = null

    fun start(context: Context) {
        if (started) return
        val ctx = context.applicationContext
        appContext = ctx
        started = true
        registerBroadcast(ctx)
        bindAidlService(ctx)
    }

    fun stop() {
        val ctx = appContext
        started = false
        if (ctx != null && broadcastReceiver != null) {
            runCatching { ctx.unregisterReceiver(broadcastReceiver) }
        }
        broadcastReceiver = null
        if (ctx != null && serviceConn != null) {
            runCatching { ctx.unbindService(serviceConn!!) }
        }
        serviceConn = null
        jsonServiceObj = null
        receiverStubObj = null
        _snapshot.value = _snapshot.value.copy(bound = false)
    }

    private fun registerBroadcast(ctx: Context) {
        if (broadcastReceiver != null) return
        val rx = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_AMAP_BROADCAST) return
                val keyType = intent.getIntExtra("KEY_TYPE", -1)
                if (keyType == 10019) {
                    val state = intent.getIntExtra("EXTRA_STATE", -1)
                    when (state) {
                        8 -> _snapshot.value = _snapshot.value.copy(navigating = true, lastUpdatedMs = System.currentTimeMillis())
                        9 -> _snapshot.value = _snapshot.value.copy(navigating = false, lastUpdatedMs = System.currentTimeMillis())
                    }
                }
            }
        }
        broadcastReceiver = rx
        val filter = IntentFilter(ACTION_AMAP_BROADCAST)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(rx, filter)
            }
        }
    }

    private fun bindAidlService(ctx: Context) {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) return
                runCatching {
                    val ifaceCls = Class.forName("com.autonavi.amapauto.aidl.IJsonProtocolInterface\$Stub")
                    val svc = ifaceCls.getMethod("asInterface", IBinder::class.java).invoke(null, service)
                    jsonServiceObj = svc
                    _snapshot.value = _snapshot.value.copy(bound = true)
                    registerJsonReceiver(svc)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                jsonServiceObj = null
                _snapshot.value = _snapshot.value.copy(bound = false)
            }
        }
        serviceConn = conn
        val intent = Intent(ACTION_JSON_PROTOCOL).apply {
            setPackage(PKG_GEELY_MAP)
        }
        runCatching {
            ctx.bindService(intent, conn, Context.BIND_AUTO_CREATE)
        }
    }

    private fun registerJsonReceiver(svc: Any?) {
        if (svc == null) return
        runCatching {
            val cbCls = Class.forName("com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                cbCls.classLoader,
                arrayOf(cbCls)
            ) { _, method, args ->
                if (method.name == "received" && args != null && args.isNotEmpty()) {
                    val json = args[0] as? String
                    if (!json.isNullOrBlank()) handleJsonProtocol(json)
                }
                null
            }
            receiverStubObj = proxy
            val regM = svc.javaClass.getMethod("setJsonProtocolReceive", cbCls)
            regM.invoke(svc, proxy)
        }
    }

    fun handleJsonProtocol(rawJson: String) {
        runCatching {
            val root = JSONObject(rawJson)
            val protocolId = root.optInt("protocolId", -1)
            val data = root.optJSONObject("data") ?: root
            val now = System.currentTimeMillis()
            val cur = _snapshot.value

            when (protocolId) {
                30200 -> { // autoStatus
                    val status = data.optInt("autoStatus", -1)
                    _snapshot.value = when (status) {
                        28 -> cur.copy(cruising = true, lastUpdatedMs = now)
                        29 -> cur.copy(cruising = false, lastUpdatedMs = now)
                        33, 16 -> cur.copy(navigating = true, lastUpdatedMs = now)
                        35, 17, 18, 1034, 1308 -> cur.copy(
                            navigating = false,
                            nextRoadName = "",
                            routeRemainDisM = 0,
                            routeRemainTimeSec = 0,
                            segRemainDisM = 0,
                            lastUpdatedMs = now
                        )
                        else -> cur.copy(lastUpdatedMs = now)
                    }
                }
                30201 -> { // GPS 心跳
                    _snapshot.value = cur.copy(bound = true, lastUpdatedMs = now)
                }
                30407 -> { // 引导信息
                    _snapshot.value = cur.copy(
                        navigating = true,
                        curRoadName = data.optString("curRoadName", cur.curRoadName),
                        nextRoadName = data.optString("nextRoadName", cur.nextRoadName),
                        turnIcon = data.optInt("newIcon", cur.turnIcon),
                        routeRemainDisM = data.optInt("routeRemainDis", cur.routeRemainDisM),
                        routeRemainTimeSec = data.optInt("routeRemainTime", cur.routeRemainTimeSec),
                        segRemainDisM = data.optInt("segRemainDis", cur.segRemainDisM),
                        cameraSpeed = data.optInt("cameraSpeed", cur.cameraSpeed),
                        limitedSpeed = data.optInt("limitedSpeed", cur.limitedSpeed),
                        lastUpdatedMs = now
                    )
                }
                30424 -> { // 车道线
                    val enabled = data.optBoolean("trafficLaneEnabled", false)
                    val lanes = data.optJSONArray("trafficLaneInfos")
                    val summary = if (enabled && lanes != null) "${lanes.length()} 车道" else ""
                    _snapshot.value = cur.copy(laneEnabled = enabled, laneSummary = summary, lastUpdatedMs = now)
                }
                30435 -> { // 路况光柱
                    val tmc = data.optString("tmcInfo", "")
                    _snapshot.value = cur.copy(tmcStatus = if (tmc.isNotBlank()) "已更新" else cur.tmcStatus, lastUpdatedMs = now)
                }
                80189, 80194 -> { // 导航/巡航红绿灯
                    val status = data.optInt("trafficLightStatus", 0)
                    val countdown = data.optInt("redLightCountDownSeconds",
                        data.optInt("greenLightCountDownSeconds",
                            data.optInt("countDown", 0)))
                    val dir = data.optInt("dir", 0)
                    _snapshot.value = cur.copy(
                        trafficLightStatus = status,
                        trafficLightCountdown = countdown.coerceAtLeast(0),
                        trafficLightDir = dir,
                        lastUpdatedMs = now
                    )
                }
            }
        }
    }
}
