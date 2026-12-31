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
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.automation.AdvancedVhalBridge
import com.xingyuel.cockpit.automation.GeelyNaviBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 智能悬浮球（红绿灯读秒二合一）与主界面之间的轻量桥接
 */
object FloatingBallActions {
    @Volatile var onToggleCast: (() -> Unit)? = null
    @Volatile var isCasting: (() -> Boolean)? = null
    @Volatile var onToggleHvac: (() -> Unit)? = null
    @Volatile var isHvacOn: (() -> Boolean?)? = null
    @Volatile var onOpenAiVoice: (() -> Unit)? = null
    @Volatile var onGoHome: (() -> Unit)? = null
    @Volatile var onOpen360: (() -> Unit)? = null
    @Volatile var onToggleDayNight: (() -> Unit)? = null
    @Volatile var onOpenSeatHvac: (() -> Unit)? = null
    @Volatile var onSetBrightness: ((Float) -> Unit)? = null
    @Volatile var getBrightness: (() -> Float)? = null
    @Volatile var getSpeedGearText: (() -> String)? = null
    @Volatile var trafficLightEnabled: Boolean = true
    @Volatile var ballAlpha: Float = 0.78f
    @Volatile var quickActions: List<String> = listOf("回桌面", "360全景", "静音", "日夜", "座椅/空调", "回Binz")
}

/**
 * V16.70 智能悬浮球（红绿灯读秒二合一）：
 * 1. 平时收起：约 46dp 半透明贴边圆球 (◉)，支持自由拖动与边缘吸附
 * 2. 遇红绿灯自动变形：极简竖胶囊（红/黄/绿灯圆点 + 倒计时秒数）
 * 3. 点击展开毛玻璃小方块：车速/挡位 + 时间 + 自定义快捷按钮 + 亮度/音量双滑条
 */
class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var ballView: FrameLayout? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var menuView: View? = null
    private var snapAnimator: ValueAnimator? = null
    private var menuExpanded = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var normalDotView: View? = null
    private var trafficContainer: LinearLayout? = null
    private var trafficDotView: View? = null
    private var trafficSecView: TextView? = null
    private var ballBgDrawable: GradientDrawable? = null
    private var isTrafficMode = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val ballW = (46 * density).toInt()
        val normalH = (46 * density).toInt()
        val trafficH = (74 * density).toInt()
        val edgeMarginPx = (8 * density).toInt()
        val topBottomSafePx = (24 * density).toInt()
        val touchSlopPx = 16f * density

        val outerBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(Color.argb(195, 22, 26, 36))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(135, 255, 255, 255))
        }
        ballBgDrawable = outerBg

        val innerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(235, 255, 255, 255))
        }
        val dotView = View(this).apply { background = innerBg }
        normalDotView = dotView

        val tlDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(34, 197, 94))
            }
        }
        trafficDotView = tlDot
        val tlText = TextView(this).apply {
            text = "18"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }
        trafficSecView = tlText

        val tlBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            val dotSz = (12 * density).toInt()
            addView(tlDot, LinearLayout.LayoutParams(dotSz, dotSz).apply {
                bottomMargin = (4 * density).toInt()
            })
            addView(tlText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        trafficContainer = tlBox

        val container = FrameLayout(this).apply {
            background = outerBg
            alpha = FloatingBallActions.ballAlpha.coerceIn(0.35f, 1.0f)
            val innerSize = (20 * density).toInt()
            addView(dotView, FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER))
            addView(tlBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            ballW,
            normalH,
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
            val curH = params.height
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    container.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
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
                        params.x = (startX + dx.toInt()).coerceIn(0, (screenW - ballW).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(topBottomSafePx, (screenH - curH - topBottomSafePx).coerceAtLeast(topBottomSafePx))
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    container.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.6f)).setDuration(180L).start()
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (menuExpanded) dismissMenu() else showMenu(overlayType, density, ballW)
                    } else if (moved) {
                        val centerX = params.x + ballW / 2
                        val targetX = if (centerX < screenW / 2) {
                            edgeMarginPx
                        } else {
                            (screenW - ballW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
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

        // 监听红绿灯倒计时，自动在圆球与读秒竖胶囊之间平滑变形
        serviceScope.launch {
            GeelyNaviBridge.snapshot.collectLatest { navi ->
                val showTl = FloatingBallActions.trafficLightEnabled &&
                    navi.trafficLightCountdown > 0 &&
                    navi.trafficLightStatus in listOf(2, 5, 8)
                container.alpha = if (showTl) 0.96f else FloatingBallActions.ballAlpha.coerceIn(0.35f, 1.0f)
                if (showTl) {
                    val tlCol = when (navi.trafficLightStatus) {
                        2 -> Color.rgb(239, 68, 68)
                        8 -> Color.rgb(245, 158, 11)
                        else -> Color.rgb(34, 197, 94)
                    }
                    (tlDot.background as? GradientDrawable)?.setColor(tlCol)
                    tlText.text = navi.trafficLightCountdown.coerceAtMost(999).toString()
                    if (!isTrafficMode) {
                        isTrafficMode = true
                        dotView.visibility = View.GONE
                        tlBox.visibility = View.VISIBLE
                        params.height = trafficH
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                } else if (isTrafficMode) {
                    isTrafficMode = false
                    tlBox.visibility = View.GONE
                    dotView.visibility = View.VISIBLE
                    params.height = normalH
                    runCatching { windowManager?.updateViewLayout(container, params) }
                }
            }
        }
    }

    private fun showMenu(overlayType: Int, density: Float, ballSizePx: Int) {
        dismissMenu()
        val wm = windowManager ?: return
        val bp = ballParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val panelWidthPx = (272 * density).toInt()
        val panelGapPx = (10 * density).toInt()
        val panelHeightEstPx = (240 * density).toInt()
        val safeMarginPx = (12 * density).toInt()

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20f * density
            setColor(Color.argb(238, 20, 24, 34))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(105, 255, 255, 255))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
            alpha = 0f
            scaleX = 0.90f
            scaleY = 0.90f
        }

        // 顶部状态栏：车速 · 挡位 + 当前时间
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val speedGear = FloatingBallActions.getSpeedGearText?.invoke() ?: "待机 · P"
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val btm = (8 * density).toInt()
            setPadding(0, 0, 0, btm)
        }
        val speedTv = TextView(this).apply {
            text = speedGear
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val timeTv = TextView(this).apply {
            text = timeStr
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            setTextColor(Color.argb(185, 220, 228, 240))
        }
        headerRow.addView(speedTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(timeTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(headerRow)

        val cellGap = (7 * density).toInt()
        val am = getSystemService(AUDIO_SERVICE) as AudioManager

        fun addBtn(row: LinearLayout, icon: String, label: String, active: Boolean = false, isLastInRow: Boolean = false, onClick: () -> Unit) {
            val btnBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                if (active) {
                    setColor(Color.argb(220, 14, 165, 233))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(130, 255, 255, 255))
                } else {
                    setColor(Color.argb(135, 48, 54, 68))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(45, 255, 255, 255))
                }
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = btnBg
                val vPad = (8 * density).toInt()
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
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            val labelTv = TextView(this).apply {
                text = label
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.argb(240, 244, 248, 255))
            }
            cell.addView(iconTv)
            cell.addView(labelTv)
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (!isLastInRow) rightMargin = cellGap
            }
            row.addView(cell, lp)
        }

        val actions = FloatingBallActions.quickActions.ifEmpty {
            listOf("回桌面", "360全景", "静音", "日夜", "座椅/空调", "回Binz")
        }
        val rows = actions.chunked(3)
        rows.forEach { chunk ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            chunk.forEachIndexed { idx, act ->
                val isLast = idx == chunk.lastIndex
                when (act) {
                    "回桌面" -> addBtn(r, "⌂", "回桌面", isLastInRow = isLast) {
                        FloatingBallActions.onGoHome?.invoke() ?: run {
                            val home = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { startActivity(home) }
                        }
                    }
                    "360全景" -> addBtn(r, "◎", "360全景", isLastInRow = isLast) {
                        FloatingBallActions.onOpen360?.invoke() ?: run {
                            AdvancedVhalBridge.launchAvm360(this)
                        }
                    }
                    "静音" -> {
                        val isMuted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.isStreamMute(AudioManager.STREAM_MUSIC) else false
                        addBtn(r, if (isMuted) "🔇" else "🔊", if (isMuted) "取消静音" else "静音", active = isMuted, isLastInRow = isLast) {
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    am.adjustStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        if (isMuted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE,
                                        0
                                    )
                                }
                            }
                        }
                    }
                    "日夜" -> addBtn(r, "◐", "日夜切换", isLastInRow = isLast) {
                        FloatingBallActions.onToggleDayNight?.invoke() ?: openMainActivity()
                    }
                    "座椅/空调" -> addBtn(r, "❄", "座椅/空调", isLastInRow = isLast) {
                        FloatingBallActions.onOpenSeatHvac?.invoke() ?: openMainActivity()
                    }
                    "回Binz" -> addBtn(r, "✦", "回Binz", active = true, isLastInRow = isLast) {
                        openMainActivity()
                    }
                    "AI语音" -> addBtn(r, "🎤", "AI语音", active = true, isLastInRow = isLast) {
                        val cb = FloatingBallActions.onOpenAiVoice
                        openMainActivity()
                        cb?.invoke()
                    }
                    "播放/暂停" -> addBtn(r, "⏯", "播放/暂停", isLastInRow = isLast) {
                        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    }
                    else -> addBtn(r, "×", "隐藏球", isLastInRow = isLast) { stopSelf() }
                }
            }
            root.addView(r, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = cellGap
            })
        }

        // 底部双滑条：☀ 亮度 & 🔊 音量
        fun addSliderRow(icon: String, initPct: Int, onProgress: (Int) -> Unit) {
            val sr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (2 * density).toInt())
            }
            val icTv = TextView(this).apply {
                text = icon
                textSize = 13f
                setTextColor(Color.WHITE)
                setPadding(0, 0, (6 * density).toInt(), 0)
            }
            val sb = SeekBar(this).apply {
                max = 100
                progress = initPct.coerceIn(0, 100)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) onProgress(progress)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            sr.addView(icTv)
            sr.addView(sb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(sr, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val curBrightPct = ((FloatingBallActions.getBrightness?.invoke() ?: 0.9f) * 100).toInt()
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVolPct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / maxVol

        addSliderRow("☀", curBrightPct) { pct ->
            FloatingBallActions.onSetBrightness?.invoke((pct / 100f).coerceIn(0.12f, 1.0f))
        }
        addSliderRow("🔊", curVolPct) { pct ->
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, (pct * maxVol / 100).coerceIn(0, maxVol), 0) }
        }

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
        runCatching {
            wm.addView(root, menuParams)
            root.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setInterpolator(DecelerateInterpolator())
                .setDuration(180L).start()
        }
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
        Thread {
            runCatching {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                val now = android.os.SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0))
            }
        }.start()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        snapAnimator?.cancel()
        snapAnimator = null
        dismissMenu()
        ballView?.let { v -> runCatching { windowManager?.removeView(v) } }
        ballView = null
        ballParams = null
        super.onDestroy()
    }
}
