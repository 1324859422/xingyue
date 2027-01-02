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
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * V15.7.0 吉利星越L 四通道方向盘方控监听与实时按键抓码器：
 * - 通道 1：Activity dispatchKeyEvent 物理按键直捕（2021 款银河 OS 上按方向盘键立刻抓到真实 keyCode）
 * - 通道 2：标准 Android MediaSession 媒体键接管（兼容第三方音乐切歌）
 * - 通道 3：车机方控广播嗅探器（ACTION_MEDIA_BUTTON + 常见吉利/ECARX 方控广播）
 * - 通道 4：OneOS 服务兼容绑定（仅当车机装有 com.geely.service.oneosapi 时静默连接，2021 款银河 OS 不再报红）
 */
data class CustomWheelKeyBinding(
    val keyCode: Int,
    val label: String,
    val enabled: Boolean = true,
    val singleAction: ModeKeyAction = ModeKeyAction.NONE,
    val doubleAction: ModeKeyAction = ModeKeyAction.NONE,
    val tripleAction: ModeKeyAction = ModeKeyAction.NONE,
    val longAction: ModeKeyAction = ModeKeyAction.NONE,
    val singleEnabled: Boolean = true,
    val doubleEnabled: Boolean = true,
    val tripleEnabled: Boolean = true,
    val longEnabled: Boolean = true
)

object OneOsWheelKeyController {
    const val KEY_PLAY_PAUSE = 200085
    const val KEY_NEXT = 200087
    const val KEY_PREVIOUS = 200088
    const val KEY_MODE = 200110
    const val KEY_WECHAT = 200400

    private const val PREF_CUSTOM = "xyl_oneos_wheel_custom"
    private const val KEY_BINDINGS_JSON = "bindings_json"
    private const val PKG_ONEOS = "com.geely.service.oneosapi"
    private const val CLS_ONEOS = "com.geely.service.oneosapi.OneOSApiService"

    // V15.91 反编译核验的 OneOS 原生 AIDL 协议参数（零反射 / 零外部依赖）
    private const val DESCRIPTOR_SM = "com.geely.lib.oneosapi.IServiceManager"
    private const val TX_SM_GET_SERVICE = 2
    private const val SERVICE_ID_INPUT = 8

    private const val DESCRIPTOR_IM = "com.geely.lib.oneosapi.input.IInputManager"
    private const val TX_IM_REGISTER_LISTENER = 3
    private const val TX_IM_UNREGISTER_LISTENER = 4

    private const val DESCRIPTOR_LISTENER = "com.geely.lib.oneosapi.input.IInputListener"
    private const val TX_ON_KEY_EVENT = 1
    private const val TX_ON_SHORT_CLICK = 2
    private const val TX_ON_HOLDING_START = 3
    private const val TX_ON_HOLDING_STOP = 4
    private const val TX_ON_LONG_PRESS = 5
    private const val TX_ON_DOUBLE_CLICK = 6

    private val ONEOS_KEYCODES = intArrayOf(
        // 主列表：微信/Mode、电源、方控与组合键、旋钮
        200400, 26, 200600, 200176, 210004, 200231, 200003, 210020, 200110, 200082, 300001, 300002,
        // 媒体键补充
        200085, 200087, 200088
    )

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _lastEventText = MutableStateFlow("待开启监听")
    val lastEventText: StateFlow<String> = _lastEventText.asStateFlow()

    private val _captureMode = MutableStateFlow(false)
    val captureMode: StateFlow<Boolean> = _captureMode.asStateFlow()

    private val _recentCapturedKeys = MutableStateFlow<List<String>>(emptyList())
    val recentCapturedKeys: StateFlow<List<String>> = _recentCapturedKeys.asStateFlow()

    private val _recentCapturedCodes = MutableStateFlow<List<Pair<Int, String>>>(emptyList())
    val recentCapturedCodes: StateFlow<List<Pair<Int, String>>> = _recentCapturedCodes.asStateFlow()

    private val _customBindings = MutableStateFlow<List<CustomWheelKeyBinding>>(emptyList())
    val customBindings: StateFlow<List<CustomWheelKeyBinding>> = _customBindings.asStateFlow()
    private var bindingsLoaded = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var serviceConn: ServiceConnection? = null
    private var inputManagerBinder: IBinder? = null
    private var inputListenerBinder: Binder? = null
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

    fun ensureBindingsLoaded(context: Context) {
        if (bindingsLoaded) return
        bindingsLoaded = true
        val raw = context.applicationContext.getSharedPreferences(PREF_CUSTOM, Context.MODE_PRIVATE)
            .getString(KEY_BINDINGS_JSON, "[]") ?: "[]"
        val list = mutableListOf<CustomWheelKeyBinding>()
        runCatching {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    CustomWheelKeyBinding(
                        keyCode = o.optInt("keyCode", 0),
                        label = o.optString("label", "按键 ${o.optInt("keyCode", 0)}"),
                        enabled = o.optBoolean("enabled", true),
                        singleAction = runCatching { ModeKeyAction.valueOf(o.optString("single", "NONE")) }.getOrDefault(ModeKeyAction.NONE),
                        doubleAction = runCatching { ModeKeyAction.valueOf(o.optString("double", "NONE")) }.getOrDefault(ModeKeyAction.NONE),
                        tripleAction = runCatching { ModeKeyAction.valueOf(o.optString("triple", "NONE")) }.getOrDefault(ModeKeyAction.NONE),
                        longAction = runCatching { ModeKeyAction.valueOf(o.optString("long", "NONE")) }.getOrDefault(ModeKeyAction.NONE),
                        singleEnabled = o.optBoolean("singleOn", true),
                        doubleEnabled = o.optBoolean("doubleOn", true),
                        tripleEnabled = o.optBoolean("tripleOn", true),
                        longEnabled = o.optBoolean("longOn", true)
                    )
                )
            }
        }
        _customBindings.value = list
    }

    private val ioScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var lastCaptureKeyCode: Int = -1
    @Volatile private var lastCaptureMs: Long = 0L

    private fun saveCustomBindings(context: Context, list: List<CustomWheelKeyBinding>) {
        _customBindings.value = list
        val appCtx = context.applicationContext
        ioScope.launch {
            val arr = org.json.JSONArray()
            list.forEach { b ->
                arr.put(
                    org.json.JSONObject()
                        .put("keyCode", b.keyCode)
                        .put("label", b.label)
                        .put("enabled", b.enabled)
                        .put("single", b.singleAction.name)
                        .put("double", b.doubleAction.name)
                        .put("triple", b.tripleAction.name)
                        .put("long", b.longAction.name)
                        .put("singleOn", b.singleEnabled)
                        .put("doubleOn", b.doubleEnabled)
                        .put("tripleOn", b.tripleEnabled)
                        .put("longOn", b.longEnabled)
                )
            }
            appCtx.getSharedPreferences(PREF_CUSTOM, Context.MODE_PRIVATE)
                .edit().putString(KEY_BINDINGS_JSON, arr.toString()).apply()
        }
    }

    fun addOrUpdateBinding(context: Context, binding: CustomWheelKeyBinding) {
        ensureBindingsLoaded(context)
        val cur = _customBindings.value
        val exists = cur.any { it.keyCode == binding.keyCode }
        val next = if (exists) {
            cur.map { if (it.keyCode == binding.keyCode) binding else it }
        } else {
            cur + binding
        }
        saveCustomBindings(context, next)
    }

    fun removeBinding(context: Context, keyCode: Int) {
        ensureBindingsLoaded(context)
        saveCustomBindings(context, _customBindings.value.filterNot { it.keyCode == keyCode })
    }

    private fun friendlyKeyLabel(keyCode: Int): String = when (keyCode) {
        KEY_MODE -> "MODE 键 (200110)"
        KEY_WECHAT -> "微信/方控键 (200400)"
        KEY_NEXT, KeyEvent.KEYCODE_MEDIA_NEXT -> "下一首 ($keyCode)"
        KEY_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "上一首 ($keyCode)"
        KEY_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "播放/暂停 ($keyCode)"
        else -> {
            val n = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
            "按键 $keyCode ($n)"
        }
    }

    fun clearCapturedKeys() {
        _recentCapturedKeys.value = emptyList()
        _recentCapturedCodes.value = emptyList()
    }

    private fun recordKeyCapture(source: String, keyCode: Int, action: Int) {
        val now = System.currentTimeMillis()
        if (keyCode == lastCaptureKeyCode && now - lastCaptureMs < 200L) {
            return
        }
        lastCaptureKeyCode = keyCode
        lastCaptureMs = now

        val keyName = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        val actName = if (action == KeyEvent.ACTION_DOWN) "按下" else "抬起"
        val entry = "[$source] code=$keyCode ($keyName) $actName"
        _lastEventText.value = entry
        if (!_captureMode.value) return

        val cur = _recentCapturedKeys.value
        _recentCapturedKeys.value = (listOf(entry) + cur).take(6)
        val lbl = friendlyKeyLabel(keyCode)
        val curCodes = _recentCapturedCodes.value
        if (curCodes.firstOrNull()?.first != keyCode) {
            _recentCapturedCodes.value = (listOf(keyCode to lbl) + curCodes.filterNot { it.first == keyCode }).take(6)
        }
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

        // 自定义按键绑定优先匹配
        if (handleCustomBindingEvent(keyCode, action)) {
            return true
        }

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

    private var customDownKeyCode: Int = -1
    private var customLongFired: Boolean = false
    private var customClickCount: Int = 0
    private var customClickKeyCode: Int = -1
    private val customLongRunnable = Runnable {
        val binding = _customBindings.value.firstOrNull { it.keyCode == customDownKeyCode } ?: return@Runnable
        if (binding.enabled && binding.longEnabled && binding.longAction != ModeKeyAction.NONE) {
            customLongFired = true
            customClickCount = 0
            _lastEventText.value = "${binding.label} 长按 → ${binding.longAction.label}"
            actionCallback?.invoke(binding.longAction)
        }
    }
    private val customFlushRunnable = Runnable {
        val count = customClickCount
        val kc = customClickKeyCode
        customClickCount = 0
        customClickKeyCode = -1
        val binding = _customBindings.value.firstOrNull { it.keyCode == kc } ?: return@Runnable
        if (!binding.enabled) return@Runnable
        val (gestureName, act) = when {
            count >= 3 && binding.tripleEnabled && binding.tripleAction != ModeKeyAction.NONE -> "三击" to binding.tripleAction
            count == 2 && binding.doubleEnabled && binding.doubleAction != ModeKeyAction.NONE -> "双击" to binding.doubleAction
            count == 1 && binding.singleEnabled && binding.singleAction != ModeKeyAction.NONE -> "单击" to binding.singleAction
            else -> "" to ModeKeyAction.NONE
        }
        if (act != ModeKeyAction.NONE) {
            _lastEventText.value = "${binding.label} $gestureName → ${act.label}"
            actionCallback?.invoke(act)
        }
    }

    private fun handleCustomBindingEvent(keyCode: Int, action: Int): Boolean {
        val binding = _customBindings.value.firstOrNull { it.keyCode == keyCode } ?: return false
        if (!binding.enabled) return false
        val hasAny = (binding.singleEnabled && binding.singleAction != ModeKeyAction.NONE) ||
            (binding.doubleEnabled && binding.doubleAction != ModeKeyAction.NONE) ||
            (binding.tripleEnabled && binding.tripleAction != ModeKeyAction.NONE) ||
            (binding.longEnabled && binding.longAction != ModeKeyAction.NONE)
        if (!hasAny) return false
        when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (customDownKeyCode != keyCode) {
                    customDownKeyCode = keyCode
                    customLongFired = false
                    mainHandler.removeCallbacks(customLongRunnable)
                    if (binding.longEnabled && binding.longAction != ModeKeyAction.NONE) {
                        mainHandler.postDelayed(customLongRunnable, longPressThresholdMs)
                    }
                }
            }
            KeyEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(customLongRunnable)
                customDownKeyCode = -1
                if (!customLongFired) {
                    if (customClickKeyCode != keyCode) {
                        customClickCount = 0
                        customClickKeyCode = keyCode
                    }
                    customClickCount++
                    mainHandler.removeCallbacks(customFlushRunnable)
                    val needMultiWait = (binding.doubleEnabled && binding.doubleAction != ModeKeyAction.NONE) ||
                        (binding.tripleEnabled && binding.tripleAction != ModeKeyAction.NONE)
                    if (!needMultiWait) {
                        customFlushRunnable.run()
                    } else {
                        mainHandler.postDelayed(customFlushRunnable, multiClickWindowMs)
                    }
                }
            }
        }
        return true
    }

    fun start(
        context: Context,
        onModeAction: (ModeKeyAction) -> Unit,
        onMediaKey: (Int) -> Unit
    ) {
        appContext = context.applicationContext
        ensureBindingsLoaded(appContext!!)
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
                if (service == null) {
                    _connected.value = false
                    _lastEventText.value = "OneOS 服务返回空 Binder"
                    return
                }
                val inputBinder = queryOneOsInputBinder(service)
                if (inputBinder == null) {
                    _connected.value = false
                    _lastEventText.value = "OneOS getService(8) 返回空（权限或服务未就绪）"
                    return
                }
                inputManagerBinder = inputBinder
                val regOk = registerRawOneOsListener(inputBinder)
                _connected.value = regOk
                _lastEventText.value = if (regOk) {
                    "已接通 OneOS 原生方控（已注册 ${ONEOS_KEYCODES.size} 个键码）"
                } else {
                    "OneOS registerListener 注册失败"
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                inputManagerBinder = null
                _connected.value = false
                _lastEventText.value = "OneOS 服务已断开，等待重连"
            }
        }
        serviceConn = conn
        runCatching {
            val intent = Intent().apply {
                component = ComponentName(PKG_ONEOS, CLS_ONEOS)
                action = CLS_ONEOS
            }
            val ok = appContext!!.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!ok) {
                _connected.value = false
                _lastEventText.value = "绑定 OneOSApiService 返回 false"
            } else {
                _lastEventText.value = "正在绑定 OneOSApiService..."
            }
        }.onFailure { err ->
            _connected.value = false
            _lastEventText.value = "绑定 OneOS 异常：${err.javaClass.simpleName}: ${err.message}"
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
        inputManagerBinder = null
        inputListenerBinder = null
        _connected.value = false
        _captureMode.value = false
        _lastEventText.value = "已关闭"
    }

    private fun queryOneOsInputBinder(smBinder: IBinder): IBinder? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR_SM)
            data.writeInt(SERVICE_ID_INPUT)
            smBinder.transact(TX_SM_GET_SERVICE, data, reply, 0)
            reply.readException()
            reply.readStrongBinder()
        } catch (_: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun buildRawInputListener(): Binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DESCRIPTOR_LISTENER)
                return true
            }
            return when (code) {
                TX_ON_KEY_EVENT -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    val arg2 = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-事件($arg/$arg2)", keyCode, arg)
                        onWheelKeyEvent(keyCode, arg)
                    }
                    true
                }
                TX_ON_SHORT_CLICK -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-短按", keyCode, KeyEvent.ACTION_DOWN)
                        onWheelKeyEvent(keyCode, KeyEvent.ACTION_DOWN)
                        onWheelKeyEvent(keyCode, KeyEvent.ACTION_UP)
                    }
                    true
                }
                TX_ON_HOLDING_START -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-按住开始", keyCode, KeyEvent.ACTION_DOWN)
                        onWheelKeyEvent(keyCode, KeyEvent.ACTION_DOWN)
                    }
                    true
                }
                TX_ON_HOLDING_STOP -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-按住松开", keyCode, KeyEvent.ACTION_UP)
                        onWheelKeyEvent(keyCode, KeyEvent.ACTION_UP)
                    }
                    true
                }
                TX_ON_LONG_PRESS -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-长按", keyCode, KeyEvent.ACTION_DOWN)
                        onWheelKeyEvent(keyCode, KeyEvent.ACTION_DOWN)
                    }
                    true
                }
                TX_ON_DOUBLE_CLICK -> {
                    data.enforceInterface(DESCRIPTOR_LISTENER)
                    val keyCode = data.readInt()
                    val arg = data.readInt()
                    reply?.writeNoException()
                    mainHandler.post {
                        recordKeyCapture("OneOS-双击", keyCode, KeyEvent.ACTION_DOWN)
                    }
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    private fun registerRawOneOsListener(imBinder: IBinder): Boolean {
        val ctx = appContext ?: return false
        val listener = buildRawInputListener()
        inputListenerBinder = listener
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR_IM)
            data.writeStrongBinder(listener)
            data.writeString(ctx.packageName)
            data.writeIntArray(ONEOS_KEYCODES)
            imBinder.transact(TX_IM_REGISTER_LISTENER, data, reply, 0)
            reply.readException()
            true
        } catch (err: Throwable) {
            _lastEventText.value = "registerListener 失败：${err.javaClass.simpleName}: ${err.message}"
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun releaseInterceptedKeys() {
        val imBinder = inputManagerBinder ?: return
        val listener = inputListenerBinder ?: return
        val ctx = appContext ?: return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR_IM)
            data.writeStrongBinder(listener)
            data.writeString(ctx.packageName)
            imBinder.transact(TX_IM_UNREGISTER_LISTENER, data, reply, 0)
            reply.readException()
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
            inputListenerBinder = null
            inputManagerBinder = null
        }
    }

    fun onWheelKeyEvent(keyCode: Int, action: Int) {
        if ((keyCode == KnobModeController.KEY_KNOB_LEFT || keyCode == KnobModeController.KEY_KNOB_RIGHT) && action == KeyEvent.ACTION_DOWN) {
            val ctx = appContext
            if (ctx != null && KnobModeController.handleKnobTurn(ctx, keyCode)) {
                _lastEventText.value = if (keyCode == KnobModeController.KEY_KNOB_LEFT) "旋钮：左旋" else "旋钮：右旋"
                return
            }
        }
        val cfg = AutomationPrefs.current()
        if (_captureMode.value && action == KeyEvent.ACTION_DOWN) {
            recordKeyCapture("方控", keyCode, action)
        }
        if (handleCustomBindingEvent(keyCode, action)) {
            return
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
