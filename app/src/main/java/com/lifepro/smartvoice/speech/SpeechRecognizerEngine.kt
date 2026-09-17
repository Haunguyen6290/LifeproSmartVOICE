package com.lifepro.smartvoice.speech

interface SpeechRecognizerEngine {
    suspend fun listen(): SpeechResult
    fun cancel()
    fun destroy()
}
