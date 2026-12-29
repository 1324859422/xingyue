package com.xingyuel.cockpit.cluster

import com.xingyuel.cockpit.automation.AutomationPrefs

import android.animation.ValueAnimator
import android.app.Presentation
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.compose.ui.graphics.toArgb
import com.xingyuel.cockpit.bridge.MediaNotificationStore
import com.xingyuel.cockpit.car.VehicleSnapshot
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * V13.5 主驾仪表盘全屏图形化投射界面：
 * - 严格保留 2021 款星越L 原厂安全区不遮挡：
 *   1) 顶栏左右 (0%~13%): 原厂时间、故障灯、室外温度、水温条 (C-H)
 *   2) 顶部正中 (34%~66%, 0%~30%): 原厂大号数字车速与提示
 *   3) 底部通栏 (85%~100%): 原厂平均油耗、总里程 ODO、续航、驾驶模式与 P/R/N/D 挡位
 * - 每次投射或切换皮肤自动播放 1.1 秒 60fps 动态开场加载过场 + 仪表自检扫表动画
 * - 底部中区 (36%~80%) 实时同步歌词 + 动态音频声浪柱
 * - 自动兼容星越L Display #2（1920x1080 时仅渲染上半 1920x720 仪表区，不侵入下半 HUD）
 */
/**
 * V14.4.0 投射与预览共享状态（#2 仪表放歌卡片槽位坐标校准网格）
 */
object ClusterOverlayConfig {
    @Volatile
    var showCalibrationGrid: Boolean = false

    // V14.5.0 #2 (1920x1080) 仪表画幅比例模式：0 = 上 1920x720(实车推荐，底部360px留黑防渗HUD), 1 = 居中 1920x720, 2 = 全高铺满
    @Volatile
    var cropMode: Int = 0

    @Volatile
    var activePresentation: java.lang.ref.WeakReference<ClusterPresentation>? = null

    fun refreshActive() {
        activePresentation?.get()?.refreshOverlay()
    }
}

class ClusterPresentation(
    context: Context,
    display: Display,
    private var skin: ClusterSkin = ClusterSkinCatalog.builtInSkins.first(),
    private val onRequestExit: (() -> Unit)? = null
) : Presentation(context, display) {

    private var canvasView: ClusterNativeView? = null
    private var latestSnapshot: VehicleSnapshot = VehicleSnapshot()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            val isNonTouchDim = this@ClusterPresentation.display.displayId == 1 || this@ClusterPresentation.display.displayId == 2
            val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            addFlags(if (isNonTouchDim) (baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) else baseFlags)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawableResource(android.R.color.black)
        }
        val view = ClusterNativeView(context).apply {
            onLongPressExit = onRequestExit
            update(skin, latestSnapshot, triggerIntro = true)
        }
        canvasView = view
        ClusterOverlayConfig.activePresentation = java.lang.ref.WeakReference(this)
        setContentView(view)
    }

    fun updateSkin(newSkin: ClusterSkin) {
        val changed = newSkin.id != skin.id
        skin = newSkin
        canvasView?.update(skin, latestSnapshot, triggerIntro = changed)
    }

    fun updateSnapshot(s: VehicleSnapshot) {
        latestSnapshot = s
        canvasView?.update(skin, latestSnapshot, triggerIntro = false)
    }

    fun replayIntro() {
        canvasView?.replayIntro()
    }

    fun refreshOverlay() {
        canvasView?.postInvalidate()
    }

    companion object {
        fun createAndShow(
            hostContext: Context,
            display: Display,
            skin: ClusterSkin,
            snapshot: VehicleSnapshot,
            onRequestExit: (() -> Unit)? = null
        ): ClusterPresentation? {
            val appCtx = hostContext.applicationContext
            val displayCtx = runCatching { appCtx.createDisplayContext(display) }.getOrDefault(hostContext)

            // V14.1.1 实车视频确认：#2 1080p 是星越L 仪表右侧媒体卡片槽位！
            // 吉利 DIM 合成器对 TYPE_APPLICATION_OVERLAY 会渲染成黑框，因此 #1/#2 优先使用标准 TYPE_PRESENTATION！
            val isDimDisplay = display.displayId == 1 || display.displayId == 2
            if (isDimDisplay) {
                runCatching {
                    val p = ClusterPresentation(displayCtx, display, skin, onRequestExit)
                    p.show()
                    p.updateSnapshot(snapshot)
                    return p
                }
                runCatching {
                    val p = ClusterPresentation(hostContext, display, skin, onRequestExit)
                    p.show()
                    p.updateSnapshot(snapshot)
                    return p
                }
            }

            // 非 DIM 屏或标准模式失败时，再回退悬浮层模式
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(appCtx)) {
                try {
                    val p = ClusterPresentation(displayCtx, display, skin, onRequestExit)
                    p.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                    p.show()
                    p.updateSnapshot(snapshot)
                    return p
                } catch (_: Throwable) {
                    // 继续回退
                }
            }

            return runCatching {
                val p = ClusterPresentation(hostContext, display, skin, onRequestExit)
                p.show()
                p.updateSnapshot(snapshot)
                p
            }.getOrNull()
        }
    }
}

class ClusterNativeView(context: Context) : View(context) {
    private var skin: ClusterSkin = ClusterSkinCatalog.builtInSkins.first()
    private var snapshot: VehicleSnapshot = VehicleSnapshot()
    private var cachedImagePath: String? = null
    private var cachedBitmap: Bitmap? = null

    // V14.4.0 开场动态加载过场进度 (0f -> 1f，约 2.4 秒：先柔和渐变显影，再拉开帷幕并扫表)
    private var introProgress: Float = 1f
    private var introAnimator: ValueAnimator? = null
    // 柔和声浪律动相位
    private var eqPhase: Float = 0f
    private var eqAnimator: ValueAnimator? = null
    // V14.6.2 缩略图静止模式：外层列表卡片渲染与实车 1:1 相同的画面但不跑循环动画，零掉帧省电
    var animateLoop: Boolean = true

    // V14.4.1 长按 3 秒自动退出当前投射（#0 中控 / #3 副驾等触控屏直接长按画面任意位置即可）
    var onLongPressExit: (() -> Unit)? = null
    private var holdProgress: Float = 0f
    private var holdX: Float = 0f
    private var holdY: Float = 0f
    private var holdAnimator: ValueAnimator? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animateLoop) startEqLoop()
    }

    override fun onDetachedFromWindow() {
        introAnimator?.cancel()
        introAnimator = null
        eqAnimator?.cancel()
        eqAnimator = null
        holdAnimator?.cancel()
        holdAnimator = null
        super.onDetachedFromWindow()
    }

    private fun startEqLoop() {
        eqAnimator?.cancel()
        eqAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                eqPhase = it.animatedValue as Float
                if (skin.style == ClusterLayoutStyle.MECHA_WHITE || introProgress < 1f) {
                    postInvalidateOnAnimation()
                }
            }
            start()
        }
    }

    fun replayIntro() {
        startIntroAnimation()
    }

    private fun startIntroAnimation() {
        introAnimator?.cancel()
        introProgress = 0f
        introAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            // V14.7.4 改用线性插值 + 4200ms：避免减速曲线把前 78% 开场压缩进 0.7 秒一闪而过
            duration = 4200L
            interpolator = LinearInterpolator()
            addUpdateListener {
                introProgress = it.animatedValue as Float
                postInvalidateOnAnimation()
            }
            start()
        }
    }

    fun update(newSkin: ClusterSkin, newSnapshot: VehicleSnapshot, triggerIntro: Boolean) {
        val skinChanged = newSkin.id != skin.id
        skin = newSkin
        snapshot = newSnapshot
        if (cachedImagePath != newSkin.customImagePath) {
            cachedImagePath = newSkin.customImagePath
            cachedBitmap = newSkin.customImagePath?.let { path ->
                val f = File(path)
                if (f.exists()) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null
            }
        }
        if (triggerIntro || skinChanged) {
            startIntroAnimation()
        } else {
            postInvalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val exitCb = onLongPressExit ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                holdX = event.x
                holdY = event.y
                holdProgress = 0f
                holdAnimator?.cancel()
                holdAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 3000L
                    addUpdateListener {
                        holdProgress = it.animatedValue as Float
                        postInvalidateOnAnimation()
                        if (holdProgress >= 0.999f) {
                            holdAnimator?.cancel()
                            holdAnimator = null
                            holdProgress = 0f
                            postInvalidate()
                            exitCb.invoke()
                        }
                    }
                    start()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                holdX = event.x
                holdY = event.y
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                holdAnimator?.cancel()
                holdAnimator = null
                if (holdProgress > 0f) {
                    holdProgress = 0f
                    postInvalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val fullW = width.toFloat()
        val fullH = height.toFloat()
        if (fullW <= 10f || fullH <= 10f) return

        // V14.5.0 按实车 1920x720 (8:3) 仪表画幅绘制，彻底解决 Mode 3/4 比例拉伸/裁剪问题
        canvas.drawColor(Color.BLACK)
        val isTallClusterSurface = fullW >= 1600f && fullH >= 900f && (fullW / fullH) < 2.2f
        val drawH = if (isTallClusterSurface && ClusterOverlayConfig.cropMode != 2) {
            (fullW * (720f / 1920f)).coerceAtMost(fullH)
        } else {
            fullH
        }
        val offsetY = if (isTallClusterSurface && ClusterOverlayConfig.cropMode == 1) {
            (fullH - drawH) * 0.5f
        } else {
            0f
        }
        canvas.save()
        canvas.translate(0f, offsetY)
        canvas.clipRect(0f, 0f, fullW, drawH)

        // 1. 铺底背景（自定义图片或主题渐变）
        val bmp = cachedBitmap
        if (bmp != null) {
            val src = Rect(0, 0, bmp.width, bmp.height)
            val dst = RectF(0f, 0f, fullW, drawH)
            canvas.drawBitmap(bmp, src, dst, null)
            scrimPaint.color = Color.argb(45, 0, 0, 0)
            canvas.drawRect(dst, scrimPaint)
        } else {
            bgPaint.shader = LinearGradient(
                0f, 0f, fullW, drawH,
                skin.bgStart.toArgb(), skin.bgEnd.toArgb(),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, fullW, drawH, bgPaint)
        }

        // V14.6.0 浅色主题顶部 0~13% 叠加柔和深色护眼渐变条，确保原厂白色时间/温度/G-Pilot 锐利清晰
        if (Color.luminance(skin.bgStart.toArgb()) > 0.55f && bmp == null) {
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, drawH * 0.16f,
                Color.argb(138, 18, 22, 30),
                Color.argb(0, 18, 22, 30),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, fullW, drawH * 0.16f, bgPaint)
            bgPaint.shader = null
        }

        // 2. 自检扫表进度计算：V14.4.0 配合 2.4 秒动画，优雅渐变后扫表 0 -> 92% -> 实车值
        val realRpmFrac = ((snapshot.rpm ?: 0) / 8000f).coerceIn(0f, 1f)
        val realSpdFrac = ((snapshot.speedKmh ?: 0) / 240f).coerceIn(0f, 1f)
        val sweepFactor = when {
            introProgress < 0.42f -> 0f
            introProgress < 0.72f -> ((introProgress - 0.42f) / 0.30f).coerceIn(0f, 1f)
            introProgress < 1f -> {
                val back = ((introProgress - 0.72f) / 0.28f).coerceIn(0f, 1f)
                1f - back
            }
            else -> 0f
        }
        val displayRpmFrac = if (introProgress < 1f) maxOf(realRpmFrac, sweepFactor * 0.92f) else realRpmFrac
        val displaySpdFrac = if (introProgress < 1f) maxOf(realSpdFrac, sweepFactor * 0.88f) else realSpdFrac

        // 3. 按主题风格绘制主体（严格避让原厂顶栏、顶部居中车速、底部里程/挡位安全区）
        when (skin.style) {
            ClusterLayoutStyle.MECHA_WHITE -> drawMechaHudTheme(canvas, fullW, drawH, displayRpmFrac, displaySpdFrac)
            ClusterLayoutStyle.POINTER_DIAL, ClusterLayoutStyle.SPLIT_PLAYFUL -> drawDualDialTheme(canvas, fullW, drawH, displayRpmFrac, displaySpdFrac)
            ClusterLayoutStyle.APPLE_CLEAN, ClusterLayoutStyle.SUNNY_MINIMAL -> drawCleanMinimalTheme(canvas, fullW, drawH, displayRpmFrac, displaySpdFrac)
        }

        // 4. V14.4.0 开场动态过场动画层（0~0.78 进度：先柔和渐变显影 -> 短暂停留 -> 左右丝滑拉开）
        if (introProgress < 0.78f) {
            drawDynamicIntroCurtain(canvas, fullW, drawH, introProgress / 0.78f)
        }

        // 5. #2 仪表放歌卡片槽位坐标校准网格（开启后方便实车拍照确定可见裁切区域）
        if (ClusterOverlayConfig.showCalibrationGrid) {
            drawCalibrationGrid(canvas, fullW, drawH)
        }

        canvas.restore()

        // 6. V14.4.1 长按 3 秒退出倒计时圆环（始终在最顶层跟随手指位置）
        if (holdProgress > 0.01f && onLongPressExit != null) {
            drawHoldToExitRing(canvas, holdX, holdY, holdProgress)
        }
    }

    /**
     * 炫彩双圆 / 机械双指针主题（复刻视频彩绘双表盘 + 中央下方实时三行歌词，完全不挡原厂 0 km/h 与底部 P 挡）
     */
    private fun drawDualDialTheme(canvas: Canvas, w: Float, h: Float, rpmFrac: Float, spdFrac: Float) {
        val accent = skin.accent.toArgb()
        val accent2 = skin.secondary.toArgb()
        val primary = skin.textPrimary.toArgb()
        val secondary = skin.textSecondary.toArgb()
        val isPopLight = Color.luminance(skin.bgStart.toArgb()) > 0.55f

        // 彩绘波普装饰波浪与圆点（仅落在左右边缘，中间保持干净通透）
        if (isPopLight) {
            drawPopArtEdgeDecor(canvas, w, h, accent, accent2)
        }

        // V14.8.3 2021款仪表防遮挡排版开关：开启时适当缩小并上移/右表盘左移，避开 QNX 底部黑边与右侧 R/N/D/P 栏
        val antiOcc = AutomationPrefs.current().clusterAntiOcclusion2021
        val radius = if (antiOcc) min(w * 0.128f, h * 0.268f) else min(w * 0.145f, h * 0.31f)
        val cy = if (antiOcc) h * 0.44f else h * 0.50f
        val leftCx = w * 0.195f
        val rightCx = if (antiOcc) w * 0.765f else w * 0.805f

        drawAnalogTickDial(
            canvas = canvas,
            cx = leftCx,
            cy = cy,
            radius = radius,
            progress = rpmFrac,
            maxMarks = 8,
            stepLabelMultiplier = 1,
            redlineStart = 6,
            unitLabel = "×1000 r/min",
            ringColor = accent,
            dialFaceColor = if (isPopLight) Color.argb(238, 255, 255, 255) else Color.argb(185, 10, 16, 28),
            textPrimary = primary,
            textSecondary = secondary
        )

        drawAnalogTickDial(
            canvas = canvas,
            cx = rightCx,
            cy = cy,
            radius = radius,
            progress = spdFrac,
            maxMarks = 12,
            stepLabelMultiplier = 20,
            redlineStart = 10,
            unitLabel = "km/h",
            ringColor = accent2,
            dialFaceColor = if (isPopLight) Color.argb(238, 255, 255, 255) else Color.argb(185, 10, 16, 28),
            textPrimary = primary,
            textSecondary = secondary
        )

        // 中央下方安全区 (y = 38% ~ 80%)：实时三行歌词（绝不侵入上方 0~32% 原厂车速区与底部 85~100% 原厂信息栏）
        drawCenterLyricsStage(
            canvas = canvas,
            cx = w * 0.5f,
            topY = h * 0.40f,
            bottomY = h * 0.79f,
            maxWidth = w * 0.34f,
            accent = accent,
            primary = primary,
            secondary = secondary,
            withSpectrum = false
        )
    }

    /**
     * 机甲蓝白 / 赛博 HUD 主题（复刻视频斜切机甲飞翼 + 左右能量条 + 中央歌词 + 动态音频声浪柱）
     */
    private fun drawMechaHudTheme(canvas: Canvas, w: Float, h: Float, rpmFrac: Float, spdFrac: Float) {
        val accent = skin.accent.toArgb()
        val accent2 = skin.secondary.toArgb()
        val primary = skin.textPrimary.toArgb()
        val secondary = skin.textSecondary.toArgb()

        // 左右斜切机甲飞翼装饰（避开顶栏 0~13% 和底栏 85~100%）
        val leftWing = Path().apply {
            moveTo(0f, h * 0.02f)
            lineTo(w * 0.24f, h * 0.02f)
            lineTo(w * 0.15f, h * 0.62f)
            lineTo(0f, h * 0.62f)
            close()
        }
        fillPaint.shader = LinearGradient(0f, h * 0.02f, w * 0.24f, h * 0.62f,
            Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)),
            Color.argb(10, Color.red(accent), Color.green(accent), Color.blue(accent)),
            Shader.TileMode.CLAMP)
        canvas.drawPath(leftWing, fillPaint)
        fillPaint.shader = null

        val rightWing = Path().apply {
            moveTo(w, h * 0.02f)
            lineTo(w * 0.76f, h * 0.02f)
            lineTo(w * 0.85f, h * 0.62f)
            lineTo(w, h * 0.62f)
            close()
        }
        fillPaint.shader = LinearGradient(w, h * 0.02f, w * 0.76f, h * 0.62f,
            Color.argb(58, Color.red(accent), Color.green(accent), Color.blue(accent)),
            Color.argb(12, Color.red(accent2), Color.green(accent2), Color.blue(accent2)),
            Shader.TileMode.CLAMP)
        canvas.drawPath(rightWing, fillPaint)
        fillPaint.shader = null

        // 斜切高亮科技边框线
        strokePaint.color = Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent))
        strokePaint.strokeWidth = 3f
        canvas.drawLine(w * 0.24f, h * 0.02f, w * 0.15f, h * 0.62f, strokePaint)
        canvas.drawLine(w * 0.76f, h * 0.02f, w * 0.85f, h * 0.62f, strokePaint)

        // V14.8.1 实车避让安全区：避开左侧原厂白色小车(x<16%)、右侧 R/N/D 挡位条(x>88%) 与底部原厂通栏(y>78%)
        // 左翼：机甲分段斜切 RPM 能量条 (x = 16.5% ~ 34.5%, y = 50% ~ 57%)
        drawSlantedEnergyBar(
            canvas = canvas,
            left = w * 0.165f,
            top = h * 0.50f,
            barW = w * 0.18f,
            barH = h * 0.064f,
            progress = rpmFrac,
            activeColor = accent,
            trackColor = Color.argb(38, Color.red(primary), Color.green(primary), Color.blue(primary)),
            flipRight = false
        )
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = primary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = h * 0.046f
        val rpmVal = snapshot.rpm ?: 0
        canvas.drawText("${rpmVal} RPM", w * 0.165f, h * 0.472f, textPaint)
        textPaint.color = secondary
        textPaint.textSize = h * 0.028f
        textPaint.typeface = Typeface.DEFAULT
        canvas.drawText("ENGINE · ${snapshot.accelPercent?.toInt() ?: 0}%", w * 0.165f, h * 0.618f, textPaint)

        // 右翼：机甲分段斜切 车速能量条 (x = 65.5% ~ 83.5%, y = 50% ~ 57%)
        drawSlantedEnergyBar(
            canvas = canvas,
            left = w * 0.655f,
            top = h * 0.50f,
            barW = w * 0.18f,
            barH = h * 0.064f,
            progress = spdFrac,
            activeColor = accent2,
            trackColor = Color.argb(38, Color.red(primary), Color.green(primary), Color.blue(primary)),
            flipRight = true
        )
        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.color = primary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = h * 0.046f
        val spdVal = snapshot.speedKmh ?: 0
        canvas.drawText("${spdVal} KM/H", w * 0.835f, h * 0.472f, textPaint)
        textPaint.color = secondary
        textPaint.textSize = h * 0.028f
        textPaint.typeface = Typeface.DEFAULT
        canvas.drawText("BRAKE ${snapshot.brakePercent?.toInt() ?: 0}% · STEER ${snapshot.steeringAngleRaw?.toInt() ?: 0}°", w * 0.835f, h * 0.618f, textPaint)
        textPaint.textAlign = Paint.Align.CENTER

        // 中央安全区 (y = 33% ~ 76%)：三行实时滚动歌词 + 底部动态音频声浪柱（完全在底部原厂媒体条之上）
        drawCenterLyricsStage(
            canvas = canvas,
            cx = w * 0.5f,
            topY = h * 0.33f,
            bottomY = h * 0.76f,
            maxWidth = w * 0.30f,
            accent = accent,
            primary = primary,
            secondary = secondary,
            withSpectrum = true
        )
    }

    /**
     * 苹果清新 / 晴空治愈风（左右简洁弧形环 + 中央安全区歌词，绝不挡原厂车速/水温/挡位）
     */
    private fun drawCleanMinimalTheme(canvas: Canvas, w: Float, h: Float, rpmFrac: Float, spdFrac: Float) {
        val accent = skin.accent.toArgb()
        val accent2 = skin.secondary.toArgb()
        val primary = skin.textPrimary.toArgb()
        val secondary = skin.textSecondary.toArgb()

        val antiOcc = AutomationPrefs.current().clusterAntiOcclusion2021
        val radius = if (antiOcc) min(w * 0.122f, h * 0.255f) else min(w * 0.135f, h * 0.29f)
        val cy = if (antiOcc) h * 0.44f else h * 0.50f
        drawSimpleArcRing(
            canvas, w * 0.19f, cy, radius, rpmFrac, accent, primary, secondary,
            snapshot.rpm?.let { String.format("%.1f", it / 1000f) } ?: "--", "×1000 RPM"
        )
        drawSimpleArcRing(
            canvas, if (antiOcc) w * 0.765f else w * 0.81f, cy, radius, spdFrac, accent2, primary, secondary,
            snapshot.speedKmh?.toString() ?: "--", "KM/H"
        )
        drawCenterLyricsStage(
            canvas = canvas,
            cx = w * 0.5f,
            topY = h * 0.40f,
            bottomY = h * 0.79f,
            maxWidth = w * 0.36f,
            accent = accent,
            primary = primary,
            secondary = secondary,
            withSpectrum = false
        )
    }

    /**
     * 1.1 秒动态开场加载过场（复刻视频的左右撞色闪电爆发 / 机甲斜切装甲展开）
     */
    private fun drawDynamicIntroCurtain(canvas: Canvas, w: Float, h: Float, t: Float) {
        val clamped = t.coerceIn(0f, 1f)
        // V14.4.0: 0~0.28 先柔和渐变显影，0.28~0.46 短暂停留展示主题开场，0.46~1.0 向左右丝滑拉开
        val fadeInFrac = (clamped / 0.28f).coerceIn(0f, 1f)
        val openFrac = if (clamped < 0.46f) 0f else ((clamped - 0.46f) / 0.54f).coerceIn(0f, 1f)
        val fadeOutFrac = (1f - openFrac * 0.90f).coerceIn(0f, 1f)
        val alpha = (fadeInFrac * fadeOutFrac * 255f).toInt().coerceIn(0, 255)
        // 渐变入场初期叠一层暗幕，保证真正从黑到亮柔和过渡
        if (fadeInFrac < 1f) {
            fillPaint.color = Color.argb(((1f - fadeInFrac) * 235f).toInt().coerceIn(0, 235), 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
        }
        val halfW = w * 0.5f
        val slideOffset = halfW * openFrac * 1.12f

        val leftCol = skin.accent.toArgb()
        val rightCol = skin.secondary.toArgb()

        if (skin.style == ClusterLayoutStyle.MECHA_WHITE) {
            // 机甲斜切装甲门向两侧滑开
            val slant = w * 0.08f
            val leftPath = Path().apply {
                moveTo(-slideOffset, 0f)
                lineTo(halfW + slant - slideOffset, 0f)
                lineTo(halfW - slant - slideOffset, h)
                lineTo(-slideOffset, h)
                close()
            }
            val rightPath = Path().apply {
                moveTo(halfW + slant + slideOffset, 0f)
                lineTo(w + slideOffset, 0f)
                lineTo(w + slideOffset, h)
                lineTo(halfW - slant + slideOffset, h)
                close()
            }
            fillPaint.color = Color.argb(alpha, Color.red(skin.bgStart.toArgb()), Color.green(skin.bgStart.toArgb()), Color.blue(skin.bgStart.toArgb()))
            canvas.drawPath(leftPath, fillPaint)
            fillPaint.color = Color.argb(alpha, Color.red(leftCol), Color.green(leftCol), Color.blue(leftCol))
            canvas.drawPath(rightPath, fillPaint)

            // 居中科技能量光束
            strokePaint.color = Color.argb(alpha, 255, 255, 255)
            strokePaint.strokeWidth = 6f * (1f - openFrac)
            canvas.drawLine(halfW + slant - slideOffset, 0f, halfW - slant - slideOffset, h, strokePaint)
            canvas.drawLine(halfW + slant + slideOffset, 0f, halfW - slant + slideOffset, h, strokePaint)
        } else {
            // 左右撞色漫画幕布 + 中央锯齿闪电爆发
            fillPaint.color = Color.argb(alpha, Color.red(leftCol), Color.green(leftCol), Color.blue(leftCol))
            canvas.drawRect(-slideOffset, 0f, halfW - slideOffset, h, fillPaint)
            fillPaint.color = Color.argb(alpha, Color.red(rightCol), Color.green(rightCol), Color.blue(rightCol))
            canvas.drawRect(halfW + slideOffset, 0f, w + slideOffset, h, fillPaint)

            // 中央星芒爆发 + 主题标题
            if (openFrac < 0.7f) {
                val burstAlpha = (fadeInFrac * (1f - openFrac / 0.7f) * 255f).toInt().coerceIn(0, 255)
                val cx = halfW
                val cy = h * 0.52f
                val burstR = h * (0.28f + openFrac * 0.14f)
                val star = Path()
                val spikes = 12
                for (i in 0 until spikes * 2) {
                    val ang = Math.toRadians((i * 360.0 / (spikes * 2)))
                    val r = if (i % 2 == 0) burstR else burstR * 0.58f
                    val px = cx + (cos(ang) * r).toFloat()
                    val py = cy + (sin(ang) * r).toFloat()
                    if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
                }
                star.close()
                fillPaint.color = Color.argb(burstAlpha, 255, 255, 255)
                canvas.drawPath(star, fillPaint)
                strokePaint.color = Color.argb(burstAlpha, 30, 30, 30)
                strokePaint.strokeWidth = 4f
                canvas.drawPath(star, strokePaint)

                textPaint.color = Color.argb(burstAlpha, 24, 24, 27)
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.textSize = h * 0.056f
                canvas.drawText(skin.title, cx, cy + h * 0.02f, textPaint)
            }
        }
    }

    /**
     * #2 仪表右侧放歌卡片槽位坐标校准网格（10×10 分格 + X/Y 编号 + 十字准星）
     * 实车拍一张照片即可精确锁定该槽位裁切出的矩形区域。
     */
    private fun drawHoldToExitRing(canvas: Canvas, cx: Float, cy: Float, progress: Float) {
        val r = 68f
        fillPaint.color = Color.argb(185, 0, 0, 0)
        canvas.drawCircle(cx, cy, r + 10f, fillPaint)
        strokePaint.strokeWidth = 10f
        strokePaint.color = Color.argb(90, 255, 255, 255)
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rect, -90f, 360f, false, strokePaint)
        strokePaint.color = Color.rgb(239, 68, 68)
        canvas.drawArc(rect, -90f, 360f * progress.coerceIn(0f, 1f), false, strokePaint)

        val remainSec = ((1f - progress) * 3f).coerceAtLeast(0f)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.color = Color.WHITE
        textPaint.textSize = 26f
        canvas.drawText(String.format("%.1fs", remainSec), cx, cy + 4f, textPaint)
        textPaint.textSize = 15f
        textPaint.color = Color.argb(220, 255, 255, 255)
        canvas.drawText("松开取消", cx, cy + 28f, textPaint)
    }

    private fun drawCalibrationGrid(canvas: Canvas, w: Float, h: Float) {
        val cols = 10
        val rows = 10
        // 半透明深底提高数字可读性
        fillPaint.color = Color.argb(115, 0, 0, 0)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        strokePaint.color = Color.argb(190, 0, 230, 255)
        strokePaint.strokeWidth = 2.5f
        for (i in 0..cols) {
            val x = w * i / cols
            canvas.drawLine(x, 0f, x, h, strokePaint)
        }
        for (j in 0..rows) {
            val y = h * j / rows
            canvas.drawLine(0f, y, w, y, strokePaint)
        }

        // 中心红十字准星
        strokePaint.color = Color.argb(230, 255, 82, 82)
        strokePaint.strokeWidth = 4f
        canvas.drawLine(w * 0.5f, 0f, w * 0.5f, h, strokePaint)
        canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, strokePaint)

        // 每个格子中心标注 "列,行"（例如 7,4）方便被小窗裁切时也能一眼看清位置
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = (min(w / cols, h / rows) * 0.30f).coerceIn(14f, 34f)
        for (i in 0 until cols) {
            for (j in 0 until rows) {
                val cx = w * (i + 0.5f) / cols
                val cy = h * (j + 0.5f) / rows + textPaint.textSize * 0.35f
                textPaint.color = Color.argb(245, 255, 235, 59)
                canvas.drawText("$i,$j", cx, cy, textPaint)
            }
        }
    }

    private fun drawPopArtEdgeDecor(canvas: Canvas, w: Float, h: Float, col1: Int, col2: Int) {
        val c1 = Color.argb(55, Color.red(col1), Color.green(col1), Color.blue(col1))
        val c2 = Color.argb(55, Color.red(col2), Color.green(col2), Color.blue(col2))
        fillPaint.color = c1
        canvas.drawCircle(w * 0.06f, h * 0.24f, h * 0.14f, fillPaint)
        canvas.drawCircle(w * 0.14f, h * 0.76f, h * 0.09f, fillPaint)
        fillPaint.color = c2
        canvas.drawCircle(w * 0.94f, h * 0.24f, h * 0.14f, fillPaint)
        canvas.drawCircle(w * 0.86f, h * 0.76f, h * 0.09f, fillPaint)
    }

    private fun drawAnalogTickDial(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        maxMarks: Int,
        stepLabelMultiplier: Int,
        redlineStart: Int,
        unitLabel: String,
        ringColor: Int,
        dialFaceColor: Int,
        textPrimary: Int,
        textSecondary: Int
    ) {
        // 表盘底面 + 外光环
        fillPaint.color = dialFaceColor
        canvas.drawCircle(cx, cy, radius, fillPaint)

        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        strokePaint.strokeWidth = radius * 0.075f
        strokePaint.color = Color.argb(60, Color.red(ringColor), Color.green(ringColor), Color.blue(ringColor))
        canvas.drawArc(rect, 135f, 270f, false, strokePaint)

        strokePaint.color = ringColor
        canvas.drawArc(rect, 135f, 270f * progress, false, strokePaint)

        // 精细刻度线与数字（0~8 或 0~240）
        val totalSubTicks = maxMarks * 2
        for (i in 0..totalSubTicks) {
            val frac = i.toFloat() / totalSubTicks.toFloat()
            val deg = 135f + 270f * frac
            val rad = Math.toRadians(deg.toDouble())
            val isMajor = i % 2 == 0
            val majorIdx = i / 2
            val isRed = majorIdx >= redlineStart
            val innerR = radius * if (isMajor) 0.76f else 0.83f
            val outerR = radius * 0.91f
            strokePaint.strokeWidth = if (isMajor) radius * 0.028f else radius * 0.014f
            strokePaint.color = if (isRed) Color.rgb(239, 68, 68) else textSecondary
            canvas.drawLine(
                cx + (cos(rad) * innerR).toFloat(),
                cy + (sin(rad) * innerR).toFloat(),
                cx + (cos(rad) * outerR).toFloat(),
                cy + (sin(rad) * outerR).toFloat(),
                strokePaint
            )
            if (isMajor) {
                val labelR = radius * 0.62f
                textPaint.color = if (isRed) Color.rgb(239, 68, 68) else textPrimary
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.textSize = radius * if (stepLabelMultiplier >= 10) 0.122f else 0.145f
                canvas.drawText(
                    "${majorIdx * stepLabelMultiplier}",
                    cx + (cos(rad) * labelR).toFloat(),
                    cy + (sin(rad) * labelR).toFloat() + radius * 0.05f,
                    textPaint
                )
            }
        }

        // 单位小字
        textPaint.color = textSecondary
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = radius * 0.115f
        canvas.drawText(unitLabel, cx, cy + radius * 0.56f, textPaint)

        // 锐利发光指针 + 中心轴帽
        val rad = Math.toRadians((135f + 270f * progress).toDouble())
        needlePaint.strokeWidth = radius * 0.042f
        needlePaint.color = ringColor
        canvas.drawLine(
            cx - (cos(rad) * radius * 0.14f).toFloat(),
            cy - (sin(rad) * radius * 0.14f).toFloat(),
            cx + (cos(rad) * radius * 0.78f).toFloat(),
            cy + (sin(rad) * radius * 0.78f).toFloat(),
            needlePaint
        )
        fillPaint.color = ringColor
        canvas.drawCircle(cx, cy, radius * 0.095f, fillPaint)
        fillPaint.color = dialFaceColor
        canvas.drawCircle(cx, cy, radius * 0.045f, fillPaint)
    }

    private fun drawSimpleArcRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        ringColor: Int,
        textPrimary: Int,
        textSecondary: Int,
        bigText: String,
        subText: String
    ) {
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        strokePaint.strokeWidth = radius * 0.12f
        strokePaint.color = Color.argb(42, Color.red(textPrimary), Color.green(textPrimary), Color.blue(textPrimary))
        canvas.drawArc(rect, 135f, 270f, false, strokePaint)
        strokePaint.color = ringColor
        canvas.drawArc(rect, 135f, 270f * progress, false, strokePaint)

        textPaint.color = textPrimary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = radius * 0.42f
        canvas.drawText(bigText, cx, cy + radius * 0.12f, textPaint)

        textPaint.color = textSecondary
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = radius * 0.15f
        canvas.drawText(subText, cx, cy + radius * 0.42f, textPaint)
    }

    private fun drawSlantedEnergyBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        barW: Float,
        barH: Float,
        progress: Float,
        activeColor: Int,
        trackColor: Int,
        flipRight: Boolean
    ) {
        val segCount = 18
        val gap = (barW * 0.012f).coerceAtLeast(1.2f)
        val segW = (barW - gap * (segCount - 1)) / segCount
        val skew = (barH * 0.18f) * (if (flipRight) -1f else 1f)
        val activeSegs = (segCount * progress).toInt().coerceIn(0, segCount)

        for (i in 0 until segCount) {
            val idx = if (flipRight) (segCount - 1 - i) else i
            val x = left + idx * (segW + gap)
            val isLit = i < activeSegs
            val p = Path().apply {
                moveTo(x + skew, top)
                lineTo(x + segW + skew, top)
                lineTo(x + segW, top + barH)
                lineTo(x, top + barH)
                close()
            }
            fillPaint.color = if (isLit) activeColor else trackColor
            canvas.drawPath(p, fillPaint)
        }
    }

    /**
     * 中央下方安全区实时三行歌词 + 动态音频声浪柱（完全避让上方原厂车速与底部原厂 ODO/挡位）
     */
    private fun drawCenterLyricsStage(
        canvas: Canvas,
        cx: Float,
        topY: Float,
        bottomY: Float,
        maxWidth: Float,
        accent: Int,
        primary: Int,
        secondary: Int,
        withSpectrum: Boolean
    ) {
        val media = MediaNotificationStore.nowPlaying
        val stageH = bottomY - topY
        val titleLine = if (media.artist.isNotBlank()) "${media.title} · ${media.artist}" else media.title
        val prevLine = media.lyricPrev.trim()
        val currLine = media.lyricCurrent.trim().ifBlank { "♪ 等待音乐同步..." }

        fun clipText(src: String, maxChars: Int): String =
            if (src.length <= maxChars) src else src.take(maxChars - 1) + "…"

        // 歌曲名小标题
        textPaint.color = secondary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = (stageH * 0.095f).coerceIn(6f, 30f)
        canvas.drawText(clipText(titleLine, 22), cx, topY + stageH * 0.16f, textPaint)

        // 上一句淡色歌词
        if (prevLine.isNotBlank()) {
            textPaint.color = Color.argb(150, Color.red(secondary), Color.green(secondary), Color.blue(secondary))
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = (stageH * 0.085f).coerceIn(5.5f, 26f)
            canvas.drawText(clipText(prevLine, 24), cx, topY + stageH * 0.34f, textPaint)
        }

        // 当前高亮大号歌词
        textPaint.color = accent
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = (stageH * 0.135f).coerceIn(8f, 40f)
        canvas.drawText(clipText(currLine, 20), cx, topY + stageH * 0.54f, textPaint)

        // 底部动态音频律动声浪柱（24 根柱子柔和跳动）
        if (withSpectrum) {
            val bars = 24
            val specW = maxWidth * 0.88f
            val startX = cx - specW / 2f
            val step = specW / bars
            val barW = (step * 0.56f).coerceAtLeast(3f)
            val baseY = bottomY - 4f
            val maxBarH = stageH * 0.28f
            val activeNow = (System.currentTimeMillis() - media.updatedAtMs) < 120_000L
            for (i in 0 until bars) {
                val centerWeight = 1f - abs((i - bars / 2f) / (bars / 2f)) * 0.72f
                val wave = if (activeNow) {
                    (0.30f + 0.70f * abs(sin(eqPhase.toDouble() + i * 0.45))).toFloat()
                } else {
                    0.22f
                }
                val staticWave = (0.35 + 0.55 * abs(sin(i * 0.55))).toFloat()
                val bh = (maxBarH * centerWeight * (if (animateLoop) wave else staticWave)).coerceAtLeast(2f)
                val bx = startX + i * step
                fillPaint.color = Color.argb(
                    (130 + 115 * centerWeight).toInt().coerceIn(80, 245),
                    Color.red(accent), Color.green(accent), Color.blue(accent)
                )
                canvas.drawRoundRect(bx, baseY - bh, bx + barW, baseY, 4f, 4f, fillPaint)
            }
        }
    }
}

object ProjectionExitOverlay {
    private var overlayView: View? = null

    fun show(hostContext: Context, onExit: () -> Unit) {
        dismiss(hostContext)
        val appCtx = hostContext.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(appCtx)) return
        val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val btn = android.widget.TextView(appCtx).apply {
            text = "  停止投射 ✕  "
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            setPadding(36, 20, 36, 20)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.argb(235, 229, 57, 53))
                setStroke(3, Color.WHITE)
            }
            setOnClickListener {
                onExit()
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.END
            x = 40
            y = 40
        }
        runCatching {
            wm.addView(btn, lp)
            overlayView = btn
        }
    }

    fun dismiss(hostContext: Context) {
        val v = overlayView ?: return
        overlayView = null
        val wm = hostContext.applicationContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeView(v) }
    }
}
