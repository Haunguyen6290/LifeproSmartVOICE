package com.lifepro.smartvoice.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.lifepro.smartvoice.R
import com.lifepro.smartvoice.diagnostics.VoiceTiming
import com.lifepro.smartvoice.speech.AndroidSpeechRecognizer
import com.lifepro.smartvoice.speech.SpeechResult
import com.lifepro.smartvoice.tts.TtsManager
import com.lifepro.smartvoice.ui.VoiceSessionOverlayView
import com.lifepro.smartvoice.ui.VoiceSessionUiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class LifeproSmartVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private var overlay: VoiceSessionOverlayView? = null
    private var recognizer: AndroidSpeechRecognizer? = null
    private var tts: TtsManager? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var geminiApiKey: String = ""
    private var dismissReceiver: BroadcastReceiver? = null
    private var triggerWhileShowingReceiver: BroadcastReceiver? = null
    private var sessionActive = false
    private var claimedGate = false
    @Volatile private var lastRealShowAt = 0L
    private val pipeline: VoicePipeline by lazy {
        VoicePipeline(
            context = context,
            scope = scope,
            onState = { overlay?.bind(it) },
            onSpeak = { speakIfEnabled(it) },
            onFinished = { delayMs -> scope.launch { delay(delayMs); try { finish() } catch (_: Exception) {} } }
        ).also { it.geminiApiKey = geminiApiKey }
    }

    override fun onCreate() {
        super.onCreate()
        // V3.1.21: ép theme trong suốt cho cửa sổ VoiceInteractionSession để không bao giờ hiện viền trắng quanh màn hình
        try { setTheme(R.style.Theme_SmartVoice_Transparent) } catch (_: Exception) {}
    }

    private fun makeWindowFullyTransparent() {
        try {
            window?.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                w.decorView.setPadding(0, 0, 0, 0)
                w.decorView.setBackgroundColor(Color.TRANSPARENT)
                w.statusBarColor = Color.TRANSPARENT
                w.navigationBarColor = Color.TRANSPARENT
            }
        } catch (_: Exception) {}
    }

    override fun onCreateContentView(): View {
        makeWindowFullyTransparent()
        try { TriggerSignals.init(context) } catch (_: Exception) {}
        android.util.Log.i("SmartVoice", "Session onCreateContentView")
        try { TriggerSignals.record("Session", "onCreateContentView ENTER") } catch (_: Exception) {}
        val d = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action == "com.lifepro.smartvoice.DISMISS_VOICE") {
                    try { TriggerSignals.record("Session", "nhan DISMISS broadcast -> hide") } catch (_: Exception) {}
                    try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
                }
            }
        }
        dismissReceiver = d
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(d, IntentFilter("com.lifepro.smartvoice.DISMISS_VOICE"), Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(d, IntentFilter("com.lifepro.smartvoice.DISMISS_VOICE"))
            }
        } catch (e: Exception) {
            try { TriggerSignals.record("Session", "registerReceiver fail: ${e.message}") } catch (_: Exception) {}
        }
        val v = try {
            VoiceSessionOverlayView(context).also {
                overlay = it
                it.setOnDismiss { try { TriggerSignals.record("Session", "tap ngoai -> hide") } catch (_: Exception) {}; try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} } }
                it.setOnOpenSettings {
                    try {
                        context.startActivity(
                            Intent(context, com.lifepro.smartvoice.SettingsActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {}
                    try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
                }
                // De phim vo-lang khi Session dang hien van tat duoc ke ca khi he thong khong goi lai onShow
                it.isFocusable = true
                it.isFocusableInTouchMode = true
                it.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        try { TriggerSignals.record("Session-Key", "keyCode=$keyCode ${KeyEvent.keyCodeToString(keyCode)}") } catch (_: Exception) {}
                        val isVoice = keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == 219 || keyCode == 23 || keyCode == 66 || keyCode in 265..267
                        if (isVoice) {
                            try { TriggerSignals.record("Session-Key", "voice key khi đang nghe -> bỏ qua") } catch (_: Exception) {}
                            return@setOnKeyListener true
                        }
                        if (keyCode == KeyEvent.KEYCODE_BACK) {
                            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
                            return@setOnKeyListener true
                        }
                    }
                    false
                }
            }
        } catch (e: Throwable) {
            try { TriggerSignals.record("Session", "onCreateContentView CRASH: ${e::class.simpleName}: ${e.message}") } catch (_: Exception) {}
            throw e
        }
        try { TriggerSignals.record("Session", "onCreateContentView OK") } catch (_: Exception) {}
        // Dam bao view nhan focus de bat phim cung
        try { v.requestFocus() } catch (_: Exception) {}
        // Lắng broadcast của box NGAY CẢ KHI ĐANG HIỆN — để bấm lần 2 giữa chừng (trong 12s) cũng tắt,
        // không phải chờ hết hạn nghe. Hệ thống nuốt onShow lần 2 nhưng broadcast vẫn tới.
        try {
            val f2 = IntentFilter().apply { VoiceTriggerService.TRIGGER_ACTIONS.forEach { addAction(it) } }
            val r2 = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val act = i?.action ?: return
                    try { TriggerSignals.record("Session-Broadcast", "$act active=$sessionActive") } catch (_: Exception) {}
                    // V2: bấm lại khi đang nghe -> bỏ qua, không tắt
                }
            }
            triggerWhileShowingReceiver = r2
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(r2, f2, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(r2, f2)
            }
        } catch (e: Exception) {
            try { TriggerSignals.record("Session", "register triggerWhileShowing fail: ${e.message}") } catch (_: Exception) {}
        }
        return v
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        android.util.Log.i("SmartVoice", "Session onShow flags=$showFlags")
        try { TriggerSignals.record("Session", "onShow flags=$showFlags") } catch (_: Exception) {}

        // V3.1.22: Nếu đã có quyền Overlay -> uỷ quyền về ĐÚNG 1 CỬA VoiceDispatcher + warmRecognizer
        // đã làm nóng sẵn (kêu "tút" tức thì như v3.1.7, chống tranh mic, không bao giờ có viền trắng).
        if (VoiceOverlayManager.canDrawOverlay(context)) {
            try { TriggerSignals.record("Session", "uỷ quyền 1 cửa -> VoiceDispatcher (warmRecognizer)") } catch (_: Exception) {}
            try { VoiceDispatcher.request(context, "VoiceInteractionSession") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            return
        }

        // Fallback hiếm gặp (chưa cấp quyền Overlay): vẫn chống tranh mic và giữ nóng recognizer/TTS
        try { VoiceGate.init(context) } catch (_: Exception) {}
        if (VoiceDispatcher.isShowing() || !VoiceGate.tryClaim("Session")) {
            try { TriggerSignals.record("Session", "đang có phiên khác -> bỏ qua để tránh tranh mic") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            return
        }
        claimedGate = true

        makeWindowFullyTransparent()
        overlay?.bind(VoiceSessionUiState.Listening(statusHint = "Đang kết nối..."))
        overlay?.playEnterAnimation()
        try { overlay?.requestFocus() } catch (_: Exception) {}

        // Giữ nóng recognizer & TTS xuyên suốt các lần bấm (không destroy/tạo lạnh mỗi lần)
        try { recognizer?.cancel() } catch (_: Exception) {}
        sessionActive = true

        if (tts == null) {
            tts = TtsManager(context).also { mgr ->
                scope.launch {
                    try {
                        val voice = com.lifepro.smartvoice.settings.SmartVoiceSettings(context).ttsVoice.first()
                        mgr.init(voice)
                    } catch (_: Exception) {
                        try { mgr.init("female") } catch (_: Exception) {}
                    }
                }
            }
        }

        val rec = recognizer ?: AndroidSpeechRecognizer(context).also { recognizer = it }
        val listenStart = VoiceTiming.beginListen()
        scope.launch {
            var result: SpeechResult? = null
            try {
                result = rec.listen(
                    onPartial = { partial ->
                        overlay?.bind(VoiceSessionUiState.Listening(partial))
                    },
                    onReady = {
                        overlay?.bind(VoiceSessionUiState.Listening(partialText = "", statusHint = ""))
                    },
                    onRms = { rms ->
                        overlay?.setAudioLevel(rms)
                    }
                )
            } catch (e: Exception) {
                android.util.Log.e("SmartVoice", "listen crash", e)
                result = SpeechResult.Error(-1, e.message ?: "Lỗi nhận diện")
            }
            val listenMs = VoiceTiming.endListen(listenStart)
            android.util.Log.i("SmartVoice", "listen result=$result listenMs=${listenMs}ms")

            pipeline.handleSpeechResult(result)
        }
    }

    private fun speakIfEnabled(text: String) {
        val mgr = tts ?: return
        scope.launch {
            val enabled = try { com.lifepro.smartvoice.settings.SmartVoiceSettings(context).ttsEnabled.first() } catch (_: Exception) { true }
            mgr.isEnabled = enabled
            if (enabled) try { mgr.speak(text) } catch (_:Exception) {}
        }
    }

    override fun onHide() {
        try { TriggerSignals.record("Session", "onHide active=$sessionActive") } catch (_: Exception) {}
        super.onHide()
        sessionActive = false
        if (claimedGate) {
            claimedGate = false
            try { VoiceGate.release() } catch (_: Exception) {}
        }
        try { recognizer?.cancel() } catch (_:Exception) {}
    }
    override fun onDestroy() {
        try { TriggerSignals.record("Session", "onDestroy active=$sessionActive") } catch (_: Exception) {}
        super.onDestroy()
        sessionActive = false
        if (claimedGate) {
            claimedGate = false
            try { VoiceGate.release() } catch (_: Exception) {}
        }
        dismissReceiver?.let { try { context.unregisterReceiver(it) } catch (_:Exception) {} }
        dismissReceiver = null
        triggerWhileShowingReceiver?.let { try { context.unregisterReceiver(it) } catch (_:Exception) {} }
        triggerWhileShowingReceiver = null
        try { recognizer?.destroy() } catch (_:Exception) {}
        try { tts?.shutdown() } catch (_:Exception) {}
        scope.cancel()
    }
    fun setGeminiApiKey(key: String) { geminiApiKey = key; pipeline.geminiApiKey = key }
}
