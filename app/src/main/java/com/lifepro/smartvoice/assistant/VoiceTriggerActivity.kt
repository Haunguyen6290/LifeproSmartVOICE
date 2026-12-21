package com.lifepro.smartvoice.assistant

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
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

class VoiceTriggerActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var overlay: VoiceSessionOverlayView? = null
    private var recognizer: AndroidSpeechRecognizer? = null
    private var tts: TtsManager? = null
    private var finished = false
    private var claimedGate = false
    private var sessionId = 0
    private var dismissReceiver: android.content.BroadcastReceiver? = null

    private val pipeline by lazy {
        VoicePipeline(
            context = this,
            scope = scope,
            onState = { overlay?.bind(it) },
            onSpeak = { speakIfEnabled(it) },
            onFinished = { delayMs -> closeAfter(delayMs) }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { VoiceVisibility.init(this) } catch (_: Exception) {}
        try { VoiceGate.init(this) } catch (_: Exception) {}
        // Bam lan 2 khi overlay dang hien (tu nut noi hay phim vat ly gui qua Service -> broadcast)
        // thi dismiss ngay, khong tranh mic.
        val b = dismissReceiver
        if (b == null) {
            val r = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context?, i: Intent?) {
                    if (i?.action == VoiceVisibility.ACTION_DISMISS_VOICE) {
                        try { finish(); overridePendingTransition(0, 0) } catch (_: Exception) {}
                    }
                }
            }
            dismissReceiver = r
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE), RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    registerReceiver(r, android.content.IntentFilter(VoiceVisibility.ACTION_DISMISS_VOICE))
                }
            } catch (_: Exception) {}
        }
        if (!VoiceGate.tryClaim("Activity")) {
            finish()
            overridePendingTransition(0, 0)
            return
        }
        claimedGate = true
        VoiceVisibility.isShowing = true
        setShowWhenLocked(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        overlay = VoiceSessionOverlayView(this).also {
            it.setOnDismiss { finish(); overridePendingTransition(0, 0) }
            it.setOnOpenSettings {
                try {
                    startActivity(
                        Intent(this, com.lifepro.smartvoice.SettingsActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {}
                finish(); overridePendingTransition(0, 0)
            }
        }
        setContentView(overlay)
        TriggerSignals.record(
            "Activity",
            "${intent?.action ?: "(mo truc tiep)"} - nguon: ${intent?.getStringExtra(EXTRA_SOURCE) ?: "he thong"}"
        )
        overlay?.bind(VoiceSessionUiState.Listening())
        tts = TtsManager(this).also { mgr ->
            scope.launch {
                val voice = try { SmartVoiceSettings(this@VoiceTriggerActivity).ttsVoice.first() } catch (_: Exception) { "female" }
                try { mgr.init(voice) } catch (_: Exception) {}
            }
        }
        startListening()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (VoiceVisibility.isShowing && !finished) {
            TriggerSignals.record("Activity", "đang nghe -> bỏ qua (V2 không tắt khi bấm lại)")
            return
        }
        if (!VoiceGate.tryClaim("Activity")) return
        TriggerSignals.record(
            "Activity",
            "${intent.action ?: "(mo truc tiep)"} - nguon: ${intent.getStringExtra(EXTRA_SOURCE) ?: "he thong"} (phien moi, huy phien cu)"
        )
        finished = false
        sessionId++
        try { recognizer?.destroy() } catch (_: Exception) {}
        overlay?.bind(VoiceSessionUiState.Listening())
        startListening()
    }

    private fun startListening() {
        val mySession = sessionId
        recognizer = AndroidSpeechRecognizer(this)
        val listenStart = VoiceTiming.beginListen()
        scope.launch {
            delay(150)
            if (mySession != sessionId) return@launch
            overlay?.bind(VoiceSessionUiState.Listening())
            val result: SpeechResult? = try {
                val r = recognizer?.listen(onPartial = { partial ->
                    if (mySession == sessionId) overlay?.bind(VoiceSessionUiState.Listening(partial))
                })
                VoiceTiming.endListen(listenStart)
                r
            } catch (e: Exception) {
                SpeechResult.Error(-1, e.message ?: "Loi nhan dien")
            }
            if (mySession != sessionId) return@launch
            pipeline.handleSpeechResult(result)
        }
    }

    private fun speakIfEnabled(text: String) {
        val mgr = tts ?: return
        scope.launch {
            val enabled = try { SmartVoiceSettings(this@VoiceTriggerActivity).ttsEnabled.first() } catch (_: Exception) { true }
            mgr.isEnabled = enabled
            if (enabled) try { mgr.speak(text) } catch (_: Exception) {}
        }
    }

    private fun closeAfter(delayMs: Long) {
        if (finished) return
        finished = true
        val mySession = sessionId
        scope.launch {
            delay(delayMs)
            if (mySession != sessionId) return@launch
            try { finish(); overridePendingTransition(0, 0) } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        VoiceVisibility.isShowing = false
        dismissReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        dismissReceiver = null
        if (claimedGate) VoiceGate.release()
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { tts?.shutdown() } catch (_: Exception) {}
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SOURCE = "trigger_source"
    }
}
