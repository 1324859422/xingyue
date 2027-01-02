package com.xingyuel.cockpit.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TurnClose360Mode(val label: String) {
    OFF("关闭"),
    DN_ONLY("仅 D/N 挡"),
    ALL_GEARS("全挡位")
}

enum class PassengerScreenMode(val label: String) {
    DEFAULT("原厂默认"),
    ALWAYS_ON("保持常亮"),
    ALWAYS_OFF("保持关闭")
}

enum class DayNightTargetMode(val label: String) {
    FOLLOW_SENSOR("光感/近光自动"),
    FORCE_DAY("强制白天"),
    FORCE_NIGHT("强制黑夜")
}

enum class ModeKeyAction(val label: String) {
    NONE("无动作"),
    PLAY_PAUSE("播放/暂停"),
    NEXT_TRACK("切下一首"),
    PREV_TRACK("切上一首"),
    OPEN_360("打开 360"),
    TOGGLE_CLUSTER("切换仪表投射"),
    TOGGLE_DAY_NIGHT("切昼夜模式"),
    GO_HOME("返回桌面"),
    OPEN_BINZ("打开 Binz")
}

enum class MusicAutoPlayTarget(val label: String) {
    AUTO("自动识别"),
    BUILTIN("内置续播"),
    NETEASE_IOT("网易云 IoT"),
    KUGOU_AUTO("酷狗车机"),
    STREAM_MUSIC("StreamMusic")
}

data class AutomationConfig(
    // 1. 自动昼夜切换
    val dayNightEnabled: Boolean = false,
    val dayNightMode: DayNightTargetMode = DayNightTargetMode.FOLLOW_SENSOR,
    val dayNightSyncCarDisplay: Boolean = true,
    val dayNightSyncUiTheme: Boolean = true,
    val dayNightUseAdbFallback: Boolean = false,
    val dayNightDebounceSec: Int = 3,
    val followCarDayNight: Boolean = false,

    // 2. P→D 自动打开 360
    val pdAuto360Enabled: Boolean = false,
    val pdAuto360AllowViaN: Boolean = true,
    val pdAuto360CooldownSec: Int = 5,

    // 3. 转向灯回正自动关 360
    val turnClose360Mode: TurnClose360Mode = TurnClose360Mode.OFF,

    // 4. 360 退出自动恢复仪表投射
    val autoRecoverClusterEnabled: Boolean = false,
    val autoRecoverClusterDelaySec: Int = 4,

    // 5. 副驾屏常亮 / 常闭
    val passengerScreenMode: PassengerScreenMode = PassengerScreenMode.DEFAULT,

    // 6. 方向盘方控接管 & MODE 键四态自定义
    val oneOsWheelEnabled: Boolean = false,
    val modeKeyCustomEnabled: Boolean = false,
    val modeSingleAction: ModeKeyAction = ModeKeyAction.PLAY_PAUSE,
    val modeDoubleAction: ModeKeyAction = ModeKeyAction.OPEN_360,
    val modeTripleAction: ModeKeyAction = ModeKeyAction.TOGGLE_CLUSTER,
    val modeLongAction: ModeKeyAction = ModeKeyAction.TOGGLE_DAY_NIGHT,

    // 7. 上车自启队列 & 音乐续播 & 实用工具
    val autoLaunchOnIgnEnabled: Boolean = false,
    val autoLaunchReturnHome: Boolean = false,
    val autoLaunchPassengerPkg: String = "",
    val autoPlayMusicEnabled: Boolean = false,
    val autoPlayMusicTarget: MusicAutoPlayTarget = MusicAutoPlayTarget.AUTO,
    val autoEnableBluetooth: Boolean = false,
    val immersiveHideStatusBar: Boolean = false,

    // 8. 高阶 VHAL / 物理挡位补强
    val advancedVhalEnabled: Boolean = true,

    // 9. 原车吉利高德导航联动
    val geelyNaviEnabled: Boolean = false,

    // 10. 2021款仪表防遮挡排版（避开底部黑边与右侧档位栏）
    val clusterAntiOcclusion2021: Boolean = true,

    // 11. 360 全景左侧露出窄条宽度微调（56~110dp，默认 74dp）
    val avmLeftStripWidthDp: Int = 74
)

object AutomationPrefs {
    private const val PREF_NAME = "binz_automation_prefs"

    private val _config = MutableStateFlow(AutomationConfig())
    val config: StateFlow<AutomationConfig> = _config.asStateFlow()

    @Volatile
    private var initialized = false

    fun current(): AutomationConfig = _config.value

    fun hasAnyActiveAutomation(): Boolean {
        val c = _config.value
        return c.dayNightEnabled ||
            c.pdAuto360Enabled ||
            c.turnClose360Mode != TurnClose360Mode.OFF ||
            c.autoRecoverClusterEnabled ||
            c.passengerScreenMode != PassengerScreenMode.DEFAULT ||
            c.oneOsWheelEnabled ||
            c.autoLaunchOnIgnEnabled ||
            c.autoPlayMusicEnabled ||
            c.autoEnableBluetooth ||
            c.immersiveHideStatusBar ||
            c.geelyNaviEnabled
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            _config.value = AutomationConfig(
                dayNightEnabled = sp.getBoolean("day_night_enabled", false),
                dayNightMode = enumOrDefault(sp.getString("day_night_mode", null), DayNightTargetMode.FOLLOW_SENSOR),
                dayNightSyncCarDisplay = sp.getBoolean("day_night_sync_car", true),
                dayNightSyncUiTheme = sp.getBoolean("day_night_sync_ui", true),
                dayNightUseAdbFallback = sp.getBoolean("day_night_use_adb", false),
                dayNightDebounceSec = sp.getInt("day_night_debounce_sec", 3).coerceIn(1, 15),
                followCarDayNight = sp.getBoolean("follow_car_day_night", false),

                pdAuto360Enabled = sp.getBoolean("pd_auto_360_enabled", false),
                pdAuto360AllowViaN = sp.getBoolean("pd_auto_360_allow_n", true),
                pdAuto360CooldownSec = sp.getInt("pd_auto_360_cooldown_sec", 5).coerceIn(2, 30),

                turnClose360Mode = enumOrDefault(sp.getString("turn_close_360_mode", null), TurnClose360Mode.OFF),

                autoRecoverClusterEnabled = sp.getBoolean("auto_recover_cluster", false),
                autoRecoverClusterDelaySec = sp.getInt("auto_recover_cluster_delay", 4).coerceIn(1, 12),

                passengerScreenMode = enumOrDefault(sp.getString("passenger_screen_mode", null), PassengerScreenMode.DEFAULT),

                oneOsWheelEnabled = sp.getBoolean("oneos_wheel_enabled", false),
                modeKeyCustomEnabled = sp.getBoolean("mode_key_custom_enabled", false),
                modeSingleAction = enumOrDefault(sp.getString("mode_single_action", null), ModeKeyAction.PLAY_PAUSE),
                modeDoubleAction = enumOrDefault(sp.getString("mode_double_action", null), ModeKeyAction.OPEN_360),
                modeTripleAction = enumOrDefault(sp.getString("mode_triple_action", null), ModeKeyAction.TOGGLE_CLUSTER),
                modeLongAction = enumOrDefault(sp.getString("mode_long_action", null), ModeKeyAction.TOGGLE_DAY_NIGHT),

                autoLaunchOnIgnEnabled = sp.getBoolean("auto_launch_on_ign", false),
                autoLaunchReturnHome = sp.getBoolean("auto_launch_return_home", false),
                autoLaunchPassengerPkg = sp.getString("auto_launch_passenger_pkg", "") ?: "",
                autoPlayMusicEnabled = sp.getBoolean("auto_play_music", false),
                autoPlayMusicTarget = enumOrDefault(sp.getString("auto_play_music_target", null), MusicAutoPlayTarget.AUTO),
                autoEnableBluetooth = sp.getBoolean("auto_enable_bt", false),
                immersiveHideStatusBar = sp.getBoolean("immersive_hide_status", false),

                advancedVhalEnabled = sp.getBoolean("advanced_vhal_enabled", true),
                geelyNaviEnabled = sp.getBoolean("geely_navi_enabled", false),
                clusterAntiOcclusion2021 = sp.getBoolean("cluster_anti_occlusion_2021", true)
            )
            initialized = true
        }
    }

    fun update(context: Context, transform: (AutomationConfig) -> AutomationConfig) {
        init(context)
        val next = transform(_config.value)
        _config.value = next
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean("day_night_enabled", next.dayNightEnabled)
            .putString("day_night_mode", next.dayNightMode.name)
            .putBoolean("day_night_sync_car", next.dayNightSyncCarDisplay)
            .putBoolean("day_night_sync_ui", next.dayNightSyncUiTheme)
            .putBoolean("day_night_use_adb", next.dayNightUseAdbFallback)
            .putInt("day_night_debounce_sec", next.dayNightDebounceSec)
            .putBoolean("follow_car_day_night", next.followCarDayNight)
            .putBoolean("pd_auto_360_enabled", next.pdAuto360Enabled)
            .putBoolean("pd_auto_360_allow_n", next.pdAuto360AllowViaN)
            .putInt("pd_auto_360_cooldown_sec", next.pdAuto360CooldownSec)
            .putString("turn_close_360_mode", next.turnClose360Mode.name)
            .putBoolean("auto_recover_cluster", next.autoRecoverClusterEnabled)
            .putInt("auto_recover_cluster_delay", next.autoRecoverClusterDelaySec)
            .putString("passenger_screen_mode", next.passengerScreenMode.name)
            .putBoolean("oneos_wheel_enabled", next.oneOsWheelEnabled)
            .putBoolean("mode_key_custom_enabled", next.modeKeyCustomEnabled)
            .putString("mode_single_action", next.modeSingleAction.name)
            .putString("mode_double_action", next.modeDoubleAction.name)
            .putString("mode_triple_action", next.modeTripleAction.name)
            .putString("mode_long_action", next.modeLongAction.name)
            .putBoolean("auto_launch_on_ign", next.autoLaunchOnIgnEnabled)
            .putBoolean("auto_launch_return_home", next.autoLaunchReturnHome)
            .putString("auto_launch_passenger_pkg", next.autoLaunchPassengerPkg)
            .putBoolean("auto_play_music", next.autoPlayMusicEnabled)
            .putString("auto_play_music_target", next.autoPlayMusicTarget.name)
            .putBoolean("auto_enable_bt", next.autoEnableBluetooth)
            .putBoolean("immersive_hide_status", next.immersiveHideStatusBar)
            .putBoolean("advanced_vhal_enabled", next.advancedVhalEnabled)
            .putBoolean("geely_navi_enabled", next.geelyNaviEnabled)
            .putBoolean("cluster_anti_occlusion_2021", next.clusterAntiOcclusion2021)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
