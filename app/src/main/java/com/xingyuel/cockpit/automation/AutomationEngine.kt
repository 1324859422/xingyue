package com.xingyuel.cockpit.automation

import android.app.ActivityOptions
import android.app.UiModeManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutomationRuntimeStatus(
    val ecarxConnected: Boolean = false,
    val vhalConnected: Boolean = false,
    val dayNightState: String = "未启用",
    val avmState: String = "未知",
    val passengerState: String = "原厂默认",
    val ignitionLabel: String = "未知",
    val gearLabel: String = "-",
    val lastEvent: String = "等待车辆信号",
    val latestVhal: AdvancedVhalSnapshot = AdvancedVhalSnapshot()
)

interface AutomationCallbacks {
    fun onApplyUiNightMode(night: Boolean)
    fun onRecoverClusterProjection()
    fun onToggleClusterProjection()
    fun onToggleDayNightTheme()
    fun onGoHome()
    fun onBringBinzToFront()
    fun onRunConfiguredAutoLaunch()
    fun onRunAdbCommand(cmd: String)
    fun onShowHint(message: String)
}

/**
 * 2021款吉利星越L 车机联动总控引擎：
 * 统一调度 9 大免 Root / 标准 API 模块，每一项都严格受 AutomationPrefs 独立开关控制。
 */
object AutomationEngine {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var callbacks: AutomationCallbacks? = null
    @Volatile private var running = false
    fun isRunning(): Boolean = running

    private val _status = MutableStateFlow(AutomationRuntimeStatus())
    val status: StateFlow<AutomationRuntimeStatus> = _status.asStateFlow()

    // Android 光感传感器兜底
    private var sensorManager: SensorManager? = null
    private var lightSensorListener: SensorEventListener? = null
    @Volatile private var lastLightLux: Float? = null

    // 昼夜切换防抖状态
    private var pendingNightTarget: Boolean? = null
    private var pendingNightSinceMs = 0L
    private var lastAppliedNight: Boolean? = null

    // P→D 自动 360 状态机
    private var lastGearRaw: Int? = null
    private var leftParkAtMs = 0L
    private var lastPd360LaunchMs = 0L

    // 转向灯回正关 360 状态
    private var wasTurnSignalOn = false
    private var lastTurnCloseMs = 0L

    // 360 退出自动恢复仪表投射状态
    private var wasAvm360On = false
    private val recoverClusterRunnable = Runnable {
        if (AutomationPrefs.current().autoRecoverClusterEnabled) {
            updateEvent("360 退出，已自动恢复仪表投射")
            callbacks?.onRecoverClusterProjection()
        }
    }

    // 副驾屏保活状态
    private var lastPassengerEnforceMs = 0L

    // 点火上电边沿（自启队列 / 音乐续播 / 蓝牙）
    private var lastIgnState: Int? = null
    private var postIgnFiredForCycle = false
    private val postIgnRunnable = Runnable {
        val ctx = appContext ?: return@Runnable
        val cfg = AutomationPrefs.current()
        if (cfg.autoEnableBluetooth) {
            enableBluetoothSafe()
        }
        if (cfg.autoLaunchOnIgnEnabled) {
            updateEvent("点火就绪，执行上车自启队列")
            callbacks?.onRunConfiguredAutoLaunch()
            if (cfg.autoLaunchPassengerPkg.isNotBlank()) {
                launchOnPassengerDisplay(ctx, cfg.autoLaunchPassengerPkg)
            }
            if (cfg.autoLaunchReturnHome) {
                mainHandler.postDelayed({ callbacks?.onGoHome() }, 2200L)
            }
        }
        if (cfg.autoPlayMusicEnabled) {
            mainHandler.postDelayed({
                resumeMusic(ctx, cfg.autoPlayMusicTarget)
            }, 1800L)
        }
    }

    // 周期轮询
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            val ctx = appContext
            if (ctx != null) {
                runCatching { tick(ctx) }
            }
            mainHandler.postDelayed(this, 1000L)
        }
    }

    fun start(context: Context, cb: AutomationCallbacks) {
        val ctx = context.applicationContext
        appContext = ctx
        callbacks = cb
        AutomationPrefs.init(ctx)
        if (running) {
            syncSubServices(ctx)
            return
        }
        running = true
        registerLightSensorFallback(ctx)
        syncSubServices(ctx)
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, 1200L)
    }

    fun stop() {
        running = false
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.removeCallbacks(recoverClusterRunnable)
        mainHandler.removeCallbacks(postIgnRunnable)
        unregisterLightSensorFallback()
        GeelyNaviBridge.stop()
        OneOsWheelKeyController.stop()
    }

    /** 配置变更后立刻同步常驻子服务与状态栏 */
    fun syncSubServices(context: Context) {
        val ctx = context.applicationContext
        val cfg = AutomationPrefs.current()

        // 高德导航联动
        if (cfg.geelyNaviEnabled) {
            GeelyNaviBridge.start(ctx)
        } else {
            GeelyNaviBridge.stop()
        }

        // OneOS 方向盘方控
        if (cfg.oneOsWheelEnabled || cfg.modeKeyCustomEnabled) {
            OneOsWheelKeyController.start(
                context = ctx,
                onModeAction = { action -> dispatchModeAction(ctx, action) },
                onMediaKey = { code -> handleSmartMediaKey(ctx, code) }
            )
        } else {
            OneOsWheelKeyController.stop()
        }

        // 沉浸式隐藏状态栏（通过本地 ADB）
        applyImmersiveStatusBar(cfg.immersiveHideStatusBar)

        // 副驾屏立即生效一次
        if (cfg.passengerScreenMode != PassengerScreenMode.DEFAULT) {
            val targetOn = cfg.passengerScreenMode == PassengerScreenMode.ALWAYS_ON
            AdvancedVhalBridge.setPassengerScreen(ctx, targetOn)
            lastPassengerEnforceMs = System.currentTimeMillis()
        }
    }

    private fun tick(ctx: Context) {
        val cfg = AutomationPrefs.current()
        val now = System.currentTimeMillis()

        // 1. 仅在需要任何原厂/VHAL 信号时才读取，省电降噪
        val needVhal = cfg.advancedVhalEnabled ||
            cfg.dayNightEnabled ||
            cfg.pdAuto360Enabled ||
            cfg.turnClose360Mode != TurnClose360Mode.OFF ||
            cfg.autoRecoverClusterEnabled ||
            cfg.passengerScreenMode != PassengerScreenMode.DEFAULT ||
            cfg.autoLaunchOnIgnEnabled ||
            cfg.autoPlayMusicEnabled ||
            cfg.autoEnableBluetooth

        if (!needVhal) return

        val snap = AdvancedVhalBridge.readSnapshot(ctx)
        val ign = snap.ignitionState
        val isPowered = ign == null || ign > AdvancedVhalBridge.IGNITION_OFF_2
        val gearRaw = snap.gearRaw
        val gearText = when (gearRaw) {
            AdvancedVhalBridge.GEAR_PARK -> "P"
            AdvancedVhalBridge.GEAR_REVERSE -> "R"
            AdvancedVhalBridge.GEAR_NEUTRAL -> "N"
            AdvancedVhalBridge.GEAR_DRIVE -> if (snap.actualGearNum != null) "D${snap.actualGearNum}" else "D"
            else -> "-"
        }
        val ignText = when (ign) {
            AdvancedVhalBridge.IGNITION_DRIVING -> "行驶/启动"
            AdvancedVhalBridge.IGNITION_OFF_1, AdvancedVhalBridge.IGNITION_OFF_2 -> "熄火"
            null -> "未读到"
            else -> "通电($ign)"
        }

        // 2. 点火上电 / 熄火熔断
        if (ign != null) {
            val prevIgn = lastIgnState
            if (ign <= AdvancedVhalBridge.IGNITION_OFF_2) {
                postIgnFiredForCycle = false
                mainHandler.removeCallbacks(postIgnRunnable)
            } else if (!postIgnFiredForCycle && (prevIgn == null || prevIgn <= AdvancedVhalBridge.IGNITION_OFF_2) && ign >= AdvancedVhalBridge.IGNITION_DRIVING) {
                postIgnFiredForCycle = true
                if (cfg.autoLaunchOnIgnEnabled || cfg.autoPlayMusicEnabled || cfg.autoEnableBluetooth) {
                    mainHandler.removeCallbacks(postIgnRunnable)
                    mainHandler.postDelayed(postIgnRunnable, 3500L)
                }
            }
            lastIgnState = ign
        }

        // 3. 自动昼夜切换
        val dayNightLabel = handleDayNight(ctx, cfg, snap, isPowered, now)

        // 4. P→D 自动打开 360
        handlePdAuto360(ctx, cfg, gearRaw, now)

        // 5. 转向灯回正自动关 360
        handleTurnSignalClose360(ctx, cfg, snap, gearRaw, now)

        // 6. 360 退出自动恢复仪表投射
        handleClusterAutoRecover(cfg, snap)

        // 7. 副驾屏常亮/常闭保活（熄火自动停用）
        val psdLabel = handlePassengerScreen(ctx, cfg, isPowered, now)

        _status.value = _status.value.copy(
            ecarxConnected = snap.connected,
            vhalConnected = snap.connected,
            dayNightState = dayNightLabel,
            avmState = when (snap.avm360Active) {
                true -> "开启"
                false -> "关闭"
                null -> "未知"
            },
            passengerState = psdLabel,
            ignitionLabel = ignText,
            gearLabel = gearText,
            latestVhal = snap
        )
    }

    private fun handleDayNight(
        ctx: Context,
        cfg: AutomationConfig,
        snap: AdvancedVhalSnapshot,
        isPowered: Boolean,
        now: Long
    ): String {
        if (!cfg.dayNightEnabled) {
            pendingNightTarget = null
            return "已关闭"
        }
        if (!isPowered) return "熄火待机"

        val desiredNight: Boolean? = when (cfg.dayNightMode) {
            DayNightTargetMode.FORCE_DAY -> false
            DayNightTargetMode.FORCE_NIGHT -> true
            DayNightTargetMode.FOLLOW_SENSOR -> {
                snap.ambientNight ?: lastLightLux?.let { it < 60f }
            }
        }
        if (desiredNight == null) return "等待光感信号"

        if (lastAppliedNight == desiredNight) {
            pendingNightTarget = null
            return if (desiredNight) "夜间模式" else "日间模式"
        }

        // 用户手动切换日/夜间后，优先尊重手动选择，不再被光感/大灯偷偷覆盖回去
        if (manualOverrideNight != null && (now - manualOverrideAtMs) < 12L * 3600L * 1000L) {
            return if (manualOverrideNight == true) "手动锁定·夜间" else "手动锁定·日间"
        }

        if (pendingNightTarget != desiredNight) {
            pendingNightTarget = desiredNight
            pendingNightSinceMs = now
            return "防抖确认中…"
        }

        val elapsed = now - pendingNightSinceMs
        if (elapsed >= cfg.dayNightDebounceSec * 1000L) {
            lastAppliedNight = desiredNight
            pendingNightTarget = null
            android.util.Log.i("DayNight", "source=auto_${cfg.dayNightMode.name.lowercase()} night=$desiredNight")
            if (cfg.dayNightSyncCarDisplay) {
                AdvancedVhalBridge.setDayNightMode(ctx, desiredNight)
            }
            if (cfg.dayNightSyncUiTheme) {
                callbacks?.onApplyUiNightMode(desiredNight)
            }
            if (cfg.dayNightUseAdbFallback) {
                runCatching {
                    val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
                    uim?.nightMode = if (desiredNight) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO
                }
                callbacks?.onRunAdbCommand(if (desiredNight) "cmd uimode night yes" else "cmd uimode night no")
            }
            updateEvent("自动切换至${if (desiredNight) "夜间" else "日间"}模式")
        }
        return if (lastAppliedNight == true) "夜间模式" else if (lastAppliedNight == false) "日间模式" else "准备切换"
    }

    @Volatile private var manualOverrideNight: Boolean? = null
    @Volatile private var manualOverrideAtMs: Long = 0L

    fun notifyManualDayNight(night: Boolean, source: String = "manual") {
        manualOverrideNight = night
        manualOverrideAtMs = System.currentTimeMillis()
        lastAppliedNight = night
        pendingNightTarget = null
        android.util.Log.i("DayNight", "source=$source night=$night (manual override locked)")
    }

    private fun handlePdAuto360(
        ctx: Context,
        cfg: AutomationConfig,
        gearRaw: Int?,
        now: Long
    ) {
        if (!cfg.pdAuto360Enabled || gearRaw == null) {
            lastGearRaw = gearRaw
            return
        }
        val prev = lastGearRaw
        lastGearRaw = gearRaw

        if (prev == AdvancedVhalBridge.GEAR_PARK && gearRaw != AdvancedVhalBridge.GEAR_PARK) {
            leftParkAtMs = now
        }
        val directPD = prev == AdvancedVhalBridge.GEAR_PARK && gearRaw == AdvancedVhalBridge.GEAR_DRIVE
        val viaPND = cfg.pdAuto360AllowViaN &&
            prev == AdvancedVhalBridge.GEAR_NEUTRAL &&
            gearRaw == AdvancedVhalBridge.GEAR_DRIVE &&
            leftParkAtMs > 0L && (now - leftParkAtMs) <= 2000L

        if ((directPD || viaPND) && (now - lastPd360LaunchMs) >= cfg.pdAuto360CooldownSec * 1000L) {
            lastPd360LaunchMs = now
            leftParkAtMs = 0L
            if (AdvancedVhalBridge.isAvm360Active(ctx) == true) {
                updateEvent("360 已处于开启状态，跳过重复拉起")
                return
            }
            val ok = AdvancedVhalBridge.launchAvm360(ctx)
            updateEvent(if (ok) "P→D 已自动开启 360" else "P→D 尝试开启 360 失败")
        }
    }

    private fun handleTurnSignalClose360(
        ctx: Context,
        cfg: AutomationConfig,
        snap: AdvancedVhalSnapshot,
        gearRaw: Int?,
        now: Long
    ) {
        val turnOn = (snap.turnLeftOn == true) || (snap.turnRightOn == true)
        if (cfg.turnClose360Mode == TurnClose360Mode.OFF) {
            wasTurnSignalOn = turnOn
            return
        }
        val gearAllowed = when (cfg.turnClose360Mode) {
            TurnClose360Mode.OFF -> false
            TurnClose360Mode.DN_ONLY -> gearRaw == null || gearRaw == AdvancedVhalBridge.GEAR_DRIVE || gearRaw == AdvancedVhalBridge.GEAR_NEUTRAL
            TurnClose360Mode.ALL_GEARS -> true
        }
        val avmOn = snap.avm360Active == true
        if (wasTurnSignalOn && !turnOn && gearAllowed && avmOn && (now - lastTurnCloseMs) >= 1500L) {
            lastTurnCloseMs = now
            val ok = AdvancedVhalBridge.setAvm360(ctx, false)
            if (ok) updateEvent("转向灯回正，已自动关闭 360")
        }
        wasTurnSignalOn = turnOn
    }

    private fun handleClusterAutoRecover(cfg: AutomationConfig, snap: AdvancedVhalSnapshot) {
        val avmOn = snap.avm360Active == true
        if (wasAvm360On && !avmOn && cfg.autoRecoverClusterEnabled) {
            mainHandler.removeCallbacks(recoverClusterRunnable)
            mainHandler.postDelayed(recoverClusterRunnable, cfg.autoRecoverClusterDelaySec * 1000L)
            updateEvent("检测到 360 退出，${cfg.autoRecoverClusterDelaySec}s 后恢复仪表")
        }
        wasAvm360On = avmOn
    }

    private fun handlePassengerScreen(
        ctx: Context,
        cfg: AutomationConfig,
        isPowered: Boolean,
        now: Long
    ): String {
        return when (cfg.passengerScreenMode) {
            PassengerScreenMode.DEFAULT -> "原厂默认"
            PassengerScreenMode.ALWAYS_ON -> {
                if (!isPowered) return "熄火已释放"
                if (now - lastPassengerEnforceMs >= 15_000L) {
                    lastPassengerEnforceMs = now
                    AdvancedVhalBridge.setPassengerScreen(ctx, true)
                }
                "保持常亮"
            }
            PassengerScreenMode.ALWAYS_OFF -> {
                if (!isPowered) return "熄火已释放"
                if (now - lastPassengerEnforceMs >= 15_000L) {
                    lastPassengerEnforceMs = now
                    AdvancedVhalBridge.setPassengerScreen(ctx, false)
                }
                "保持关闭"
            }
        }
    }

    fun dispatchModeAction(ctx: Context, action: ModeKeyAction) {
        when (action) {
            ModeKeyAction.NONE -> Unit
            ModeKeyAction.PLAY_PAUSE -> handleSmartMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ModeKeyAction.NEXT_TRACK -> handleSmartMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
            ModeKeyAction.PREV_TRACK -> handleSmartMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            ModeKeyAction.OPEN_360 -> AdvancedVhalBridge.launchAvm360(ctx)
            ModeKeyAction.TOGGLE_CLUSTER -> callbacks?.onToggleClusterProjection()
            ModeKeyAction.TOGGLE_DAY_NIGHT -> callbacks?.onToggleDayNightTheme()
            ModeKeyAction.GO_HOME -> callbacks?.onGoHome()
            ModeKeyAction.OPEN_BINZ -> callbacks?.onBringBinzToFront()
        }
    }

    @Volatile
    private var lastMediaOwner: String = "BUILTIN" // "BUILTIN" or "EXTERNAL"
    private var extFallbackRunnable: Runnable? = null

    fun markBuiltinMediaActive() {
        lastMediaOwner = "BUILTIN"
    }

    fun markExternalMediaActive() {
        lastMediaOwner = "EXTERNAL"
    }

    /**
     * V17.24 方向盘媒体键智能接管：
     * 1. 内置播放器正在播 -> 拦截控自己，防双声道
     * 2. 外部播放器正在播 -> 放行原车逻辑
     * 3. 两边都暂停 -> 优先按最后活跃播放器；若最后是车外，放行后 1.1s 内检测未出声则自动兜底回退内置播放器续播
     */
    @Volatile
    private var lastMediaKeyCode: Int = -1
    @Volatile
    private var lastMediaKeyAtMs: Long = 0L

    fun handleSmartMediaKey(ctx: Context, keyCode: Int) {
        val nowMs = System.currentTimeMillis()
        if (keyCode == lastMediaKeyCode && nowMs - lastMediaKeyAtMs < 380L) {
            com.xingyuel.cockpit.storage.ProcessLogStore.log("MEDIA_KEY", "防抖拦截重复媒体键 code=$keyCode (${nowMs - lastMediaKeyAtMs}ms)")
            return
        }
        lastMediaKeyCode = keyCode
        lastMediaKeyAtMs = nowMs
        com.xingyuel.cockpit.storage.ProcessLogStore.log("MEDIA_KEY", "收到媒体键 code=$keyCode")
        val musicState = com.xingyuel.cockpit.music.UnifiedMusicController.state.value
        val builtinPlaying = musicState.isPlaying || musicState.isBuffering
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val systemMusicActive = runCatching { am?.isMusicActive == true }.getOrDefault(false)
        val externalPlaying = systemMusicActive && !builtinPlaying

        fun dispatchBuiltin() {
            lastMediaOwner = "BUILTIN"
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> com.xingyuel.cockpit.music.UnifiedMusicController.playNext()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> com.xingyuel.cockpit.music.UnifiedMusicController.playPrev()
                else -> com.xingyuel.cockpit.music.UnifiedMusicController.togglePlayPause()
            }
        }

        // 取消上次未触发的兜底检测
        extFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        extFallbackRunnable = null
        if (com.xingyuel.cockpit.music.UnifiedMusicController.routeExternalKey(keyCode)) return

        when {
            builtinPlaying -> {
                dispatchBuiltin()
            }
            externalPlaying -> {
                lastMediaOwner = "EXTERNAL"
                sendMediaKey(ctx, keyCode)
            }
            lastMediaOwner == "BUILTIN" && musicState.currentTrack != null && musicState.currentTrack.sourceType != com.xingyuel.cockpit.music.SourceType.EXTERNAL -> {
                dispatchBuiltin()
            }
            else -> {
                // 两边都暂停且最后一次是车外：先放行给车外，1.1s 后检测是否真正起播
                sendMediaKey(ctx, keyCode)
                if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
                    val check = Runnable {
                        val extNow = runCatching { am?.isMusicActive == true }.getOrDefault(false)
                        val biNow = com.xingyuel.cockpit.music.UnifiedMusicController.state.value.isPlaying
                        if (!extNow && !biNow && com.xingyuel.cockpit.music.UnifiedMusicController.state.value.currentTrack != null) {
                            lastMediaOwner = "BUILTIN"
                            com.xingyuel.cockpit.music.UnifiedMusicController.autoResumeLastTrack()
                            com.xingyuel.cockpit.ui.CockpitBannerBus.show("车外播放器未响应，已自动续播内置音乐")
                        }
                    }
                    extFallbackRunnable = check
                    mainHandler.postDelayed(check, 1100L)
                }
            }
        }
    }

    fun sendMediaKey(ctx: Context, keyCode: Int) {
        runCatching {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    fun resumeMusic(ctx: Context, target: MusicAutoPlayTarget) {
        val ok = when (target) {
            MusicAutoPlayTarget.BUILTIN -> runCatching {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
                com.xingyuel.cockpit.music.UnifiedMusicController.init(ctx)
                com.xingyuel.cockpit.music.UnifiedMusicController.autoResumeLastTrack()
                true
            }.getOrDefault(false)
            MusicAutoPlayTarget.NETEASE_IOT -> runCatching {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("player://netease.audioplayer/openPlayer")).apply {
                    setPackage("com.netease.cloudmusic.iot")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i)
                true
            }.getOrDefault(false)
            MusicAutoPlayTarget.KUGOU_AUTO -> runCatching {
                val i = Intent("com.byd.action.AUTOVOICE_OPEN_LYRIC").apply {
                    setPackage("com.kugou.android.auto")
                }
                ctx.sendBroadcast(i)
                true
            }.getOrDefault(false)
            MusicAutoPlayTarget.STREAM_MUSIC -> runCatching {
                val i = Intent("es.antonborri.home_widget.action.LAUNCH", Uri.parse("streammusic://")).apply {
                    setPackage("cn.aqzscn.stream_music")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i)
                sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
                true
            }.getOrDefault(false)
            MusicAutoPlayTarget.AUTO -> {
                sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
                true
            }
        }
        updateEvent(if (ok) "已发送音乐续播指令" else "音乐续播唤醒失败")
    }

    /** 在 2021 款星越L 副驾屏（Display #3）启动指定应用 */
    fun launchOnPassengerDisplay(ctx: Context, pkg: String): Boolean {
        val cleanPkg = pkg.trim()
        if (cleanPkg.isBlank()) return false
        return runCatching {
            val launch = ctx.packageManager.getLaunchIntentForPackage(cleanPkg) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            // 2021 款星越L 实车验证：#3 为副驾屏（若无 #3 则降级为当前最大外接屏）
            val targetDisplay = dm?.displays?.firstOrNull { it.displayId == 3 }
                ?: dm?.displays?.lastOrNull { it.displayId != 0 && it.displayId != 2 }
            if (targetDisplay != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val opts = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplay.displayId)
                ctx.startActivity(launch, opts.toBundle())
            } else {
                ctx.startActivity(launch)
            }
            updateEvent("已在副驾屏启动 $cleanPkg")
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun enableBluetoothSafe() {
        runCatching {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter != null && !adapter.isEnabled) {
                adapter.enable()
                updateEvent("已自动开启蓝牙")
            }
        }
    }

    private fun applyImmersiveStatusBar(hide: Boolean) {
        val pkg = appContext?.packageName ?: "com.xingyuel.cockpit"
        val cmd = if (hide) {
            "settings put global policy_control immersive.status=$pkg"
        } else {
            "settings put global policy_control null"
        }
        callbacks?.onRunAdbCommand(cmd)
    }

    private fun registerLightSensorFallback(ctx: Context) {
        if (lightSensorListener != null) return
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val light = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val v = event?.values?.firstOrNull() ?: return
                if (v.isFinite()) lastLightLux = v
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorManager = sm
        lightSensorListener = listener
        runCatching { sm.registerListener(listener, light, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    private fun unregisterLightSensorFallback() {
        val sm = sensorManager
        val l = lightSensorListener
        if (sm != null && l != null) {
            runCatching { sm.unregisterListener(l) }
        }
        lightSensorListener = null
    }

    private fun updateEvent(text: String) {
        _status.value = _status.value.copy(lastEvent = text)
    }
}
