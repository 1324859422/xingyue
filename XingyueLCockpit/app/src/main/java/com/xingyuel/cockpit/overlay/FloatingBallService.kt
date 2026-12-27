package com.xingyuel.cockpit.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.xingyuel.cockpit.MainActivity
import kotlin.math.abs

/**
 * 苹果风「小白点」悬浮球：半透明圆润设计，可自由拖动，轻点一键回到星越L 银河小助手。
 */
class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var ballView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()

        val outerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(170, 28, 32, 40))
            setStroke((1.5f * density).toInt(), Color.argb(110, 255, 255, 255))
        }
        val innerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(230, 255, 255, 255))
        }

        val container = FrameLayout(this).apply {
            background = outerBg
            val innerSize = (24 * density).toInt()
            val dot = View(this@FloatingBallService).apply {
                background = innerBg
            }
            addView(dot, FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER))
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (180 * density).toInt()
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    runCatching { windowManager?.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val launch = Intent(this@FloatingBallService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        runCatching { startActivity(launch) }
                    }
                    true
                }
                else -> false
            }
        }

        ballView = container
        runCatching { windowManager?.addView(container, params) }
    }

    override fun onDestroy() {
        ballView?.let { v -> runCatching { windowManager?.removeView(v) } }
        ballView = null
        super.onDestroy()
    }
}
