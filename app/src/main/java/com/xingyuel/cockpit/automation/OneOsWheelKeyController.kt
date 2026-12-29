package com.xingyuel.cockpit.automation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 吉利星越L OneOS 方向盘方控接管与 MODE 键四态多击识别器：
 * - 连接 com.geely.service.oneosapi / OneOSApiService -> IServiceManager.getService(8) -> IInputManager
 * - 拦截 / 释放键值：NEXT(200087), PREV(200088), PLAY_PAUSE(200085), MODE(200110), WECHAT(200400)
 * - 纯反射绑定，无任何 Root 或系统修改，在非 OneOS 环境中安全降级。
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

    private val _lastEventText = MutableStateFlow("未连接")
    val lastEventText: StateFlow<String> = _lastEventText.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var serviceConn: ServiceConnection? = null
    private var inputManagerObj: Any? = null
    private var inputListenerProxy: Any? = null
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

    fun start(
        context: Context,
        onModeAction: (ModeKeyAction) -> Unit,
        onMediaKey: (Int) -> Unit
    ) {
        appContext = context.applicationContext
        actionCallback = onModeAction
        mediaKeyCallback = onMediaKey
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
                        _lastEventText.value = "已连接 OneOS 方控"
                    }
                }.onFailure {
                    _connected.value = false
                    _lastEventText.value = "OneOS 接口不可用"
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                inputManagerObj = null
                _connected.value = false
                _lastEventText.value = "OneOS 已断开"
            }
        }
        serviceConn = conn
        runCatching {
            val intent = Intent(ACTION_ONEOS).apply { setPackage(PKG_ONEOS) }
            val ok = appContext!!.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!ok) _lastEventText.value = "未检测到 OneOS 服务"
        }.onFailure {
            _lastEventText.value = "未检测到 OneOS 服务"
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
        serviceConn = null
        inputManagerObj = null
        inputListenerProxy = null
        _connected.value = false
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
                KEY_NEXT -> {
                    _lastEventText.value = "方控：下一首"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_NEXT)
                }
                KEY_PREVIOUS -> {
                    _lastEventText.value = "方控：上一首"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
                KEY_PLAY_PAUSE -> {
                    _lastEventText.value = "方控：播放/暂停"
                    mediaKeyCallback?.invoke(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
        }
    }
}
