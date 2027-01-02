package com.xingyuel.cockpit.boot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.R

/**
 * V15.89 前台常驻保活服务：
 * 降低手机（HyperOS）与车机（SA8155 Android 9）在后台回收 Binz小助手 进程的概率，
 * 保障实时通话 / 连续语音对话 / 仪表投射在切后台期间稳定在线。
 */
class CockpitKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wasKilledWhileCasting = (intent == null) && sp.getBoolean(KEY_CLUSTER_ACTIVE, false)
        if (wasKilledWhileCasting) {
            sp.edit().putBoolean(KEY_NEED_WHITELIST_HINT, true).apply()
        }
        val notif = buildNotification(wasKilledWhileCasting)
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
        return START_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Binz小助手 后台保活",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "保持语音助手、实时通话与车机数据在后台稳定运行"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(wasKilledWhileCasting: Boolean = false): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Binz小助手运行中")
            .setContentText(
                if (wasKilledWhileCasting) "仪表投射曾被系统清理中断，请将 Binz小助手 加入内存清理白名单"
                else "后台保活已开启 · 点击返回驾舱"
            )
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "binz_keep_alive_ch"
        private const val NOTIF_ID = 1589
        private const val PREFS = "binz_keepalive_prefs"
        private const val KEY_CLUSTER_ACTIVE = "cluster_casting_active"
        private const val KEY_NEED_WHITELIST_HINT = "need_whitelist_hint"

        fun markClusterCasting(context: Context, active: Boolean) {
            runCatching {
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_CLUSTER_ACTIVE, active)
                    .apply()
            }
        }

        fun consumeWhitelistHintIfNeeded(context: Context): Boolean {
            return runCatching {
                val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val needed = sp.getBoolean(KEY_NEED_WHITELIST_HINT, false)
                if (needed) sp.edit().putBoolean(KEY_NEED_WHITELIST_HINT, false).apply()
                needed
            }.getOrDefault(false)
        }

        fun startSafely(context: Context) {
            runCatching {
                val i = Intent(context, CockpitKeepAliveService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            }
        }
    }
}
