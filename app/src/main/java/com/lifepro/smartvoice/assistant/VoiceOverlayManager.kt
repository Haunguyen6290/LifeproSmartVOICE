package com.lifepro.smartvoice.assistant

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import com.lifepro.smartvoice.diagnostics.VoiceTiming
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import com.lifepro.smartvoice.speech.AndroidSpeechRecognizer
import com.lifepro.smartvoice.speech.SpeechResult
import com.lifepro.smartvoice.tts.TtsManager
import com.lifepro.smartvoice.ui.VoiceSessionOverlayView
import com.lifepro.smartvoice.ui.VoiceSessionUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Miếng dán nổi (Cách 2): thẻ nói chuyện đè lên TẤT CẢ bằng WindowManager
 * TYPE_APPLICATION_OVERLAY — không đi qua MainActivity, không bị ROM kéo nhầm.
 * Nếu chưa có quyền overlay thì trả về false để caller fallback sang Activity.
 */
object VoiceOverlayManager {

    private var windowManager: WindowManager? = null
    private var overlay: VoiceSessionOverlayView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    // V3.0 (Hướng A): giữ nóng recognizer + tts + settings cache xuyên suốt các phiên để bấm là nghe ngay
    private var warmRecognizer: AndroidSpeechRecognizer? = null
    private var warmTts: TtsManager? = null
    private var warmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var cachedTtsEnabled: Boolean = true
    @Volatile private var cachedTtsVoice: String = "female"
    private var scope: CoroutineScope? = null
    private var pipeline: VoicePipeline? = null
    private var sessionId = 0
    private var appCtx: Context? = null
    private var dismissReceiver: android.content.BroadcastReceiver? = null
    private var homeReceiver: android.content.BroadcastReceiver? = null
    /** true khi phiên đã xong/đang báo lỗi và chờ tự đóng — lúc này bấm voice = nghe lại. */
    @Volatile private var closing = false

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post { block() }
    }

    /**
     * V3.0 (Hướng A): gọi từ VoiceTriggerService.onCreate để làm nóng sẵn:
     * - SpeechRecognizer (bind IPC trước, giảm 300-800ms khi bấm phím vô-lăng)
     * - TtsManager singleton (không init/shutdown lặp lại mỗi phiên)
     * - Cache cài đặt TTS trong RAM (không chờ DataStore lúc bấm)
     */
    fun warmUp(context: Context) {
        val ctx = context.applicationContext
        appCtx = ctx
        runOnMain {
            try {
                if (warmRecognizer == null) {
                    warmRecognizer = AndroidSpeechRecognizer(ctx)
                }
                warmRecognizer?.warmUp()
            } catch (_: Exception) {}
            try {
                if (warmTts == null) {
                    val mgr = TtsManager(ctx)
                    warmTts = mgr
                    warmScope.launch {
                        val settings = SmartVoiceSettings(ctx)
                        cachedTtsEnabled = try { settings.ttsEnabled.first() } catch (_: Exception) { true }
                        cachedTtsVoice = try { settings.ttsVoice.first() } catch (_: Exception) { "female" }
                        try { mgr.init(cachedTtsVoice) } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {}
        }
    }

    /** Dọn tài nguyên giữ nóng khi VoiceTriggerService dừng hẳn. */
    fun releaseWarmResources() {
        runOnMain {
            try { warmRecognizer?.destroy() } catch (_: Exception) {}
            warmRecognizer = null
            try { warmTts?.shutdown() } catch (_: Exception) {}
            warmTts = null
        }
    }

    fun isClosing(): Boolean = closing

    fun isOverlayShowing(): Boolean = overlay != null

    fun canDrawOverlay(context: Context): Boolean =
        try { Settings.canDrawOverlays(context) } catch (_: Exception) { false }

    fun show(context: Context, source: String): Boolean {
        val ctx = context.applicationContext
        appCtx = ctx
        try { VoiceVisibility.init(ctx) } catch (_: Exception) {}
        try { VoiceGate.init(ctx) } catch (_: Exception) {}
        if (!canDrawOverlay(ctx)) return false
        if (!VoiceGate.tryClaim("OverlayWindow")) {
            // Dang hien — co the la bam lan 2 nhung claim trung thi van phai cho tat
            TriggerSignals.record("OverlayWindow", "tryClaim that bai — co the dang hien, thu tat")
            return false
        }

        // Neu da dan roi thi go truoc roi dan lai — tranh "has already been added"
        if (overlay != null) {
            try { dismiss() } catch (_: Exception) {}
            // dismiss da release gate, can claim lai
            if (!VoiceGate.tryClaim("OverlayWindow-retry")) return false
        }
        // Dán view
        try {
            val wm = ctx.getSystemService(WindowManager::class.java) ?: run { VoiceGate.release(); return false }
            windowManager = wm
            val view = VoiceSessionOverlayView(ctx)
            view.setOnDismiss { dismiss() }
            view.setOnOpenSettings {
                // V3.1.12: mở SettingsActivity TRƯỚC khi gỡ overlay để tránh Android 14-16 chặn BAL
                try {
                    ctx.startActivity(
                        android.content.Intent(ctx, com.lifepro.smartvoice.SettingsActivity::class.java)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {}
                dismiss()
            }
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            view.setOnKeyListener { _, keyCode, event ->
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP) {
                    dismiss(); true
                } else false
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                dimAmount = 0f
            }
            closing = false
            wm.addView(view, params)
            view.playEnterAnimation()
            registerHomeReceiver(ctx)
            try { view.requestFocus() } catch (_: Exception) {}
            overlay = view
            VoiceVisibility.isShowing = true
            TriggerSignals.record("OverlayWindow", "đã dán — nguồn: $source")

            // Lắng DISMISS từ Service (bấm lần 2 qua broadcast)
            if (dismissReceiver == null) {
                val r = object : android.content.BroadcastReceiver() {
                    override fun onReceive(c: Context?, i: android.content.Intent?) {
                        if (i?.action == VoiceVisibility.ACTION_DISMISS_VOICE) dismiss()
                    }
                }
                dismissReceiver = r
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        ctx.registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE), Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("UnspecifiedRegisterReceiverFlag")
                        ctx.registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE))
                    }
                } catch (_: Exception) {}
            }

            // V3.0: dùng lại TtsManager đang nóng (nếu chưa có thì tạo và lưu giữ cho các phiên sau)
            val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope = sc
            if (warmTts == null) {
                val mgr = TtsManager(ctx)
                warmTts = mgr
                warmScope.launch {
                    val settings = SmartVoiceSettings(ctx)
                    cachedTtsEnabled = try { settings.ttsEnabled.first() } catch (_: Exception) { true }
                    cachedTtsVoice = try { settings.ttsVoice.first() } catch (_: Exception) { "female" }
                    try { mgr.init(cachedTtsVoice) } catch (_: Exception) {}
                }
            } else {
                // Cập nhật cache bật/tắt & giọng đọc TTS ngầm không chặn luồng mở mic
                warmScope.launch {
                    try {
                        val settings = SmartVoiceSettings(ctx)
                        cachedTtsEnabled = settings.ttsEnabled.first()
                        val newVoice = settings.ttsVoice.first()
                        if (newVoice != cachedTtsVoice) {
                            cachedTtsVoice = newVoice
                            try { warmTts?.applyVoice(newVoice) } catch (_: Exception) {}
                        }
                    } catch (_: Exception) {}
                }
            }
            val pipe = VoicePipeline(
                context = ctx,
                scope = sc,
                onState = { st ->
                    runOnMain {
                        try { overlay?.bind(st) } catch (_: Exception) {}
                    }
                },
                onSpeak = { text -> speakIfEnabled(ctx, text) },
                onFinished = { delayMs -> closeAfter(delayMs) }
            )
            pipeline = pipe
            view.bind(VoiceSessionUiState.Listening(partialText = "", statusHint = "Đang kết nối..."))
            startListening(pipe, view)
            return true
        } catch (e: Exception) {
            TriggerSignals.record("OverlayWindow", "lỗi dán: ${e.message}")
            try { dismiss() } catch (_: Exception) {}
            VoiceGate.release()
            return false
        }
    }

    private fun startListening(pipe: VoicePipeline, view: VoiceSessionOverlayView) {
        val mySession = sessionId
        val ctx = appCtx ?: return
        val rec = warmRecognizer ?: AndroidSpeechRecognizer(ctx).also { warmRecognizer = it }
        val listenStart = VoiceTiming.beginListen()
        scope?.launch {
            if (mySession != sessionId) return@launch
            // V3.0: gọi mic ngay với instance đang nóng; onReadyForSpeech đổi thẳng sang "Tôi nghe" + onRms đẩy sóng thật
            val result: SpeechResult? = try {
                val r = rec.listen(
                    timeoutMs = com.lifepro.smartvoice.speech.SpeechRecognizerEngine.DEFAULT_LISTEN_TIMEOUT_MS,
                    onPartial = { partial ->
                        if (mySession == sessionId) runOnMain {
                            try { view.bind(VoiceSessionUiState.Listening(partial)) } catch (_: Exception) {}
                        }
                    },
                    onReady = {
                        if (mySession == sessionId) runOnMain {
                            try { view.bind(VoiceSessionUiState.Listening(partialText = "", statusHint = "")) } catch (_: Exception) {}
                        }
                    },
                    onRms = { rms ->
                        if (mySession == sessionId) runOnMain {
                            try { view.setAudioLevel(rms) } catch (_: Exception) {}
                        }
                    }
                )
                VoiceTiming.endListen(listenStart)
                r
            } catch (e: Exception) {
                SpeechResult.Error(-1, e.message ?: "Lỗi nhận diện")
            }
            if (mySession != sessionId) return@launch
            pipe.handleSpeechResult(result)
        }
    }

    private fun speakIfEnabled(ctx: Context, text: String) {
        val mgr = warmTts ?: return
        if (!cachedTtsEnabled) return
        mgr.isEnabled = true
        try { mgr.speak(text) } catch (_: Exception) {}
    }

    private fun closeAfter(delayMs: Long) {
        val mySession = sessionId
        closing = true
        scope?.launch {
            delay(delayMs)
            if (mySession != sessionId) return@launch
            dismiss()
        }
    }

    /** Bấm Home (hoặc mở Recent) khi đang có voice -> đóng ngay, nhả micro. */
    private fun registerHomeReceiver(ctx: Context) {
        if (homeReceiver != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: android.content.Intent?) {
                if (i?.action != android.content.Intent.ACTION_CLOSE_SYSTEM_DIALOGS) return
                val reason = i.getStringExtra("reason") ?: ""
                // "assist" là do chính phím voice gây ra -> không đóng
                if (reason == "homekey" || reason == "recentapps") {
                    TriggerSignals.record("OverlayWindow", "Home/Recent ($reason) -> đóng voice")
                    dismiss()
                }
            }
        }
        homeReceiver = r
        try {
            val f = android.content.IntentFilter(android.content.Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(r, f)
            }
        } catch (_: Exception) { homeReceiver = null }
    }

    fun dismiss() {
        closing = false
        val hr = homeReceiver
        homeReceiver = null
        if (hr != null) try { appCtx?.unregisterReceiver(hr) } catch (_: Exception) {}
        // V3.0: chỉ cancel() phiên nghe hiện tại, GIỮ NÓNG warmRecognizer & warmTts cho lần bấm kế tiếp
        try { warmRecognizer?.cancel() } catch (_: Exception) {}
        scope?.cancel()
        scope = null
        pipeline = null
        sessionId++
        val wm = windowManager
        val v = overlay
        overlay = null
        windowManager = null
        VoiceVisibility.isShowing = false
        // Nhả gate để lần bấm sau mở ngay
        VoiceGate.release()
        try { if (wm != null && v != null) wm.removeView(v) } catch (_: Exception) {}
        // Không unregister receiver ngay — giữ để lần sau vẫn tắt được; chỉ clear khi process chết
        TriggerSignals.record("OverlayWindow", "đã gỡ miếng dán")
    }
}
