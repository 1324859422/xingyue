package com.xingyuel.cockpit.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.automation.AutomationPrefs

/**
 * 开机与 STR 休眠唤醒接收器（V14.8.3）：
 * 支持标准开机、快启、吉利 STR 浅休眠唤醒（com.ecarx.action.WAKEUP）及应用更新后自恢复。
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
        val isPackageUpdated = action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (isPackageUpdated || prefs.getBoolean("auto_start", false)) {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            runCatching { context.startActivity(launch) }
        }
    }
}
