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
import androidx.compose.ui.graphics.toArgb
import com.xingyuel.cockpit.car.VehicleSnapshot

/**
 * 仪表盘副屏投射界面（基于 Android 标准 Presentation）
 * 星越L KX11 实测 Display 2 为 1920x1080，上半 1920x720 为仪表盘区域。
 * 实际测试请务必在驻车 P 挡下进行，避免遮挡原车故障灯与转向灯。
 */
class ClusterPresentation(
    context: Context,
    display: Display,
    private var skin: ClusterSkin = ClusterSkinCatalog.builtInSkins.first()
) : Presentation(context, display) {

    private lateinit var rootLayout: LinearLayout
    private lateinit var titleText: TextView
    private lateinit var speedText: TextView
    private lateinit var metaText: TextView
    private lateinit var subText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(skin.bgStart.toArgb())
            setPadding(48, 28, 48, 28)
        }

        titleText = TextView(context).apply {
            text = skin.title
            textSize = 16f
            setTextColor(skin.textSecondary.toArgb())
            gravity = Gravity.CENTER
        }

        speedText = TextView(context).apply {
            text = "0"
            textSize = 98f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(skin.accent.toArgb())
            gravity = Gravity.CENTER
        }

        metaText = TextView(context).apply {
            text = "KM/H · P 挡"
            textSize = 20f
            setTextColor(skin.textSecondary.toArgb())
            gravity = Gravity.CENTER
        }

        subText = TextView(context).apply {
            text = "RPM 820  |  12.6 V  |  水温 86 °C"
            textSize = 22f
            setTextColor(skin.textPrimary.toArgb())
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }

        rootLayout.addView(titleText)
        rootLayout.addView(speedText)
        rootLayout.addView(metaText)
        rootLayout.addView(subText)
        setContentView(rootLayout)
    }

    fun updateSkin(newSkin: ClusterSkin) {
        skin = newSkin
        if (!::rootLayout.isInitialized) return
        rootLayout.setBackgroundColor(skin.bgStart.toArgb())
        titleText.text = skin.title
        titleText.setTextColor(skin.textSecondary.toArgb())
        speedText.setTextColor(skin.accent.toArgb())
        metaText.setTextColor(skin.textSecondary.toArgb())
        subText.setTextColor(skin.textPrimary.toArgb())
    }

    fun updateSnapshot(s: VehicleSnapshot) {
        if (!::speedText.isInitialized) return
        speedText.text = s.speedKmh.toString()
        metaText.text = "KM/H · ${s.gear} 挡"
        subText.text = "RPM ${s.rpm}  |  ${String.format("%.1f", s.voltage)} V  |  水温 ${s.coolantC} °C"
    }
}
