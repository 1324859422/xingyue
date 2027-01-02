package com.xingyuel.cockpit

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.xingyuel.cockpit.ui.AsyncBtnState
import com.xingyuel.cockpit.ui.CarQuickVectorIcon
import com.xingyuel.cockpit.ui.CockpitMotion
import com.xingyuel.cockpit.ui.StatusPillButton
import com.xingyuel.cockpit.ui.WheelKeySettingsSection
import com.xingyuel.cockpit.automation.AutomationPrefs
import com.xingyuel.cockpit.automation.MusicAutoPlayTarget
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.xingyuel.cockpit.adb.LocalAdbClient
import com.xingyuel.cockpit.boot.AutoWakeService
import com.xingyuel.cockpit.bridge.ApiCallTracker
import com.xingyuel.cockpit.bridge.AutoNaviBridge
import com.xingyuel.cockpit.bridge.AutoNaviSnapshot
import com.xingyuel.cockpit.bridge.LanUploadServer
import com.xingyuel.cockpit.bridge.MediaNotificationStore
import com.xingyuel.cockpit.bridge.SteeringWheelAction
import com.xingyuel.cockpit.bridge.SteeringWheelKeyBridge
import com.xingyuel.cockpit.car.CarProfileState
import com.xingyuel.cockpit.car.CarProperties
import com.xingyuel.cockpit.car.Obd2Manager
import com.xingyuel.cockpit.car.PairedBtDevice
import com.xingyuel.cockpit.car.TripAndProfileStore
import com.xingyuel.cockpit.car.TripSummaryState
import com.xingyuel.cockpit.car.VehicleBridge
import com.xingyuel.cockpit.update.AutoUpdater
import com.xingyuel.cockpit.update.RemoteUpdateInfo
import com.xingyuel.cockpit.car.CarApiProbe
import com.xingyuel.cockpit.car.UnifiedProbeReport
import com.xingyuel.cockpit.car.VehicleSnapshot
import com.xingyuel.cockpit.cluster.ClusterDashboardView
import com.xingyuel.cockpit.cluster.ClusterLayoutStyle
import androidx.compose.ui.viewinterop.AndroidView
import com.xingyuel.cockpit.cluster.ClusterNativeView
import com.xingyuel.cockpit.cluster.ClusterOverlayConfig
import com.xingyuel.cockpit.cluster.ClusterPresentation
import com.xingyuel.cockpit.cluster.ClusterSkin
import com.xingyuel.cockpit.cluster.ClusterSkinCatalog
import com.xingyuel.cockpit.cluster.GeelyDimProjection
import com.xingyuel.cockpit.cluster.ProjectionExitOverlay
import com.xingyuel.cockpit.overlay.FloatingBallActions
import com.xingyuel.cockpit.overlay.FloatingBallService
import com.xingyuel.cockpit.sound.CustomSoundManager
import com.xingyuel.cockpit.sound.SoundAudioChannel
import com.xingyuel.cockpit.sound.SoundEvent
import com.xingyuel.cockpit.telemetry.TelemetryChartScreen
import com.xingyuel.cockpit.telemetry.TelemetryHistoryStore
import com.xingyuel.cockpit.telemetry.TelemetrySample
import com.xingyuel.cockpit.telemetry.TripRoundReport
import com.xingyuel.cockpit.telemetry.TripRoundReportOverlay
import com.xingyuel.cockpit.telemetry.buildTripRoundReport
import com.xingyuel.cockpit.ui.AppMiniIcon
import com.xingyuel.cockpit.ui.CarProfileScreen
import com.xingyuel.cockpit.ui.LiveMonitorScreen
import com.xingyuel.cockpit.ui.MonitorDetailKind
import com.xingyuel.cockpit.ui.MonitorDetailOverlay
import com.xingyuel.cockpit.automation.OneOsWheelKeyController
import com.xingyuel.cockpit.automation.GeelyNaviBridge
import com.xingyuel.cockpit.automation.KnobModeController
import com.xingyuel.cockpit.automation.SteeringAngle360Controller
import com.xingyuel.cockpit.automation.TrafficLightVoiceNotifier
import com.xingyuel.cockpit.ui.DualSeatModelingSection
import com.xingyuel.cockpit.ui.KnobModeFloatingOverlay
import com.xingyuel.cockpit.ui.SmartDrivingAssistSection
import com.xingyuel.cockpit.ui.SoundCenterScreen
import com.xingyuel.cockpit.automation.AutomationCallbacks
import com.xingyuel.cockpit.automation.AutomationEngine
import com.xingyuel.cockpit.ui.AutoStartAppsOverlay
import com.xingyuel.cockpit.ui.AutomationSettingsSection
import com.xingyuel.cockpit.ui.CarQuickIconType
import com.xingyuel.cockpit.ui.TactileIconButton
import com.xingyuel.cockpit.ui.XiaomiFloatingLevelBar
import com.xingyuel.cockpit.ui.CabinTempChip
import com.xingyuel.cockpit.ui.CarZonePopup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import com.xingyuel.cockpit.ui.AiAssistantScreen
import com.xingyuel.cockpit.ui.ClusterEditorOverlay
import com.xingyuel.cockpit.ai.DoubaoRealtimeCallManager
import com.xingyuel.cockpit.ai.AiVoiceSessionManager
import com.xingyuel.cockpit.ai.DoubaoRealtimeConfigStore
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import com.xingyuel.cockpit.ai.RealtimeCallState
import com.xingyuel.cockpit.link.CarPhoneLinkManager
import com.xingyuel.cockpit.ui.CarPhoneLinkOverlay
import com.xingyuel.cockpit.ui.InAppFilePickerOverlay
import com.xingyuel.cockpit.ui.PickerMediaFilter
import com.xingyuel.cockpit.ui.CompactTopMenuOverlay
import com.xingyuel.cockpit.ui.SettingsActionRow
import com.xingyuel.cockpit.ui.SettingsAppChoice
import com.xingyuel.cockpit.ui.SettingsGroupCard
import com.xingyuel.cockpit.ui.SettingsSwitchRow
import com.xingyuel.cockpit.ui.CockpitPalette
import com.xingyuel.cockpit.ui.CockpitUiStyle
import com.xingyuel.cockpit.ui.InterfaceStatusCenterDialog
import com.xingyuel.cockpit.ui.PermissionCheckCenterDialog
import com.xingyuel.cockpit.ui.PermissionCheckItem
import com.xingyuel.cockpit.ui.MusicAppEntry
import com.xingyuel.cockpit.ui.NapModeOverlay
import com.xingyuel.cockpit.ui.RedesignedMediaCard
import com.xingyuel.cockpit.ui.SteeringWheelSection
import com.xingyuel.cockpit.ui.SystemStartupAndDebugSection
import com.xingyuel.cockpit.ui.ProfileDatePickerOverlay
import com.xingyuel.cockpit.ui.UiStylePickerButton
import com.xingyuel.cockpit.ui.UiStylePickerOverlay
import com.xingyuel.cockpit.ui.V8TelemetryStrip
import com.xingyuel.cockpit.ui.CockpitBannerBus
import com.xingyuel.cockpit.ui.FloatingCapsuleBus
import com.xingyuel.cockpit.ui.FloatingCapsuleMenu
import com.xingyuel.cockpit.ui.GlobalFloatingCapsuleOverlay
import com.xingyuel.cockpit.automation.SeatMotorController
import com.xingyuel.cockpit.ui.CockpitBannerTone
import com.xingyuel.cockpit.ui.bubbleClickable
import com.xingyuel.cockpit.ui.LocalCompactLayout
import com.xingyuel.cockpit.ui.noRippleClickable
import com.xingyuel.cockpit.ui.heatLevelColor
import com.xingyuel.cockpit.ui.resolveCockpitPalette
import com.xingyuel.cockpit.ui.ventLevelColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.sin

data class InstalledAppItem(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap? = null
)

private data class UiPalette(
    val bgMain: Color,
    val bgPanel: Color,
    val bgCard: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val danger: Color
)

class MainActivity : ComponentActivity() {

    companion object {
        @Volatile
        private var crashHandlerInstalled: Boolean = false
        @Volatile
        var isDimActiveForCrash: Boolean = false
    }

    private lateinit var bridge: VehicleBridge
    private lateinit var obd2: Obd2Manager
    private lateinit var historyStore: TelemetryHistoryStore
    private lateinit var adbClient: LocalAdbClient
    private lateinit var soundManager: CustomSoundManager
    private lateinit var autoNaviBridge: AutoNaviBridge
    private lateinit var profileStore: TripAndProfileStore
    private lateinit var lanServer: LanUploadServer
    private var clusterPresentation: ClusterPresentation? = null
    private var dimSwitchActive: Boolean = false
    private var activeToast: Toast? = null

    private fun showQuickToast(msg: String) {
        CockpitBannerBus.show(msg)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (OneOsWheelKeyController.onActivityKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bridge = VehicleBridge(this)
        obd2 = Obd2Manager(this)
        historyStore = TelemetryHistoryStore(this)
        adbClient = LocalAdbClient(this)
        soundManager = CustomSoundManager(this)
        autoNaviBridge = AutoNaviBridge(this).also { it.register() }
        profileStore = TripAndProfileStore(this)
        SteeringWheelKeyBridge.init(this)
        com.xingyuel.cockpit.sound.UiClickSoundEngine.init(this)
        com.xingyuel.cockpit.boot.CockpitKeepAliveService.startSafely(this)

        val prefs = getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        // V15.41.0 启动与版本更新防黑屏自检：覆盖安装更新或上次异常退出时，强制向 DIM 发送 0 恢复原厂仪表
        val curVersionCode = runCatching {
            packageManager.getPackageInfo(packageName, 0).longVersionCode
        }.getOrDefault(0L)
        val lastVersionCode = prefs.getLong("last_app_version_code", -1L)
        val upgraded = curVersionCode > 0L && lastVersionCode != curVersionCode
        if (upgraded) {
            prefs.edit().putLong("last_app_version_code", curVersionCode).apply()
        }
        if (prefs.getBoolean("cluster_dirty_exit", false) || upgraded) {
            prefs.edit().putBoolean("cluster_dirty_exit", false).apply()
            runCatching {
                GeelyDimProjection.setProjection(false, this, 0)
            }
        }
        // V15.14.0 全局崩溃兜底：发生未捕获异常时同步标记并紧急恢复原厂仪表
        installClusterCrashFailsafe(applicationContext)
        if (prefs.getBoolean("auto_wake_enabled", false)) {
            AutoWakeService.start(this)
        }
        if (prefs.getBoolean("floating_ball_enabled", false) && Settings.canDrawOverlays(this)) {
            runCatching { startService(Intent(this, FloatingBallService::class.java)) }
        }
        // V15.68 若用户开启「启动自动投屏」，启动即强制先归 DIM=0 初始化（即使原本是 0 也发一次），
        // 再使用上次保存的 active_skin_id 与 cast_display_id 重新投射
        if (prefs.getBoolean("auto_cast_on_launch", false)) {
            fun tryAutoCast() {
                runCatching {
                    if (clusterPresentation != null) return@runCatching
                    val displays = listDisplays()
                    val savedDispId = prefs.getInt("cast_display_id", -1)
                    val targetId = displays.firstOrNull { it.displayId == savedDispId }?.displayId
                        ?: displays.firstOrNull { it.displayId == 2 }?.displayId
                        ?: displays.firstOrNull { it.displayId == 1 }?.displayId
                    if (targetId != null) {
                        val savedSkinId = prefs.getString("active_skin_id", null)
                        val allSkins = ClusterSkinCatalog.loadAllSkins(this)
                        val skin = allSkins.firstOrNull { it.id == savedSkinId } ?: allSkins.first()
                        GeelyDimProjection.currentMode = GeelyDimProjection.currentMode.takeIf { it in 1..4 } ?: 3
                        startClusterCast(targetId, skin, VehicleSnapshot())
                    }
                }
            }
            Thread {
                runCatching { GeelyDimProjection.setProjection(false, applicationContext, 0) }
                runCatching { Thread.sleep(320L) }
                window.decorView.postDelayed({ tryAutoCast() }, 700L)
                window.decorView.postDelayed({ if (clusterPresentation == null) tryAutoCast() }, 2200L)
            }.start()
        }

        lanServer = LanUploadServer(
            soundDirProvider = { soundManager.getPrimarySoundDir() },
            onFileSaved = { fileName ->
                showQuickToast("局域网已收到新音效：$fileName")
            }
        )
        val connected = bridge.tryConnect()

        setContent {
            // 针对星越L 1920x720 160dpi 低密度车机屏自动放大到 CarPlay 标准尺寸
            val cfg = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val targetDensity = if (cfg.screenWidthDp >= 1000 && baseDensity.density <= 1.35f) {
                Density(density = 1.75f, fontScale = 1.0f)
            } else {
                baseDensity
            }

            CompositionLocalProvider(LocalDensity provides targetDensity) {
                CockpitApp(
                    initialConnected = connected,
                    obd2 = obd2,
                    historyStore = historyStore,
                    adbClient = adbClient,
                    soundManager = soundManager,
                    autoNaviBridge = autoNaviBridge,
                    profileStore = profileStore,
                    lanServer = lanServer,
                    onReadVolumePercent = { getMusicVolumePercent() },
                    onSetVolumePercent = { pct -> setMusicVolumePercent(pct) },
                    onReadDisplays = { listDisplays() },
                    onStartCast = { displayId, skin, snapshot -> startClusterCast(displayId, skin, snapshot) },
                    onStopCast = { stopClusterCast() },
                    onUpdateCast = { snapshot, skin ->
                        clusterPresentation?.updateSkin(skin)
                        clusterPresentation?.updateSnapshot(snapshot)
                    },
                    onBridge = bridge,
                    onToast = { msg -> showQuickToast(msg) },
                    onSendMediaKeyFallback = { keyCode -> dispatchMediaKeyFallback(keyCode) },
                    onAdjustVolumeFallback = { delta -> adjustMusicVolumeFallback(delta) },
                    onSetWindowBrightness = { level -> setAppBrightness(level) },
                    onToggleFloatingBall = { enable -> toggleFloatingBall(enable) },
                    onLoadApps = { loadInstalledApps() },
                    onLaunchApp = { pkg -> launchPackage(pkg) },
                    onOpenSystemIntent = { tag -> openSystemOrDebugShortcut(tag) }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !com.xingyuel.cockpit.ui.AvmSideDockController.isAvmWindowOpen.value) {
            enableImmersiveFullscreen()
        }
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun dispatchMediaKeyFallback(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0)
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
        }
        runCatching {
            sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, down))
            sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, up))
        }
    }

    private fun getMusicVolumePercent(): Int {
        return runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                return@runCatching 0
            }
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((cur * 100f) / max).toInt().coerceIn(0, 100)
        }.getOrDefault(60)
    }

    private fun setMusicVolumePercent(percent: Int) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    private fun adjustMusicVolumeFallback(delta: Int) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val dir = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        }
    }

    private fun setAppBrightness(value: Float) {
        val clamped = value.coerceIn(0.08f, 1.0f)
        val lp = window.attributes
        lp.screenBrightness = clamped
        window.attributes = lp
        if (Settings.System.canWrite(this)) {
            runCatching {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, (clamped * 255).toInt().coerceIn(15, 255))
            }
        }
    }

    private fun toggleFloatingBall(enable: Boolean): Boolean {
        val prefs = getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        if (!enable) {
            prefs.edit().putBoolean("floating_ball_enabled", false).apply()
            stopService(Intent(this, FloatingBallService::class.java))
            return false
        }
        if (!Settings.canDrawOverlays(this)) {
            showQuickToast("请先开启“悬浮窗权限”，再打开小白点")
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            return false
        }
        prefs.edit().putBoolean("floating_ball_enabled", true).apply()
        runCatching { startService(Intent(this, FloatingBallService::class.java)) }
        return true
    }

    private fun listDisplays(): List<Display> {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.toList()
    }

    private fun drawableToImageBitmap(drawable: Drawable?): ImageBitmap? {
        if (drawable == null) return null
        return runCatching {
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        }.getOrNull()
    }

    private fun loadInstalledApps(): List<InstalledAppItem> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, 0)
                .map { ri ->
                    val label = ri.loadLabel(pm).toString()
                    val pkg = ri.activityInfo.packageName
                    val icon = drawableToImageBitmap(runCatching { ri.loadIcon(pm) }.getOrNull())
                    InstalledAppItem(label, pkg, icon)
                }
                .filter { it.packageName != packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.label }
        }.getOrDefault(emptyList())
    }

    private fun launchPackage(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) runCatching { startActivity(launch) }
        else showQuickToast("车机未安装：$pkg")
    }

    private fun openSystemOrDebugShortcut(tag: String) {
        val ok = when (tag) {
            "overlay" -> runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                true
            }.getOrDefault(false)
            "launcher" -> runCatching {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                true
            }.getOrElse {
                runCatching {
                    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    startActivity(Intent.createChooser(home, "选择车机默认桌面"))
                    true
                }.getOrDefault(false)
            }
            "developer" -> runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                true
            }.getOrElse {
                runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)); true }.getOrDefault(false)
            }
            "wifi" -> runCatching {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                true
            }.getOrDefault(false)
            "apps" -> runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS))
                true
            }.getOrDefault(false)
            "display" -> runCatching {
                startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                true
            }.getOrDefault(false)
            "a11y" -> runCatching {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                true
            }.getOrDefault(false)
            "notify" -> runCatching {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                true
            }.getOrElse {
                runCatching { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); true }.getOrDefault(false)
            }
            "write_settings" -> runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                true
            }.getOrDefault(false)
            "app_info" -> runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                true
            }.getOrDefault(false)
            else -> false
        }
        if (!ok) showQuickToast("当前车机系统未开放该原生入口")
    }

    private fun startClusterCast(displayId: Int, skin: ClusterSkin, snapshot: VehicleSnapshot): Boolean {
        stopClusterCast(userInitiated = false)
        val display = listDisplays().firstOrNull { it.displayId == displayId } ?: return false
        if (displayId == 2) {
            // V15.54 异步复位并激活 DIM，避免在主线程 sleep 260ms 造成按钮卡顿
            val targetMode = GeelyDimProjection.currentMode
            dimSwitchActive = true
            Thread {
                runCatching { GeelyDimProjection.setProjection(false, applicationContext, 0) }
                runCatching { Thread.sleep(160L) }
                val ok = GeelyDimProjection.setProjection(true, applicationContext, targetMode)
                dimSwitchActive = ok
                if (!ok) {
                    runOnUiThread { showQuickToast("DIM 未开启，请检查模式") }
                }
            }.start()
        }
        com.xingyuel.cockpit.boot.CockpitKeepAliveService.markClusterCasting(this, true)
        if (com.xingyuel.cockpit.boot.CockpitKeepAliveService.consumeWhitelistHintIfNeeded(this)) {
            CockpitBannerBus.show("检测到仪表投射曾被车机内存清理中断，请将 Binz小助手 加入清理白名单", CockpitBannerTone.INFO)
        }
        val pres = ClusterPresentation.createAndShow(this, display, skin, snapshot) {
            runOnUiThread {
                stopClusterCast()
                showQuickToast("已长按 3 秒退出投射")
            }
        }
        if (pres == null) {
            if (dimSwitchActive) {
                val appCtx = applicationContext
                dimSwitchActive = false
                Thread {
                    runCatching { GeelyDimProjection.setProjection(false, appCtx, 0) }
                }.start()
            }
            showQuickToast("投射失败：请先在「权限自检」授予悬浮窗权限")
            return false
        }
        clusterPresentation = pres
        isDimActiveForCrash = dimSwitchActive || (displayId == 2)
        getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("cluster_dirty_exit", true)
            .putBoolean("cast_active", true)
            .putBoolean("cast_user_closed", false)
            .putInt("cast_display_id", displayId)
            .putString("cast_skin_id", skin.id)
            .apply()
        com.xingyuel.cockpit.boot.CockpitKeepAliveService.startSafely(this)
        // V14.5.2 移除右上角冗余红色悬浮退出钮：#0/#3 可直接长按画面 3 秒退出，#2 仪表可在投射页内一键关闭
        ProjectionExitOverlay.dismiss(this)
        // V14.6.0 去掉星越L上过大的系统 Toast 弹框；仅在 DIM 切换异常时给出简短提示
        if ((displayId == 1 || displayId == 2) && !dimSwitchActive) {
            showQuickToast("DIM 未开启，请检查模式")
        }
        return true
    }

    private fun installClusterCrashFailsafe(appCtx: Context) {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                com.xingyuel.cockpit.storage.CrashLogStore.recordCrash(appCtx, thread, throwable)
            }
            runCatching {
                val casting = isDimActiveForCrash || ClusterOverlayConfig.activePresentation?.get() != null
                if (casting) {
                    appCtx.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("cluster_dirty_exit", true)
                        .commit()
                    GeelyDimProjection.setProjection(false, appCtx, 0)
                    isDimActiveForCrash = false
                }
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun stopClusterCast(userInitiated: Boolean = true) {
        ProjectionExitOverlay.dismiss(this)
        com.xingyuel.cockpit.boot.CockpitKeepAliveService.markClusterCasting(this, false)
        runCatching { clusterPresentation?.dismiss() }
        clusterPresentation = null
        ClusterOverlayConfig.activePresentation = null
        // V15.54 异步发送 DIM 复位 0，避免退出投射时阻塞主线程 UI
        if (dimSwitchActive || GeelyDimProjection.isAvailable()) {
            val appCtx = applicationContext
            Thread {
                runCatching { GeelyDimProjection.setProjection(false, appCtx, 0) }
            }.start()
        }
        dimSwitchActive = false
        isDimActiveForCrash = false
        getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("cluster_dirty_exit", false)
            .apply {
                if (userInitiated) {
                    putBoolean("cast_active", false)
                    putBoolean("cast_user_closed", true)
                }
            }
            .apply()
    }

    override fun onDestroy() {
        // V15.98 仅清理窗口句柄，不覆盖 cast_active 状态，方便下次启动/重启车机自动恢复投屏
        stopClusterCast(userInitiated = false)
        historyStore.flush()
        obd2.disconnect()
        adbClient.disconnect()
        soundManager.release()
        autoNaviBridge.unregister()
        lanServer.stop()
        bridge.release()
        super.onDestroy()
    }
}

private data class InteractiveSvcRow(
    val title: String,
    val desc: String,
    val ok: Boolean,
    val actionLabel: String,
    val onAction: () -> Unit
)

private enum class CockpitTab(val title: String, val icon: String) {
    HOME("首页看板", "⌂"),
    OVERVIEW("实时监控", "◎"),
    CLUSTER("仪表投射", "▣"),
    WALLPAPER("壁纸屏保", "◫"),
    CONTROL("车控开关", "◈"),
    SOUND("音效提示", "♪"),
    AI_ASSISTANT("AI助手", "✦"),
    PROFILE("爱车档案", "☰"),
    TOOLS("系统设置", "⚙");

    val shortTitle: String get() = when (this) {
        HOME -> "首页"
        OVERVIEW -> "监控"
        CLUSTER -> "仪表"
        WALLPAPER -> "壁纸"
        CONTROL -> "车控"
        SOUND -> "音效"
        AI_ASSISTANT -> "AI"
        PROFILE -> "爱车"
        TOOLS -> "设置"
    }
}

@Composable
private fun CockpitApp(
    initialConnected: Boolean,
    obd2: Obd2Manager,
    historyStore: TelemetryHistoryStore,
    adbClient: LocalAdbClient,
    soundManager: CustomSoundManager,
    autoNaviBridge: AutoNaviBridge,
    profileStore: TripAndProfileStore,
    lanServer: LanUploadServer,
    onReadVolumePercent: () -> Int,
    onSetVolumePercent: (Int) -> Unit,
    onReadDisplays: () -> List<Display>,
    onStartCast: (Int, ClusterSkin, VehicleSnapshot) -> Boolean,
    onStopCast: () -> Unit,
    onUpdateCast: (VehicleSnapshot, ClusterSkin) -> Unit,
    onBridge: VehicleBridge,
    onToast: (String) -> Unit,
    onSendMediaKeyFallback: (Int) -> Unit,
    onAdjustVolumeFallback: (Int) -> Unit,
    onSetWindowBrightness: (Float) -> Unit,
    onToggleFloatingBall: (Boolean) -> Boolean,
    onLoadApps: () -> List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    onOpenSystemIntent: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }

    var darkMode by remember { mutableStateOf(prefs.getBoolean("dark_mode", true)) }
    var themeWipeTargetDark by remember { mutableStateOf(darkMode) }
    var themeWipeSeq by remember { mutableIntStateOf(0) }
    val themeWipeProgress = remember { androidx.compose.animation.core.Animatable(1f) }
    var lastObservedDark by remember { mutableStateOf(darkMode) }
    LaunchedEffect(darkMode) {
        if (darkMode != lastObservedDark) {
            lastObservedDark = darkMode
            themeWipeTargetDark = darkMode
            themeWipeSeq++
            themeWipeProgress.snapTo(0f)
            themeWipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 2400,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
            )
        }
    }
    var layoutOrientMode by remember { mutableStateOf(prefs.getString("layout_orient_mode", "auto") ?: "auto") }
    LaunchedEffect(layoutOrientMode) {
        val act = context as? Activity ?: return@LaunchedEffect
        act.requestedOrientation = when (layoutOrientMode) {
            "port" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "land" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }
    var eyeCareFilter by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf(0.95f) }
    var uiStyle by remember { mutableStateOf(CockpitUiStyle.fromId(prefs.getString("ui_style", "deep_blue"))) }
    val v8Palette = resolveCockpitPalette(uiStyle, darkMode)
    val prevV8Palette = resolveCockpitPalette(uiStyle, !darkMode)
    // 搭配 2.4s 色块羽化扫描遮罩，色板本身在 650ms 内完成衔接，避免长时间“灰底灰字”浑浊期
    val themeAnimSpec = androidx.compose.animation.core.tween<Color>(durationMillis = 650)
    val animBgMain by androidx.compose.animation.animateColorAsState(v8Palette.bgMain, themeAnimSpec, label = "theme_bgMain")
    val animBgPanel by androidx.compose.animation.animateColorAsState(v8Palette.bgPanel, themeAnimSpec, label = "theme_bgPanel")
    val animBgCard by androidx.compose.animation.animateColorAsState(v8Palette.bgCard, themeAnimSpec, label = "theme_bgCard")
    val animBorder by androidx.compose.animation.animateColorAsState(v8Palette.border, themeAnimSpec, label = "theme_border")
    val animTextPrimary by androidx.compose.animation.animateColorAsState(v8Palette.textPrimary, themeAnimSpec, label = "theme_textPrimary")
    val animTextSecondary by androidx.compose.animation.animateColorAsState(v8Palette.textSecondary, themeAnimSpec, label = "theme_textSecondary")
    val animAccent by androidx.compose.animation.animateColorAsState(v8Palette.accent, themeAnimSpec, label = "theme_accent")
    val animAccentSoft by androidx.compose.animation.animateColorAsState(v8Palette.accentSoft, themeAnimSpec, label = "theme_accentSoft")
    val animDanger by androidx.compose.animation.animateColorAsState(v8Palette.danger, themeAnimSpec, label = "theme_danger")
    val ui = UiPalette(
        bgMain = animBgMain,
        bgPanel = animBgPanel,
        bgCard = animBgCard,
        border = animBorder,
        textPrimary = animTextPrimary,
        textSecondary = animTextSecondary,
        accent = animAccent,
        accentSoft = animAccentSoft,
        danger = animDanger
    )
    var showApiCenter by remember { mutableStateOf(false) }
    var showPermissionCenter by remember { mutableStateOf(false) }
    var showServiceStatusDialog by remember { mutableStateOf(false) }
    var showAutoStartOverlay by remember { mutableStateOf(false) }
    var editingClusterSkin by remember { mutableStateOf<ClusterSkin?>(null) }
    var clusterLayoutTick by remember { mutableIntStateOf(0) }
    var aiVoiceTriggerToken by remember { mutableIntStateOf(0) }
    var showCompactTopMenu by remember { mutableStateOf(false) }
    var layoutDragLocked by remember { mutableStateOf(prefs.getBoolean("layout_drag_locked", true)) }
    var autoWifiOn by remember { mutableStateOf(prefs.getBoolean("auto_wifi_on", false)) }
    var amapAutoDayNight by remember { mutableStateOf(prefs.getBoolean("amap_auto_day_night", false)) }
    var sysDarkModeKeep by remember { mutableStateOf(prefs.getBoolean("sys_dark_mode_keep", false)) }
    var floatingTrafficLight by remember { mutableStateOf(prefs.getBoolean("floating_traffic_light", false)) }
    var autoEcoOn by remember { mutableStateOf(prefs.getBoolean("auto_eco_on", false)) }
    var autoSunshadeOn by remember { mutableStateOf(prefs.getBoolean("auto_sunshade_on", false)) }
    var passSeatWelcome by remember { mutableStateOf(prefs.getBoolean("pass_seat_welcome", false)) }
    var hideClusterMediaNav by remember { mutableStateOf(prefs.getBoolean("hide_cluster_media_nav", false)) }
    var showUiStylePicker by remember { mutableStateOf(false) }
    var activeMonitorDetail by remember { mutableStateOf<MonitorDetailKind?>(null) }
    var profileDatePickerMode by remember { mutableStateOf<String?>(null) }
    var showVinEditor by remember { mutableStateOf(false) }
    var vinInputText by remember { mutableStateOf("") }
    var availableUpdate by remember { mutableStateOf<RemoteUpdateInfo?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0) }
    var updateDownloadedBytes by remember { mutableStateOf(0L) }
    var updateTotalBytes by remember { mutableStateOf(0L) }
    var updateJob by remember { mutableStateOf<Job?>(null) }
    var updateStatusText by remember { mutableStateOf("") }
    var updateDialogVisible by remember { mutableStateOf(false) }
    var castToggleBusy by remember { mutableStateOf(false) }
    var showLinkOverlay by remember { mutableStateOf(false) }
    var showLinkFilePickerOverlay by remember { mutableStateOf(false) }
    var showAdbTerminalModal by remember { mutableStateOf(false) }
    var quickHudPopover by remember { mutableStateOf<String?>(null) }
    var quickHudTouchTick by remember { mutableIntStateOf(0) }
    var volAnchorCenterX by remember { mutableFloatStateOf(0f) }
    var brightAnchorCenterX by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(quickHudPopover, quickHudTouchTick) {
        if (quickHudPopover != null) {
            kotlinx.coroutines.delay(3500L)
            quickHudPopover = null
        }
    }
    val linkState by CarPhoneLinkManager.state.collectAsState()
    val globalRtCallState by DoubaoRealtimeCallManager.callState.collectAsState()
    val globalContActive by AiVoiceSessionManager.continuousModeActive.collectAsState()
    var floatCapsuleX by remember { mutableFloatStateOf(0f) }
    var floatCapsuleY by remember { mutableFloatStateOf(0f) }

    var permTick by remember { mutableStateOf(0) }
    var sensorProbeText by remember { mutableStateOf<String?>(null) }
    var unifiedProbeReport by remember { mutableStateOf<UnifiedProbeReport?>(null) }
    var unifiedProbeLoading by remember { mutableStateOf(false) }
    var unifiedProbeTab by remember { mutableStateOf(0) }

    fun launchUnifiedProbe(initialTab: Int = 0) {
        if (unifiedProbeLoading) return
        unifiedProbeTab = initialTab
        unifiedProbeLoading = true
        unifiedProbeReport = UnifiedProbeReport(
            clusterTab = "正在反射探测飞屏接口 (dimprotocol / ecarx_multidisplay / DimInteraction)...",
            gearDoorTab = "正在读取挡位/门控实时原始值与系统常量...",
            tpmsSensorTab = "正在反射读取胎压与全车传感器常量...",
            adbTab = "正在通过 ADB 拉取系统服务与屏幕信息...",
            savedPath = ""
        )
        scope.launch {
            try {
                val diag = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { onBridge.interfaceSnapshot() }
                val (cTab, gTab, tTab) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    Triple(
                        CarApiProbe.probeClusterSection(),
                        CarApiProbe.probeGearDoorSection(onBridge),
                        CarApiProbe.probeTpmsSensorSection()
                    )
                }
                val aTab = if (adbClient.isConnected) {
                    val svcs = adbClient.execShell("service list")
                    val disps = adbClient.execShell("dumpsys display | grep -E 'mDisplayId=|DisplayDeviceInfo' | head -n 20")
                    buildString {
                        appendLine("【ADB 服务列表】命令成功=${svcs.ok}（列出不代表已授权）")
                        appendLine(svcs.output.trim().ifBlank { if (svcs.ok) "(无匹配)" else "(执行失败)" })
                        appendLine()
                        appendLine("【ADB 屏幕信息】")
                        appendLine(disps.output.trim().ifBlank { if (disps.ok) "(无输出)" else "(执行失败)" })
                    }.trim()
                } else {
                    "【ADB 未连接】连上本机 ADB 后点此可同步拉取系统服务与屏幕详情。"
                }
                val fullVehTab = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    CarApiProbe.probeFullVehicleInterfaces(context)
                }
                val fullText = buildString {
                    appendLine(diag)
                    appendLine("=== 1. 飞屏接口 ===\n$cTab\n")
                    appendLine("=== 2. 挡位与门控 ===\n$gTab\n")
                    appendLine("=== 3. 胎压与传感器 ===\n$tTab\n")
                    appendLine("=== 4. ADB 原始 ===\n$aTab\n")
                    appendLine("=== 5. 空调/驾驶模式/遮阳帘/座椅/保养 候选常量与方法（未验证写入） ===\n$fullVehTab\n")
                }
                val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    CarApiProbe.saveFullReport(context, fullText)
                }
                if (unifiedProbeReport != null) {
                    unifiedProbeReport = UnifiedProbeReport(cTab, gTab, tTab, aTab, saved, diag)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = "探测未完成 · ${e.javaClass.simpleName}，请刷新"
                if (unifiedProbeReport != null) unifiedProbeReport = UnifiedProbeReport(error,error,error,error,"",error)
            } finally {
                unifiedProbeLoading = false
            }
        }
    }
    var cachedSensorScan by remember { mutableStateOf("") }
    var winterSceneActive by remember { mutableStateOf(false) }
    var summerSceneActive by remember { mutableStateOf(false) }
    var trunkLastCmdText by remember { mutableStateOf("") }
    var napActive by remember { mutableStateOf(false) }
    var napRemainSec by remember { mutableStateOf(1800) }
    var napChimeOn by remember { mutableStateOf(true) }
    var volumePercent by remember { mutableStateOf(onReadVolumePercent()) }
    var lastLocalVolTouchMs by remember { mutableStateOf(0L) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (System.currentTimeMillis() - lastLocalVolTouchMs > 450L) {
                    val live = onReadVolumePercent()
                    if (live != volumePercent) volumePercent = live
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
        }
        runCatching { context.registerReceiver(receiver, filter) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(350L)
            if (System.currentTimeMillis() - lastLocalVolTouchMs > 550L) {
                val live = onReadVolumePercent()
                if (live != volumePercent) volumePercent = live
            }
        }
    }
    var isMusicPlaying by remember { mutableStateOf(true) }
    var selectedMusicSource by remember { mutableStateOf(prefs.getString("music_src", "网易云音乐") ?: "网易云音乐") }
    var autoNaviSnap by remember { mutableStateOf(AutoNaviSnapshot()) }
    var nowPlaying by remember { mutableStateOf(MediaNotificationStore.nowPlaying) }
    var tripSummary by remember { mutableStateOf(TripSummaryState()) }
    var carProfile by remember { mutableStateOf(profileStore.loadProfile()) }
    var lanRunning by remember { mutableStateOf(lanServer.isRunning) }
    var doorAlertSec by remember { mutableStateOf(soundManager.doorAlertSeconds) }
    var prevDoorFl by remember { mutableStateOf(false) }
    var prevDoorFr by remember { mutableStateOf(false) }
    var prevDoorRl by remember { mutableStateOf(false) }
    var prevDoorRr by remember { mutableStateOf(false) }
    var doorFlTicks by remember { mutableStateOf(0) }
    var doorFrTicks by remember { mutableStateOf(0) }
    var doorRlTicks by remember { mutableStateOf(0) }
    var doorRrTicks by remember { mutableStateOf(0) }
    var prevTrunkOpen by remember { mutableStateOf(false) }
    var prevTurnLeft by remember { mutableStateOf(false) }
    var prevTurnRight by remember { mutableStateOf(false) }
    var lastTpmsWarnMs by remember { mutableStateOf(0L) }
    var trunkOpenTicks by remember { mutableStateOf(0) }
    var doorPollReadyCount by remember { mutableStateOf(0) }
    var gearPollReadyCount by remember { mutableStateOf(0) }

    // 左侧菜单栏也支持长按上下拖动排序并持久化
    val defaultNavOrder = remember { CockpitTab.values().toList() }
    var navTabOrder by remember {
        val raw = prefs.getString("nav_tab_order", null)
        val parsed = raw?.split(",")?.mapNotNull { name ->
            CockpitTab.values().firstOrNull { it.name == name }
        }.orEmpty()
        val finalTabs = if (parsed.size == defaultNavOrder.size && parsed.toSet().size == defaultNavOrder.size) {
            parsed
        } else {
            defaultNavOrder
        }
        mutableStateOf(finalTabs)
    }

    // V15.12.0 精简首页 6 大核心卡（已彻底移除胎压/方向盘/0分行程/清内存等低频重复卡片），长按自由互换
    val defaultHomeOrder = remember {
        listOf("clock", "media", "telemetry", "seat_trunk", "scenes", "nav_dock")
    }
    var homeCardOrder by remember {
        val raw = prefs.getString("home_card_order", null)
        val parsed = raw?.split(",")?.filter { it in defaultHomeOrder }.orEmpty()
        val finalOrder = if (parsed.size == defaultHomeOrder.size && parsed.toSet().size == defaultHomeOrder.size) {
            parsed
        } else {
            defaultHomeOrder
        }
        mutableStateOf(finalOrder)
    }

    val defaultControlOrder = remember {
        emptyList<String>()
    }
    var controlCardOrder by remember {
        val raw = prefs.getString("control_card_order", null)
        val parsed = raw?.split(",")?.filter { it in defaultControlOrder }.orEmpty()
        val finalOrder = if (parsed.size == defaultControlOrder.size && parsed.toSet().size == defaultControlOrder.size) {
            parsed
        } else {
            defaultControlOrder
        }
        mutableStateOf(finalOrder)
    }
    var showStartupCheck by remember { mutableStateOf(true) }
    var startupCheckStep by remember { mutableStateOf(0) }
    var activeScreensaverPath by remember { mutableStateOf<String?>(null) }
    var adbLogs by remember { mutableStateOf(listOf<com.xingyuel.cockpit.ui.AdbLogEntry>()) }
    var startupAutoCloseSec by remember { mutableStateOf<Int?>(null) }

    // 本机 ADB 状态
    var adbConnected by remember { mutableStateOf(adbClient.isConnected) }
    var adbStatusText by remember { mutableStateOf(adbClient.statusText) }
    var adbBusy by remember { mutableStateOf(false) }

    // 音效与温控自动化状态
    var soundMasterOn by remember { mutableStateOf(soundManager.masterEnabled) }
    var soundNavChannel by remember { mutableStateOf(soundManager.useNavChannel) }
    var soundVersion by remember { mutableStateOf(0) }
    var autoClimateOn by remember { mutableStateOf(prefs.getBoolean("auto_climate_on", false)) }
    var autoSeatLevel by remember { mutableStateOf(prefs.getInt("auto_seat_level", 2).coerceIn(1, 3)) }
    var autoClimateDone by remember { mutableStateOf(false) }

    // 上车自启与唤醒保活配置
    var autoWakeEnabled by remember { mutableStateOf(prefs.getBoolean("auto_wake_enabled", false)) }
    var autoStart by remember { mutableStateOf(prefs.getBoolean("auto_start", false)) }
    var skipIfRunning by remember { mutableStateOf(prefs.getBoolean("auto_start_skip_running", true)) }
    var autoStartPkgs by remember { mutableStateOf(prefs.getStringSet("auto_start_pkgs", emptySet())?.toSet() ?: emptySet()) }

    // 方向盘按键状态轮询版本号
    var wheelVersion by remember { mutableStateOf(SteeringWheelKeyBridge.versionCounter) }

    var activeTab by remember { mutableStateOf(CockpitTab.HOME) }
    val knobOverlayState by KnobModeController.overlayState.collectAsState()
    val geelyNaviSnap by GeelyNaviBridge.snapshot.collectAsState()
    LaunchedEffect(geelyNaviSnap.trafficLightStatus, geelyNaviSnap.trafficLightCountdown) {
        val tlStatus = geelyNaviSnap.trafficLightStatus
        if (tlStatus == 0) {
            TrafficLightVoiceNotifier.shouldTrigger(0)
        } else {
            val tlEvent = when (tlStatus) {
                2 -> SoundEvent.TRAFFIC_RED
                5 -> SoundEvent.TRAFFIC_GREEN
                8 -> SoundEvent.TRAFFIC_YELLOW
                else -> null
            }
            if (tlEvent != null && soundManager.isEventEnabled(tlEvent) && TrafficLightVoiceNotifier.shouldTrigger(tlStatus)) {
                soundManager.play(tlEvent)
            }
        }
    }
    DisposableEffect(context) {
        KnobModeController.ensureLoaded(context)
        SteeringAngle360Controller.ensureLoaded(context)
        SeatMotorController.ensureLoaded(context)
        if (com.xingyuel.cockpit.boot.CockpitKeepAliveService.consumeWhitelistHintIfNeeded(context)) {
            CockpitBannerBus.show("检测到仪表投射曾被车机一键清理中断，建议将 Binz小助手 加入系统清理白名单", CockpitBannerTone.INFO)
        }
        TrafficLightVoiceNotifier.ensureLoaded(context)
        KnobModeController.onAdjustTemp = { deltaHalf ->
            val curTemp = (onBridge.readHvacLiveState().driverTempC ?: 22.0f)
            val next = (curTemp + deltaHalf * 0.5f).coerceIn(16.0f, 30.0f)
            onBridge.setHvacTemp(1, next)
            onBridge.setHvacTemp(4, next)
        }
        KnobModeController.onAdjustFan = { delta ->
            val curFan = onBridge.readHvacLiveState().fanLevel
            if (curFan != null) onBridge.setHvacFanLevel((curFan + delta).coerceIn(1, 9))
        }
        KnobModeController.onOpenDriveMode = {
            CockpitBannerBus.show("旋钮模式：已切换至驾驶模式调节")
        }
        onDispose {
            KnobModeController.onAdjustTemp = null
            KnobModeController.onAdjustFan = null
            KnobModeController.onOpenDriveMode = null
        }
    }
    DisposableEffect(context) {
        AiVoiceSessionManager.ensureLoaded(context)
        AiVoiceSessionManager.globalCommandHandler = { intent ->
            when (intent) {
                is AiVoiceSessionManager.GlobalVoiceIntent.OpenRealtimeCall -> {
                    val rtCfg = DoubaoRealtimeConfigStore.load(context)
                    if (rtCfg.isConfigured) {
                        val ok = DoubaoRealtimeCallManager.start(rtCfg, context)
                        if (ok) AiVoiceSessionManager.stopContinuousFromOverlay()
                        ok
                    } else {
                        activeTab = CockpitTab.AI_ASSISTANT
                        false
                    }
                }
                is AiVoiceSessionManager.GlobalVoiceIntent.HangupRealtimeCall -> {
                    DoubaoRealtimeCallManager.stop()
                    true
                }
                is AiVoiceSessionManager.GlobalVoiceIntent.SwitchToContinuous -> {
                    DoubaoRealtimeCallManager.stop()
                    activeTab = CockpitTab.AI_ASSISTANT
                    true
                }
                is AiVoiceSessionManager.GlobalVoiceIntent.StopContinuous -> {
                    AiVoiceSessionManager.stopContinuousFromOverlay()
                    true
                }
                is AiVoiceSessionManager.GlobalVoiceIntent.OpenTab -> {
                    val target = when (intent.tabKey) {
                        "OVERVIEW" -> CockpitTab.HOME
                        "MONITOR" -> CockpitTab.OVERVIEW
                        "CLUSTER_CAST" -> CockpitTab.CLUSTER
                        "WALLPAPER" -> CockpitTab.WALLPAPER
                        "CONTROL" -> CockpitTab.CONTROL
                        "SOUND" -> CockpitTab.SOUND
                        "AI_ASSISTANT" -> CockpitTab.AI_ASSISTANT
                        "PROFILE" -> CockpitTab.PROFILE
                        "ADB" -> { showAdbTerminalModal = true; null }
                        "SETTINGS" -> CockpitTab.TOOLS
                        else -> null
                    }
                    if (target != null) {
                        activeTab = target
                        true
                    } else intent.tabKey == "ADB"
                }
            }
        }
        onDispose { }
    }
    var skins by remember { mutableStateOf(ClusterSkinCatalog.loadAllSkins(context)) }
    var activeSkin by remember {
        val savedId = prefs.getString("active_skin_id", null)
        mutableStateOf(skins.firstOrNull { it.id == savedId } ?: skins.first())
    }
    var previewSkin by remember { mutableStateOf<ClusterSkin?>(null) }
    var showSkinPickerOverlay by remember { mutableStateOf(false) }
    var dualTransferModalCategory by remember { mutableStateOf<com.xingyuel.cockpit.link.LinkTransferCategory?>(null) }
    var pendingLinkSendCategory by remember { mutableStateOf(com.xingyuel.cockpit.link.LinkTransferCategory.GENERAL) }
    var wallpaperAutoRefreshTick by remember { mutableStateOf(0) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showThemeImagePickerOverlay by remember { mutableStateOf(false) }

    var simDriving by remember { mutableStateOf(false) }
    var casting by remember { mutableStateOf(false) }
    var floatingBallOn by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf("00:00:00") }
    var dateText by remember { mutableStateOf("12月27日 星期日") }
    var displays by remember { mutableStateOf(onReadDisplays()) }
    var selectedDisplayId by remember {
        val savedId = prefs.getInt("cast_display_id", -1)
        val preferred = displays.firstOrNull { it.displayId == savedId }?.displayId
            ?: displays.firstOrNull { it.displayId == 2 }?.displayId
            ?: displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId
            ?: 0
        mutableStateOf(preferred)
    }
    val installedApps = remember { onLoadApps() }

    var obdStatus by remember { mutableStateOf("未连接蓝牙 OBD2") }
    var obdJob by remember { mutableStateOf<Job?>(null) }
    var btDevices by remember { mutableStateOf<List<PairedBtDevice>>(emptyList()) }

    var snapshot by remember {
        val base = VehicleSnapshot(
            ecarxAvailable = initialConnected,
            statusMessage = if (initialConnected) "ECARX 实车已连" else "模拟 / OBD2 模式"
        )
        mutableStateOf(if (initialConnected) onBridge.readLiveTelemetry(base) else base)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImportUri = uri
    }
    // V15.71 仪表皮肤资源包 (.zip) 导入器：自动解压至 binzxy/仪表皮肤/ 并应用默认信息框布局
    val skinPackZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val imported = ClusterSkinCatalog.importSkinPackZip(context, uri)
            if (imported != null) {
                skins = ClusterSkinCatalog.loadAllSkins(context)
                previewSkin = imported
                CockpitBannerBus.show("已导入皮肤包「${imported.title}」，点编辑可增减信息框")
            } else {
                CockpitBannerBus.show("导入失败：请确认 .zip 内含 skin.json 或 bg.png")
            }
        }
    }

    fun validateCategoryBeforeSend(fileName: String, cat: com.xingyuel.cockpit.link.LinkTransferCategory): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (cat) {
            com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER -> {
                val nonMp4 = setOf("mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "3gp", "ts")
                if (ext in nonMp4) "视频屏保仅支持 MP4 格式，暂不支持 .$ext 视频" else null
            }
            else -> null
        }
    }

    fun sendPickedUriToLink(uri: Uri, category: com.xingyuel.cockpit.link.LinkTransferCategory = pendingLinkSendCategory) {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = java.io.File(path)
                if (f.exists()) {
                    validateCategoryBeforeSend(f.name, category)?.let { err ->
                        CockpitBannerBus.show(err, CockpitBannerTone.ERROR)
                        return
                    }
                    CarPhoneLinkManager.sendFile(context, f, category.id)
                    CockpitBannerBus.show("已发起${category.shortLabel}发送申请：${f.name}")
                    return
                }
            }
            CockpitBannerBus.show("无法读取该文件路径", CockpitBannerTone.ERROR)
            return
        }
        CockpitBannerBus.show("正在准备发送${category.shortLabel}...")
        Thread {
            val copied = runCatching {
                var displayName = "shared_file_${System.currentTimeMillis()}"
                context.contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val n = cursor.getString(idx)
                            if (!n.isNullOrBlank()) displayName = n
                        }
                    }
                }
                val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                val tmpDir = com.xingyuel.cockpit.storage.BinzStorage.sendTempDir(context)
                val outFile = java.io.File(tmpDir, safeName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                } ?: error("无法打开文件流")
                outFile
            }.getOrNull()
            if (copied != null && copied.exists()) {
                validateCategoryBeforeSend(copied.name, category)?.let { err ->
                    CockpitBannerBus.show(err, CockpitBannerTone.ERROR)
                    return@Thread
                }
                CarPhoneLinkManager.sendFile(context, copied, category.id)
                CockpitBannerBus.show("已发起${category.shortLabel}发送申请：${copied.name}")
            } else {
                CockpitBannerBus.show("读取选中文件失败，请重试", CockpitBannerTone.ERROR)
            }
        }.start()
    }

    LaunchedEffect(Unit) {
        com.xingyuel.cockpit.storage.BinzStorage.ensureAllDirs(context)
    }
    LaunchedEffect(linkState.lastCompletedFile) {
        val done = linkState.lastCompletedFile ?: return@LaunchedEffect
        if (done.direction == "接收") {
            when (done.category) {
                com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO.id -> soundVersion++
                com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER.id -> wallpaperAutoRefreshTick++
                com.xingyuel.cockpit.link.LinkTransferCategory.CLUSTER.id -> {
                    skins = ClusterSkinCatalog.loadAllSkins(context)
                }
            }
            val tip = if (done.autoImportNote.isNotBlank()) {
                "✓ 收到 ${done.fileName} · ${done.autoImportNote}"
            } else {
                "✓ 已接收文件：${done.fileName}"
            }
            CockpitBannerBus.show(tip)
        }
    }

    val linkSystemFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            sendPickedUriToLink(uri)
        }
    }

    // 曲线勾选持久化
    var selectedCurves by remember { mutableStateOf(historyStore.loadSelectedCurves()) }
    var retentionDays by remember { mutableStateOf(historyStore.retentionDays) }
    var chartSamples by remember { mutableStateOf(historyStore.getSamples(0L)) }
    // V12.9 本回合内存曲线与发动机启停行程报告（下电或下次点火自动清零，不占永久存储）
    val roundSamples = remember { mutableStateListOf<TelemetrySample>() }
    var showRoundCurvesOnly by remember { mutableStateOf(true) }
    var engineRunning by remember { mutableStateOf(false) }
    var engineStateInitialized by remember { mutableStateOf(false) }
    val appOpenedAtMs = remember { System.currentTimeMillis() }
    var seenEngineOffStable by remember { mutableStateOf(false) }
    var rpmHighTicks by remember { mutableStateOf(0) }
    var rpmZeroTicks by remember { mutableStateOf(0) }
    var roundStartMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var roundStartOdo by remember { mutableStateOf<Int?>(null) }
    var roundHardAccel by remember { mutableStateOf(0) }
    var roundHardBrake by remember { mutableStateOf(0) }
    var hardAccelCooldown by remember { mutableStateOf(0) }
    var hardBrakeCooldown by remember { mutableStateOf(0) }
    var activeTripReport by remember { mutableStateOf<TripRoundReport?>(null) }
    var prevSpeed by remember { mutableStateOf(0) }
    var prevGear by remember { mutableStateOf(snapshot.gear) }
    var prevBytes by remember { mutableStateOf(TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()) }
    var lastLiveDataMs by remember { mutableStateOf(0L) }

    // V14.7.1 注册悬浮小白点快捷菜单回调（仪表投射 / 空调开关）
    val fbCastState by rememberUpdatedState(casting)
    val fbDisplayId by rememberUpdatedState(selectedDisplayId)
    val fbSkin by rememberUpdatedState(activeSkin)
    val fbSnapshot by rememberUpdatedState(snapshot)
    LaunchedEffect(snapshot) {
        CarPhoneLinkManager.updateSnapshot(snapshot)
    }
    LaunchedEffect(Unit) {
        CarPhoneLinkManager.updateSnapshot(fbSnapshot)
        CarPhoneLinkManager.init(context) { fbSnapshot }
        CarPhoneLinkManager.startAutoNetDeferred(context)
    }
    // V15.60 手机接收端收到车机实时数据后，直接注入全局 snapshot（首页看板 / 实时监控 / 数据曲线 / 仪表投射 同步实时刷新）
    LaunchedEffect(linkState.role, linkState.received) {
        val r = linkState.received ?: return@LaunchedEffect
        if (linkState.role == com.xingyuel.cockpit.link.LinkRole.PHONE_RECEIVER && !onBridge.isConnected && !simDriving) {
            runCatching {
                val safeStatus = if (r.fuelNoData) {
                    "已同步实车（${r.sourceChannel} · 油量暂缺）"
                } else {
                    "已同步实车数据（${r.sourceChannel}）"
                }
                snapshot = snapshot.copy(
                    ecarxAvailable = true,
                    statusMessage = safeStatus,
                    speedKmh = r.speedKmh ?: snapshot.speedKmh,
                    rpm = r.rpm ?: snapshot.rpm,
                    gear = r.gear ?: snapshot.gear,
                    steeringAngleRaw = r.steeringAngleRaw?.takeIf { it.isFinite() } ?: snapshot.steeringAngleRaw,
                    tpmsFlBar = r.tpmsFl?.takeIf { it.isFinite() } ?: snapshot.tpmsFlBar,
                    tpmsFrBar = r.tpmsFr?.takeIf { it.isFinite() } ?: snapshot.tpmsFrBar,
                    tpmsRlBar = r.tpmsRl?.takeIf { it.isFinite() } ?: snapshot.tpmsRlBar,
                    tpmsRrBar = r.tpmsRr?.takeIf { it.isFinite() } ?: snapshot.tpmsRrBar,
                    tpmsFlTempC = r.tpmsFlTempC ?: snapshot.tpmsFlTempC,
                    tpmsFrTempC = r.tpmsFrTempC ?: snapshot.tpmsFrTempC,
                    tpmsRlTempC = r.tpmsRlTempC ?: snapshot.tpmsRlTempC,
                    tpmsRrTempC = r.tpmsRrTempC ?: snapshot.tpmsRrTempC,
                    tpmsIsLive = r.tpmsIsLive ?: snapshot.tpmsIsLive,
                    fuelPercent = r.fuelPct?.takeIf { it.isFinite() && it in 0f..100f } ?: snapshot.fuelPercent,
                    fuelLiters = r.fuelLiters?.takeIf { it.isFinite() && it in 0f..120f } ?: snapshot.fuelLiters,
                    rangeKm = r.rangeKm?.takeIf { it in 1..2000 } ?: snapshot.rangeKm,
                    odoKm = r.odoKm?.takeIf { it in 1..999999 } ?: snapshot.odoKm,
                    avgFuelL100 = r.avgFuelL100?.takeIf { it.isFinite() && it in 0.1f..60f } ?: snapshot.avgFuelL100,
                    oilLevelPct = r.oilLevelPct?.takeIf { it in 0..100 } ?: snapshot.oilLevelPct,
                    maintKm = r.maintKm?.takeIf { it in 0..100000 } ?: snapshot.maintKm,
                    maintDays = r.maintDays?.takeIf { it in 0..1500 } ?: snapshot.maintDays,
                    indoorTempC = r.indoorC?.takeIf { it.isFinite() } ?: snapshot.indoorTempC,
                    ambientTempC = r.ambientC?.takeIf { it.isFinite() } ?: snapshot.ambientTempC,
                    coolantC = r.coolantC ?: snapshot.coolantC,
                    voltage = r.voltage?.takeIf { it.isFinite() } ?: snapshot.voltage,
                    accelPercent = r.accelPct?.takeIf { it.isFinite() }?.coerceIn(0f, 100f) ?: snapshot.accelPercent,
                    brakePercent = r.brakePct?.takeIf { it.isFinite() }?.coerceIn(0f, 100f) ?: snapshot.brakePercent,
                    doorOpen = r.doorOpen ?: snapshot.doorOpen,
                    doorFlOpen = r.doorFlOpen ?: snapshot.doorFlOpen,
                    doorFrOpen = r.doorFrOpen ?: snapshot.doorFrOpen,
                    doorRlOpen = r.doorRlOpen ?: snapshot.doorRlOpen,
                    doorRrOpen = r.doorRrOpen ?: snapshot.doorRrOpen,
                    trunkOpen = r.trunkOpen ?: snapshot.trunkOpen
                )
            }
        }
    }
    // V16.83 虚拟车机模拟循环（仅未连接实车 VHAL 时生效，供双机联调测试）
    val virtualSimState by com.xingyuel.cockpit.car.VirtualCarSimulator.state.collectAsState()
    LaunchedEffect(virtualSimState.enabled, virtualSimState.scenario) {
        if (!virtualSimState.enabled) return@LaunchedEffect
        var tick = 0
        while (virtualSimState.enabled) {
            if (!onBridge.isConnected) {
                val rawNext = com.xingyuel.cockpit.car.VirtualCarSimulator.applyTo(snapshot, tick)
                // 边界压测原始异常值（NaN/Infinity）照常喂给蓝牙/局域网通道检验过滤能力，本地 UI 使用清洗后的安全快照防止渲染崩溃
                CarPhoneLinkManager.updateSnapshot(rawNext)
                val next = rawNext.copy(
                    steeringAngleRaw = rawNext.steeringAngleRaw?.takeIf { it.isFinite() }?.coerceIn(-720f, 720f),
                    accelPercent = rawNext.accelPercent?.takeIf { it.isFinite() }?.coerceIn(0f, 100f),
                    brakePercent = rawNext.brakePercent?.takeIf { it.isFinite() }?.coerceIn(0f, 100f),
                    fuelPercent = rawNext.fuelPercent.takeIf { it.isFinite() }?.coerceIn(0f, 100f) ?: 0f,
                    fuelLiters = rawNext.fuelLiters.takeIf { it.isFinite() }?.coerceIn(0f, 120f) ?: 0f,
                    rangeKm = rawNext.rangeKm?.takeIf { it >= 0 },
                    avgFuelL100 = rawNext.avgFuelL100?.takeIf { it.isFinite() && it in 0f..60f },
                    tpmsFlBar = rawNext.tpmsFlBar?.takeIf { it.isFinite() && it in 0.5f..5.0f },
                    tpmsFrBar = rawNext.tpmsFrBar?.takeIf { it.isFinite() && it in 0.5f..5.0f },
                    tpmsRlBar = rawNext.tpmsRlBar?.takeIf { it.isFinite() && it in 0.5f..5.0f },
                    tpmsRrBar = rawNext.tpmsRrBar?.takeIf { it.isFinite() && it in 0.5f..5.0f }
                )
                snapshot = next
                SeatMotorController.onVehicleTelemetry(context, next.doorFrOpen, next.gear, next.speedKmh ?: 0)
            }
            tick++
            val waitMs = if (virtualSimState.scenario == com.xingyuel.cockpit.car.SimScenario.PARKED_NO_DATA) 450L else 100L
            delay(waitMs)
        }
    }
    DisposableEffect(Unit) {
        FloatingBallActions.isCasting = { fbCastState || ClusterOverlayConfig.activePresentation?.get() != null }
        FloatingBallActions.onToggleCast = {
            if (fbCastState || ClusterOverlayConfig.activePresentation?.get() != null) {
                onStopCast()
                casting = false
                onToast("已关闭仪表投射")
            } else {
                val targetId = if (fbDisplayId >= 0) fbDisplayId else 2
                val ok = onStartCast(targetId, fbSkin, fbSnapshot)
                casting = ok
                if (!ok) onToast("投射失败，请检查屏幕与悬浮窗权限")
            }
        }
        FloatingBallActions.isHvacOn = {
            if (onBridge.isConnected) onBridge.readHvacLiveState().powerOn else null
        }
        FloatingBallActions.onToggleHvac = {
            if (!onBridge.isConnected) {
                onToast("未连接实车车辆接口")
            } else {
                val curOn = onBridge.readHvacLiveState().powerOn ?: false
                val target = !curOn
                val (_, msg) = onBridge.setHvacPower(target)
                onToast(if (msg.isNotBlank()) msg else if (target) "已开启空调" else "已关闭空调")
            }
        }
        FloatingBallActions.getHvacTempText = {
            val t = if (onBridge.isConnected) onBridge.readHvacLiveState().driverTempC ?: 22.0f else 22.0f
            String.format(Locale.US, "%.1f°C", t)
        }
        FloatingBallActions.onHvacTempStep = { delta ->
            val cur = if (onBridge.isConnected) onBridge.readHvacLiveState().driverTempC ?: 22.0f else 22.0f
            val next = (cur + delta).coerceIn(16.0f, 30.0f)
            if (onBridge.isConnected) {
                val (_, msg) = onBridge.setHvacTemp(1, next)
                if (msg.isNotBlank()) onToast(msg)
            } else {
                onToast("未连接实车车辆接口")
            }
            String.format(Locale.US, "%.1f°C", next)
        }
        FloatingBallActions.getHvacFanText = {
            onBridge.readHvacLiveState().fanLevel?.let { "风量 ${it}挡" } ?: "风量未知"
        }
        FloatingBallActions.onHvacFanStep = { delta ->
            val cur = onBridge.readHvacLiveState().fanLevel
            if (cur == null) "风量未知" else {
                val (_, msg) = onBridge.setHvacFanLevel((cur + delta).coerceIn(1, 9))
                onToast(msg)
                msg
            }
        }
        FloatingBallActions.isDefrostOn = {
            if (onBridge.isConnected) onBridge.readHvacLiveState().frontDefrostOn == true else false
        }
        FloatingBallActions.onToggleDefrost = {
            val cur = if (onBridge.isConnected) onBridge.readHvacLiveState().frontDefrostOn == true else false
            val target = !cur
            if (onBridge.isConnected) {
                val (_, msg) = onBridge.setHvacExact(CarProperties.HVAC_FUNC_DEFROST_FRONT, if (target) 1 else 0)
                onToast(if (msg.isNotBlank()) msg else if (target) "已开启前除霜" else "已关闭前除霜")
            } else {
                onToast("未连接实车车辆接口")
            }
            target
        }
        FloatingBallActions.onOpenAiVoice = {
            activeTab = CockpitTab.AI_ASSISTANT
            aiVoiceTriggerToken++
            CockpitBannerBus.show("已唤起 AI 语音助手")
        }
        com.xingyuel.cockpit.automation.AutomationPrefs.init(context)
        com.xingyuel.cockpit.music.UnifiedMusicController.init(context)
        val autoMusicCfg = AutomationPrefs.config.value
        val shouldAutoResumeBuiltin = autoMusicCfg.autoPlayMusicEnabled && (
            autoMusicCfg.autoPlayMusicTarget == MusicAutoPlayTarget.BUILTIN ||
                autoMusicCfg.autoPlayMusicTarget == MusicAutoPlayTarget.AUTO
            )
        if (shouldAutoResumeBuiltin) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
                }
                kotlinx.coroutines.delay(260L)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    com.xingyuel.cockpit.music.UnifiedMusicController.autoResumeLastTrack()
                }
            }
        }
        FloatingBallActions.onOpenMusicPlayer = {
            com.xingyuel.cockpit.music.UnifiedMusicController.openFullPlayer()
        }
        FloatingBallActions.onGoHome = {
            if (adbConnected) {
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { adbClient.goHome() }
            } else {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(home) }
            }
        }
        FloatingBallActions.onOpen360 = {
            com.xingyuel.cockpit.automation.AdvancedVhalBridge.launchAvm360(context)
        }
        FloatingBallActions.onToggleDayNight = {
            darkMode = !darkMode
            prefs.edit().putBoolean("dark_mode", darkMode).apply()
            AutomationEngine.notifyManualDayNight(darkMode, "floating_ball")
            CockpitBannerBus.show(if (darkMode) "已切换夜间深色模式" else "已切换日间浅色模式")
        }
        FloatingBallActions.onOpenSeatHvac = {
            activeTab = CockpitTab.CONTROL
        }
        FloatingBallActions.onSetBrightness = { lvl ->
            val clamped = lvl.coerceIn(0.12f, 1.0f)
            brightness = clamped
            onSetWindowBrightness(clamped)
        }
        FloatingBallActions.getBrightness = { brightness }
        FloatingBallActions.getSpeedGearText = {
            val spd = snapshot.speedKmh?.let { "$it km/h" } ?: "-- km/h"
            "$spd · ${snapshot.gear}"
        }
        FloatingBallActions.trafficLightEnabled = prefs.getBoolean("floating_tl", true)
        FloatingBallActions.ballAlpha = prefs.getFloat("smart_ball_alpha", 0.78f)
        val savedBallActs = prefs.getString("smart_ball_actions", "") ?: ""
        if (savedBallActs.isNotBlank()) {
            FloatingBallActions.quickActions = savedBallActs.split(",").filter { it.isNotBlank() }
        }
        onDispose {
            FloatingBallActions.isCasting = null
            FloatingBallActions.onToggleCast = null
            FloatingBallActions.isHvacOn = null
            FloatingBallActions.onToggleHvac = null
            FloatingBallActions.getHvacTempText = null
            FloatingBallActions.onHvacTempStep = null
            FloatingBallActions.getHvacFanText = null
            FloatingBallActions.onHvacFanStep = null
            FloatingBallActions.isDefrostOn = null
            FloatingBallActions.onToggleDefrost = null
            FloatingBallActions.onOpenAiVoice = null
            FloatingBallActions.onOpenMusicPlayer = null
            FloatingBallActions.onGoHome = null
            FloatingBallActions.onOpen360 = null
            FloatingBallActions.onToggleDayNight = null
            FloatingBallActions.onOpenSeatHvac = null
            FloatingBallActions.onSetBrightness = null
            FloatingBallActions.getBrightness = null
            FloatingBallActions.getSpeedGearText = null
        }
    }

    // V17.07 双向低频远控通道：车机端接收手机端发来的空调 / 座椅 / 音乐指令并立即同步执行
    DisposableEffect(onBridge) {
        com.xingyuel.cockpit.link.CarPhoneLinkManager.onRemoteControlCommand = { cmd, value ->
            when (cmd) {
                "hvac_power" -> {
                    val on = value == "1" || value.equals("true", true)
                    if (onBridge.isConnected) {
                        val (_, msg) = onBridge.setHvacExact(CarProperties.HVAC_FUNC_POWER, if (on) 1 else 0)
                        CockpitBannerBus.show("远控空调：${msg.ifBlank { if (on) "已开启" else "已关闭" }}")
                    }
                }
                "hvac_defrost" -> {
                    val on = value == "1" || value.equals("true", true)
                    if (onBridge.isConnected) {
                        val (_, msg) = onBridge.setHvacExact(CarProperties.HVAC_FUNC_DEFROST_FRONT, if (on) 1 else 0)
                        CockpitBannerBus.show("远控除霜：${msg.ifBlank { if (on) "已开启" else "已关闭" }}")
                    }
                }
                "hvac_temp_driver" -> {
                    val temp = value.toFloatOrNull()?.coerceIn(16f, 30f)
                    if (temp != null && onBridge.isConnected) {
                        val (_, msg) = onBridge.setHvacTemp(CarProperties.AREA_SEAT_DRIVER, temp)
                        CockpitBannerBus.show("远控主驾温度：${if (msg.isNotBlank()) msg else "${temp}°C"}")
                    }
                }
                "hvac_temp_pass" -> {
                    val temp = value.toFloatOrNull()?.coerceIn(16f, 30f)
                    if (temp != null && onBridge.isConnected) {
                        val (_, msg) = onBridge.setHvacTemp(CarProperties.AREA_SEAT_PASSENGER, temp)
                        CockpitBannerBus.show("远控副驾温度：${if (msg.isNotBlank()) msg else "${temp}°C"}")
                    }
                }
                "hvac_fan" -> {
                    val fan = value.toIntOrNull()
                    if (fan != null && onBridge.isConnected) {
                        val (_, msg) = onBridge.setHvacFanLevel(fan)
                        CockpitBannerBus.show("远控风量：${if (msg.isNotBlank()) msg else "${fan}挡"}")
                    }
                }
                "seat_heat_driver" -> {
                    val lv = value.toIntOrNull()?.coerceIn(0, 3) ?: 0
                    if (lv > 0 && snapshot.driverSeatVent > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, 0)
                    }
                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                    snapshot = snapshot.copy(driverSeatHeat = lv, driverSeatVent = if (lv > 0) 0 else snapshot.driverSeatVent)
                    CockpitBannerBus.show("远控主驾加热：${if (lv == 0) "关闭" else "${lv}挡"}")
                }
                "seat_vent_driver" -> {
                    val lv = value.toIntOrNull()?.coerceIn(0, 3) ?: 0
                    if (lv > 0 && snapshot.driverSeatHeat > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, 0)
                    }
                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                    snapshot = snapshot.copy(driverSeatVent = lv, driverSeatHeat = if (lv > 0) 0 else snapshot.driverSeatHeat)
                    CockpitBannerBus.show("远控主驾通风：${if (lv == 0) "关闭" else "${lv}挡"}")
                }
                "seat_heat_pass" -> {
                    val lv = value.toIntOrNull()?.coerceIn(0, 3) ?: 0
                    if (lv > 0 && snapshot.passengerSeatVent > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, 0)
                    }
                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                    snapshot = snapshot.copy(passengerSeatHeat = lv, passengerSeatVent = if (lv > 0) 0 else snapshot.passengerSeatVent)
                    CockpitBannerBus.show("远控副驾加热：${if (lv == 0) "关闭" else "${lv}挡"}")
                }
                "seat_vent_pass" -> {
                    val lv = value.toIntOrNull()?.coerceIn(0, 3) ?: 0
                    if (lv > 0 && snapshot.passengerSeatHeat > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, 0)
                    }
                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, lv)
                    snapshot = snapshot.copy(passengerSeatVent = lv, passengerSeatHeat = if (lv > 0) 0 else snapshot.passengerSeatHeat)
                    CockpitBannerBus.show("远控副驾通风：${if (lv == 0) "关闭" else "${lv}挡"}")
                }
                "music_play_pause" -> with(com.xingyuel.cockpit.music.UnifiedMusicController) {
                    if (!routeExternalKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) togglePlayPause()
                }
                "music_next" -> with(com.xingyuel.cockpit.music.UnifiedMusicController) {
                    if (!routeExternalKey(KeyEvent.KEYCODE_MEDIA_NEXT)) playNext()
                }
                "music_prev" -> with(com.xingyuel.cockpit.music.UnifiedMusicController) {
                    if (!routeExternalKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)) playPrev()
                }
            }
        }
        onDispose {
            com.xingyuel.cockpit.link.CarPhoneLinkManager.onRemoteControlCommand = null
        }
    }

    fun autoRepairPermissionsViaAdb() {
        scope.launch {
            var fixedCount = 0
            if (!MediaNotificationStore.isAccessibilityEnabled(context)) {
                onToast("正在修复：无障碍服务...")
                if (adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")) {
                    fixedCount++
                }
                delay(280)
            }
            if (!MediaNotificationStore.isNotificationAccessEnabled(context)) {
                onToast("正在修复：通知使用权（歌词+控歌）...")
                if (adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")) {
                    fixedCount++
                }
                delay(280)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                onToast("正在修复：悬浮窗权限...")
                if (adbClient.grantOverlayPermission(context.packageName)) {
                    fixedCount++
                }
                delay(280)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                onToast("正在修复：修改系统设置（亮度）...")
                if (adbClient.grantWriteSettings(context.packageName)) {
                    fixedCount++
                }
                delay(280)
            }
            permTick++
            if (fixedCount > 0) {
                onToast("✅ 已自动修复 $fixedCount 项车机权限")
            }
        }
    }

    fun connectLocalAdb(silent: Boolean = false) {
        if (adbBusy) return
        adbBusy = true
        adbStatusText = "正在连接 127.0.0.1:5555..."
        scope.launch {
            val ok = adbClient.connect()
            adbConnected = ok
            adbStatusText = adbClient.statusText
            adbBusy = false
            if (ok) {
                if (!silent) onToast("本机 ADB 已连上！正在自动检查权限...")
                autoRepairPermissionsViaAdb()
            } else if (!silent) {
                onToast(adbStatusText)
            }
        }
    }

    fun applyBrightness(level: Float) {
        brightness = level.coerceIn(0.12f, 1.0f)
        onSetWindowBrightness(brightness)
        if (adbConnected) {
            scope.launch { if (adbClient.setSystemBrightness((brightness * 255).toInt())) ApiCallTracker.markCalled("adb_brightness") }
        }
    }

    var lastMediaKeyDispatchMs = 0L
    val mediaDispatchBusy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    fun sendMediaKeySmart(keyCode: Int) {
        val now = System.currentTimeMillis()
        if (now - lastMediaKeyDispatchMs < 280L) return
        if (!mediaDispatchBusy.compareAndSet(false, true)) return
        lastMediaKeyDispatchMs = now
        if (com.xingyuel.cockpit.music.UnifiedMusicController.routeExternalKey(keyCode)) {
            mediaDispatchBusy.set(false)
            return
        }

        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val notifyOk = MediaNotificationStore.isNotificationAccessEnabled(context)
                val prefPkg = MediaNotificationStore.preferredPackage
                val hasPrefSession = prefPkg.isNotBlank() && MediaNotificationStore.hasActiveSessionForPackage(context, prefPkg)
                val hasAnySession = if (hasPrefSession) true else MediaNotificationStore.hasAnyActiveSession(context)

                // 1. 优先通过系统 MediaSessionManager 直控当前活跃音乐播放器（实车 QQ音乐/网易云/蓝牙音乐最稳）
                if (hasAnySession) {
                    val sessionOk = runCatching {
                        MediaNotificationStore.controlActiveMediaSession(context, keyCode)
                    }.getOrDefault(false)
                    if (sessionOk) return@launch
                }

                // 2. 若通知权已开且未建立任何播放器通道，直接友好提示，避免向死通道连发 ADB/广播导致车机卡顿
                if (notifyOk && !hasAnySession) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        val srcLabel = selectedMusicSource.ifBlank { "播放器" }
                        onToast("$srcLabel 尚未建立播放通道，请先打开并点播一首歌")
                    }
                    return@launch
                }

                // 3. 若已连本机 ADB，依次尝试 media_session 命令（带超时），失败才退回 keyevent，绝不同时连发两遍
                if (adbConnected) {
                    val cmdName = when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "play-pause"
                        KeyEvent.KEYCODE_MEDIA_NEXT -> "next"
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "previous"
                        else -> null
                    }
                    val okCmd = if (cmdName != null) {
                        kotlinx.coroutines.withTimeoutOrNull(1800L) {
                            adbClient.execShell("cmd media_session dispatch $cmdName").ok
                        } ?: false
                    } else false
                    if (okCmd) {
                        ApiCallTracker.markCalled("adb_media_key")
                        return@launch
                    }
                    val okKey = kotlinx.coroutines.withTimeoutOrNull(1800L) {
                        adbClient.sendKeyEvent(keyCode)
                    } ?: false
                    if (okKey) {
                        ApiCallTracker.markCalled("adb_media_key")
                        return@launch
                    }
                }

                // 4. 最后兜底：AudioManager + 媒体按键广播（已在 IO 线程，不阻塞主线程）
                onSendMediaKeyFallback(keyCode)
            } finally {
                mediaDispatchBusy.set(false)
            }
        }
    }

    fun triggerCheckUpdate() {
        onToast("正在从 Gitee 检查更新...")
        scope.launch {
            AutoUpdater.checkForUpdate(context)
                .onSuccess { info ->
                    if (info != null) {
                        availableUpdate = info
                        updateDialogVisible = true
                        updateProgress = 0
                        updateStatusText = "发现新版本 V${info.versionName}，点击即可自动下载安装"
                    } else {
                        onToast("当前已是最新版本 V${AutoUpdater.localVersionName(context)}")
                    }
                }
                .onFailure { e ->
                    onToast("检查更新失败：${e.message ?: "请检查网络或 Gitee 仓库状态"}")
                }
        }
    }

    fun runAutoStartQueue() {
        if (autoStartPkgs.isEmpty()) {
            onToast("还没勾选要自启的应用，请先在下方点选")
            return
        }
        scope.launch {
            for (pkg in autoStartPkgs) {
                if (skipIfRunning && adbConnected && adbClient.isProcessRunning(pkg)) {
                    continue
                }
                if (adbConnected) adbClient.launchAppViaAdb(pkg) else onLaunchApp(pkg)
                delay(1800)
            }
            if (adbConnected) adbClient.goHome()
            onToast("自启队列执行完成")
        }
    }

    DisposableEffect(Unit) {
        AutomationEngine.start(context, object : AutomationCallbacks {
            override fun onApplyUiNightMode(night: Boolean) {
                darkMode = night
                prefs.edit().putBoolean("dark_mode", night).apply()
                autoNaviBridge.sendDayNightMode(night)
            }
            override fun onRecoverClusterProjection() {
                if (casting || selectedDisplayId >= 0) {
                    val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                    if (ok) casting = true
                }
            }
            override fun onToggleClusterProjection() {
                if (casting) {
                    onStopCast()
                    casting = false
                    onToast("方控：已停止仪表投射")
                } else {
                    val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                    casting = ok
                    onToast(if (ok) "方控：已开启仪表投射" else "仪表投射开启失败")
                }
            }
            override fun onToggleDayNightTheme() {
                val next = !darkMode
                darkMode = next
                prefs.edit().putBoolean("dark_mode", next).apply()
                autoNaviBridge.sendDayNightMode(next)
                onToast(if (next) "已切换至夜间深色" else "已切换至日间浅色")
            }
            override fun onGoHome() {
                runCatching {
                    val home = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(home)
                }
            }
            override fun onBringBinzToFront() {
                runCatching {
                    val i = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    }
                    context.startActivity(i)
                }
            }
            override fun onRunConfiguredAutoLaunch() {
                runAutoStartQueue()
            }
            override fun onRunAdbCommand(cmd: String) {
                if (adbConnected) {
                    scope.launch { runCatching { adbClient.execShell(cmd) } }
                }
            }
            override fun onShowHint(message: String) {
                onToast(message)
            }
        })
        onDispose {
            AutomationEngine.stop()
        }
    }

    // 绑定方向盘自定义按键回调
    DisposableEffect(Unit) {
        SteeringWheelKeyBridge.onActionTriggered = { action, _ ->
            when (action) {
                SteeringWheelAction.PLAY_PAUSE -> {
                    val uState = com.xingyuel.cockpit.music.UnifiedMusicController.state.value
                    if (uState.controlsBuiltin) {
                        com.xingyuel.cockpit.music.UnifiedMusicController.togglePlayPause()
                    } else {
                        isMusicPlaying = !isMusicPlaying
                        sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    }
                }
                SteeringWheelAction.NEXT_TRACK -> {
                    val uState = com.xingyuel.cockpit.music.UnifiedMusicController.state.value
                    if (uState.controlsBuiltin) {
                        com.xingyuel.cockpit.music.UnifiedMusicController.playNext()
                    } else {
                        sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_NEXT)
                    }
                }
                SteeringWheelAction.PREV_TRACK -> {
                    val uState = com.xingyuel.cockpit.music.UnifiedMusicController.state.value
                    if (uState.controlsBuiltin) {
                        com.xingyuel.cockpit.music.UnifiedMusicController.playPrev()
                    } else {
                        sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    }
                }
                SteeringWheelAction.GO_HOME_NAVI -> autoNaviBridge.sendGoHome()
                SteeringWheelAction.OPEN_AMAP -> onLaunchApp("com.autonavi.remap")
                SteeringWheelAction.OPEN_BINZ -> {
                    runCatching {
                        val back = Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        context.startActivity(back)
                    }
                }
                SteeringWheelAction.TOGGLE_SEAT_HEAT -> {
                    val nextLv = (snapshot.driverSeatHeat + 1) % 4
                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, nextLv)
                    snapshot = snapshot.copy(driverSeatHeat = nextLv)
                }
                SteeringWheelAction.MUTE_TOGGLE -> {
                    if (volumePercent > 0) {
                        volumePercent = 0
                        onSetVolumePercent(0)
                    } else {
                        volumePercent = 45
                        onSetVolumePercent(45)
                    }
                }
                SteeringWheelAction.TOGGLE_CLUSTER_CAST -> {
                    if (casting) {
                        onStopCast()
                        casting = false
                        onToast("已关闭仪表盘投射，恢复原车仪表")
                    } else {
                        val started = onStartCast(selectedDisplayId, activeSkin, snapshot)
                        casting = started
                        onToast(if (started) "已按当前设置开启仪表盘投射 (#$selectedDisplayId)" else "仪表投射开启失败，请确认目标屏幕已连接")
                    }
                }
                SteeringWheelAction.OPEN_AI_ASSISTANT -> {
                    runCatching {
                        val back = Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        context.startActivity(back)
                    }
                    activeTab = CockpitTab.AI_ASSISTANT
                    aiVoiceTriggerToken++
                }
                SteeringWheelAction.NONE -> Unit
            }
            wheelVersion = SteeringWheelKeyBridge.versionCounter
        }
        onDispose { SteeringWheelKeyBridge.onActionTriggered = null }
    }

    // 启动时静默尝试连本机 ADB（V15.3.0 移除打开软件即误播「发动机启动」语音；仅实车真点火时才播报）
    LaunchedEffect(Unit) {
        connectLocalAdb(silent = true)
        if (onBridge.isConnected) {
            cachedSensorScan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                onBridge.scanRealCarSensorIds()
            }
        }
    }

    // V16.86 极速顶部灵动胶囊自检（每项 110ms，约 0.66 秒扫完，全过 1.8s 自动收起，有未过项 4.5s 自动收起，点击胶囊随时展开）
    LaunchedEffect(Unit) {
        for (step in 1..6) {
            delay(110)
            startupCheckStep = step
        }
    }

    // 启动后静默检测 Gitee 国内更新（发现新版自动弹窗提示）
    LaunchedEffect(Unit) {
        delay(6000)
        // V15.27.0 启动延迟 3.5 秒检查年检 & 保险到期提醒（遵守 3 个提前天数 + 到期当天 + 每日上限规则）
        scope.launch {
            delay(3500L)
            val prof = profileStore.loadProfile()
            val announced = soundManager.checkAndAnnounceDueReminders(
                insuranceDaysLeft = prof.insuranceDaysLeft,
                inspectionDaysLeft = prof.inspectionDaysLeft,
                forceTest = false
            )
            announced.forEach { msg -> CockpitBannerBus.show(msg) }
        }
        AutoUpdater.checkForUpdate(context).onSuccess { info ->
            if (info != null) {
                availableUpdate = info
                updateDialogVisible = false
                updateStatusText = "发现新版本 V${info.versionName}，点击开始下载"
            }
        }
    }

    // 手机接收端需要完整的新快照，不能因为车机切换页面就只刷新转角。
    val streaming = linkState.role == com.xingyuel.cockpit.link.LinkRole.CAR_SENDER && linkState.wifiConnected
    LaunchedEffect(simDriving, activeTab, activeMonitorDetail, streaming, casting) {
        val steeringOnly = activeMonitorDetail == MonitorDetailKind.STEERING && !streaming && !casting
        val period = when {
            steeringOnly -> 33L
            activeMonitorDetail != null -> 50L
            streaming || casting || activeTab == CockpitTab.OVERVIEW || activeTab == CockpitTab.CLUSTER -> 66L
            else -> 200L
        }
        while (true) {
            val start = android.os.SystemClock.elapsedRealtime()
            if (!simDriving && onBridge.isConnected) {
                if (steeringOnly) {
                    val deg = withContext(Dispatchers.IO) { onBridge.readUltraFastSteeringDeg() }
                    if (deg != null) snapshot = snapshot.copy(ecarxAvailable = true, steeringAngleRaw = deg)
                } else {
                    val base = snapshot
                    val fast = withContext(Dispatchers.IO) { onBridge.readFastDrivingTelemetry(base) }
                    if (fast !== base) {
                        lastLiveDataMs = System.currentTimeMillis()
                        // IO 期间慢速轮询可能已经提交了车门、温度等数据。
                        snapshot = snapshot.copy(
                            ecarxAvailable = fast.ecarxAvailable, gear = fast.gear, speedKmh = fast.speedKmh,
                            rpm = fast.rpm, steeringAngleRaw = fast.steeringAngleRaw,
                            brakePercent = fast.brakePercent, accelPercent = fast.accelPercent
                        )
                    }
                }
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            delay(if (simDriving || !onBridge.isConnected) 500L else (period - elapsed).coerceAtLeast(16L))
        }
    }

    // 1 秒实车传感器 + 换挡音效 + 温控自动化 + 网速采样循环
    LaunchedEffect(simDriving) {
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val dateFmt = SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA)
        while (true) {
            val now = Date()
            clock = timeFmt.format(now)
            dateText = dateFmt.format(now)

            if (wheelVersion != SteeringWheelKeyBridge.versionCounter) {
                wheelVersion = SteeringWheelKeyBridge.versionCounter
            }

            if (!simDriving) {
                if (!onBridge.isConnected) {
                    withContext(Dispatchers.IO) { runCatching { onBridge.tryConnect() } }
                }
                if (onBridge.isConnected) {
                    val base = snapshot
                    val full = withContext(Dispatchers.IO) { onBridge.readLiveTelemetry(base) }
                    com.xingyuel.cockpit.ui.AvmSideDockController.updateSnapshot(full)
                    // 保留高频协程刚刷新的最新方向盘/车速/转速/踏板值，避免 1 秒慢循环回盖导致卡顿回跳
                    val latestFast = snapshot
                    lastLiveDataMs = System.currentTimeMillis()
                    snapshot = full.copy(
                        gear = if (latestFast.gear != base.gear) latestFast.gear else full.gear,
                        speedKmh = latestFast.speedKmh ?: full.speedKmh,
                        rpm = latestFast.rpm ?: full.rpm,
                        steeringAngleRaw = latestFast.steeringAngleRaw ?: full.steeringAngleRaw,
                        brakePercent = latestFast.brakePercent ?: full.brakePercent,
                        accelPercent = latestFast.accelPercent ?: full.accelPercent
                    )
                }
                val avmVhal = withContext(Dispatchers.IO) {
                    runCatching { com.xingyuel.cockpit.automation.AdvancedVhalBridge.isAvm360Active(context) }.getOrNull()
                }
                if (avmVhal != null) {
                    com.xingyuel.cockpit.ui.AvmSideDockController.setAvmWindowOpen(avmVhal)
                }
            }

            // 换挡自动提示音（V15.68：启动/重连后先静默采样 3 次作为基准，彻底避免行驶中打开软件误报「已挂入D挡」）
            val hasLiveGearSource = snapshot.ecarxAvailable || (linkState.isAnyConnected && linkState.received != null)
            if (!hasLiveGearSource || gearPollReadyCount < 3) {
                if (hasLiveGearSource) gearPollReadyCount++
                prevGear = snapshot.gear
            } else if (snapshot.gear != prevGear) {
                prevGear = snapshot.gear
                val engineRunning = (snapshot.rpm ?: 0) >= 350 || !snapshot.ecarxAvailable
                if (engineRunning) {
                    when (snapshot.gear) {
                        "D" -> soundManager.play(SoundEvent.GEAR_D)
                        "R" -> soundManager.play(SoundEvent.GEAR_R)
                        "N" -> soundManager.play(SoundEvent.GEAR_N)
                        "P" -> soundManager.play(SoundEvent.GEAR_P)
                        "M" -> soundManager.play(SoundEvent.GEAR_M)
                    }
                }
            }

            // V14.2.2 四门独立开关与未关门提醒：必须等 ECARX 真正连上后采样满 3 次作为基准，
            // 启动软件时已开着的门静默记为已开（绝不误报开门），等关门或后续开关再准确播报。
            if (!snapshot.ecarxAvailable || doorPollReadyCount < 3) {
                if (snapshot.ecarxAvailable) doorPollReadyCount++
                prevDoorFl = snapshot.doorFlOpen
                prevDoorFr = snapshot.doorFrOpen
                prevDoorRl = snapshot.doorRlOpen
                prevDoorRr = snapshot.doorRrOpen
                prevTrunkOpen = snapshot.trunkOpen
                doorFlTicks = 0; doorFrTicks = 0; doorRlTicks = 0; doorRrTicks = 0; trunkOpenTicks = 0
            } else {
                fun handleDoor(
                    nowOpen: Boolean,
                    prevOpen: Boolean,
                    ticks: Int,
                    openSnd: SoundEvent,
                    closeSnd: SoundEvent,
                    alertSnd: SoundEvent
                ): Int {
                    return when {
                        nowOpen && !prevOpen -> { soundManager.play(openSnd); 0 }
                        !nowOpen && prevOpen -> { soundManager.play(closeSnd); 0 }
                        nowOpen -> {
                            val next = ticks + 1
                            if (next == doorAlertSec) soundManager.play(alertSnd)
                            next
                        }
                        else -> 0
                    }
                }
                doorFlTicks = handleDoor(snapshot.doorFlOpen, prevDoorFl, doorFlTicks, SoundEvent.DOOR_OPEN, SoundEvent.DOOR_CLOSE, SoundEvent.DOOR_ALERT)
                doorFrTicks = handleDoor(snapshot.doorFrOpen, prevDoorFr, doorFrTicks, SoundEvent.DOOR_FR_OPEN_EMPTY, SoundEvent.DOOR_FR_CLOSE_EMPTY, SoundEvent.ALERT_FR)
                doorRlTicks = handleDoor(snapshot.doorRlOpen, prevDoorRl, doorRlTicks, SoundEvent.DOOR_RL_OPEN, SoundEvent.DOOR_RL_CLOSE, SoundEvent.ALERT_RL)
                doorRrTicks = handleDoor(snapshot.doorRrOpen, prevDoorRr, doorRrTicks, SoundEvent.DOOR_RR_OPEN, SoundEvent.DOOR_RR_CLOSE, SoundEvent.ALERT_RR)
                trunkOpenTicks = handleDoor(snapshot.trunkOpen, prevTrunkOpen, trunkOpenTicks, SoundEvent.TRUNK_OPEN, SoundEvent.TRUNK_CLOSE, SoundEvent.ALERT_TRUNK)
                prevDoorFl = snapshot.doorFlOpen
                prevDoorFr = snapshot.doorFrOpen
                prevDoorRl = snapshot.doorRlOpen
                prevDoorRr = snapshot.doorRrOpen
                prevTrunkOpen = snapshot.trunkOpen
            }

            // V15.27.0 实车转向灯 / 双闪 + 胎压预警持续监听（移出 3 秒初始化分支，且不依赖自动化总开关）
            if (snapshot.ecarxAvailable) {
                val (directL, directR) = com.xingyuel.cockpit.automation.AdvancedVhalBridge.readTurnSignals(context)
                val liveVhal = com.xingyuel.cockpit.automation.AutomationEngine.status.value.latestVhal
                val curTurnL = (directL ?: liveVhal.turnLeftOn) == true
                val curTurnR = (directR ?: liveVhal.turnRightOn) == true
                val prevHaz = prevTurnLeft && prevTurnRight
                val curHaz = curTurnL && curTurnR
                if (curHaz && !prevHaz) {
                    soundManager.play(SoundEvent.HAZARD_ON)
                } else if (!curHaz && prevHaz) {
                    soundManager.play(SoundEvent.HAZARD_OFF)
                } else if (!curHaz) {
                    if (curTurnL && !prevTurnLeft) soundManager.play(SoundEvent.TURN_LEFT_ON)
                    if (curTurnR && !prevTurnRight) soundManager.play(SoundEvent.TURN_RIGHT_ON)
                }
                prevTurnLeft = curTurnL
                prevTurnRight = curTurnR

                val nowAlertMs = System.currentTimeMillis()
                if (snapshot.tpmsIsLive && nowAlertMs - lastTpmsWarnMs > 180_000L) {
                    val bars = listOfNotNull(snapshot.tpmsFlBar, snapshot.tpmsFrBar, snapshot.tpmsRlBar, snapshot.tpmsRrBar)
                    if (bars.any { it < 2.0f }) {
                        lastTpmsWarnMs = nowAlertMs
                        soundManager.play(SoundEvent.TPMS_LOW)
                    } else if (bars.any { it > 2.9f }) {
                        lastTpmsWarnMs = nowAlertMs
                        soundManager.play(SoundEvent.TPMS_HIGH)
                    }
                }
            }

            // 同步高德广播与通知栏歌词 + 自动行程/加油识别
            autoNaviSnap = autoNaviBridge.latest
            val liveMediaPlaying = withContext(Dispatchers.IO) { MediaNotificationStore.syncFromActiveMediaSessions(context) }
            if (liveMediaPlaying != null) isMusicPlaying = liveMediaPlaying
            nowPlaying = MediaNotificationStore.nowPlaying
            val (nextTrip, refuelRec) = profileStore.onTelemetryTick(
                prevTrip = tripSummary,
                speedKmh = snapshot.speedKmh ?: 0,
                fuelPercent = snapshot.fuelPercent,
                brakePercent = snapshot.brakePercent ?: 0f
            )
            tripSummary = nextTrip
            if (refuelRec != null) {
                carProfile = profileStore.loadProfile()
                onToast("自动识别加油约 ${String.format("%.1f", refuelRec.addedLiters)}L")
            }

            // 午休小憩倒计时
            if (napActive && napRemainSec > 0) {
                napRemainSec--
                if (napRemainSec == 0 && napChimeOn) {
                    soundManager.play(SoundEvent.STARTUP, forcePreview = true)
                    onToast("午休小憩倒计时结束")
                }
            }

            // 座椅温控自动化（仅启动后有实车温度时执行一次）
            if (autoClimateOn && !autoClimateDone && onBridge.isConnected) {
                val temp = snapshot.indoorTempC ?: snapshot.ambientTempC
                if (temp != null) {
                    autoClimateDone = true
                    if (temp <= 12f) {
                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, autoSeatLevel)
                        snapshot = snapshot.copy(driverSeatHeat = autoSeatLevel)
                    } else if (temp >= 27f) {
                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, autoSeatLevel)
                        snapshot = snapshot.copy(driverSeatVent = autoSeatLevel)
                    }
                }
            }

            val totalBytes = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()
            val deltaBytes = (totalBytes - prevBytes).coerceAtLeast(0L)
            prevBytes = totalBytes
            val trafficKbps = deltaBytes / 1024f

            val curSpeed = snapshot.speedKmh ?: 0
            val speedDrop = (prevSpeed - curSpeed).coerceAtLeast(0)
            prevSpeed = curSpeed
            val brakePct = snapshot.brakePercent ?: (speedDrop * 9f).coerceIn(0f, 100f)

            val sample = TelemetrySample(
                ts = now.time,
                speedKmh = curSpeed.toFloat(),
                trafficKbps = trafficKbps,
                coolantC = snapshot.avgFuelL100 ?: 0f,
                brakePercent = brakePct,
                cabinTempC = snapshot.indoorTempC ?: 0f,
                voltageV = (snapshot.oilLevelPct ?: 0).toFloat(),
                rpm = (snapshot.rpm ?: 0).toFloat(),
                throttlePercent = snapshot.accelPercent ?: 0f,
                steeringDeg = snapshot.steeringAngleRaw ?: 0f,
                outdoorTempC = snapshot.ambientTempC ?: 0f
            )
            historyStore.append(sample)
            if (roundSamples.size >= 3600) roundSamples.removeAt(0)
            roundSamples.add(sample)

            // V15.92 方向盘转角自学习自动弹 360 AVM
            SteeringAngle360Controller.onTelemetry(context, snapshot.steeringAngleRaw, curSpeed)
            SeatMotorController.onVehicleTelemetry(context, snapshot.doorFrOpen, snapshot.gear, curSpeed)

            // 急加速 / 急刹车去抖计数
            if (hardAccelCooldown > 0) hardAccelCooldown--
            if (hardBrakeCooldown > 0) hardBrakeCooldown--
            if ((snapshot.accelPercent ?: 0f) >= 65f && hardAccelCooldown == 0) {
                roundHardAccel++
                hardAccelCooldown = 4
            }
            if (brakePct >= 55f && hardBrakeCooldown == 0) {
                roundHardBrake++
                hardBrakeCooldown = 4
            }

            // V14.1 基于转速的发动机启停判定：打开软件时若发动机已在运行，静默识别不播报“发动机启动”
            val liveRpm = snapshot.rpm
            val curRpm = liveRpm ?: 0
            // V14.6.4 彻底杜绝刚打开软件检测期间误报“发动机启动”：
            // 1) 启动前 6 秒为静默基线窗口，期间若转速已 >=680 直接静默记为运行中，绝不播报；
            // 2) 必须先在软件稳定运行期间确认过“熄火”(curRpm < 150 连续 3 次)，之后再 >=680 连续 3 次才播报启动！
            val inStartupGrace = (System.currentTimeMillis() - appOpenedAtMs) < 6000L
            if (!engineStateInitialized && liveRpm != null) {
                engineStateInitialized = true
                rpmHighTicks = 0
                rpmZeroTicks = 0
                if (curRpm >= 680) {
                    engineRunning = true
                    roundStartMs = now.time
                    roundStartOdo = snapshot.odoKm
                } else {
                    engineRunning = false
                }
            } else if (!engineStateInitialized) {
                // 等待实车第一帧真实转速到达前不做任何启停播报
            } else if (curRpm >= 680) {
                rpmHighTicks++
                rpmZeroTicks = 0
                if (!engineRunning && rpmHighTicks >= 3) {
                    engineRunning = true
                    roundSamples.clear()
                    roundSamples.add(sample)
                    roundStartMs = now.time
                    roundStartOdo = snapshot.odoKm
                    roundHardAccel = 0
                    roundHardBrake = 0
                    hardAccelCooldown = 0
                    hardBrakeCooldown = 0
                    activeTripReport = null
                    if (!simDriving && !inStartupGrace && seenEngineOffStable) {
                        soundManager.play(SoundEvent.STARTUP)
                    }
                }
            } else if (curRpm < 150) {
                rpmZeroTicks++
                rpmHighTicks = 0
                if (!inStartupGrace && rpmZeroTicks >= 3) {
                    seenEngineOffStable = true
                }
                if (engineRunning && rpmZeroTicks >= 3) {
                    engineRunning = false
                    if (roundSamples.size >= 5) {
                        activeTripReport = buildTripRoundReport(
                            startMs = roundStartMs,
                            endMs = now.time,
                            startOdoKm = roundStartOdo,
                            endOdoKm = snapshot.odoKm,
                            samples = roundSamples.toList(),
                            avgFuelL100 = snapshot.avgFuelL100,
                            hardAccelCount = roundHardAccel,
                            hardBrakeCount = roundHardBrake,
                            triggerLabel = if (simDriving) "模拟试驾结束 · 本回合行程报告" else "发动机已熄火 · 本回合行程结束"
                        )
                        soundManager.play(SoundEvent.GEAR_P)
                    }
                }
            }

            val liveOdo = snapshot.odoKm
            if (liveOdo != null && liveOdo > 0 && liveOdo != carProfile.odometerKm) {
                profileStore.syncLiveOdometerAndMaint(liveOdo, snapshot.maintKm)
                carProfile = profileStore.loadProfile()
            }
            chartSamples = historyStore.getSamples(0L)
            delay(1000)
        }
    }

    // V15.17.0 试驾模拟：平滑真实加减速→巡航→滑行→柔和制动循环（告别锯齿波）
    LaunchedEffect(simDriving) {
        var tick = 0
        var speedF = (snapshot.speedKmh ?: 20).toFloat()
        var accelF = 0f
        var brakeF = 0f
        while (simDriving) {
            tick++
            val phase = (tick % 80) // 40秒一个完整驾驶周期
            val targetAccel: Float
            val targetBrake: Float
            when {
                phase < 22 -> { // 平稳起步加速
                    targetAccel = (28f + kotlin.math.sin(phase / 22.0 * Math.PI).toFloat() * 38f)
                    targetBrake = 0f
                }
                phase < 42 -> { // 巡航微调
                    targetAccel = (16f + kotlin.math.sin(tick * 0.25).toFloat() * 6f).coerceAtLeast(8f)
                    targetBrake = 0f
                }
                phase < 52 -> { // 松油滑行
                    targetAccel = 0f
                    targetBrake = 0f
                }
                phase < 70 -> { // 柔和踩刹车减速
                    targetAccel = 0f
                    targetBrake = (18f + kotlin.math.sin((phase - 52) / 18.0 * Math.PI).toFloat() * 34f)
                }
                else -> { // 红灯慢停待命
                    targetAccel = 0f
                    targetBrake = 10f
                }
            }
            accelF += (targetAccel - accelF) * 0.32f
            brakeF += (targetBrake - brakeF) * 0.32f
            val deltaV = (accelF * 0.085f) - (brakeF * 0.12f) - 0.18f
            speedF = (speedF + deltaV).coerceIn(0f, 118f)
            val nextSpeed = speedF.toInt()
            val rpm = (780f + speedF * 25f + accelF * 18f + (sin(tick * 0.22) * 55.0).toFloat())
                .toInt()
                .coerceIn(760, 5200)
            val volt = 13.7f + (sin(tick * 0.2) * 0.2).toFloat()
            val coolant = (86 + nextSpeed / 16).coerceIn(85, 96)
            val simAccel = accelF.coerceIn(0f, 100f)
            val simBrake = brakeF.coerceIn(0f, 100f)
            val simSteer = (sin(tick * 0.16) * 75.0).toFloat()
            snapshot = snapshot.copy(
                speedKmh = nextSpeed,
                rpm = rpm,
                voltage = volt,
                coolantC = coolant,
                indoorTempC = 23.5f,
                ambientTempC = 18.0f,
                accelPercent = simAccel,
                brakePercent = simBrake,
                steeringAngleRaw = simSteer,
                avgFuelL100 = 8.4f,
                oilLevelPct = 95,
                gear = "D"
            )
            delay(500)
        }
    }

    LaunchedEffect(snapshot, activeSkin, casting) {
        val activeNow = com.xingyuel.cockpit.cluster.ClusterOverlayConfig.activePresentation?.get() != null
        if (activeNow != casting) casting = activeNow
        onUpdateCast(snapshot, activeSkin)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(v8Palette.bgBrush)) {
        val isCompactLayout = maxHeight > maxWidth || maxWidth < 600.dp
        CompositionLocalProvider(LocalCompactLayout provides isCompactLayout) {
        Box(modifier = Modifier.fillMaxSize()) {
        // 不随每帧车况查询系统服务。时钟每秒更新，设置页返回时也会重新同步。
        val accessGranted = remember(clock) { MediaNotificationStore.isAccessibilityEnabled(context) }
        val mediaGranted = remember(clock) { MediaNotificationStore.isNotificationAccessEnabled(context) }
        val projectionAvailable = remember(clock) { GeelyDimProjection.isAvailable() }
        val overlayGranted = remember(clock) { Settings.canDrawOverlays(context) }
        val activeChannelsCount = listOf(
                snapshot.ecarxAvailable,
                snapshot.ecarxAvailable,
                snapshot.ecarxAvailable,
                adbConnected,
                autoNaviSnap.active,
                mediaGranted,
                accessGranted,
                projectionAvailable,
                lanRunning,
                obdJob?.isActive == true
            ).count { it }
        Column(modifier = Modifier.fillMaxSize().padding(if (isCompactLayout) 8.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 顶栏：手机竖屏/分屏自动收拢为清爽极简条 + 「⋯ 更多」浮层，车机横屏完整展开
            if (isCompactLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ui.bgPanel)
                        .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            "Binz小助手",
                            color = ui.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.bubbleClickable { triggerCheckUpdate() }
                        )
                        if (linkState.isAnyConnected && linkState.received != null && !snapshot.ecarxAvailable) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF28A745)))
                            Text("已同步", color = Color(0xFF28A745), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        availableUpdate?.let { pUpd ->
                            val pReady = !updateBusy && (updateProgress >= 100 || AutoUpdater.findCachedApk(context, pUpd.versionCode) != null)
                            val pShow = updateBusy || !updateDialogVisible || pReady
                            if (pShow) {
                                val pColor = if (pReady) v8Palette.green else ui.accent
                                val pTrans = rememberInfiniteTransition(label = "pUpdBling")
                                val pAlpha by pTrans.animateFloat(
                                    initialValue = 0.40f,
                                    targetValue = 0.95f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                                        repeatMode = RepeatMode.Reverse
                                    ),
                                    label = "pUpdAlpha"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (pReady) v8Palette.greenSoft else ui.accentSoft)
                                        .border(1.2.dp, pColor.copy(alpha = pAlpha), RoundedCornerShape(50))
                                        .bubbleClickable { updateDialogVisible = true }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = when {
                                            pReady -> "安装"
                                            updateBusy -> "${updateProgress}%"
                                            else -> "新版本"
                                        },
                                        color = pColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        val compactLinkText = when {
                            linkState.wifiConnected && linkState.btConnected -> "双连"
                            linkState.wifiConnected -> "WiFi"
                            linkState.btConnected -> "蓝牙"
                            linkState.enabled -> "通道"
                            else -> "通道"
                        }
                        val compactLinkColor = when {
                            linkState.isAnyConnected -> Color(0xFF28A745)
                            linkState.enabled -> Color(0xFFFF9500)
                            else -> ui.textSecondary
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (linkState.isAnyConnected) Color(0x2228A745) else ui.bgCard)
                                .border(1.dp, if (linkState.isAnyConnected) Color(0x6628A745) else ui.border, RoundedCornerShape(50))
                                .bubbleClickable { showLinkOverlay = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(compactLinkColor))
                            Text(compactLinkText, color = compactLinkColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (layoutDragLocked) ui.bgCard else Color(0x2234C759))
                                .border(1.dp, if (layoutDragLocked) ui.border else Color(0x6634C759), RoundedCornerShape(50))
                                .bubbleClickable {
                                    layoutDragLocked = !layoutDragLocked
                                    prefs.edit().putBoolean("layout_drag_locked", layoutDragLocked).apply()
                                    onToast(if (layoutDragLocked) "已锁定布局（防误拖）" else "已解锁：长按卡片即可拖动排序")
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(if (layoutDragLocked) "🔒" else "🔓", fontSize = 11.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ui.accentSoft)
                                .border(1.dp, ui.accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .bubbleClickable { showCompactTopMenu = true }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("⋯ 更多", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        "Binz小助手",
                        color = ui.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .bubbleClickable { triggerCheckUpdate() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    // 保留：服务状态
                    val quickSvcOk = onBridge.isConnected &&
                        accessGranted &&
                        mediaGranted &&
                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || overlayGranted)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (quickSvcOk) v8Palette.greenSoft else ui.bgCard)
                            .bubbleClickable { showServiceStatusDialog = true }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (quickSvcOk) v8Palette.green else v8Palette.orange)
                        )
                        Text(
                            text = "服务状态",
                            color = if (quickSvcOk) v8Palette.green else ui.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    // V15.55 手机⇄车机双通道状态胶囊（点开弹出 Wi-Fi + 蓝牙 + 文件互传 + 车况同步）
                    val linkColor = when {
                        !linkState.enabled -> ui.textSecondary
                        linkState.isAnyConnected -> v8Palette.green
                        else -> v8Palette.orange
                    }
                    val linkLabel = when {
                        !linkState.enabled -> "通道"
                        linkState.activeChannelLabel != null -> "通道·${linkState.activeChannelLabel}"
                        else -> "通道待连"
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (linkState.isAnyConnected) v8Palette.greenSoft else ui.bgCard)
                            .bubbleClickable { showLinkOverlay = true }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(linkColor)
                        )
                        Text(
                            text = linkLabel,
                            color = if (linkState.isAnyConnected) v8Palette.green else if (linkState.enabled) v8Palette.orange else ui.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (virtualSimState.enabled && !onBridge.isConnected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFF59E0B).copy(alpha = 0.22f))
                                .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.65f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("● 模拟车机", color = Color(0xFFF59E0B), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    if (casting) {
                        Box(modifier = Modifier.clip(RoundedCornerShape(50)).background(ui.accentSoft).padding(horizontal = 8.dp, vertical = 3.dp)) {
                            Text("投屏 #$selectedDisplayId", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    availableUpdate?.let { capUpd ->
                        val capReady = !updateBusy && (updateProgress >= 100 || AutoUpdater.findCachedApk(context, capUpd.versionCode) != null)
                        val capShow = updateBusy || !updateDialogVisible || capReady
                        if (capShow) {
                            val capColor = ui.accent
                            val blingTrans = rememberInfiniteTransition(label = "updBling")
                            val blingAlpha by blingTrans.animateFloat(
                                initialValue = 0.35f,
                                targetValue = 0.95f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "updBlingAlpha"
                            )
                            Box(
                                modifier = Modifier
                                    .wrapContentWidth()
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                ui.accentSoft,
                                                capColor.copy(alpha = 0.16f + 0.14f * blingAlpha)
                                            )
                                        )
                                    )
                                    .border(1.3.dp, capColor.copy(alpha = blingAlpha), RoundedCornerShape(50))
                                    .bubbleClickable { updateDialogVisible = true }
                                    .padding(horizontal = 11.dp, vertical = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier.wrapContentWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(capColor)
                                    )
                                    Text(
                                        text = when {
                                            capReady -> "安装更新 V${capUpd.versionName}"
                                            updateBusy -> "更新中 ${updateProgress}%"
                                            else -> "新版本 V${capUpd.versionName}"
                                        },
                                        color = capColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (updateBusy) {
                                        Box(
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(ui.bgPanel)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((updateProgress / 100f).coerceIn(0.06f, 1f))
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(capColor)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // 顶栏微型音量/亮度胶囊（带背景进度条，记录水平中心用于下方居中弹出）
                    listOf(
                        Triple("vol", "🔊 ${volumePercent}%", (volumePercent / 100f).coerceIn(0f, 1f)),
                        Triple("bright", "☀ ${(brightness * 100).toInt()}%", brightness.coerceIn(0f, 1f))
                    ).forEach { (key, label, ratio) ->
                        val active = quickHudPopover == key
                        Box(
                            modifier = Modifier
                                .height(25.dp)
                                .wrapContentWidth()
                                .onGloballyPositioned { coords ->
                                    val cX = coords.positionInRoot().x + coords.size.width / 2f
                                    if (key == "vol") volAnchorCenterX = cX else brightAnchorCenterX = cX
                                }
                                .clip(RoundedCornerShape(50))
                                .background(ui.bgCard)
                                .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(50))
                                .bubbleClickable { quickHudPopover = if (active) null else key }
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(ratio.coerceAtLeast(0.06f))
                                        .background(ui.accent.copy(alpha = if (key == "vol") 0.22f else 0.18f))
                                )
                            }
                            Text(
                                text = label,
                                color = if (active) ui.accent else ui.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 9.dp)
                            )
                        }
                    }
                    // 精简 ADB 圆点胶囊（点击弹出防误触 ADB 终端弹窗）
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (adbConnected) ui.accentSoft else ui.bgCard)
                            .border(1.dp, if (adbConnected) ui.accent.copy(alpha = 0.5f) else ui.border, RoundedCornerShape(50))
                            .bubbleClickable {
                                if (!adbConnected && !adbBusy) connectLocalAdb(silent = false)
                                showAdbTerminalModal = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (adbConnected) ui.accent else ui.textSecondary))
                        Text(
                            text = if (adbConnected) "ADB" else if (adbBusy) "连接中" else "ADB",
                            color = if (adbConnected) ui.accent else ui.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    // 紧凑锁定图标
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (layoutDragLocked) ui.bgCard else v8Palette.greenSoft)
                            .border(1.dp, if (layoutDragLocked) ui.border else v8Palette.green.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .bubbleClickable {
                                layoutDragLocked = !layoutDragLocked
                                prefs.edit().putBoolean("layout_drag_locked", layoutDragLocked).apply()
                                onToast(if (layoutDragLocked) "已锁定布局" else "已解锁拖动排序")
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(if (layoutDragLocked) "🔒" else "🔓", fontSize = 10.5.sp)
                    }
                    // V15.2.0 旗舰级玻璃磨砂右上角快捷切换胶囊组（带矢量图标与主题色点）
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(ui.bgCard.copy(alpha = 0.96f), ui.bgPanel.copy(alpha = 0.92f))
                                )
                            )
                            .border(1.dp, ui.accent.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ui.accentSoft)
                                .bubbleClickable {
                                    val next = when (layoutOrientMode) {
                                        "auto" -> "port"
                                        "port" -> "land"
                                        else -> "auto"
                                    }
                                    layoutOrientMode = next
                                    prefs.edit().putString("layout_orient_mode", next).apply()
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = when (layoutOrientMode) {
                                    "port" -> "竖屏"
                                    "land" -> "横屏"
                                    else -> "自动"
                                },
                                color = ui.accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ui.bgPanel.copy(alpha = 0.72f))
                                .bubbleClickable { showUiStylePicker = true }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(ui.accent)
                            )
                            Text(uiStyle.label, color = ui.textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        val autoCfgDayNight by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
                        val dnMenuState by FloatingCapsuleBus.menuState.collectAsState()
                        var carDisplayMode by remember { mutableIntStateOf(prefs.getInt("car_theme_mode", 2)) } // 0=白色, 1=黑色, 2=自动
                        val curAppDnMode = when {
                            autoCfgDayNight.followCarDayNight -> 2
                            darkMode -> 1
                            else -> 0
                        }
                        val applyAppDnMode: (Int) -> Unit = { m ->
                            when (m) {
                                0 -> {
                                    darkMode = false
                                    prefs.edit().putBoolean("dark_mode", false).apply()
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(followCarDayNight = false)
                                    }
                                    AutomationEngine.notifyManualDayNight(false, "top_bar")
                                }
                                1 -> {
                                    darkMode = true
                                    prefs.edit().putBoolean("dark_mode", true).apply()
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(followCarDayNight = false)
                                    }
                                    AutomationEngine.notifyManualDayNight(true, "top_bar")
                                }
                                else -> {
                                    carDisplayMode = 2
                                    prefs.edit().putInt("car_theme_mode", 2).apply()
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(
                                            followCarDayNight = true,
                                            dayNightEnabled = true,
                                            dayNightMode = com.xingyuel.cockpit.automation.DayNightTargetMode.FOLLOW_SENSOR
                                        )
                                    }
                                    AutomationEngine.syncSubServices(context)
                                }
                            }
                        }
                        val applyCarDnMode: (Int) -> Unit = { cm ->
                            carDisplayMode = cm
                            prefs.edit().putInt("car_theme_mode", cm).apply()
                            when (cm) {
                                0 -> {
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(dayNightEnabled = false)
                                    }
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { com.xingyuel.cockpit.automation.AdvancedVhalBridge.setDayNightMode(context, false) }
                                        runCatching { LocalAdbClient(context).setSystemNightMode("no") }
                                    }
                                    CockpitBannerBus.show("中控主题：浅色（白天）")
                                }
                                1 -> {
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(dayNightEnabled = false)
                                    }
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { com.xingyuel.cockpit.automation.AdvancedVhalBridge.setDayNightMode(context, true) }
                                        runCatching { LocalAdbClient(context).setSystemNightMode("yes") }
                                    }
                                    CockpitBannerBus.show("中控主题：深色（黑夜）")
                                }
                                else -> {
                                    com.xingyuel.cockpit.automation.AutomationPrefs.update(context) {
                                        it.copy(
                                            dayNightEnabled = true,
                                            dayNightMode = com.xingyuel.cockpit.automation.DayNightTargetMode.FOLLOW_SENSOR
                                        )
                                    }
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { LocalAdbClient(context).setSystemNightMode("auto") }
                                    }
                                    AutomationEngine.syncSubServices(context)
                                    CockpitBannerBus.show("中控主题：自动随环境光")
                                }
                            }
                        }
                        LaunchedEffect(autoCfgDayNight.followCarDayNight) {
                            if (autoCfgDayNight.followCarDayNight) {
                                while (true) {
                                    val nightNow = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching {
                                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.isNightBySensor(context)
                                        }.getOrNull()
                                    }
                                    if (nightNow != null && nightNow != darkMode) {
                                        darkMode = nightNow
                                        prefs.edit().putBoolean("dark_mode", nightNow).apply()
                                    }
                                    kotlinx.coroutines.delay(2500L)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (curAppDnMode == 1 || curAppDnMode == 2) ui.accent.copy(alpha = 0.22f) else ui.bgCard)
                                .border(1.dp, if (curAppDnMode == 1 || curAppDnMode == 2) ui.accent.copy(alpha = 0.65f) else ui.border, RoundedCornerShape(50))
                                .bubbleClickable {
                                    val isOpen = dnMenuState.menu is FloatingCapsuleMenu.DayNightCapsuleMenu
                                    if (!isOpen) {
                                        // 第一下点击：不切换模式，仅弹出顶部双排昼夜胶囊
                                        FloatingCapsuleBus.show(
                                            FloatingCapsuleMenu.DayNightCapsuleMenu(
                                                appMode = curAppDnMode,
                                                carMode = carDisplayMode,
                                                onSelectAppMode = applyAppDnMode,
                                                onSelectCarMode = applyCarDnMode
                                            )
                                        )
                                    } else {
                                        // 胶囊已打开时再次点击：白天 → 黑夜 → 自动 循环切换
                                        val nextMode = (curAppDnMode + 1) % 3
                                        applyAppDnMode(nextMode)
                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                            if (cur is FloatingCapsuleMenu.DayNightCapsuleMenu) cur.copy(appMode = nextMode) else cur
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CarQuickVectorIcon(
                                type = CarQuickIconType.DAY_NIGHT,
                                tint = if (curAppDnMode != 0) ui.accent else ui.textPrimary,
                                isAltState = darkMode,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = when (curAppDnMode) {
                                    0 -> "日间"
                                    1 -> "夜间"
                                    else -> "自动"
                                },
                                color = if (curAppDnMode != 0) ui.accent else ui.textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 主体区：宽屏为左侧导航 + 右侧内容；竖屏/星越L分屏为全宽内容 + 底部胶囊导航
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isCompactLayout) {
                var navCollapsed by remember { mutableStateOf(prefs.getBoolean("nav_collapsed", false)) }
                val navWidth by animateDpAsState(
                    targetValue = if (navCollapsed) 62.dp else 120.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                    label = "nav_rail_width"
                )
                val railCorner = v8Palette.cardCornerDp.coerceIn(12, 22).dp
                val itemCorner = (v8Palette.cardCornerDp - 4).coerceIn(8, 14).dp
                Column(
                    modifier = Modifier
                        .width(navWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(railCorner))
                        .background(ui.bgPanel)
                        .border(v8Palette.borderWidthDp.dp, ui.border, RoundedCornerShape(railCorner))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // 整个标题栏均可点按，收起时保留短文字入口。
                    Row(
                        modifier = Modifier.fillMaxWidth().height(38.dp)
                            .clip(RoundedCornerShape(itemCorner))
                            .background(ui.bgCard.copy(alpha = 0.76f))
                            .bubbleClickable {
                                navCollapsed = !navCollapsed
                                prefs.edit().putBoolean("nav_collapsed", navCollapsed).apply()
                            }
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = if (navCollapsed) Arrangement.Center else Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!navCollapsed) {
                            Text("驾驶菜单", color = ui.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(if (navCollapsed) "»" else "«", color = ui.accent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }

                    val navBounds = remember { mutableStateMapOf<Int, Rect>() }
                    var dragNavIdx by remember { mutableStateOf(-1) }
                    var hoverNavIdx by remember { mutableStateOf(-1) }

                    navTabOrder.forEachIndexed { idx, tab ->
                        val selected = tab == activeTab
                        val isDragging = dragNavIdx == idx
                        val isHovered = hoverNavIdx == idx && dragNavIdx != idx
                        var dragOffsetY by remember(tab.name) { mutableStateOf(0f) }
                        var myCenter by remember(tab.name) { mutableStateOf(Offset.Zero) }
                        val navScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.05f else if (isHovered) 0.96f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            label = "nav_drag_scale"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 10f else 0f)
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInRoot()
                                    val rect = Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
                                    myCenter = rect.center
                                    navBounds[idx] = rect
                                }
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = navScale
                                    scaleY = navScale
                                }
                                .clip(RoundedCornerShape(itemCorner))
                                .background(if (selected) v8Palette.navActiveBg else Color.Transparent)
                                .then(
                                    when {
                                        isDragging -> Modifier.border(1.5.dp, v8Palette.accent, RoundedCornerShape(itemCorner))
                                        isHovered -> Modifier.border(1.5.dp, v8Palette.accent.copy(alpha = 0.7f), RoundedCornerShape(itemCorner))
                                        selected -> Modifier.border(1.dp, v8Palette.accent.copy(alpha = 0.5f), RoundedCornerShape(itemCorner))
                                        else -> Modifier
                                    }
                                )
                                .then(
                                    if (!layoutDragLocked) {
                                        Modifier.pointerInput(idx, navTabOrder, layoutDragLocked) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    dragNavIdx = idx
                                                    hoverNavIdx = -1
                                                    dragOffsetY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetY += dragAmount.y
                                                    val curCenter = Offset(myCenter.x, myCenter.y + dragOffsetY)
                                                    hoverNavIdx = navBounds.entries.firstOrNull { (otherIdx, rect) ->
                                                        otherIdx != idx && rect.contains(curCenter)
                                                    }?.key ?: -1
                                                },
                                                onDragEnd = {
                                                    if (hoverNavIdx in navTabOrder.indices && hoverNavIdx != idx) {
                                                        val next = navTabOrder.toMutableList()
                                                        val tmp = next[idx]
                                                        next[idx] = next[hoverNavIdx]
                                                        next[hoverNavIdx] = tmp
                                                        navTabOrder = next
                                                        prefs.edit().putString("nav_tab_order", next.joinToString(",") { it.name }).apply()
                                                    }
                                                    dragNavIdx = -1
                                                    hoverNavIdx = -1
                                                    dragOffsetY = 0f
                                                },
                                                onDragCancel = {
                                                    dragNavIdx = -1
                                                    hoverNavIdx = -1
                                                    dragOffsetY = 0f
                                                }
                                            )
                                        }
                                    } else Modifier
                                )
                                .bubbleClickable { activeTab = tab }
                                .heightIn(min = 40.dp)
                                .padding(horizontal = if (navCollapsed) 4.dp else 7.dp, vertical = 6.dp),
                            contentAlignment = if (navCollapsed) Alignment.Center else Alignment.CenterStart
                        ) {
                            if (navCollapsed) {
                                Text(
                                    text = tab.shortTitle,
                                    color = if (selected) v8Palette.navActiveText else ui.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) v8Palette.navActiveText else Color.Transparent)
                                    )
                                    Box(
                                        modifier = Modifier.width(18.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tab.icon,
                                            color = if (selected) v8Palette.navActiveText else ui.accent,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = tab.title,
                                        color = if (selected) v8Palette.navActiveText else ui.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                    if (!navCollapsed) {
                        Text(
                            if (layoutDragLocked) "布局已锁定" else "长按拖动排序",
                            color = ui.textSecondary.copy(alpha = 0.7f),
                            fontSize = 9.sp,
                            modifier = Modifier.padding(top = 2.dp, bottom = 3.dp, start = 6.dp)
                        )
                    }
                    val verStr = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrDefault("12.7.0") }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(itemCorner))
                            .background(ui.bgCard.copy(alpha = 0.7f))
                            .border(1.dp, ui.border, RoundedCornerShape(itemCorner))
                            .bubbleClickable { triggerCheckUpdate() }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (navCollapsed) {
                            Text("↻", color = v8Palette.accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            Text("V$verStr", color = ui.textSecondary, fontSize = 8.sp, maxLines = 1)
                        } else {
                            Text("V$verStr", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("检查更新", color = v8Palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { CockpitMotion.navTabTransform() },
                        label = "tab_switch"
                    ) { tab ->
                        when (tab) {
                            CockpitTab.HOME -> HomeScreenV9(
                                clock = clock,
                                dateText = dateText,
                                snapshot = snapshot,
                                autoNavi = autoNaviSnap,
                                nowPlaying = nowPlaying,
                                isPlaying = isMusicPlaying,
                                volumePercent = volumePercent,
                                selectedSource = selectedMusicSource,
                                installedApps = installedApps,
                                tripSummary = tripSummary,
                                cardOrder = homeCardOrder,
                                dragLocked = layoutDragLocked,
                                onSwapCards = { fromIdx, toIdx ->
                                    if (fromIdx in homeCardOrder.indices && toIdx in homeCardOrder.indices && fromIdx != toIdx) {
                                        val next = homeCardOrder.toMutableList()
                                        val tmp = next[fromIdx]
                                        next[fromIdx] = next[toIdx]
                                        next[toIdx] = tmp
                                        homeCardOrder = next
                                        prefs.edit().putString("home_card_order", next.joinToString(",")).apply()
                                    }
                                },
                                winterActive = winterSceneActive,
                                summerActive = summerSceneActive,
                                napSceneActive = napActive,
                                currentBrightness = brightness,
                                trunkStatusHint = trunkLastCmdText,
                                palette = v8Palette,
                                ui = ui,
                                onMediaPrev = { sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
                                onMediaPlayPause = {
                                    val nowClick = System.currentTimeMillis()
                                    if (nowClick - lastMediaKeyDispatchMs >= 280L) {
                                        isMusicPlaying = !isMusicPlaying
                                        sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                    }
                                },
                                onMediaNext = { sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_NEXT) },
                                onVolumeStep = { deltaPct ->
                                    val next = (volumePercent + deltaPct).coerceIn(0, 100)
                                    volumePercent = next
                                    onSetVolumePercent(next)
                                },
                                onVolumeSet = { targetPct ->
                                    lastLocalVolTouchMs = System.currentTimeMillis()
                                    volumePercent = targetPct.coerceIn(0, 100)
                                    onSetVolumePercent(volumePercent)
                                },
                                onExpandMusicDetail = {
                                    val music = com.xingyuel.cockpit.music.UnifiedMusicController
                                    val current = music.state.value
                                    music.openFullPlayer(when {
                                        current.controlsBuiltin -> current.currentTrack?.sourceType
                                        current.externalSelected || isMusicPlaying -> com.xingyuel.cockpit.music.SourceType.EXTERNAL
                                        else -> null
                                    })
                                },
                                onSetDriverHeat = { lv ->
                                    // V14.3 主驾加热与通风互斥：开加热自动关通风
                                    if (lv > 0 && snapshot.driverSeatVent > 0) {
                                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, 0)
                                    }
                                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                    snapshot = snapshot.copy(
                                        driverSeatHeat = lv,
                                        driverSeatVent = if (lv > 0) 0 else snapshot.driverSeatVent
                                    )
                                },
                                onSetDriverVent = { lv ->
                                    // V14.3 主驾通风与加热互斥：开通风自动关加热
                                    if (lv > 0 && snapshot.driverSeatHeat > 0) {
                                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, 0)
                                    }
                                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                    snapshot = snapshot.copy(
                                        driverSeatVent = lv,
                                        driverSeatHeat = if (lv > 0) 0 else snapshot.driverSeatHeat
                                    )
                                },
                                onTrunkDirect = { cmd ->
                                    val label = when (cmd) {
                                        CarProperties.TRUNK_OPEN -> "打开"
                                        CarProperties.TRUNK_PAUSE -> "急停"
                                        else -> "关闭"
                                    }
                                    val runTrunk = {
                                        val ok = onBridge.setTrunkDirect(cmd)
                                        trunkLastCmdText = if (ok) "已发送：$label" else "$label(未响应)"
                                        onToast(if (ok) "电动后备箱：已发送「$label」指令" else "电动后备箱：「$label」未响应（请确认P挡/ECARX）")
                                    }
                                    if (cmd == CarProperties.TRUNK_PAUSE) {
                                        runTrunk()
                                    } else {
                                        SafetyConfirmBus.ask(
                                            title = "确认${label}电动后备箱？",
                                            message = if (cmd == CarProperties.TRUNK_OPEN) "请确认车尾周围无障碍物且车辆处于安全停放状态。" else "请确认后备箱周围无人，避免夹手。",
                                            confirmLabel = "确认$label",
                                            onConfirm = runTrunk
                                        )
                                    }
                                },
                                onRunScene = { scene ->
                                    when (scene) {
                                        "winter" -> {
                                            val turnOn = !winterSceneActive
                                            winterSceneActive = turnOn
                                            val lv = if (turnOn) 3 else 0
                                            onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                            onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (turnOn) 1 else 0)
                                            snapshot = snapshot.copy(driverSeatHeat = lv, rearDefrostOn = turnOn)
                                            onToast(if (turnOn) "❄️ 冬季暖车已开启（再点一次关闭）" else "❄️ 冬季暖车已关闭")
                                        }
                                        "summer" -> {
                                            val turnOn = !summerSceneActive
                                            summerSceneActive = turnOn
                                            val lv = if (turnOn) 3 else 0
                                            onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                            onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, lv)
                                            snapshot = snapshot.copy(driverSeatVent = lv, passengerSeatVent = lv)
                                            onToast(if (turnOn) "☀️ 夏季速冷已开启（再点一次关闭）" else "☀️ 夏季速冷已关闭")
                                        }
                                        "nap" -> {
                                            if (!napActive) {
                                                napRemainSec = 1800
                                                napActive = true
                                                applyBrightness(0.15f)
                                                onToast("🌙 午休小憩已开启（护眼暗屏 + 30分闹钟）")
                                            } else {
                                                napActive = false
                                                applyBrightness(0.90f)
                                                onToast("🌙 午休小憩已关闭，屏幕恢复明亮")
                                            }
                                        }
                                        "wash" -> {
                                            val nextWiper = !snapshot.wiperServiceOn
                                            SafetyConfirmBus.ask(
                                                title = if (nextWiper) "确认竖起雨刮维修位？" else "确认恢复雨刮归位？",
                                                message = if (nextWiper) "前雨刮将自动移动至挡风玻璃中央维修位置，请确认前挡无遮挡物。" else "请确认前雨刮臂已放回玻璃表面且周围无手部或异物。",
                                                confirmLabel = if (nextWiper) "确认竖起" else "确认归位"
                                            ) {
                                                onBridge.setToggle(CarProperties.WIPER_SERVICE_POSITION, CarProperties.AREA_FRONT_WIPER, if (nextWiper) 1 else 0)
                                                snapshot = snapshot.copy(wiperServiceOn = nextWiper)
                                                onToast(if (nextWiper) "🌧 雨刮维修位已竖起（再点恢复）" else "🌧 雨刮已恢复正常位置")
                                            }
                                        }
                                    }
                                },
                                onAmapAction = { act ->
                                    val ok = when (act) {
                                        "home" -> autoNaviBridge.sendGoHome()
                                        "company" -> autoNaviBridge.sendGoCompany()
                                        "gas" -> autoNaviBridge.sendSearchGasStation()
                                        "exit" -> autoNaviBridge.sendExitNavi()
                                        else -> false
                                    }
                                    if (!ok) onToast("未检测到高德车机版")
                                },
                                onLaunchApp = onLaunchApp,
                                onSetBrightness = { lvl -> applyBrightness(lvl) },
                                onTrimMemory = {
                                    if (adbConnected) {
                                        scope.launch {
                                            val res = adbClient.execShell("am kill-all")
                                            if (res.ok) ApiCallTracker.markCalled("adb_trim_mem")
                                            onToast(if (res.ok) "已清理 8155 后台冗余进程" else "清理失败")
                                        }
                                    } else {
                                        onToast("连接本机 ADB 后可一键深度清理 8155 内存")
                                    }
                                }
                            )
                            CockpitTab.OVERVIEW -> LiveMonitorScreen(
                                snapshot = snapshot,
                                simDriving = simDriving,
                                bgPanel = ui.bgPanel,
                                bgCard = ui.bgCard,
                                border = ui.border,
                                textPrimary = ui.textPrimary,
                                textSecondary = ui.textSecondary,
                                accent = ui.accent,
                                onSelectDetail = { activeMonitorDetail = it },
                                onToggleFrontDefrost = { next ->
                                    val v = if (next) 1 else 0
                                    onBridge.setToggle(CarProperties.HVAC_FUNC_DEFROST_FRONT_MAX, 0, v)
                                    onBridge.setToggle(CarProperties.HVAC_FUNC_DEFROST_FRONT, 0, v)
                                    onToast(if (next) "已开启前风挡强力除雾" else "已关闭前风挡除雾")
                                },
                                onToggleRearDefrost = {
                                    val next = !snapshot.rearDefrostOn
                                    onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (next) 1 else 0)
                                    snapshot = snapshot.copy(rearDefrostOn = next)
                                    onToast(if (next) "已开启后风挡除雾" else "已关闭后风挡除雾")
                                },
                                onSetDriverSeatHeat = { lv ->
                                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                    snapshot = snapshot.copy(driverSeatHeat = lv)
                                },
                                onSetDriverSeatVent = { lv ->
                                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                    snapshot = snapshot.copy(driverSeatVent = lv)
                                },
                                onSetPassSeatHeat = { lv ->
                                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                                    snapshot = snapshot.copy(passengerSeatHeat = lv)
                                },
                                onTrunkAction = { label ->
                                    val cmd = when (label) {
                                        "打开" -> CarProperties.TRUNK_OPEN
                                        "急停" -> CarProperties.TRUNK_PAUSE
                                        else -> CarProperties.TRUNK_CLOSE
                                    }
                                    val ok = onBridge.setTrunkDirect(cmd)
                                    onToast(if (ok) "电动后备箱：已发送「$label」指令" else "电动后备箱：「$label」未响应（请确认在P挡）")
                                },
                                onToast = onToast
                            )
                            CockpitTab.CLUSTER -> ClusterCastScreen(
                                activeSkin = activeSkin,
                                snapshot = snapshot,
                                dragLocked = layoutDragLocked,
                                clockText = clock,
                                displays = displays,
                                selectedDisplayId = selectedDisplayId,
                                dimAvailable = projectionAvailable,
                                onSelectDisplay = {
                                    selectedDisplayId = it
                                    prefs.edit().putInt("cast_display_id", it).apply()
                                },
                                onRefreshDisplays = { displays = onReadDisplays() },
                                onDiagnoseDim = { _ -> launchUnifiedProbe(0) },
                                casting = casting,
                                onToggleCast = {
                                    if (castToggleBusy) return@ClusterCastScreen
                                    castToggleBusy = true
                                    if (casting) {
                                        casting = false
                                        CockpitBannerBus.show("正在关闭仪表投射，恢复原厂仪表...")
                                        scope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                runCatching { onStopCast() }
                                            }
                                            castToggleBusy = false
                                        }
                                    } else {
                                        CockpitBannerBus.show("正在向 #${selectedDisplayId} 开启「${activeSkin.title}」...")
                                        val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                        casting = ok
                                        castToggleBusy = false
                                        if (ok) {
                                            CockpitBannerBus.show("已向 #${selectedDisplayId} 屏幕开启「${activeSkin.title}」投射")
                                        }
                                    }
                                },
                                onToggleGridRefresh = { ClusterOverlayConfig.refreshActive() },
                                onOpenSkinPicker = { showSkinPickerOverlay = true },
                                onOpenEditor = { editingClusterSkin = activeSkin },
                                layoutTick = clusterLayoutTick,
                                ui = ui
                            )
                            CockpitTab.CONTROL -> ControlScreen(
                                snapshot = snapshot,
                                cardOrder = controlCardOrder,
                                dragLocked = layoutDragLocked,
                                onSwapCards = { fromIdx, toIdx ->
                                    if (fromIdx in controlCardOrder.indices && toIdx in controlCardOrder.indices && fromIdx != toIdx) {
                                        val next = controlCardOrder.toMutableList()
                                        val tmp = next[fromIdx]
                                        next[fromIdx] = next[toIdx]
                                        next[toIdx] = tmp
                                        controlCardOrder = next
                                        prefs.edit().putString("control_card_order", next.joinToString(",")).apply()
                                    }
                                },
                                autoClimateOn = autoClimateOn,
                                autoSeatLevel = autoSeatLevel,
                                onToggleAutoClimate = {
                                    autoClimateOn = !autoClimateOn
                                    prefs.edit().putBoolean("auto_climate_on", autoClimateOn).apply()
                                },
                                onSelectAutoLevel = { lv ->
                                    autoSeatLevel = lv
                                    prefs.edit().putInt("auto_seat_level", lv).apply()
                                },
                                onUpdate = { snapshot = it },
                                onBridge = onBridge,
                                ui = ui
                            )
                            CockpitTab.SOUND -> SoundCenterScreen(
                                soundManager = soundManager,
                                masterOn = soundMasterOn,
                                version = soundVersion,
                                onToggleMaster = {
                                    soundMasterOn = !soundMasterOn
                                    soundManager.masterEnabled = soundMasterOn
                                    soundVersion++
                                },
                                onRefreshVersion = {
                                    soundNavChannel = soundManager.useNavChannel
                                    soundVersion++
                                },
                                doorAlertSec = doorAlertSec,
                                onDoorAlertSecChange = { sec ->
                                    doorAlertSec = sec
                                    soundManager.doorAlertSeconds = sec
                                },
                                lanRunning = lanRunning,
                                lanUrl = lanServer.serverUrl(),
                                onToggleLanServer = {
                                    if (lanRunning) {
                                        lanServer.stop()
                                        lanRunning = false
                                    } else {
                                        lanRunning = lanServer.start()
                                        if (!lanRunning) onToast("启动快传端口 8899 失败")
                                    }
                                },
                                bgPanel = ui.bgPanel,
                                bgCard = ui.bgCard,
                                border = ui.border,
                                textPrimary = ui.textPrimary,
                                textSecondary = ui.textSecondary,
                                accent = ui.accent,
                                insuranceDaysLeft = carProfile.insuranceDaysLeft,
                                inspectionDaysLeft = carProfile.inspectionDaysLeft,
                                onOpenDualAudioTransfer = {
                                    dualTransferModalCategory = com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO
                                },
                                onToast = onToast
                            )
                            CockpitTab.WALLPAPER -> com.xingyuel.cockpit.ui.WallpaperCenterScreen(
                                appDarkMode = darkMode,
                                bgPanel = ui.bgPanel,
                                bgCard = ui.bgCard,
                                border = ui.border,
                                accent = ui.accent,
                                accentSoft = v8Palette.accentSoft,
                                textPrimary = ui.textPrimary,
                                textSecondary = ui.textSecondary,
                                onToast = onToast,
                                onShowScreensaver = { path -> activeScreensaverPath = path },
                                onOpenDualWallpaperTransfer = {
                                    dualTransferModalCategory = com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER
                                },
                                externalRefreshTick = wallpaperAutoRefreshTick
                            )
                            CockpitTab.AI_ASSISTANT -> AiAssistantScreen(
                                snapshot = snapshot,
                                voiceTriggerToken = aiVoiceTriggerToken,
                                onSpeakTextWithCallback = { txt, useComm, onDone -> soundManager.speakTextWithCallback(txt, useComm, onDone) },
                                onStopSpeaking = { soundManager.stopSpeaking() },
                                audioChannel = remember(soundVersion) { soundManager.audioChannel },
                                onSelectAudioChannel = { ch ->
                                    soundManager.audioChannel = ch
                                    soundVersion++
                                },
                                onExecuteCarCommands = { cmds ->
                                    val executed = mutableListOf<String>()
                                    val feedbacks = mutableListOf<String>()
                                    cmds.forEach { rawCmd ->
                                        val firstColon = rawCmd.indexOf(':')
                                        val op = (if (firstColon >= 0) rawCmd.substring(0, firstColon) else rawCmd).trim().uppercase()
                                        val rawArg = if (firstColon >= 0) rawCmd.substring(firstColon + 1).trim() else ""
                                        val arg = rawArg.uppercase()
                                        when (op) {
                                            "ADB_SHELL" -> {
                                                val shellCmd = rawArg.removePrefix("adb shell ").trim()
                                                if (!com.xingyuel.cockpit.ui.AdbTerminalStore.isAiAllowed(context)) {
                                                    val msg = "ADB 权限未开启（请在「ADB终端」打开允许豆包执行）"
                                                    executed.add(msg)
                                                    feedbacks.add("ADB($shellCmd): $msg")
                                                } else if (shellCmd.isBlank()) {
                                                    executed.add("ADB 命令为空")
                                                } else if (com.xingyuel.cockpit.ui.AdbTerminalStore.isDangerousCommand(shellCmd)) {
                                                    adbLogs = (adbLogs + com.xingyuel.cockpit.ui.AdbLogEntry(
                                                        source = "豆包AI",
                                                        command = shellCmd,
                                                        ok = false,
                                                        output = "【安全拦截】高危命令已被阻止执行"
                                                    )).takeLast(120)
                                                    executed.add("已拦截高危 ADB 命令")
                                                    feedbacks.add("ADB($shellCmd): 【安全拦截】高危命令已被阻止执行")
                                                } else {
                                                    val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                        runCatching { adbClient.execShell(shellCmd) }
                                                            .getOrElse { e ->
                                                                com.xingyuel.cockpit.adb.AdbExecResult(
                                                                    ok = false,
                                                                    output = "执行异常：${e.javaClass.simpleName}: ${e.message ?: "请先连接无线 ADB"}"
                                                                )
                                                            }
                                                    }
                                                    val outTxt = res.output.ifBlank { if (res.ok) "（执行成功，无文本输出）" else "（执行失败）" }
                                                    adbLogs = (adbLogs + com.xingyuel.cockpit.ui.AdbLogEntry(
                                                        source = "豆包AI",
                                                        command = shellCmd,
                                                        ok = res.ok,
                                                        output = outTxt
                                                    )).takeLast(120)
                                                    executed.add("ADB ${if (res.ok) "成功" else "失败"}: $shellCmd")
                                                    feedbacks.add("ADB($shellCmd) [${if (res.ok) "OK" else "FAIL"}]:\n${outTxt.take(1200)}")
                                                }
                                            }
                                            "SCAN_SENSORS" -> {
                                                val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    runCatching { onBridge.probeRealCarSensors() }
                                                        .getOrElse { e -> "扫传感器异常：${e.message}" }
                                                }
                                                executed.add("已完成实车传感器扫描")
                                                feedbacks.add("SCAN_SENSORS 实车扫描结果:\n${report.take(1200)}")
                                            }
                                            "TEST_HVAC" -> {
                                                val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    val st = onBridge.readHvacLiveState()
                                                    val psd = com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                                                        com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN,
                                                        com.xingyuel.cockpit.automation.AdvancedVhalBridge.ZONE_GLOBAL
                                                    ) ?: com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                                                        com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN, 0
                                                    )
                                                    "power=${st.powerOn}, ac=${st.acOn}, auto=${st.autoOn}, fan=${st.fanLevel}, driverTemp=${st.driverTempC}, passTemp=${st.passTempC}, frontDefrost=${st.frontDefrostOn}, rearDefrost=${st.rearDefrostOn}, recirc=${st.recirculationOn}, passengerScreen=$psd"
                                                }
                                                executed.add("已读取空调与副驾屏实时状态")
                                                feedbacks.add("TEST_HVAC 实车状态: $report")
                                            }
                                            "TEST_DIM" -> {
                                                val pm = context.packageManager
                                                fun hasPkg(pkg: String): Boolean = runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
                                                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
                                                val dispStr = dm?.displays?.joinToString("; ") { "#${it.displayId}:${it.name}(${it.mode.physicalWidth}x${it.mode.physicalHeight})" } ?: "无"
                                                val report = "dimMode=${GeelyDimProjection.currentMode}, casting=$casting, displays=[$dispStr], geelySaver=${hasPkg("com.geely.screensaver")}, geelyMap=${hasPkg("com.geely.map")}, amapAuto=${hasPkg("com.autonavi.amapauto")}"
                                                executed.add("已完成 DIM 与原厂包名检测")
                                                feedbacks.add("TEST_DIM 检测结果: $report")
                                            }
                                            "SAVE_NOTE" -> {
                                                val parts = rawArg.split("|", limit = 3)
                                                val noteName = parts.getOrNull(0).orEmpty()
                                                val noteStatus = parts.getOrNull(1).orEmpty().ifBlank { "INFO" }
                                                val noteDetail = parts.getOrNull(2).orEmpty()
                                                val saved = com.xingyuel.cockpit.ai.CarApiKnowledgeStore.upsertNote(
                                                    context, noteName, noteStatus, noteDetail
                                                )
                                                if (saved != null) {
                                                    executed.add("已记入经验本：${saved.name} [${saved.status}]")
                                                    feedbacks.add("SAVE_NOTE 成功：[${saved.status}] ${saved.name} = ${saved.detail}")
                                                } else {
                                                    feedbacks.add("SAVE_NOTE 格式错误，请用 名称|OK/FAIL/INFO|具体结论")
                                                }
                                            }
                                            "READ_NOTES" -> {
                                                val allTxt = com.xingyuel.cockpit.ai.CarApiKnowledgeStore.exportText(context)
                                                executed.add("已读取实车接口经验本")
                                                feedbacks.add(allTxt.take(1400))
                                            }
                                            "OPEN_TAB" -> {
                                                when (arg) {
                                                    "HOME" -> { activeTab = CockpitTab.HOME; executed.add("已打开首页看板") }
                                                    "LIVE", "OVERVIEW" -> { activeTab = CockpitTab.OVERVIEW; executed.add("已打开实时监控") }
                                                    "CLUSTER" -> { activeTab = CockpitTab.CLUSTER; executed.add("已打开仪表投射") }
                                                    "WALLPAPER" -> { activeTab = CockpitTab.WALLPAPER; executed.add("已打开壁纸屏保中心") }
                                                    "CHARTS" -> { activeTab = CockpitTab.OVERVIEW; executed.add("已打开实时监控（点任意指标查看实时曲线）") }
                                                    "CONTROL" -> { activeTab = CockpitTab.CONTROL; executed.add("已打开车控开关") }
                                                    "SOUND" -> { activeTab = CockpitTab.SOUND; executed.add("已打开音效提示") }
                                                    "AI", "AI_ASSISTANT" -> { activeTab = CockpitTab.AI_ASSISTANT; executed.add("已打开 AI 助手") }
                                                    "PROFILE" -> { activeTab = CockpitTab.PROFILE; executed.add("已打开爱车档案") }
                                                    "ADB" -> { showAdbTerminalModal = true; executed.add("已打开 ADB 终端") }
                                                    "TOOLS", "SETTINGS" -> { activeTab = CockpitTab.TOOLS; executed.add("已打开系统设置") }
                                                    else -> Unit
                                                }
                                            }
                                            "APP_THEME" -> {
                                                val nextDark = when (arg) {
                                                    "LIGHT", "DAY", "WHITE" -> false
                                                    "NIGHT", "DARK" -> true
                                                    "TOGGLE" -> !darkMode
                                                    else -> {
                                                        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                                                        hr < 6 || hr >= 18
                                                    }
                                                }
                                                darkMode = nextDark
                                                prefs.edit().putBoolean("dark_mode", nextDark).apply()
                                                executed.add(if (nextDark) "已切换为夜间模式" else "已切换为日间模式")
                                            }
                                            "DIM_MODE" -> {
                                                val m = rawArg.toIntOrNull()?.coerceIn(1, 4) ?: 1
                                                GeelyDimProjection.currentMode = m
                                                if (casting) {
                                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                        runCatching { GeelyDimProjection.setProjection(true, context, m) }
                                                    }
                                                }
                                                executed.add("已切换 DIM 模式为 $m")
                                            }
                                            "SCREENSAVER" -> {
                                                activeTab = CockpitTab.WALLPAPER
                                                executed.add("已进入壁纸屏保中心")
                                            }
                                            "CLEAN_MEMORY" -> {
                                                val beforeMb = ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L))
                                                runCatching { System.gc() }
                                                val afterMb = ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L))
                                                executed.add("已清理缓存（约释放 ${(beforeMb - afterMb).coerceAtLeast(0L)} MB）")
                                            }
                                            "CHECK_UPDATE" -> {
                                                triggerCheckUpdate()
                                                executed.add("已开始检查更新")
                                            }
                                            "PASSENGER_SCREEN" -> {
                                                val on = arg == "ON" || arg == "1"
                                                com.xingyuel.cockpit.automation.AdvancedVhalBridge.setPassengerScreen(context, on)
                                                executed.add(if (on) "已打开副驾屏" else "已关闭副驾屏")
                                            }
                                            "HVAC_POWER" -> {
                                                val on = arg == "ON" || arg == "1"
                                                onBridge.setHvacPower(on)
                                                executed.add(if (on) "已开启空调" else "已关闭空调")
                                            }
                                            "HVAC_TEMP" -> {
                                                val temp = arg.toFloatOrNull()?.coerceIn(16f, 32f)
                                                if (temp != null) {
                                                    onBridge.setHvacTemp(1, temp)
                                                    onBridge.setHvacTemp(4, temp)
                                                    executed.add("空调已设 ${temp.toInt()}°C")
                                                }
                                            }
                                            "SEAT_HEAT_DRIVER" -> {
                                                val lv = arg.toIntOrNull()?.coerceIn(0, 3) ?: 0
                                                if (lv > 0) onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, 0)
                                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                                snapshot = snapshot.copy(driverSeatHeat = lv, driverSeatVent = if (lv > 0) 0 else snapshot.driverSeatVent)
                                                executed.add(if (lv == 0) "已关主驾加热" else "主驾加热 ${lv}档")
                                            }
                                            "SEAT_VENT_DRIVER" -> {
                                                val lv = arg.toIntOrNull()?.coerceIn(0, 3) ?: 0
                                                if (lv > 0) onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, 0)
                                                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                                snapshot = snapshot.copy(driverSeatVent = lv, driverSeatHeat = if (lv > 0) 0 else snapshot.driverSeatHeat)
                                                executed.add(if (lv == 0) "已关主驾通风" else "主驾通风 ${lv}档")
                                            }
                                            "SEAT_HEAT_PASS" -> {
                                                val lv = arg.toIntOrNull()?.coerceIn(0, 3) ?: 0
                                                if (lv > 0) onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, 0)
                                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                                                snapshot = snapshot.copy(passengerSeatHeat = lv, passengerSeatVent = if (lv > 0) 0 else snapshot.passengerSeatVent)
                                                executed.add(if (lv == 0) "已关副驾加热" else "副驾加热 ${lv}档")
                                            }
                                            "SEAT_VENT_PASS" -> {
                                                val lv = arg.toIntOrNull()?.coerceIn(0, 3) ?: 0
                                                if (lv > 0) onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, 0)
                                                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, lv)
                                                snapshot = snapshot.copy(passengerSeatVent = lv, passengerSeatHeat = if (lv > 0) 0 else snapshot.passengerSeatHeat)
                                                executed.add(if (lv == 0) "已关副驾通风" else "副驾通风 ${lv}档")
                                            }
                                            "NAVI_HOME" -> {
                                                autoNaviBridge.sendGoHome()
                                                executed.add("已发起高德导航回家")
                                            }
                                            "NAVI_COMPANY" -> {
                                                autoNaviBridge.sendGoCompany()
                                                executed.add("已发起高德导航去公司")
                                            }
                                            "NAVI_GAS" -> {
                                                autoNaviBridge.sendSearchGasStation()
                                                executed.add("已搜索附近加油站")
                                            }
                                            "CLUSTER_CAST" -> {
                                                val on = arg == "ON" || arg == "1"
                                                if (on && !casting) {
                                                    casting = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                                    executed.add(if (casting) "已开启仪表投射" else "仪表投射开启失败")
                                                } else if (!on && casting) {
                                                    onStopCast()
                                                    casting = false
                                                    executed.add("已关闭仪表投射")
                                                }
                                            }
                                            "PLAY_PAUSE" -> {
                                                sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                                executed.add("已切换播放/暂停")
                                            }
                                            "NEXT_TRACK" -> {
                                                sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_NEXT)
                                                executed.add("已切下一首")
                                            }
                                            "PREV_TRACK" -> {
                                                sendMediaKeySmart(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                                executed.add("已切上一首")
                                            }
                                        }
                                    }
                                    com.xingyuel.cockpit.ui.AiCommandBatchResult(
                                        summary = if (executed.isEmpty()) null else executed.joinToString(" · "),
                                        toolFeedback = if (feedbacks.isEmpty()) null else feedbacks.joinToString("\n\n")
                                    )
                                },
                                onJumpKeyMapping = {
                                    activeTab = CockpitTab.TOOLS
                                    CockpitBannerBus.show("请在「方向盘按键映射」中选择「唤醒 AI 语音助手」")
                                },
                                bgPanel = ui.bgPanel,
                                bgCard = ui.bgCard,
                                border = ui.border,
                                accent = ui.accent,
                                accentSoft = ui.accentSoft,
                                textPrimary = ui.textPrimary,
                                textSecondary = ui.textSecondary
                            )
                            CockpitTab.PROFILE -> CarProfileScreen(
                                palette = v8Palette,
                                profile = carProfile,
                                liveOdoKm = snapshot.odoKm,
                                liveMaintKm = snapshot.maintKm,
                                liveMaintDays = snapshot.maintDays,
                                liveOilPct = snapshot.oilLevelPct,
                                liveAvgFuel = snapshot.avgFuelL100,
                                liveAccelPct = snapshot.accelPercent,
                                liveAmbientC = snapshot.ambientTempC,
                                liveSteeringRaw = snapshot.steeringAngleRaw,
                                onAddOdometer = { delta ->
                                    profileStore.saveOdometer(carProfile.odometerKm + delta)
                                    carProfile = profileStore.loadProfile()
                                },
                                onMarkMaintenanceDone = {
                                    profileStore.markMaintenanceDone(carProfile.odometerKm)
                                    carProfile = profileStore.loadProfile()
                                },
                                onEditInspectionDate = { profileDatePickerMode = "inspection" },
                                onEditInsuranceDate = { profileDatePickerMode = "insurance" },
                                onEditVin = {
                                    vinInputText = carProfile.vinCode
                                    showVinEditor = true
                                },
                                onRedetectSystem = {
                                    carProfile = profileStore.detectAndCacheVehicleIdentity(force = true)
                                    onToast("已重新检测并缓存本机型号、系统版本与车架号")
                                }
                            )
                            CockpitTab.TOOLS -> ToolsScreen(
                                palette = v8Palette,
                                adbConnected = adbConnected,
                                adbStatusText = adbStatusText,
                                onConnectAdb = { connectLocalAdb(silent = false) },
                                onRunAdbAction = { label, block ->
                                    if (!adbConnected) {
                                        onToast("请先点上方「点此连 ADB」（需车机开启无线 ADB）")
                                    } else {
                                        scope.launch {
                                            val ok = block()
                                            onToast(if (ok) "已执行：$label" else "执行失败：$label")
                                        }
                                    }
                                },
                                adbClient = adbClient,
                                brightness = brightness,
                                onBrightnessChange = { applyBrightness(it) },
                                eyeCare = eyeCareFilter,
                                onToggleEyeCare = { eyeCareFilter = !eyeCareFilter },
                                floatingBallOn = floatingBallOn,
                                onToggleFloatingBall = { floatingBallOn = onToggleFloatingBall(!floatingBallOn) },
                                autoWakeEnabled = autoWakeEnabled,
                                onToggleAutoWake = {
                                    autoWakeEnabled = !autoWakeEnabled
                                    prefs.edit().putBoolean("auto_wake_enabled", autoWakeEnabled).apply()
                                    if (autoWakeEnabled) AutoWakeService.start(context) else AutoWakeService.stop(context)
                                },
                                autoStart = autoStart,
                                onToggleAutoStart = {
                                    autoStart = !autoStart
                                    prefs.edit().putBoolean("auto_start", autoStart).apply()
                                },
                                skipIfRunning = skipIfRunning,
                                onToggleSkipRunning = {
                                    skipIfRunning = !skipIfRunning
                                    prefs.edit().putBoolean("auto_start_skip_running", skipIfRunning).apply()
                                },
                                autoStartPkgs = autoStartPkgs,
                                onToggleAutoStartPkg = { pkg ->
                                    val next = if (pkg in autoStartPkgs) autoStartPkgs - pkg else autoStartPkgs + pkg
                                    autoStartPkgs = next
                                    prefs.edit().putStringSet("auto_start_pkgs", next).apply()
                                },
                                onTestAutoStart = { runAutoStartQueue() },
                                onOpenAutoStartOverlay = { showAutoStartOverlay = true },
                                onRecoverCluster = {
                                    val ok = onStartCast(selectedDisplayId, activeSkin, snapshot)
                                    if (ok) casting = true
                                    onToast(if (ok) "已手动恢复仪表投射" else "仪表投射恢复失败")
                                },
                                autoWifiOn = autoWifiOn,
                                onToggleAutoWifi = {
                                    autoWifiOn = !autoWifiOn
                                    prefs.edit().putBoolean("auto_wifi_on", autoWifiOn).apply()
                                    if (adbConnected) {
                                        scope.launch {
                                            val ok = adbClient.setWifiEnabled(autoWifiOn)
                                            onToast(if (ok) (if (autoWifiOn) "已开启 WiFi，后续点火将自动开启" else "已关闭自动开启 WiFi") else "WiFi 控制执行失败")
                                        }
                                    } else {
                                        onToast(if (autoWifiOn) "已启用：连上 ADB 后点火自动开启 WiFi" else "已关闭自动开启 WiFi")
                                    }
                                },
                                amapAutoDayNight = amapAutoDayNight,
                                onToggleAmapAutoDayNight = {
                                    amapAutoDayNight = !amapAutoDayNight
                                    prefs.edit().putBoolean("amap_auto_day_night", amapAutoDayNight).apply()
                                    if (amapAutoDayNight) {
                                        autoNaviBridge.sendDayNightMode(darkMode)
                                        onToast("已启用高德日夜同步，并已下发当前主题模式")
                                    } else {
                                        onToast("已关闭高德自动日夜同步")
                                    }
                                },
                                sysDarkModeKeep = sysDarkModeKeep,
                                onToggleSysDarkModeKeep = {
                                    sysDarkModeKeep = !sysDarkModeKeep
                                    prefs.edit().putBoolean("sys_dark_mode_keep", sysDarkModeKeep).apply()
                                    if (adbConnected) {
                                        scope.launch {
                                            val ok = adbClient.setSystemNightMode(if (sysDarkModeKeep) "yes" else "auto")
                                            onToast(if (ok) (if (sysDarkModeKeep) "已切换车机为深色主题" else "已恢复车机自动主题") else "主题切换失败")
                                        }
                                    } else {
                                        onToast(if (sysDarkModeKeep) "已启用：连上 ADB 后保持系统深色" else "已恢复自动主题偏好")
                                    }
                                },
                                floatingTrafficLight = floatingTrafficLight,
                                onToggleFloatingTrafficLight = {
                                    floatingTrafficLight = !floatingTrafficLight
                                    prefs.edit().putBoolean("floating_traffic_light", floatingTrafficLight).apply()
                                    onToast(if (floatingTrafficLight) "已开启悬浮红绿灯读秒（高德导航生效）" else "已关闭悬浮红绿灯读秒")
                                },
                                autoEcoOn = autoEcoOn,
                                onToggleAutoEco = {
                                    autoEcoOn = !autoEcoOn
                                    prefs.edit().putBoolean("auto_eco_on", autoEcoOn).apply()
                                    val (_, msg) = onBridge.setEcoDriveMode(autoEcoOn)
                                    onToast(msg)
                                },
                                autoSunshadeOn = autoSunshadeOn,
                                onToggleAutoSunshade = {
                                    autoSunshadeOn = !autoSunshadeOn
                                    prefs.edit().putBoolean("auto_sunshade_on", autoSunshadeOn).apply()
                                    val (_, msg) = onBridge.setSunshadeClose(!autoSunshadeOn)
                                    onToast(msg)
                                },
                                passSeatWelcome = passSeatWelcome,
                                onTogglePassSeatWelcome = {
                                    passSeatWelcome = !passSeatWelcome
                                    prefs.edit().putBoolean("pass_seat_welcome", passSeatWelcome).apply()
                                    onToast(if (passSeatWelcome) "实验性开关已开：副驾无位置传感器，请留意行程" else "已关闭副驾座椅迎宾")
                                },
                                hideClusterMediaNav = hideClusterMediaNav,
                                onToggleHideClusterMediaNav = {
                                    hideClusterMediaNav = !hideClusterMediaNav
                                    prefs.edit().putBoolean("hide_cluster_media_nav", hideClusterMediaNav).apply()
                                    onToast(if (hideClusterMediaNav) "已开启（待实车仪表遮罩信号探测适配）" else "已关闭隐藏原厂仪表媒体及导航")
                                },
                                onClearMaintReminder = {
                                    val (_, msg) = onBridge.resetMaintenance()
                                    onToast(msg)
                                },
                                onOpenSystemIntent = onOpenSystemIntent,
                                onAdbWhitelist = {
                                    if (!adbConnected) {
                                        onToast("请先连上本机 ADB 再加防杀白名单")
                                    } else {
                                        scope.launch {
                                            val pkg = context.packageName
                                            val r1 = adbClient.execShell("dumpsys deviceidle whitelist +$pkg")
                                            adbClient.execShell("appops set $pkg RUN_IN_BACKGROUND allow")
                                            onToast(if (r1.ok) "已将 Binz小助手 加入防杀白名单" else "白名单指令执行失败")
                                        }
                                    }
                                },
                                onResetHomeLayout = {
                                    homeCardOrder = defaultHomeOrder
                                    navTabOrder = defaultNavOrder
                                    controlCardOrder = defaultControlOrder
                                    prefs.edit().remove("home_card_order").remove("nav_tab_order").remove("control_card_order").apply()
                                    onToast("已恢复菜单、首页与车控卡片默认顺序")
                                },
                                wheelVersion = wheelVersion,
                                a11yEnabled = accessGranted,
                                onToggleThirdPartyMedia = { enabled ->
                                    SteeringWheelKeyBridge.setThirdPartyMediaEnabled(context, enabled)
                                    wheelVersion = SteeringWheelKeyBridge.versionCounter
                                },
                                onStartWheelLearning = {
                                    if (!accessGranted) {
                                        onToast("请先点击右侧「去开无障碍」并开启 Binz小助手")
                                    } else {
                                        SteeringWheelKeyBridge.startLearning()
                                        wheelVersion = SteeringWheelKeyBridge.versionCounter
                                    }
                                },
                                onStopWheelLearning = {
                                    SteeringWheelKeyBridge.stopLearning()
                                    wheelVersion = SteeringWheelKeyBridge.versionCounter
                                },
                                onBindWheelCode = { slotId, code ->
                                    SteeringWheelKeyBridge.bindCapturedCodeToSlot(context, slotId, code)
                                    wheelVersion = SteeringWheelKeyBridge.versionCounter
                                },
                                onClearWheelCode = { slotId ->
                                    SteeringWheelKeyBridge.clearSlotCode(context, slotId)
                                    wheelVersion = SteeringWheelKeyBridge.versionCounter
                                },
                                onSelectWheelAction = { slotId, pressType, action ->
                                    SteeringWheelKeyBridge.updateSlotAction(context, slotId, pressType, action)
                                    wheelVersion = SteeringWheelKeyBridge.versionCounter
                                },
                                obdStatus = obdStatus,
                                obdConnected = obdJob?.isActive == true,
                                btDevices = btDevices,
                                onScanBt = {
                                    btDevices = obd2.listPairedDevices()
                                    if (btDevices.isEmpty()) onToast("未找到已配对蓝牙设备，请先在系统蓝牙配对 ELM327")
                                },
                                onConnectObd = { mac, name ->
                                    obdJob?.cancel()
                                    simDriving = false
                                    obdStatus = "正在连接 $name..."
                                    obdJob = scope.launch {
                                        obd2.connectAndPoll(
                                            address = mac,
                                            onStatus = { st -> obdStatus = st },
                                            onData = { data ->
                                                snapshot = snapshot.copy(
                                                    speedKmh = data.speedKmh ?: snapshot.speedKmh,
                                                    rpm = data.rpm ?: snapshot.rpm,
                                                    coolantC = data.coolantC ?: snapshot.coolantC,
                                                    voltage = data.voltage ?: snapshot.voltage
                                                )
                                                onUpdateCast(snapshot, activeSkin)
                                            }
                                        )
                                    }
                                },
                                onOpenPermissionCenter = { showPermissionCenter = true },
                                simDriving = simDriving,
                                onToggleSimDriving = {
                                    val wasSim = simDriving
                                    simDriving = !simDriving
                                    if (wasSim) {
                                        engineRunning = false
                                        if (roundSamples.size >= 3) {
                                            activeTripReport = buildTripRoundReport(
                                                startMs = roundStartMs,
                                                endMs = System.currentTimeMillis(),
                                                startOdoKm = roundStartOdo,
                                                endOdoKm = snapshot.odoKm,
                                                samples = roundSamples.toList(),
                                                avgFuelL100 = snapshot.avgFuelL100,
                                                hardAccelCount = roundHardAccel,
                                                hardBrakeCount = roundHardBrake,
                                                triggerLabel = "模拟试驾结束 · 本回合行程报告"
                                            )
                                            soundManager.play(SoundEvent.GEAR_P)
                                        }
                                        if (onBridge.isConnected) {
                                            snapshot = onBridge.readLiveTelemetry(snapshot.copy(speedKmh = null, rpm = null, voltage = null, coolantC = null))
                                        } else {
                                            snapshot = snapshot.copy(speedKmh = null, rpm = null, accelPercent = null, brakePercent = null)
                                        }
                                    }
                                    onToast(if (simDriving) "已开启试驾模拟" else "已关闭试驾模拟")
                                },
                                onCheckUpdate = { triggerCheckUpdate() },
                                onOpenUnifiedProbe = { launchUnifiedProbe(4) },
                                interfaceCenterContent = {
                                    val embedActive = mapOf(
                                        "ecarx" to snapshot.ecarxAvailable,
                                        "fuel_maint" to snapshot.ecarxAvailable,
                                        "hvac_ctrl" to snapshot.ecarxAvailable,
                                        "adb" to adbConnected,
                                        "amap" to autoNaviSnap.active,
                                        "notify" to mediaGranted,
                                        "a11y" to accessGranted,
                                        "dim" to projectionAvailable,
                                        "lan" to lanRunning,
                                        "obd2" to (obdJob?.isActive == true)
                                    )
                                    val embedStatus = mapOf(
                                        "ecarx" to if (snapshot.ecarxAvailable) "ECARX 实车已连" else "未检测到原厂服务",
                                        "fuel_maint" to if (snapshot.ecarxAvailable) "实时油量/里程/保养同步中" else "待连实车",
                                        "hvac_ctrl" to if (snapshot.ecarxAvailable) "已接通内外循环/除霜/座椅" else "待连实车",
                                        "adb" to adbStatusText,
                                        "amap" to if (autoNaviSnap.active) "正在同步导航广播" else "监听待命中",
                                        "notify" to if (embedActive["notify"] == true) "已授权 · 实时同步歌词" else "未授权（点右侧开启）",
                                        "a11y" to if (embedActive["a11y"] == true) "无障碍已开启" else "未开启（方向盘按键需开启）",
                                        "dim" to if (embedActive["dim"] == true) "已发现吉利飞屏接口" else "待实车检测",
                                        "lan" to if (lanRunning) lanServer.serverUrl() else "未启动（点右侧开启）",
                                        "obd2" to obdStatus
                                    )
                                    InterfaceStatusCenterDialog(
                                        palette = v8Palette,
                                        channelActiveMap = embedActive,
                                        channelStatusTextMap = embedStatus,
                                        embedded = true,
                                        onLaunchUnifiedProbe = { launchUnifiedProbe(0) },
                                        onProbeSensors = {
                                            sensorProbeText = cachedSensorScan.ifBlank { "正在扫描实车传感器 ID..." }
                                            scope.launch {
                                                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    onBridge.scanRealCarSensorIds()
                                                }
                                                cachedSensorScan = res
                                                if (sensorProbeText != null) sensorProbeText = res
                                            }
                                        },
                                        onChannelAction = { chId ->
                                            when (chId) {
                                                "fuel_maint", "ecarx" -> {
                                                    val ok = onBridge.tryConnect()
                                                    if (ok) snapshot = onBridge.readLiveTelemetry(snapshot)
                                                    onToast(if (ok) "已刷新实车状态" else "未检测到 ECARX 原厂服务")
                                                }
                                                "hvac_ctrl" -> {
                                                    sensorProbeText = CarApiProbe.probeHvacSection(context)
                                                }
                                                "adb" -> {
                                                    onToast(if (adbConnected) "ADB 已连接" else "请在上方一键连 ADB")
                                                }
                                                "dim" -> { activeTab = CockpitTab.CLUSTER }
                                                "obd2" -> { onToast("可在 ① 上车必设 中扫描连接 OBD2") }
                                                else -> onToast("可在对应设置项查看或授权")
                                            }
                                        }
                                    )
                                },
                                onProbeSensors = {
                                    sensorProbeText = cachedSensorScan.ifBlank { "正在扫描实车传感器 ID..." }
                                    scope.launch {
                                        val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            onBridge.scanRealCarSensorIds()
                                        }
                                        cachedSensorScan = res
                                        if (sensorProbeText != null) sensorProbeText = res
                                    }
                                },
                                onDisconnectObd = {
                                    obdJob?.cancel()
                                    obdJob = null
                                    obd2.disconnect()
                                    obdStatus = "已断开蓝牙 OBD2"
                                },
                                installedApps = installedApps,
                                onLaunchApp = onLaunchApp,
                                ui = ui
                            )
                        }
                    }
                }
            }

            if (isCompactLayout) {
                BottomCompactNavBar(
                    tabs = navTabOrder,
                    activeTab = activeTab,
                    onSelectTab = { activeTab = it },
                    onCheckUpdate = { triggerCheckUpdate() },
                    bgPanel = ui.bgPanel,
                    border = ui.border,
                    textPrimary = ui.textPrimary,
                    navActiveBg = v8Palette.navActiveBg,
                    navActiveText = v8Palette.navActiveText,
                    accent = v8Palette.accent
                )
            }
        }

        // 软件亮度压暗层（无论 ADB 是否连接都即时叠加，确保星越L三屏背光不响应时也能明显调暗！）
        val dimAlpha = ((1f - brightness) * 0.72f).coerceIn(0f, 0.72f)
        if (dimAlpha > 0.03f) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))
        }

        // 夜间护眼暖光滤镜
        if (eyeCareFilter) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x36FF9500)))
        }

        // V15.39.0 全屏自定义屏保覆盖层（支持图片 / 循环静音 MP4 视频 / 默认大字时钟，轻点退出）
        val saverPath = activeScreensaverPath
        if (saverPath != null) {
            com.xingyuel.cockpit.ui.CustomScreensaverOverlay(
                mediaPath = saverPath,
                onDismiss = { activeScreensaverPath = null }
            )
        }

        // 首次启动系统自检浮层（已抽离独立组件避免 CockpitApp 字节码超限）
        if (showStartupCheck) {
            StartupSelfCheckOverlay(
                checkEcarx = onBridge.isConnected,
                checkAdb = adbConnected,
                checkOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || overlayGranted,
                checkAccessibility = accessGranted,
                checkMedia = mediaGranted,
                checkMic = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                startupCheckStep = startupCheckStep,
                startupAutoCloseSec = startupAutoCloseSec,
                onUpdateAutoCloseSec = { startupAutoCloseSec = it },
                palette = v8Palette,
                onDismiss = { showStartupCheck = false }
            )
        }

        if (showCompactTopMenu) {
            CompactTopMenuOverlay(
                simDriving = simDriving,
                darkMode = darkMode,
                orientLabel = when (layoutOrientMode) {
                    "port" -> "竖屏"
                    "land" -> "横屏"
                    else -> "自动"
                },
                styleName = uiStyle.label,
                adbConnected = adbConnected,
                apiCountText = "已激活 $activeChannelsCount/${ApiCallTracker.channels.size}",
                linkStatusText = when {
                    linkState.wifiConnected && linkState.btConnected -> "已连 Wi-Fi + 蓝牙"
                    linkState.wifiConnected -> "已连 Wi-Fi (${linkState.targetIp})"
                    linkState.btConnected -> "已连蓝牙 (${linkState.btSelectedName.ifBlank { "对端" }})"
                    linkState.enabled -> "通道已开启 · 等待连接"
                    else -> "未开启 · 点击连接 Wi-Fi/蓝牙"
                },
                linkConnected = linkState.isAnyConnected,
                updateVersionLabel = availableUpdate?.let { "V${it.versionName}" },
                updateReady = availableUpdate?.let { !updateBusy && (updateProgress >= 100 || AutoUpdater.findCachedApk(context, it.versionCode) != null) } ?: false,
                onOpenUpdateDialog = { updateDialogVisible = true },
                modalBg = v8Palette.modalBg,
                bgCard = v8Palette.bgCard,
                border = v8Palette.border,
                textPrimary = v8Palette.modalTextPrimary,
                textSecondary = v8Palette.modalTextSecondary,
                accent = v8Palette.accent,
                onOpenLinkOverlay = { showLinkOverlay = true },
                onOpenApiCenter = { showApiCenter = true },
                onOpenServiceStatus = { showServiceStatusDialog = true },
                onConnectAdb = { connectLocalAdb(silent = false) },
                onOpenStylePicker = { showUiStylePicker = true },
                onCycleOrient = {
                    val next = when (layoutOrientMode) {
                        "auto" -> "port"
                        "port" -> "land"
                        else -> "auto"
                    }
                    layoutOrientMode = next
                    prefs.edit().putString("layout_orient_mode", next).apply()
                },
                onToggleDarkMode = {
                    darkMode = !darkMode
                    prefs.edit().putBoolean("dark_mode", darkMode).apply()
                },
                onToggleSimDriving = {
                    simDriving = !simDriving
                    onToast(if (simDriving) "已开启试驾模拟" else "已关闭试驾模拟")
                },
                onDismiss = { showCompactTopMenu = false }
            )
        }

        editingClusterSkin?.let { targetSkin ->
            ClusterEditorOverlay(
                context = context,
                skin = targetSkin,
                snapshot = snapshot,
                clockText = clock,
                modalBg = v8Palette.modalBg,
                bgCard = v8Palette.bgCard,
                border = v8Palette.border,
                textPrimary = v8Palette.modalTextPrimary,
                textSecondary = v8Palette.modalTextSecondary,
                accent = v8Palette.accent,
                onSaved = { msg ->
                    clusterLayoutTick++
                    ClusterOverlayConfig.refreshActive()
                    CockpitBannerBus.show(msg)
                },
                onDismiss = { editingClusterSkin = null }
            )
        }

        if (showAutoStartOverlay) {
            androidx.activity.compose.BackHandler { showAutoStartOverlay = false }
            val appChoices = remember(installedApps) {
                installedApps.map { SettingsAppChoice(label = it.label, packageName = it.packageName, icon = it.icon) }
            }
            AutoStartAppsOverlay(
                apps = appChoices,
                selectedPkgs = autoStartPkgs,
                skipIfRunning = skipIfRunning,
                onTogglePkg = { pkg ->
                    val next = if (pkg in autoStartPkgs) autoStartPkgs - pkg else autoStartPkgs + pkg
                    autoStartPkgs = next
                    prefs.edit().putStringSet("auto_start_pkgs", next).apply()
                },
                onToggleSkipRunning = {
                    skipIfRunning = !skipIfRunning
                    prefs.edit().putBoolean("auto_start_skip_running", skipIfRunning).apply()
                },
                onTestRun = { runAutoStartQueue() },
                modalBg = v8Palette.modalBg,
                bgCard = v8Palette.bgCard,
                border = v8Palette.border,
                textPrimary = v8Palette.modalTextPrimary,
                textSecondary = v8Palette.modalTextSecondary,
                accent = v8Palette.accent,
                onDismiss = { showAutoStartOverlay = false }
            )
        }

        androidx.activity.compose.BackHandler(activeMonitorDetail != null) { activeMonitorDetail = null }
        activeMonitorDetail?.let { detailKind ->
            MonitorDetailOverlay(
                kind = detailKind,
                snapshot = snapshot,
                samples = if (roundSamples.size >= 2) roundSamples.toList() else chartSamples,
                simDriving = simDriving,
                uiStyle = uiStyle,
                palette = v8Palette,
                onDismiss = { activeMonitorDetail = null }
            )
        }

        val inlineExternalApps = remember(installedApps) {
            val known = setOf(
                "com.netease.cloudmusic", "com.netease.cloudmusic.iot",
                "com.tencent.qqmusic", "com.tencent.qqmusiccar", "com.flyme.auto.music",
                "com.kugou.android", "com.kugou.android.auto", "cn.kuwo.player", "cn.kuwo.kwmusiccar",
                "com.luna.music", "com.ximalaya.ting.android", "com.ximalaya.ting.android.car",
                "com.ecarx.multimedia", "com.ecarx.radio", "com.spotify.music",
                "com.apple.android.music", "com.qingting.qtradio"
            )
            val found = installedApps.filter { app ->
                val p = app.packageName.lowercase(Locale.ROOT)
                val l = app.label.lowercase(Locale.ROOT)
                p in known || p.contains("music") || p.contains("audio") || p.contains("kugou") ||
                    p.contains("kuwo") || p.contains("ximalaya") || p.contains("luna") ||
                    l.contains("音乐") || l.contains("网易云") || l.contains("汽水") || l.contains("酷狗") || l.contains("酷我")
            }.map { com.xingyuel.cockpit.music.ExternalMusicAppInfo(it.label, it.packageName) }
            val fb = com.xingyuel.cockpit.music.ExternalMusicAppInfo("原车蓝牙音乐", "")
            if (found.any { it.label == fb.label }) found else found + fb
        }
        LaunchedEffect(inlineExternalApps, selectedMusicSource) {
            val pkg = inlineExternalApps.firstOrNull { it.label == selectedMusicSource }?.packageName.orEmpty()
            com.xingyuel.cockpit.music.UnifiedMusicController.setExternalApps(
                apps = inlineExternalApps,
                selectedLabel = selectedMusicSource,
                selectedPkg = pkg
            )
        }

        val selectedPackage = inlineExternalApps.firstOrNull { it.label == selectedMusicSource }?.packageName.orEmpty()
        val externalTrack = nowPlaying.takeIf {
            it.packageName != context.packageName && (selectedPackage.isBlank() || it.packageName == selectedPackage)
        }
        fun controlExternal(keyCode: Int) {
            if (selectedPackage.isBlank()) {
                sendMediaKeySmart(keyCode)
                return
            }
            scope.launch {
                val sent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    MediaNotificationStore.controlMediaSessionForPackage(context, selectedPackage, keyCode)
                }
                if (!sent) onToast("请先打开所选播放器并允许通知访问")
            }
        }

        com.xingyuel.cockpit.ui.UnifiedMusicOverlay(
            palette = v8Palette,
            externalNowPlayingTitle = externalTrack?.title.orEmpty(),
            externalNowPlayingArtist = externalTrack?.artist.orEmpty(),
            externalNowPlayingLyric = externalTrack?.lyricCurrent.orEmpty(),
            externalIsPlaying = externalTrack != null && isMusicPlaying,
            externalPositionMs = externalTrack?.positionMs ?: 0L,
            externalDurationMs = externalTrack?.durationMs ?: 0L,
            onSelectExternalApp = { name, pkg ->
                selectedMusicSource = name
                MediaNotificationStore.preferredPackage = pkg
                prefs.edit().putString("music_src", name).putString("music_pkg", pkg).apply()
                if (pkg.isNotBlank()) {
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val wokenViaSession = runCatching {
                            MediaNotificationStore.controlMediaSessionForPackage(context, pkg, KeyEvent.KEYCODE_MEDIA_PLAY)
                        }.getOrDefault(false)
                        if (wokenViaSession) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                isMusicPlaying = true
                                onToast("已直接切换到 $name 播放")
                            }
                            return@launch
                        }
                        if (adbConnected) {
                            val ok = kotlinx.coroutines.withTimeoutOrNull(3500L) {
                                adbClient.launchAppInBackground(pkg, context.packageName)
                            } ?: false
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                onToast(
                                    if (ok) "已在后台唤醒 $name"
                                    else "唤醒 $name 超时，请手动打开并点播一首"
                                )
                            }
                        } else {
                            onToast("已切换外部音源为 $name")
                        }
                    }
                } else {
                    onToast("已切换外部音源为 $name")
                }
            },
            onExternalPrev = { controlExternal(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
            onExternalPlayPause = { controlExternal(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
            onExternalNext = { controlExternal(KeyEvent.KEYCODE_MEDIA_NEXT) },
            onExternalSeekTo = { posMs ->
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    MediaNotificationStore.seekActiveMediaSession(context, posMs, selectedPackage)
                }
            }
        )

        if (showUiStylePicker) {
            androidx.activity.compose.BackHandler { showUiStylePicker = false }
            UiStylePickerOverlay(
                currentStyle = uiStyle,
                palette = v8Palette,
                onSelectStyle = { next ->
                    uiStyle = next
                    prefs.edit().putString("ui_style", next.id).apply()
                },
                onDismiss = { showUiStylePicker = false }
            )
        }

        profileDatePickerMode?.let { mode ->
            val isIns = mode == "insurance"
            ProfileDatePickerOverlay(
                title = if (isIns) "设置车辆投保日期" else "设置上次年检 / 上牌日期",
                subtitle = if (isIns) "选好投保年月日后，系统自动按 +1 年每天倒计时提醒" else "选好年月日后，2021款自动按两年一检计算倒计时",
                initialDate = if (isIns) carProfile.insuranceDate else carProfile.inspectionDate,
                palette = v8Palette,
                onConfirm = { y, m, d ->
                    if (isIns) profileStore.saveInsuranceDate(y, m, d) else profileStore.saveInspectionDate(y, m, d)
                    carProfile = profileStore.loadProfile()
                    profileDatePickerMode = null
                    onToast(if (isIns) "已保存投保日期，开始自动倒计时" else "已保存年检日期，开始自动倒计时")
                },
                onDismiss = { profileDatePickerMode = null }
            )
        }

        if (showVinEditor) {
            VinEditorOverlay(
                vinInputText = vinInputText,
                onVinChange = { vinInputText = it.uppercase().take(17) },
                palette = v8Palette,
                accent = ui.accent,
                onSave = {
                    profileStore.saveVin(vinInputText)
                    carProfile = profileStore.loadProfile()
                    showVinEditor = false
                    onToast("车架号已永久保存")
                },
                onDismiss = { showVinEditor = false }
            )
        }

        activeTripReport?.let { rep ->
            TripRoundReportOverlay(
                report = rep,
                modalBg = if (darkMode) Color(0xF5141C2B) else Color(0xF8FFFFFF),
                bgCard = ui.bgCard,
                border = ui.border,
                textPrimary = ui.textPrimary,
                textSecondary = ui.textSecondary,
                accent = ui.accent,
                onDismiss = { activeTripReport = null }
            )
        }

        if (showServiceStatusDialog) {
            androidx.activity.compose.BackHandler { showServiceStatusDialog = false }
            ServiceStatusCenterOverlay(
                context = context,
                permTick = permTick,
                onBumpPermTick = { permTick++ },
                onBridge = onBridge,
                snapshot = snapshot,
                onUpdateSnapshot = { snapshot = it },
                adbConnected = adbConnected,
                adbClient = adbClient,
                onConnectLocalAdb = { connectLocalAdb(silent = false) },
                autoNaviActive = autoNaviSnap.active,
                onLaunchApp = onLaunchApp,
                onOpenSystemIntent = onOpenSystemIntent,
                onLaunchUnifiedProbe = {
                    showServiceStatusDialog = false
                    launchUnifiedProbe(0)
                },
                obdStatus = obdStatus,
                obdJobActive = obdJob?.isActive == true,
                onDisconnectObd = {
                    obdJob?.cancel()
                    obdJob = null
                    obd2.disconnect()
                    obdStatus = "已断开蓝牙 OBD2"
                },
                btDevices = btDevices,
                onScanBtDevices = {
                    btDevices = obd2.listPairedDevices()
                    if (btDevices.isEmpty()) onToast("未找到已配对蓝牙设备，请先在系统蓝牙配对 ELM327")
                },
                onConnectBtDevice = { dev ->
                    obdJob?.cancel()
                    simDriving = false
                    obdStatus = "正在连接 ${dev.name}..."
                    obdJob = scope.launch {
                        obd2.connectAndPoll(
                            address = dev.address,
                            onStatus = { st -> obdStatus = st },
                            onData = { data ->
                                snapshot = snapshot.copy(
                                    speedKmh = data.speedKmh ?: snapshot.speedKmh,
                                    rpm = data.rpm ?: snapshot.rpm,
                                    coolantC = data.coolantC ?: snapshot.coolantC,
                                    voltage = data.voltage ?: snapshot.voltage
                                )
                                onUpdateCast(snapshot, activeSkin)
                            }
                        )
                    }
                },
                palette = v8Palette,
                onToast = onToast,
                onDismiss = { showServiceStatusDialog = false }
            )
        }

        availableUpdate?.let { upd ->
            var cachedApkTick by remember(upd.versionCode) { mutableIntStateOf(0) }
            val cachedApkFile = remember(upd.versionCode, updateProgress, updateBusy, cachedApkTick) {
                AutoUpdater.findCachedApk(context, upd.versionCode)
            }

            fun launchInstallOrDownload(forceRedownload: Boolean) {
                if (updateBusy) return
                val existingApk = if (forceRedownload) null else AutoUpdater.findCachedApk(context, upd.versionCode)
                updateBusy = true
                updateJob?.cancel()
                updateJob = scope.launch {
                    try {
                        val apkRes: Result<java.io.File> = if (existingApk != null) {
                            val sz = existingApk.length()
                            updateProgress = 100
                            updateDownloadedBytes = sz
                            updateTotalBytes = sz
                            updateStatusText = "检测到本地已下载的安装包，正在直接拉起安装..."
                            Result.success(existingApk)
                        } else {
                            updateProgress = 0
                            updateDownloadedBytes = 0L
                            updateTotalBytes = 0L
                            updateStatusText = "正在连接国内高速通道下载安装包..."
                            AutoUpdater.downloadApk(
                                context = context,
                                versionCode = upd.versionCode,
                                apkUrl = upd.apkUrl,
                                fallbackApkUrl = upd.fallbackApkUrl,
                                forceRedownload = forceRedownload
                            ) { pct, dlBytes, totBytes ->
                                updateProgress = pct
                                updateDownloadedBytes = dlBytes
                                updateTotalBytes = totBytes
                                val dlMb = String.format(Locale.US, "%.1f", dlBytes / (1024.0 * 1024.0))
                                updateStatusText = if (totBytes > 0L) {
                                    val totMb = String.format(Locale.US, "%.1f", totBytes / (1024.0 * 1024.0))
                                    "正在下载：$pct%  ($dlMb MB / $totMb MB)"
                                } else {
                                    "正在下载：已下载 $dlMb MB"
                                }
                            }
                        }
                        apkRes.onSuccess { _ ->
                            cachedApkTick++
                            updateBusy = false
                            updateProgress = 100
                            updateStatusText = "下载完成，点击「立即安装」开始更新"
                            CockpitBannerBus.show("V${upd.versionName} 已下载就绪，点顶部绿色胶囊确认安装")
                        }.onFailure { e ->
                            if (e !is CancellationException) {
                                updateBusy = false
                                updateStatusText = "下载失败：${e.message ?: "请检查网络"}"
                            }
                        }
                    } catch (_: CancellationException) {
                        updateBusy = false
                        updateProgress = 0
                        updateDownloadedBytes = 0L
                        updateTotalBytes = 0L
                        updateStatusText = "已取消下载"
                    } finally {
                        updateJob = null
                    }
                }
            }

            var updateAdbStage by remember(upd.versionCode) { mutableStateOf("") } // "", "installing", "installed"
            var adbInstalling by remember(upd.versionCode) { mutableStateOf(false) }

            fun launchInstallNow() {
                if (updateBusy || adbInstalling) return
                val apkFile = AutoUpdater.findCachedApk(context, upd.versionCode)
                if (apkFile == null) {
                    launchInstallOrDownload(forceRedownload = false)
                    updateDialogVisible = false
                    return
                }
                updateBusy = true
                updateJob = scope.launch {
                    try {
                        val wasCasting = ClusterOverlayConfig.activePresentation?.get() != null || MainActivity.isDimActiveForCrash
                        if (wasCasting) {
                            updateStatusText = "正在安全恢复原厂仪表并准备安装..."
                            runCatching { onStopCast() }
                            delay(500L)
                        }
                        if (adbConnected) {
                            adbInstalling = true
                            updateAdbStage = "installing"
                            updateStatusText = "正在准备 ADB 静默安装（请勿重复点击）…"
                            val (ok, out) = AutoUpdater.installViaAdb(adbClient, apkFile) { msg ->
                                updateStatusText = msg
                            }
                            if (ok) {
                                updateAdbStage = "installed"
                                updateStatusText = "安装成功，即将自动重启…（若未自动拉起请点「立即重启打开」）"
                                onToast("安装成功，即将自动重启…")
                                delay(4500L)
                                adbInstalling = false
                                updateBusy = false
                            } else {
                                updateAdbStage = ""
                                adbInstalling = false
                                updateBusy = false
                                updateStatusText = "ADB 安装失败：$out"
                                onToast("ADB 安装未成功，请改用系统安装或重试")
                            }
                        } else {
                            val (_, msg) = AutoUpdater.installViaSystemUi(context, apkFile)
                            updateBusy = false
                            updateStatusText = msg
                            onToast(msg)
                        }
                    } finally {
                        adbInstalling = false
                        updateJob = null
                    }
                }
            }

            AnimatedVisibility(
                visible = updateDialogVisible,
                enter = CockpitMotion.popoverEnter(TransformOrigin(0.5f, 0f)),
                exit = CockpitMotion.popoverExit(TransformOrigin(0.5f, 0f))
            ) {
                AutoUpdateOverlay(
                    upd = upd,
                    localVer = AutoUpdater.localVersionName(context),
                    updateStatusText = updateStatusText,
                    updateBusy = updateBusy || adbInstalling,
                    updateProgress = updateProgress,
                    downloadedBytes = updateDownloadedBytes,
                    totalBytes = updateTotalBytes,
                    adbConnected = adbConnected,
                    hasCachedApk = cachedApkFile != null,
                    adbInstallStage = updateAdbStage,
                    adbInstalling = adbInstalling,
                    palette = v8Palette,
                    onRelaunchNow = {
                        scope.launch {
                            AutoUpdater.relaunchAppNow(context, adbClient, adbConnected)
                        }
                    },
                    onCollapse = { updateDialogVisible = false },
                    onDismiss = {
                        if (adbInstalling) {
                            updateDialogVisible = false
                            onToast("正在静默安装中，请稍候自动重启")
                        } else if (updateBusy) {
                            updateJob?.cancel()
                            updateJob = null
                            AutoUpdater.abortActiveDownload(context)
                            updateBusy = false
                            updateProgress = 0
                            updateDownloadedBytes = 0L
                            updateTotalBytes = 0L
                            updateStatusText = "已取消下载"
                            updateDialogVisible = false
                            onToast("已取消更新下载")
                        } else {
                            updateDialogVisible = false
                        }
                    },
                    onStartUpdate = {
                        if (adbInstalling || updateBusy) return@AutoUpdateOverlay
                        if (cachedApkFile != null) {
                            launchInstallNow()
                        } else {
                            launchInstallOrDownload(forceRedownload = false)
                            updateDialogVisible = false
                        }
                    },
                    onRedownload = {
                        if (adbInstalling || updateBusy) return@AutoUpdateOverlay
                        AutoUpdater.clearCachedApk(context, upd.versionCode)
                        cachedApkTick++
                        launchInstallOrDownload(forceRedownload = true)
                        updateDialogVisible = false
                    }
                )
            }
        }

        }
        }
    }

    SafetyConfirmBus.pending?.let { req -> SafetyConfirmOverlay(req, ui) { SafetyConfirmBus.pending = null } }
    KnobModeFloatingOverlay(
        state = knobOverlayState,
        accent = ui.accent,
        onDismiss = { KnobModeController.hideNow() }
    )
    GlobalFloatingCapsuleOverlay(accent = ui.accent, isDark = v8Palette.isDark)

    // V17.24 昼夜主题色块羽化扫描过渡层（2.4s，取当前主题深浅色与强调色平滑扫过，零拦截点击、单层 Canvas 不卡老车机）
    val wipeFrac = themeWipeProgress.value
    if (wipeFrac < 0.999f) {
        val fromCol = prevV8Palette.bgMain
        val toCol = v8Palette.bgMain
        val accentBand = v8Palette.accent
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(90f)
        ) {
            val w = size.width
            val h = size.height
            val bandW = w * 0.48f
            val center = -bandW * 0.5f + (w + bandW) * wipeFrac
            val fadeAlpha = (1f - kotlin.math.abs(wipeFrac - 0.5f) * 2f).coerceIn(0f, 1f)
            val edgeAlpha = (0.58f * fadeAlpha).coerceIn(0f, 0.58f)
            val midAlpha = (0.34f * fadeAlpha).coerceIn(0f, 0.34f)
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.28f to fromCol.copy(alpha = edgeAlpha * 0.8f),
                        0.50f to accentBand.copy(alpha = midAlpha),
                        0.72f to toCol.copy(alpha = edgeAlpha),
                        1.0f to Color.Transparent
                    ),
                    start = Offset(center - bandW * 0.65f, 0f),
                    end = Offset(center + bandW * 0.65f, h * 0.38f)
                )
            )
        }
    }

    if (showSkinPickerOverlay) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .noRippleClickable { showSkinPickerOverlay = false },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .fillMaxHeight(0.90f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ui.bgMain)
                    .border(1.2.dp, ui.border, RoundedCornerShape(22.dp))
                    .noRippleClickable {}
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(ui.accent))
                        Text(
                            "选择仪表表盘",
                            color = ui.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            "当前：${activeSkin.title}",
                            color = ui.textSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ui.accentSoft)
                                .border(1.dp, ui.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    dualTransferModalCategory = com.xingyuel.cockpit.link.LinkTransferCategory.CLUSTER
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("双机传表盘", color = ui.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ui.bgCard)
                                .border(1.dp, ui.border, RoundedCornerShape(999.dp))
                                .bubbleClickable { showSkinPickerOverlay = false }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("关闭", color = ui.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    ThemeGalleryScreen(
                        skins = skins,
                        activeSkin = activeSkin,
                        snapshot = snapshot,
                        clockText = clock,
                        ui = ui,
                        onTapCard = { previewSkin = it },
                        onImportClick = { showThemeImagePickerOverlay = true },
                        onOpenEditor = {
                            showSkinPickerOverlay = false
                            editingClusterSkin = activeSkin
                        },
                        onDeleteSkin = { target ->
                            if (ClusterSkinCatalog.deleteImportedSkin(context, target.id)) {
                                val refreshed = ClusterSkinCatalog.loadAllSkins(context)
                                skins = refreshed
                                if (activeSkin.id == target.id) {
                                    activeSkin = refreshed.first()
                                    prefs.edit().putString("active_skin_id", activeSkin.id).apply()
                                }
                                if (previewSkin?.id == target.id) previewSkin = null
                            }
                        }
                    )
                }
            }
        }
    }

    previewSkin?.let { skin ->
        ThemePreviewDialog(
            skin = skin,
            isCurrent = skin.id == activeSkin.id,
            snapshot = snapshot,
            clockText = clock,
            layoutTick = clusterLayoutTick,
            ui = ui,
            onDismiss = { previewSkin = null },
            onEditSkin = {
                previewSkin = null
                showSkinPickerOverlay = false
                editingClusterSkin = skin
            },
            onResetSkin = {
                com.xingyuel.cockpit.ui.CustomClusterLayoutStore.resetForSkin(context, skin)
                clusterLayoutTick++
                CockpitBannerBus.show("已恢复「${skin.title}」默认模块布局")
            },
            onApply = {
                activeSkin = skin
                prefs.edit().putString("active_skin_id", skin.id).apply()
                previewSkin = null
                showSkinPickerOverlay = false
                CockpitBannerBus.show("已应用表盘：${skin.title}")
            },
            onDelete = if (skin.isImported) {
                {
                    if (ClusterSkinCatalog.deleteImportedSkin(context, skin.id)) {
                        val refreshed = ClusterSkinCatalog.loadAllSkins(context)
                        skins = refreshed
                        if (activeSkin.id == skin.id) {
                            activeSkin = refreshed.first()
                            prefs.edit().putString("active_skin_id", activeSkin.id).apply()
                        }
                        previewSkin = null
                    }
                }
            } else null
        )
    }

    // V15.88 可自由拖动的全局悬浮状态胶囊（实时通话 与 连续对话 严格互斥，同一时间只显示一个）
    val globalRtActive = globalRtCallState == RealtimeCallState.CONNECTING || globalRtCallState == RealtimeCallState.ACTIVE
    val showFloatCapsule = (globalRtActive || globalContActive) && activeTab != CockpitTab.AI_ASSISTANT
    if (showFloatCapsule) {
        val isCallCapsule = globalRtActive
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 56.dp, end = 16.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            Row(
                modifier = Modifier
                    .offset { IntOffset(floatCapsuleX.roundToInt(), floatCapsuleY.roundToInt()) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            floatCapsuleX = (floatCapsuleX + dragAmount.x).coerceIn(-1200f, 16f)
                            floatCapsuleY = (floatCapsuleY + dragAmount.y).coerceIn(-48f, 900f)
                        }
                    }
                    .clip(RoundedCornerShape(50))
                    .background(if (isCallCapsule) Color(0xFF16A34A) else Color(0xFFD97706))
                    .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .clickable { activeTab = CockpitTab.AI_ASSISTANT }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when {
                        globalRtCallState == RealtimeCallState.CONNECTING -> "● 通话连接中"
                        globalRtCallState == RealtimeCallState.ACTIVE -> "● 实时通话中"
                        else -> "● 连续对话中"
                    },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.30f))
                        .clickable {
                            if (isCallCapsule) DoubaoRealtimeCallManager.stop()
                            else AiVoiceSessionManager.stopContinuousFromOverlay()
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (isCallCapsule) "挂断" else "关闭",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = quickHudPopover != null,
        enter = CockpitMotion.popoverEnter(TransformOrigin(0.5f, 0f)),
        exit = CockpitMotion.popoverExit(TransformOrigin(0.5f, 0f))
    ) {
        val activePopover = quickHudPopover ?: "vol"
        val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
        val autoCfgHud by AutomationPrefs.config.collectAsState()
        val density = LocalDensity.current
        val anchorCenterXPx = if (activePopover == "vol") volAnchorCenterX else brightAnchorCenterX
        var popoverWidthPx by remember { mutableFloatStateOf(0f) }

        @Composable
        fun ThickVerticalBar(
            icon: String,
            label: String,
            ratio: Float,
            barColor: Color,
            onChange: (Float) -> Unit
        ) {
            var localRatio by remember(ratio) { mutableFloatStateOf(ratio.coerceIn(0f, 1f)) }
            var barHeightPx by remember { mutableFloatStateOf(120f) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("${(localRatio * 100).toInt()}%", color = ui.textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(126.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(ui.bgCard)
                        .border(1.dp, ui.border, RoundedCornerShape(15.dp))
                        .onGloballyPositioned { barHeightPx = it.size.height.toFloat().coerceAtLeast(1f) }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val next = (1f - (offset.y / barHeightPx)).coerceIn(0f, 1f)
                                localRatio = next
                                quickHudTouchTick++
                                onChange(next)
                            }
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { change, dragAmount ->
                                change.consume()
                                val next = (localRatio - dragAmount / barHeightPx).coerceIn(0f, 1f)
                                localRatio = next
                                quickHudTouchTick++
                                onChange(next)
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(localRatio.coerceAtLeast(0.05f))
                            .background(barColor.copy(alpha = 0.88f))
                    )
                    Text(
                        text = icon,
                        fontSize = 16.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    )
                }
                Text(label, color = ui.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .noRippleClickable { quickHudPopover = null }
        ) {
            val screenWidthPx = with(density) { maxWidth.toPx() }
            val safePadPx = with(density) { 12.dp.toPx() }
            val estWidthPx = if (popoverWidthPx > 0f) popoverWidthPx else with(density) { if (activePopover == "vol") 248.dp.toPx() else 196.dp.toPx() }
            val targetXPx = if (anchorCenterXPx > 0f) {
                (anchorCenterXPx - estWidthPx / 2f).coerceIn(safePadPx, (screenWidthPx - estWidthPx - safePadPx).coerceAtLeast(safePadPx))
            } else {
                (screenWidthPx - estWidthPx - safePadPx).coerceAtLeast(safePadPx)
            }
            val targetXDp = with(density) { targetXPx.toDp() }

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 52.dp, start = targetXDp)
                    .onGloballyPositioned { popoverWidthPx = it.size.width.toFloat() }
                    .clip(RoundedCornerShape(20.dp))
                    .background(ui.bgPanel.copy(alpha = 0.97f))
                    .border(1.dp, ui.accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .noRippleClickable {}
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (activePopover == "vol") {
                    Text("多通道音量调节", color = ui.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            Triple("🎵", "媒体", AudioManager.STREAM_MUSIC to Color(0xFF0EA5E9)),
                            Triple("🧭", "导航", AudioManager.STREAM_NOTIFICATION to Color(0xFF10B981)),
                            Triple("🎙", "语音", AudioManager.STREAM_VOICE_CALL to Color(0xFFF59E0B)),
                            Triple("🔔", "提示", AudioManager.STREAM_SYSTEM to Color(0xFF64748B))
                        ).forEach { (ic, lbl, streamPair) ->
                            val (stream, col) = streamPair
                            val maxV = remember(stream) { am.getStreamMaxVolume(stream).coerceAtLeast(1) }
                            val initR = remember(stream, quickHudPopover) {
                                am.getStreamVolume(stream).toFloat() / maxV.toFloat()
                            }
                            ThickVerticalBar(ic, lbl, initR, col) { nextR ->
                                val target = (nextR * maxV).toInt().coerceIn(0, maxV)
                                runCatching { am.setStreamVolume(stream, target, 0) }
                                if (stream == AudioManager.STREAM_MUSIC) {
                                    volumePercent = (nextR * 100).toInt().coerceIn(0, 100)
                                }
                            }
                        }
                    }
                } else {
                    var passScreenOn by remember {
                        mutableStateOf(
                            autoCfgHud.passengerScreenMode !=
                                com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF
                        )
                    }
                    Text("屏幕亮度与副驾屏", color = ui.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    ThickVerticalBar("☀", "主屏亮度", brightness, Color(0xFFF59E0B)) { nextB ->
                        applyBrightness(nextB.coerceIn(0.12f, 1.0f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (passScreenOn) ui.accent else ui.bgCard)
                                .border(1.dp, if (passScreenOn) ui.accent else ui.border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    quickHudTouchTick++
                                    val nextOn = !passScreenOn
                                    passScreenOn = nextOn
                                    scope.launch(Dispatchers.IO) {
                                        val ok = com.xingyuel.cockpit.automation.AdvancedVhalBridge.setPassengerScreen(context, nextOn)
                                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                                            onToast(
                                                if (ok) (if (nextOn) "副驾屏已亮屏" else "副驾屏已息屏")
                                                else "已切换副驾屏状态（原车仅开放开关）"
                                            )
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (passScreenOn) "副驾屏：开" else "副驾屏：关",
                                color = if (passScreenOn) Color.White else ui.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (autoCfgHud.dayNightEnabled) ui.accent else ui.bgCard)
                                .border(1.dp, if (autoCfgHud.dayNightEnabled) ui.accent else ui.border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    quickHudTouchTick++
                                    AutomationPrefs.update(context) { it.copy(dayNightEnabled = !it.dayNightEnabled) }
                                    AutomationEngine.syncSubServices(context)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (autoCfgHud.dayNightEnabled) "自动昼夜：开" else "自动昼夜：关",
                                color = if (autoCfgHud.dayNightEnabled) Color.White else ui.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (eyeCareFilter) Color(0xFFF59E0B) else ui.bgCard)
                                .border(1.dp, if (eyeCareFilter) Color(0xFFF59E0B) else ui.border, RoundedCornerShape(999.dp))
                                .bubbleClickable {
                                    quickHudTouchTick++
                                    eyeCareFilter = !eyeCareFilter
                                    prefs.edit().putBoolean("eye_care", eyeCareFilter).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (eyeCareFilter) "护眼：开" else "夜间护眼",
                                color = if (eyeCareFilter) Color.White else ui.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "注：21款星越L VHAL 仅开放主屏亮度与副驾屏开关",
                        color = ui.textSecondary.copy(alpha = 0.72f),
                        fontSize = 9.sp
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = showAdbTerminalModal,
        enter = CockpitMotion.modalEnter(),
        exit = CockpitMotion.modalExit()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f))
                .noRippleClickable {},
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.88f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                    .noRippleClickable {}
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(">_ ADB 终端", color = ui.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (adbConnected) ui.accentSoft else ui.bgCard)
                                .border(1.dp, if (adbConnected) ui.accent else ui.border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (adbConnected) "已连接" else if (adbBusy) "连接中…" else "未连接",
                                color = if (adbConnected) ui.accent else ui.textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ui.accent)
                            .bubbleClickable { showAdbTerminalModal = false }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("关闭 ×", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    com.xingyuel.cockpit.ui.AdbTerminalScreen(
                        adbClient = adbClient,
                        adbConnected = adbConnected,
                        logs = adbLogs,
                        onAppendLog = { entry -> adbLogs = (adbLogs + entry).takeLast(120) },
                        onClearLogs = { adbLogs = emptyList() },
                        onReconnectAdb = { connectLocalAdb(silent = false) },
                        bgPanel = ui.bgPanel,
                        bgCard = ui.bgCard,
                        border = ui.border,
                        accent = ui.accent,
                        accentSoft = v8Palette.accentSoft,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToast = onToast
                    )
                }
            }
        }
    }

    androidx.activity.compose.BackHandler(showAdbTerminalModal) { showAdbTerminalModal = false }
    androidx.activity.compose.BackHandler(showLinkOverlay) { showLinkOverlay = false }
    androidx.activity.compose.BackHandler(showLinkFilePickerOverlay) { showLinkFilePickerOverlay = false }

    if (showLinkOverlay) {
        CarPhoneLinkOverlay(
            bgMain = ui.bgMain,
            bgPanel = ui.bgPanel,
            bgCard = ui.bgCard,
            border = ui.border,
            textPrimary = ui.textPrimary,
            textSecondary = ui.textSecondary,
            accent = ui.accent,
            accentSoft = ui.accentSoft,
            green = v8Palette.green,
            greenSoft = v8Palette.greenSoft,
            orange = v8Palette.orange,
            danger = ui.danger,
            onPickFileToSend = { pendingLinkSendCategory = com.xingyuel.cockpit.link.LinkTransferCategory.GENERAL; showLinkFilePickerOverlay = true },
            onDismiss = { showLinkOverlay = false }
        )
    }

    if (showLinkFilePickerOverlay) {
        InAppFilePickerOverlay(
            title = "选择要发送的${pendingLinkSendCategory.label}",
            filter = when (pendingLinkSendCategory) {
                com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER -> com.xingyuel.cockpit.ui.PickerMediaFilter.IMAGE_AND_VIDEO
                else -> com.xingyuel.cockpit.ui.PickerMediaFilter.ALL_FILES
            },
            bgPanel = ui.bgPanel,
            bgCard = ui.bgCard,
            border = ui.border,
            accent = ui.accent,
            accentSoft = ui.accentSoft,
            textPrimary = ui.textPrimary,
            textSecondary = ui.textSecondary,
            onSelectUri = { uri ->
                showLinkFilePickerOverlay = false
                sendPickedUriToLink(uri, pendingLinkSendCategory)
            },
            onFallbackSystemPicker = {
                val mimes = when (pendingLinkSendCategory) {
                    com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO -> arrayOf("audio/*")
                    com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER -> arrayOf("image/*", "video/mp4")
                    com.xingyuel.cockpit.link.LinkTransferCategory.CLUSTER -> arrayOf("application/zip", "image/*", "*/*")
                    else -> arrayOf("*/*")
                }
                linkSystemFilePicker.launch(mimes)
            },
            onDismiss = { showLinkFilePickerOverlay = false }
        )
    }

    // V15.63 收到对端文件传输请求时全局弹窗确认（车机端/手机端通用）
    linkState.pendingIncomingOffer?.let { offer ->
        val fromLabel = if (offer.senderRole == "car") "车机端" else "手机端"
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .noRippleClickable {},
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.94f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(v8Palette.modalBg)
                    .border(1.4.dp, ui.accent.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("收到文件传输请求", color = v8Palette.modalTextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ui.accentSoft)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text("$fromLabel · ${offer.channel}", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ui.bgCard)
                        .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(offer.fileName, color = v8Palette.modalTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val offerCat = com.xingyuel.cockpit.link.LinkTransferCategory.fromId(offer.category)
                    val destHint = when (offerCat) {
                        com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO -> "自动存入语音播报音频库"
                        com.xingyuel.cockpit.link.LinkTransferCategory.WALLPAPER -> "自动导入壁纸与屏保素材库"
                        com.xingyuel.cockpit.link.LinkTransferCategory.CLUSTER -> "自动导入仪表表盘列表"
                        else -> "保存到 binzxy / 传输文件"
                    }
                    Text("类型：${offerCat.label}  ·  大小：${offer.sizeText}  ·  $destHint", color = v8Palette.modalTextSecondary, fontSize = 11.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ui.accent)
                            .bubbleClickable {
                                CarPhoneLinkManager.respondIncomingOffer(true)
                                CockpitBannerBus.show("已同意接收：${offer.fileName}")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("确认接收", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.9f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ui.bgCard)
                            .border(1.dp, ui.border, RoundedCornerShape(50))
                            .bubbleClickable {
                                CarPhoneLinkManager.respondIncomingOffer(false)
                                CockpitBannerBus.show("已拒绝接收：${offer.fileName}", CockpitBannerTone.INFO)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("拒绝", color = v8Palette.modalTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
    }

    // V16.86 统一双机互传弹窗（音频 / 壁纸与屏保 / 仪表表盘）
    dualTransferModalCategory?.let { cat ->
        com.xingyuel.cockpit.ui.DualLinkTransferModal(
            category = cat,
            linkState = linkState,
            modalBg = v8Palette.modalBg,
            bgCard = ui.bgCard,
            border = ui.border,
            textPrimary = v8Palette.modalTextPrimary,
            textSecondary = v8Palette.modalTextSecondary,
            accent = ui.accent,
            accentSoft = ui.accentSoft,
            onRequestSend = {
                dualTransferModalCategory = null
                pendingLinkSendCategory = cat
                showLinkFilePickerOverlay = true
            },
            onRequestReceive = {
                val ok = CarPhoneLinkManager.requestFileFromPeer(cat.id)
                if (ok) {
                    CockpitBannerBus.show("已向对方发送「${cat.label}」接收申请，等待对方选文件发送")
                    dualTransferModalCategory = null
                } else {
                    CockpitBannerBus.show("请先连接 Wi-Fi 或蓝牙双机通道", CockpitBannerTone.INFO)
                }
            },
            onOpenLinkSettings = { showLinkOverlay = true },
            extraFallbackLabel = if (cat == com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO) {
                if (lanRunning) "关闭网页快传" else "网页快传备用"
            } else null,
            onExtraFallbackClick = if (cat == com.xingyuel.cockpit.link.LinkTransferCategory.AUDIO) {
                {
                    if (lanRunning) {
                        lanServer.stop()
                        lanRunning = false
                    } else {
                        lanRunning = lanServer.start()
                        if (!lanRunning) CockpitBannerBus.show("启动快传端口 8899 失败", CockpitBannerTone.ERROR)
                    }
                }
            } else null,
            onDismiss = { dualTransferModalCategory = null }
        )
    }

    // V16.86 收到对端「申请接收文件」请求时全局弹窗确认
    linkState.pendingIncomingPull?.let { pullReq ->
        val pullCat = com.xingyuel.cockpit.link.LinkTransferCategory.fromId(pullReq.category)
        val fromLabel = if (pullReq.senderRole == "car") "车机端" else "手机端"
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .noRippleClickable {},
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.94f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(v8Palette.modalBg)
                    .border(1.4.dp, ui.accent.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("对方申请接收${pullCat.label}", color = v8Palette.modalTextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ui.accentSoft)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text("$fromLabel · ${pullReq.channel}", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ui.bgCard)
                        .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("${fromLabel}正在向你索取「${pullCat.label}」", color = v8Palette.modalTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(pullCat.formatHint, color = v8Palette.modalTextSecondary, fontSize = 11.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.35f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ui.accent)
                            .bubbleClickable {
                                CarPhoneLinkManager.respondIncomingPull(true)
                                pendingLinkSendCategory = pullCat
                                showLinkFilePickerOverlay = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("选择文件发送", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.85f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ui.bgCard)
                            .border(1.dp, ui.border, RoundedCornerShape(50))
                            .bubbleClickable {
                                CarPhoneLinkManager.respondIncomingPull(false)
                                CockpitBannerBus.show("已暂不发送${pullCat.label}", CockpitBannerTone.INFO)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("暂不发送", color = v8Palette.modalTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
    }


    if (showThemeImagePickerOverlay) {
        InAppFilePickerOverlay(
            title = "导入皮肤包(.zip)或背景图片",
            filter = PickerMediaFilter.ALL_FILES,
            bgPanel = ui.bgPanel,
            bgCard = ui.bgCard,
            border = ui.border,
            accent = ui.accent,
            accentSoft = ui.accentSoft,
            textPrimary = ui.textPrimary,
            textSecondary = ui.textSecondary,
            onSelectUri = { uri ->
                showThemeImagePickerOverlay = false
                val uriStr = uri.toString().lowercase()
                val mime = runCatching { context.contentResolver.getType(uri)?.lowercase().orEmpty() }.getOrDefault("")
                if (uriStr.endsWith(".zip") || mime.contains("zip")) {
                    val imported = ClusterSkinCatalog.importSkinPackZip(context, uri)
                    if (imported != null) {
                        skins = ClusterSkinCatalog.loadAllSkins(context)
                        previewSkin = imported
                        CockpitBannerBus.show("已导入皮肤包「${imported.title}」，点编辑可增减信息框")
                    } else {
                        CockpitBannerBus.show("导入失败：请确认 .zip 内含 skin.json 或 bg.png")
                    }
                } else {
                    pendingImportUri = uri
                }
            },
            onFallbackSystemPicker = {
                skinPackZipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "image/*"))
            },
            onDismiss = { showThemeImagePickerOverlay = false }
        )
    }

    pendingImportUri?.let { uri ->
        ImportSkinDialog(
            ui = ui,
            onDismiss = { pendingImportUri = null },
            onConfirm = { name, style ->
                val created = ClusterSkinCatalog.saveImportedSkin(context, uri, name, style)
                pendingImportUri = null
                if (created != null) {
                    skins = ClusterSkinCatalog.loadAllSkins(context)
                    previewSkin = created
                } else {
                    onToast("导入图片失败，请换一张 JPG/PNG 图片")
                }
            }
        )
    }


    if (showPermissionCenter) {
        val dummyTick = permTick
        val a11yOk = dummyTick >= 0 && MediaNotificationStore.isAccessibilityEnabled(context)
        val notifyOk = dummyTick >= 0 && MediaNotificationStore.isNotificationAccessEnabled(context)
        val overlayOk = dummyTick >= 0 && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context))
        val writeOk = dummyTick >= 0 && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(context))
        val permItems = listOf(
            PermissionCheckItem("a11y", "无障碍服务（方向盘按键）", "拦截自定义方向盘按键、抓码学习", a11yOk),
            PermissionCheckItem("notify", "通知使用权（歌词 + 控歌）", "实时读取网易云/QQ音乐歌名歌词并稳定控制播放暂停", notifyOk),
            PermissionCheckItem("overlay", "悬浮窗权限（投射 / 退出钮 / 小白点）", "确保仪表投射及右上角红色「停止投射」按钮常驻可点", overlayOk),
            PermissionCheckItem("write", "修改系统设置（全局亮度）", "配合 ADB 调节车机系统亮度与自动亮度开关", writeOk),
            PermissionCheckItem("adb", "本机无线 ADB（127.0.0.1:5555）", "绕过吉利车机阉割设置入口，解锁一键静默授权", adbConnected)
        )
        PermissionCheckCenterDialog(
            palette = v8Palette,
            adbConnected = adbConnected,
            items = permItems,
            onGrantViaAdb = { id ->
                scope.launch {
                    val ok = when (id) {
                        "a11y" -> adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")
                        "notify" -> adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")
                        "overlay" -> adbClient.grantOverlayPermission(context.packageName)
                        "write" -> adbClient.grantWriteSettings(context.packageName)
                        else -> false
                    }
                    delay(250)
                    permTick++
                    onToast(if (ok) "ADB 静默授权成功！" else "ADB 授权失败，请检查无线 ADB 连接")
                }
            },
            onOpenFallback = { id ->
                when (id) {
                    "adb" -> connectLocalAdb(silent = false)
                    "a11y" -> onOpenSystemIntent("a11y")
                    "notify" -> runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { onToast("当前车机未开放该原生入口，请使用 ADB 一键授权") }
                    "overlay" -> onOpenSystemIntent("overlay")
                    "write" -> runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { onToast("当前车机未开放该原生入口，请使用 ADB 一键授权") }
                }
            },
            onRefresh = { permTick++ },
            onDismiss = { showPermissionCenter = false }
        )
    }

    unifiedProbeReport?.let { rep ->
        UnifiedProbeReportOverlay(
            rep = rep,
            unifiedProbeTab = unifiedProbeTab,
            unifiedProbeLoading = unifiedProbeLoading,
            ui = ui,
            onSelectTab = { unifiedProbeTab = it },
            onRefresh = { launchUnifiedProbe(unifiedProbeTab) },
            onDismiss = { unifiedProbeReport = null }
        )
    }

    sensorProbeText?.let { report ->
        SensorProbeReportOverlay(
            report = report,
            palette = v8Palette,
            onRescan = {
                sensorProbeText = "正在重新扫描实车传感器 ID..."
                scope.launch {
                    val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        onBridge.scanRealCarSensorIds()
                    }
                    cachedSensorScan = res
                    sensorProbeText = res
                }
            },
            onDismiss = { sensorProbeText = null }
        )
    }

    if (showApiCenter) {
        androidx.activity.compose.BackHandler { showApiCenter = false }
        val activeMap = mapOf(
            "ecarx" to snapshot.ecarxAvailable,
            "fuel_maint" to snapshot.ecarxAvailable,
            "hvac_ctrl" to snapshot.ecarxAvailable,
            "adb" to adbConnected,
            "amap" to autoNaviSnap.active,
            "notify" to MediaNotificationStore.isNotificationAccessEnabled(context),
            "a11y" to MediaNotificationStore.isAccessibilityEnabled(context),
            "dim" to GeelyDimProjection.isAvailable(),
            "lan" to lanRunning,
            "obd2" to (obdJob?.isActive == true)
        )
        val statusMap = mapOf(
            "ecarx" to if (snapshot.ecarxAvailable) "ECARX 实车已连" else "未检测到原厂服务",
            "fuel_maint" to if (snapshot.ecarxAvailable) "实时油量/里程/保养同步中" else "待连实车",
            "hvac_ctrl" to if (snapshot.ecarxAvailable) "已接通内外循环/除霜/座椅" else "待连实车",
            "adb" to adbStatusText,
            "amap" to if (autoNaviSnap.active) "正在同步导航广播" else "监听待命中",
            "notify" to if (activeMap["notify"] == true) "已授权 · 实时同步歌词" else "未授权（点右侧开启）",
            "a11y" to if (activeMap["a11y"] == true) "无障碍已开启" else "未开启（方向盘按键需开启）",
            "dim" to if (activeMap["dim"] == true) "已发现吉利飞屏接口" else "待实车检测",
            "lan" to if (lanRunning) lanServer.serverUrl() else "未启动（点右侧开启）",
            "obd2" to obdStatus
        )
        InterfaceStatusCenterDialog(
            palette = v8Palette,
            channelActiveMap = activeMap,
            channelStatusTextMap = statusMap,
            onLaunchUnifiedProbe = {
                showApiCenter = false
                launchUnifiedProbe(0)
            },
            onProbeSensors = {
                showApiCenter = false
                sensorProbeText = "正在扫描实车传感器 ID..."
                scope.launch {
                    val result = withContext(Dispatchers.IO) { onBridge.probeRealCarSensors() }
                    sensorProbeText = result
                }
            },
            onChannelAction = { chId ->
                when (chId) {
                    "fuel_maint" -> {
                        val ok = onBridge.tryConnect()
                        if (ok) snapshot = onBridge.readLiveTelemetry(snapshot)
                        onToast(if (ok) "已刷新实车油量/里程/保养读数" else "未检测到 ECARX 原厂服务")
                    }
                    "hvac_ctrl" -> {
                        val txt = CarApiProbe.probeHvacSection(context)
                        sensorProbeText = txt
                        showApiCenter = false
                    }
                    "ecarx" -> {
                        val ok = onBridge.tryConnect()
                        snapshot = snapshot.copy(ecarxAvailable = ok)
                        onToast(if (ok) "ECARX 原厂车控已连上" else "当前设备未检测到 ECARX 服务")
                    }
                    "adb" -> connectLocalAdb(silent = false)
                    "amap" -> {
                        autoNaviBridge.sendSearchGasStation()
                    }
                    "notify" -> {
                        if (adbConnected) {
                            scope.launch {
                                val ok = adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")
                                onToast(if (ok) "已通过 ADB 开启通知使用权（歌词+控歌）" else "ADB 授权失败，请尝试权限自检")
                            }
                        } else {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { onToast("车机未开放该入口，请先连接本机 ADB 一键授权") }
                        }
                    }
                    "a11y" -> {
                        if (adbConnected) {
                            scope.launch {
                                val ok = adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")
                                onToast(if (ok) "已通过 ADB 开启无障碍服务（方向盘按键）" else "ADB 授权失败，请尝试权限自检")
                            }
                        } else {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { onToast("车机未开放该入口，请先连接本机 ADB 一键授权") }
                        }
                    }
                    "dim" -> {
                        showApiCenter = false
                        activeTab = CockpitTab.CLUSTER
                    }
                    "lan" -> {
                        if (lanRunning) {
                            lanServer.stop(); lanRunning = false
                        } else {
                            lanRunning = lanServer.start()
                            if (!lanRunning) onToast("启动失败")
                        }
                    }
                    "obd2" -> {
                        showApiCenter = false
                        activeTab = CockpitTab.TOOLS
                    }
                }
            },
            onDismiss = { showApiCenter = false }
        )
    }

    if (napActive) {
        NapModeOverlay(
            clockText = clock.take(5),
            remainSeconds = napRemainSec,
            chimeOn = napChimeOn,
            onToggleChime = { napChimeOn = !napChimeOn },
            onExit = {
                napActive = false
                applyBrightness(0.9f)
            }
        )
    }
    com.xingyuel.cockpit.ui.AvmDriveStrip(v8Palette, snapshot.gear, snapshot.speedKmh, !simDriving && onBridge.isConnected)

}

/**
 * 支持长按抬起并跨行/跨列自由拖放互换位置的卡片容器
 */
@Composable
private fun FreeSwapCard(
    slotIndex: Int,
    isHoveredTarget: Boolean,
    accentColor: Color,
    cornerDp: Int,
    onBoundsChanged: (Int, Rect) -> Unit,
    onDragStart: (Int) -> Unit,
    onDragMove: (Int, Offset) -> Unit,
    onDragFinish: (Int) -> Unit,
    dragEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var myCenter by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(
        targetValue = when {
            dragging -> 1.04f
            isHoveredTarget -> 0.97f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "free_drag_scale"
    )

    Box(
        modifier = modifier
            .zIndex(if (dragging) 20f else if (isHoveredTarget) 5f else 0f)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val rect = Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
                myCenter = rect.center
                onBoundsChanged(slotIndex, rect)
            }
            .graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = scale
                scaleY = scale
            }
            .then(
                when {
                    dragging -> Modifier.border(2.dp, accentColor, RoundedCornerShape(cornerDp.dp))
                    isHoveredTarget -> Modifier.border(2.dp, accentColor.copy(alpha = 0.85f), RoundedCornerShape(cornerDp.dp))
                    else -> Modifier
                }
            )
            .then(
                if (dragEnabled) {
                    Modifier.pointerInput(slotIndex) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragging = true
                                dragOffset = Offset.Zero
                                onDragStart(slotIndex)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffset += dragAmount
                                onDragMove(slotIndex, myCenter + dragOffset)
                            },
                            onDragEnd = {
                                onDragFinish(slotIndex)
                                dragging = false
                                dragOffset = Offset.Zero
                            },
                            onDragCancel = {
                                onDragFinish(-1)
                                dragging = false
                                dragOffset = Offset.Zero
                            }
                        )
                    }
                } else Modifier
            ),
        content = content
    )
}

@Composable
private fun HomeScreenV9(
    clock: String,
    dateText: String,
    snapshot: VehicleSnapshot,
    autoNavi: AutoNaviSnapshot,
    nowPlaying: com.xingyuel.cockpit.bridge.MediaNowPlaying,
    isPlaying: Boolean,
    volumePercent: Int,
    selectedSource: String,
    installedApps: List<InstalledAppItem>,
    tripSummary: TripSummaryState,
    cardOrder: List<String>,
    dragLocked: Boolean = false,
    onSwapCards: (Int, Int) -> Unit,
    winterActive: Boolean = false,
    summerActive: Boolean = false,
    napSceneActive: Boolean = false,
    currentBrightness: Float = 0.90f,
    trunkStatusHint: String = "",
    palette: CockpitPalette,
    ui: UiPalette,
    onMediaPrev: () -> Unit,
    onMediaPlayPause: () -> Unit,
    onMediaNext: () -> Unit,
    onVolumeStep: (Int) -> Unit,
    onVolumeSet: (Int) -> Unit,
    onExpandMusicDetail: () -> Unit = {},
    onSetDriverHeat: (Int) -> Unit,
    onSetDriverVent: (Int) -> Unit = {},
    onTrunkDirect: (Int) -> Unit,
    onRunScene: (String) -> Unit,
    onAmapAction: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onTrimMemory: () -> Unit
) {
    // 动态扫描车机真实已安装的音乐/电台 App（未安装的一律不显示，仅保留原车蓝牙音乐兜底）
    val musicApps = remember(installedApps) {
        val knownMediaPkgs = setOf(
            "com.netease.cloudmusic", "com.netease.cloudmusic.iot",
            "com.flyme.auto.music", "com.tencent.qqmusic", "com.tencent.qqmusiccar", "com.tencent.qqmusicpad",
            "com.kugou.android", "com.kugou.android.auto",
            "com.luna.music", "cn.kuwo.player", "cn.kuwo.kwmusiccar",
            "com.ximalaya.ting.android", "com.ximalaya.ting.android.car",
            "com.ecarx.multimedia", "com.ecarx.radio", "com.spotify.music",
            "com.apple.android.music", "com.qingting.qtradio"
        )
        val detected = installedApps.filter { app ->
            val pkg = app.packageName.lowercase(Locale.ROOT)
            val lbl = app.label.lowercase(Locale.ROOT)
            pkg in knownMediaPkgs ||
                pkg.contains("music") || pkg.contains("radio") || pkg.contains("audio") ||
                pkg.contains("player") || pkg.contains("mediacenter") || pkg.contains("kugou") ||
                pkg.contains("kuwo") || pkg.contains("ximalaya") || pkg.contains("qishui") ||
                pkg.contains("spotify") || pkg.contains("podcast") ||
                lbl.contains("音乐") || lbl.contains("汽水") || lbl.contains("网易云") ||
                lbl.contains("酷狗") || lbl.contains("酷我") || lbl.contains("电台") ||
                lbl.contains("收音") || lbl.contains("听书") || lbl.contains("喜马拉雅") ||
                lbl.contains("广播") || lbl.contains("fm")
        }.map { MusicAppEntry(it.label, it.packageName, it.icon) }

        val fallback = MusicAppEntry("原车蓝牙音乐", "", null)
        if (detected.any { it.label == fallback.label }) detected else detected + fallback
    }

    // 记录 8 个卡槽的屏幕坐标，用于跨行/跨列自由拖放互换
    val slotBounds = remember { mutableStateMapOf<Int, Rect>() }
    var draggingSlotIdx by remember { mutableStateOf(-1) }
    var hoveredTargetIdx by remember { mutableStateOf(-1) }

    val renderCardById: @Composable (String) -> Unit = { cardId ->
        when (cardId) {
            "clock" -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(palette.cardCornerDp.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column {
                        Text(clock.take(5), color = ui.textPrimary, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
                        Text(dateText, color = ui.textSecondary, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val tempStr = snapshot.indoorTempC?.let { "车内 ${String.format("%.1f", it)}°C" }
                            ?: snapshot.ambientTempC?.let { "车外 ${String.format("%.1f", it)}°C" }
                            ?: "星越L 2021"
                        Text(tempStr, color = ui.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        val rangeStr = snapshot.rangeKm?.let { "续航 ${it}km" } ?: "剩余 ${String.format("%.1f", snapshot.fuelLiters)}L"
                        val rpmStr = snapshot.rpm?.let { "转速 ${it}rpm" } ?: "待机"
                        Text("油量 ${snapshot.fuelPercent.toInt()}% · $rangeStr", color = ui.textSecondary, fontSize = 11.sp)
                        val maintStr = snapshot.maintKm?.let { " · 保养 ${it}km/${snapshot.maintDays ?: "--"}天" } ?: ""
                        Text("$rpmStr$maintStr", color = ui.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)).background(ui.bgCard)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(((snapshot.fuelPercent.takeIf { it.isFinite() } ?: 0f) / 100f).coerceIn(0.04f, 1f)).fillMaxHeight().clip(RoundedCornerShape(999.dp)).background(palette.green)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.accentSoft).padding(horizontal = 10.dp, vertical = if (LocalCompactLayout.current) 5.dp else 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = autoNavi.bannerText(),
                        color = ui.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (autoNavi.trafficCountdownSec > 0) {
                        Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(palette.green).padding(horizontal = 7.dp, vertical = 2.dp)) {
                            Text("绿灯 ${autoNavi.trafficCountdownSec}s", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    MiniBadge("车速 ${snapshot.speedKmh?.let { "${it}km/h" } ?: "--"}", ui.accentSoft, ui.accent, Modifier.weight(1f))
                    MiniBadge("机油 ${snapshot.oilLevelPct?.let { "${it}%" } ?: "--"}", ui.bgCard, ui.textPrimary, Modifier.weight(1f))
                    MiniBadge("挡位 ${snapshot.gear}", ui.bgCard, ui.textPrimary, Modifier.weight(0.75f))
                }
            }

            "media" -> {
                val mediaSeekCtx = LocalContext.current
                val mediaSeekScope = rememberCoroutineScope()
                val uState by com.xingyuel.cockpit.music.UnifiedMusicController.state.collectAsState()
                val useBuiltin = uState.controlsBuiltin
                val effectiveNowPlaying = if (useBuiltin) {
                    val t = uState.currentTrack!!
                    val prevL = uState.lyrics.getOrNull(uState.activeLyricIndex - 1)?.text?.trim().orEmpty()
                    val curL = uState.lyrics.getOrNull(uState.activeLyricIndex)?.text?.trim()
                        ?.ifBlank { "♪ ${t.sourceType.shortLabel} 正在播放" }
                        ?: "♪ ${t.sourceType.shortLabel}"
                    val nextL = uState.lyrics.getOrNull(uState.activeLyricIndex + 1)?.text?.trim()
                        ?: ""
                    com.xingyuel.cockpit.bridge.MediaNowPlaying(
                        sourceName = t.sourceType.label,
                        packageName = "",
                        title = t.title,
                        artist = t.artist,
                        lyricPrev = prevL,
                        lyricCurrent = curL,
                        lyricNext = nextL,
                        fromNotification = true,
                        lastLyricAtMs = System.currentTimeMillis(),
                        positionMs = uState.positionMs,
                        durationMs = uState.durationMs.coerceAtLeast(t.durationMs),
                        updatedAtMs = System.currentTimeMillis()
                    )
                } else {
                    nowPlaying
                }
                val effectivePlaying = if (useBuiltin) uState.isPlaying else isPlaying
                val effectiveSourceLabel = if (useBuiltin) uState.currentTrack!!.sourceType.label else selectedSource
                RedesignedMediaCard(
                    palette = palette,
                    nowPlaying = effectiveNowPlaying,
                    isPlaying = effectivePlaying,
                    volumePercent = volumePercent,
                    selectedSource = effectiveSourceLabel,
                    musicApps = musicApps,
                    onPrev = {
                        if (useBuiltin) com.xingyuel.cockpit.music.UnifiedMusicController.playPrev()
                        else onMediaPrev()
                    },
                    onPlayPause = {
                        if (useBuiltin) com.xingyuel.cockpit.music.UnifiedMusicController.togglePlayPause()
                        else onMediaPlayPause()
                    },
                    onNext = {
                        if (useBuiltin) com.xingyuel.cockpit.music.UnifiedMusicController.playNext()
                        else onMediaNext()
                    },
                    onVolumeStep = onVolumeStep,
                    onVolumeSet = onVolumeSet,
                    onExpandDetail = onExpandMusicDetail,
                    onSeekTo = { posMs ->
                        if (useBuiltin) {
                            com.xingyuel.cockpit.music.UnifiedMusicController.seekTo(posMs)
                        } else {
                            mediaSeekScope.launch(Dispatchers.IO) {
                                MediaNotificationStore.seekActiveMediaSession(mediaSeekCtx, posMs, uState.selectedExternalPkg)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            "telemetry" -> V8TelemetryStrip(palette = palette, snapshot = snapshot, modifier = Modifier.fillMaxSize())

            "seat_trunk" -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                run {
                    val autoMonth = remember { java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1 }
                    val autoPrefersVent = remember(snapshot.ambientTempC, autoMonth) {
                        val outT = snapshot.ambientTempC
                        when {
                            outT != null && outT >= 24f -> true
                            outT != null && outT <= 15f -> false
                            else -> autoMonth in 5..9
                        }
                    }
                    var manualSeatPage by remember { mutableStateOf<Boolean?>(null) }
                    val showVentPage = manualSeatPage ?: autoPrefersVent
                    val curLv = if (showVentPage) snapshot.driverSeatVent else snapshot.driverSeatHeat
                    val modeAccent = if (showVentPage) Color(0xFF00B8D4) else heatLevelColor(curLv.coerceAtLeast(1))
                    Column(
                        modifier = Modifier.weight(1.15f).fillMaxHeight().clip(RoundedCornerShape(palette.cardCornerDp.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(palette.cardCornerDp.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // V14.3 改为明确独立的「加热 | 通风」分段标签，不再误触整行来回切页
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ui.bgCard)
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (!showVentPage) Color(0xFFFF7043) else Color.Transparent)
                                        .bubbleClickable { manualSeatPage = false }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "加热",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (!showVentPage) Color.White else ui.textSecondary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (showVentPage) Color(0xFF00B8D4) else Color.Transparent)
                                        .bubbleClickable { manualSeatPage = true }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "通风",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (showVentPage) Color.White else ui.textSecondary
                                    )
                                }
                            }
                            Text(
                                when {
                                    curLv > 0 -> "${if (showVentPage) "通风" else "加热"} ${curLv}档"
                                    snapshot.driverSeatHeat > 0 -> "加热中 ${snapshot.driverSeatHeat}档"
                                    snapshot.driverSeatVent > 0 -> "通风中 ${snapshot.driverSeatVent}档"
                                    else -> "已关"
                                },
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (curLv > 0) modeAccent else ui.textSecondary
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("关", "1档", "2档", "3档").forEachIndexed { lv, txt ->
                                val active = curLv == lv
                                val ventColor = when (lv) {
                                    1 -> Color(0xFF26C6DA)
                                    2 -> Color(0xFF00ACC1)
                                    else -> Color(0xFF00838F)
                                }
                                val bg = when {
                                    active && lv > 0 -> if (showVentPage) ventColor else heatLevelColor(lv)
                                    active && lv == 0 -> Color(0xFF475569)
                                    else -> ui.bgCard
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(bg)
                                        .border(1.dp, if (active) Color.Transparent else ui.border, RoundedCornerShape(9.dp))
                                        .bubbleClickable { if (showVentPage) onSetDriverVent(lv) else onSetDriverHeat(lv) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(txt, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (active) Color.White else ui.textPrimary)
                                }
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(palette.cardCornerDp.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(palette.cardCornerDp.dp)).padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("电动后备箱", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ui.textPrimary)
                        Text(trunkStatusHint.ifBlank { if (snapshot.trunkOpen) "已开" else "已关" }, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = if (trunkStatusHint.isNotBlank()) palette.accent else ui.textSecondary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(modifier = Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(9.dp)).background(palette.accentSoft).bubbleClickable { onTrunkDirect(CarProperties.TRUNK_OPEN) }, contentAlignment = Alignment.Center) {
                            Text("打开", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        }
                        Box(modifier = Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(9.dp)).background(palette.dangerSoft).bubbleClickable { onTrunkDirect(CarProperties.TRUNK_PAUSE) }, contentAlignment = Alignment.Center) {
                            Text("急停", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.danger)
                        }
                        Box(modifier = Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(9.dp)).background(ui.bgCard).bubbleClickable { onTrunkDirect(CarProperties.TRUNK_CLOSE) }, contentAlignment = Alignment.Center) {
                            Text("关闭", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ui.textPrimary)
                        }
                    }
                }
            }

            "scenes" -> Column(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(palette.cardCornerDp.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(palette.cardCornerDp.dp)).padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("一键用车场景（组合联动）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ui.textPrimary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    V8SceneTile(
                        title = if (winterActive) "❄️ 冬季暖车 · 已开" else "❄️ 冬季暖车",
                        sub = if (winterActive) "再点一次关闭暖车" else "主驾/方向盘3档+除霜",
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        active = winterActive,
                        activeColor = Color(0xFFEA580C)
                    ) { onRunScene("winter") }
                    V8SceneTile(
                        title = if (summerActive) "☀️ 夏季速冷 · 已开" else "☀️ 夏季速冷",
                        sub = if (summerActive) "再点一次关闭通风" else "主副驾座椅通风3档",
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        active = summerActive,
                        activeColor = Color(0xFF0EA5E9)
                    ) { onRunScene("summer") }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    V8SceneTile(
                        title = if (napSceneActive) "🌙 午休小憩 · 已开" else "🌙 午休小憩",
                        sub = if (napSceneActive) "再点一次退出暗屏" else "护眼暗屏+30分闹钟",
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        active = napSceneActive,
                        activeColor = Color(0xFF8B5CF6)
                    ) { onRunScene("nap") }
                    V8SceneTile(
                        title = if (snapshot.wiperServiceOn) "🌧 雨刮维修 · 已竖起" else "🌧 雨雪/洗车",
                        sub = if (snapshot.wiperServiceOn) "再点一次恢复归位" else "竖起雨刮维修位",
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        active = snapshot.wiperServiceOn,
                        activeColor = Color(0xFF10B981)
                    ) { onRunScene("wash") }
                }
            }

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(palette.cardCornerDp.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(palette.cardCornerDp.dp))
                    .padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("快捷导航门", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ui.textPrimary)
                    Text("高德一键直达", fontSize = 10.5.sp, color = ui.textSecondary)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    V8QuickPill("回家", ui, Modifier.weight(1f), primary = true) { onAmapAction("home") }
                    V8QuickPill("公司", ui, Modifier.weight(1f)) { onAmapAction("company") }
                    V8QuickPill("加油站", ui, Modifier.weight(1f)) { onAmapAction("gas") }
                    V8QuickPill("打开高德", ui, Modifier.weight(1f)) { onLaunchApp("com.autonavi.remap") }
                    V8QuickPill("退导航", ui, Modifier.weight(1f)) { onAmapAction("exit") }
                }
            }
        }
    }

    val renderSlot: @Composable (Int, Modifier) -> Unit = { idx, mod ->
        val cardId = cardOrder.getOrElse(idx) { "clock" }
        FreeSwapCard(
            slotIndex = idx,
            isHoveredTarget = hoveredTargetIdx == idx && draggingSlotIdx != idx,
            accentColor = palette.accent,
            cornerDp = palette.cardCornerDp,
            onBoundsChanged = { sIdx, rect -> slotBounds[sIdx] = rect },
            onDragStart = { sIdx ->
                draggingSlotIdx = sIdx
                hoveredTargetIdx = -1
            },
            onDragMove = { sIdx, centerPt ->
                hoveredTargetIdx = slotBounds.entries.firstOrNull { (otherIdx, rect) ->
                    otherIdx != sIdx && rect.contains(centerPt)
                }?.key ?: -1
            },
            onDragFinish = { sIdx ->
                if (sIdx >= 0 && hoveredTargetIdx >= 0 && hoveredTargetIdx != sIdx) {
                    onSwapCards(sIdx, hoveredTargetIdx)
                }
                draggingSlotIdx = -1
                hoveredTargetIdx = -1
            },
            dragEnabled = !dragLocked,
            modifier = mod
        ) {
            renderCardById(cardId)
        }
    }

    val isCompact = LocalCompactLayout.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (isCompact) {
            for (idx in 0..5) {
                renderSlot(idx, Modifier.fillMaxWidth())
                if (idx == 1) {
                    Text(
                        text = "提示：长按卡片可上下拖动互换 · 系统设置可恢复默认 ↓",
                        color = ui.textSecondary,
                        fontSize = 10.5.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        } else {
            // 第一行（Slot 0 & Slot 1）
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                renderSlot(0, Modifier.weight(1f).fillMaxHeight())
                renderSlot(1, Modifier.weight(1f).fillMaxHeight())
            }

            // 第二行（Slot 2 & Slot 3）
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                renderSlot(2, Modifier.weight(1f).fillMaxHeight())
                renderSlot(3, Modifier.weight(1f).fillMaxHeight())
            }

            // 第三行（Slot 4 & Slot 5：场景联动 + 快捷导航门）
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                renderSlot(4, Modifier.weight(1f).fillMaxHeight())
                renderSlot(5, Modifier.weight(1f).fillMaxHeight())
            }

            Text(
                text = "提示：长按任意卡片可拖到任意位置自由互换 · 系统设置可恢复默认",
                color = ui.textSecondary,
                fontSize = 10.5.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun V8SceneTile(
    title: String,
    sub: String,
    ui: UiPalette,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeColor: Color = Color(0xFF007AFF),
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(if (active) activeColor.copy(alpha = 0.22f) else ui.bgCard)
            .border(if (active) 2.dp else 1.dp, if (active) activeColor else ui.border, RoundedCornerShape(13.dp))
            .bubbleClickable { onClick() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = if (active) activeColor else ui.textPrimary)
        Text(sub, fontSize = 10.sp, color = if (active) ui.textPrimary.copy(alpha = 0.85f) else ui.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun V8QuickPill(
    label: String,
    ui: UiPalette,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) ui.accent else ui.bgCard)
            .bubbleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (primary) Color.White else ui.textPrimary, maxLines = 1)
    }
}

private data class HvacQuickBtn(
    val label: String,
    val active: Boolean,
    val activeColor: Color? = null,
    val onClick: () -> Unit
)

@Composable
private fun AirCirculationIcon(inner: Boolean, tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = (h * 0.095f).coerceAtLeast(1.8f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        // 简洁车身侧面轮廓
        val carPath = Path().apply {
            moveTo(w * 0.14f, h * 0.72f)
            lineTo(w * 0.10f, h * 0.72f)
            lineTo(w * 0.12f, h * 0.50f)
            lineTo(w * 0.30f, h * 0.44f)
            lineTo(w * 0.44f, h * 0.24f)
            lineTo(w * 0.78f, h * 0.24f)
            lineTo(w * 0.90f, h * 0.46f)
            lineTo(w * 0.90f, h * 0.72f)
            lineTo(w * 0.80f, h * 0.72f)
            moveTo(w * 0.30f, h * 0.72f)
            lineTo(w * 0.64f, h * 0.72f)
        }
        drawPath(carPath, color = tint, style = stroke)
        // 车轮
        val wr = h * 0.095f
        drawCircle(color = tint, radius = wr, center = Offset(w * 0.22f, h * 0.75f), style = stroke)
        drawCircle(color = tint, radius = wr, center = Offset(w * 0.72f, h * 0.75f), style = stroke)
        if (inner) {
            // 内循环：车厢内部环形回流箭头
            val loopPath = Path().apply {
                moveTo(w * 0.39f, h * 0.56f)
                lineTo(w * 0.68f, h * 0.56f)
                cubicTo(w * 0.77f, h * 0.56f, w * 0.77f, h * 0.39f, w * 0.66f, h * 0.39f)
                lineTo(w * 0.46f, h * 0.39f)
            }
            drawPath(loopPath, color = tint, style = stroke)
            val ah = Path().apply {
                moveTo(w * 0.52f, h * 0.33f)
                lineTo(w * 0.44f, h * 0.39f)
                lineTo(w * 0.52f, h * 0.45f)
            }
            drawPath(ah, color = tint, style = stroke)
        } else {
            // 外循环：车头外部新风流向车厢内部箭头
            val airPath = Path().apply {
                moveTo(w * 0.04f, h * 0.40f)
                lineTo(w * 0.44f, h * 0.40f)
                cubicTo(w * 0.56f, h * 0.40f, w * 0.60f, h * 0.50f, w * 0.52f, h * 0.57f)
            }
            drawPath(airPath, color = tint, style = stroke)
            val ah = Path().apply {
                moveTo(w * 0.44f, h * 0.53f)
                lineTo(w * 0.52f, h * 0.58f)
                lineTo(w * 0.58f, h * 0.50f)
            }
            drawPath(ah, color = tint, style = stroke)
        }
    }
}

@Composable
private fun ControlScreen(
    snapshot: VehicleSnapshot,
    cardOrder: List<String>,
    dragLocked: Boolean = false,
    onSwapCards: (Int, Int) -> Unit,
    autoClimateOn: Boolean,
    autoSeatLevel: Int,
    onToggleAutoClimate: () -> Unit,
    onSelectAutoLevel: (Int) -> Unit,
    onUpdate: (VehicleSnapshot) -> Unit,
    onBridge: VehicleBridge,
    ui: UiPalette
) {
    val context = LocalContext.current
    val cardBounds = remember { mutableStateMapOf<Int, Rect>() }
    var dragIdx by remember { mutableStateOf(-1) }
    var hoverIdx by remember { mutableStateOf(-1) }

    var activeZonePopup by remember { mutableStateOf(CarZonePopup.NONE) }
    val autoCfg by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(ui.bgPanel)
            .border(1.dp, ui.border, RoundedCornerShape(18.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val isCompact = LocalCompactLayout.current
        val ctrlHeaderToggle: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (autoClimateOn) ui.accentSoft else ui.bgCard)
                        .border(1.dp, if (autoClimateOn) ui.accent else ui.border, RoundedCornerShape(50))
                        .bubbleClickable { onToggleAutoClimate() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (autoClimateOn) "点火自动温控：开" else "点火自动温控：关",
                        color = if (autoClimateOn) ui.accent else ui.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (autoClimateOn) {
                    listOf(1, 2, 3).forEach { lv ->
                        val sel = autoSeatLevel == lv
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) ui.accent else ui.bgCard)
                                .bubbleClickable { onSelectAutoLevel(lv) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("${lv}档", color = if (sel) Color.White else ui.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (isCompact) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("2021款尊贵型 · 原厂车控中心", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                Text("长按任意车控卡片可自由拖动互换位置（已适配本车配置）", color = ui.textSecondary, fontSize = 10.sp)
                ctrlHeaderToggle()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("2021款尊贵型 · 原厂车控中心", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    Text("长按任意车控卡片可自由拖动互换位置（已适配本车配置，去除无硬件项）", color = ui.textSecondary, fontSize = 10.sp)
                }
                ctrlHeaderToggle()
            }
        }

        // V13.0 顶部平板式大空调控温面板（大字双区温度 + 风量条 + 空调/除雾/内外循环快捷按钮 + 实车接口探测）
        var hvacPowerOn by remember { mutableStateOf(false) }
        var hvacAcOn by remember { mutableStateOf(false) }
        var hvacAutoOn by remember { mutableStateOf(false) }
        var hvacSyncOn by remember { mutableStateOf(false) }
        var hvacFrontDefrost by remember { mutableStateOf(false) }
        var driverTemp by remember { mutableStateOf(23.0f) }
        var passTemp by remember { mutableStateOf(23.0f) }
        var fanLevel by remember { mutableStateOf(0) }
        var pendingFan by remember { mutableStateOf<Int?>(null) }
        var fanRevision by remember { mutableStateOf(0) }
        var hvacHint by remember { mutableStateOf("正在同步实车空调状态...") }

        var lastLocalHvacOpMs by remember { mutableStateOf(0L) }
        LaunchedEffect(fanRevision, snapshot.ecarxAvailable) {
            val target = pendingFan ?: return@LaunchedEffect
            if (!snapshot.ecarxAvailable) {
                pendingFan = null
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(180)
            val (accepted, message) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                onBridge.setHvacFanLevel(target)
            }
            if (accepted) kotlinx.coroutines.delay(850)
            val actual = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                onBridge.readHvacLiveState()
            }
            pendingFan = null
            fanLevel = actual.fanLevel ?: 0
            actual.powerOn?.let { hvacPowerOn = it }
            actual.autoOn?.let { hvacAutoOn = it }
            hvacHint = when {
                !accepted -> message
                actual.fanLevel == null -> "已发送，无法回读风量"
                actual.fanLevel != target -> "请求 ${target}挡 · 回读 ${fanLevel}挡"
                else -> "风量回读 ${fanLevel}挡"
            }
            CockpitBannerBus.show(hvacHint)
        }
        // V14.6.0 停留车控界面期间每 2 秒自动检测实车空调状态并同步按钮/温度/风量（刚操作完 2.2s 内不回弹覆盖，保证跟手）
        LaunchedEffect(snapshot.ecarxAvailable) {
            if (!snapshot.ecarxAvailable) {
                fanLevel = 0
                hvacHint = "未连接实车 · 车内 ${snapshot.indoorTempC?.let { String.format("%.1f°C", it) } ?: "--"}"
                return@LaunchedEffect
            }
            while (true) {
                if (pendingFan == null && System.currentTimeMillis() - lastLocalHvacOpMs > 1500L) {
                    val revision = fanRevision
                    val st = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        onBridge.readHvacLiveState()
                    }
                    if (revision != fanRevision) continue
                    st.powerOn?.let { hvacPowerOn = it }
                    st.acOn?.let { hvacAcOn = it }
                    st.autoOn?.let { hvacAutoOn = it }
                    st.frontDefrostOn?.let { hvacFrontDefrost = it }
                    fanLevel = st.fanLevel ?: 0
                    st.driverTempC?.let { driverTemp = it }
                    st.passTempC?.let { passTemp = it }
                    var nextSnap = snapshot
                    st.rearDefrostOn?.let { nextSnap = nextSnap.copy(rearDefrostOn = it) }
                    st.recirculationOn?.let { nextSnap = nextSnap.copy(recirculationOn = it) }
                    if (nextSnap != snapshot) onUpdate(nextSnap)
                    hvacHint = "实时同步 · 车内 ${snapshot.indoorTempC?.let { String.format("%.1f°C", it) } ?: "--"} · 车外 ${snapshot.ambientTempC?.let { String.format("%.1f°C", it) } ?: "--"}"
                }
                kotlinx.coroutines.delay(1500L)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ui.bgCard)
                .border(1.2.dp, ui.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("空调温控总控台", color = ui.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    Text(
                        text = hvacHint.replace(Regex("\\s*[（(][^）)]*(模拟|刷新|ECARX)[^）)]*[）)]"), "").trim(),
                        color = ui.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CabinTempChip(isOutdoor = true, tempC = snapshot.ambientTempC, bgCard = ui.bgPanel, border = ui.border, textSecondary = ui.textSecondary)
                    CabinTempChip(isOutdoor = false, tempC = snapshot.indoorTempC, bgCard = ui.bgPanel, border = ui.border, textSecondary = ui.textSecondary)
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ui.accent.copy(alpha = 0.16f))
                            .border(1.dp, ui.accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .bubbleClickable { activeZonePopup = CarZonePopup.AUTOMATION }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("快捷联动", color = ui.accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            val driverZoneBox: @Composable (Modifier) -> Unit = { mod ->
                // V15.2.0 主驾温区：2021款星越L 16.0°C(LO) ~ 32.0°C(HI)，支持长按连调 + 丝滑滑动 + 动态温感配色与实时进度条动画
                var drvDragAcc by remember { mutableStateOf(0f) }
                var drvActiveAnim by remember { mutableStateOf(false) }
                var drvPulseTick by remember { mutableStateOf(0) }
                val drvScope = rememberCoroutineScope()
                fun stepDriver(delta: Float) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    hvacPowerOn = true

                    driverTemp = (driverTemp + delta).coerceIn(16f, 32f)
                    if (hvacSyncOn) passTemp = driverTemp
                    drvPulseTick++
                    onBridge.setHvacTemp(1, driverTemp)
                    val label = when {
                        driverTemp <= 16.0f -> "LO"
                        driverTemp >= 32.0f -> "HI"
                        else -> String.format("%.1f°C", driverTemp)
                    }
                    hvacHint = "主驾已调至 $label"
                    CockpitBannerBus.show(hvacHint)
                }
                LaunchedEffect(drvPulseTick) {
                    if (drvPulseTick > 0) {
                        drvActiveAnim = true
                        delay(260L)
                        drvActiveAnim = false
                    }
                }
                val drvTargetCol = when {
                    driverTemp <= 18.0f -> Color(0xFF0EA5E9)
                    driverTemp <= 21.5f -> Color(0xFF06B6D4)
                    driverTemp <= 25.0f -> ui.accent
                    driverTemp <= 28.5f -> Color(0xFFF59E0B)
                    else -> Color(0xFFEF4444)
                }
                val drvColor by animateColorAsState(drvTargetCol, label = "drv_temp_col")
                val drvScale by animateFloatAsState(
                    targetValue = if (drvActiveAnim) 1.16f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "drv_temp_scale"
                )
                val drvFrac = ((driverTemp - 16f) / 16f).coerceIn(0f, 1f)
                val drvDisplay = when {
                    driverTemp <= 16.0f -> "LO"
                    driverTemp >= 32.0f -> "HI"
                    else -> String.format("%.1f°", driverTemp)
                }
                Column(
                    modifier = mod
                        .clip(RoundedCornerShape(14.dp))
                        .background(ui.bgPanel)
                        .border(if (drvActiveAnim) 1.5.dp else 1.dp, if (drvActiveAnim) drvColor else ui.border, RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { drvActiveAnim = true },
                                onDragEnd = { drvDragAcc = 0f; drvActiveAnim = false },
                                onDragCancel = { drvDragAcc = 0f; drvActiveAnim = false }
                            ) { change, dragAmount ->
                                change.consume()
                                drvActiveAnim = true
                                val delta = if (kotlin.math.abs(dragAmount.x) >= kotlin.math.abs(dragAmount.y)) dragAmount.x else -dragAmount.y
                                drvDragAcc += delta
                                val steps = (drvDragAcc / 22f).toInt()
                                if (steps != 0) {
                                    drvDragAcc -= steps * 22f
                                    stepDriver(steps * 0.5f)
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (driverTemp <= 16f) ui.bgCard.copy(alpha = 0.45f) else Color(0xFF0EA5E9).copy(alpha = 0.16f))
                                .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.45f), CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            stepDriver(-0.5f)
                                            val job = drvScope.launch {
                                                delay(300L)
                                                while (true) {
                                                    drvActiveAnim = true
                                                    stepDriver(-0.5f)
                                                    delay(105L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            job.cancel()
                                            drvActiveAnim = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("−", color = Color(0xFF38BDF8), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (drvActiveAnim) "滑动调温中" else "主驾设定",
                                color = if (drvActiveAnim) drvColor else ui.textSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = if (drvActiveAnim) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = drvDisplay,
                                color = drvColor,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.graphicsLayer { scaleX = drvScale; scaleY = drvScale }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (driverTemp >= 32f) ui.bgCard.copy(alpha = 0.45f) else Color(0xFFEF4444).copy(alpha = 0.16f))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            stepDriver(+0.5f)
                                            val job = drvScope.launch {
                                                delay(300L)
                                                while (true) {
                                                    drvActiveAnim = true
                                                    stepDriver(+0.5f)
                                                    delay(105L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            job.cancel()
                                            drvActiveAnim = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = Color(0xFFF87171), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                    // 实时温区渐变进度条（16° LO -> 32° HI）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ui.bgCard)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(drvFrac.coerceIn(0.05f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(listOf(Color(0xFF0EA5E9), drvColor))
                                )
                        )
                    }
                }
            }
            val fanZoneBox: @Composable (Modifier) -> Unit = { mod ->
                val shownFan = pendingFan ?: fanLevel
                fun applyFan(nextLv: Int) {
                    if (!snapshot.ecarxAvailable) {
                        CockpitBannerBus.show("未连接实车")
                        return
                    }
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    pendingFan = nextLv.coerceIn(1, 9)
                    fanRevision++
                    hvacHint = "请求风量 ${pendingFan}挡"
                }
                Row(
                    modifier = mod
                        .clip(RoundedCornerShape(13.dp))
                        .background(ui.bgPanel)
                        .border(1.dp, ui.border, RoundedCornerShape(13.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(ui.accentSoft).bubbleClickable {
                            if (shownFan > 1) applyFan(shownFan - 1)
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("−", color = ui.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("空调风量", color = ui.textSecondary, fontSize = 9.5.sp)
                            Text(
                                text = when {
                                    pendingFan != null -> "请求 ${shownFan}挡"
                                    fanLevel <= 0 -> if (hvacAutoOn) "AUTO" else "未读到挡位"
                                    hvacAutoOn -> "AUTO · ${fanLevel}挡"
                                    else -> "${fanLevel} 挡"
                                },
                                color = if (hvacPowerOn && fanLevel > 0) ui.accent else ui.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        val wPx = size.width.coerceAtLeast(1)
                                        val lv = ((change.position.x / wPx) * 9f).toInt().coerceIn(0, 8) + 1
                                        if (lv != (pendingFan ?: fanLevel)) applyFan(lv)
                                    }
                                },
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            (1..9).forEach { lv ->
                                val active = lv <= shownFan
                                val barH = (6 + lv * 1.7f).dp
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(barH)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                        .background(if (active) ui.accent else ui.bgCard)
                                        .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                        .bubbleClickable { applyFan(lv) }
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(ui.accentSoft).bubbleClickable {
                            if (shownFan < 9) applyFan(shownFan + 1)
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("+", color = ui.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
            val passZoneBox: @Composable (Modifier) -> Unit = { mod ->
                // V15.2.0 副驾温区：2021款星越L 16.0°C(LO) ~ 32.0°C(HI)，支持长按连调 + 丝滑滑动 + 动态温感配色与实时进度条动画
                var passDragAcc by remember { mutableStateOf(0f) }
                var passActiveAnim by remember { mutableStateOf(false) }
                var passPulseTick by remember { mutableStateOf(0) }
                val passScope = rememberCoroutineScope()
                fun stepPass(delta: Float) {
                    hvacSyncOn = false
                    hvacPowerOn = true

                    lastLocalHvacOpMs = System.currentTimeMillis()
                    passTemp = (passTemp + delta).coerceIn(16f, 32f)
                    passPulseTick++
                    onBridge.setHvacTemp(4, passTemp)
                    val label = when {
                        passTemp <= 16.0f -> "LO"
                        passTemp >= 32.0f -> "HI"
                        else -> String.format("%.1f°C", passTemp)
                    }
                    hvacHint = "副驾已调至 $label"
                    CockpitBannerBus.show(hvacHint)
                }
                LaunchedEffect(passPulseTick) {
                    if (passPulseTick > 0) {
                        passActiveAnim = true
                        delay(260L)
                        passActiveAnim = false
                    }
                }
                val passTargetCol = when {
                    passTemp <= 18.0f -> Color(0xFF0EA5E9)
                    passTemp <= 21.5f -> Color(0xFF06B6D4)
                    passTemp <= 25.0f -> ui.accent
                    passTemp <= 28.5f -> Color(0xFFF59E0B)
                    else -> Color(0xFFEF4444)
                }
                val passColor by animateColorAsState(passTargetCol, label = "pass_temp_col")
                val passScale by animateFloatAsState(
                    targetValue = if (passActiveAnim) 1.16f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "pass_temp_scale"
                )
                val passFrac = ((passTemp - 16f) / 16f).coerceIn(0f, 1f)
                val passDisplay = when {
                    passTemp <= 16.0f -> "LO"
                    passTemp >= 32.0f -> "HI"
                    else -> String.format("%.1f°", passTemp)
                }
                Column(
                    modifier = mod
                        .clip(RoundedCornerShape(14.dp))
                        .background(ui.bgPanel)
                        .border(if (passActiveAnim) 1.5.dp else 1.dp, if (passActiveAnim) passColor else ui.border, RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { passActiveAnim = true },
                                onDragEnd = { passDragAcc = 0f; passActiveAnim = false },
                                onDragCancel = { passDragAcc = 0f; passActiveAnim = false }
                            ) { change, dragAmount ->
                                change.consume()
                                passActiveAnim = true
                                val delta = if (kotlin.math.abs(dragAmount.x) >= kotlin.math.abs(dragAmount.y)) dragAmount.x else -dragAmount.y
                                passDragAcc += delta
                                val steps = (passDragAcc / 22f).toInt()
                                if (steps != 0) {
                                    passDragAcc -= steps * 22f
                                    stepPass(steps * 0.5f)
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (passTemp <= 16f) ui.bgCard.copy(alpha = 0.45f) else Color(0xFF0EA5E9).copy(alpha = 0.16f))
                                .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.45f), CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            stepPass(-0.5f)
                                            val job = passScope.launch {
                                                delay(300L)
                                                while (true) {
                                                    passActiveAnim = true
                                                    stepPass(-0.5f)
                                                    delay(105L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            job.cancel()
                                            passActiveAnim = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("−", color = Color(0xFF38BDF8), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (passActiveAnim) "滑动调温中" else "副驾设定",
                                color = if (passActiveAnim) passColor else ui.textSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = if (passActiveAnim) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = passDisplay,
                                color = passColor,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.graphicsLayer { scaleX = passScale; scaleY = passScale }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (passTemp >= 32f) ui.bgCard.copy(alpha = 0.45f) else Color(0xFFEF4444).copy(alpha = 0.16f))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            stepPass(+0.5f)
                                            val job = passScope.launch {
                                                delay(300L)
                                                while (true) {
                                                    passActiveAnim = true
                                                    stepPass(+0.5f)
                                                    delay(105L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            job.cancel()
                                            passActiveAnim = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = Color(0xFFF87171), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                    // 实时温区渐变进度条（16° LO -> 32° HI）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ui.bgCard)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(passFrac.coerceIn(0.05f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(listOf(Color(0xFF0EA5E9), passColor))
                                )
                        )
                    }
                }
            }

            if (isCompact) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    driverZoneBox(Modifier.weight(1f))
                    passZoneBox(Modifier.weight(1f))
                }
                fanZoneBox(Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    driverZoneBox(Modifier.weight(1.1f))
                    fanZoneBox(Modifier.weight(1.4f))
                    passZoneBox(Modifier.weight(1.1f))
                }
            }

            // V14.8.4 全图标化空调快捷按键排（统一汽车矢量图标 + 暗影未激活 / 亮色激活高对比样式）
            var quickPassScreenOn by remember {
                mutableStateOf(
                    run {
                        val v = com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN,
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.ZONE_GLOBAL
                        ) ?: com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN,
                            0
                        )
                        if (v == 0) false else true
                    }
                )
            }
            LaunchedEffect(Unit) {
                while (true) {
                    val v = runCatching {
                        com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN,
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.ZONE_GLOBAL
                        ) ?: com.xingyuel.cockpit.automation.AdvancedVhalBridge.getFunctionValue(
                            com.xingyuel.cockpit.automation.AdvancedVhalBridge.FUNC_PASSENGER_SCREEN,
                            0
                        )
                    }.getOrNull()
                    if (v == 1) quickPassScreenOn = true
                    else if (v == 0) quickPassScreenOn = false
                    kotlinx.coroutines.delay(2500L)
                }
            }
            var quickNightMode by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCompact) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val btnMod = if (isCompact) Modifier else Modifier.weight(1f)
                TactileIconButton(
                    label = if (hvacPowerOn) "空调开" else "空调关",
                    iconType = CarQuickIconType.POWER,
                    active = hvacPowerOn,
                    activeColor = Color(0xFF28A745),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    val next = !hvacPowerOn
                    hvacPowerOn = next
                    if (!next) {
                        hvacAcOn = false
                        hvacAutoOn = false
                    }
                    val (_, msg) = onBridge.setHvacPower(next)
                    hvacHint = msg
                    CockpitBannerBus.show(if (msg.isNotBlank()) msg else if (next) "已开启空调" else "已关闭空调")
                }
                TactileIconButton(
                    label = "A/C",
                    iconType = CarQuickIconType.SNOWFLAKE,
                    active = hvacPowerOn && hvacAcOn,
                    activeColor = Color(0xFF0EA5E9),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    val next = !(hvacPowerOn && hvacAcOn)
                    if (next) hvacPowerOn = true
                    hvacAcOn = next
                    val (_, msg) = onBridge.setHvacExact(CarProperties.HVAC_FUNC_AC, if (next) 1 else 0)
                    hvacHint = msg
                    CockpitBannerBus.show(if (msg.isNotBlank()) msg else if (next) "已开启 A/C 制冷" else "已关闭 A/C 制冷")
                }
                TactileIconButton(
                    label = "AUTO",
                    iconType = CarQuickIconType.AUTO_FAN,
                    active = hvacPowerOn && hvacAutoOn,
                    activeColor = Color(0xFF10B981),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    val next = !(hvacPowerOn && hvacAutoOn)
                    if (next) hvacPowerOn = true
                    hvacAutoOn = next
                    val (_, msg) = onBridge.setHvacExact(CarProperties.HVAC_FUNC_AUTO, if (next) 1 else 0)
                    hvacHint = msg
                    CockpitBannerBus.show(if (msg.isNotBlank()) msg else if (next) "已开启 AUTO 自动空调" else "已关闭 AUTO 自动空调")
                }
                TactileIconButton(
                    label = if (hvacSyncOn) "已同步" else "双区同步",
                    iconType = CarQuickIconType.SYNC,
                    active = hvacSyncOn,
                    activeColor = ui.accent,
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    hvacSyncOn = true
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    passTemp = driverTemp
                    val (_, msg) = onBridge.syncHvacZones(driverTemp)
                    hvacHint = msg
                    CockpitBannerBus.show(if (msg.isNotBlank()) msg else "已开启双区温度同步")
                }
                TactileIconButton(
                    label = "前除雾",
                    iconType = CarQuickIconType.FRONT_DEFROST,
                    active = hvacFrontDefrost,
                    activeColor = Color(0xFFF59E0B),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    val next = !hvacFrontDefrost
                    if (next) hvacPowerOn = true
                    hvacFrontDefrost = next
                    val v = if (next) 1 else 0
                    val ok1 = onBridge.setToggle(CarProperties.HVAC_FUNC_DEFROST_FRONT_MAX, 0, v)
                    val ok2 = onBridge.setToggle(CarProperties.HVAC_FUNC_DEFROST_FRONT, 0, v)
                    hvacHint = if (next) {
                        if (ok1 || ok2) "已开启前风挡除雾" else "前风挡除雾指令已下发"
                    } else {
                        if (ok1 || ok2) "已关闭前风挡除雾" else "前风挡除雾关闭指令已下发"
                    }
                    CockpitBannerBus.show(hvacHint)
                }
                TactileIconButton(
                    label = "后除雾",
                    iconType = CarQuickIconType.REAR_DEFROST,
                    active = snapshot.rearDefrostOn,
                    activeColor = Color(0xFFF59E0B),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod
                ) {
                    lastLocalHvacOpMs = System.currentTimeMillis()
                    val next = !snapshot.rearDefrostOn
                    onBridge.setToggle(CarProperties.DEFROST_REAR, 0, if (next) 1 else 0)
                    onUpdate(snapshot.copy(rearDefrostOn = next))
                    hvacHint = if (next) "已开启后风挡除雾" else "已关闭后风挡除雾"
                    CockpitBannerBus.show(hvacHint)
                }
                // 醒目双态「内循环 / 外循环」图标按钮（内循环琥珀色，外循环清爽蓝）
                val isInner = snapshot.recirculationOn
                val circColor = if (isInner) Color(0xFFF59E0B) else Color(0xFF0284C7)
                Row(
                    modifier = Modifier
                        .then(if (isCompact) Modifier else Modifier.weight(1.22f))
                        .height(42.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(circColor.copy(alpha = 0.96f), circColor.copy(alpha = 0.78f))
                            )
                        )
                        .border(1.3.dp, circColor, RoundedCornerShape(11.dp))
                        .bubbleClickable {
                            lastLocalHvacOpMs = System.currentTimeMillis()
                            val next = !isInner
                            onBridge.setAirCirculation(next)
                            onUpdate(snapshot.copy(recirculationOn = next))
                            hvacHint = if (next) "已切换至内循环（车内回流）" else "已切换至外循环（引入新风）"
                            CockpitBannerBus.show(hvacHint)
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    AirCirculationIcon(
                        inner = isInner,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp, 16.dp)
                    )
                    Text(
                        text = if (isInner) "内循环" else "外循环",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }

            // V15.1.0 小米 SU7 风格自动收起挡位浮条状态（3.2 秒无操作自动收起，与顶部按钮双向同步）
            var floatingSeatTarget by remember { mutableStateOf<String?>(null) }
            var floatingBarToken by remember { mutableStateOf(0) }
            LaunchedEffect(floatingSeatTarget, floatingBarToken) {
                if (floatingSeatTarget != null) {
                    delay(3200L)
                    floatingSeatTarget = null
                }
            }

            // V15.1.0 第二排：常用车控图标快捷栏（已整合副驾加热，1/2/3档渐进色+光点，点击弹出小米风格浮条）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCompact) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val btnMod2 = if (isCompact) Modifier else Modifier.weight(1f)
                val trunkPrefs = remember(context) { context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }
                var trunkOpenDurMs by remember { mutableStateOf(trunkPrefs.getLong("trunk_open_dur_ms", 5200L).coerceIn(2500L, 15000L)) }
                var trunkCloseDurMs by remember { mutableStateOf(trunkPrefs.getLong("trunk_close_dur_ms", 5200L).coerceIn(2500L, 15000L)) }
                var trunkPhase by remember { mutableStateOf(if (snapshot.trunkOpen) "OPEN" else "CLOSED") }
                var trunkProgress by remember { mutableStateOf(if (snapshot.trunkOpen) 1f else 0f) }
                var trunkMoveStartMs by remember { mutableStateOf(0L) }
                var trunkMoveDir by remember { mutableStateOf("") }
                var trunkLastDir by remember { mutableStateOf("OPEN") }
                val trunkMenuState by FloatingCapsuleBus.menuState.collectAsState()
                val trunkScope = rememberCoroutineScope()
                var trunkSimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

                val isParkSafe: () -> Boolean = {
                    val g = snapshot.gear.trim().uppercase()
                    val movingGear = g.startsWith("R") || g.startsWith("D") || g.startsWith("N") || g.startsWith("M") || g.startsWith("S")
                    !movingGear && (snapshot.speedKmh ?: 0) <= 2
                }

                // 实时监听原车 TRUNK_STATE，并在每次完整开/关结束时自动校准记忆耗时
                LaunchedEffect(snapshot.trunkState) {
                    val now = System.currentTimeMillis()
                    when (snapshot.trunkState) {
                        CarProperties.TRUNK_STATE_MOVE_UP, CarProperties.TRUNK_STATE_MOVE_UP_BREAK -> {
                            if (trunkPhase != "OPENING") {
                                trunkPhase = "OPENING"
                                trunkMoveStartMs = now
                                trunkMoveDir = "OPEN"
                            }
                            FloatingCapsuleBus.updateIfOpen { cur ->
                                if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "OPENING", progress = trunkProgress) else cur
                            }
                        }
                        CarProperties.TRUNK_STATE_MOVE_DOWN, CarProperties.TRUNK_STATE_MOVE_DOWN_BREAK -> {
                            if (trunkPhase != "CLOSING") {
                                trunkPhase = "CLOSING"
                                trunkMoveStartMs = now
                                trunkMoveDir = "CLOSE"
                            }
                            FloatingCapsuleBus.updateIfOpen { cur ->
                                if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "CLOSING", progress = trunkProgress) else cur
                            }
                        }
                        CarProperties.TRUNK_STATE_FULL_OPEN -> {
                            if (trunkMoveDir == "OPEN" && trunkMoveStartMs > 0L) {
                                val elapsed = now - trunkMoveStartMs
                                if (elapsed in 2000L..18000L) {
                                    trunkOpenDurMs = elapsed
                                    trunkPrefs.edit().putLong("trunk_open_dur_ms", elapsed).apply()
                                }
                                trunkMoveStartMs = 0L
                                trunkMoveDir = ""
                            }
                            trunkSimJob?.cancel()
                            trunkPhase = "OPEN"
                            trunkProgress = 1f
                            FloatingCapsuleBus.updateIfOpen { cur ->
                                if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "OPEN", progress = 1f) else cur
                            }
                        }
                        CarProperties.TRUNK_STATE_FULL_CLOSE -> {
                            if (trunkMoveDir == "CLOSE" && trunkMoveStartMs > 0L) {
                                val elapsed = now - trunkMoveStartMs
                                if (elapsed in 2000L..18000L) {
                                    trunkCloseDurMs = elapsed
                                    trunkPrefs.edit().putLong("trunk_close_dur_ms", elapsed).apply()
                                }
                                trunkMoveStartMs = 0L
                                trunkMoveDir = ""
                            }
                            trunkSimJob?.cancel()
                            trunkPhase = "CLOSED"
                            trunkProgress = 0f
                            FloatingCapsuleBus.updateIfOpen { cur ->
                                if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "CLOSED", progress = 0f) else cur
                            }
                        }
                        CarProperties.TRUNK_STATE_STOP_DURING_OPEN,
                        CarProperties.TRUNK_STATE_STOP_DURING_CLOSE,
                        CarProperties.TRUNK_STATE_HALF_CLOSE,
                        CarProperties.TRUNK_STATE_STOP_MIN_POSITION -> {
                            trunkSimJob?.cancel()
                            trunkMoveStartMs = 0L
                            trunkMoveDir = ""
                            trunkPhase = "STOPPED"
                            FloatingCapsuleBus.updateIfOpen { cur ->
                                if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "STOPPED", progress = trunkProgress) else cur
                            }
                        }
                    }
                }

                val dispatchTrunkAction: (String) -> Unit = { act ->
                    if (act != "STOP" && !isParkSafe()) {
                        CockpitBannerBus.show("安全提示：请先挂入 P 挡再操作电动后备箱", CockpitBannerTone.INFO)
                    } else {
                        trunkSimJob?.cancel()
                        when (act) {
                            "OPEN" -> {
                                trunkPhase = "OPENING"
                                trunkLastDir = "OPEN"
                                trunkMoveStartMs = System.currentTimeMillis()
                                trunkMoveDir = "OPEN"
                                trunkScope.launch(Dispatchers.IO) {
                                    runCatching { onBridge.setTrunkDirect(CarProperties.TRUNK_OPEN) }
                                }
                                FloatingCapsuleBus.updateIfOpen { cur ->
                                    if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "OPENING", progress = trunkProgress.coerceAtLeast(0.05f)) else cur
                                }
                                val durMs = trunkOpenDurMs.coerceIn(2500L, 15000L)
                                val startP = trunkProgress.coerceIn(0f, 0.92f)
                                val startWall = System.currentTimeMillis()
                                trunkSimJob = trunkScope.launch {
                                    while (trunkPhase == "OPENING") {
                                        val elapsed = System.currentTimeMillis() - startWall
                                        val p = (startP + (1f - startP) * (elapsed.toFloat() / durMs)).coerceIn(0f, 1f)
                                        trunkProgress = p
                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                            if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "OPENING", progress = p) else cur
                                        }
                                        if (p >= 1f) break
                                        delay(140L)
                                    }
                                    if (trunkPhase == "OPENING") {
                                        trunkPhase = "OPEN"
                                        trunkProgress = 1f
                                        onUpdate(snapshot.copy(trunkOpen = true))
                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                            if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "OPEN", progress = 1f) else cur
                                        }
                                    }
                                }
                            }
                            "CLOSE" -> {
                                trunkPhase = "CLOSING"
                                trunkLastDir = "CLOSE"
                                trunkMoveStartMs = System.currentTimeMillis()
                                trunkMoveDir = "CLOSE"
                                trunkScope.launch(Dispatchers.IO) {
                                    runCatching { onBridge.setTrunkDirect(CarProperties.TRUNK_CLOSE) }
                                }
                                FloatingCapsuleBus.updateIfOpen { cur ->
                                    if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "CLOSING", progress = trunkProgress.coerceAtMost(0.95f)) else cur
                                }
                                val durMs = trunkCloseDurMs.coerceIn(2500L, 15000L)
                                val startP = trunkProgress.coerceIn(0.08f, 1f)
                                val startWall = System.currentTimeMillis()
                                trunkSimJob = trunkScope.launch {
                                    while (trunkPhase == "CLOSING") {
                                        val elapsed = System.currentTimeMillis() - startWall
                                        val p = (startP * (1f - elapsed.toFloat() / durMs)).coerceIn(0f, 1f)
                                        trunkProgress = p
                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                            if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "CLOSING", progress = p) else cur
                                        }
                                        if (p <= 0f) break
                                        delay(140L)
                                    }
                                    if (trunkPhase == "CLOSING") {
                                        trunkPhase = "CLOSED"
                                        trunkProgress = 0f
                                        onUpdate(snapshot.copy(trunkOpen = false))
                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                            if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "CLOSED", progress = 0f) else cur
                                        }
                                    }
                                }
                            }
                            else -> {
                                trunkPhase = "STOPPED"
                                trunkMoveStartMs = 0L
                                trunkMoveDir = ""
                                trunkScope.launch(Dispatchers.IO) {
                                    runCatching { onBridge.setTrunkDirect(CarProperties.TRUNK_PAUSE) }
                                }
                                FloatingCapsuleBus.updateIfOpen { cur ->
                                    if (cur is FloatingCapsuleMenu.TrunkControlCapsuleMenu) cur.copy(phase = "STOPPED", progress = trunkProgress) else cur
                                }
                            }
                        }
                    }
                }
                TactileIconButton(
                    label = when (trunkPhase) {
                        "OPENING" -> "打开中"
                        "CLOSING" -> "关闭中"
                        "OPEN" -> "尾门已开"
                        "STOPPED" -> "已急停"
                        else -> "后备箱"
                    },
                    iconType = CarQuickIconType.CAR_TRUNK,
                    active = trunkPhase != "CLOSED",
                    isAltIconState = trunkPhase != "CLOSED",
                    activeColor = when (trunkPhase) {
                        "OPENING" -> Color(0xFF0EA5E9)
                        "CLOSING" -> Color(0xFFF59E0B)
                        "OPEN" -> Color(0xFF10B981)
                        "STOPPED" -> Color(0xFFEF4444)
                        else -> ui.accent
                    },
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod2
                ) {
                    floatingSeatTarget = null
                    val alreadyOpen = trunkMenuState.menu is FloatingCapsuleMenu.TrunkControlCapsuleMenu
                    if (!alreadyOpen) {
                        FloatingCapsuleBus.show(
                            FloatingCapsuleMenu.TrunkControlCapsuleMenu(
                                phase = trunkPhase,
                                progress = trunkProgress,
                                onAction = dispatchTrunkAction
                            )
                        )
                    } else {
                        // 胶囊已弹出状态下再次点下方按钮：按当前状态直接触发开启 / 急停 / 关闭
                        when (trunkPhase) {
                            "OPENING", "CLOSING" -> dispatchTrunkAction("STOP")
                            "OPEN" -> dispatchTrunkAction("CLOSE")
                            "STOPPED" -> dispatchTrunkAction(if (trunkLastDir == "CLOSE") "CLOSE" else "OPEN")
                            else -> dispatchTrunkAction("OPEN")
                        }
                    }
                }
                val autoCfgQuick by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
                val curPassMode = autoCfgQuick.passengerScreenMode
                TactileIconButton(
                    label = when (curPassMode) {
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON -> "副驾屏开"
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF -> "副驾屏关"
                        com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT -> "副驾默认"
                    },
                    iconType = CarQuickIconType.PASSENGER_SCREEN,
                    active = curPassMode != com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF,
                    activeColor = when (curPassMode) {
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON -> Color(0xFFF97316)
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF -> Color(0xFF64748B)
                        com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT -> ui.accent
                    },
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod2
                ) {
                    floatingSeatTarget = null
                    val applyPassMode: (com.xingyuel.cockpit.automation.PassengerScreenMode) -> Unit = { mode ->
                        com.xingyuel.cockpit.automation.AutomationPrefs.update(context) { it.copy(passengerScreenMode = mode) }
                        when (mode) {
                            com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON -> {
                                quickPassScreenOn = true
                                com.xingyuel.cockpit.automation.AdvancedVhalBridge.setPassengerScreen(context, true)
                                hvacHint = "副驾屏：保持常亮（开）"
                            }
                            com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF -> {
                                quickPassScreenOn = false
                                com.xingyuel.cockpit.automation.AdvancedVhalBridge.setPassengerScreen(context, false)
                                hvacHint = "副驾屏：保持关闭（关）"
                            }
                            com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT -> {
                                hvacHint = "副驾屏：原厂默认策略"
                            }
                        }
                    }
                    val nextMode = when (curPassMode) {
                        com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT -> com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON -> com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF
                        com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF -> com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT
                    }
                    applyPassMode(nextMode)
                    FloatingCapsuleBus.show(
                        FloatingCapsuleMenu.PassengerScreenMenu(
                            selectedMode = nextMode,
                            onSelect = applyPassMode
                        )
                    )
                }
                TactileIconButton(
                    label = if (snapshot.wiperServiceOn) "雨刮已竖" else "雨刮维修",
                    iconType = CarQuickIconType.FRONT_DEFROST,
                    active = snapshot.wiperServiceOn,
                    activeColor = Color(0xFF0EA5E9),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod2
                ) {
                    floatingSeatTarget = null
                    FloatingCapsuleBus.show(
                        FloatingCapsuleMenu.WiperServiceCapsuleMenu(
                            active = snapshot.wiperServiceOn,
                            onSetActive = { targetOn ->
                                if (!isParkSafe()) {
                                    CockpitBannerBus.show("安全提示：请先挂入 P 挡再操作雨刮维修模式", CockpitBannerTone.INFO)
                                    return@WiperServiceCapsuleMenu
                                }
                                onBridge.setToggle(
                                    CarProperties.WIPER_SERVICE_POSITION,
                                    CarProperties.AREA_FRONT_WIPER,
                                    if (targetOn) 1 else 0
                                )
                                onUpdate(snapshot.copy(wiperServiceOn = targetOn))
                                FloatingCapsuleBus.updateIfOpen { cur ->
                                    if (cur is FloatingCapsuleMenu.WiperServiceCapsuleMenu) cur.copy(active = targetOn) else cur
                                }
                                hvacHint = if (targetOn) "已开启雨刮维修位" else "已复位关闭雨刮维修"
                                CockpitBannerBus.show(hvacHint)
                            }
                        )
                    )
                }
                TactileIconButton(
                    label = "陡坡缓降",
                    iconType = CarQuickIconType.HDC,
                    active = snapshot.hdcOn,
                    activeColor = Color(0xFF10B981),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    modifier = btnMod2
                ) {
                    floatingSeatTarget = null
                    val next = !snapshot.hdcOn
                    onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (next) 1 else 0)
                    onUpdate(snapshot.copy(hdcOn = next))
                    hvacHint = if (next) "已开启陡坡缓降" else "已关闭陡坡缓降"
                    CockpitBannerBus.show(hvacHint)
                }
                TactileIconButton(
                    label = if (snapshot.driverSeatHeat > 0) "主热 ${snapshot.driverSeatHeat}档" else "主驾加热",
                    iconType = CarQuickIconType.SEAT_HEAT,
                    active = snapshot.driverSeatHeat > 0,
                    activeColor = heatLevelColor(snapshot.driverSeatHeat.coerceAtLeast(1)),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    levelDots = 0,
                    modifier = btnMod2
                ) {
                    val next = (snapshot.driverSeatHeat + 1) % 4
                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, next)
                    val nextVent = if (next > 0 && snapshot.driverSeatVent > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, 0)
                        0
                    } else snapshot.driverSeatVent
                    onUpdate(snapshot.copy(driverSeatHeat = next, driverSeatVent = nextVent))
                    floatingSeatTarget = null
                    hvacHint = if (next == 0) "已关闭主驾座椅加热" else "主驾座椅加热：${next}档"
                    FloatingCapsuleBus.show(
                        FloatingCapsuleMenu.SeatLevelMenu(
                            title = "主驾加热",
                            selectedLevel = next,
                            isHeat = true,
                            onSelect = { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                val nv = if (lv > 0 && snapshot.driverSeatVent > 0) {
                                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, 0)
                                    0
                                } else snapshot.driverSeatVent
                                onUpdate(snapshot.copy(driverSeatHeat = lv, driverSeatVent = nv))
                                hvacHint = if (lv == 0) "已关闭主驾座椅加热" else "主驾座椅加热：${lv}档"
                            }
                        )
                    )
                }
                TactileIconButton(
                    label = if (snapshot.driverSeatVent > 0) "主风 ${snapshot.driverSeatVent}档" else "主驾通风",
                    iconType = CarQuickIconType.SEAT_VENT,
                    active = snapshot.driverSeatVent > 0,
                    activeColor = ventLevelColor(snapshot.driverSeatVent.coerceAtLeast(1)),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    levelDots = 0,
                    modifier = btnMod2
                ) {
                    val next = (snapshot.driverSeatVent + 1) % 4
                    onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, next)
                    val nextHeat = if (next > 0 && snapshot.driverSeatHeat > 0) {
                        onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, 0)
                        0
                    } else snapshot.driverSeatHeat
                    onUpdate(snapshot.copy(driverSeatVent = next, driverSeatHeat = nextHeat))
                    floatingSeatTarget = null
                    hvacHint = if (next == 0) "已关闭主驾座椅通风" else "主驾座椅通风：${next}档"
                    FloatingCapsuleBus.show(
                        FloatingCapsuleMenu.SeatLevelMenu(
                            title = "主驾通风",
                            selectedLevel = next,
                            isHeat = false,
                            onSelect = { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                val nh = if (lv > 0 && snapshot.driverSeatHeat > 0) {
                                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, 0)
                                    0
                                } else snapshot.driverSeatHeat
                                onUpdate(snapshot.copy(driverSeatVent = lv, driverSeatHeat = nh))
                                hvacHint = if (lv == 0) "已关闭主驾座椅通风" else "主驾座椅通风：${lv}档"
                            }
                        )
                    )
                }
                TactileIconButton(
                    label = if (snapshot.passengerSeatHeat > 0) "副热 ${snapshot.passengerSeatHeat}档" else "副驾加热",
                    iconType = CarQuickIconType.SEAT_HEAT,
                    active = snapshot.passengerSeatHeat > 0,
                    activeColor = heatLevelColor(snapshot.passengerSeatHeat.coerceAtLeast(1)),
                    bgInactive = ui.bgPanel,
                    borderInactive = ui.border,
                    textInactive = ui.textPrimary,
                    levelDots = 0,
                    modifier = btnMod2
                ) {
                    val next = (snapshot.passengerSeatHeat + 1) % 4
                    onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, next)
                    onUpdate(snapshot.copy(passengerSeatHeat = next))
                    floatingSeatTarget = null
                    hvacHint = if (next == 0) "已关闭副驾座椅加热" else "副驾座椅加热：${next}档"
                    FloatingCapsuleBus.show(
                        FloatingCapsuleMenu.SeatLevelMenu(
                            title = "副驾加热",
                            selectedLevel = next,
                            isHeat = true,
                            onSelect = { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                                onUpdate(snapshot.copy(passengerSeatHeat = lv))
                                hvacHint = if (lv == 0) "已关闭副驾座椅加热" else "副驾座椅加热：${lv}档"
                            }
                        )
                    )
                }
            }

        }

        // V15.92 主/副驾座椅可视化建模与副驾四轴电动调节
        DualSeatModelingSection(
            driverHeat = snapshot.driverSeatHeat,
            driverVent = snapshot.driverSeatVent,
            passHeat = snapshot.passengerSeatHeat,
            passVent = snapshot.passengerSeatVent,
            onSetDriverHeat = { lv ->
                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                onUpdate(snapshot.copy(driverSeatHeat = lv))
            },
            onSetDriverVent = { lv ->
                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                onUpdate(snapshot.copy(driverSeatVent = lv))
            },
            onSetPassHeat = { lv ->
                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                onUpdate(snapshot.copy(passengerSeatHeat = lv))
            },
            onSetPassVent = { lv ->
                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_PASSENGER, lv)
                onUpdate(snapshot.copy(passengerSeatVent = lv))
            },
            onRecallDriverMemory = { idx ->
                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, idx)
                CockpitBannerBus.show(
                    if (ok) "主驾座椅记忆：已切换至位置 ${idx + 1}" else "主驾座椅记忆：位置 ${idx + 1} 未响应（请确认在 P 挡）"
                )
            },
            bgPanel = ui.bgPanel,
            bgCard = ui.bgCard,
            border = ui.border,
            textPrimary = ui.textPrimary,
            textSecondary = ui.textSecondary,
            accent = ui.accent
        )


        // 10 张精简实车控制卡片，每行 2 张，全部支持长按自由拖动互换顺序
        cardOrder.chunked(2).forEachIndexed { rowIdx, pair ->
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEachIndexed { colIdx, cardId ->
                    val globalIdx = rowIdx * 2 + colIdx
                    val isDragging = dragIdx == globalIdx
                    val isHovered = hoverIdx == globalIdx && dragIdx != globalIdx
                    var dragOffset by remember(cardId) { mutableStateOf(Offset.Zero) }
                    var myCenter by remember(cardId) { mutableStateOf(Offset.Zero) }
                    val dragScale by animateFloatAsState(
                        targetValue = if (isDragging) 1.03f else if (isHovered) 0.97f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        label = "ctrl_drag_scale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .zIndex(if (isDragging) 12f else 0f)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                val rect = Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
                                myCenter = rect.center
                                cardBounds[globalIdx] = rect
                            }
                            .graphicsLayer {
                                translationX = if (isDragging) dragOffset.x else 0f
                                translationY = if (isDragging) dragOffset.y else 0f
                                scaleX = dragScale
                                scaleY = dragScale
                            }
                            .then(
                                when {
                                    isDragging -> Modifier.border(2.dp, ui.accent, RoundedCornerShape(14.dp))
                                    isHovered -> Modifier.border(2.dp, ui.accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                    else -> Modifier
                                }
                            )
                            .then(
                                if (!dragLocked) {
                                    Modifier.pointerInput(globalIdx, cardOrder, dragLocked) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                dragIdx = globalIdx
                                                hoverIdx = -1
                                                dragOffset = Offset.Zero
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragOffset += amount
                                                val curCenter = myCenter + dragOffset
                                                hoverIdx = cardBounds.entries.firstOrNull { (otherIdx, rect) ->
                                                    otherIdx != globalIdx && rect.contains(curCenter)
                                                }?.key ?: -1
                                            },
                                            onDragEnd = {
                                                if (hoverIdx in cardOrder.indices && hoverIdx != globalIdx) {
                                                    onSwapCards(globalIdx, hoverIdx)
                                                }
                                                dragIdx = -1
                                                hoverIdx = -1
                                                dragOffset = Offset.Zero
                                            },
                                            onDragCancel = {
                                                dragIdx = -1
                                                hoverIdx = -1
                                                dragOffset = Offset.Zero
                                            }
                                        )
                                    }
                                } else Modifier
                            )
                    ) {
                        when (cardId) {
                            "driver_heat" -> MultiLevelCard(
                                title = "主驾座椅加热",
                                options = listOf("关", "1档", "2档", "3档"),
                                selectedIndex = snapshot.driverSeatHeat,
                                levelColorProvider = ::heatLevelColor,
                                hasOffIndexZero = true,
                                ui = ui,
                                modifier = Modifier.fillMaxWidth()
                            ) { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                                onUpdate(snapshot.copy(driverSeatHeat = lv))
                            }
                            "pass_heat" -> MultiLevelCard(
                                title = "副驾座椅加热",
                                options = listOf("关", "1档", "2档", "3档"),
                                selectedIndex = snapshot.passengerSeatHeat,
                                levelColorProvider = ::heatLevelColor,
                                hasOffIndexZero = true,
                                ui = ui,
                                modifier = Modifier.fillMaxWidth()
                            ) { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                                onUpdate(snapshot.copy(passengerSeatHeat = lv))
                            }
                            "driver_vent" -> MultiLevelCard(
                                title = "主驾座椅通风",
                                options = listOf("关", "1档", "2档", "3档"),
                                selectedIndex = snapshot.driverSeatVent,
                                levelColorProvider = ::ventLevelColor,
                                hasOffIndexZero = true,
                                ui = ui,
                                modifier = Modifier.fillMaxWidth()
                            ) { lv ->
                                onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                                onUpdate(snapshot.copy(driverSeatVent = lv))
                            }
                            "driver_mem" -> MultiLevelCard(
                                title = "主驾座椅记忆 · 仅P挡有效",
                                options = listOf("记忆 1", "记忆 2"),
                                selectedIndex = snapshot.driverSeatMemory,
                                levelColorProvider = { ui.accent },
                                hasOffIndexZero = false,
                                ui = ui,
                                modifier = Modifier.fillMaxWidth()
                            ) { idx ->
                                val ok = onBridge.setSeatMemory(CarProperties.AREA_SEAT_DRIVER, idx)
                                if (ok) {
                                    onUpdate(snapshot.copy(driverSeatMemory = idx))
                                    CockpitBannerBus.show("主驾座椅记忆：已切换至位置 ${idx + 1}")
                                } else {
                                    CockpitBannerBus.show("主驾座椅记忆：未响应（需在 P 挡且连接实车）")
                                }
                            }
                            "hdc" -> ControlTile(
                                title = "陡坡缓降",
                                state = if (snapshot.hdcOn) "已开启" else "已关闭",
                                active = snapshot.hdcOn,
                                ui = ui,
                                modifier = Modifier.fillMaxWidth().height(68.dp)
                            ) {
                                val n = !snapshot.hdcOn
                                onBridge.setToggle(CarProperties.HDC_SWITCH, 0, if (n) 1 else 0)
                                onUpdate(snapshot.copy(hdcOn = n))
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }


        // V15.92 智能辅助三合一（红绿灯语音播报 + 方向盘转角 360 + 多功能旋钮接管）
        SmartDrivingAssistSection(
            bgPanel = ui.bgPanel,
            bgCard = ui.bgCard,
            border = ui.border,
            textPrimary = ui.textPrimary,
            textSecondary = ui.textSecondary,
            accent = ui.accent
        )
    }

    // V14.9.0 车模点击渐显复用控制浮层（纯应用内 Compose 浮层，无 Dialog，关闭即零开销释放）
    AnimatedVisibility(
        visible = activeZonePopup != CarZonePopup.NONE,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.95f),
        modifier = Modifier.fillMaxSize().zIndex(30f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .noRippleClickable { activeZonePopup = CarZonePopup.NONE },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.2.dp, ui.accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .noRippleClickable {}
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (activeZonePopup) {
                            CarZonePopup.SEAT -> "座椅温控与记忆（复用面板）"
                            CarZonePopup.TRUNK -> "电动后备箱控制（复用面板）"
                            CarZonePopup.AUTOMATION -> "车控就近快捷联动（与系统设置同步）"
                            CarZonePopup.NONE -> ""
                        },
                        color = ui.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ui.bgCard)
                            .border(1.dp, ui.border, RoundedCornerShape(50))
                            .bubbleClickable { activeZonePopup = CarZonePopup.NONE }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("收起", color = ui.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                when (activeZonePopup) {
                    CarZonePopup.SEAT -> {
                        MultiLevelCard(
                            title = "主驾座椅加热",
                            options = listOf("关", "1档", "2档", "3档"),
                            selectedIndex = snapshot.driverSeatHeat,
                            levelColorProvider = ::heatLevelColor,
                            hasOffIndexZero = true,
                            ui = ui,
                            modifier = Modifier.fillMaxWidth()
                        ) { lv ->
                            onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_DRIVER, lv)
                            onUpdate(snapshot.copy(driverSeatHeat = lv))
                        }
                        MultiLevelCard(
                            title = "主驾座椅通风",
                            options = listOf("关", "1档", "2档", "3档"),
                            selectedIndex = snapshot.driverSeatVent,
                            levelColorProvider = ::ventLevelColor,
                            hasOffIndexZero = true,
                            ui = ui,
                            modifier = Modifier.fillMaxWidth()
                        ) { lv ->
                            onBridge.setSeatLevel(CarProperties.SEAT_VENTILATION, CarProperties.AREA_SEAT_DRIVER, lv)
                            onUpdate(snapshot.copy(driverSeatVent = lv))
                        }
                        MultiLevelCard(
                            title = "副驾座椅加热",
                            options = listOf("关", "1档", "2档", "3档"),
                            selectedIndex = snapshot.passengerSeatHeat,
                            levelColorProvider = ::heatLevelColor,
                            hasOffIndexZero = true,
                            ui = ui,
                            modifier = Modifier.fillMaxWidth()
                        ) { lv ->
                            onBridge.setSeatLevel(CarProperties.SEAT_HEATING, CarProperties.AREA_SEAT_PASSENGER, lv)
                            onUpdate(snapshot.copy(passengerSeatHeat = lv))
                        }
                    }
                    CarZonePopup.TRUNK -> {
                        ActionGroupCard(
                            title = "电动后备箱 · 快捷控制",
                            subtitle = if (snapshot.trunkOpen) "已开启" else "已关闭",
                            buttons = listOf(
                                Triple("打开", ui.accent, CarProperties.TRUNK_OPEN),
                                Triple("急停", ui.danger, CarProperties.TRUNK_PAUSE),
                                Triple("关闭", Color(0xFF64748B), CarProperties.TRUNK_CLOSE)
                            ),
                            ui = ui,
                            modifier = Modifier.fillMaxWidth()
                        ) { label, cmd ->
                            activeZonePopup = CarZonePopup.NONE
                            val ok = onBridge.setTrunkDirect(cmd)
                            CockpitBannerBus.show(
                                if (ok) "电动后备箱：已发送「$label」指令" else "电动后备箱：「$label」未响应（请确认在P挡）"
                            )
                        }
                    }
                    CarZonePopup.AUTOMATION -> {
                        SettingsSwitchRow(
                            title = "P 挡挂入 D 挡自动开 360",
                            subtitle = "起步出库自动开启全景影像",
                            checked = autoCfg.pdAuto360Enabled,
                            accent = ui.accent, bgCard = ui.bgCard, border = ui.border,
                            textPrimary = ui.textPrimary, textSecondary = ui.textSecondary
                        ) {
                            com.xingyuel.cockpit.automation.AutomationPrefs.update(context) { it.copy(pdAuto360Enabled = !it.pdAuto360Enabled) }
                            com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(context)
                        }
                        SettingsSwitchRow(
                            title = "自动昼夜切换",
                            subtitle = "根据环境光感/近光灯自动同步中控与本应用昼夜",
                            checked = autoCfg.dayNightEnabled,
                            accent = ui.accent, bgCard = ui.bgCard, border = ui.border,
                            textPrimary = ui.textPrimary, textSecondary = ui.textSecondary
                        ) {
                            com.xingyuel.cockpit.automation.AutomationPrefs.update(context) { it.copy(dayNightEnabled = !it.dayNightEnabled) }
                            com.xingyuel.cockpit.automation.AutomationEngine.syncSubServices(context)
                        }
                        SettingsSwitchRow(
                            title = "2021款仪表防遮挡排版",
                            subtitle = "避开原厂 QNX 底部黑边与右侧档位栏",
                            checked = autoCfg.clusterAntiOcclusion2021,
                            accent = ui.accent, bgCard = ui.bgCard, border = ui.border,
                            textPrimary = ui.textPrimary, textSecondary = ui.textSecondary
                        ) {
                            com.xingyuel.cockpit.automation.AutomationPrefs.update(context) { it.copy(clusterAntiOcclusion2021 = !it.clusterAntiOcclusion2021) }
                        }
                    }
                    CarZonePopup.NONE -> Unit
                }
            }
        }
    }
    }
}

/** 大卡片内嵌多档位直选胶囊小按钮（渐进色阶 + “关”状态清晰点亮 + 气泡回弹） */
@Composable
private fun MultiLevelCard(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    levelColorProvider: (Int) -> Color,
    hasOffIndexZero: Boolean,
    ui: UiPalette,
    modifier: Modifier,
    onSelect: (Int) -> Unit
) {
    val isActive = if (hasOffIndexZero) selectedIndex > 0 else true
    val curColor = if (isActive) levelColorProvider(selectedIndex) else Color(0xFF475569)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive && hasOffIndexZero) curColor.copy(alpha = 0.09f) else ui.bgCard)
            .border(1.dp, if (isActive && hasOffIndexZero) curColor.copy(alpha = 0.5f) else ui.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                options.getOrElse(selectedIndex) { "" },
                color = if (isActive) curColor else ui.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { idx, label ->
                val sel = idx == selectedIndex
                val pillColor = when {
                    sel && hasOffIndexZero && idx == 0 -> Color(0xFF475569) // “关”状态明确点亮深石板灰底白字
                    sel -> levelColorProvider(idx)
                    else -> ui.bgPanel
                }
                val fg = if (sel) Color.White else ui.textSecondary
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(31.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(pillColor)
                        .border(1.dp, if (sel) Color.Transparent else ui.border, RoundedCornerShape(9.dp))
                        .bubbleClickable { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = fg, fontSize = 11.sp, fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ActionGroupCard(
    title: String,
    subtitle: String,
    buttons: List<Triple<String, Color, Int>>,
    ui: UiPalette,
    modifier: Modifier,
    onAction: (String, Int) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ui.bgCard)
            .border(1.dp, ui.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = ui.textSecondary, fontSize = 11.sp)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            buttons.forEach { (label, tint, cmd) ->
                val isStop = label == "急停"
                val isOpen = label == "打开" || label == "竖起维修"
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isStop -> tint.copy(alpha = 0.12f)
                                isOpen -> ui.accent.copy(alpha = 0.12f)
                                else -> ui.bgPanel
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isStop -> tint.copy(alpha = 0.35f)
                                isOpen -> ui.accent.copy(alpha = 0.30f)
                                else -> ui.border
                            },
                            RoundedCornerShape(10.dp)
                        )
                        .bubbleClickable { onAction(label, cmd) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = when {
                            isStop -> tint
                            isOpen -> ui.accent
                            else -> ui.textPrimary
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundSettingsScreen(
    soundManager: CustomSoundManager,
    masterOn: Boolean,
    useNavChannel: Boolean,
    version: Int,
    onToggleMaster: () -> Unit,
    onSetNavChannel: (Boolean) -> Unit,
    onToggleEvent: (SoundEvent) -> Unit,
    onPreviewEvent: (SoundEvent) -> Unit,
    doorAlertSec: Int,
    onDoorAlertSecChange: (Int) -> Unit,
    lanRunning: Boolean,
    lanUrl: String,
    onToggleLanServer: () -> Unit,
    ui: UiPalette
) {
    val refreshKey = version
    var fileCacheTick by remember { mutableStateOf(0) }
    LaunchedEffect(refreshKey) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            soundManager.refreshFileCache()
        }
        fileCacheTick++
    }
    val _cacheTick = fileCacheTick
    var selectedCategory by remember { mutableStateOf(SoundEvent.CATEGORIES.first()) }
    val filteredEvents = remember(selectedCategory) {
        SoundEvent.values().filter { it.category == selectedCategory }
    }
    val isCompact = LocalCompactLayout.current
    val leftSoundPanel: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .then(if (isCompact) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("自定义提示音", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    SmallToggle(if (masterOn) "总开" else "总关", masterOn, ui, Modifier.width(64.dp), onToggleMaster)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(ui.bgCard)
                        .border(1.dp, ui.border, RoundedCornerShape(50))
                        .horizontalScroll(rememberScrollState())
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SoundEvent.CATEGORIES.forEach { cat ->
                        val active = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) ui.accent else Color.Transparent)
                                .bubbleClickable { selectedCategory = cat }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                cat,
                                color = if (active) Color.White else ui.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            filteredEvents.chunked(if (isCompact) 1 else 2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { ev ->
                        val enabled = soundManager.isEventEnabled(ev)
                        val custom = remember(ev, _cacheTick) { soundManager.findCustomFile(ev) }
                        val active = enabled && masterOn
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) ui.bgCard else ui.bgCard.copy(alpha = 0.55f))
                                .border(1.dp, if (active) ui.accent.copy(alpha = 0.5f) else ui.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (active) ui.accent else ui.border),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        ev.badge,
                                        color = if (active) Color.White else ui.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        ev.label,
                                        color = if (active) ui.textPrimary else ui.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        if (custom != null) "自定义" else "内置语音",
                                        color = if (custom != null) ui.accent else ui.textSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(ui.accentSoft)
                                        .bubbleClickable { onPreviewEvent(ev) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("▶", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (enabled) ui.accent else ui.bgPanel)
                                        .border(1.dp, if (enabled) ui.accent else ui.border, CircleShape)
                                        .bubbleClickable { onToggleEvent(ev) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (enabled) "开" else "关",
                                        color = if (enabled) Color.White else ui.textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    if (!isCompact && pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

    }
    val rightSoundPanel: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(18.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                .then(if (isCompact) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("音频通道设置", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallToggle("导航通道（混音）", useNavChannel, ui, Modifier.weight(1f)) { onSetNavChannel(true) }
                SmallToggle("媒体通道", !useNavChannel, ui, Modifier.weight(1f)) { onSetNavChannel(false) }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.bgCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("自定义音效说明", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("已内置全部 26 条分类语音，点击顶部标签切换分类，点「▶」即可试听。", color = ui.textSecondary, fontSize = 11.sp)
                Text("如需替换为自己的语音，把同名 mp3 / wav 放进车机：", color = ui.textSecondary, fontSize = 11.sp)
                Text(soundManager.soundDirDisplay(), color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("换挡：D / N / R / P / M / start；门控：door_open / door_close / door_alert 等", color = ui.textSecondary, fontSize = 10.sp)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.bgCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("车门未关定时提醒", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("${doorAlertSec} 秒后提醒", color = ui.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = doorAlertSec.toFloat(),
                    onValueChange = { onDoorAlertSecChange(it.toInt().coerceIn(5, 15)) },
                    valueRange = 5f..15f,
                    steps = 9
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.bgCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("手机局域网直传自定义音效（免插 U 盘）", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (lanRunning) "手机浏览器打开：$lanUrl" else "开启后手机连同一 WiFi/热点即可传 MP3",
                    color = if (lanRunning) ui.accent else ui.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                SmallToggle(
                    label = if (lanRunning) "关闭局域网快传" else "开启局域网快传 (:8899)",
                    active = lanRunning,
                    ui = ui,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onToggleLanServer
                )
            }
        }
    }
    if (isCompact) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            leftSoundPanel(Modifier.fillMaxWidth())
            rightSoundPanel(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            leftSoundPanel(Modifier.weight(1.38f).fillMaxHeight())
            rightSoundPanel(Modifier.weight(0.85f).fillMaxHeight())
        }
    }
}

@Composable
private fun ToolsScreen(
    palette: CockpitPalette,
    adbConnected: Boolean,
    adbStatusText: String,
    onConnectAdb: () -> Unit,
    onRunAdbAction: (String, suspend () -> Boolean) -> Unit,
    adbClient: LocalAdbClient,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    eyeCare: Boolean,
    onToggleEyeCare: () -> Unit,
    floatingBallOn: Boolean,
    onToggleFloatingBall: () -> Unit,
    autoWakeEnabled: Boolean,
    onToggleAutoWake: () -> Unit,
    autoStart: Boolean,
    onToggleAutoStart: () -> Unit,
    skipIfRunning: Boolean,
    onToggleSkipRunning: () -> Unit,
    autoStartPkgs: Set<String>,
    onToggleAutoStartPkg: (String) -> Unit,
    onTestAutoStart: () -> Unit,
    onOpenAutoStartOverlay: () -> Unit = {},
    autoWifiOn: Boolean = false,
    onToggleAutoWifi: () -> Unit = {},
    amapAutoDayNight: Boolean = false,
    onToggleAmapAutoDayNight: () -> Unit = {},
    sysDarkModeKeep: Boolean = false,
    onToggleSysDarkModeKeep: () -> Unit = {},
    floatingTrafficLight: Boolean = false,
    onToggleFloatingTrafficLight: () -> Unit = {},
    autoEcoOn: Boolean = false,
    onToggleAutoEco: () -> Unit = {},
    autoSunshadeOn: Boolean = false,
    onToggleAutoSunshade: () -> Unit = {},
    passSeatWelcome: Boolean = false,
    onTogglePassSeatWelcome: () -> Unit = {},
    hideClusterMediaNav: Boolean = false,
    onToggleHideClusterMediaNav: () -> Unit = {},
    onClearMaintReminder: () -> Unit = {},
    onOpenSystemIntent: (String) -> Unit,
    onAdbWhitelist: () -> Unit,
    onResetHomeLayout: () -> Unit,
    wheelVersion: Int,
    a11yEnabled: Boolean,
    onToggleThirdPartyMedia: (Boolean) -> Unit,
    onStartWheelLearning: () -> Unit,
    onStopWheelLearning: () -> Unit,
    onBindWheelCode: (String, Int) -> Unit,
    onClearWheelCode: (String) -> Unit,
    onSelectWheelAction: (String, String, SteeringWheelAction) -> Unit,
    obdStatus: String,
    obdConnected: Boolean,
    btDevices: List<PairedBtDevice>,
    onScanBt: () -> Unit,
    onConnectObd: (String, String) -> Unit,
    onOpenPermissionCenter: () -> Unit = {},
    onRecoverCluster: () -> Unit = {},
    simDriving: Boolean = false,
    onToggleSimDriving: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    onOpenUnifiedProbe: () -> Unit = {},
    interfaceCenterContent: @Composable () -> Unit = {},
    onProbeSensors: () -> Unit = {},
    onDisconnectObd: () -> Unit,
    installedApps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
    ui: UiPalette
) {
    val context = LocalContext.current
    val wheelTick = wheelVersion
    val isCompact = LocalCompactLayout.current
    var toolsSubTab by remember { mutableStateOf(0) }

    val autoCfg by AutomationPrefs.config.collectAsState()
    var permExpanded by remember { mutableStateOf(false) }
    val settingsUiPrefs = remember { context.getSharedPreferences("binz_settings_ui", android.content.Context.MODE_PRIVATE) }
    var advancedExpanded by remember { mutableStateOf(settingsUiPrefs.getBoolean("more_adv_expanded", false)) }
    var adbConnectingTick by remember { mutableStateOf(0) }
    LaunchedEffect(adbConnected) {
        if (adbConnected && adbConnectingTick > 0) adbConnectingTick = 0
    }
    LaunchedEffect(adbConnectingTick) {
        if (adbConnectingTick > 0) {
            kotlinx.coroutines.delay(2600L)
            adbConnectingTick = 0
        }
    }
    val adbBtnState = when {
        adbConnectingTick > 0 && !adbConnected -> AsyncBtnState.LOADING
        adbConnected -> AsyncBtnState.SUCCESS
        else -> AsyncBtnState.IDLE
    }
    val canDrawOverlaysNow = remember(toolsSubTab, permExpanded) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else true
    }
    val permissionsReady = a11yEnabled && canDrawOverlaysNow

    val leftColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 首次使用 · 3 步搞定上车体验
            SettingsGroupCard(
                badge = "3步",
                badgeColor = ui.accent,
                title = "首次使用 · 3 步搞定上车体验",
                subtitle = "按顺序点亮即可，不用折腾复杂参数",
                bgPanel = ui.bgPanel,
                border = ui.border,
                textPrimary = ui.textPrimary,
                textSecondary = ui.textSecondary
            ) {
                // 第 1 步：开权限（单行状态条 + 可折叠展开细节）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ui.bgCard)
                        .border(1.dp, if (permissionsReady) Color(0xFF28A745).copy(alpha = 0.45f) else ui.border, RoundedCornerShape(12.dp))
                        .animateContentSize(animationSpec = CockpitMotion.expandSpec())
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bubbleClickable { permExpanded = !permExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("第 1 步：开权限", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                if (permissionsReady) "✅ 悬浮窗与无障碍已就绪（点此展开单项）" else "未完全开启，点我一键引导授权",
                                color = if (permissionsReady) Color(0xFF28A745) else Color(0xFFFF9500),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (permissionsReady) Color(0x1E28A745) else ui.accent)
                                .bubbleClickable {
                                    if (permissionsReady) permExpanded = !permExpanded else onOpenPermissionCenter()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                if (permissionsReady) (if (permExpanded) "收起 ▴" else "已就绪 ▾") else "一键引导",
                                color = if (permissionsReady) Color(0xFF28A745) else Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (permExpanded) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallToggle("权限检查中心", false, ui, Modifier.weight(1f), onOpenPermissionCenter)
                            SmallToggle("加防杀白名单", false, ui, Modifier.weight(1f), onAdbWhitelist)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallToggle("悬浮窗权限", canDrawOverlaysNow, ui, Modifier.weight(1f)) { onOpenSystemIntent("overlay") }
                            SmallToggle("设为默认桌面", false, ui, Modifier.weight(1f)) { onOpenSystemIntent("launcher") }
                        }
                    }
                }

                // 第 2 步：连车机通道（大白话 + StatusPillButton）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ui.bgCard)
                        .border(1.dp, if (adbConnected) Color(0xFF28A745).copy(alpha = 0.45f) else ui.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("第 2 步：连车机通道", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (adbConnected) "已连接 · 可自动开关 WiFi、改深色模式与静默更新" else "连接后才能自动开关 WiFi、改深色模式、静默更新",
                            color = ui.textSecondary,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPillButton(
                        text = "立即连接",
                        state = adbBtnState,
                        loadingText = "连接中…",
                        successText = "✓ 已连接",
                        accent = ui.accent,
                        bgCard = ui.bgPanel,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        filled = !adbConnected
                    ) {
                        adbConnectingTick++
                        onConnectAdb()
                    }
                }

                // 第 3 步：上车自动做什么（统一收口自启、WiFi、音乐续播、蓝牙）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ui.bgCard.copy(alpha = 0.6f))
                        .border(1.dp, ui.border, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("第 3 步：上车自动做什么", color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    SettingsSwitchRow(
                        title = "通电自动回到桌面看板",
                        subtitle = "车机通电唤醒本助手，熄火自动待机",
                        checked = autoWakeEnabled,
                        accent = ui.accent,
                        bgCard = ui.bgPanel,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleAutoWake
                    )
                    SettingsSwitchRow(
                        title = "自动打开常用软件队列",
                        subtitle = "按顺序静默打开高德、音乐等已选应用",
                        checked = autoStart,
                        accent = ui.accent,
                        bgCard = ui.bgPanel,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleAutoStart
                    )
                    SettingsActionRow(
                        title = "自启应用清单",
                        subtitle = "已选 ${autoStartPkgs.size} 个软件 · 点此弹窗勾选",
                        actionLabel = "选择 (${autoStartPkgs.size})",
                        accent = ui.accent,
                        bgCard = ui.bgPanel,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        highlightAction = true,
                        onClick = onOpenAutoStartOverlay
                    )
                    SettingsSwitchRow(
                        title = "已运行软件自动跳过",
                        subtitle = "避免打断正在后台播放的导航或音乐",
                        checked = skipIfRunning,
                        accent = ui.accent,
                        bgCard = ui.bgPanel,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleSkipRunning
                    )
                }
            }
        }
    }

    val rightColumn: @Composable (Modifier) -> Unit = { mod ->
        val prefs = remember { context.getSharedPreferences("xingyuel_cockpit", Context.MODE_PRIVATE) }
        var ballAlphaState by remember { mutableFloatStateOf(prefs.getFloat("smart_ball_alpha", 0.78f)) }
        val allBallOpts = remember { listOf("回桌面", "360全景", "静音", "日夜", "座椅/空调", "回Binz", "AI语音", "播放/暂停") }
        var selectedBallActs by remember {
            val saved = prefs.getString("smart_ball_actions", "") ?: ""
            val initList = if (saved.isNotBlank()) saved.split(",").filter { it.isNotBlank() }
            else listOf("回桌面", "360全景", "静音", "日夜", "座椅/空调", "回Binz")
            mutableStateOf(initList)
        }

        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 智能悬浮球（红绿灯读秒二合一）
            SettingsGroupCard(
                badge = "球",
                badgeColor = ui.accent,
                title = "智能悬浮球（红绿灯读秒二合一）",
                subtitle = "平时半透明贴边，遇红绿灯自动变形读秒，点击展开快捷控车与音量亮度",
                bgPanel = ui.bgPanel,
                border = ui.border,
                textPrimary = ui.textPrimary,
                textSecondary = ui.textSecondary
            ) {
                SettingsSwitchRow(
                    title = "开启智能悬浮球",
                    subtitle = "约 46dp 贴边圆球，支持拖动吸附左右两侧",
                    checked = floatingBallOn,
                    accent = ui.accent,
                    bgCard = ui.bgCard,
                    border = ui.border,
                    textPrimary = ui.textPrimary,
                    textSecondary = ui.textSecondary,
                    onToggle = onToggleFloatingBall
                )
                SettingsSwitchRow(
                    title = "遇红绿灯自动变形读秒",
                    subtitle = "导航路口有倒计时时自动展开红/黄/绿竖胶囊",
                    checked = floatingTrafficLight,
                    accent = ui.accent,
                    bgCard = ui.bgCard,
                    border = ui.border,
                    textPrimary = ui.textPrimary,
                    textSecondary = ui.textSecondary
                ) {
                    FloatingBallActions.trafficLightEnabled = !floatingTrafficLight
                    onToggleFloatingTrafficLight()
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ui.bgCard)
                        .border(1.dp, ui.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("平时收起透明度", color = ui.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Text("${(ballAlphaState * 100).toInt()}%", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Slider(
                        value = ballAlphaState,
                        onValueChange = { v ->
                            val clamped = v.coerceIn(0.35f, 1.0f)
                            ballAlphaState = clamped
                            FloatingBallActions.ballAlpha = clamped
                            prefs.edit().putFloat("smart_ball_alpha", clamped).apply()
                        },
                        valueRange = 0.35f..1.0f
                    )
                }
                Text("自定义展开快捷项（建议选 6 项）：", color = ui.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                allBallOpts.chunked(4).forEach { rowOpts ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowOpts.forEach { opt ->
                            val isSel = opt in selectedBallActs
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isSel) ui.accent else ui.bgCard)
                                    .border(1.dp, if (isSel) ui.accent else ui.border, RoundedCornerShape(999.dp))
                                    .bubbleClickable {
                                        val next = if (isSel && selectedBallActs.size > 1) {
                                            selectedBallActs - opt
                                        } else if (!isSel) {
                                            selectedBallActs + opt
                                        } else selectedBallActs
                                        selectedBallActs = next
                                        FloatingBallActions.quickActions = next
                                        prefs.edit().putString("smart_ball_actions", next.joinToString(",")).apply()
                                    }
                                    .padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    opt,
                                    color = if (isSel) Color.White else ui.textPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 更多高级功能（老玩家展开）默认折叠
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(18.dp))
                    .animateContentSize(animationSpec = CockpitMotion.expandSpec())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bubbleClickable {
                            advancedExpanded = !advancedExpanded
                            settingsUiPrefs.edit().putBoolean("more_adv_expanded", advancedExpanded).apply()
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF00B8D4).copy(alpha = 0.18f))
                                .border(1.dp, Color(0xFF00B8D4).copy(alpha = 0.38f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("高", color = Color(0xFF00B8D4), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("更多高级功能（老玩家展开）", color = ui.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            Text("状态栏隐藏、原厂工程模式、仪表防遮挡与日志工具", color = ui.textSecondary, fontSize = 10.sp)
                        }
                    }
                    Text(if (advancedExpanded) "▴" else "▾", color = ui.textSecondary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                if (advancedExpanded) {
                    SettingsSwitchRow(
                        title = "沉浸式隐藏顶部状态栏",
                        subtitle = "需连接车机通道后生效",
                        checked = autoCfg.immersiveHideStatusBar,
                        accent = Color(0xFF00B8D4),
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary
                    ) {
                        AutomationPrefs.update(context) { it.copy(immersiveHideStatusBar = !it.immersiveHideStatusBar) }
                        AutomationEngine.syncSubServices(context)
                    }
                    SettingsSwitchRow(
                        title = "保持车机系统深色主题",
                        subtitle = "防止重启后原厂系统自动恢复浅色",
                        checked = sysDarkModeKeep,
                        accent = Color(0xFF5E5CE6),
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleSysDarkModeKeep
                    )
                    SettingsSwitchRow(
                        title = "隐藏原厂仪表媒体及导航（待探测）",
                        subtitle = "避免自定义仪表主题被原厂信息卡片遮挡",
                        checked = hideClusterMediaNav,
                        accent = Color(0xFF5E5CE6),
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleHideClusterMediaNav
                    )
                    SettingsSwitchRow(
                        title = "点火自动智能省油（待探测）",
                        subtitle = "预留开关，实车抓取驾驶模式信号后生效",
                        checked = autoEcoOn,
                        accent = Color(0xFF5E5CE6),
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleAutoEco
                    )
                    SettingsSwitchRow(
                        title = "点火自动开启遮阳帘（待探测）",
                        subtitle = "预留开关，实车抓取遮阳帘接口后生效",
                        checked = autoSunshadeOn,
                        accent = Color(0xFF5E5CE6),
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        onToggle = onToggleAutoSunshade
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallToggle("修 WiFi 叹号", false, ui, Modifier.weight(1f)) { onRunAdbAction("修复 WiFi 联网检测") { adbClient.fixWifiCaptivePortal(true) } }
                        SmallToggle("关系统更新", false, ui, Modifier.weight(1f)) { onRunAdbAction("禁用系统 OTA 更新") { adbClient.setOtaEnabled(false) } }
                        SmallToggle("开系统更新", false, ui, Modifier.weight(1f)) { onRunAdbAction("恢复系统 OTA 更新") { adbClient.setOtaEnabled(true) } }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        var showCrashLogModal by remember { mutableStateOf(false) }
                        var crashLogText by remember { mutableStateOf<String?>(null) }
                        SmallToggle(if (simDriving) "停止试驾模拟" else "开启试驾模拟", simDriving, ui, Modifier.weight(1f), onToggleSimDriving)
                        SmallToggle("接口诊断 / 风量", false, ui, Modifier.weight(1f), onOpenUnifiedProbe)
                        SmallToggle("闪退日志", false, ui, Modifier.weight(0.75f)) {
                            crashLogText = com.xingyuel.cockpit.storage.CrashLogStore.readLatestCrash(context)
                            showCrashLogModal = true
                        }
                        SmallToggle("音源自检", false, ui, Modifier.weight(0.75f)) {
                            com.xingyuel.cockpit.music.UnifiedMusicController.openFullPlayer()
                            com.xingyuel.cockpit.music.UnifiedMusicController.testAllSourcesConnectivity()
                        }
                        if (showCrashLogModal) {
                            androidx.compose.ui.window.Dialog(
                                onDismissRequest = { showCrashLogModal = false },
                                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .noRippleClickable { showCrashLogModal = false }
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth(0.94f)
                                            .widthIn(max = 760.dp)
                                            .fillMaxHeight(0.84f)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(ui.bgPanel)
                                            .border(1.2.dp, ui.border, RoundedCornerShape(22.dp))
                                            .noRippleClickable {}
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("最近闪退 / 崩溃日志", color = ui.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (!crashLogText.isNullOrBlank()) {
                                                    SmallToggle("复制全文", true, ui, Modifier.width(84.dp)) {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("BinzCrashLog", crashLogText))
                                                        CockpitBannerBus.show("已复制闪退日志，可直接粘贴发送")
                                                    }
                                                    SmallToggle("清空", false, ui, Modifier.width(60.dp)) {
                                                        com.xingyuel.cockpit.storage.CrashLogStore.clearLogs(context)
                                                        crashLogText = null
                                                        CockpitBannerBus.show("已清空崩溃日志")
                                                    }
                                                }
                                                SmallToggle("关闭", false, ui, Modifier.width(60.dp)) {
                                                    showCrashLogModal = false
                                                }
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(ui.bgCard)
                                                .border(1.dp, ui.border, RoundedCornerShape(14.dp))
                                                .verticalScroll(rememberScrollState())
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = crashLogText ?: "暂无闪退记录（发生异常崩溃时会自动保存至此及 binzxy/崩溃日志）",
                                                color = if (crashLogText != null) ui.textPrimary else ui.textSecondary,
                                                fontSize = 10.5.sp,
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // V16.83 虚拟车机模拟（双机联调专用）
                    run {
                        val vSim by com.xingyuel.cockpit.car.VirtualCarSimulator.state.collectAsState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ui.bgCard)
                                .border(1.dp, if (vSim.enabled) Color(0xFFF59E0B).copy(alpha = 0.7f) else ui.border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "虚拟车机模拟（双机联调）",
                                        color = if (vSim.enabled) Color(0xFFF59E0B) else ui.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        if (vSim.enabled) "当前：${vSim.scenario.desc}" else "A手机选车机端开启，B手机选手机端即可联调",
                                        color = ui.textSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                SmallToggle(if (vSim.enabled) "关闭模拟" else "开启模拟", vSim.enabled, ui, Modifier.width(86.dp)) {
                                    com.xingyuel.cockpit.car.VirtualCarSimulator.setEnabled(!vSim.enabled)
                                    CockpitBannerBus.show(if (!vSim.enabled) "已开启虚拟车机模拟" else "已关闭虚拟车机模拟")
                                }
                            }
                            if (vSim.enabled) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    com.xingyuel.cockpit.car.SimScenario.values().forEach { sc ->
                                        SmallToggle(sc.label, vSim.scenario == sc, ui, Modifier.weight(1f)) {
                                            com.xingyuel.cockpit.car.VirtualCarSimulator.selectScenario(sc)
                                        }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallToggle(if (vSim.emptyFuel) "油量:空包" else "油量:正常", vSim.emptyFuel, ui, Modifier.weight(1f)) {
                                        com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(emptyFuel = !it.emptyFuel) }
                                    }
                                    SmallToggle(if (vSim.emptyTpms) "胎压:空包" else "胎压:正常", vSim.emptyTpms, ui, Modifier.weight(1f)) {
                                        com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(emptyTpms = !it.emptyTpms) }
                                    }
                                    SmallToggle(if (vSim.doorFrOpen) "副驾门:开" else "副驾门:关", vSim.doorFrOpen, ui, Modifier.weight(1f)) {
                                        com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(doorFrOpen = !it.doorFrOpen) }
                                    }
                                }
                                if (vSim.scenario == com.xingyuel.cockpit.car.SimScenario.MANUAL) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("车速 ${vSim.speedKmh} km/h · 挡位 ${vSim.gear}", color = ui.textSecondary, fontSize = 10.sp)
                                        Slider(
                                            value = vSim.speedKmh.toFloat(),
                                            onValueChange = { v ->
                                                val spd = v.toInt()
                                                com.xingyuel.cockpit.car.VirtualCarSimulator.update {
                                                    it.copy(speedKmh = spd, rpm = 780 + spd * 30, gear = if (spd == 0) "P" else "D")
                                                }
                                            },
                                            valueRange = 0f..180f,
                                            modifier = Modifier.height(24.dp)
                                        )
                                        Text("油门 ${vSim.accelPct.toInt()}% · 刹车 ${vSim.brakePct.toInt()}%", color = ui.textSecondary, fontSize = 10.sp)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Slider(
                                                value = vSim.accelPct,
                                                onValueChange = { v -> com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(accelPct = v) } },
                                                valueRange = 0f..100f,
                                                modifier = Modifier.weight(1f).height(24.dp)
                                            )
                                            Slider(
                                                value = vSim.brakePct,
                                                onValueChange = { v -> com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(brakePct = v) } },
                                                valueRange = 0f..100f,
                                                modifier = Modifier.weight(1f).height(24.dp)
                                            )
                                        }
                                        Text("方向盘 ${vSim.steeringDeg.toInt()}° · 油量 ${vSim.fuelPct.toInt()}%", color = ui.textSecondary, fontSize = 10.sp)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Slider(
                                                value = vSim.steeringDeg,
                                                onValueChange = { v -> com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(steeringDeg = v) } },
                                                valueRange = -540f..540f,
                                                modifier = Modifier.weight(1f).height(24.dp)
                                            )
                                            Slider(
                                                value = vSim.fuelPct,
                                                onValueChange = { v -> com.xingyuel.cockpit.car.VirtualCarSimulator.update { it.copy(fuelPct = v) } },
                                                valueRange = 0f..100f,
                                                modifier = Modifier.weight(1f).height(24.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallToggle("吉利工程模式", false, ui, Modifier.weight(1f)) {
                            val launchedDirect = launchGeelyEngineeringModeDirect(context)
                            if (launchedDirect) {
                                CockpitBannerBus.show("已直接唤起吉利原厂工程模式")
                            } else {
                                onRunAdbAction("通过 ADB 唤起吉利工程模式") { adbClient.openEngineeringMode() }
                            }
                        }
                        SmallToggle("恢复默认布局", false, ui, Modifier.weight(1f), onResetHomeLayout)
                        SmallToggle("清除保养提醒", false, ui, Modifier.weight(1f)) {
                            SafetyConfirmBus.ask(
                                title = "确认清除保养提醒？",
                                message = "将向原厂仪表发送保养里程/天数归零指令，请确认已完成实际保养。",
                                confirmLabel = "确认清除",
                                onConfirm = onClearMaintReminder
                            )
                        }
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(0 to "① 上车必设", 1 to "② 智能联动", 2 to "③ 方控按键").forEach { (idx, title) ->
                val active = toolsSubTab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) ui.accent else ui.bgPanel)
                        .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(50))
                        .bubbleClickable { toolsSubTab = idx }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = title,
                        color = if (active) Color.White else ui.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            val tab4Active = toolsSubTab == 3
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (tab4Active) ui.accent else ui.bgPanel)
                    .border(1.dp, if (tab4Active) ui.accent else ui.border, RoundedCornerShape(50))
                    .bubbleClickable { toolsSubTab = 3 }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "④ 接口中心",
                    color = if (tab4Active) Color.White else ui.textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = if (tab4Active) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        AnimatedContent(
            targetState = toolsSubTab,
            transitionSpec = { CockpitMotion.tabTransform() },
            modifier = Modifier.fillMaxWidth().weight(1f),
            label = "settings_subtab"
        ) { activeSub ->
            if (activeSub == 3) {
                Box(modifier = Modifier.fillMaxSize()) {
                    interfaceCenterContent()
                }
            } else if (activeSub == 1) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AutomationSettingsSection(
                        bgPanel = ui.bgPanel,
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        accent = ui.accent,
                        isCompact = isCompact,
                        onManualRecoverCluster = onRecoverCluster
                    )
                }
            } else if (activeSub == 2) {
                Box(modifier = Modifier.fillMaxSize()) {
                    WheelKeySettingsSection(
                        bgPanel = ui.bgPanel,
                        bgCard = ui.bgCard,
                        border = ui.border,
                        textPrimary = ui.textPrimary,
                        textSecondary = ui.textSecondary,
                        accent = ui.accent,
                        isCompact = isCompact
                    )
                }
            } else if (isCompact) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    leftColumn(Modifier.fillMaxWidth())
                    rightColumn(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    leftColumn(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    )
                    rightColumn(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, bg: Color, fg: Color, modifier: Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(vertical = 7.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SmallPillBtn(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).bubbleClickable { onClick() }.padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}


@Composable
private fun ImportSkinDialog(ui: UiPalette, onDismiss: () -> Unit, onConfirm: (String, ClusterLayoutStyle) -> Unit) {
    var name by remember { mutableStateOf("我的专属仪表") }
    var usePointer by remember { mutableStateOf(true) }
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(0.94f).clip(RoundedCornerShape(22.dp)).noRippleClickable {}.background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(22.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("把图片做成仪表盘皮肤", color = ui.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("皮肤名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallToggle("双指针叠加", usePointer, ui, Modifier.weight(1f)) { usePointer = true }
                SmallToggle("极简数字叠加", !usePointer, ui, Modifier.weight(1f)) { usePointer = false }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(name, if (usePointer) ClusterLayoutStyle.POINTER_DIAL else ClusterLayoutStyle.SUNNY_MINIMAL) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White)
                ) { Text("保存并预览") }
            }
        }
    }
}

private data class SafetyConfirmRequest(
    val title: String,
    val message: String,
    val confirmLabel: String = "确认执行",
    val onConfirm: () -> Unit
)

private object SafetyConfirmBus {
    var pending by mutableStateOf<SafetyConfirmRequest?>(null)
    fun ask(title: String, message: String, confirmLabel: String = "确认执行", onConfirm: () -> Unit) {
        pending = SafetyConfirmRequest(title, message, confirmLabel, onConfirm)
    }
}

@Composable
private fun CockpitTopFeedbackBanner(ui: UiPalette) {
    val stack by CockpitBannerBus.items.collectAsState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.animateContentSize(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f)
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            stack.forEachIndexed { idx, active ->
                key(active.id) {
                    LaunchedEffect(active.id) {
                        delay(2400L)
                        CockpitBannerBus.dismiss(active.id)
                    }
                    val targetScale = when (idx) {
                        0 -> 1.00f
                        1 -> 0.92f
                        else -> 0.84f
                    }
                    val targetAlpha = when (idx) {
                        0 -> 1.00f
                        1 -> 0.80f
                        else -> 0.58f
                    }
                    val animScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                        label = "banner_scale_${active.id}"
                    )
                    val animAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(220),
                        label = "banner_alpha_${active.id}"
                    )
                    val dotColor = when (active.tone) {
                        CockpitBannerTone.SUCCESS -> Color(0xFF22C55E)
                        CockpitBannerTone.INFO -> Color(0xFFF59E0B)
                        CockpitBannerTone.ERROR -> Color(0xFFEF4444)
                    }
                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = animScale
                                scaleY = animScale
                                alpha = animAlpha
                            }
                            .widthIn(min = 160.dp, max = 540.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xF00B1324), Color(0xF0152238))
                                )
                            )
                            .border(1.1.dp, dotColor.copy(alpha = if (idx == 0) 0.65f else 0.35f), RoundedCornerShape(999.dp))
                            .noRippleClickable { CockpitBannerBus.dismiss(active.id) }
                            .padding(horizontal = 15.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (idx == 0) 8.dp else 7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = active.text,
                            color = Color(0xFFF8FAFC),
                            fontSize = if (idx == 0) 12.5.sp else 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyConfirmOverlay(req: SafetyConfirmRequest, ui: UiPalette, onDismiss: () -> Unit) {
    var shown by remember(req) { mutableStateOf(false) }
    LaunchedEffect(req) { shown = true }
    val overlayAlpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(160),
        label = "confirm_alpha"
    )
    val cardScale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.93f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
        label = "confirm_scale"
    )
    val isWarn = req.title.contains("清除") || req.title.contains("重置") || req.title.contains("删除")
    val accentTint = if (isWarn) Color(0xFFEF4444) else ui.accent
    val primaryColors = if (isWarn) {
        listOf(Color(0xFFEF4444), Color(0xFFB91C1C))
    } else {
        listOf(ui.accent, Color(0xFF2563EB))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.54f * overlayAlpha))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.94f)
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                    alpha = overlayAlpha
                }
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF5111B2E), Color(0xF50A1220))
                    )
                )
                .border(1.1.dp, accentTint.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .noRippleClickable {}
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .height(3.dp)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentTint.copy(alpha = 0.65f))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accentTint.copy(alpha = 0.16f))
                        .border(1.dp, accentTint.copy(alpha = 0.45f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isWarn) "!" else "✓",
                        color = accentTint,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(req.title, color = Color(0xFFF8FAFC), fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text("请确认后执行", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                }
            }

            Text(
                text = req.message,
                color = Color(0xFFCBD5E1),
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.25f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Brush.horizontalGradient(primaryColors))
                        .bubbleClickable {
                            val cb = req.onConfirm
                            onDismiss()
                            cb()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(req.confirmLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFF1E293B))
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(13.dp))
                        .bubbleClickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ClusterNativePreview(
    skin: ClusterSkin,
    snapshot: VehicleSnapshot,
    modifier: Modifier = Modifier,
    triggerIntroKey: Any = skin.id,
    showCalibrationGrid: Boolean = false,
    cropMode: Int = ClusterOverlayConfig.cropMode,
    playIntro: Boolean = true,
    animateLoop: Boolean = true,
    layoutTick: Int = 0
) {
    var viewRef by remember { mutableStateOf<ClusterNativeView?>(null) }
    LaunchedEffect(showCalibrationGrid, cropMode, layoutTick) {
        viewRef?.postInvalidate()
    }
    LaunchedEffect(triggerIntroKey, playIntro) {
        if (playIntro) viewRef?.replayIntro()
    }
    AndroidView(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black),
        factory = { ctx ->
            ClusterNativeView(ctx).also {
                it.animateLoop = animateLoop
                viewRef = it
                it.update(skin, snapshot, triggerIntro = playIntro)
            }
        },
        update = { view ->
            view.animateLoop = animateLoop
            viewRef = view
            view.update(skin, snapshot, triggerIntro = false)
        }
    )
}

@Composable
private fun ThemePreviewDialog(
    skin: ClusterSkin,
    isCurrent: Boolean,
    snapshot: VehicleSnapshot,
    clockText: String,
    layoutTick: Int = 0,
    ui: UiPalette,
    onDismiss: () -> Unit,
    onEditSkin: () -> Unit = {},
    onResetSkin: (() -> Unit)? = null,
    onApply: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth(0.94f)
                .noRippleClickable {}
                .clip(RoundedCornerShape(22.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // V15.41.0 操作按钮固定在顶部，彻底解决 1920x720 车机屏底部按钮被裁切看不到的问题
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("预览仪表：${skin.title}", color = ui.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (isCurrent) {
                            Box(modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x1F34C759)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("使用中", color = Color(0xFF28A745), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Text("${skin.subtitle}（1:1 同源画面 · 2.4s 渐变入场）", color = ui.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onDelete != null) {
                        OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("删除", color = ui.danger, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("取消", color = ui.textPrimary, fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                    }
                    if (onResetSkin != null) {
                        OutlinedButton(onClick = onResetSkin, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("恢复默认", color = ui.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    OutlinedButton(onClick = onEditSkin, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("编辑模块", color = ui.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(onClick = onApply, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), colors = ButtonDefaults.buttonColors(containerColor = ui.accent, contentColor = Color.White)) {
                        Text(if (isCurrent) "保持使用" else "应用此仪表", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                ClusterNativePreview(
                    skin = skin,
                    snapshot = snapshot,
                    // 关键：heightIn 必须在 aspectRatio 之前，避免宽屏把预览撑高顶出 720px 屏幕
                    modifier = Modifier.heightIn(max = 210.dp).aspectRatio(1920f / 720f),
                    triggerIntroKey = skin.id,
                    layoutTick = layoutTick
                )
            }
        }
    }
}

@Composable
private fun ThemeGalleryScreen(
    skins: List<ClusterSkin>,
    activeSkin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    ui: UiPalette,
    onTapCard: (ClusterSkin) -> Unit,
    onImportClick: () -> Unit,
    onOpenEditor: () -> Unit = {},
    onDeleteSkin: (ClusterSkin) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(ui.bgPanel).border(1.dp, ui.border, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("点击任意仪表预览，应用后重启自动保持", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ui.accentSoft)
                        .border(1.dp, ui.accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .bubbleClickable { onOpenEditor() }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("自由编辑", color = ui.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ui.accent)
                        .bubbleClickable { onImportClick() }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ 导入图片", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        val galCfg = androidx.compose.ui.platform.LocalConfiguration.current
        val isCompactGallery = LocalCompactLayout.current || galCfg.screenHeightDp > galCfg.screenWidthDp || galCfg.screenWidthDp < 520
        LazyVerticalGrid(columns = GridCells.Fixed(if (isCompactGallery) 1 else 3), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(skins) { skin ->
                val selected = skin.id == activeSkin.id
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ui.bgCard)
                        .border(if (selected) 2.dp else 1.dp, if (selected) ui.accent else ui.border, RoundedCornerShape(14.dp))
                        .bubbleClickable { onTapCard(skin) }.padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // V15.31.0 严格按 1920:720 (8:3) 比例渲染缩略图，竖屏手机单列高清不挤压
                    ClusterNativePreview(
                        skin = skin,
                        snapshot = snapshot,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1920f / 720f),
                        triggerIntroKey = skin.id,
                        playIntro = false,
                        animateLoop = false
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            skin.title,
                            color = if (selected) ui.accent else ui.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (skin.isImported) {
                                Text(
                                    "删除",
                                    color = ui.danger,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onDeleteSkin(skin) }
                                )
                            }
                            Text(if (selected) "使用中" else "预览", color = if (selected) Color(0xFF28A745) else ui.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClusterCastScreen(
    activeSkin: ClusterSkin,
    snapshot: VehicleSnapshot,
    clockText: String,
    displays: List<Display>,
    selectedDisplayId: Int,
    dimAvailable: Boolean,
    onSelectDisplay: (Int) -> Unit,
    onRefreshDisplays: () -> Unit,
    onDiagnoseDim: ((String) -> Unit) -> Unit,
    casting: Boolean,
    onToggleCast: () -> Unit,
    onToggleGridRefresh: () -> Unit = {},
    onOpenSkinPicker: () -> Unit = {},
    onOpenEditor: () -> Unit = {},
    layoutTick: Int = 0,
    dragLocked: Boolean = false,
    ui: UiPalette
) {
    var diagText by remember { mutableStateOf<String?>(null) }
    val castCtx = LocalContext.current
    val castAutoCfg by com.xingyuel.cockpit.automation.AutomationPrefs.config.collectAsState()
    var diagLoading by remember { mutableStateOf(false) }
    var replayKey by remember { mutableStateOf(0) }
    var gridEnabled by remember { mutableStateOf(ClusterOverlayConfig.showCalibrationGrid) }
    var dimMode by remember { mutableStateOf(GeelyDimProjection.currentMode) }
    val cropMode = 0
    LaunchedEffect(Unit) {
        ClusterOverlayConfig.cropMode = 0
    }
    // V15.10.0 两大面板左右互换状态（默认：目标屏幕在左、仪表预览在右），支持点「⇄」或长按标题栏互换并持久化
    val castPrefs = remember(castCtx) { castCtx.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE) }
    var autoCastOnLaunch by remember { mutableStateOf(castPrefs.getBoolean("auto_cast_on_launch", false)) }
    var targetOnLeft by remember { mutableStateOf(castPrefs.getBoolean("cluster_target_left", true)) }
    fun swapCastPanels() {
        targetOnLeft = !targetOnLeft
        castPrefs.edit().putBoolean("cluster_target_left", targetOnLeft).apply()
        CockpitBannerBus.show(if (targetOnLeft) "已切换：目标屏幕在左 · 预览在右" else "已切换：预览在左 · 目标屏幕在右")
    }
    // V15.70 真实抬起跟手拖拽互换（与首页看板一致：长按抬起带蓝框跟手移动，松手才互换，取消自动回弹）
    var draggingCastPanel by remember { mutableStateOf<String?>(null) }
    var castDragOffset by remember { mutableStateOf(Offset.Zero) }
    var castHoverSwap by remember { mutableStateOf(false) }
    var targetPanelWidth by remember { mutableFloatStateOf(0f) }
    var previewPanelWidth by remember { mutableFloatStateOf(0f) }
    var targetPanelHeight by remember { mutableFloatStateOf(0f) }
    var previewPanelHeight by remember { mutableFloatStateOf(0f) }
    // V15.10.0 仿空调座椅浮条：点「DIM 模式」/「画幅」平滑弹出单行选择条，选完或 3.5 秒自动收起
    var expandedCastMenu by remember { mutableStateOf<String?>(null) }
    var castMenuToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(expandedCastMenu, castMenuToken) {
        if (expandedCastMenu != null) {
            delay(3500L)
            expandedCastMenu = null
        }
    }
    var liveNaviMode by remember { mutableStateOf<Int?>(null) }
    val dimCtx = LocalContext.current
    val isCompact = LocalCompactLayout.current
    // V17.11 后台 IO 线程轮询原车 DIM 档位，彻底消除主线程同步 Binder IPC 卡顿
    LaunchedEffect(casting) {
        while (true) {
            val polled = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { GeelyDimProjection.getStatusInt() }.getOrNull()
            }
            liveNaviMode = polled
            if (casting && ClusterOverlayConfig.activePresentation?.get() == null) {
                onToggleCast()
                break
            }
            kotlinx.coroutines.delay(2000L)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    val castGlowBorder by animateColorAsState(
        targetValue = if (casting) Color(0xFF22C55E) else ui.border,
        label = "cast_glow_border"
    )
    val castPreviewPanel: @Composable (Modifier) -> Unit = { mod ->
        val isDragging = draggingCastPanel == "preview"
        val isHoveredTarget = draggingCastPanel == "target" && castHoverSwap
        val dragScale by animateFloatAsState(
            targetValue = if (isDragging) 1.025f else 1f,
            label = "cast_preview_scale"
        )
        val panelBorderWidth = when {
            isDragging -> 2.dp
            isHoveredTarget -> 1.8.dp
            casting -> 1.6.dp
            else -> 1.dp
        }
        val panelBorderColor = when {
            isDragging -> ui.accent
            isHoveredTarget -> ui.accent.copy(alpha = 0.72f)
            else -> castGlowBorder
        }
        Column(
            modifier = mod
                .zIndex(if (isDragging) 10f else 0f)
                .onGloballyPositioned { coords ->
                    previewPanelWidth = coords.size.width.toFloat()
                    previewPanelHeight = coords.size.height.toFloat()
                }
                .graphicsLayer {
                    translationX = if (isDragging) castDragOffset.x else 0f
                    translationY = if (isDragging) castDragOffset.y else 0f
                    scaleX = dragScale
                    scaleY = dragScale
                    shadowElevation = if (isDragging) 18f else 0f
                }
                .clip(RoundedCornerShape(20.dp))
                .background(if (isHoveredTarget) ui.accentSoft.copy(alpha = 0.35f) else ui.bgPanel)
                .border(panelBorderWidth, panelBorderColor, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(isCompact, targetOnLeft, dragLocked) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                if (dragLocked) {
                                    CockpitBannerBus.show("布局已锁定，点顶部 🔒 解锁后可拖动")
                                    return@detectDragGesturesAfterLongPress
                                }
                                draggingCastPanel = "preview"
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                                CockpitBannerBus.show("拖动到另一块面板上方松手即可交换")
                            },
                            onDrag = { change, dragAmount ->
                                if (dragLocked || draggingCastPanel != "preview") return@detectDragGesturesAfterLongPress
                                change.consume()
                                castDragOffset += dragAmount
                                val shouldSwap = if (isCompact) {
                                    val thr = (previewPanelHeight * 0.25f).coerceAtLeast(80f)
                                    if (targetOnLeft) castDragOffset.y < -thr else castDragOffset.y > thr
                                } else {
                                    val thr = (previewPanelWidth * 0.25f).coerceAtLeast(90f)
                                    if (targetOnLeft) castDragOffset.x < -thr else castDragOffset.x > thr
                                }
                                castHoverSwap = shouldSwap
                            },
                            onDragEnd = {
                                val doSwap = castHoverSwap
                                draggingCastPanel = null
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                                if (doSwap) swapCastPanels()
                            },
                            onDragCancel = {
                                draggingCastPanel = null
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                            }
                        )
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (casting) Color(0xFF22C55E) else ui.textSecondary.copy(alpha = 0.5f))
                    )
                    Text(
                        text = if (casting) "投射运行中 · ${activeSkin.title}" else "仪表预览 · ${activeSkin.title}",
                        color = ui.textPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ui.accent)
                            .bubbleClickable { onOpenSkinPicker() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("更换表盘", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    // V15.54 精简顶栏：编辑模块与恢复默认移入更换表盘预览弹窗，左右互换保留长按标题栏
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ui.accentSoft)
                            .border(1.dp, ui.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .bubbleClickable { replayKey++ }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("重播入场", color = ui.accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            Box(
                modifier = (if (isCompact) Modifier.fillMaxWidth().height(195.dp) else Modifier.fillMaxWidth().weight(1f))
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, if (casting) Color(0xFF22C55E).copy(alpha = 0.55f) else ui.border, RoundedCornerShape(14.dp))
            ) {
                ClusterNativePreview(
                    skin = activeSkin,
                    snapshot = snapshot,
                    modifier = Modifier.fillMaxSize(),
                    triggerIntroKey = "${activeSkin.id}_$replayKey",
                    showCalibrationGrid = gridEnabled,
                    cropMode = cropMode,
                    layoutTick = layoutTick
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (dimAvailable) "已连接星越L原厂飞屏通道 · 推荐 #2 槽位" else "实车推荐 #2 主驾仪表屏（1920×1080）",
                    color = ui.textSecondary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val antiOcc = castAutoCfg.clusterAntiOcclusion2021
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (antiOcc) ui.accent.copy(alpha = 0.18f) else ui.bgCard)
                            .border(1.dp, if (antiOcc) ui.accent else ui.border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                com.xingyuel.cockpit.automation.AutomationPrefs.update(castCtx) {
                                    it.copy(clusterAntiOcclusion2021 = !it.clusterAntiOcclusion2021)
                                }
                                onToggleGridRefresh()
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            if (antiOcc) "21款防遮挡 ✓" else "21款防遮挡",
                            color = if (antiOcc) ui.accent else ui.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val avmRec = castAutoCfg.autoRecoverClusterEnabled
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (avmRec) ui.accent.copy(alpha = 0.18f) else ui.bgCard)
                            .border(1.dp, if (avmRec) ui.accent else ui.border, RoundedCornerShape(999.dp))
                            .bubbleClickable {
                                com.xingyuel.cockpit.automation.AutomationPrefs.update(castCtx) {
                                    it.copy(autoRecoverClusterEnabled = !it.autoRecoverClusterEnabled)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            if (avmRec) "360自动恢复 ✓" else "360自动恢复",
                            color = if (avmRec) ui.accent else ui.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    val castTargetPanel: @Composable (Modifier) -> Unit = { mod ->
        val isDragging = draggingCastPanel == "target"
        val isHoveredTarget = draggingCastPanel == "preview" && castHoverSwap
        val dragScale by animateFloatAsState(
            targetValue = if (isDragging) 1.025f else 1f,
            label = "cast_target_scale"
        )
        val panelBorderWidth = when {
            isDragging -> 2.dp
            isHoveredTarget -> 1.8.dp
            else -> 1.dp
        }
        val panelBorderColor = when {
            isDragging -> ui.accent
            isHoveredTarget -> ui.accent.copy(alpha = 0.72f)
            else -> ui.border
        }
        Column(
            modifier = mod
                .zIndex(if (isDragging) 10f else 0f)
                .onGloballyPositioned { coords ->
                    targetPanelWidth = coords.size.width.toFloat()
                    targetPanelHeight = coords.size.height.toFloat()
                }
                .graphicsLayer {
                    translationX = if (isDragging) castDragOffset.x else 0f
                    translationY = if (isDragging) castDragOffset.y else 0f
                    scaleX = dragScale
                    scaleY = dragScale
                    shadowElevation = if (isDragging) 18f else 0f
                }
                .clip(RoundedCornerShape(18.dp))
                .background(if (isHoveredTarget) ui.accentSoft.copy(alpha = 0.35f) else ui.bgPanel)
                .border(panelBorderWidth, panelBorderColor, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(isCompact, targetOnLeft, dragLocked) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                if (dragLocked) {
                                    CockpitBannerBus.show("布局已锁定，点顶部 🔒 解锁后可拖动")
                                    return@detectDragGesturesAfterLongPress
                                }
                                draggingCastPanel = "target"
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                                CockpitBannerBus.show("拖动到另一块面板上方松手即可交换")
                            },
                            onDrag = { change, dragAmount ->
                                if (dragLocked || draggingCastPanel != "target") return@detectDragGesturesAfterLongPress
                                change.consume()
                                castDragOffset += dragAmount
                                val shouldSwap = if (isCompact) {
                                    val thr = (targetPanelHeight * 0.25f).coerceAtLeast(80f)
                                    if (targetOnLeft) castDragOffset.y > thr else castDragOffset.y < -thr
                                } else {
                                    val thr = (targetPanelWidth * 0.25f).coerceAtLeast(90f)
                                    if (targetOnLeft) castDragOffset.x > thr else castDragOffset.x < -thr
                                }
                                castHoverSwap = shouldSwap
                            },
                            onDragEnd = {
                                val doSwap = castHoverSwap
                                draggingCastPanel = null
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                                if (doSwap) swapCastPanels()
                            },
                            onDragCancel = {
                                draggingCastPanel = null
                                castDragOffset = Offset.Zero
                                castHoverSwap = false
                            }
                        )
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        "目标屏幕（#2 推荐）",
                        color = ui.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(
                        Triple(if (gridEnabled) "关网格" else "网格", gridEnabled, {
                            gridEnabled = !gridEnabled
                            ClusterOverlayConfig.showCalibrationGrid = gridEnabled
                            onToggleGridRefresh()
                        }),
                        Triple("刷新", false, { onRefreshDisplays() })
                    ).forEach { (lbl, isDanger, act) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isDanger) ui.danger.copy(alpha = 0.16f) else ui.bgCard)
                                .border(1.dp, if (isDanger) ui.danger.copy(alpha = 0.6f) else ui.border, RoundedCornerShape(999.dp))
                                .bubbleClickable { act() }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = lbl,
                                color = if (isDanger) ui.danger else ui.accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            Column(
                modifier = if (isCompact) Modifier.fillMaxWidth() else Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                displays.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { d ->
                            val sel = d.displayId == selectedDisplayId
                            val shortRole = when (d.displayId) {
                                0 -> "中控"
                                1 -> "副层"
                                2 -> "仪表 · 推荐"
                                3 -> "副驾"
                                else -> d.name.take(6)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) ui.accentSoft else ui.bgCard)
                                    .border(if (sel) 1.5.dp else 1.dp, if (sel) ui.accent else ui.border, RoundedCornerShape(12.dp))
                                    .bubbleClickable { onSelectDisplay(d.displayId) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "#${d.displayId} $shortRole",
                                        color = if (sel) ui.accent else ui.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (sel) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ui.accent)
                                        )
                                    }
                                }
                                Text(
                                    "${d.mode.physicalWidth}×${d.mode.physicalHeight}",
                                    color = ui.textSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            // V15.10.0 仿空调座椅加热/通风浮条：双胶囊简洁清爽，点击平滑弹出单行挡位条并自动收起
            val cropLabel = when (cropMode) { 0 -> "上720"; 1 -> "居中720"; else -> "全高" }
            val dimOpen = expandedCastMenu == "dim"
            val cropOpen = expandedCastMenu == "crop"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (dimOpen) ui.accent.copy(alpha = 0.22f) else ui.bgCard)
                        .border(1.dp, if (dimOpen) ui.accent else ui.border, RoundedCornerShape(12.dp))
                        .bubbleClickable {
                            expandedCastMenu = if (dimOpen) null else "dim"
                            castMenuToken++
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(ui.accent))
                        Text("DIM 模式", color = ui.textSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                    Text(
                        "M$dimMode ${if (dimOpen) "▴" else "▾"}",
                        color = if (dimOpen) ui.accent else ui.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (autoCastOnLaunch) Color(0xFF16A34A).copy(alpha = 0.20f) else ui.bgCard)
                        .border(1.dp, if (autoCastOnLaunch) Color(0xFF16A34A) else ui.border, RoundedCornerShape(12.dp))
                        .bubbleClickable {
                            val next = !autoCastOnLaunch
                            autoCastOnLaunch = next
                            castPrefs.edit().putBoolean("auto_cast_on_launch", next).apply()
                            CockpitBannerBus.show(
                                if (next) "已开启：打开软件自动先归 0 再切 M${dimMode} 投屏"
                                else "已关闭启动自动投屏"
                            )
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (autoCastOnLaunch) Color(0xFF22C55E) else ui.textSecondary.copy(alpha = 0.5f)))
                        Text("自动投屏", color = ui.textSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                    Text(
                        if (autoCastOnLaunch) "开" else "关",
                        color = if (autoCastOnLaunch) Color(0xFF16A34A) else ui.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            // V15.2.0 旗舰级仪表盘投射主控按钮（渐变高光 + 清晰开启/关闭视觉反馈）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (casting) Brush.horizontalGradient(listOf(Color(0xFF14532D).copy(alpha = 0.42f), ui.bgCard))
                        else Brush.horizontalGradient(listOf(ui.accent.copy(alpha = 0.14f), ui.bgCard))
                    )
                    .border(
                        width = 1.4.dp,
                        color = if (casting) Color(0xFF22C55E) else ui.accent.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .bubbleClickable {
                        onToggleCast()
                    }
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (casting) Color(0xFF22C55E) else ui.textSecondary.copy(alpha = 0.45f))
                        )
                        Text(
                            when {
                                casting -> "投射中 · #$selectedDisplayId (M${if (liveNaviMode in 1..4) liveNaviMode else dimMode})"
                                liveNaviMode in 1..4 -> "检测到原车投屏 (M$liveNaviMode)"
                                else -> "未投屏 · 点击开启"
                            },
                            color = if (casting) Color(0xFF4ADE80) else ui.textPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.5.sp
                        )
                    }
                    Text(
                        if (casting) "当前投射到 #$selectedDisplayId 屏 · 点右侧恢复原厂仪表"
                        else if (liveNaviMode in 1..4) "原车 DIM 当前处于 M$liveNaviMode · 点击投射到 #$selectedDisplayId"
                        else "目标 #$selectedDisplayId 屏 · 点击立即开启仪表投射",
                        color = ui.textSecondary,
                        fontSize = 9.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (casting) Brush.horizontalGradient(listOf(Color(0xFFEF4444), Color(0xFFDC2626)))
                            else Brush.horizontalGradient(listOf(ui.accent, Color(0xFF2563EB)))
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (casting) "关闭投射" else "开启投射",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.5.sp
                    )
                }
            }
        }
    }
    if (isCompact) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (targetOnLeft) {
                castTargetPanel(Modifier.fillMaxWidth())
                castPreviewPanel(Modifier.fillMaxWidth())
            } else {
                castPreviewPanel(Modifier.fillMaxWidth())
                castTargetPanel(Modifier.fillMaxWidth())
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (targetOnLeft) {
                castTargetPanel(Modifier.weight(1f).fillMaxHeight())
                castPreviewPanel(Modifier.weight(1.25f).fillMaxHeight())
            } else {
                castPreviewPanel(Modifier.weight(1.25f).fillMaxHeight())
                castTargetPanel(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
    // V15.54 优化悬浮 DIM 投射模式条：加宽居中、半透明遮罩防贴边错位、异步切档防卡顿
    if (expandedCastMenu == "dim") {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .noRippleClickable { expandedCastMenu = null },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .padding(bottom = 34.dp, start = 20.dp, end = 20.dp)
                    .widthIn(min = 320.dp, max = 480.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ui.bgPanel.copy(alpha = 0.98f))
                    .border(1.4.dp, ui.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .noRippleClickable {}
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "选择 DIM 投射模式",
                    color = ui.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(1, 2, 3, 4).forEach { m ->
                        val sel = dimMode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) ui.accent else ui.bgCard)
                                .border(1.dp, if (sel) ui.accent else ui.border, RoundedCornerShape(12.dp))
                                .bubbleClickable {
                                    dimMode = m
                                    GeelyDimProjection.currentMode = m
                                    expandedCastMenu = null
                                    if (casting) {
                                        CockpitBannerBus.show("已切换至 DIM 模式 $m")
                                        val appCtx = dimCtx.applicationContext
                                        Thread {
                                            runCatching { GeelyDimProjection.setProjection(true, appCtx, m) }
                                            val st = runCatching { GeelyDimProjection.getStatusInt() }.getOrDefault(-1)
                                            android.os.Handler(android.os.Looper.getMainLooper()).post { liveNaviMode = st }
                                        }.start()
                                    } else {
                                        CockpitBannerBus.show("已预设 DIM 模式 $m（开启投射时生效）", CockpitBannerTone.INFO)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "模式 $m",
                                color = if (sel) Color.White else ui.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
    if (diagText != null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).noRippleClickable { diagText = null },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth(0.94f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ui.bgPanel)
                    .border(1.dp, ui.border, RoundedCornerShape(20.dp))
                    .noRippleClickable {}
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("飞屏通道诊断结果", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Column(modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    Text(diagText.orEmpty(), color = ui.textPrimary, fontSize = 11.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(ui.accent).bubbleClickable { diagText = null }.padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text("关闭", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ControlTile(title: String, state: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) ui.accentSoft else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(14.dp))
            .bubbleClickable { onClick() }
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = ui.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(state, color = if (active) ui.accent else ui.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallToggle(label: String, active: Boolean, ui: UiPalette, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) ui.accent else ui.bgCard)
            .border(1.dp, if (active) ui.accent else ui.border, RoundedCornerShape(10.dp))
            .bubbleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (active) Color.White else ui.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * V13.4 免 ADB 直跳吉利 / 亿咖通原厂工程模式：
 * 1) 优先直启实车常见包名（com.ecarx.engineeringmodel / ecarx.debugtools 等）
 * 2) 若未命中，自动扫描本机已安装的 engineer / debugtools / engmode 包尝试直跳
 */
private fun launchGeelyEngineeringModeDirect(context: Context): Boolean {
    val pm = context.packageManager
    val directPkgs = listOf(
        "com.ecarx.engineeringmodel",
        "ecarx.debugtools",
        "com.ecarx.engineer",
        "com.geely.engineer",
        "com.ecarx.engmode",
        "com.geely.engineeringmode",
        "com.ecarx.debug",
        "com.geely.debugtools"
    )
    for (pkg in directPkgs) {
        val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
        if (launch != null) {
            val ok = runCatching {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
    }
    val explicitComponents = listOf(
        "com.ecarx.engineeringmodel" to "com.ecarx.engineeringmodel.MainActivity",
        "com.ecarx.engineeringmodel" to "com.ecarx.engineeringmodel.EngineeringActivity",
        "ecarx.debugtools" to "ecarx.debugtools.tbox.tBoxActMain",
        "ecarx.debugtools" to "ecarx.debugtools.MainActivity",
        "com.ecarx.engineer" to "com.ecarx.engineer.MainActivity",
        "com.geely.engineer" to "com.geely.engineer.MainActivity"
    )
    for ((pkg, cls) in explicitComponents) {
        val ok = runCatching {
            val intent = Intent().apply {
                component = android.content.ComponentName(pkg, cls)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (ok) return true
    }
    // 动态扫描本机已安装的工程/调试包
    val scanned = runCatching {
        pm.getInstalledPackages(0)
            .map { it.packageName }
            .filter { p ->
                p != context.packageName && (
                    p.contains("engineering", ignoreCase = true) ||
                        p.contains("engmode", ignoreCase = true) ||
                        p.contains("debugtools", ignoreCase = true) ||
                        p.contains("factorymode", ignoreCase = true)
                    )
            }
    }.getOrDefault(emptyList())
    for (pkg in scanned) {
        val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() ?: continue
        val ok = runCatching {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            true
        }.getOrDefault(false)
        if (ok) return true
    }
    return false
}

@Composable
private fun StartupSelfCheckOverlay(
    checkEcarx: Boolean,
    checkAdb: Boolean,
    checkOverlay: Boolean,
    checkAccessibility: Boolean,
    checkMedia: Boolean,
    checkMic: Boolean,
    startupCheckStep: Int,
    startupAutoCloseSec: Int?,
    onUpdateAutoCloseSec: (Int?) -> Unit,
    palette: CockpitPalette,
    onDismiss: () -> Unit
) {
    val checkRows = listOf(
        Triple("ECARX 实车总线", if (checkEcarx) "已连接实车" else "模拟待命", checkEcarx),
        Triple("本机 ADB 系统通道", if (checkAdb) "通道已就绪" else "后台重连中", checkAdb),
        Triple("悬浮窗权限", if (checkOverlay) "已授权" else "未开启，可点服务状态授权", checkOverlay),
        Triple("无障碍按键服务", if (checkAccessibility) "已开启" else "未开启，可点服务状态开启", checkAccessibility),
        Triple("车机多媒体与歌词", if (checkMedia) "已就绪" else "未开启通知读取权限", checkMedia),
        Triple("麦克风与 AI 语音", if (checkMic) "已授权" else "未授权，使用 AI 语音时开启", checkMic)
    )
    val passedCount = checkRows.count { it.third }
    val missingCount = checkRows.size - passedCount
    val allPassed = missingCount == 0
    val checkDone = startupCheckStep >= checkRows.size
    val progress = (startupCheckStep / checkRows.size.toFloat()).coerceIn(0f, 1f)

    // 默认以顶部灵动胶囊形态出现，不遮挡主界面；点击胶囊后展开 6 项详情弹窗
    var expanded by remember { mutableStateOf(false) }

    // 胶囊收起态：全过 1.8 秒自动收起；有未通过项 4.5 秒自动收起（用户点开详情后取消自动关闭）
    LaunchedEffect(checkDone, allPassed, expanded) {
        if (!expanded && checkDone) {
            if (allPassed) {
                onUpdateAutoCloseSec(2)
                delay(1800L)
                onUpdateAutoCloseSec(0)
                onDismiss()
            } else {
                for (sec in 4 downTo 1) {
                    onUpdateAutoCloseSec(sec)
                    delay(1000L)
                }
                delay(500L)
                onUpdateAutoCloseSec(0)
                onDismiss()
            }
        } else {
            onUpdateAutoCloseSec(null)
        }
    }

    val statusColor = when {
        !checkDone -> palette.accent
        allPassed -> Color(0xFF28A745)
        else -> Color(0xFFF59E0B)
    }

    if (!expanded) {
        // 顶部灵动胶囊（不拦截下方主界面操作）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.modalBg.copy(alpha = 0.96f))
                    .border(1.2.dp, statusColor.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .bubbleClickable { expanded = true }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = when {
                        !checkDone -> "座舱自检中 ${startupCheckStep}/${checkRows.size}"
                        allPassed -> "座舱 ${checkRows.size}/${checkRows.size} 已就绪"
                        else -> "自检 $passedCount/${checkRows.size} · $missingCount 项待开启"
                    },
                    color = palette.modalTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = when {
                            !checkDone -> "展开"
                            allPassed -> "✓"
                            else -> "查看 (${startupAutoCloseSec ?: 4}s)"
                        },
                        color = statusColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    } else {
        // 点击胶囊后展开的完整 6 项自检卡片（点背景或按钮即可关闭）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(0.94f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.modalBg)
                    .border(1.5.dp, statusColor.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .noRippleClickable {}
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Binz小助手 · 上车系统自检", color = palette.modalTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("2021款 星越L 尊贵型专属座舱引擎", color = palette.modalTextSecondary, fontSize = 11.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(statusColor.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (checkDone) "检测完成 $passedCount/${checkRows.size}" else "自检中 ${startupCheckStep}/${checkRows.size}",
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.bgCard)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(statusColor)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    checkRows.forEachIndexed { idx, (label, detail, ok) ->
                        val revealed = startupCheckStep > idx
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.bgCard)
                                .border(
                                    1.dp,
                                    when {
                                        !revealed -> palette.border
                                        ok -> Color(0x4428A745)
                                        else -> Color(0x44F59E0B)
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = palette.modalTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = when {
                                    !revealed -> "检测中..."
                                    ok -> "✓ $detail"
                                    else -> "! $detail"
                                },
                                color = when {
                                    !revealed -> palette.modalTextSecondary
                                    ok -> Color(0xFF28A745)
                                    else -> Color(0xFFF59E0B)
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            !checkDone -> "正在快速检测实车与系统通道..."
                            allPassed -> "全部 ${checkRows.size} 项已通过，可放心使用"
                            else -> "有 $missingCount 项未开启，可在顶部「服务状态」一键授权"
                        },
                        color = if (checkDone && !allPassed) Color(0xFFF59E0B) else palette.modalTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (checkDone && !allPassed) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(statusColor)
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 18.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "知道了",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VinEditorOverlay(
    vinInputText: String,
    onVinChange: (String) -> Unit,
    palette: CockpitPalette,
    accent: Color,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.modalBg)
                .border(1.5.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .noRippleClickable {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("设置 / 核对车架号 (VIN)", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.modalTextPrimary)
            Text("若车机固件未向第三方 App 开放 VIN 读取，可在此手动录入并永久保存", fontSize = 11.sp, color = palette.modalTextSecondary)
            OutlinedTextField(
                value = vinInputText,
                onValueChange = onVinChange,
                label = { Text("17位车架号 VIN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)
                ) { Text("保存") }
            }
        }
    }
}

@Composable
private fun ServiceStatusGridBody(
    cards: List<InteractiveSvcRow>,
    showAdbRepairBtn: Boolean,
    adbConnected: Boolean,
    missingCount: Int,
    palette: CockpitPalette,
    onRepairClick: () -> Unit
) {
    val isCompactGrid = LocalCompactLayout.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isCompactGrid) Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()) else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        cards.chunked(if (isCompactGrid) 1 else 2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.bgCard)
                            .border(
                                1.dp,
                                if (item.ok) Color(0x4428A745) else Color(0x55EF4444),
                                RoundedCornerShape(14.dp)
                            )
                            .bubbleClickable { item.onAction() }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (item.ok) Color(0x2428A745) else Color(0x22EF4444)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (item.ok) "✓" else "!",
                                color = if (item.ok) Color(0xFF28A745) else Color(0xFFEF4444),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.title, color = palette.modalTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(item.desc, color = palette.modalTextSecondary, fontSize = 10.sp, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (item.ok) Color(0x1E28A745) else palette.accent)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = item.actionLabel,
                                color = if (item.ok) Color(0xFF28A745) else Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (!isCompactGrid && rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showAdbRepairBtn) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (adbConnected) palette.accent else Color(0xFFFF9500))
                .bubbleClickable { onRepairClick() }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (!adbConnected) "请先点击连接本机无线 ADB" else if (missingCount == 0) "全部权限已就绪（点击重新校准）" else "一键修复（当前缺少 $missingCount 项）",
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AutoUpdateOverlay(
    upd: RemoteUpdateInfo,
    localVer: String,
    updateStatusText: String,
    updateBusy: Boolean,
    updateProgress: Int,
    downloadedBytes: Long = 0L,
    totalBytes: Long = 0L,
    adbConnected: Boolean,
    hasCachedApk: Boolean = false,
    adbInstallStage: String = "",
    adbInstalling: Boolean = false,
    palette: CockpitPalette,
    onCollapse: () -> Unit = {},
    onDismiss: () -> Unit,
    onStartUpdate: () -> Unit,
    onRedownload: () -> Unit = {},
    onRelaunchNow: () -> Unit = {}
) {
    val glowTrans = rememberInfiniteTransition(label = "updModalGlow")
    val glowPhase by glowTrans.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "updModalGlowPhase"
    )
    val accentMain = palette.accent
    val accentGlow = if (hasCachedApk && !updateBusy) Color(0xFF34D399) else Color(0xFF38BDF8)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .noRippleClickable { onCollapse() }
            .padding(top = 56.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.92f)
                .noRippleClickable {}
                .clip(RoundedCornerShape(24.dp))
                .background(palette.modalBg)
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            accentMain.copy(alpha = glowPhase),
                            accentGlow.copy(alpha = 0.45f + 0.45f * glowPhase),
                            accentMain.copy(alpha = 0.4f)
                        )
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部胶囊徽章 + 标题
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accentMain.copy(alpha = 0.5f + 0.5f * glowPhase))
                    )
                    Text(
                        if (hasCachedApk && !updateBusy) "更新已就绪" else "发现新版本",
                        color = palette.modalTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accentMain.copy(alpha = 0.14f))
                        .border(1.dp, accentMain.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        "V$localVer → V${upd.versionName}",
                        color = accentMain,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (upd.changelog.isNotBlank()) {
                Text(
                    upd.changelog,
                    color = palette.modalTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (updateBusy || updateProgress > 0 || hasCachedApk) {
                val dlMbText = String.format(Locale.US, "%.1f", downloadedBytes / (1024.0 * 1024.0))
                val pctDisplay = if (hasCachedApk && !updateBusy) 100 else updateProgress
                val leftText = when {
                    adbInstalling || adbInstallStage == "installing" -> updateStatusText.ifBlank { "正在静默安装 APK，请勿重复点击…" }
                    adbInstallStage == "installed" -> "安装成功，即将自动重启…"
                    hasCachedApk && !updateBusy -> "本地安装包已就绪，点击立即安装"
                    totalBytes > 0L -> "正在下载：$dlMbText MB / ${String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))} MB"
                    downloadedBytes > 0L -> "正在下载：$dlMbText MB"
                    else -> updateStatusText.ifBlank { "准备下载..." }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            leftText,
                            color = accentMain,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            "${pctDisplay}%",
                            color = palette.modalTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.bgCard)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((pctDisplay / 100f).coerceIn(0.03f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Brush.horizontalGradient(listOf(accentMain, accentGlow)))
                        )
                    }
                }
            } else if (updateStatusText.isNotBlank()) {
                Text(updateStatusText, color = palette.modalTextSecondary, fontSize = 11.5.sp, maxLines = 2)
            }

            // 单行胶囊按钮（绝不折行）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (updateBusy) accentMain.copy(alpha = 0.45f)
                            else accentMain
                        )
                        .clickable(enabled = !updateBusy && !adbInstalling) { onStartUpdate() },
                    contentAlignment = Alignment.Center
                ) {
                    val btnText = when {
                        adbInstalling || adbInstallStage == "installing" -> "正在安装中…"
                        adbInstallStage == "installed" -> "即将自动重启…"
                        updateBusy -> "下载中 ${updateProgress}%"
                        hasCachedApk && adbConnected -> "立即安装"
                        hasCachedApk -> "立即安装"
                        else -> "开始下载"
                    }
                    Text(btnText, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }

                if (adbInstallStage == "installed" || adbInstallStage == "installing") {
                    Box(
                        modifier = Modifier
                            .weight(1.05f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF10B981))
                            .clickable { onRelaunchNow() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("立即重启打开", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                }

                if (hasCachedApk && !updateBusy && !adbInstalling && adbInstallStage.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(0.75f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.bgCard)
                            .border(1.dp, palette.border, RoundedCornerShape(50))
                            .clickable { onRedownload() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("重下", color = palette.modalTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(0.95f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.bgCard)
                        .border(1.dp, if (updateBusy && !adbInstalling) Color(0xFFEF4444).copy(alpha = 0.55f) else palette.border, RoundedCornerShape(50))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            adbInstalling -> "收起后台"
                            updateBusy -> "取消下载"
                            else -> "稍后安装"
                        },
                        color = if (updateBusy && !adbInstalling) Color(0xFFEF4444) else palette.modalTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun UnifiedProbeReportOverlay(
    rep: UnifiedProbeReport,
    unifiedProbeTab: Int,
    unifiedProbeLoading: Boolean,
    ui: UiPalette,
    onSelectTab: (Int) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp).fillMaxWidth(0.94f).noRippleClickable {}
                .clip(RoundedCornerShape(20.dp))
                .background(ui.bgPanel)
                .border(1.dp, ui.border, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("实车接口只读诊断", color = ui.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (rep.savedPath.isNotBlank()) {
                    Text("已存 probe_report.txt", color = ui.accent, fontSize = 10.sp)
                }
            }
            val tabTitles = listOf("飞屏接口", "挡位车门", "胎压传感", "ADB", "风量诊断")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(ui.bgCard)
                    .border(1.dp, ui.border, RoundedCornerShape(50))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabTitles.forEachIndexed { idx, label ->
                    val active = unifiedProbeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) ui.accent else Color.Transparent)
                            .bubbleClickable { onSelectTab(idx) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (active) Color.White else ui.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            val bodyText = when (unifiedProbeTab) {
                0 -> rep.clusterTab
                1 -> rep.gearDoorTab
                2 -> rep.tpmsSensorTab
                4 -> rep.diagnostics
                else -> rep.adbTab
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false).heightIn(max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ui.bgCard)
                    .border(1.dp, ui.border, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(bodyText, color = ui.textPrimary, fontSize = 11.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                TextButton(enabled = !unifiedProbeLoading, onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(bodyText))
                    CockpitBannerBus.show("已复制当前页")
                }) { Text("复制本页", color = ui.accent) }
                TextButton(enabled = !unifiedProbeLoading, onClick = onRefresh) {
                    Text(if (unifiedProbeLoading) "探测中..." else "刷新实时值", color = ui.accent, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(onClick = onDismiss, shape = RoundedCornerShape(50)) {
                    Text("关闭")
                }
            }
        }
    }
}

@Composable
private fun SensorProbeReportOverlay(
    report: String,
    palette: CockpitPalette,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 780.dp).fillMaxWidth(0.94f).noRippleClickable {}
                .clip(RoundedCornerShape(20.dp))
                .background(palette.modalBg)
                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("实车传感器探测结果", color = palette.modalTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                report,
                color = palette.modalTextSecondary,
                fontSize = 11.5.sp,
                modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(onClick = onRescan, shape = RoundedCornerShape(50)) {
                    Text("重新扫描", color = palette.modalTextPrimary)
                }
                Button(onClick = onDismiss, shape = RoundedCornerShape(50)) {
                    Text("关闭")
                }
            }
        }
    }
}


@Composable
private fun ServiceStatusCenterOverlay(
    context: Context,
    permTick: Int,
    onBumpPermTick: () -> Unit,
    onBridge: VehicleBridge,
    snapshot: VehicleSnapshot,
    onUpdateSnapshot: (VehicleSnapshot) -> Unit,
    adbConnected: Boolean,
    adbClient: LocalAdbClient,
    onConnectLocalAdb: () -> Unit,
    autoNaviActive: Boolean,
    onLaunchApp: (String) -> Unit,
    onOpenSystemIntent: (String) -> Unit,
    onLaunchUnifiedProbe: () -> Unit,
    obdStatus: String,
    obdJobActive: Boolean,
    onDisconnectObd: () -> Unit,
    btDevices: List<PairedBtDevice>,
    onScanBtDevices: () -> Unit,
    onConnectBtDevice: (PairedBtDevice) -> Unit,
    palette: CockpitPalette,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(0) }
    val tick = permTick
    val svcA11y = tick >= 0 && MediaNotificationStore.isAccessibilityEnabled(context)
    val svcNotify = tick >= 0 && MediaNotificationStore.isNotificationAccessEnabled(context)
    val svcOverlay = tick >= 0 && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context))
    val svcWrite = tick >= 0 && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(context))
    val svcStorage = tick >= 0 && (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ||
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    )
    val serviceCards = listOf(
        InteractiveSvcRow(
            "ECARX 硬件信号监听",
            "读取车速、转速、油量、续航、保养、机油等实车数据",
            onBridge.isConnected,
            if (onBridge.isConnected) "刷新读数" else "重新连接"
        ) {
            val ok = onBridge.tryConnect()
            if (ok) {
                onUpdateSnapshot(onBridge.readLiveTelemetry(snapshot))
            }
            onBumpPermTick()
            onToast(if (ok) "ECARX 实车总线已重连并刷新" else "暂未检测到原厂 ECARX 服务（请确认在车机运行）")
        },
        InteractiveSvcRow(
            "本机无线 ADB 通道",
            "免 Root 静默授权、系统亮度、切歌与工程模式控制",
            adbConnected,
            if (adbConnected) "重新校准" else "立即连接"
        ) {
            onConnectLocalAdb()
        },
        InteractiveSvcRow(
            "无障碍按键服务",
            "接收方向盘自定义按键事件与抓码学习",
            svcA11y,
            if (svcA11y) "已正常" else if (adbConnected) "一键开启" else "去开启"
        ) {
            if (adbConnected) {
                scope.launch {
                    adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")
                    delay(300)
                    onBumpPermTick()
                    onToast("已通过 ADB 重新启用无障碍服务")
                }
            } else {
                onOpenSystemIntent("a11y")
            }
        },
        InteractiveSvcRow(
            "多媒体 / 歌词与播控",
            "直接控制 QQ 音乐 / 网易云切歌播放并同步歌词",
            svcNotify,
            if (svcNotify) "刷新状态" else if (adbConnected) "一键开启" else "去开启"
        ) {
            if (adbConnected && !svcNotify) {
                scope.launch {
                    adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")
                    delay(300)
                    onBumpPermTick()
                    onToast("已通过 ADB 开启多媒体通知使用权")
                }
            } else if (!svcNotify) {
                onOpenSystemIntent("notify")
            } else {
                MediaNotificationStore.syncFromActiveMediaSessions(context)
                onBumpPermTick()
                onToast("已刷新车机媒体播放状态")
            }
        },
        InteractiveSvcRow(
            "吉利仪表投射 (DIM)",
            "探测并连接原车仪表副屏投射通道",
            GeelyDimProjection.isAvailable(),
            "一键探测"
        ) {
            onLaunchUnifiedProbe()
        },
        InteractiveSvcRow(
            "高德导航 / 红绿灯",
            "监听实时导航与路口红绿灯倒计时",
            autoNaviActive,
            if (autoNaviActive) "运行中" else "唤醒高德"
        ) {
            onLaunchApp("com.autonavi.remap")
            onToast("正在唤醒车机高德地图...")
        }
    )
    val permCards = listOf(
        InteractiveSvcRow("无障碍服务", "拦截方向盘按键与自动化辅助", svcA11y, if (svcA11y) "已授权" else "修复/开启") {
            if (adbConnected) {
                scope.launch {
                    adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")
                    delay(250); onBumpPermTick(); onToast("已通过 ADB 授权无障碍服务")
                }
            } else onOpenSystemIntent("a11y")
        },
        InteractiveSvcRow("通知使用权（控歌/歌词）", "直接控制播放器并同步歌名歌词", svcNotify, if (svcNotify) "已授权" else "修复/开启") {
            if (adbConnected) {
                scope.launch {
                    adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")
                    delay(250); onBumpPermTick(); onToast("已通过 ADB 授权通知使用权")
                }
            } else onOpenSystemIntent("notify")
        },
        InteractiveSvcRow("悬浮窗权限", "仪表投射退出钮与小白点常驻显示", svcOverlay, if (svcOverlay) "已授权" else "修复/开启") {
            if (adbConnected) {
                scope.launch {
                    adbClient.grantOverlayPermission(context.packageName)
                    delay(250); onBumpPermTick(); onToast("已通过 ADB 授权悬浮窗权限")
                }
            } else onOpenSystemIntent("overlay")
        },
        InteractiveSvcRow("修改系统设置", "配合 ADB 调节车机全局亮度", svcWrite, if (svcWrite) "已授权" else "修复/开启") {
            if (adbConnected) {
                scope.launch {
                    adbClient.grantWriteSettings(context.packageName)
                    delay(250); onBumpPermTick(); onToast("已通过 ADB 授权修改系统设置")
                }
            } else onOpenSystemIntent("write_settings")
        },
        InteractiveSvcRow("存储权限", "读写提示音素材与传感器探测日志", svcStorage, if (svcStorage) "已授权" else "去授权") {
            onOpenSystemIntent("app_info")
        },
        InteractiveSvcRow("本机无线 ADB", "解锁一键静默授权与免 Root 控制", adbConnected, if (adbConnected) "重新连接" else "连接 ADB") {
            onConnectLocalAdb()
        }
    )
    val missingCount = permCards.count { !it.ok }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .noRippleClickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        val svcModalH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 48).coerceIn(300, 460).dp
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth(0.94f)
                .height(svcModalH)
                .noRippleClickable {}
                .clip(RoundedCornerShape(22.dp))
                .background(palette.modalBg)
                .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isCompactSvc = LocalCompactLayout.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .then(if (isCompactSvc) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("后台服务", "权限状态", "蓝牙 OBD2", "进程日志").forEachIndexed { idx, label ->
                        val selected = activeTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) palette.accent else palette.bgCard)
                                .bubbleClickable { activeTab = idx }
                                .padding(horizontal = 13.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else palette.modalTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.bgCard)
                            .bubbleClickable {
                                onBumpPermTick()
                                onToast("已刷新全部服务与权限状态")
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("刷新", color = palette.modalTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.accent.copy(alpha = 0.16f))
                            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .bubbleClickable {
                                runCatching {
                                    context.stopService(Intent(context, com.xingyuel.cockpit.boot.AutoWakeService::class.java))
                                    context.stopService(Intent(context, com.xingyuel.cockpit.boot.CockpitKeepAliveService::class.java))
                                    context.stopService(Intent(context, com.xingyuel.cockpit.music.UnifiedMusicService::class.java))
                                }
                                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                if (launch != null) context.startActivity(launch)
                                (context as? Activity)?.finishAndRemoveTask()
                                android.os.Process.killProcess(android.os.Process.myPid())
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("重启", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF991B1B))
                            .bubbleClickable {
                                runCatching {
                                    context.stopService(Intent(context, com.xingyuel.cockpit.boot.AutoWakeService::class.java))
                                    context.stopService(Intent(context, com.xingyuel.cockpit.boot.CockpitKeepAliveService::class.java))
                                    context.stopService(Intent(context, com.xingyuel.cockpit.music.UnifiedMusicService::class.java))
                                }
                                (context as? Activity)?.finishAndRemoveTask()
                                android.os.Process.killProcess(android.os.Process.myPid())
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("彻底退出", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFEF4444))
                            .bubbleClickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("关闭 ✕", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (activeTab == 3) {
                val procLines by com.xingyuel.cockpit.storage.ProcessLogStore.lines.collectAsState()
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.bgCard)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "运行进程诊断日志（${procLines.size} 条 · 排查音乐自动暂停/焦点抢占）",
                            color = palette.modalTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF0EA5E9))
                                    .bubbleClickable {
                                        val linkSt = com.xingyuel.cockpit.link.CarPhoneLinkManager.state.value
                                        if (!linkSt.wifiConnected && !linkSt.btConnected) {
                                            onToast("请先连接手机通道（Wi-Fi 或蓝牙），即可一键传回手机")
                                        } else {
                                            val txt = com.xingyuel.cockpit.storage.ProcessLogStore.exportReport(context)
                                            val outFile = java.io.File(context.cacheDir, "binz_process_log_${System.currentTimeMillis()}.txt")
                                            outFile.writeText(txt, Charsets.UTF_8)
                                            com.xingyuel.cockpit.link.CarPhoneLinkManager.sendFile(context, outFile, "log")
                                            onToast("已通过双机通道发送进程日志到手机")
                                        }
                                    }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text("发到手机", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.accent)
                                    .bubbleClickable {
                                        val txt = com.xingyuel.cockpit.storage.ProcessLogStore.exportReport(context)
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(txt))
                                        onToast("已复制完整进程诊断日志（共 ${procLines.size} 条）")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text("一键复制", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.bgPanel)
                                    .bubbleClickable {
                                        com.xingyuel.cockpit.storage.ProcessLogStore.clear(context)
                                        onToast("已清空进程日志")
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("清空", color = palette.modalTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bgMain.copy(alpha = 0.6f))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = if (procLines.isEmpty()) "暂无运行事件记录（播放音乐或切换通道后会自动记录）" else procLines.asReversed().joinToString("\n"),
                            color = palette.modalTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else if (activeTab == 2) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.bgCard)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("外接蓝牙 OBD2（备用扩展通道）", color = palette.modalTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("当前状态：$obdStatus · 2021款星越L 已原生直连 ECARX，一般无需额外插 OBD2", color = palette.modalTextSecondary, fontSize = 11.sp)
                        }
                        if (obdJobActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFFEF4444))
                                    .bubbleClickable { onDisconnectObd() }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("断开连接", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.accent)
                                    .bubbleClickable { onScanBtDevices() }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("扫描已配对蓝牙", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (btDevices.isNotEmpty() && !obdJobActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            btDevices.take(5).forEach { dev ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.accentSoft)
                                        .border(1.dp, palette.accent, RoundedCornerShape(50))
                                        .bubbleClickable { onConnectBtDevice(dev) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("连 ${dev.name}", color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                ServiceStatusGridBody(
                    cards = if (activeTab == 0) serviceCards else permCards,
                    showAdbRepairBtn = activeTab == 1,
                    adbConnected = adbConnected,
                    missingCount = missingCount,
                    palette = palette,
                    onRepairClick = {
                        if (!adbConnected) {
                            onConnectLocalAdb()
                        } else {
                            scope.launch {
                                adbClient.grantAccessibilityService(context.packageName, "com.xingyuel.cockpit.bridge.CockpitAccessibilityService")
                                adbClient.grantNotificationListener(context.packageName, "com.xingyuel.cockpit.bridge.CockpitNotificationListener")
                                adbClient.grantOverlayPermission(context.packageName)
                                adbClient.grantWriteSettings(context.packageName)
                                delay(300)
                                onBumpPermTick()
                                onToast("已完成 ADB 一键修复！")
                            }
                        }
                    }
                )
            }
        }
    }
}


@Composable
private fun BottomCompactNavBar(
    tabs: List<CockpitTab>,
    activeTab: CockpitTab,
    onSelectTab: (CockpitTab) -> Unit,
    onCheckUpdate: () -> Unit,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    navActiveBg: Color,
    navActiveText: Color,
    accent: Color
) {
    val context = LocalContext.current
    val verStr = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrDefault("13.6.0")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgPanel)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { tab ->
            val selected = tab == activeTab
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (selected) navActiveBg else Color.Transparent)
                    .bubbleClickable { onSelectTab(tab) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${tab.icon} ${tab.title}",
                    color = if (selected) navActiveText else textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(accent.copy(alpha = 0.14f))
                .bubbleClickable { onCheckUpdate() }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "V$verStr 更新",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
