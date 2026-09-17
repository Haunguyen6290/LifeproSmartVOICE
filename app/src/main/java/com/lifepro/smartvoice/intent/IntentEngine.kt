package com.lifepro.smartvoice.intent

class IntentEngine(
    private val ruleEngine: RuleEngine,
    private val aiEngine: AiEngine
) {
    suspend fun process(text: String, context: VoiceContext): VoiceIntent {
        ruleEngine.parse(text)?.let { return it }
        if (!context.networkAvailable) return VoiceIntent.Unknown
        return try {
            aiEngine.understand(text, context).toVoiceIntent()
        } catch (_: Exception) {
            VoiceIntent.Unknown
        }
    }
}
