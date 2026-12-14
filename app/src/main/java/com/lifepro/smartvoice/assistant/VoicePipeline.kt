package com.lifepro.smartvoice.assistant

import android.content.Context
import com.lifepro.smartvoice.R
import com.lifepro.smartvoice.action.ActionRouterImpl
import com.lifepro.smartvoice.action.AppLauncher
import com.lifepro.smartvoice.action.MediaController
import com.lifepro.smartvoice.action.NavigationManager
import com.lifepro.smartvoice.action.SearchManager
import com.lifepro.smartvoice.action.SystemActionManager
import com.lifepro.smartvoice.ai.providers.GeminiProvider
import com.lifepro.smartvoice.diagnostics.CommandLogger
import com.lifepro.smartvoice.diagnostics.VoiceTiming
import com.lifepro.smartvoice.intent.AiEngine
import com.lifepro.smartvoice.intent.RuleEngine
import com.lifepro.smartvoice.intent.VoiceContext
import com.lifepro.smartvoice.intent.VoiceIntent
import com.lifepro.smartvoice.speech.SpeechResult
import com.lifepro.smartvoice.ui.VoiceSessionUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class VoicePipeline(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onState: (VoiceSessionUiState) -> Unit,
    private val onSpeak: (String) -> Unit,
    private val onFinished: (delayMs: Long) -> Unit
) {
    companion object {
        private val sharedRuleEngine = RuleEngine()
    }
    private val ruleEngine = sharedRuleEngine
    private val logger = CommandLogger(context)
    var geminiApiKey: String = ""

    fun handleSpeechResult(result: SpeechResult?) {
        when (result) {
            is SpeechResult.Success -> processText(result.text)
            is SpeechResult.Error -> {
                val msg = mapSpeechError(result)
                val heard = result.heardText
                onState(VoiceSessionUiState.Error(msg, heard))
                logger.log(heard.ifEmpty { "" }, "ERROR", "SPEECH", "", "FAILED", msg)
                onSpeak(msg)
                onFinished(3600)
            }
            else -> {
                onState(VoiceSessionUiState.Error(context.getString(R.string.voice_unknown)))
                onFinished(2800)
            }
        }
    }

    fun processText(text: String, onDone: (() -> Unit)? = null) {
        onState(VoiceSessionUiState.Processing(partialText = text))
        val aiEngine = if (geminiApiKey.isNotBlank()) GeminiProvider(geminiApiKey) else NoopAiEngine()
        val online = isNetworkOnline()
        val voiceContext = VoiceContext(networkAvailable = online, language = "vi-VN")
        val start = System.currentTimeMillis()
        val ruleIntent = ruleEngine.parse(text)
        val ruleHit = ruleIntent != null
        val engineLabel = if (ruleHit) "RULE" else "AI"
        scope.launch {
            val understandStart = System.currentTimeMillis()
            val intent = ruleIntent ?: aiFallback(aiEngine, text, voiceContext)
            val understandMs = System.currentTimeMillis() - understandStart
            val actionStart = System.currentTimeMillis()
            val latency = System.currentTimeMillis() - start
            if (intent is VoiceIntent.Unknown) {
                val actionMs2 = System.currentTimeMillis() - actionStart
                VoiceTiming.record(text, engineLabel, understandMs, actionMs2)
                val msg = if (!online && !ruleHit) context.getString(R.string.voice_offline) else context.getString(R.string.voice_unknown)
                onState(VoiceSessionUiState.Error(msg, heardText = text))
                logger.log(text, if (!online) "OFFLINE" else "UNKNOWN", "UNKNOWN", "", "FAILED", msg, latency)
                onSpeak(msg)
                onFinished(3600); onDone?.invoke(); return@launch
            }
            val router = ActionRouterImpl(AppLauncher(context), SearchManager(context), NavigationManager(context), MediaController(context), SystemActionManager(context))
            val result = router.execute(intent)
            val actionMs = System.currentTimeMillis() - actionStart
            VoiceTiming.record(text, engineLabel, understandMs, actionMs)
            when (result) {
                is com.lifepro.smartvoice.action.ActionResult.Success -> {
                    logger.log(text, engineLabel, intent::class.simpleName ?: "INTENT", intent.toString(), "SUCCESS", latencyMs = latency)
                    if (intent is VoiceIntent.Navigate) {
                        // V2.6.7: giữ card hiện thêm ~2s để NavigationManager kịp gửi lại lệnh khi Maps đang chìm.
                        // Card phải còn hiển thị thì Android 15 mới cho mở Activity; NavigationManager tự gỡ sớm nếu không cần.
                        onFinished(2000)
                    } else {
                        onState(VoiceSessionUiState.Success)
                        onFinished(500)
                    }
                }
                is com.lifepro.smartvoice.action.ActionResult.Failure -> {
                    val msg = mapActionFailure(result.reason)
                    onState(VoiceSessionUiState.Error(msg, heardText = text))
                    logger.log(text, engineLabel, intent::class.simpleName ?: "INTENT", intent.toString(), "FAILED", msg, latency)
                    if (intent is VoiceIntent.Back) {
                        onFinished(300)
                    } else {
                        onSpeak(msg)
                        onFinished(3600)
                    }
                }
            }
            onDone?.invoke()
        }
    }

    private suspend fun aiFallback(aiEngine: AiEngine, text: String, voiceContext: VoiceContext): VoiceIntent {
        if (!voiceContext.networkAvailable) return VoiceIntent.Unknown
        return try {
            withTimeoutOrNull(4000) { aiEngine.understand(text, voiceContext).toVoiceIntent() } ?: VoiceIntent.Unknown
        } catch (_: Exception) {
            VoiceIntent.Unknown
        }
    }

    private fun isNetworkOnline(): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val net = cm?.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { false }

    private fun mapSpeechError(e: SpeechResult.Error): String = when (e.code) {
        android.speech.SpeechRecognizer.ERROR_NETWORK,
        android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> context.getString(R.string.voice_offline)
        android.speech.SpeechRecognizer.ERROR_AUDIO -> "Lỗi micro, bạn kiểm tra lại nhé."
        android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Chưa cấp quyền micro, bạn vào Cài đặt cấp quyền nhé."
        android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Đang bận, bạn bấm lại giúp tôi nhé."
        android.speech.SpeechRecognizer.ERROR_NO_MATCH,
        android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tôi chưa nghe rõ, bạn nói lại giúp tôi nhé."
        -1 -> "Nhận diện giọng nói chưa sẵn sàng trên thiết bị này. Bạn gõ chữ ở màn Thử Voice nhé."
        else -> context.getString(R.string.voice_unknown)
    }

    private fun mapActionFailure(reason: String): String = when {
        reason.startsWith("NOT_INSTALLED") -> { val name = reason.substringAfter(":"); context.getString(R.string.voice_app_not_installed, name) }
        reason == "LOCATION_UNAVAILABLE" -> context.getString(R.string.voice_location_unavailable)
        reason == "BRIGHTNESS_PERMISSION_REQUIRED" -> context.getString(R.string.voice_brightness_permission)
        reason == "UNKNOWN" -> context.getString(R.string.voice_unknown)
        else -> reason
    }

    private class NoopAiEngine : AiEngine {
        override suspend fun understand(text: String, context: VoiceContext) = com.lifepro.smartvoice.intent.IntentResult(com.lifepro.smartvoice.intent.VoiceAction.UNKNOWN)
    }
}
