package com.xingyuel.cockpit.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.car.VehicleSnapshot
import java.util.Locale
import kotlin.math.abs

/**
 * V15.47.0 360° 全景影像左侧停泊助手竖条
 * - 实车隐藏左侧导航栏后，360° 全景画面左边缘会露出约 140~160px 的空隙；
 * - 无障碍检测到 360° 全景窗口打开时，自动在该空隙贴边弹出暗色毛玻璃竖条，展示实时挡位/车速/转角/胎压与停泊快捷键；
 * - 退出 360° 窗口时自动收起，也支持手动点「✕」临时关闭，不抢占 360° 画面触摸焦点。
 */
object AvmSideDockController {
    private const val PREFS = "xyl_prefs"
    private const val KEY_ENABLED = "avm_side_dock_enabled"
    private const val KEY_KEYWORDS = "avm_side_dock_keywords"
    private const val DEFAULT_KEYWORDS = "avm,360,panorama,surround,rearview,ecarx.avm,geely.avm,camera.avm"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var dockView: View? = null
    private var refreshRunnable: Runnable? = null

    @Volatile
    var latestSnapshot: VehicleSnapshot = VehicleSnapshot()
        private set

    @Volatile
    var onCustomAction: ((String) -> Unit)? = null

    private var savedMusicVol: Int = -1
    private var volumeDucked: Boolean = false
    private var lastAutoShowMs: Long = 0L

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) dismiss(ctx)
    }

    fun isShowing(): Boolean = dockView != null

    fun updateSnapshot(snapshot: VehicleSnapshot) {
        latestSnapshot = snapshot
    }

    fun onWindowChanged(ctx: Context, pkg: String?, cls: String?) {
        if (!isEnabled(ctx)) return
        val p = pkg.orEmpty().lowercase(Locale.US)
        val c = cls.orEmpty().lowercase(Locale.US)
        if (p.isBlank() || p == ctx.packageName.lowercase(Locale.US)) return

        val keywords = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_KEYWORDS, DEFAULT_KEYWORDS)
            .orEmpty()
            .split(',', '，')
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.length >= 3 }

        val combined = "$p/$c"
        val isAvm = keywords.any { combined.contains(it) }
        if (isAvm) {
            val now = System.currentTimeMillis()
            if (dockView == null && now - lastAutoShowMs > 800L) {
                lastAutoShowMs = now
                mainHandler.post { show(ctx.applicationContext) }
            }
        } else if (dockView != null && p != "com.android.systemui") {
            // 切换到其他应用时自动收起
            dismiss(ctx.applicationContext)
        }
    }

    fun show(ctx: Context) {
        if (dockView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) return
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt() }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(14), dp(8), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(182, 12, 18, 30), Color.argb(192, 8, 13, 22))
            ).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.argb(100, 56, 189, 248))
            }
        }

        // 1. 顶部标题 + 关闭钮
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val titleTv = TextView(ctx).apply {
            text = "360 停泊"
            setTextColor(Color.rgb(125, 211, 252))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeTv = TextView(ctx).apply {
            text = "✕"
            setTextColor(Color.argb(210, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { dismiss(ctx) }
        }
        topRow.addView(titleTv)
        topRow.addView(closeTv)
        root.addView(topRow)

        fun spacer(h: Int) = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(h))
        }

        fun cardBg(fill: Int, stroke: Int = Color.argb(60, 255, 255, 255), radiusDp: Int = 12) =
            GradientDrawable().apply {
                cornerRadius = dp(radiusDp).toFloat()
                setColor(fill)
                setStroke(dp(1), stroke)
            }

        root.addView(spacer(10))

        // 2. 实时挡位 + 车速 + 转角卡片
        val teleCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(10), dp(6), dp(10))
            background = cardBg(Color.argb(180, 22, 34, 56), Color.argb(110, 56, 189, 248), 14)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val gearTv = TextView(ctx).apply {
            text = "P"
            setTextColor(Color.rgb(56, 189, 248))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val speedTv = TextView(ctx).apply {
            text = "0 km/h"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val steerTv = TextView(ctx).apply {
            text = "转角 0°"
            setTextColor(Color.rgb(148, 163, 184))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            gravity = Gravity.CENTER
        }
        teleCard.addView(gearTv)
        teleCard.addView(speedTv)
        teleCard.addView(spacer(2))
        teleCard.addView(steerTv)
        root.addView(teleCard)

        root.addView(spacer(8))

        // 3. 紧凑 2x2 胎压速览
        val tpmsCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(7), dp(6), dp(7))
            background = cardBg(Color.argb(150, 18, 28, 46), Color.argb(65, 255, 255, 255), 12)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val tpmsTitle = TextView(ctx).apply {
            text = "胎压 (Bar)"
            setTextColor(Color.rgb(148, 163, 184))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val tpmsRow1 = TextView(ctx).apply {
            text = "--  --"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val tpmsRow2 = TextView(ctx).apply {
            text = "--  --"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        tpmsCard.addView(tpmsTitle)
        tpmsCard.addView(spacer(2))
        tpmsCard.addView(tpmsRow1)
        tpmsCard.addView(tpmsRow2)
        root.addView(tpmsCard)

        root.addView(spacer(10))

        // 4. 快捷操作按钮
        fun makeActionBtn(label: String, fill: Int, textColor: Int = Color.WHITE, onClick: () -> Unit): TextView {
            return TextView(ctx).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                background = cardBg(fill, Color.argb(95, 255, 255, 255), 11)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                setOnClickListener { onClick() }
            }
        }

        val duckBtn = makeActionBtn("一键降音", Color.argb(200, 37, 99, 235)) {}
        duckBtn.setOnClickListener {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@setOnClickListener
            runCatching {
                if (!volumeDucked) {
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    savedMusicVol = cur
                    val target = (cur / 4).coerceAtLeast(1)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    volumeDucked = true
                    duckBtn.text = "恢复音量"
                    duckBtn.background = cardBg(Color.argb(220, 234, 88, 12), Color.argb(120, 255, 255, 255), 11)
                } else {
                    if (savedMusicVol >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVol, 0)
                    volumeDucked = false
                    duckBtn.text = "一键降音"
                    duckBtn.background = cardBg(Color.argb(200, 37, 99, 235), Color.argb(95, 255, 255, 255), 11)
                }
            }
        }
        root.addView(duckBtn)
        root.addView(spacer(7))

        val mirrorBtn = makeActionBtn("折后视镜", Color.argb(180, 30, 41, 59)) {
            onCustomAction?.invoke("TOGGLE_MIRROR")
        }
        root.addView(mirrorBtn)
        root.addView(spacer(7))

        val hazardBtn = makeActionBtn("双闪提醒", Color.argb(180, 30, 41, 59)) {
            onCustomAction?.invoke("TOGGLE_HAZARD")
        }
        root.addView(hazardBtn)
        root.addView(spacer(7))

        // 弹性留白，把「返回主页」贴到底部
        root.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        })

        val homeBtn = makeActionBtn("返回主页", Color.argb(215, 22, 163, 74)) {
            dismiss(ctx)
            runCatching {
                ctx.startActivity(
                    Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
        root.addView(homeBtn)

        val lp = WindowManager.LayoutParams(
            dp(110),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(6)
        }

        val added = runCatching {
            wm.addView(root, lp)
            true
        }.getOrDefault(false)
        if (!added) return

        dockView = root

        // 每 500ms 刷新一次实时数据
        val runnable = object : Runnable {
            override fun run() {
                if (dockView == null) return
                val s = latestSnapshot
                gearTv.text = s.gear.ifBlank { "P" }
                gearTv.setTextColor(
                    when (s.gear) {
                        "R" -> Color.rgb(248, 113, 113)
                        "D" -> Color.rgb(52, 211, 153)
                        "N" -> Color.rgb(251, 191, 36)
                        else -> Color.rgb(56, 189, 248)
                    }
                )
                speedTv.text = "${s.speedKmh ?: 0} km/h"
                val ang = s.steeringAngleRaw ?: 0f
                steerTv.text = when {
                    abs(ang) < 3f -> "已回正 0°"
                    ang > 0f -> "左转 ${ang.toInt()}°"
                    else -> "右转 ${abs(ang).toInt()}°"
                }
                fun fmt(v: Float?) = v?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
                tpmsRow1.text = "${fmt(s.tpmsFlBar)}  ${fmt(s.tpmsFrBar)}"
                tpmsRow2.text = "${fmt(s.tpmsRlBar)}  ${fmt(s.tpmsRrBar)}"
                val lowTire = listOfNotNull(s.tpmsFlBar, s.tpmsFrBar, s.tpmsRlBar, s.tpmsRrBar).any { it < 2.0f || it > 3.1f }
                val tireColor = if (lowTire) Color.rgb(248, 113, 113) else Color.WHITE
                tpmsRow1.setTextColor(tireColor)
                tpmsRow2.setTextColor(tireColor)
                mainHandler.postDelayed(this, 500L)
            }
        }
        refreshRunnable = runnable
        runnable.run()
    }

    fun dismiss(ctx: Context) {
        mainHandler.post {
            refreshRunnable?.let { mainHandler.removeCallbacks(it) }
            refreshRunnable = null
            val v = dockView ?: return@post
            dockView = null
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeViewImmediate(v) }
        }
    }
}
