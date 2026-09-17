package com.lifepro.smartvoice.intent

interface AiEngine {
    suspend fun understand(text: String, context: VoiceContext): IntentResult
}
