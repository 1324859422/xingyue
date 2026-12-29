package com.xingyuel.cockpit.automation

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * V15.7.0 吉利星越L 四通道方向盘方控监听与实时按键抓码器：
 * - 通道 1：Activity dispatchKeyEvent 物理按键直捕（2021 款银河 OS 上按方向盘键立刻抓到真实 keyCode）
 * - 通道 2：标准 Android MediaSession 媒体键接管（兼容第三方音乐切歌）
 * - 通道 3：车机方控广播嗅探器（ACTION_MEDIA_BUTTON + 常见吉利/ECARX 方控广播）
 * - 通道 4：OneOS 服务兼容绑定（仅当车机装有 com.geely.service.oneosapi 时静默连接，2021 款银河 OS 不再报红）
 */
object OneOsWheelKeyController {
    const val KEY_PLAY_PAUSE = 200085
    const val KEY_NEXT = 200087
    const val KEY_PREVIOUS = 200088
    const val KEY_MODE = 200110
    const val KEY_WECHAT = 200400

    private const val PKG_ONEOS = "com.geely.service.oneosapi"
    private const val ACTION_ONEOS = "com.geely.service.oneosapi.OneOSApiService"

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _lastEventText = MutableStateFlow("待开启监听")
    val lastEventText: StateFlow<String> = _lastEventText.asStateFlow()

    private val _captureMode = MutableStateFlow(false)
    val captureMode: StateFlow<Boolean> = _captureMode.asStateFlow()

    private val _recentCapturedKeys = MutableStateFlow<List<String>>(emptyList())
    val recentCapturedKeys: StateFlow<List<String>> = _recentCapturedKeys.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var serviceConn: ServiceConnection? = null
    private var inputManagerObj: Any? = null
    private var inputListenerProxy: Any? = null
    private var mediaSession: MediaSession? = null
    private var wheelBroadcastReceiver: BroadcastReceiver? = null
    private var actionCallback: ((ModeKeyAction) -> Unit)? = null
    private var mediaKeyCallback: ((Int) -> Unit)? = null

    // ── MODE 键四态多击状态机 ──
    private var modeClickCount = 0
    private var modeDownTime = 0L
    private var modeLongFired = false
    private val multiClickWindowMs = 360L
    private val longPressThresholdMs = 600L

    private val flushClickRunnable = Runnable {
        val count = modeClickCount
        modeClickCount = 0
        val cfg = AutomationPrefs.current()
        if (!cfg.modeKeyCustomEnabled || count <= 0) return@Runnable
        val action = when (count) {
            1 -> cfg.modeSingleAction
            2 -> cfg.modeDoubleAction
            else -> cfg.modeTripleAction
        }
        _lastEventText.value = "MODE ${count}击 → ${action.label}"
        actionCallback?.invoke(action)
    }

    private val longPressRunnable = Runnable {
        modeLongFired = true
        modeClickCount = 0
        val cfg = AutomationPrefs.current()
        if (!cfg.modeKeyCustomEnabled) return@Runnable
        _lastEventText.value = "MODE 长按 → ${cfg.modeLongAction.label}"
        actionCallback?.invoke(cfg.modeLongAction)
    }

    fun setCaptureMode(enabled: Boolean) {
        _captureMode.value = enabled
        if (enabled) {
            _lastEventText.value = "抓码模式已开：请按方向盘任意键..."
        } else if (_connected.value) {
            _lastEventText.value = "银河OS 多通道监听已就绪"
        }
    }

    fun clearCapturedKeys() {
        _recentCapturedKeys.value = emptyList()
    }

    private fun recordKeyCapture(source: String, keyCode: Int, action: Int) {
        val keyName = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        val actName = if (action == KeyEvent.ACTION_DOWN) "按下" else "抬起"
        val entry = "[$source] code=$keyCode ($keyName) $actName"
        _lastEventText.value = entry
        val cur = _recentCapturedKeys.value
        _recentCapturedKeys.value = (listOf(entry) + cur).take(8)
    }

    /**
     * 通道 1：供 MainActivity.dispatchKeyEvent 调用，零延迟捕获 2021 星越L 方向盘物理按键
     */
    fun onActivityKeyEvent(event: KeyEvent): Boolean {
        val cfg = AutomationPrefs.current()
        val keyCode = event.keyCode
        val action = event.action
        // 忽略返回键、音量键以外才截获，但抓码模式下全部记录
        if (_captureMode.value && action == KeyEvent.ACTION_DOWN) {
            recordKeyCapture("直捕", keyCode, action)
        }
        if (!cfg.oneOsWheelEnabled && !cfg.modeKeyCustomEnabled) return false

        // 识别标准媒体键 & 吉利常见方控键
        val isMediaNext = keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || keyCode == KEY_NEXT
        val isMediaPrev = keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS || keyCode == KEY_PREVIOUS
        val isMediaPlayPause = keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KEY_PLAY_PAUSE
        val isModeKey = keyCode == KEY_MODE || keyCode == KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK || keyCode == KeyEvent.KEYCODE_TV_INPUT

        if (isModeKey && cfg.modeKeyCustomEnabled) {
            if (action == KeyEvent.ACTION_DOWN) recordKeyCapture("MODE", keyCode, action)
            onWheelKeyEvent(KEY_MODE, action)
            return true
        }
        if (cfg.oneOsWheelEnabled && (isMediaNext || isMediaPrev || isMediaPlayPause)) {
            if (action == KeyEvent.ACTION_UP) {
                val mapped = when {
                    isMediaNext -> KeyEvent.KEYCODE_MEDIA_NEXT
                    isMediaPrev -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
                recordKeyCapture("媒体键", keyCode, action)
                mediaKeyCallback?.invoke(mapped)
            }
            return true
        }
        return false
    }

    fun start(
        context: Context,
        onModeAction: (ModeKeyAction) -> Unit,
        onMediaKey: (Int) -> Unit
    ) {
        appContext = context.applicationContext
        actionCallback = onModeAction
        mediaKeyCallback = onMediaKey

        // 通道 2：标准 MediaSession 监听（2021 星越L 银河OS 通用）
        startMediaSessionListener(appContext!!)
        // 通道 3：车机方控广播监听
        startWheelBroadcastListener(appContext!!)

        // 通道 4：仅当系统真的安装了 OneOS 服务包时才尝试绑定，避免 2021 款误报未检测到
        val hasOneOsPkg = runCatching {
            appContext!!.packageManager.getPackageInfo(PKG_ONEOS, 0)
            true
        }.getOrDefault(false)

        if (!hasOneOsPkg) {
            _connected.value = true
            _lastEventText.value = "银河OS 多通道监听已就绪（按方向盘键抓码）"
            return
        }

        if (serviceConn != null) return
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) return
                runCatching {
                    val smStub = Class.forName("com.geely.lib.oneosapi.IServiceManager\$Stub")
                    val sm = smStub.getMethod("asInterface", IBinder::class.java).invoke(null, service)
                    val inputBinder = sm?.javaClass?.getMethod("getService", Int::class.javaPrimitiveType)
                        ?.invoke(sm, 8) as? IBinder
                    if (inputBinder != null) {
                        val imStub = Class.forName("com.geely.lib.oneosapi.input.IInputManager\$Stub")
                        val im = imStub.getMethod("asInterface", IBinder::class.java).invoke(null, inputBinder)
                        inputManagerObj = im
                        registerKeyListener(im)
                        _connected.value = true
                        _lastEventText.value = "已连接 OneOS + 银河OS 双通道方控"
                    }
                }.onFailure {
                    _connected.value = true
                    _lastEventText.value = "银河OS 多通道监听已就绪"
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                inputManagerObj = null
                _lastEventText.value = "银河OS 多通道监听中"
            }
        }
        serviceConn = conn
        runCatching {
            val intent = Intent(ACTION_ONEOS).apply { setPackage(PKG_ONEOS) }
            val ok = appContext!!.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            _connected.value = true
            if (!ok) _lastEventText.value = "银河OS 多通道监听已就绪"
        }.onFailure {
            _connected.value = true
            _lastEventText.value = "银河OS 多通道监听已就绪"
        }
    }

    private fun startMediaSessionListener(ctx: Context) {
        if (mediaSession != null) return
        runCatching {
            val session = MediaSession(ctx, "BinzWheelKeySession")
            session.setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val ke = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                    if (ke != null && ke.action == KeyEvent.ACTION_UP) {
                        recordKeyCapture("媒体会话", ke.keyCode, ke.action)
                        val cfg = AutomationPrefs.current()
                        if (cfg.oneOsWheelEnabled) {
                            when (ke.keyCode) {
                                KeyEvent.KEYCODE_MEDIA_NEXT -> mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_NEXT)
                                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_PLAY,
                                KeyEvent.KEYCODE_MEDIA_PAUSE -> mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                            }
                            return true
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }

                override fun onSkipToNext() {
                    recordKeyCapture("会话切歌", KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_UP)
                    if (AutomationPrefs.current().oneOsWheelEnabled) {
                        mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_NEXT)
                    }
                }

                override fun onSkipToPrevious() {
                    recordKeyCapture("会话切歌", KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_UP)
                    if (AutomationPrefs.current().oneOsWheelEnabled) {
                        mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    }
                }
            })
            val state = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(PlaybackState.STATE_PAUSED, 0L, 1f)
                .build()
            session.setPlaybackState(state)
            session.isActive = false // 默认不抢焦点，仅做辅助监听避免打断原车音源
            mediaSession = session
        }
    }

    private fun startWheelBroadcastListener(ctx: Context) {
        if (wheelBroadcastReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val act = intent?.action ?: return
                val ke = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                if (ke != null) {
                    if (ke.action == KeyEvent.ACTION_UP || _captureMode.value) {
                        recordKeyCapture("广播", ke.keyCode, ke.action)
                    }
                    onActivityKeyEvent(ke)
                } else {
                    val code = intent.getIntExtra("keyCode", intent.getIntExtra("keycode", -1))
                    if (code > 0) {
                        recordKeyCapture("车控广播", code, KeyEvent.ACTION_UP)
                        onWheelKeyEvent(code, KeyEvent.ACTION_UP)
                    } else if (_captureMode.value) {
                        _lastEventText.value = "捕获广播: ${act.substringAfterLast('.')}"
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_BUTTON)
            addAction("com.ecarx.intent.action.KEY_EVENT")
            addAction("com.geely.intent.action.STEERING_WHEEL_KEY")
            addAction("ecarx.intent.action.HARDKEY_EVENT")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
            wheelBroadcastReceiver = receiver
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(flushClickRunnable)
        mainHandler.removeCallbacks(longPressRunnable)
        releaseInterceptedKeys()
        val ctx = appContext
        val conn = serviceConn
        if (ctx != null && conn != null) {
            runCatching { ctx.unbindService(conn) }
        }
        wheelBroadcastReceiver?.let { r ->
            runCatching { ctx?.unregisterReceiver(r) }
        }
        wheelBroadcastReceiver = null
        runCatching { mediaSession?.release() }
        mediaSession = null
        serviceConn = null
        inputManagerObj = null
        inputListenerProxy = null
        _connected.value = false
        _captureMode.value = false
        _lastEventText.value = "已关闭"
    }

    private fun registerKeyListener(im: Any?) {
        if (im == null) return
        runCatching {
            val lCls = Class.forName("com.geely.lib.oneosapi.input.IKeyCodeEventListener")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                lCls.classLoader,
                arrayOf(lCls)
            ) { _, method, args ->
                if (method.name == "onKeyCodeEvent" && args != null && args.size >= 2) {
                    val keyCode = (args[0] as? Int) ?: -1
                    val event = (args[1] as? Int) ?: -1
                    mainHandler.post { onWheelKeyEvent(keyCode, event) }
                }
                null
            }
            inputListenerProxy = proxy
            val reg = im.javaClass.getMethod("interceptKeyCode", Int::class.javaPrimitiveType, lCls)
            val cfg = AutomationPrefs.current()
            if (cfg.oneOsWheelEnabled) {
                reg.invoke(im, KEY_NEXT, proxy)
                reg.invoke(im, KEY_PREVIOUS, proxy)
                reg.invoke(im, KEY_PLAY_PAUSE, proxy)
            }
            if (cfg.modeKeyCustomEnabled) {
                reg.invoke(im, KEY_MODE, proxy)
            }
        }
    }

    private fun releaseInterceptedKeys() {
        val im = inputManagerObj ?: return
        val proxy = inputListenerProxy ?: return
        runCatching {
            val lCls = Class.forName("com.geely.lib.oneosapi.input.IKeyCodeEventListener")
            val rel = im.javaClass.getMethod("releaseKeyCode", Int::class.javaPrimitiveType, lCls)
            intArrayOf(KEY_NEXT, KEY_PREVIOUS, KEY_PLAY_PAUSE, KEY_MODE, KEY_WECHAT).forEach { code ->
                runCatching { rel.invoke(im, code, proxy) }
            }
        }
    }

    fun onWheelKeyEvent(keyCode: Int, action: Int) {
        val cfg = AutomationPrefs.current()
        if (_captureMode.value && action == KeyEvent.ACTION_DOWN) {
            recordKeyCapture("方控", keyCode, action)
        }
        if (keyCode == KEY_MODE && cfg.modeKeyCustomEnabled) {
            when (action) {
                KeyEvent.ACTION_DOWN -> {
                    if (modeDownTime == 0L) {
                        modeDownTime = System.currentTimeMillis()
                        modeLongFired = false
                        mainHandler.removeCallbacks(flushClickRunnable)
                        mainHandler.postDelayed(longPressRunnable, longPressThresholdMs)
                    }
                }
                KeyEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    modeDownTime = 0L
                    if (!modeLongFired) {
                        modeClickCount++
                        mainHandler.removeCallbacks(flushClickRunnable)
                        mainHandler.postDelayed(flushClickRunnable, multiClickWindowMs)
                    }
                }
            }
            return
        }
        if (cfg.oneOsWheelEnabled && action == KeyEvent.ACTION_UP) {
            when (keyCode) {
                KEY_NEXT, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    _lastEventText.value = "方控：下一首"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_NEXT)
                }
                KEY_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    _lastEventText.value = "方控：上一首"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
                KEY_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    _lastEventText.value = "方控：播放/暂停"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
        }
    }
}
