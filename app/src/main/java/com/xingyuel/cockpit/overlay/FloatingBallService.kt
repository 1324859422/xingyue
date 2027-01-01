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
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.xingyuel.cockpit.MainActivity
import com.xingyuel.cockpit.ai.DoubaoRealtimeCallManager
import com.xingyuel.cockpit.ai.RealtimeCallState
import com.xingyuel.cockpit.automation.AdvancedVhalBridge
import com.xingyuel.cockpit.automation.GeelyNaviBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 智能悬浮球（红绿灯读秒 / 通话胶囊三合一）与主界面之间的轻量桥接
 */
object FloatingBallActions {
    @Volatile var onToggleCast: (() -> Unit)? = null
    @Volatile var isCasting: (() -> Boolean)? = null
    @Volatile var onToggleHvac: (() -> Unit)? = null
    @Volatile var isHvacOn: (() -> Boolean?)? = null
    @Volatile var onHvacTempStep: ((Float) -> String)? = null
    @Volatile var getHvacTempText: (() -> String)? = null
    @Volatile var onHvacFanStep: ((Int) -> String)? = null
    @Volatile var getHvacFanText: (() -> String)? = null
    @Volatile var onToggleDefrost: (() -> Boolean)? = null
    @Volatile var isDefrostOn: (() -> Boolean)? = null
    @Volatile var onOpenAiVoice: (() -> Unit)? = null
    @Volatile var onOpenMusicPlayer: (() -> Unit)? = null
    @Volatile var onGoHome: (() -> Unit)? = null
    @Volatile var onOpen360: (() -> Unit)? = null
    @Volatile var onToggleDayNight: (() -> Unit)? = null
    @Volatile var onOpenSeatHvac: (() -> Unit)? = null
    @Volatile var onSetBrightness: ((Float) -> Unit)? = null
    @Volatile var getBrightness: (() -> Float)? = null
    @Volatile var getSpeedGearText: (() -> String)? = null
    @Volatile var trafficLightEnabled: Boolean = true
    @Volatile var ballAlpha: Float = 0.78f
    @Volatile var quickActions: List<String> = listOf("回桌面", "360全景", "音乐", "日夜", "座椅/空调", "回Binz")
}

/**
 * V16.76 智能悬浮球（红绿灯读秒 / 通话态胶囊三合一）：
 * 1. 平时收起：约 46dp 半透明贴边圆球 (◉)，支持自由拖动与边缘吸附
 * 2. 遇红绿灯自动变形：极简竖胶囊（红/黄/绿灯圆点 + 倒计时秒数）
 * 3. 通话态自动变形：横向胶囊（呼吸灯 + 正在通话 00:xx）；单击展开快捷面板，长按直接挂断
 * 4. 点击展开毛玻璃小方块：车速/挡位 + 快捷按键 + 内联迷你空调子页 + 粗圆角胶囊滑条（亮度/音量）
 */
class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var ballView: FrameLayout? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var menuView: View? = null
    private var snapAnimator: ValueAnimator? = null
    private var callPulseAnimator: ValueAnimator? = null
    private var callTimerJob: Job? = null
    private var menuExpanded = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var normalDotView: View? = null
    private var trafficContainer: LinearLayout? = null
    private var trafficDotView: View? = null
    private var trafficSecView: TextView? = null
    private var callContainer: LinearLayout? = null
    private var callDotView: View? = null
    private var callTextView: TextView? = null
    private var ballBgDrawable: GradientDrawable? = null

    private var isTrafficMode = false
    private var isCallMode = false
    private var callStartElapsedMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val ballW = (46 * density).toInt()
        val normalH = (46 * density).toInt()
        val trafficH = (74 * density).toInt()
        val callW = (138 * density).toInt()
        val callH = (40 * density).toInt()
        val edgeMarginPx = (8 * density).toInt()
        val topBottomSafePx = (24 * density).toInt()
        val touchSlopPx = 16f * density
        val longPressMs = 520L

        val outerBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(Color.argb(198, 20, 24, 34))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(135, 255, 255, 255))
        }
        ballBgDrawable = outerBg

        val innerBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(235, 255, 255, 255))
        }
        val dotView = View(this).apply { background = innerBg }
        normalDotView = dotView

        // 红绿灯竖胶囊内容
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

        // 通话态横胶囊内容
        val cDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(34, 197, 94))
            }
        }
        callDotView = cDot
        val cText = TextView(this).apply {
            text = "正在通话 00:00"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setTextColor(Color.WHITE)
        }
        callTextView = cText

        val cBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            val hPad = (10 * density).toInt()
            setPadding(hPad, 0, hPad, 0)
            val dotSz = (8 * density).toInt()
            addView(cDot, LinearLayout.LayoutParams(dotSz, dotSz).apply {
                rightMargin = (7 * density).toInt()
            })
            addView(cText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        callContainer = cBox

        val container = FrameLayout(this).apply {
            background = outerBg
            alpha = FloatingBallActions.ballAlpha.coerceIn(0.35f, 1.0f)
            val innerSize = (20 * density).toInt()
            addView(dotView, FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER))
            addView(tlBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(cBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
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
        var longPressTriggered = false
        var longPressJob: Job? = null

        container.setOnTouchListener { _, event ->
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val curW = params.width
            val curH = params.height
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    longPressTriggered = false
                    container.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
                    if (isCallMode) {
                        longPressJob?.cancel()
                        longPressJob = serviceScope.launch {
                            delay(longPressMs)
                            if (!moved && isCallMode) {
                                longPressTriggered = true
                                container.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                runCatching { DoubaoRealtimeCallManager.stop() }
                                Toast.makeText(this@FloatingBallService, "已挂断 AI 实时通话", Toast.LENGTH_SHORT).show()
                                dismissMenu()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                        moved = true
                        longPressJob?.cancel()
                        if (menuExpanded) dismissMenu()
                    }
                    if (moved) {
                        params.x = (startX + dx.toInt()).coerceIn(0, (screenW - curW).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(topBottomSafePx, (screenH - curH - topBottomSafePx).coerceAtLeast(topBottomSafePx))
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressJob?.cancel()
                    container.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.6f)).setDuration(180L).start()
                    if (!moved && !longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (menuExpanded) dismissMenu() else showMenu(overlayType, density, curW)
                    } else if (moved) {
                        val centerX = params.x + curW / 2
                        val targetX = if (centerX < screenW / 2) {
                            edgeMarginPx
                        } else {
                            (screenW - curW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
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

        fun applyVisualMode(tlActive: Boolean, tlCountdown: Int, tlStatus: Int) {
            val screenW = resources.displayMetrics.widthPixels
            when {
                isCallMode -> {
                    container.alpha = 0.96f
                    dotView.visibility = View.GONE
                    tlBox.visibility = View.GONE
                    cBox.visibility = View.VISIBLE
                    outerBg.cornerRadius = 20f * density
                    outerBg.setColor(Color.argb(232, 18, 28, 32))
                    outerBg.setStroke((1.4f * density).toInt().coerceAtLeast(1), Color.argb(175, 52, 211, 153))
                    if (params.width != callW || params.height != callH) {
                        val wasRight = (params.x + params.width / 2) >= screenW / 2
                        params.width = callW
                        params.height = callH
                        if (wasRight) {
                            params.x = (screenW - callW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                        }
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                }
                tlActive -> {
                    isTrafficMode = true
                    container.alpha = 0.96f
                    dotView.visibility = View.GONE
                    cBox.visibility = View.GONE
                    tlBox.visibility = View.VISIBLE
                    outerBg.cornerRadius = 24f * density
                    outerBg.setColor(Color.argb(208, 20, 24, 34))
                    outerBg.setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(145, 255, 255, 255))
                    val tlCol = when (tlStatus) {
                        2 -> Color.rgb(239, 68, 68)
                        8 -> Color.rgb(245, 158, 11)
                        else -> Color.rgb(34, 197, 94)
                    }
                    (tlDot.background as? GradientDrawable)?.setColor(tlCol)
                    tlText.text = tlCountdown.coerceAtMost(999).toString()
                    if (params.width != ballW || params.height != trafficH) {
                        params.width = ballW
                        params.height = trafficH
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                }
                else -> {
                    isTrafficMode = false
                    container.alpha = FloatingBallActions.ballAlpha.coerceIn(0.35f, 1.0f)
                    tlBox.visibility = View.GONE
                    cBox.visibility = View.GONE
                    dotView.visibility = View.VISIBLE
                    outerBg.cornerRadius = 24f * density
                    outerBg.setColor(Color.argb(198, 20, 24, 34))
                    outerBg.setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(135, 255, 255, 255))
                    if (params.width != ballW || params.height != normalH) {
                        val wasRight = (params.x + params.width / 2) >= screenW / 2
                        params.width = ballW
                        params.height = normalH
                        if (wasRight) {
                            params.x = (screenW - ballW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                        }
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                }
            }
        }

        // 监听 AI 实时通话状态，自动变身「正在通话 00:xx」胶囊（长按挂断）
        serviceScope.launch {
            DoubaoRealtimeCallManager.callState.collectLatest { state ->
                val active = state == RealtimeCallState.CONNECTING || state == RealtimeCallState.ACTIVE
                if (active) {
                    isCallMode = true
                    val dotCol = if (state == RealtimeCallState.ACTIVE) Color.rgb(34, 197, 94) else Color.rgb(245, 158, 11)
                    (cDot.background as? GradientDrawable)?.setColor(dotCol)
                    startCallPulse(cDot)
                    if (state == RealtimeCallState.ACTIVE) {
                        if (callStartElapsedMs == 0L) callStartElapsedMs = android.os.SystemClock.elapsedRealtime()
                        callTimerJob?.cancel()
                        callTimerJob = serviceScope.launch {
                            while (isCallMode) {
                                val sec = ((android.os.SystemClock.elapsedRealtime() - callStartElapsedMs) / 1000L).coerceAtLeast(0L)
                                val mm = sec / 60L
                                val ss = sec % 60L
                                cText.text = String.format(Locale.US, "通话中 %02d:%02d", mm, ss)
                                delay(1000L)
                            }
                        }
                    } else {
                        callTimerJob?.cancel()
                        callStartElapsedMs = 0L
                        cText.text = "通话连接中…"
                    }
                } else {
                    isCallMode = false
                    callStartElapsedMs = 0L
                    callTimerJob?.cancel()
                    stopCallPulse(cDot)
                }
                val navi = GeelyNaviBridge.snapshot.value
                val showTl = FloatingBallActions.trafficLightEnabled &&
                    navi.trafficLightCountdown > 0 &&
                    navi.trafficLightStatus in listOf(2, 5, 8)
                applyVisualMode(showTl, navi.trafficLightCountdown, navi.trafficLightStatus)
            }
        }

        // 监听红绿灯倒计时，自动在圆球与读秒竖胶囊之间平滑变形
        serviceScope.launch {
            GeelyNaviBridge.snapshot.collectLatest { navi ->
                val showTl = FloatingBallActions.trafficLightEnabled &&
                    navi.trafficLightCountdown > 0 &&
                    navi.trafficLightStatus in listOf(2, 5, 8)
                applyVisualMode(showTl, navi.trafficLightCountdown, navi.trafficLightStatus)
            }
        }
    }

    private fun startCallPulse(dot: View) {
        if (callPulseAnimator?.isRunning == true) return
        callPulseAnimator = ValueAnimator.ofFloat(0.38f, 1.0f).apply {
            duration = 750L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim -> dot.alpha = anim.animatedValue as Float }
            start()
        }
    }

    private fun stopCallPulse(dot: View) {
        callPulseAnimator?.cancel()
        callPulseAnimator = null
        dot.alpha = 1f
    }

    /**
     * 自定义粗圆角胶囊滑条（36dp 高，内嵌左侧图标与右侧百分比数字，支持点按与顺滑拖拽）
     */
    private fun createThickPillSlider(
        density: Float,
        icon: String,
        initPct: Int,
        activeColor: Int,
        onChange: (Int) -> Unit
    ): View {
        val isCarLandscape = resources.displayMetrics.widthPixels > resources.displayMetrics.heightPixels
        val barH = ((if (isCarLandscape) 44 else 38) * density).toInt()
        val radius = (if (isCarLandscape) 16f else 14f) * density
        var curPct = initPct.coerceIn(0, 100)

        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(Color.argb(145, 42, 48, 62))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(60, 255, 255, 255))
            }
            clipToOutline = true
        }

        val fillView = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(activeColor)
            }
        }
        val fillLp = FrameLayout.LayoutParams(0, barH, Gravity.START or Gravity.CENTER_VERTICAL)
        root.addView(fillView, fillLp)

        val overlayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val hPad = ((if (isCarLandscape) 15 else 12) * density).toInt()
            setPadding(hPad, 0, hPad, 0)
        }
        val iconTv = TextView(this).apply {
            text = icon
            textSize = if (isCarLandscape) 16f else 14f
            setTextColor(Color.WHITE)
        }
        val pctTv = TextView(this).apply {
            text = "${curPct}%"
            textSize = if (isCarLandscape) 14f else 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        overlayRow.addView(iconTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        overlayRow.addView(pctTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(overlayRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, barH))

        fun applyVisual(w: Int) {
            if (w <= 0) return
            val fillW = (w * (curPct / 100f)).toInt().coerceIn((if (curPct > 0) (14 * density).toInt() else 0), w)
            fillLp.width = fillW
            fillView.layoutParams = fillLp
            pctTv.text = "${curPct}%"
        }

        root.post { applyVisual(root.width) }

        root.setOnTouchListener { v, ev ->
            val w = v.width.coerceAtLeast(1)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    val next = ((ev.x / w) * 100f).toInt().coerceIn(0, 100)
                    if (next != curPct || ev.actionMasked == MotionEvent.ACTION_DOWN) {
                        curPct = next
                        applyVisual(w)
                        onChange(next)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        return root
    }

    private fun showMenu(overlayType: Int, density: Float, ballWidthPx: Int) {
        dismissMenu()
        val wm = windowManager ?: return
        val bp = ballParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val isCarLandscape = screenW > screenH
        val panelWidthPx = (((if (isCarLandscape) 392 else 308) * density).toInt())
            .coerceAtMost((screenW - (24 * density).toInt()).coerceAtLeast((240 * density).toInt()))
        val panelGapPx = (12 * density).toInt()
        val panelHeightEstPx = ((if (isCarLandscape) 320 else 280) * density).toInt()
        val safeMarginPx = (12 * density).toInt()

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = (if (isCarLandscape) 24f else 22f) * density
            setColor(Color.argb(244, 20, 24, 34))
            setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.argb(120, 255, 255, 255))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            val pad = ((if (isCarLandscape) 16 else 12) * density).toInt()
            setPadding(pad, pad, pad, pad)
            alpha = 0f
            scaleX = 0.90f
            scaleY = 0.90f
        }

        val contentHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(contentHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val cellGap = (7 * density).toInt()
        val am = getSystemService(AUDIO_SERVICE) as AudioManager

        fun addMiniPill(row: LinearLayout, text: String, bgColor: Int, strokeColor: Int, weight: Float = 1f, isLast: Boolean = false, onClick: () -> Unit) {
            val btn = TextView(this).apply {
                this.text = text
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(bgColor)
                    setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
                }
                val vPad = (8 * density).toInt()
                setPadding((6 * density).toInt(), vPad, (6 * density).toInt(), vPad)
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
                if (!isLast) rightMargin = cellGap
            }
            row.addView(btn, lp)
        }

        lateinit var renderMainPage: () -> Unit
        lateinit var renderHvacSubPage: () -> Unit

        renderHvacSubPage = {
            contentHost.removeAllViews()
            // 顶部导航行：← 返回 | 快捷空调 | 完整页 ↗
            val hdr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            addMiniPill(hdr, "← 返回", Color.argb(150, 52, 58, 74), Color.argb(55, 255, 255, 255), weight = 0.85f) {
                renderMainPage()
            }
            val titleTv = TextView(this).apply {
                text = "快捷空调"
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            hdr.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f).apply {
                rightMargin = cellGap
            })
            addMiniPill(hdr, "完整页 ↗", Color.argb(215, 14, 165, 233), Color.argb(125, 255, 255, 255), weight = 0.9f, isLast = true) {
                dismissMenu()
                openMainActivity()
                FloatingBallActions.onOpenSeatHvac?.invoke()
            }
            contentHost.addView(hdr, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (9 * density).toInt()
            })

            // 空调电源 + 前除霜
            val powerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val hvacOn = FloatingBallActions.isHvacOn?.invoke() ?: false
            val defrostOn = FloatingBallActions.isDefrostOn?.invoke() ?: false
            addMiniPill(
                powerRow,
                if (hvacOn) "❄ 空调已开" else "❄ 空调已关",
                if (hvacOn) Color.argb(220, 14, 165, 233) else Color.argb(140, 48, 54, 68),
                if (hvacOn) Color.argb(150, 255, 255, 255) else Color.argb(50, 255, 255, 255)
            ) {
                FloatingBallActions.onToggleHvac?.invoke()
                renderHvacSubPage()
            }
            addMiniPill(
                powerRow,
                if (defrostOn) "♨ 前除霜 开" else "♨ 前除霜 关",
                if (defrostOn) Color.argb(220, 245, 158, 11) else Color.argb(140, 48, 54, 68),
                if (defrostOn) Color.argb(150, 255, 255, 255) else Color.argb(50, 255, 255, 255),
                isLast = true
            ) {
                FloatingBallActions.onToggleDefrost?.invoke()
                renderHvacSubPage()
            }
            contentHost.addView(powerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = cellGap
            })

            // 温度 － / 当前温度 / ＋
            val tempValTv = TextView(this).apply {
                text = FloatingBallActions.getHvacTempText?.invoke() ?: "22.0°C"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            val tempRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(Color.argb(135, 38, 44, 58))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(50, 255, 255, 255))
                }
                val p = (5 * density).toInt()
                setPadding(p, p, p, p)
            }
            addMiniPill(tempRow, "－", Color.argb(190, 56, 66, 86), Color.argb(70, 255, 255, 255), weight = 0.75f) {
                tempValTv.text = FloatingBallActions.onHvacTempStep?.invoke(-0.5f) ?: "21.5°C"
            }
            tempRow.addView(tempValTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                rightMargin = cellGap
            })
            addMiniPill(tempRow, "＋", Color.argb(215, 239, 68, 68), Color.argb(95, 255, 255, 255), weight = 0.75f, isLast = true) {
                tempValTv.text = FloatingBallActions.onHvacTempStep?.invoke(+0.5f) ?: "22.5°C"
            }
            contentHost.addView(tempRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = cellGap
            })

            // 风量 － / 当前风量 / ＋
            val fanValTv = TextView(this).apply {
                text = FloatingBallActions.getHvacFanText?.invoke() ?: "风量 3挡"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            val fanRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(Color.argb(135, 38, 44, 58))
                    setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(50, 255, 255, 255))
                }
                val p = (5 * density).toInt()
                setPadding(p, p, p, p)
            }
            addMiniPill(fanRow, "－", Color.argb(190, 56, 66, 86), Color.argb(70, 255, 255, 255), weight = 0.75f) {
                fanValTv.text = FloatingBallActions.onHvacFanStep?.invoke(-1) ?: "风量 2挡"
            }
            fanRow.addView(fanValTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                rightMargin = cellGap
            })
            addMiniPill(fanRow, "＋", Color.argb(215, 14, 165, 233), Color.argb(95, 255, 255, 255), weight = 0.75f, isLast = true) {
                fanValTv.text = FloatingBallActions.onHvacFanStep?.invoke(+1) ?: "风量 4挡"
            }
            contentHost.addView(fanRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        renderMainPage = {
            contentHost.removeAllViews()
            // 顶部状态栏：车速 · 挡位 + 当前时间
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val speedGear = FloatingBallActions.getSpeedGearText?.invoke() ?: "待机 · P"
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val btm = (8 * density).toInt()
                setPadding((2 * density).toInt(), 0, (2 * density).toInt(), btm)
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
            contentHost.addView(headerRow)

            // 通话态下在面板顶部显示一键挂断横幅
            if (isCallMode) {
                val hangupBtn = TextView(this).apply {
                    text = "● 正在 AI 实时通话 · 点击挂断"
                    textSize = 11.5f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 12f * density
                        setColor(Color.argb(225, 220, 38, 38))
                        setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(135, 255, 255, 255))
                    }
                    val vPad = (8 * density).toInt()
                    setPadding(0, vPad, 0, vPad)
                    setOnClickListener {
                        runCatching { DoubaoRealtimeCallManager.stop() }
                        Toast.makeText(this@FloatingBallService, "已挂断 AI 实时通话", Toast.LENGTH_SHORT).show()
                        dismissMenu()
                    }
                }
                contentHost.addView(hangupBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = cellGap
                })
            }

            fun addBtn(
                row: LinearLayout,
                icon: String,
                label: String,
                active: Boolean = false,
                dismissAfter: Boolean = true,
                isLastInRow: Boolean = false,
                onClick: () -> Unit
            ) {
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
                    val vPad = ((if (isCarLandscape) 12 else 9) * density).toInt()
                    setPadding((6 * density).toInt(), vPad, (6 * density).toInt(), vPad)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (dismissAfter) dismissMenu()
                        onClick()
                    }
                }
                val iconTv = TextView(this).apply {
                    text = icon
                    textSize = if (isCarLandscape) 18f else 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                }
                val labelTv = TextView(this).apply {
                    text = label
                    textSize = if (isCarLandscape) 12.5f else 10.5f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setTextColor(Color.argb(245, 244, 248, 255))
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
                        "座椅/空调" -> addBtn(r, "❄", "座椅/空调", dismissAfter = false, isLastInRow = isLast) {
                            renderHvacSubPage()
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
                        "音乐" -> addBtn(r, "♪", "音乐", active = true, isLastInRow = isLast) {
                            val cb = FloatingBallActions.onOpenMusicPlayer
                            openMainActivity()
                            cb?.invoke()
                        }
                        else -> addBtn(r, "×", "隐藏球", isLastInRow = isLast) { stopSelf() }
                    }
                }
                contentHost.addView(r, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = cellGap
                })
            }

            // 底部双粗圆角胶囊滑条：☀ 亮度 & 🔊 音量
            val curBrightPct = ((FloatingBallActions.getBrightness?.invoke() ?: 0.9f) * 100).toInt()
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVolPct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / maxVol

            val brightSlider = createThickPillSlider(density, "☀", curBrightPct, Color.argb(205, 245, 158, 11)) { pct ->
                FloatingBallActions.onSetBrightness?.invoke((pct / 100f).coerceIn(0.12f, 1.0f))
            }
            contentHost.addView(brightSlider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (36 * density).toInt()).apply {
                bottomMargin = cellGap
            })

            val volSlider = createThickPillSlider(density, "🔊", curVolPct, Color.argb(205, 14, 165, 233)) { pct ->
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, (pct * maxVol / 100).coerceIn(0, maxVol), 0) }
            }
            contentHost.addView(volSlider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (36 * density).toInt()))
        }

        renderMainPage()

        val ballOnLeft = (bp.x + ballWidthPx / 2) < screenW / 2
        val menuX = if (ballOnLeft) {
            (bp.x + ballWidthPx + panelGapPx).coerceAtMost((screenW - panelWidthPx - safeMarginPx).coerceAtLeast(safeMarginPx))
        } else {
            (bp.x - panelWidthPx - panelGapPx).coerceAtLeast(safeMarginPx)
        }
        val menuY = (bp.y + bp.height / 2 - panelHeightEstPx / 2)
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
        callPulseAnimator?.cancel()
        callPulseAnimator = null
        callTimerJob?.cancel()
        callTimerJob = null
        dismissMenu()
        ballView?.let { v -> runCatching { windowManager?.removeView(v) } }
        ballView = null
        ballParams = null
        super.onDestroy()
    }
}
