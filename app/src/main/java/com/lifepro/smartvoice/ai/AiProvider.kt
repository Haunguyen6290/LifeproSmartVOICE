package com.lifepro.smartvoice.ai

import com.lifepro.smartvoice.intent.IntentResult
import com.lifepro.smartvoice.intent.VoiceContext

interface AiProvider {
    suspend fun understand(text: String, context: VoiceContext): IntentResult
}
