package com.xingyuel.cockpit.wallpaper

import android.app.Presentation
import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.MimeTypeMap
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import com.xingyuel.cockpit.cluster.ClusterOverlayConfig
import java.io.File
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V15.39.0 壁纸与屏保中心核心引擎：
 * 1) 实车原车壁纸 Binder 直控（probe_report.txt 验证）：
 *    - dimprotocol [ecarx.dimprotocol.IDIMProtocolService]
 *      tx8 = setWallPaperValue(int), tx9 = getWallPaperValue()
 *      tx10 = setFestivalPaperValue(int), tx11 = getFestivalPaperValue()
 *    - 车辆设置属性：SETTING_FUNC_WALLPAPER_SYNC (0x20210100) / STYLE (0x20210200)
 * 2) 主驾仪表 / 副驾屏 / 中控桌面 / 屏保 独立自定义静态图片或循环静音 MP4 视频
 * 3) 昼夜壁纸独立保存（白天 / 夜晚 / 自动跟随主题），一键切换即时生效
 * 4) 副驾屏独立 Presentation 壁纸/屏保（轻点屏幕或主控按钮即可退出，不挡操作）
 */
object WallpaperStore {
    private const val PREFS = "xyl_wallpaper_prefs"

    const val MODE_DAY = "day"
    const val MODE_NIGHT = "night"
    const val MODE_AUTO = "auto"

    const val SLOT_CLUSTER_DAY = "cluster_day"
    const val SLOT_CLUSTER_NIGHT = "cluster_night"
    const val SLOT_PASSENGER_DAY = "passenger_day"
    const val SLOT_PASSENGER_NIGHT = "passenger_night"
    const val SLOT_CENTER_DAY = "center_day"
    const val SLOT_CENTER_NIGHT = "center_night"
    const val SLOT_SCREENSAVER_DAY = "screensaver_day"
    const val SLOT_SCREENSAVER_NIGHT = "screensaver_night"

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getDayNightMode(ctx: Context): String =
        sp(ctx).getString("day_night_mode", MODE_AUTO) ?: MODE_AUTO

    fun setDayNightMode(ctx: Context, mode: String) {
        sp(ctx).edit().putString("day_night_mode", mode).apply()
        ClusterOverlayConfig.refreshActive()
    }

    fun effectiveIsNight(ctx: Context, appDarkMode: Boolean): Boolean = when (getDayNightMode(ctx)) {
        MODE_DAY -> false
        MODE_NIGHT -> true
        else -> appDarkMode
    }

    fun getSlotPath(ctx: Context, slot: String): String =
        sp(ctx).getString("path_$slot", "")?.takeIf { File(it).exists() } ?: ""

    fun clearSlot(ctx: Context, slot: String) {
        val old = getSlotPath(ctx, slot)
        if (old.isNotBlank()) {
            runCatching { File(old).delete() }
        }
        sp(ctx).edit().remove("path_$slot").apply()
        ClusterOverlayConfig.refreshActive()
    }

    fun getActiveClusterPath(ctx: Context, appDarkMode: Boolean): String {
        val isNight = effectiveIsNight(ctx, appDarkMode)
        val primary = getSlotPath(ctx, if (isNight) SLOT_CLUSTER_NIGHT else SLOT_CLUSTER_DAY)
        if (primary.isNotBlank()) return primary
        return getSlotPath(ctx, if (isNight) SLOT_CLUSTER_DAY else SLOT_CLUSTER_NIGHT)
    }

    fun getActivePassengerPath(ctx: Context, appDarkMode: Boolean): String {
        val isNight = effectiveIsNight(ctx, appDarkMode)
        val primary = getSlotPath(ctx, if (isNight) SLOT_PASSENGER_NIGHT else SLOT_PASSENGER_DAY)
        if (primary.isNotBlank()) return primary
        return getSlotPath(ctx, if (isNight) SLOT_PASSENGER_DAY else SLOT_PASSENGER_NIGHT)
    }

    fun getActiveScreensaverPath(ctx: Context, appDarkMode: Boolean): String {
        val isNight = effectiveIsNight(ctx, appDarkMode)
        val primary = getSlotPath(ctx, if (isNight) SLOT_SCREENSAVER_NIGHT else SLOT_SCREENSAVER_DAY)
        if (primary.isNotBlank()) return primary
        return getSlotPath(ctx, if (isNight) SLOT_SCREENSAVER_DAY else SLOT_SCREENSAVER_NIGHT)
    }

    fun getActiveCenterPath(ctx: Context, appDarkMode: Boolean): String {
        val isNight = effectiveIsNight(ctx, appDarkMode)
        val primary = getSlotPath(ctx, if (isNight) SLOT_CENTER_NIGHT else SLOT_CENTER_DAY)
        if (primary.isNotBlank()) return primary
        return getSlotPath(ctx, if (isNight) SLOT_CENTER_DAY else SLOT_CENTER_NIGHT)
    }

    fun isVideoPath(path: String): Boolean {
        val lower = path.lowercase(Locale.US)
        return lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".mov")
    }

    private val mediaExts = setOf("jpg", "jpeg", "png", "webp", "mp4", "webm", "mkv", "mov")

    fun libraryDir(ctx: Context): File =
        com.xingyuel.cockpit.storage.BinzStorage.wallpaperLibraryDir(ctx.applicationContext)

    fun listLibraryMedia(ctx: Context): List<File> {
        val dirs = listOf(
            libraryDir(ctx),
            File(ctx.applicationContext.filesDir, "wallpaper_library")
        ).distinctBy { it.absolutePath }
        val libFiles = dirs.flatMap { dir ->
            dir.listFiles { f ->
                f.isFile && f.length() > 0L && f.extension.lowercase(Locale.US) in mediaExts
            }?.toList().orEmpty()
        }
        return libFiles.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }
    }

    private fun resolveExt(ctx: Context, uri: Uri): String {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri).orEmpty().lowercase(Locale.US)
        val pathExt = (uri.lastPathSegment ?: uri.path ?: "").substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            mime.contains("mp4") || pathExt == "mp4" -> "mp4"
            mime.contains("webm") || pathExt == "webm" -> "webm"
            mime.contains("mkv") || pathExt == "mkv" -> "mkv"
            mime.contains("mov") || pathExt == "mov" -> "mov"
            mime.contains("png") || pathExt == "png" -> "png"
            mime.contains("webp") || pathExt == "webp" -> "webp"
            mime.contains("jpeg") || mime.contains("jpg") || pathExt == "jpg" || pathExt == "jpeg" -> "jpg"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf { it.isNotBlank() }
                ?: pathExt.takeIf { it.length in 2..4 }
                ?: "jpg"
        }
    }

    fun importUriToLibrary(ctx: Context, uri: Uri): Result<File> = runCatching {
        val ext = resolveExt(ctx, uri)
        val dst = File(libraryDir(ctx), "media_${System.currentTimeMillis()}.$ext")
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取所选文件")
        if (dst.length() <= 0L) {
            runCatching { dst.delete() }
            error("所选文件为空")
        }
        dst
    }

    fun assignLibraryFileToSlot(ctx: Context, file: File, slot: String): Result<String> = runCatching {
        require(file.exists() && file.length() > 0L) { "素材文件不存在" }
        sp(ctx).edit().putString("path_$slot", file.absolutePath).apply()
        ClusterOverlayConfig.refreshActive()
        file.absolutePath
    }

    fun deleteLibraryFile(ctx: Context, file: File) {
        val allSlots = listOf(
            SLOT_CLUSTER_DAY, SLOT_CLUSTER_NIGHT,
            SLOT_PASSENGER_DAY, SLOT_PASSENGER_NIGHT,
            SLOT_CENTER_DAY, SLOT_CENTER_NIGHT,
            SLOT_SCREENSAVER_DAY, SLOT_SCREENSAVER_NIGHT
        )
        val editor = sp(ctx).edit()
        allSlots.forEach { slot ->
            if (sp(ctx).getString("path_$slot", "") == file.absolutePath) {
                editor.remove("path_$slot")
            }
        }
        editor.apply()
        runCatching { file.delete() }
        ClusterOverlayConfig.refreshActive()
    }

    fun copyPickedUriToLocal(ctx: Context, uri: Uri, slot: String): Result<String> = runCatching {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri).orEmpty().lowercase(Locale.US)
        val pathExt = (uri.lastPathSegment ?: uri.path ?: "").substringAfterLast('.', "").lowercase(Locale.US)
        val ext = when {
            mime.contains("mp4") || pathExt == "mp4" -> "mp4"
            mime.contains("webm") || pathExt == "webm" -> "webm"
            mime.contains("mkv") || pathExt == "mkv" -> "mkv"
            mime.contains("mov") || pathExt == "mov" -> "mov"
            mime.contains("png") || pathExt == "png" -> "png"
            mime.contains("webp") || pathExt == "webp" -> "webp"
            mime.contains("jpeg") || mime.contains("jpg") || pathExt == "jpg" || pathExt == "jpeg" -> "jpg"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf { it.isNotBlank() }
                ?: pathExt.takeIf { it.length in 2..4 }
                ?: "jpg"
        }
        val dir = com.xingyuel.cockpit.storage.BinzStorage.wallpaperDir(ctx.applicationContext)
        // 清理该槽位旧文件
        dir.listFiles { f -> f.name.startsWith("${slot}_") }?.forEach { runCatching { it.delete() } }
        val dst = File(dir, "${slot}_${System.currentTimeMillis()}.$ext")
        cr.openInputStream(uri)?.use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取所选文件")
        if (dst.length() <= 0L) error("所选文件为空")
        sp(ctx).edit().putString("path_$slot", dst.absolutePath).apply()
        ClusterOverlayConfig.refreshActive()
        dst.absolutePath
    }

    fun applyCenterSystemWallpaper(ctx: Context, path: String): Pair<Boolean, String> {
        if (path.isBlank()) return false to "请先选择中控桌面图片"
        if (isVideoPath(path)) return false to "原生桌面壁纸仅支持静态图片；视频请点下方「立即开启屏保」使用"
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > 1920 || opts.outHeight / sample > 1080) {
                sample *= 2
            }
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return false to "图片解码失败，请换一张 JPG/PNG 图片"
            val wm = WallpaperManager.getInstance(ctx.applicationContext)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
            } else {
                wm.setBitmap(bmp)
            }
            bmp.recycle()
            true to "已设置系统桌面壁纸！"
        }.getOrElse { err ->
            false to "原车桌面不支持直接设壁纸（${err.javaClass.simpleName}），已可改用屏保展示"
        }
    }
}

object EcarxWallpaperBridge {
    private const val SVC_DIM_PROTOCOL = "dimprotocol"
    private const val DESC_DIM_PROTOCOL = "ecarx.dimprotocol.IDIMProtocolService"
    private const val TX_SET_WALLPAPER = 8
    private const val TX_GET_WALLPAPER = 9
    private const val TX_SET_FESTIVAL = 10
    private const val TX_GET_FESTIVAL = 11

    const val SETTING_FUNC_WALLPAPER_SYNC = 0x20210100
    const val SETTING_FUNC_WALLPAPER_SYNC_STYLE = 0x20210200

    private fun getBinder(): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, SVC_DIM_PROTOCOL) as? IBinder
    } catch (_: Throwable) {
        null
    }

    fun isServiceOnline(): Boolean = getBinder() != null

    fun readDimWallpaperValue(): Int? = queryIntTx(TX_GET_WALLPAPER)

    fun readFestivalPaperValue(): Int? = queryIntTx(TX_GET_FESTIVAL)

    private fun queryIntTx(code: Int): Int? {
        val binder = getBinder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_DIM_PROTOCOL)
            val ok = binder.transact(code, data, reply, 0)
            if (!ok) return null
            reply.readException()
            reply.readInt()
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setDimWallpaperValue(index: Int): Pair<Boolean, String> =
        sendIntTx(TX_SET_WALLPAPER, index, "主驾仪表原车壁纸编号已设为 $index")

    fun setFestivalPaperValue(index: Int): Pair<Boolean, String> =
        sendIntTx(TX_SET_FESTIVAL, index, if (index == 0) "已关闭节日壁纸" else "节日壁纸编号已设为 $index")

    private fun sendIntTx(code: Int, value: Int, okMsg: String): Pair<Boolean, String> {
        val binder = getBinder() ?: return false to "未检测到 dimprotocol 服务（当前非星越L实车环境，请用下方自定义图/视频壁纸）"
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_DIM_PROTOCOL)
            data.writeInt(value)
            val ok = binder.transact(code, data, reply, 0)
            if (!ok) return false to "dimprotocol 接口拒绝了调用（tx$code）"
            reply.readException()
            true to okMsg
        } catch (t: Throwable) {
            false to "原车接口异常（${t.javaClass.simpleName}），可改用下方自定义图/视频壁纸"
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setWallpaperSync(context: Context, enabled: Boolean): Pair<Boolean, String> = runCatching {
        val cls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
        val car = cls.getMethod("create", Context::class.java).invoke(null, context.applicationContext)
            ?: return false to "Car API 未连接（非实车环境）"
        val func = car.javaClass.getMethod("getICarFunction").invoke(car)
            ?: return false to "ICarFunction 不可用"
        val ok = func.javaClass.getMethod(
            "setFunctionValue",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        ).invoke(func, SETTING_FUNC_WALLPAPER_SYNC, 0, if (enabled) 1 else 0) == true
        if (ok) true to if (enabled) "已开启多屏壁纸联动" else "已关闭多屏壁纸联动"
        else false to "原车壁纸联动接口返回 false"
    }.getOrElse {
        false to "未检测到实车多屏联动服务（可在下方单独设各屏壁纸）"
    }
}

/**
 * 独立副驾屏 / 全屏自定义屏保展示控制器（支持图片 & 循环静音 MP4 视频，轻点任意位置即退出）
 */
object MediaScreenController {
    private var passengerRef: WeakReference<MediaOverlayPresentation>? = null

    fun isPassengerShowing(): Boolean = passengerRef?.get()?.isShowing == true

    fun findPassengerDisplay(context: Context): Display? {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
        val displays = dm.displays ?: return null
        // 星越L 常见：0=中控, 1/2=主驾仪表, 3+=副驾屏；优先选非主屏且非已知仪表的副屏
        return displays.firstOrNull { it.displayId >= 3 }
            ?: displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    fun showPassengerMedia(context: Context, mediaPath: String, titleHint: String): Pair<Boolean, String> {
        val display = findPassengerDisplay(context)
            ?: return false to "未检测到副驾独立屏幕（连接星越L车机后可用，当前可在主控预览屏保）"
        dismissPassenger()
        return runCatching {
            val ctx = runCatching { context.applicationContext.createDisplayContext(display) }.getOrDefault(context)
            val p = MediaOverlayPresentation(ctx, display, mediaPath, titleHint) {
                passengerRef = null
            }
            p.show()
            passengerRef = WeakReference(p)
            true to "已投送到屏幕 #${display.displayId}（轻点副驾屏可随时退出）"
        }.getOrElse { e ->
            false to "投送副驾失败：${e.javaClass.simpleName}"
        }
    }

    fun dismissPassenger() {
        runCatching { passengerRef?.get()?.dismiss() }
        passengerRef = null
    }
}

class MediaOverlayPresentation(
    context: Context,
    display: Display,
    private val mediaPath: String,
    private val fallbackTitle: String,
    private val onClosed: () -> Unit
) : Presentation(context, display) {

    private var videoView: VideoView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            setBackgroundDrawableResource(android.R.color.black)
        }
        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            setOnClickListener {
                dismiss()
            }
        }
        if (mediaPath.isNotBlank() && File(mediaPath).exists()) {
            if (WallpaperStore.isVideoPath(mediaPath)) {
                val vv = VideoView(context).apply {
                    setVideoPath(mediaPath)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        mp.setVolume(0f, 0f)
                        start()
                    }
                    setOnErrorListener { _, _, _ -> true }
                }
                videoView = vv
                root.addView(
                    vv,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER
                    )
                )
            } else {
                val iv = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                root.addView(
                    iv,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                Thread {
                    val bmp = runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(mediaPath, bounds)
                        var sample = 1
                        while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1080) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        }
                        BitmapFactory.decodeFile(mediaPath, opts)
                    }.getOrNull()
                    if (bmp != null) {
                        iv.post { iv.setImageBitmap(bmp) }
                    }
                }.start()
            }
        } else {
            // 默认极简时钟屏保
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val now = Date()
            val timeTv = TextView(context).apply {
                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
                setTextColor(Color.WHITE)
                textSize = 72f
                typeface = Typeface.DEFAULT_BOLD
            }
            val dateTv = TextView(context).apply {
                text = "${SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA).format(now)} · $fallbackTitle"
                setTextColor(Color.argb(185, 226, 232, 240))
                textSize = 16f
            }
            val tipTv = TextView(context).apply {
                text = "轻点屏幕任意位置退出"
                setTextColor(Color.argb(130, 148, 163, 184))
                textSize = 12f
                setPadding(0, 28, 0, 0)
            }
            col.addView(timeTv)
            col.addView(dateTv)
            col.addView(tipTv)
            root.addView(
                col,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )
        }
        setContentView(root)
    }

    override fun dismiss() {
        runCatching { videoView?.stopPlayback() }
        videoView = null
        super.dismiss()
        onClosed()
    }
}
