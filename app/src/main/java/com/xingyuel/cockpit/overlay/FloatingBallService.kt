package com.xingyuel.cockpit.overlay

import android.animation.ValueAnimator
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.xingyuel.cockpit.MainActivity
import kotlin.math.abs

/**
 * 悬浮小白点与主界面之间的轻量桥接：
 * 当 MainActivity 处于活跃状态时注册回调，提供「仪表投射」「空调开关」直控能力。
 */
object FloatingBallActions {
    @Volatile var onToggleCast: (() -> Unit)? = null
    @Volatile var isCasting: (() -> Boolean)? = null
    @Volatile var onToggleHvac: (() -> Unit)? = null
    @Volatile var isHvacOn: (() -> Boolean?)? = null
    @Volatile var onOpenAiVoice: (() -> Unit)? = null
}

/**
 * 苹果 AssistiveTouch 风格「小白点」悬浮球：
 * - 可自由拖动，松手自动贴附左/右屏幕边缘
 * - 16dp 误触阈值区分拖动与轻点
 * - 轻点展开快捷圆角菜单：回小助手 / 仪表投射 / 空调开关 / 播放暂停 / 下一首 / 隐藏球
 */
class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var ballView: View? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var menuView: View? = null
    private var snapAnimator: ValueAnimator? = null
    private var menuExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()
        val edgeMarginPx = (8 * density).toInt()
        val topBottomSafePx = (24 * density).toInt()
        val touchSlopPx = 16f * density

        val outerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(185, 24, 28, 36))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(120, 255, 255, 255))
        }
        val innerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(235, 255, 255, 255))
        }

        val container = FrameLayout(this).apply {
            background = outerBg
            val innerSize = (24 * density).toInt()
            val dot = View(this@FloatingBallService).apply {
                background = innerBg
            }
            addView(dot, FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER))
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = edgeMarginPx
            y = (180 * density).toInt()
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        container.setOnTouchListener { _, event ->
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                        moved = true
                        if (menuExpanded) dismissMenu()
                    }
                    if (moved) {
                        params.x = (startX + dx.toInt()).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(topBottomSafePx, (screenH - sizePx - topBottomSafePx).coerceAtLeast(topBottomSafePx))
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (menuExpanded) dismissMenu() else showMenu(overlayType, density, sizePx)
                    } else if (moved) {
                        val centerX = params.x + sizePx / 2
                        val targetX = if (centerX < screenW / 2) {
                            edgeMarginPx
                        } else {
                            (screenW - sizePx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                        }
                        snapAnimator?.cancel()
                        snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
                            duration = 220L
                            interpolator = DecelerateInterpolator()
                            addUpdateListener { anim ->
                                params.x = anim.animatedValue as Int
                                runCatching { windowManager?.updateViewLayout(container, params) }
                            }
                            start()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        ballView = container
        ballParams = params
        runCatching { windowManager?.addView(container, params) }
    }

    private fun showMenu(overlayType: Int, density: Float, ballSizePx: Int) {
        dismissMenu()
        val wm = windowManager ?: return
        val bp = ballParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val panelWidthPx = (248 * density).toInt()
        val panelGapPx = (10 * density).toInt()
        val panelHeightEstPx = (158 * density).toInt()
        val safeMarginPx = (12 * density).toInt()

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(Color.argb(232, 22, 26, 34))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(95, 255, 255, 255))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            val pad = (10 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val isCastingNow = FloatingBallActions.isCasting?.invoke() == true
        val isHvacOnNow = FloatingBallActions.isHvacOn?.invoke()

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val cellGap = (8 * density).toInt()
        fun addBtn(row: LinearLayout, icon: String, label: String, active: Boolean = false, isLastInRow: Boolean = false, onClick: () -> Unit) {
            val btnBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                if (active) {
                    setColor(Color.argb(220, 52, 199, 89))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(120, 255, 255, 255))
                } else {
                    setColor(Color.argb(120, 52, 58, 70))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(45, 255, 255, 255))
                }
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = btnBg
                val vPad = (9 * density).toInt()
                setPadding((4 * density).toInt(), vPad, (4 * density).toInt(), vPad)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dismissMenu()
                    onClick()
                }
            }
            val iconTv = TextView(this).apply {
                text = icon
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            val labelTv = TextView(this).apply {
                text = label
                textSize = 10.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(if (active) Color.WHITE else Color.argb(235, 240, 244, 250))
            }
            cell.addView(iconTv)
            cell.addView(labelTv)
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (!isLastInRow) rightMargin = cellGap
            }
            row.addView(cell, lp)
        }

        // 第一排：回小助手 / 仪表投射 / 空调开关
        addBtn(row1, "🎤", "AI语音", active = true) {
            val aiCb = FloatingBallActions.onOpenAiVoice
            openMainActivity()
            if (aiCb != null) {
                aiCb.invoke()
            }
        }
        addBtn(row1, "▣", if (isCastingNow) "停止投射" else "仪表投射", active = isCastingNow) {
            val cb = FloatingBallActions.onToggleCast
            if (cb != null) {
                cb.invoke()
            } else {
                openMainActivity()
                Toast.makeText(this, "已打开小助手，请点击「仪表投射」", Toast.LENGTH_SHORT).show()
            }
        }
        addBtn(
            row1,
            "❄",
            when (isHvacOnNow) {
                true -> "空调开"
                false -> "空调关"
                null -> "空调开关"
            },
            active = isHvacOnNow == true,
            isLastInRow = true
        ) {
            val cb = FloatingBallActions.onToggleHvac
            if (cb != null) {
                cb.invoke()
            } else {
                openMainActivity()
                Toast.makeText(this, "已打开小助手，请在「车控」中操作空调", Toast.LENGTH_SHORT).show()
            }
        }

        // 第二排：播放暂停 / 下一首 / 隐藏球
        addBtn(row2, "⏯", "播放/暂停") { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        addBtn(row2, "⏭", "下一首") { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
        addBtn(row2, "×", "隐藏球", isLastInRow = true) { stopSelf() }

        root.addView(row1, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(
            row2,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = cellGap
            }
        )

        val ballOnLeft = (bp.x + ballSizePx / 2) < screenW / 2
        val menuX = if (ballOnLeft) {
            (bp.x + ballSizePx + panelGapPx).coerceAtMost((screenW - panelWidthPx - safeMarginPx).coerceAtLeast(safeMarginPx))
        } else {
            (bp.x - panelWidthPx - panelGapPx).coerceAtLeast(safeMarginPx)
        }
        val menuY = (bp.y + ballSizePx / 2 - panelHeightEstPx / 2)
            .coerceIn(safeMarginPx, (screenH - panelHeightEstPx - safeMarginPx).coerceAtLeast(safeMarginPx))

        val menuParams = WindowManager.LayoutParams(
            panelWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = menuX
            y = menuY
        }

        menuView = root
        menuExpanded = true
        runCatching { wm.addView(root, menuParams) }
    }

    private fun dismissMenu() {
        menuView?.let { v -> runCatching { windowManager?.removeView(v) } }
        menuView = null
        menuExpanded = false
    }

    private fun openMainActivity() {
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(launch) }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        runCatching {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            val now = android.os.SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    override fun onDestroy() {
        snapAnimator?.cancel()
        snapAnimator = null
        dismissMenu()
        ballView?.let { v -> runCatching { windowManager?.removeView(v) } }
        ballView = null
        ballParams = null
        super.onDestroy()
    }
}
