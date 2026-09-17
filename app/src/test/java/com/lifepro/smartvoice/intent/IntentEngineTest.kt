package com.lifepro.smartvoice.intent

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class IntentEngineTest {

    private val rule = RuleEngine()

    @Test fun ruleHit_noAiCall() = runTest {
        var aiCalled = false
        val ai = object : AiEngine {
            override suspend fun understand(text: String, context: VoiceContext): IntentResult {
                aiCalled = true
                return IntentResult(VoiceAction.UNKNOWN)
            }
        }
        val engine = IntentEngine(rule, ai)
        val result = engine.process("mở youtube", VoiceContext(networkAvailable = true))
        assertEquals(VoiceIntent.OpenApp("youtube"), result)
        assertFalse(aiCalled)
    }

    @Test fun ruleMiss_callsAi() = runTest {
        val ai = object : AiEngine {
            override suspend fun understand(text: String, context: VoiceContext) =
                IntentResult(VoiceAction.SEARCH_PLACE, category = "phở", location = "current")
        }
        val engine = IntentEngine(rule, ai)
        val result = engine.process("tìm quán phở gần đây", VoiceContext(networkAvailable = true))
        assertEquals(VoiceIntent.SearchPlace("phở", "current"), result)
    }

    @Test fun offline_ruleMiss_returnsUnknownWithoutAi() = runTest {
        var aiCalled = false
        val ai = object : AiEngine {
            override suspend fun understand(text: String, context: VoiceContext): IntentResult {
                aiCalled = true
                return IntentResult(VoiceAction.SEARCH_PLACE, category = "phở")
            }
        }
        val engine = IntentEngine(rule, ai)
        val result = engine.process("tìm quán phở gần đây", VoiceContext(networkAvailable = false))
        assertEquals(VoiceIntent.Unknown, result)
        assertFalse(aiCalled)
    }
}
