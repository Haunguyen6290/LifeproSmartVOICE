package com.lifepro.smartvoice.assistant

import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import com.lifepro.smartvoice.R
import com.lifepro.smartvoice.action.ActionRouterImpl
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.MediaController
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.action.SearchManager
import com.lifepro.smartvoice.action.SystemActionManager
import com.lifepro.smartvoice.ai.providers.GeminiProvider
import com.lifepro.smartvoice.diagnostics.CommandLogger
import com.lifepro.smartvoice.intent.AiEngine
import com.lifepro.smartvoice.intent.IntentEngine
import com.lifepro.smartvoice.intent.RuleEngine
import com.lifepro.smartvoice.intent.VoiceContext
import com.lifepro.smartvoice.intent.VoiceIntent
import com.lifepro.smartvoice.speech.AndroidSpeechRecognizer
import com.lifepro.smartvoice.speech.SpeechResult
import com.lifepro.smartvoice.tts.TtsManager
import com.lifepro.smartvoice.ui.VoiceSessionOverlayView
import com.lifepro.smartvoice.ui.VoiceSessionUiState
import kotlinx.coroutines.*

class LifeproSmartVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private var overlay: VoiceSessionOverlayView? = null
    private var recognizer: AndroidSpeechRecognizer? = null
    private var tts: TtsManager? = null
    private var logger: CommandLogger? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Inject for testing; default provider may be replaced via settings
    private val ruleEngine = RuleEngine()
    private var geminiApiKey: String = ""

    override fun onCreateContentView(): View {
        return VoiceSessionOverlayView(context).also { overlay = it }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        overlay?.bind(VoiceSessionUiState.Idle)
        tts = TtsManager(context).also { it.init() }
        logger = CommandLogger(context)
        recognizer = AndroidSpeechRecognizer(context)

        scope.launch {
            // small delay to let idle show
            delay(300)
            overlay?.bind(VoiceSessionUiState.Listening())
            val result = recognizer?.listen()
            handleSpeechResult(result)
        }
    }

    private fun handleSpeechResult(result: SpeechResult?) {
        when (result) {
            is SpeechResult.Success -> processText(result.text)
            is SpeechResult.Error -> {
                val msg = mapSpeechError(result)
                overlay?.bind(VoiceSessionUiState.Error(msg))
                logger?.log("", "ERROR", "SPEECH", "", "FAILED", msg)
                speakIfEnabled(msg)
                scope.launch { delay(2200); finish() }
            }
            else -> {
                overlay?.bind(VoiceSessionUiState.Error(context.getString(R.string.voice_unknown)))
                scope.launch { delay(1800); finish() }
            }
        }
    }

    private fun processText(text: String) {
        overlay?.bind(VoiceSessionUiState.Processing)
        val aiEngine = if (geminiApiKey.isNotBlank()) GeminiProvider(geminiApiKey) else NoopAiEngine()
        val engine = IntentEngine(ruleEngine, aiEngine)
        // network check
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val net = cm?.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val voiceContext = VoiceContext(networkAvailable = online, language = "vi-VN")

        val start = System.currentTimeMillis()
        scope.launch {
            val intent = engine.process(text, voiceContext)
            val latency = System.currentTimeMillis() - start

            // UNKNOWN offline vs unknown
            if (intent is VoiceIntent.Unknown) {
                val msg = if (!online && ruleEngine.parse(text) == null) context.getString(R.string.voice_offline)
                else context.getString(R.string.voice_unknown)
                overlay?.bind(VoiceSessionUiState.Error(msg))
                logger?.log(text, if (!online) "OFFLINE" else "UNKNOWN", "UNKNOWN", "", "FAILED", msg, latency)
                speakIfEnabled(msg)
                delay(2500); finish(); return@launch
            }

            // Route action
            val router = ActionRouterImpl(
                AppLauncher(context), SearchManager(context), NavigationManager(context),
                MediaController(context), SystemActionManager(context)
            )
            val result = router.execute(intent)
            when (result) {
                is com.lifepro.smartvoice.action.ActionResult.Success -> {
                    logger?.log(text, "RULE", intent::class.simpleName ?: "INTENT", intent.toString(), "SUCCESS", latencyMs = latency)
                    overlay?.bind(VoiceSessionUiState.Success)
                    delay(300); finish()
                }
                is com.lifepro.smartvoice.action.ActionResult.Failure -> {
                    val msg = mapActionFailure(result.reason)
                    overlay?.bind(VoiceSessionUiState.Error(msg))
                    logger?.log(text, "RULE", intent::class.simpleName ?: "INTENT", intent.toString(), "FAILED", msg, latency)
                    // BACK special: finish session counts as back
                    if (intent is VoiceIntent.Back) { delay(200); finish(); return@launch }
                    speakIfEnabled(msg)
                    delay(2500); finish()
                }
            }
        }
    }

    private fun mapSpeechError(e: SpeechResult.Error): String = when {
        e.message.contains("mạng", true) -> context.getString(R.string.voice_offline)
        e.message.contains("micro", true) -> "Lỗi micro, bạn kiểm tra lại nhé."
        else -> context.getString(R.string.voice_unknown)
    }

    private fun mapActionFailure(reason: String): String = when {
        reason.startsWith("NOT_INSTALLED") -> {
            val name = reason.substringAfter(":")
            context.getString(R.string.voice_app_not_installed, name)
        }
        reason == "LOCATION_UNAVAILABLE" -> context.getString(R.string.voice_location_unavailable)
        reason == "UNKNOWN" -> context.getString(R.string.voice_unknown)
        else -> reason
    }

    private fun speakIfEnabled(text: String) {
        // TTS is enabled by default; session respects it (settings check could be added via DataStore)
        tts?.isEnabled = true
        tts?.speak(text)
    }

    override fun onHide() {
        super.onHide()
        recognizer?.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        recognizer?.destroy()
        tts?.shutdown()
        scope.cancel()
    }

    fun setGeminiApiKey(key: String) { geminiApiKey = key }

    private class NoopAiEngine : com.lifepro.smartvoice.intent.AiEngine {
        override suspend fun understand(text: String, context: VoiceContext) =
            com.lifepro.smartvoice.intent.IntentResult(com.lifepro.smartvoice.intent.VoiceAction.UNKNOWN)
    }
}
