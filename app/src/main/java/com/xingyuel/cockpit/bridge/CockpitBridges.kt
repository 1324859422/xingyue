package com.xingyuel.cockpit.bridge

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.accessibility.AccessibilityEvent
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class AutoNaviSnapshot(
    val active: Boolean = false,
    val curRoad: String = "",
    val nextRoad: String = "",
    val segRemainMeters: Int = 0,
    val routeRemainMeters: Int = 0,
    val routeRemainSec: Int = 0,
    val speedLimit: Int = 0,
    val trafficCountdownSec: Int = 0,
    val lastUpdateMs: Long = 0L
) {
    fun bannerText(): String {
        if (!active || (nextRoad.isBlank() && curRoad.isBlank())) {
            return "高德广播待命 · 导航开启后自动同步路况与限速"
        }
        val dist = if (segRemainMeters >= 1000) {
            String.format("%.1fkm", segRemainMeters / 1000f)
        } else {
            "${segRemainMeters}m"
        }
        val road = nextRoad.ifBlank { curRoad }
        val lim = if (speedLimit > 0) " · 限速 $speedLimit" else ""
        return "↱ 前方 $dist 进入 $road$lim"
    }
}

data class MediaNowPlaying(
    val sourceName: String = "原车蓝牙音乐",
    val packageName: String = "",
    val title: String = "等待同步车机音乐",
    val artist: String = "",
    val lyricPrev: String = "",
    val lyricCurrent: String = "♪ 开启播放器通知/桌面歌词后自动同步",
    val lyricNext: String = "点击卡片打开统一内置播放器",
    val fromNotification: Boolean = false,
    val lastLyricAtMs: Long = 0L,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class ApiSubEntry(
    val id: String,
    val code: String,
    val desc: String
)

data class ApiChannelSpec(
    val id: String,
    val name: String,
    val actionLabel: String,
    val apis: List<ApiSubEntry>
)

/**
 * 方向盘物理按键可绑定的自定义动作
 */
enum class SteeringWheelAction(val id: String, val label: String) {
    NONE("none", "- - - - (不拦截)"),
    PLAY_PAUSE("play_pause", "播放 / 暂停音乐"),
    NEXT_TRACK("next_track", "切换下一首"),
    PREV_TRACK("prev_track", "切换上一首"),
    GO_HOME_NAVI("go_home_navi", "高德一键回家导航"),
    OPEN_AMAP("open_amap", "打开高德地图"),
    OPEN_BINZ("open_binz", "回到 Binz小助手"),
    TOGGLE_SEAT_HEAT("toggle_seat_heat", "切换主驾座椅加热"),
    MUTE_TOGGLE("mute_toggle", "静音 / 取消静音"),
    TOGGLE_CLUSTER_CAST("toggle_cluster_cast", "开关仪表盘投射（投射/回原厂）"),
    OPEN_AI_ASSISTANT("open_ai_assistant", "唤醒 AI 语音助手（语音对话）");

    companion object {
        fun fromId(id: String?): SteeringWheelAction =
            values().firstOrNull { it.id == id } ?: NONE
    }
}

data class SteeringKeySlot(
    val slotId: String,
    val displayName: String,
    val keyCode: Int = 0,
    val singleAction: SteeringWheelAction = SteeringWheelAction.NONE,
    val doubleAction: SteeringWheelAction = SteeringWheelAction.NONE,
    val longAction: SteeringWheelAction = SteeringWheelAction.NONE
)

/**
 * 方向盘按键抓码学习 + 自定义映射状态中心（支持持久化）
 */
object SteeringWheelKeyBridge {
    private const val PREFS_NAME = "xyl_wheel_prefs"

    @Volatile
    var thirdPartyMediaControlEnabled: Boolean = false

    @Volatile
    var learningActive: Boolean = false

    @Volatile
    var lastCapturedKeyCode: Int = 0

    @Volatile
    var lastCapturedKeyName: String = ""

    @Volatile
    var lastTriggerLog: String = "等待实车按键信号..."

    @Volatile
    var versionCounter: Int = 0

    @Volatile
    var onActionTriggered: ((SteeringWheelAction, String) -> Unit)? = null

    private val defaultSlots = listOf(
        SteeringKeySlot("wechat", "微信按键", keyCode = 0),
        SteeringKeySlot("mode", "模式 / 音源键", keyCode = 0),
        SteeringKeySlot("custom", "自定义按键 (*)", keyCode = 0)
    )

    @Volatile
    var slots: List<SteeringKeySlot> = defaultSlots
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        thirdPartyMediaControlEnabled = prefs.getBoolean("third_party_media", false)
        slots = defaultSlots.map { base ->
            val id = base.slotId
            base.copy(
                keyCode = prefs.getInt("slot_${id}_code", base.keyCode),
                singleAction = SteeringWheelAction.fromId(prefs.getString("slot_${id}_single", "none")),
                doubleAction = SteeringWheelAction.fromId(prefs.getString("slot_${id}_double", "none")),
                longAction = SteeringWheelAction.fromId(prefs.getString("slot_${id}_long", "none"))
            )
        }
        versionCounter++
    }

    fun setThirdPartyMediaEnabled(context: Context, enabled: Boolean) {
        thirdPartyMediaControlEnabled = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("third_party_media", enabled).apply()
        versionCounter++
    }

    fun startLearning() {
        learningActive = true
        lastCapturedKeyCode = 0
        lastCapturedKeyName = ""
        lastTriggerLog = "抓码中：请直接按一下方向盘物理键..."
        versionCounter++
    }

    fun stopLearning() {
        learningActive = false
        versionCounter++
    }

    fun onKeyCapturedInLearning(keyCode: Int) {
        lastCapturedKeyCode = keyCode
        lastCapturedKeyName = KeyEvent.keyCodeToString(keyCode)
        lastTriggerLog = "已抓取键值：$keyCode ($lastCapturedKeyName)，请点「确认绑定」"
        ApiCallTracker.markCalled("a11y_wheel_key")
        versionCounter++
    }

    fun bindCapturedCodeToSlot(context: Context, slotId: String, keyCode: Int) {
        if (keyCode <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt("slot_${slotId}_code", keyCode).apply()
        slots = slots.map { if (it.slotId == slotId) it.copy(keyCode = keyCode) else it }
        learningActive = false
        lastTriggerLog = "已将 KeyCode $keyCode 绑定到 ${slots.firstOrNull { it.slotId == slotId }?.displayName ?: slotId}"
        versionCounter++
    }

    fun updateSlotAction(
        context: Context,
        slotId: String,
        pressType: String,
        action: SteeringWheelAction
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("slot_${slotId}_$pressType", action.id).apply()
        slots = slots.map { slot ->
            if (slot.slotId != slotId) slot
            else when (pressType) {
                "single" -> slot.copy(singleAction = action)
                "double" -> slot.copy(doubleAction = action)
                "long" -> slot.copy(longAction = action)
                else -> slot
            }
        }
        versionCounter++
    }

    fun clearSlotCode(context: Context, slotId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt("slot_${slotId}_code", 0).apply()
        slots = slots.map { if (it.slotId == slotId) it.copy(keyCode = 0) else it }
        versionCounter++
    }

    fun findSlotByKeyCode(keyCode: Int): SteeringKeySlot? {
        if (keyCode <= 0) return null
        return slots.firstOrNull { it.keyCode == keyCode }
    }

    fun dispatchAction(action: SteeringWheelAction, sourceLabel: String) {
        if (action == SteeringWheelAction.NONE) return
        ApiCallTracker.markCalled("a11y_wheel_key")
        lastTriggerLog = "触发：$sourceLabel → ${action.label}"
        versionCounter++
        onActionTriggered?.invoke(action, sourceLabel)
    }
}

/**
 * 全局底层接口调用状态追踪中心：
 * 只要任意模块真实调用了对应底层 API，就会把该条目点亮为「已调用」
 */
object ApiCallTracker {
    private val calledMap = ConcurrentHashMap<String, Boolean>()

    fun markCalled(apiId: String) {
        calledMap[apiId] = true
    }

    fun isCalled(apiId: String): Boolean = calledMap[apiId] == true

    val channels: List<ApiChannelSpec> = listOf(
        ApiChannelSpec(
            id = "ecarx",
            name = "动力与行驶传感 (ECARX)",
            actionLabel = "重连检测",
            apis = listOf(
                ApiSubEntry("ecarx_speed", "SENSOR_CAR_SPEED (0x100100)", "实时车速（m/s×3.6=km/h）"),
                ApiSubEntry("ecarx_rpm", "SENSOR_RPM_KX11 (0x100900)", "发动机转速、启停判定与熄火行程报告"),
                ApiSubEntry("ecarx_accel", "SENSOR_ACCEL_PEDAL (0x101400)", "油门踏板开合深度与急加速统计"),
                ApiSubEntry("ecarx_brake", "SENSOR_BRAKE_PEDAL (0x101300)", "刹车制动深度与急刹车统计"),
                ApiSubEntry("ecarx_steer", "SENSOR_STEERING_ANGLE (0x101000)", "方向盘实时转角（弧度转角度）")
            )
        ),
        ApiChannelSpec(
            id = "fuel_maint",
            name = "油量、里程与保养 (ECARX)",
            actionLabel = "刷新读数",
            apis = listOf(
                ApiSubEntry("ecarx_fuel_pct", "SENSOR_FUEL_PERCENT (0x404500)", "油量百分比与油量突增≥12%自动加油识别"),
                ApiSubEntry("ecarx_fuel_l", "SENSOR_FUEL_LEVEL (0x100600)", "剩余油量升数（ml 自动换算 L）"),
                ApiSubEntry("ecarx_odo", "SENSOR_ODOMETER (0x100700)", "实车总里程自动同步到爱车档案"),
                ApiSubEntry("ecarx_range", "SENSOR_RANGE_KM (0x100800)", "实时表显剩余续航里程"),
                ApiSubEntry("ecarx_avg_fuel", "SENSOR_AVG_FUEL (0x102400)", "实车综合平均油耗 (L/100km)"),
                ApiSubEntry("ecarx_oil", "SENSOR_OIL_LEVEL (0x102700)", "发动机机油液位百分比"),
                ApiSubEntry("ecarx_maint", "SENSOR_MAINT (0x403000/0x403100)", "距下次保养剩余公里与天数")
            )
        ),
        ApiChannelSpec(
            id = "hvac_ctrl",
            name = "空调温控与车身控制 (IHvac/BCM)",
            actionLabel = "探测空调",
            apis = listOf(
                ApiSubEntry("ecarx_temp", "INDOOR/AMBIENT (0x100C00/0x100B00)", "实时车内与车外环境温度"),
                ApiSubEntry("ecarx_hvac_main", "IHvac (Power/AC/AUTO/Temp/Fan)", "空调总开关、制冷、温度与风量动态反射控制"),
                ApiSubEntry("ecarx_circ", "AIR_CIRCULATION (0x10030100)", "内外循环切换与实车状态回读"),
                ApiSubEntry("ecarx_defrost", "DEFROST_REAR (0x10040300)", "后风挡与外后视镜除雾加热"),
                ApiSubEntry("ecarx_seat_heat", "SEAT_HEATING (0x10050200)", "主/副驾座椅加热 关/1/2/3 档"),
                ApiSubEntry("ecarx_seat_vent", "SEAT_VENTILATION (0x10050100)", "主驾座椅通风 关/1/2/3 档"),
                ApiSubEntry("ecarx_trunk", "TRUNK_COMMAND (0x21020100)", "电动尾门打开、中途急停与关闭"),
                ApiSubEntry("ecarx_hdc", "HDC_SWITCH (0x20060500)", "陡坡缓降开关控制"),
                ApiSubEntry("ecarx_wiper", "WIPER_SERVICE (0x200C0100)", "雨刮维修/洗车防冻位置"),
                ApiSubEntry("ecarx_door", "DOOR_OPEN_STATUS (0x200100)", "车门开关检测与自定义提示音")
            )
        ),
        ApiChannelSpec(
            id = "adb",
            name = "本机无线 ADB (127.0.0.1:5555)",
            actionLabel = "一键连 ADB",
            apis = listOf(
                ApiSubEntry("adb_brightness", "settings put system screen_brightness", "全局调节车机屏幕真实亮度"),
                ApiSubEntry("adb_media_key", "input keyevent 85 / 87 / 88", "系统级发送音乐播放/暂停/切歌指令"),
                ApiSubEntry("adb_wifi_fix", "captive_portal_mode 0", "修复星越L车机连热点 WiFi 感叹号"),
                ApiSubEntry("adb_trim_mem", "am kill-all", "一键清理高通 8155 后台冗余进程"),
                ApiSubEntry("adb_ota", "pm install -r -d", "自动更新静默覆盖安装并自动重启")
            )
        ),
        ApiChannelSpec(
            id = "amap",
            name = "高德地图车机广播接口",
            actionLabel = "测试导航",
            apis = listOf(
                ApiSubEntry("amap_recv_nav", "AUTONAVI_STANDARD_BROADCAST_SEND", "实时接收转向指引、红绿灯倒计时与限速"),
                ApiSubEntry("amap_home", "KEY_TYPE=10040 (回家/去公司)", "一键静默发起回家或去公司导航"),
                ApiSubEntry("amap_gas", "KEY_TYPE=10036 (搜附近加油站)", "油量偏低时一键检索沿途加油站"),
                ApiSubEntry("amap_exit", "KEY_TYPE=10010 (退出导航)", "一键结束当前高德导航播报")
            )
        ),
        ApiChannelSpec(
            id = "notify",
            name = "媒体中心与歌词同步 (MediaSession)",
            actionLabel = "开启权限",
            apis = listOf(
                ApiSubEntry("notify_media", "MediaSessionManager + NotificationListener", "同步网易云/QQ/酷狗封面、歌名与歌词"),
                ApiSubEntry("notify_active", "TransportControls (play/pause/next)", "零延迟直控第三方音乐播放与切歌")
            )
        ),
        ApiChannelSpec(
            id = "a11y",
            name = "系统无障碍服务（方向盘按键）",
            actionLabel = "去授权",
            apis = listOf(
                ApiSubEntry("a11y_wheel_key", "onKeyEvent() KeyFilter", "实车抓码并映射方向盘单击/双击/长按"),
                ApiSubEntry("a11y_global", "performGlobalAction()", "辅助返回桌面、仪表投射开关与方控切歌")
            )
        ),
        ApiChannelSpec(
            id = "dim",
            name = "吉利 DIM 仪表飞屏接口",
            actionLabel = "去投射页",
            apis = listOf(
                ApiSubEntry("dim_displays", "DisplayManager.getDisplays()", "识别中控/副驾/主驾仪表四块屏幕 ID"),
                ApiSubEntry("dim_cast", "dimprotocol / ecarx_multidisplay", "定制仪表皮肤投射与一键开启/关闭")
            )
        ),
        ApiChannelSpec(
            id = "lan",
            name = "手机局域网快传 (HTTP :8899)",
            actionLabel = "开关服务",
            apis = listOf(
                ApiSubEntry("lan_http", "ServerSocket(:8899)", "手机浏览器扫码直连车机"),
                ApiSubEntry("lan_upload", "POST /upload -> XingyueL/Sound", "手机无线上传自定义开关门/换挡音效")
            )
        ),
        ApiChannelSpec(
            id = "obd2",
            name = "蓝牙 OBD2 & 车架号硬件探测",
            actionLabel = "去连接",
            apis = listOf(
                ApiSubEntry("obd_rpm", "PID 010C / 010D / 0105", "蓝牙读取转速、车速与冷却液水温"),
                ApiSubEntry("obd_volt", "ATRV (电瓶电压)", "读取 12V 蓄电池实时健康电压"),
                ApiSubEntry("sys_vin", "Device.getVin() / SystemProperties", "首次启动自动探测车型、系统版本与车架号")
            )
        )
    )
}

/**
 * 高德车机版标准广播桥接：接收实时导航 + 发送快捷导航广播
 */
class AutoNaviBridge(private val context: Context) {
    companion object {
        const val ACTION_AMAP_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND"
        const val ACTION_AMAP_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV"
        @Volatile
        var latestGlobal: AutoNaviSnapshot = AutoNaviSnapshot()
    }

    @Volatile
    var latest: AutoNaviSnapshot = AutoNaviSnapshot()
        private set

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            ApiCallTracker.markCalled("amap_recv_nav")
            val curRoad = intent.getStringExtra("CUR_ROAD_NAME") ?: latest.curRoad
            val nextRoad = intent.getStringExtra("NEXT_ROAD_NAME") ?: latest.nextRoad
            val segDis = intent.getIntExtra("SEG_REMAIN_DIS", latest.segRemainMeters)
            val routeDis = intent.getIntExtra("ROUTE_REMAIN_DIS", latest.routeRemainMeters)
            val routeTime = intent.getIntExtra("ROUTE_REMAIN_TIME", latest.routeRemainSec)
            val limit = intent.getIntExtra("LIMITED_SPEED", latest.speedLimit)
            val trafficSec = intent.getIntExtra("TRAFFIC_LIGHT_COUNTDOWN", latest.trafficCountdownSec)
            latest = AutoNaviSnapshot(
                active = true,
                curRoad = curRoad,
                nextRoad = nextRoad,
                segRemainMeters = segDis.coerceAtLeast(0),
                routeRemainMeters = routeDis.coerceAtLeast(0),
                routeRemainSec = routeTime.coerceAtLeast(0),
                speedLimit = limit.coerceAtLeast(0),
                trafficCountdownSec = trafficSec.coerceAtLeast(0),
                lastUpdateMs = System.currentTimeMillis()
            )
            latestGlobal = latest
        }
    }

    fun register() {
        if (registered) return
        runCatching {
            val filter = IntentFilter(ACTION_AMAP_SEND)
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            registered = true
        }
    }

    fun unregister() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    fun sendGoHome(): Boolean {
        ApiCallTracker.markCalled("amap_home")
        return sendAmapBroadcast(10040) { putExtra("DEST", 0); putExtra("IS_START_NAVI", 0) }
    }

    fun sendGoCompany(): Boolean {
        ApiCallTracker.markCalled("amap_home")
        return sendAmapBroadcast(10040) { putExtra("DEST", 1); putExtra("IS_START_NAVI", 0) }
    }

    fun sendSearchGasStation(): Boolean {
        ApiCallTracker.markCalled("amap_gas")
        return sendAmapBroadcast(10036) { putExtra("KEYWORDS", "加油站") }
    }

    /** 高德车机版标准日夜模式切换广播（1=白天，2=黑夜） */
    fun sendDayNightMode(isNight: Boolean): Boolean {
        ApiCallTracker.markCalled("amap_exit")
        return sendAmapBroadcast(10048) {
            putExtra("EXTRA_DAY_NIGHT_MODE", if (isNight) 2 else 1)
        }
    }

    fun sendExitNavi(): Boolean {
        ApiCallTracker.markCalled("amap_exit")
        return sendAmapBroadcast(10010) {}
    }

    private fun sendAmapBroadcast(keyType: Int, extraBlock: Intent.() -> Unit): Boolean {
        return runCatching {
            val intent = Intent(ACTION_AMAP_RECV).apply {
                putExtra("KEY_TYPE", keyType)
                putExtra("SOURCE_APP", "BinzAssistant")
                extraBlock()
            }
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }
}

/**
 * 通知栏媒体与歌词同步状态持有者
 */
/**
 * V14.8.1 在线 LRC 同步歌词引擎：
 * 当车机音乐（如网易云音乐车机版/蓝牙音乐）未通过通知栏推送逐行歌词时，
 * 自动按「歌名 + 歌手」在线拉取带时间轴的 LRC 歌词，并结合 MediaSession 实时播放进度逐行滚动。
 */
object OnlineLyricEngine {
    private val cache = ConcurrentHashMap<String, List<Pair<Long, String>>>()
    private val inFlight = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val lrcLineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")

    private fun keyFor(title: String, artist: String): String =
        "${title.trim().lowercase()}|${artist.trim().lowercase()}"

    fun ensureFetched(title: String, artist: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cleanTitle == "等待同步车机音乐") return
        val key = keyFor(cleanTitle, artist)
        if (cache.containsKey(key) || !inFlight.add(key)) return
        Thread {
            try {
                val lines = fetchNeteaseLrc(cleanTitle, artist.trim())
                cache[key] = lines
            } catch (_: Throwable) {
                cache[key] = emptyList()
            } finally {
                inFlight.remove(key)
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    /** V15.8.0 返回整首歌曲已缓存的 LRC 时间轴歌词（供大屏音乐浮层自由上下滑动与点击跳转） */
    fun getLines(title: String, artist: String): List<Pair<Long, String>> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return emptyList()
        return cache[keyFor(cleanTitle, artist)].orEmpty()
    }

    /** 根据当前播放进度返回 (上一句, 当前句, 下一句)，若无缓存或无歌词返回 null */
    fun lookup(title: String, artist: String, positionMs: Long): Triple<String, String, String>? {
        val lines = cache[keyFor(title, artist)] ?: return null
        if (lines.isEmpty()) return null
        val target = (positionMs + 350L).coerceAtLeast(0L)
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].first <= target) idx = i else break
        }
        if (idx < 0) {
            return Triple("", lines[0].second, lines.getOrNull(1)?.second.orEmpty())
        }
        val prev = lines.getOrNull(idx - 1)?.second.orEmpty()
        val cur = lines[idx].second
        val next = lines.getOrNull(idx + 1)?.second.orEmpty()
        return Triple(prev, cur, next)
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 4500
            conn.readTimeout = 4500
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9)")
            conn.setRequestProperty("Referer", "https://music.163.com/")
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun fetchNeteaseLrc(title: String, artist: String): List<Pair<Long, String>> {
        val kw = if (artist.isNotBlank()) "$title $artist" else title
        val encoded = URLEncoder.encode(kw, "UTF-8")
        val searchJson = httpGet("https://music.163.com/api/search/get/web?type=1&limit=3&s=$encoded") ?: return emptyList()
        val songs = JSONObject(searchJson).optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        if (songs.length() == 0) return emptyList()
        var bestId = songs.getJSONObject(0).optLong("id", 0L)
        if (artist.isNotBlank()) {
            for (i in 0 until songs.length()) {
                val s = songs.getJSONObject(i)
                val sName = s.optString("name", "")
                val artists = s.optJSONArray("artists")
                var artistHit = false
                if (artists != null) {
                    for (j in 0 until artists.length()) {
                        if (artists.getJSONObject(j).optString("name", "").contains(artist, ignoreCase = true)) {
                            artistHit = true
                            break
                        }
                    }
                }
                if (artistHit && sName.contains(title, ignoreCase = true)) {
                    bestId = s.optLong("id", bestId)
                    break
                }
            }
        }
        if (bestId <= 0L) return emptyList()
        val lrcJson = httpGet("https://music.163.com/api/song/lyric?id=$bestId&lv=1&kv=1&tv=-1") ?: return emptyList()
        val rawLrc = JSONObject(lrcJson).optJSONObject("lrc")?.optString("lyric", "").orEmpty()
        if (rawLrc.isBlank()) return emptyList()
        return parseLrc(rawLrc)
    }

    private fun parseLrc(raw: String): List<Pair<Long, String>> {
        val result = mutableListOf<Pair<Long, String>>()
        raw.lineSequence().forEach { line ->
            val matches = lrcLineRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = line.replace(lrcLineRegex, "").trim()
            if (text.isBlank()) return@forEach
            if (text.startsWith("作词") || text.startsWith("作曲") || text.startsWith("编曲") || text.startsWith("制作人")) {
                return@forEach
            }
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = m.groupValues[3]
                val ms = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> (fracStr.take(3).toLongOrNull() ?: 0L)
                }
                result.add((min * 60_000L + sec * 1000L + ms) to text)
            }
        }
        return result.sortedBy { it.first }
    }
}

object MediaNotificationStore {
    @Volatile
    var nowPlaying: MediaNowPlaying = MediaNowPlaying()

    private val musicPackages = mapOf(
        "com.netease.cloudmusic" to "网易云音乐",
        "com.netease.cloudmusic.iot" to "网易云音乐(车机)",
        "com.flyme.auto.music" to "QQ音乐(车机)",
        "com.tencent.qqmusic" to "QQ 音乐",
        "com.tencent.qqmusiccar" to "QQ 音乐车机版",
        "com.kugou.android" to "酷狗音乐",
        "com.kugou.android.auto" to "酷狗音乐车机版",
        "com.luna.music" to "汽水音乐",
        "cn.kuwo.player" to "酷我音乐",
        "cn.kuwo.kwmusiccar" to "酷我音乐车机版",
        "com.ximalaya.ting.android.car" to "喜马拉雅车机版",
        "com.ecarx.multimedia" to "原车蓝牙音乐"
    )

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        val flat = ComponentName(context, CockpitNotificationListener::class.java).flattenToString()
        return enabled.contains(flat) || enabled.contains(context.packageName)
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return enabled.contains(context.packageName)
    }

    fun onNotificationPosted(pkg: String, title: String?, text: String?, ticker: String? = null) {
        val label = musicPackages[pkg] ?: if (
            pkg.contains("music", ignoreCase = true) ||
            pkg.contains("audio", ignoreCase = true) ||
            pkg.contains("radio", ignoreCase = true) ||
            pkg.contains("kugou", ignoreCase = true) ||
            pkg.contains("kuwo", ignoreCase = true) ||
            pkg.contains("luna", ignoreCase = true) ||
            pkg.contains("ximalaya", ignoreCase = true)
        ) {
            "车载音乐"
        } else {
            return
        }
        val cleanTitle = title?.trim().orEmpty()
        val cleanText = text?.trim().orEmpty()
        val cleanTicker = ticker?.trim().orEmpty()
        if (cleanTitle.isBlank() && cleanText.isBlank() && cleanTicker.isBlank()) return
        // V14.6.0 过滤 Android 系统前台保活垃圾通知（如“QQ音乐”正在运行 / 点按即可了解详情或停止应用。）
        val combined = "$cleanTitle $cleanText $cleanTicker"
        if (
            combined.contains("正在运行") ||
            combined.contains("点按即可了解详情") ||
            combined.contains("停止应用") ||
            combined.contains("is running", ignoreCase = true) ||
            combined.contains("tap for more information", ignoreCase = true)
        ) return
        ApiCallTracker.markCalled("notify_media")
        ApiCallTracker.markCalled("notify_active")
        val now = System.currentTimeMillis()
        val prev = nowPlaying
        // V15.8.0 修复网易云音乐「状态栏歌词」把当前句歌词填进 title、把 "歌名 - 歌手" 填进 text/artist 的经典错位
        val isNeteaseDash = (pkg.contains("netease", ignoreCase = true) || cleanText.contains(" - ")) &&
            cleanText.contains(" - ") && cleanTitle.isNotBlank() && !cleanTitle.contains(" - ")
        val parsedSong: String
        val parsedArtist: String
        val incomingLyric: String
        if (isNeteaseDash) {
            val parts = cleanText.split(" - ", limit = 2)
            parsedSong = parts[0].trim().ifBlank { prev.title }
            parsedArtist = parts.getOrNull(1)?.trim().orEmpty().ifBlank { prev.artist }
            incomingLyric = cleanTitle
        } else {
            parsedSong = cleanTitle.ifBlank { prev.title }
            parsedArtist = prev.artist
            // 优先使用状态栏滚动歌词 tickerText（QQ音乐/网易云/酷狗/汽水车机版标准歌词通道）
            incomingLyric = when {
                cleanTicker.isNotBlank() && cleanTicker != cleanTitle -> cleanTicker
                cleanText.isNotBlank() && cleanText != cleanTitle && !cleanText.contains(" - ") -> cleanText
                else -> ""
            }
        }
        val prevLyricPlain = prev.lyricCurrent.removePrefix("♪ ").trim()
        val hasFreshLyric = incomingLyric.isNotBlank()
        val songChanged = parsedSong.isNotBlank() && parsedSong != prev.title
        val nextLine = when {
            hasFreshLyric && prevLyricPlain.isNotBlank() && prevLyricPlain != incomingLyric && !prevLyricPlain.startsWith("开启播放器") ->
                prev.lyricNext.ifBlank { "正在播放 · $label" }
            songChanged -> "正在播放 · $label"
            else -> prev.lyricNext
        }
        nowPlaying = prev.copy(
            sourceName = label,
            packageName = pkg,
            title = parsedSong,
            artist = parsedArtist,
            lyricPrev = if (hasFreshLyric && !songChanged && prevLyricPlain.isNotBlank() && prevLyricPlain != incomingLyric && !prevLyricPlain.startsWith("开启播放器")) prevLyricPlain else if (songChanged) "" else prev.lyricPrev,
            lyricCurrent = if (hasFreshLyric) "♪ $incomingLyric" else prev.lyricCurrent,
            lyricNext = nextLine,
            fromNotification = true,
            lastLyricAtMs = if (hasFreshLyric) now else if (songChanged) 0L else prev.lastLyricAtMs,
            updatedAtMs = now
        )
    }

    @Volatile
    var preferredPackage: String = ""

    fun externalSessions(context: Context): List<Pair<String,Boolean>> {
        if (!isNotificationAccessEnabled(context)) return emptyList()
        return runCatching {
            val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            manager.getActiveSessions(ComponentName(context, CockpitNotificationListener::class.java))
                .filter { it.packageName != context.packageName && it.playbackState != null }
                .map { it.packageName to (it.playbackState?.state == PlaybackState.STATE_PLAYING) }
                .sortedByDescending { it.second }.distinctBy { it.first }.take(6)
        }.getOrDefault(emptyList())
    }

    private fun findBestMediaController(context: Context, targetPkg: String = preferredPackage): MediaController? {
        if (!isNotificationAccessEnabled(context)) return null
        return runCatching {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return null
            val comp = ComponentName(context, CockpitNotificationListener::class.java)
            val controllers = mgr.getActiveSessions(comp).filterNot { it.packageName == context.packageName }
            if (controllers.isEmpty()) return null
            // 优先选择用户指定的活跃播放器，其次正在播放的会话，再其次已知音乐 App
            (if (targetPkg.isNotBlank()) controllers.firstOrNull { it.packageName == targetPkg } else null)
                ?: controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull { it.packageName in musicPackages }
                ?: controllers.firstOrNull()
        }.getOrNull()
    }

    /** 检查指定播放器当前是否已建立活跃的 MediaSession 播放通道 */
    fun hasActiveSessionForPackage(context: Context, pkg: String): Boolean {
        if (pkg.isBlank() || !isNotificationAccessEnabled(context)) return false
        return runCatching {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
            val comp = ComponentName(context, CockpitNotificationListener::class.java)
            mgr.getActiveSessions(comp).any { it.packageName == pkg }
        }.getOrDefault(false)
    }

    /** 检查当前系统是否有任意活跃 MediaSession 播放通道 */
    fun hasAnyActiveSession(context: Context): Boolean {
        if (!isNotificationAccessEnabled(context)) return false
        return runCatching {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
            val comp = ComponentName(context, CockpitNotificationListener::class.java)
            mgr.getActiveSessions(comp).isNotEmpty()
        }.getOrDefault(false)
    }

    /** 尝试直接唤醒指定包名的活跃媒体会话（手机与车机均可用，无需跳转离开） */
    fun controlMediaSessionForPackage(context: Context, pkg: String, keyCode: Int): Boolean {
        if (pkg.isBlank() || !isNotificationAccessEnabled(context)) return false
        val ctrl = runCatching {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
            val comp = ComponentName(context, CockpitNotificationListener::class.java)
            mgr.getActiveSessions(comp).firstOrNull { it.packageName == pkg }
        }.getOrNull() ?: return false
        return runCatching {
            val tc = ctrl.transportControls
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> tc.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> tc.pause()
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (ctrl.playbackState?.state == PlaybackState.STATE_PLAYING) tc.pause() else tc.play()
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> tc.skipToNext()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> tc.skipToPrevious()
                else -> return false
            }
            ApiCallTracker.markCalled("notify_media")
            true
        }.getOrDefault(false)
    }

    /** 直接通过系统 MediaSessionManager 控制车机 QQ音乐/网易云/蓝牙音乐，绕过被拦截的广播 */
    fun controlActiveMediaSession(context: Context, keyCode: Int): Boolean {
        val ctrl = findBestMediaController(context) ?: return false
        return runCatching {
            val tc = ctrl.transportControls
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    val st = ctrl.playbackState?.state
                    if (st == PlaybackState.STATE_PLAYING) tc.pause() else tc.play()
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> tc.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> tc.pause()
                KeyEvent.KEYCODE_MEDIA_NEXT -> tc.skipToNext()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> tc.skipToPrevious()
                else -> return false
            }
            ApiCallTracker.markCalled("notify_media")
            true
        }.getOrDefault(false)
    }

    /** 通过系统 MediaSession 拖动音乐进度条到指定毫秒位置 */
    fun seekActiveMediaSession(context: Context, positionMs: Long, requiredPackage: String = ""): Boolean {
        val ctrl = findBestMediaController(context) ?: return false
        if (requiredPackage.isNotBlank() && ctrl.packageName != requiredPackage) return false
        return runCatching {
            val target = positionMs.coerceAtLeast(0L)
            ctrl.transportControls.seekTo(target)
            nowPlaying = nowPlaying.copy(positionMs = target, updatedAtMs = System.currentTimeMillis())
            ApiCallTracker.markCalled("notify_media")
            true
        }.getOrDefault(false)
    }

    /** 定时从活跃 MediaController 同步歌名、歌手、进度与播放状态（绝不覆盖通知栏实时滚动歌词） */
    fun syncFromActiveMediaSessions(context: Context): Boolean? {
        val ctrl = findBestMediaController(context) ?: return null
        return runCatching {
            val meta = ctrl.metadata
            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val subtitle = meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim().orEmpty()
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
            val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
            val pbState = ctrl.playbackState
            val playing = pbState?.state == PlaybackState.STATE_PLAYING
            val basePos = pbState?.position?.coerceAtLeast(0L) ?: 0L
            val positionMs = if (playing && pbState != null && pbState.lastPositionUpdateTime > 0L) {
                val elapsed = (SystemClock.elapsedRealtime() - pbState.lastPositionUpdateTime).coerceAtLeast(0L)
                val speed = if (pbState.playbackSpeed > 0f) pbState.playbackSpeed else 1f
                val est = basePos + (elapsed * speed).toLong()
                if (durationMs > 0L) est.coerceIn(0L, durationMs) else est
            } else {
                basePos
            }
            val pkg = ctrl.packageName.orEmpty()
            val label = musicPackages[pkg] ?: "车载音乐"
            val now = System.currentTimeMillis()
            val msCombined = "$title $artist $subtitle"
            val isSystemSpam = msCombined.contains("正在运行") ||
                msCombined.contains("点按即可了解详情") ||
                msCombined.contains("停止应用")
            if (!isSystemSpam && (title.isNotBlank() || artist.isNotBlank() || subtitle.isNotBlank())) {
                val prev = nowPlaying
                val kuwoTriple = parseKuwoAudioLyric(ctrl.extras?.getString("AUDIO_LYRIC"), positionMs)
                val metaLyric = listOf(
                    meta?.getString("android.media.metadata.LYRIC"),
                    meta?.getString("lyric"),
                    meta?.getString("lrc")
                ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                // V15.8.0 网易云开启状态栏歌词时，MediaMetadata.TITLE 会变成当前歌词，ARTIST 变成 "歌名 - 歌手"
                val neteaseLyricInTitle = artist.contains(" - ") && title.isNotBlank() && !title.contains(" - ")
                val effTitle: String
                val effArtist: String
                val titleEmbeddedLyric: String
                if (neteaseLyricInTitle) {
                    val parts = artist.split(" - ", limit = 2)
                    effTitle = parts[0].trim().ifBlank { prev.title }
                    effArtist = parts.getOrNull(1)?.trim().orEmpty().ifBlank { prev.artist }
                    titleEmbeddedLyric = title
                } else {
                    effTitle = title.ifBlank { prev.title }
                    effArtist = artist.ifBlank { prev.artist }
                    titleEmbeddedLyric = ""
                }
                val songChanged = effTitle.isNotBlank() && effTitle != prev.title
                val hasEmbeddedLyric = titleEmbeddedLyric.isNotBlank()
                val keepLiveLyric = !songChanged && !hasEmbeddedLyric && prev.lastLyricAtMs > 0L && (now - prev.lastLyricAtMs) < 12_000L
                if (effTitle.isNotBlank()) {
                    OnlineLyricEngine.ensureFetched(effTitle, effArtist)
                }
                val lrcSynced = if (effTitle.isNotBlank()) {
                    OnlineLyricEngine.lookup(effTitle, effArtist, positionMs)
                } else {
                    null
                }
                val prevLyricPlain = prev.lyricCurrent.removePrefix("♪ ").trim()
                val hasValidPrevLyric = !songChanged && prevLyricPlain.isNotBlank() &&
                    prevLyricPlain != effArtist &&
                    !prevLyricPlain.startsWith("$effArtist ·") &&
                    !prevLyricPlain.startsWith("开启播放器")
                val fallbackLine = when {
                    hasValidPrevLyric -> prev.lyricCurrent
                    subtitle.isNotBlank() && subtitle != effTitle && !subtitle.contains(" - ") -> "♪ $subtitle"
                    effArtist.isNotBlank() && album.isNotBlank() -> "♪ $effArtist · $album"
                    effArtist.isNotBlank() -> "♪ $effArtist"
                    else -> prev.lyricCurrent
                }
                nowPlaying = prev.copy(
                    sourceName = label,
                    packageName = pkg,
                    title = effTitle,
                    artist = effArtist,
                    lyricPrev = when {
                        lrcSynced != null -> lrcSynced.first
                        hasEmbeddedLyric -> if (!songChanged && prevLyricPlain.isNotBlank() && prevLyricPlain != titleEmbeddedLyric) prevLyricPlain else prev.lyricPrev
                        keepLiveLyric -> prev.lyricPrev
                        kuwoTriple != null -> kuwoTriple.first
                        hasValidPrevLyric -> prev.lyricPrev
                        else -> ""
                    },
                    lyricCurrent = when {
                        hasEmbeddedLyric -> "♪ $titleEmbeddedLyric"
                        lrcSynced != null -> "♪ ${lrcSynced.second}"
                        keepLiveLyric -> prev.lyricCurrent
                        kuwoTriple != null -> "♪ ${kuwoTriple.second}"
                        metaLyric.isNotBlank() -> "♪ $metaLyric"
                        else -> fallbackLine
                    },
                    lyricNext = when {
                        lrcSynced != null -> lrcSynced.third.ifBlank { if (playing) "正在播放 · $label" else "已暂停 · $label" }
                        hasEmbeddedLyric -> prev.lyricNext.ifBlank { if (playing) "正在播放 · $label" else "已暂停 · $label" }
                        keepLiveLyric -> prev.lyricNext
                        kuwoTriple != null -> kuwoTriple.third.ifBlank { if (playing) "正在播放 · $label" else "已暂停 · $label" }
                        else -> if (playing) "正在播放 · $label" else "已暂停 · $label"
                    },
                    fromNotification = true,
                    lastLyricAtMs = when {
                        hasEmbeddedLyric -> now
                        songChanged -> 0L
                        else -> prev.lastLyricAtMs
                    },
                    positionMs = positionMs,
                    durationMs = durationMs,
                    updatedAtMs = now
                )
            }
            playing
        }.getOrNull()
    }
    /** 解析酷我车机版（cn.kuwo.kwmusiccar）MediaController.extras["AUDIO_LYRIC"] JSON 数组 */
    private fun parseKuwoAudioLyric(rawJson: String?, positionMs: Long): Triple<String, String, String>? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val arr = org.json.JSONArray(rawJson)
            if (arr.length() == 0) return null
            val lines = ArrayList<Pair<Long, String>>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val txt = obj.optString("text", "").trim()
                val start = obj.optLong("startTime", -1L)
                if (txt.isNotBlank() && start >= 0L) lines.add(start to txt)
            }
            if (lines.isEmpty()) return null
            lines.sortBy { it.first }
            var idx = 0
            for (i in lines.indices) {
                if (lines[i].first <= positionMs + 300L) idx = i else break
            }
            val prevLine = if (idx > 0) lines[idx - 1].second else ""
            val curLine = lines[idx].second
            val nextLine = if (idx + 1 < lines.size) lines[idx + 1].second else ""
            Triple(prevLine, curLine, nextLine)
        }.getOrNull()
    }
}

class CockpitNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        ApiCallTracker.markCalled("notify_active")
        runCatching {
            activeNotifications?.forEach { inspectSbn(it) }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) inspectSbn(sbn)
    }

    private fun inspectSbn(sbn: StatusBarNotification) {
        val notif = sbn.notification ?: return
        val extras = notif.extras
        val title = extras?.getCharSequence("android.title")?.toString()
        val text = extras?.getCharSequence("android.text")?.toString()
            ?: extras?.getCharSequence("android.bigText")?.toString()
            ?: extras?.getCharSequence("android.subText")?.toString()
        val ticker = notif.tickerText?.toString()
        MediaNotificationStore.onNotificationPosted(sbn.packageName, title, text, ticker)
    }
}

/**
 * 系统无障碍服务：支持方向盘物理按键实车抓码学习 + 单击/双击/长按自定义映射 + 第三方播放器方控透传
 */
class CockpitAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastTapSlotId: String? = null
    private var pendingSingleRunnable: Runnable? = null
    private var keyDownTimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        SteeringWheelKeyBridge.init(this)
        ApiCallTracker.markCalled("a11y_global")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) {
            ApiCallTracker.markCalled("a11y_window")
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                com.xingyuel.cockpit.wallpaper.ScreensaverHijackManager.onWindowChanged(
                    this,
                    event.packageName?.toString(),
                    event.className?.toString()
                )
                com.xingyuel.cockpit.ui.AvmSideDockController.onWindowChanged(
                    this,
                    event.packageName?.toString(),
                    event.className?.toString()
                )
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return super.onKeyEvent(event)
        val keyCode = event.keyCode

        // 1. 抓码学习模式：捕获按下的物理键值并展示在设置界面，等待车主确认绑定
        if (SteeringWheelKeyBridge.learningActive) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                SteeringWheelKeyBridge.onKeyCapturedInLearning(keyCode)
            }
            return true
        }

        // 2. 第三方播放器方向盘切歌/播放控制透传
        if (SteeringWheelKeyBridge.thirdPartyMediaControlEnabled &&
            (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT ||
                keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS ||
                keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        ) {
            if (event.action == KeyEvent.ACTION_UP) {
                ApiCallTracker.markCalled("a11y_wheel_key")
                runCatching {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                }
            }
            return true
        }

        // 3. 已绑定槽位的单击 / 双击 / 长按拦截
        val slot = SteeringWheelKeyBridge.findSlotByKeyCode(keyCode) ?: return super.onKeyEvent(event)
        val hasAnyAction = slot.singleAction != SteeringWheelAction.NONE ||
            slot.doubleAction != SteeringWheelAction.NONE ||
            slot.longAction != SteeringWheelAction.NONE
        if (!hasAnyAction) return super.onKeyEvent(event)

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                keyDownTimeMs = System.currentTimeMillis()
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_UP) {
            val pressDuration = System.currentTimeMillis() - keyDownTimeMs
            if (pressDuration >= 550L && slot.longAction != SteeringWheelAction.NONE) {
                pendingSingleRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingSingleRunnable = null
                lastTapSlotId = null
                SteeringWheelKeyBridge.dispatchAction(slot.longAction, "${slot.displayName}(长按)")
                return true
            }

            if (slot.doubleAction != SteeringWheelAction.NONE) {
                if (lastTapSlotId == slot.slotId && pendingSingleRunnable != null) {
                    pendingSingleRunnable?.let { mainHandler.removeCallbacks(it) }
                    pendingSingleRunnable = null
                    lastTapSlotId = null
                    SteeringWheelKeyBridge.dispatchAction(slot.doubleAction, "${slot.displayName}(双击)")
                } else {
                    lastTapSlotId = slot.slotId
                    val r = Runnable {
                        lastTapSlotId = null
                        pendingSingleRunnable = null
                        if (slot.singleAction != SteeringWheelAction.NONE) {
                            SteeringWheelKeyBridge.dispatchAction(slot.singleAction, "${slot.displayName}(单击)")
                        }
                    }
                    pendingSingleRunnable = r
                    mainHandler.postDelayed(r, 360L)
                }
            } else if (slot.singleAction != SteeringWheelAction.NONE) {
                SteeringWheelKeyBridge.dispatchAction(slot.singleAction, "${slot.displayName}(单击)")
            }
            return true
        }

        return super.onKeyEvent(event)
    }

    override fun onInterrupt() = Unit
}

/**
 * 极简纯 Kotlin 局域网快传 HTTP 服务（端口 8899）：
 * 手机连车机热点（或同一 WiFi）后，在手机浏览器打开 http://车机IP:8899
 * 即可一键上传自定义开关门/换挡 MP3 音效文件到车机，免插 U 盘！
 */
class LanUploadServer(
    private val soundDirProvider: () -> File,
    private val onFileSaved: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var workerThread: Thread? = null

    val isRunning: Boolean get() = running.get()

    fun getLocalIpAddress(): String {
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        }
        return "127.0.0.1"
    }

    @Volatile
    private var cachedIp: String = ""
    @Volatile
    private var cachedIpAtMs: Long = 0L
    private val ipRefreshing = AtomicBoolean(false)

    fun serverUrl(): String {
        val now = System.currentTimeMillis()
        if (cachedIp.isEmpty() || now - cachedIpAtMs > 15_000L) {
            if (ipRefreshing.compareAndSet(false, true)) {
                Thread {
                    runCatching {
                        cachedIp = getLocalIpAddress()
                        cachedIpAtMs = System.currentTimeMillis()
                    }
                    ipRefreshing.set(false)
                }.apply { isDaemon = true; start() }
            }
        }
        val ip = cachedIp.ifBlank { "获取中..." }
        return "http://$ip:8899"
    }

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            val ss = ServerSocket(8899)
            serverSocket = ss
            running.set(true)
            ApiCallTracker.markCalled("lan_http")
            workerThread = Thread {
                while (running.get()) {
                    try {
                        val client = ss.accept()
                        handleClient(client)
                    } catch (_: Throwable) {
                        if (!running.get()) break
                    }
                }
            }.apply { isDaemon = true; start() }
            true
        } catch (_: Throwable) {
            running.set(false)
            false
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        workerThread = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()
            val headerBytes = ByteArrayOutputStream()
            var prev = -1
            var crlfCount = 0
            while (true) {
                val b = input.read()
                if (b == -1) break
                headerBytes.write(b)
                if (prev == '\r'.code && b == '\n'.code) {
                    crlfCount++
                    if (crlfCount == 2) break
                } else if (b != '\r'.code) {
                    crlfCount = 0
                }
                prev = b
                if (headerBytes.size() > 16384) break
            }
            val headerStr = headerBytes.toString("UTF-8")
            val firstLine = headerStr.lineSequence().firstOrNull().orEmpty()
            if (firstLine.startsWith("POST /upload")) {
                val contentLen = headerStr.lineSequence()
                    .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                val fileName = headerStr.lineSequence()
                    .firstOrNull { it.startsWith("X-File-Name:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    ?.ifBlank { "door_open.mp3" } ?: "door_open.mp3"

                if (contentLen in 1..(15 * 1024 * 1024)) {
                    val buf = ByteArray(contentLen)
                    var readTotal = 0
                    while (readTotal < contentLen) {
                        val n = input.read(buf, readTotal, contentLen - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    val target = File(soundDirProvider(), fileName)
                    target.writeBytes(buf.copyOf(readTotal))
                    ApiCallTracker.markCalled("lan_upload")
                    onFileSaved(fileName)
                    writeHttp(out, "200 OK", "text/plain; charset=utf-8", "已保存 $fileName 到车机音效目录！")
                } else {
                    writeHttp(out, "400 Bad Request", "text/plain; charset=utf-8", "文件过大或为空")
                }
            } else {
                writeHttp(out, "200 OK", "text/html; charset=utf-8", buildUploadPageHtml())
            }
        }
    }

    private fun writeHttp(out: OutputStream, status: String, contentType: String, body: String) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.UTF_8))
        out.write(bodyBytes)
        out.flush()
    }

    private fun buildUploadPageHtml(): String = """
        <!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Binz小助手 · 音效局域网快传</title>
        <style>body{font-family:sans-serif;background:#f4f6fa;padding:24px;color:#1d1d1f}
        .box{max-width:440px;margin:auto;background:#fff;border-radius:18px;padding:20px;box-shadow:0 8px 24px rgba(0,0,0,.08)}
        select,input,button{width:100%;padding:12px;margin-top:10px;border-radius:12px;border:1px solid #d1d5db;font-size:15px}
        button{background:#007aff;color:#fff;border:none;font-weight:700}</style></head>
        <body><div class="box"><h3>Binz小助手 · 音效快传</h3>
        <p style="font-size:13px;color:#666">选择要替换的车机提示音，上传 MP3/WAV 立即生效：</p>
        <select id="slot">
          <option value="door_open.mp3">车门开启提示音 (door_open.mp3)</option>
          <option value="door_close.mp3">车门关闭提示音 (door_close.mp3)</option>
          <option value="door_alert.mp3">车门未关提醒 (door_alert.mp3)</option>
          <option value="D.mp3">挂入 D 挡 (D.mp3)</option>
          <option value="R.mp3">挂入 R 挡 (R.mp3)</option>
          <option value="P.mp3">挂入 P 挡 (P.mp3)</option>
          <option value="start.mp3">启动欢迎音 (start.mp3)</option>
        </select>
        <input type="file" id="file" accept="audio/*">
        <button onclick="up()">上传到车机</button>
        <p id="msg" style="margin-top:12px;font-weight:700;color:#007aff"></p></div>
        <script>async function up(){const f=document.getElementById('file').files[0];if(!f){alert('请先选音频文件');return;}
        const name=document.getElementById('slot').value;
        const r=await fetch('/upload',{method:'POST',headers:{'X-File-Name':name},body:f});
        document.getElementById('msg').innerText=await r.text();}</script></body></html>
    """.trimIndent()
}
