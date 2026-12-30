package com.xingyuel.cockpit.wallpaper

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.VideoView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V15.44.0 原生 Android DreamService 屏保组件
 * - 通过 ADB 一键替换系统屏保组件：
 *   settings put secure screensaver_components com.xingyuel.cockpit/.wallpaper.BinzDreamService
 *   settings put secure screensaver_enabled 1
 * - 熄屏/进入屏保时自动播放用户选定的白天/夜晚图片或静音循环 MP4 视频；轻点任意位置退出
 */
class BinzDreamService : DreamService() {
    private var mediaRoot: FrameLayout? = null
    private var clockHandler: Handler? = null
    private var clockRunnable: Runnable? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = true

        val isDark = getSharedPreferences("xyl_prefs", Context.MODE_PRIVATE)
            .getBoolean("app_dark_mode", false)
        val path = WallpaperStore.getActiveScreensaverPath(this, isDark)
        val (root, handler, runnable) = ScreensaverViewFactory.buildView(
            ctx = this,
            mediaPath = path,
            onDismiss = { finish() }
        )
        mediaRoot = root
        clockHandler = handler
        clockRunnable = runnable
        setContentView(root)
    }

    override fun onDetachedFromWindow() {
        clockRunnable?.let { clockHandler?.removeCallbacks(it) }
        clockHandler = null
        clockRunnable = null
        runCatching {
            val vv = mediaRoot?.findViewWithTag<VideoView>("screensaver_video")
            vv?.stopPlayback()
        }
        mediaRoot = null
        super.onDetachedFromWindow()
    }
}

/**
 * V15.44.0 无障碍窗口拦截注入接管器
 * - 监听车机前台窗口变化（TYPE_WINDOW_STATE_CHANGED），一旦命中原厂屏保包名/类名关键词，
 *   立刻在原厂屏保正上方叠加全屏自定义图片或静音循环 MP4 覆盖层；点任意位置退出
 */
object ScreensaverHijackManager {
    private const val PREFS = "xyl_prefs"
    private const val KEY_ENABLED = "screensaver_hijack_enabled"
    private const val KEY_KEYWORDS = "screensaver_hijack_keywords"
    const val DEFAULT_KEYWORDS = "com.geely.screensaver,screensaver,standby,offscreen,screenoff,dream,ecarx.clock,geely.clock,dim.saver"
    const val ADB_SET_DREAM_CMD =
        "settings put secure screensaver_components com.xingyuel.cockpit/.wallpaper.BinzDreamService && settings put secure screensaver_enabled 1"
    const val ADB_DETECT_OEM_CMD =
        "dumpsys window | grep -E \"mCurrentFocus|mFocusedApp\""

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var clockHandler: Handler? = null
    private var clockRunnable: Runnable? = null
    @Volatile
    private var lastTriggerMs: Long = 0L

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) dismiss(ctx)
    }

    fun getKeywordsRaw(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_KEYWORDS, DEFAULT_KEYWORDS)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_KEYWORDS

    fun setKeywordsRaw(ctx: Context, raw: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_KEYWORDS, raw.trim().ifBlank { DEFAULT_KEYWORDS }).apply()
    }

    fun isShowing(): Boolean = overlayView != null

    fun onWindowChanged(ctx: Context, pkg: String?, cls: String?) {
        if (!isEnabled(ctx)) return
        val p = pkg.orEmpty().lowercase(Locale.US)
        val c = cls.orEmpty().lowercase(Locale.US)
        if (p.isBlank() || p == ctx.packageName.lowercase(Locale.US)) return
        if (p == "com.android.systemui" && !c.contains("saver") && !c.contains("dream") && !c.contains("offscreen") && !c.contains("standby")) {
            return
        }
        val combined = "$p/$c"
        val hit = getKeywordsRaw(ctx)
            .split(',', '，', '\n')
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.length >= 3 }
            .any { combined.contains(it) }
        if (!hit) return

        val now = System.currentTimeMillis()
        if (overlayView != null || now - lastTriggerMs < 1500L) return
        lastTriggerMs = now

        val isDark = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("app_dark_mode", false)
        val path = WallpaperStore.getActiveScreensaverPath(ctx, isDark)
        mainHandler.post { showOverlay(ctx.applicationContext, path) }
    }

    fun showOverlay(ctx: Context, mediaPath: String) {
        if (overlayView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) return
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val (root, handler, runnable) = ScreensaverViewFactory.buildView(
            ctx = ctx,
            mediaPath = mediaPath,
            onDismiss = { dismiss(ctx) }
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )
        runCatching {
            wm.addView(root, lp)
            overlayView = root
            clockHandler = handler
            clockRunnable = runnable
        }
    }

    fun dismiss(ctx: Context) {
        mainHandler.post {
            clockRunnable?.let { clockHandler?.removeCallbacks(it) }
            clockHandler = null
            clockRunnable = null
            val v = overlayView ?: return@post
            overlayView = null
            runCatching {
                val vv = v.findViewWithTag<VideoView>("screensaver_video")
                vv?.stopPlayback()
            }
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeViewImmediate(v) }
        }
    }
}

private object ScreensaverViewFactory {
    fun buildView(
        ctx: Context,
        mediaPath: String,
        onDismiss: () -> Unit
    ): Triple<FrameLayout, Handler?, Runnable?> {
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(AndroidColor.BLACK)
            isClickable = true
            isFocusable = true
            setOnClickListener { onDismiss() }
        }

        val hasMedia = mediaPath.isNotBlank() && File(mediaPath).exists()
        val isVid = hasMedia && WallpaperStore.isVideoPath(mediaPath)
        var handler: Handler? = null
        var runnable: Runnable? = null

        if (isVid) {
            val vv = VideoView(ctx).apply {
                tag = "screensaver_video"
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
                setVideoPath(mediaPath)
                setOnPreparedListener { mp ->
                    runCatching {
                        mp.isLooping = true
                        mp.setVolume(0f, 0f)
                        start()
                    }
                }
                setOnErrorListener { _, _, _ -> true }
                setOnClickListener { onDismiss() }
            }
            root.addView(vv)
        } else if (hasMedia) {
            val bmp = runCatching { BitmapFactory.decodeFile(mediaPath) }.getOrNull()
            if (bmp != null) {
                val iv = ImageView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(bmp)
                    setOnClickListener { onDismiss() }
                }
                root.addView(iv)
            }
        } else {
            val tv = TextView(ctx).apply {
                setTextColor(AndroidColor.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            }
            root.addView(tv)
            val fmt = SimpleDateFormat("HH:mm", Locale.US)
            handler = Handler(Looper.getMainLooper())
            runnable = object : Runnable {
                override fun run() {
                    tv.text = fmt.format(Date())
                    handler.postDelayed(this, 15_000L)
                }
            }
            runnable.run()
        }

        // 底部淡雅退出提示
        val hint = TextView(ctx).apply {
            text = "轻点屏幕任意位置退出"
            setTextColor(AndroidColor.argb(130, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = 28 }
        }
        root.addView(hint)

        return Triple(root, handler, runnable)
    }
}
