package com.xingyuel.cockpit.cluster

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.xingyuel.cockpit.car.VehicleSnapshot

enum class ClusterTheme(val label: String, val accentHex: String, val bgHex: String) {
    TECH_BLUE("科技蓝光", "#00D4FF", "#050911"),
    SPORT_ORANGE("运动赛道", "#FF5C28", "#120806"),
    MINIMAL_WHITE("极简纯白", "#E2E8F0", "#080B10")
}

/**
 * 仪表盘副屏投射界面（基于 Android 标准 Presentation）
 * 注意：星越L KX11 实测 Display 2 为 1920x1080，其中上半 1920x720 为仪表盘区域。
 * 实际测试请务必在驻车 P 挡下进行，并避免遮挡原车故障灯与转向灯。
 */
class ClusterPresentation(
    context: Context,
    display: Display,
    private var theme: ClusterTheme = ClusterTheme.TECH_BLUE
) : Presentation(context, display) {

    private lateinit var rootLayout: LinearLayout
    private lateinit var speedText: TextView
    private lateinit var metaText: TextView
    private lateinit var subText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor(theme.bgHex))
            setPadding(48, 32, 48, 32)
        }

        speedText = TextView(context).apply {
            text = "0"
            textSize = 96f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(theme.accentHex))
            gravity = Gravity.CENTER
        }

        metaText = TextView(context).apply {
            text = "KM/H · P"
            textSize = 20f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        subText = TextView(context).apply {
            text = "RPM 820  |  12.6 V  |  86 °C"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        rootLayout.addView(speedText)
        rootLayout.addView(metaText)
        rootLayout.addView(subText)
        setContentView(rootLayout)
    }

    fun updateTheme(newTheme: ClusterTheme) {
        theme = newTheme
        if (!::rootLayout.isInitialized) return
        rootLayout.setBackgroundColor(Color.parseColor(theme.bgHex))
        speedText.setTextColor(Color.parseColor(theme.accentHex))
    }

    fun updateSnapshot(s: VehicleSnapshot) {
        if (!::speedText.isInitialized) return
        speedText.text = s.speedKmh.toString()
        metaText.text = "KM/H · ${s.gear}"
        subText.text = "RPM ${s.rpm}  |  ${String.format("%.1f", s.voltage)} V  |  水温 ${s.coolantC} °C"
    }
}
