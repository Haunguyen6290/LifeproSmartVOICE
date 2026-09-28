package com.lifepro.smartvoice.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.KeyEvent
import android.view.View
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

    override fun onCreateContentView(): View {
        try { TriggerSignals.init(context) } catch (_: Exception) {}
        try { VoiceVisibility.init(context) } catch (_: Exception) {}
        try { VoiceGate.init(context) } catch (_: Exception) {}
        android.util.Log.i("SmartVoice", "Session onCreateContentView")
        try { TriggerSignals.record("Session", "onCreateContentView ENTER") } catch (_: Exception) {}
        val d = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action == VoiceVisibility.ACTION_DISMISS_VOICE) {
                    try { TriggerSignals.record("Session", "nhan DISMISS broadcast -> hide") } catch (_: Exception) {}
                    try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
                }
            }
        }
        dismissReceiver = d
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(d, IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE), Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(d, IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE))
            }
        } catch (e: Exception) {
            try { TriggerSignals.record("Session", "registerReceiver fail: ${e.message}") } catch (_: Exception) {}
        }
        val v = try {
            VoiceSessionOverlayView(context).also {
                overlay = it
                it.setOnDismiss { try { TriggerSignals.record("Session", "tap ngoai -> hide") } catch (_: Exception) {}; try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} } }
                // De phim vo-lang khi Session dang hien van tat duoc ke ca khi he thong khong goi lai onShow
                it.isFocusable = true
                it.isFocusableInTouchMode = true
                it.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        try { TriggerSignals.record("Session-Key", "keyCode=$keyCode ${KeyEvent.keyCodeToString(keyCode)}") } catch (_: Exception) {}
                        val isVoice = keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == 219 || keyCode == 23 || keyCode == 66 || keyCode in 265..267
                        if (isVoice) {
                            try { TriggerSignals.record("Session-Key", "voice key bam lan 2 -> tat") } catch (_: Exception) {}
                            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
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
                    if (sessionActive) {
                        try { TriggerSignals.record("Session-Broadcast", "bam lan 2 giữa chừng -> tat ($act)") } catch (_: Exception) {}
                        try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
                    }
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
        try { TriggerSignals.init(context) } catch (_: Exception) {}
        try { VoiceVisibility.init(context) } catch (_: Exception) {}
        try { VoiceGate.init(context) } catch (_: Exception) {}
        super.onShow(args, showFlags)
        android.util.Log.i("SmartVoice", "Session onShow flags=$showFlags args=$args active=$sessionActive")
        try { TriggerSignals.record("Session", "onShow flags=$showFlags args=$args active=$sessionActive gate=${VoiceGate.isHeld} showing=${VoiceVisibility.isShowing}") } catch (_: Exception) {}
        try { overlay?.requestFocus() } catch (_: Exception) {}
        // Dedup: 1 lần bấm cứng gửi 2 onShow liền nhau ~120ms — onShow thứ 2 là tiếng vang, bỏ (không tắt)
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastRealShowAt != 0L && now - lastRealShowAt < 500L && sessionActive) {
            try { TriggerSignals.record("Session", "bỏ qua trùng (tiếng vang ${now - lastRealShowAt}ms) -> không tắt") } catch (_: Exception) {}
            return
        }
        if (sessionActive) {
            try { TriggerSignals.record("Session", "onShow bam lan 2 (active=true) -> tat") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            return
        }
        if (VoiceVisibility.isDismissCooldown()) {
            val rem = VoiceVisibility.dismissCooldownRemaining()
            try { TriggerSignals.record("Session", "onShow bi chan cooldown ${rem}ms (vua tat) -> tat") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            return
        }
        if (VoiceVisibility.isShowing) {
            try { TriggerSignals.record("Session", "onShow bam lan 2 (showing=true) -> tat") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            return
        }
        if (VoiceGate.isHeld) {
            try { TriggerSignals.record("Session", "onShow bi chan (gate) -> tat") } catch (_: Exception) {}
            try { hide() } catch (_: Exception) { try { finish() } catch (_: Exception) {} }
            VoiceVisibility.isShowing = false
            try { VoiceGate.release() } catch (_: Exception) {}
            return
        }
        if (!VoiceGate.tryClaim("Session")) {
            try { TriggerSignals.record("Session", "onShow bi chan (gate claim fail)") } catch (_: Exception) {}
            try { finish() } catch (_: Exception) {}; return
        }
        sessionActive = true
        VoiceVisibility.isShowing = true
        lastRealShowAt = android.os.SystemClock.elapsedRealtime()
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { tts?.shutdown() } catch (_:Exception) {}
        overlay?.bind(VoiceSessionUiState.Listening())
        tts = TtsManager(context).also { mgr ->
            scope.launch {
                try {
                    val voice = com.lifepro.smartvoice.settings.SmartVoiceSettings(context).ttsVoice.first()
                    mgr.init(voice)
                } catch (_: Exception) { try { mgr.init("female") } catch (_:Exception) {} }
            }
        }
        recognizer = AndroidSpeechRecognizer(context)
        val listenStart = VoiceTiming.beginListen()
        scope.launch {
            overlay?.bind(VoiceSessionUiState.Listening())
            var result: SpeechResult? = null
            try { result = recognizer?.listen(onPartial = { partial -> overlay?.bind(VoiceSessionUiState.Listening(partial)) }) } catch (e: Exception) {
                android.util.Log.e("SmartVoice", "listen crash", e)
                result = SpeechResult.Error(-1, e.message ?: "Loi nhan dien")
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

    override fun onHide() { try { TriggerSignals.record("Session", "onHide active=$sessionActive") } catch (_: Exception) {}; super.onHide(); sessionActive = false; VoiceVisibility.isShowing = false; VoiceVisibility.markDismissed(); try { recognizer?.cancel() } catch (_:Exception) {}; VoiceGate.release() }
    override fun onDestroy() {
        try { TriggerSignals.record("Session", "onDestroy active=$sessionActive") } catch (_: Exception) {}
        super.onDestroy()
        sessionActive = false
        VoiceVisibility.isShowing = false
        VoiceVisibility.markDismissed()
        dismissReceiver?.let { try { context.unregisterReceiver(it) } catch (_:Exception) {} }
        dismissReceiver = null
        triggerWhileShowingReceiver?.let { try { context.unregisterReceiver(it) } catch (_:Exception) {} }
        triggerWhileShowingReceiver = null
        try { recognizer?.destroy() } catch (_:Exception) {}; try { tts?.shutdown() } catch (_:Exception) {}; scope.cancel(); VoiceGate.release()
    }
    fun setGeminiApiKey(key: String) { geminiApiKey = key; pipeline.geminiApiKey = key }
}
