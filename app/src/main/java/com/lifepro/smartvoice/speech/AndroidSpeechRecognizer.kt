package com.lifepro.smartvoice.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

class AndroidSpeechRecognizer(private val context: Context) : SpeechRecognizerEngine {

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    override suspend fun listen(): SpeechResult = suspendCancellableCoroutine { cont ->
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            cont.resume(SpeechResult.Error(-1, "Nhận diện giọng nói không khả dụng"))
            return@suspendCancellableCoroutine
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(createListener { result -> if (cont.isActive) cont.resume(result) })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
        }
        listening = true
        recognizer?.startListening(intent)
        cont.invokeOnCancellation { cancel() }
    }

    override fun cancel() {
        if (listening) {
            listening = false
            try { recognizer?.cancel() } catch (_: Exception) {}
        }
    }

    override fun destroy() {
        listening = false
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    private fun createListener(onResult: (SpeechResult) -> Unit): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onResults(results: Bundle?) {
                listening = false
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onResult(SpeechResult.Success(text))
                else onResult(SpeechResult.Error(SpeechRecognizer.ERROR_NO_MATCH, "Không nhận được giọng nói"))
            }
            override fun onError(error: Int) {
                listening = false
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Không nhận được giọng nói"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Hết thời gian chờ"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Lỗi mạng"
                    SpeechRecognizer.ERROR_AUDIO -> "Lỗi micro"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Chưa cấp quyền micro"
                    SpeechRecognizer.ERROR_CLIENT -> "Lỗi ứng dụng"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Bận, thử lại"
                    else -> "Lỗi nhận diện ($error)"
                }
                onResult(SpeechResult.Error(error, msg))
            }
        }
}
