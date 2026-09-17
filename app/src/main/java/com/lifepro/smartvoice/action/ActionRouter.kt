package com.lifepro.smartvoice.action

sealed class ActionResult {
    object Success : ActionResult()
    data class Failure(val reason: String) : ActionResult()
}

interface ActionRouter {
    suspend fun execute(intent: com.lifepro.smartvoice.intent.VoiceIntent): ActionResult
}
