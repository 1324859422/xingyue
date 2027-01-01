package com.xingyuel.cockpit.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.automation.AutomationPrefs

/**
 * 开机与 STR 休眠唤醒接收器（V15.98）：
 * 新增「投屏状态持久化恢复」：仅当上次处于投屏中且用户未主动关闭时，自动拉起保活服务与主界面恢复投屏。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            action == "com.ecarx.action.WAKEUP" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!supported) return

        val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        AutomationPrefs.init(context)
        if (prefs.getBoolean("auto_wake_enabled", false) || AutomationPrefs.hasAnyActiveAutomation()) {
            AutoWakeService.start(context)
        }

        val shouldRestoreCast = prefs.getBoolean("cast_active", false) &&
            !prefs.getBoolean("cast_user_closed", false)
        if (shouldRestoreCast) {
            CockpitKeepAliveService.startSafely(context)
        }

        val isPackageUpdated = action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (isPackageUpdated || prefs.getBoolean("auto_start", false) || shouldRestoreCast) {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                if (shouldRestoreCast) {
                    putExtra("restore_cast_from_boot", true)
                }
            }
            if (isPackageUpdated) {
                runCatching { context.startActivity(launch) }
            } else {
                // V17.15 延迟 4 秒拉起主界面，避免开机抢占窗口焦点导致原车 360/泊车服务未就绪
                val pending = goAsync()
                val appCtx = context.applicationContext
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    runCatching { appCtx.startActivity(launch) }
                    runCatching { pending.finish() }
                }, 4000L)
            }
        }
    }
}
