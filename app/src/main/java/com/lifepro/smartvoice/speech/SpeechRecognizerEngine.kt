package com.lifepro.smartvoice.speech

interface SpeechRecognizerEngine {
    /**
     * @param timeoutMs hạn chót cứng để hàm này BẮT BUỘC trả về.
     *
     * Vì sao phải có: trên box ô tô, dịch vụ nhận diện của máy nhiều lúc không gọi lại
     * onResults() cũng không gọi onError() (mic bị app khác giữ, dịch vụ tự treo).
     * Không có hạn chót thì lời gọi này chờ vô hạn, lớp nổi không bao giờ đóng và
     * app coi như đơ luôn từ lần đó — đúng triệu chứng "nói vài lần rồi mất phản hồi".
     */
    suspend fun listen(
        timeoutMs: Long = DEFAULT_LISTEN_TIMEOUT_MS,
        onPartial: ((String) -> Unit)? = null,
        onReady: (() -> Unit)? = null,
        onRms: ((Float) -> Unit)? = null
    ): SpeechResult
    fun cancel()
    fun destroy()

    companion object {
        /**
         * Hạn chót khi khách ĐÃ bắt đầu nói. Để dài vì câu dẫn đường có thể rất dài
         * ("dẫn đường tới số 15 Nguyễn Trãi Thanh Xuân Hà Nội"), cắt sớm là mất câu.
         * Giảm từ 15s → 10s: vẫn đủ cho câu dài, nhưng tránh chờ lâu khi có tiếng ồn
         * (loa xe, radio) nhảy vào micro mà hệ thống tưởng "đang nói".
         */
        const val DEFAULT_LISTEN_TIMEOUT_MS = 10_000L

        /**
         * Hạn chót khi bấm rồi KHÔNG nói gì.
         *
         * Vì sao tách riêng khỏi [DEFAULT_LISTEN_TIMEOUT_MS]: đáng ra dịch vụ nhận diện của
         * máy phải tự báo "không nghe thấy gì" sau 3-5 giây, nhưng trên box ô tô nó hay treo
         * — không gọi onError() cũng không gọi onResults(). Trước đây chỉ có một hạn chót
         * chung 12 giây nên mỗi lần bấm nhầm, khách phải ngồi nhìn lớp nổi suốt 12 giây mới
         * được đóng. Đồng hồ được nới lên mức dài ngay khi máy nghe thấy tiếng đầu tiên.
         * V2.2.1 tăng từ 3s → 6s: bấm nhầm mà im lặng thì tự tắt, không quá nhanh,
         * cho người dùng đủ thời gian suy nghĩ trước khi nói.
         */
        const val NO_SPEECH_TIMEOUT_MS = 6_000L

        /** Khoảng lặng chốt câu tối ưu (ms) — dùng chung cho recognizer để đồng bộ ngưỡng. */
        const val SILENCE_COMPLETE_MS = 900L
        const val SILENCE_POSSIBLY_COMPLETE_MS = 500L
    }
}
