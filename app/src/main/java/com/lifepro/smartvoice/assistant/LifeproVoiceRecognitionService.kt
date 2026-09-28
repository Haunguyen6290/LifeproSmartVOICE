package com.lifepro.smartvoice.assistant

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Bắt buộc phải có, nhưng KHÔNG dùng để nhận diện.
 *
 * Android yêu cầu mỗi VoiceInteractionService phải khai báo kèm một recognitionService
 * (thuộc tính android:recognitionService trong res/xml/voice_interaction_service.xml),
 * nếu thiếu thì app không được hệ thống cho chọn làm Trợ lý mặc định.
 *
 * Lifepro SmartVOICE không tự làm bộ nhận diện giọng nói — app dùng bộ nhận diện của máy
 * qua [com.lifepro.smartvoice.speech.AndroidSpeechRecognizer] (mặc định là Google, tiếng Việt
 * vi-VN). Vì vậy lớp này chỉ tồn tại để thoả điều kiện khai báo: nếu có app khác gọi thẳng
 * vào đây, ta trả lỗi ngay để nó chuyển sang bộ nhận diện khác thay vì chờ vô ích.
 */
class LifeproVoiceRecognitionService : RecognitionService() {

    override fun onStartListening(intent: Intent?, listener: Callback?) {
        try { listener?.error(SpeechRecognizer.ERROR_CLIENT) } catch (_: Exception) {}
    }

    override fun onCancel(listener: Callback?) {}

    override fun onStopListening(listener: Callback?) {}
}
