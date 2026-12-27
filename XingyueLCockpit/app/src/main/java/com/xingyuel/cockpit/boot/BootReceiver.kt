package com.xingyuel.cockpit.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xingyuel.cockpit.MainActivity

/**
 * 开机自启接收器（参考开源项目 Geely_Monjaro_Widgets / galaxylink-toolkit-racing）
 * 用户在设置里开启“开机自启动”后，车机启动完成时自动拉起主界面。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_start", false)) return

        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { context.startActivity(launch) }
    }
}
