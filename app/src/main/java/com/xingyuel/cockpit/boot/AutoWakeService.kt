package com.xingyuel.cockpit.boot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.automation.AutomationCallbacks
import com.xingyuel.cockpit.automation.AutomationEngine
import com.xingyuel.cockpit.automation.AutomationPrefs

/**
 * 星越L 休眠唤醒与车机联动后台保活服务（V14.8.3）：
 * - 监听通电亮屏 / STR 唤醒广播（ACTION_SCREEN_ON / USER_PRESENT / com.ecarx.action.WAKEUP）
 * - 后台托管 AutomationEngine，切到高德导航或熄屏后再亮屏也不会掉线。
 */
class AutoWakeService : Service() {
    companion object {
        private const val CHANNEL_ID = "binz_autowake"
        private const val NOTIF_ID = 9001

        fun start(context: Context) {
            val intent = Intent(context, AutoWakeService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, AutoWakeService::class.java)) }
        }
    }

    private val backgroundCallbacks = object : AutomationCallbacks {
        override fun onApplyUiNightMode(night: Boolean) {}
        override fun onRecoverClusterProjection() {
            bringMainToFront()
        }
        override fun onToggleClusterProjection() {
            bringMainToFront()
        }
        override fun onToggleDayNightTheme() {}
        override fun onGoHome() {
            runCatching {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(home)
            }
        }
        override fun onBringBinzToFront() {
            bringMainToFront()
        }
        override fun onRunConfiguredAutoLaunch() {}
        override fun onRunAdbCommand(cmd: String) {}
        override fun onShowHint(message: String) {}
    }

    private fun bringMainToFront() {
        runCatching {
            val launch = Intent(this@AutoWakeService, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(launch)
        }
    }

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val act = intent?.action ?: return
            if (act == Intent.ACTION_SCREEN_ON ||
                act == Intent.ACTION_USER_PRESENT ||
                act == "com.ecarx.action.WAKEUP"
            ) {
                ensureAutomationAlive()
                val prefs = getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
                if (prefs.getBoolean("auto_wake_enabled", false)) {
                    bringMainToFront()
                }
            }
        }
    }

    private fun ensureAutomationAlive() {
        AutomationPrefs.init(applicationContext)
        if (AutomationPrefs.hasAnyActiveAutomation() && !AutomationEngine.isRunning()) {
            runCatching { AutomationEngine.start(applicationContext, backgroundCallbacks) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startQuietForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction("com.ecarx.action.WAKEUP")
        }
        runCatching { registerReceiver(wakeReceiver, filter) }
        ensureAutomationAlive()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startQuietForeground()
        ensureAutomationAlive()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(wakeReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startQuietForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val ch = NotificationChannel(CHANNEL_ID, "Binz小助手车机保活与唤醒服务", NotificationManager.IMPORTANCE_MIN)
                nm.createNotificationChannel(ch)
            }
        }
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Binz小助手 · 后台保活与唤醒已开启")
                .setContentText("监听通电亮屏与车机联动状态")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Binz小助手 · 后台保活与唤醒已开启")
                .setContentText("监听通电亮屏与车机联动状态")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        }
        // Android 14+ / 17 要求显式传入与 Manifest 一致的 foregroundServiceType，避免 ForegroundServiceDidNotStartInTimeException
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!promoted) {
            runCatching { startForeground(NOTIF_ID, notif) }
        }
    }
}
