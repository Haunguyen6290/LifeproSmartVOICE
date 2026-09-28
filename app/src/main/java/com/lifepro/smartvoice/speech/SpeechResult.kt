package com.lifepro.smartvoice.speech

sealed class SpeechResult {
    data class Success(val text: String) : SpeechResult()
    data class Error(val code: Int, val message: String, val heardText: String = "") : SpeechResult()
    object Cancelled : SpeechResult()
}
