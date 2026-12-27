package com.xingyuel.cockpit.cluster

import android.app.Presentation
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import com.xingyuel.cockpit.car.VehicleSnapshot
import java.io.File
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 主驾仪表盘全屏图形化投射界面（支持双指针、机甲HUD、极简和自定义图片皮肤）。
 * 自动兼容星越L Display #2（1920x1080 时仅渲染上半 1920x720 仪表区，不侵入下半 HUD）。
 */
class ClusterPresentation(
    context: Context,
    display: Display,
    private var skin: ClusterSkin = ClusterSkinCatalog.builtInSkins.first()
) : Presentation(context, display) {

    private var canvasView: ClusterNativeView? = null
    private var latestSnapshot: VehicleSnapshot = VehicleSnapshot()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawableResource(android.R.color.transparent)
        }
        val view = ClusterNativeView(context).apply {
            update(skin, latestSnapshot)
        }
        canvasView = view
        setContentView(view)
    }

    fun updateSkin(newSkin: ClusterSkin) {
        skin = newSkin
        canvasView?.update(skin, latestSnapshot)
    }

    fun updateSnapshot(s: VehicleSnapshot) {
        latestSnapshot = s
        canvasView?.update(skin, latestSnapshot)
    }

    companion object {
        fun createAndShow(
            hostContext: Context,
            display: Display,
            skin: ClusterSkin,
            snapshot: VehicleSnapshot
        ): ClusterPresentation? {
            val appCtx = hostContext.applicationContext
            val displayCtx = runCatching { appCtx.createDisplayContext(display) }.getOrDefault(hostContext)

            // 1. 优先尝试悬浮层模式（Android 9 在多屏常驻最稳，切走主界面不消失）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(appCtx)) {
                try {
                    val p = ClusterPresentation(displayCtx, display, skin)
                    p.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                    p.show()
                    p.updateSnapshot(snapshot)
                    return p
                } catch (_: Throwable) {
                    // 回退标准 Presentation
                }
            }

            // 2. 兜底标准 Presentation 模式
            return runCatching {
                val p = ClusterPresentation(hostContext, display, skin)
                p.show()
                p.updateSnapshot(snapshot)
                p
            }.getOrNull()
        }
    }
}

private class ClusterNativeView(context: Context) : View(context) {
    private var skin: ClusterSkin = ClusterSkinCatalog.builtInSkins.first()
    private var snapshot: VehicleSnapshot = VehicleSnapshot()
    private var cachedImagePath: String? = null
    private var cachedBitmap: Bitmap? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    fun update(newSkin: ClusterSkin, newSnapshot: VehicleSnapshot) {
        skin = newSkin
        snapshot = newSnapshot
        if (cachedImagePath != newSkin.customImagePath) {
            cachedImagePath = newSkin.customImagePath
            cachedBitmap = newSkin.customImagePath?.let { path ->
                val f = File(path)
                if (f.exists()) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null
            }
        }
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val fullW = width.toFloat()
        val fullH = height.toFloat()
        if (fullW <= 10f || fullH <= 10f) return

        // 如果屏幕是 1920x1080（KX11 仪表+HUD合屏），仪表区只画上半 720px，下半留黑
        val drawH = if (fullW >= 1800f && fullH >= 1000f) 720f else fullH
        if (drawH < fullH) {
            bgPaint.shader = null
            bgPaint.color = Color.BLACK
            canvas.drawRect(0f, drawH, fullW, fullH, bgPaint)
        }

        // 背景：自定义图片或苹果风渐变
        val bmp = cachedBitmap
        if (bmp != null) {
            val src = Rect(0, 0, bmp.width, bmp.height)
            val dst = RectF(0f, 0f, fullW, drawH)
            canvas.drawBitmap(bmp, src, dst, null)
            scrimPaint.color = Color.argb(65, 0, 0, 0)
            canvas.drawRect(dst, scrimPaint)
        } else {
            bgPaint.shader = LinearGradient(
                0f, 0f, fullW, drawH,
                skin.bgStart.toArgb(), skin.bgEnd.toArgb(),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, fullW, drawH, bgPaint)
        }

        val accent = skin.accent.toArgb()
        val accent2 = skin.secondary.toArgb()
        val primary = skin.textPrimary.toArgb()
        val secondary = skin.textSecondary.toArgb()

        val radius = min(fullW * 0.16f, drawH * 0.34f)
        val cy = drawH * 0.50f
        val leftCx = fullW * 0.22f
        val rightCx = fullW * 0.78f

        // 左侧：转速表圆环 + 指针
        val rpmVal = snapshot.rpm ?: 0
        drawDial(
            canvas, leftCx, cy, radius,
            progress = (rpmVal / 7000f).coerceIn(0f, 1f),
            ringColor = accent,
            trackColor = Color.argb(45, Color.red(primary), Color.green(primary), Color.blue(primary)),
            bigText = if (snapshot.rpm != null) String.format("%.1f", rpmVal / 1000f) else "--",
            subText = "x1000 RPM",
            textPrimary = primary,
            textSecondary = secondary
        )

        // 右侧：车速表圆环 + 指针
        val spdVal = snapshot.speedKmh ?: 0
        drawDial(
            canvas, rightCx, cy, radius,
            progress = (spdVal / 240f).coerceIn(0f, 1f),
            ringColor = accent2,
            trackColor = Color.argb(45, Color.red(primary), Color.green(primary), Color.blue(primary)),
            bigText = if (snapshot.speedKmh != null) "$spdVal" else "--",
            subText = "KM/H",
            textPrimary = primary,
            textSecondary = secondary
        )

        // 中央大数字车速 + 挡位
        textPaint.color = primary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = drawH * 0.24f
        canvas.drawText(if (snapshot.speedKmh != null) "$spdVal" else "--", fullW * 0.5f, drawH * 0.48f, textPaint)

        textPaint.color = accent
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = drawH * 0.065f
        canvas.drawText("KM/H  ·  ${snapshot.gear} 挡", fullW * 0.5f, drawH * 0.58f, textPaint)

        // 底部状态条（油量、续航、水温、室内温度）
        val fuelStr = "油量 ${snapshot.fuelPercent.toInt()}% (${String.format("%.1f", snapshot.fuelLiters)}L)"
        val rangeStr = snapshot.rangeKm?.let { "续航 ${it}km" } ?: ""
        val coolStr = snapshot.avgFuelL100?.let { "油耗 ${String.format("%.1f", it)}" } ?: "油耗 --"
        val inTempStr = snapshot.indoorTempC?.let { "车内 ${String.format("%.1f", it)}°C" } ?: ""
        val bottomLine = listOf(fuelStr, rangeStr, coolStr, inTempStr).filter { it.isNotEmpty() }.joinToString("   |   ")

        textPaint.color = secondary
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = drawH * 0.044f
        canvas.drawText(bottomLine, fullW * 0.5f, drawH * 0.88f, textPaint)
    }

    private fun drawDial(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        ringColor: Int,
        trackColor: Int,
        bigText: String,
        subText: String,
        textPrimary: Int,
        textSecondary: Int
    ) {
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        ringBgPaint.strokeWidth = radius * 0.13f
        ringBgPaint.color = trackColor
        canvas.drawArc(rect, 135f, 270f, false, ringBgPaint)

        ringFgPaint.strokeWidth = radius * 0.13f
        ringFgPaint.color = ringColor
        canvas.drawArc(rect, 135f, 270f * progress, false, ringFgPaint)

        // 指针
        val rad = Math.toRadians((135f + 270f * progress).toDouble())
        needlePaint.strokeWidth = radius * 0.045f
        needlePaint.color = ringColor
        canvas.drawLine(
            cx + (radius * 0.25f * cos(rad)).toFloat(),
            cy + (radius * 0.25f * sin(rad)).toFloat(),
            cx + (radius * 0.84f * cos(rad)).toFloat(),
            cy + (radius * 0.84f * sin(rad)).toFloat(),
            needlePaint
        )

        textPaint.color = textPrimary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = radius * 0.36f
        canvas.drawText(bigText, cx, cy + radius * 0.56f, textPaint)

        textPaint.color = textSecondary
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textSize = radius * 0.15f
        canvas.drawText(subText, cx, cy + radius * 0.78f, textPaint)
    }
}

/**
 * 投射期间悬浮在主屏右上角的「停止投射 ✕」急救按钮：
 * 即使投射盖住了中控主屏(#0)或任何屏幕，点一下即可立刻退出投射！
 */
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
