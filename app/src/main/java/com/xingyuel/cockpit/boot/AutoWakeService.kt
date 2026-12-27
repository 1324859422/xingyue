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

/**
 * 星越L 休眠唤醒保活服务：
 * 专门解决星越L日常上下车浅休眠（不发 BOOT_COMPLETED）问题，
 * 监听通电亮屏广播（ACTION_SCREEN_ON / USER_PRESENT），自动把 Binz小助手 拉到最前台。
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

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val act = intent?.action ?: return
            if (act == Intent.ACTION_SCREEN_ON || act == Intent.ACTION_USER_PRESENT) {
                val prefs = getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
                if (prefs.getBoolean("auto_wake_enabled", false)) {
                    runCatching {
                        val launch = Intent(this@AutoWakeService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(launch)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startQuietForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching { registerReceiver(wakeReceiver, filter) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(wakeReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startQuietForeground() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val ch = NotificationChannel(CHANNEL_ID, "Binz小助手上车唤醒服务", NotificationManager.IMPORTANCE_MIN)
                nm.createNotificationChannel(ch)
                val notif = Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("Binz小助手 · 上车自动唤醒已开启")
                    .setContentText("检测到通电亮屏时自动拉起车机桌面")
                    .setSmallIcon(android.R.drawable.ic_menu_compass)
                    .build()
                startForeground(NOTIF_ID, notif)
            }
        }
    }
}
