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
    private var recognizer: AndroidSpeechRecognizer? = null
    private var tts: TtsManager? = null
    private var scope: CoroutineScope? = null
    private var pipeline: VoicePipeline? = null
    private var sessionId = 0
    private var appCtx: Context? = null
    private var dismissReceiver: android.content.BroadcastReceiver? = null

    fun isOverlayShowing(): Boolean = overlay != null

    fun canDrawOverlay(context: Context): Boolean =
        try { Settings.canDrawOverlays(context) } catch (_: Exception) { false }

    /**
     * Hiện miếng dán. Trả về true nếu đã dán được, false nếu thiếu quyền.
     * Nếu đang hiện thì tắt (bấm lần 2).
     */
    fun toggle(context: Context, source: String): Boolean {
        if (isOverlayShowing()) {
            TriggerSignals.record(source, "miếng dán đang hiện — bấm lần 2 tắt")
            dismiss()
            return true
        }
        return show(context, source)
    }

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
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            view.setOnKeyListener { _, keyCode, event ->
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP) {
                    dismiss(); true
                } else false
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            wm.addView(view, params)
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
                        ctx.registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE), Context.RECEIVER_EXPORTED)
                    } else {
                        @Suppress("UnspecifiedRegisterReceiverFlag")
                        ctx.registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE))
                    }
                } catch (_: Exception) {}
            }

            // Chuẩn bị pipeline + mic
            val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope = sc
            tts = TtsManager(ctx).also { mgr ->
                sc.launch {
                    val voice = try { SmartVoiceSettings(ctx).ttsVoice.first() } catch (_: Exception) { "female" }
                    try { mgr.init(voice) } catch (_: Exception) {}
                }
            }
            val pipe = VoicePipeline(
                context = ctx,
                scope = sc,
                onState = { st ->
                    Handler(Looper.getMainLooper()).post {
                        try { overlay?.bind(st) } catch (_: Exception) {}
                    }
                },
                onSpeak = { text -> speakIfEnabled(ctx, text) },
                onFinished = { delayMs -> closeAfter(delayMs) }
            )
            pipeline = pipe
            view.bind(VoiceSessionUiState.Listening())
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
        recognizer = AndroidSpeechRecognizer(ctx)
        val listenStart = VoiceTiming.beginListen()
        scope?.launch {
            delay(150)
            if (mySession != sessionId) return@launch
            Handler(Looper.getMainLooper()).post { try { view.bind(VoiceSessionUiState.Listening()) } catch (_: Exception) {} }
            val result: SpeechResult? = try {
                val r = recognizer?.listen(onPartial = { partial ->
                    if (mySession == sessionId) Handler(Looper.getMainLooper()).post {
                        try { view.bind(VoiceSessionUiState.Listening(partial)) } catch (_: Exception) {}
                    }
                })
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
        val mgr = tts ?: return
        scope?.launch {
            val enabled = try { SmartVoiceSettings(ctx).ttsEnabled.first() } catch (_: Exception) { true }
            mgr.isEnabled = enabled
            if (enabled) try { mgr.speak(text) } catch (_: Exception) {}
        }
    }

    private fun closeAfter(delayMs: Long) {
        val mySession = sessionId
        scope?.launch {
            delay(delayMs)
            if (mySession != sessionId) return@launch
            dismiss()
        }
    }

    fun dismiss() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        try { tts?.shutdown() } catch (_: Exception) {}
        tts = null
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
