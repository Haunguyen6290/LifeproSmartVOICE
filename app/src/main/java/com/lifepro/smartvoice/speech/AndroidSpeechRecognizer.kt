package com.lifepro.smartvoice.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.lifepro.smartvoice.assistant.TriggerSignals
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AndroidSpeechRecognizer(private val context: Context) : SpeechRecognizerEngine {

    private var recognizer: SpeechRecognizer? = null
    private var boundExplicitComponent: ComponentName? = null
    private val failedComponents = LinkedHashSet<String>()
    private var listening = false
    private var needsRecreate = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null
    private var stableRunnable: Runnable? = null

    // Câu nghe dở dang gần nhất — dùng làm phao cứu khi hết hạn / chốt sớm
    private var lastPartialText: String = ""
    private var lastPartialAtMs: Long = 0L

    /**
     * V3.0 (Hướng A): tạo sẵn SpeechRecognizer trên Main thread khi service khởi chạy
     * để bind IPC trước — khi bấm phím vô-lăng chỉ việc gọi startListening() ngay lập tức.
     */
    fun warmUp() {
        val action = Runnable {
            try {
                if (!SpeechRecognizer.isRecognitionAvailable(context)) return@Runnable
                if (recognizer == null || needsRecreate) {
                    try { recognizer?.destroy() } catch (_: Exception) {}
                    recognizer = createSafeSpeechRecognizer()
                    needsRecreate = false
                }
            } catch (_: Exception) {}
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    override suspend fun listen(
        timeoutMs: Long,
        onPartial: ((String) -> Unit)?,
        onReady: (() -> Unit)?,
        onRms: ((Float) -> Unit)?
    ): SpeechResult = suspendCancellableCoroutine { cont ->
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            cont.resume(SpeechResult.Error(-1, "Nhận diện giọng nói không khả dụng"))
            return@suspendCancellableCoroutine
        }
        // Tắt loa tạm thời để tránh tiếng nhạc/radio nhảy vào micro
        com.lifepro.smartvoice.audio.AudioDucker.duck(context)

        // V3.1.10: nếu warmRecognizer trước đó bind mặc định (chưa gắn ComponentName) nhưng khách vừa
        // đổi "Nhận dạng giọng nói mặc định" sang SmartVOICE, ép tạo lại ngay từ lần bấm đầu tiên.
        if (recognizer != null && boundExplicitComponent == null && shouldBypassDefaultRecognizer(context.applicationContext)) {
            needsRecreate = true
        }

        // V3.0: giữ lại SpeechRecognizer đang nóng nếu còn khỏe; chỉ hủy & tạo lại khi bị lỗi phiên trước
        if (needsRecreate) {
            try { recognizer?.destroy() } catch (_: Exception) {}
            recognizer = null
            boundExplicitComponent = null
            needsRecreate = false
        } else if (listening) {
            try { recognizer?.cancel() } catch (_: Exception) {}
        }
        lastPartialText = ""
        lastPartialAtMs = 0L
        // Dọn hẹn chốt sớm còn sót từ lần trước (nếu có)
        stableRunnable?.let { mainHandler.removeCallbacks(it) }
        stableRunnable = null
        var timedOut = false
        var extended = false
        var finished = false
        fun finishOnce(result: SpeechResult) {
            if (finished || timedOut) return
            finished = true
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            stableRunnable?.let { mainHandler.removeCallbacks(it) }
            // Phục hồi âm lượng loa
            com.lifepro.smartvoice.audio.AudioDucker.unduck(context)
            if (cont.isActive) cont.resume(result)
        }
        val runnable = Runnable {
            timedOut = true
            listening = false
            stableRunnable?.let { mainHandler.removeCallbacks(it) }
            val fallback = lastPartialText.trim()
            val result = if (fallback.isNotEmpty()) SpeechResult.Success(fallback)
                else SpeechResult.Error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, "Hết thời gian chờ", fallback)
            try { recognizer?.cancel() } catch (_: Exception) {}
            // Phục hồi âm lượng loa
            com.lifepro.smartvoice.audio.AudioDucker.unduck(context)
            if (cont.isActive) cont.resume(result)
        }
        timeoutRunnable = runnable
        fun extendDeadlineIfNeeded() {
            if (extended || timedOut || finished) return
            extended = true
            mainHandler.removeCallbacks(runnable)
            mainHandler.postDelayed(runnable, timeoutMs)
        }
        // Chốt sớm: nếu chữ dở dang đã "ổn định" (không đổi) đủ lâu thì coi như nói xong,
        // không đợi hết khoảng lặng dài của engine. Giảm 1-2s cho câu ngắn gọn.
        fun scheduleStableCheck(onStable: () -> Unit) {
            stableRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                if (finished || timedOut) return@Runnable
                val age = android.os.SystemClock.uptimeMillis() - lastPartialAtMs
                val txt = lastPartialText.trim()
                // Đủ dài + ổn định đủ ngưỡng chốt sớm mới chốt — tránh chốt khi đang nói dở
                if (txt.length >= 4 && age >= SpeechRecognizerEngine.SILENCE_COMPLETE_MS && looksComplete(txt)) {
                    try { recognizer?.stopListening() } catch (_: Exception) {}
                    // Nếu engine không trả onResults ngay, fallback sau 700ms
                    mainHandler.postDelayed({
                        if (!finished && !timedOut && lastPartialText.trim().isNotEmpty()) {
                            finishOnce(SpeechResult.Success(lastPartialText.trim()))
                            try { recognizer?.cancel() } catch (_: Exception) {}
                        }
                    }, 700)
                }
            }
            stableRunnable = r
            mainHandler.postDelayed(r, SpeechRecognizerEngine.SILENCE_COMPLETE_MS + 80)
        }
        val sr = recognizer ?: createSafeSpeechRecognizer()?.also {
            recognizer = it
        }
        if (sr == null) {
            com.lifepro.smartvoice.audio.AudioDucker.unduck(context)
            cont.resume(SpeechResult.Error(-1, "Thiết bị chưa có bộ nhận diện giọng nói Google"))
            return@suspendCancellableCoroutine
        }
        sr.setRecognitionListener(createListener(
            onReady = { try { onReady?.invoke() } catch (_: Exception) {} },
            onRms = { rms -> try { onRms?.invoke(rms) } catch (_: Exception) {} },
            onSpeechDetected = { extendDeadlineIfNeeded() },
            onPartial = { text ->
                lastPartialText = text
                lastPartialAtMs = android.os.SystemClock.uptimeMillis()
                try { onPartial?.invoke(text) } catch (_: Exception) {}
                extendDeadlineIfNeeded()
                scheduleStableCheck {}
            },
            // V2.5.2: đi qua finishOnce để luôn mở lại loa (trước đây sót unduck)
            onResult = { result -> finishOnce(result) }
        ))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SpeechRecognizerEngine.SILENCE_COMPLETE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SpeechRecognizerEngine.SILENCE_POSSIBLY_COMPLETE_MS)
        }
        listening = true
        recognizer?.startListening(intent)
        val firstDeadline = minOf(SpeechRecognizerEngine.NO_SPEECH_TIMEOUT_MS, timeoutMs)
        mainHandler.postDelayed(runnable, firstDeadline)
        cont.invokeOnCancellation {
            finished = true
            mainHandler.removeCallbacks(runnable)
            stableRunnable?.let { mainHandler.removeCallbacks(it) }
            // Phục hồi âm lượng loa khi bị hủy
            com.lifepro.smartvoice.audio.AudioDucker.unduck(context)
            cancel()
        }
    }

    /**
     * V3.1.10: Tránh lỗi tự trỏ vào stub LifeproVoiceRecognitionService (trả ERROR_CLIENT ngay sau 0.1s)
     * khi người dùng chọn Lifepro SmartVOICE làm "Nhận dạng giọng nói mặc định" trên box.
     * Lọc exported & enabled, bọc try/catch và tự fallback sang ứng viên kế tiếp nếu lỗi.
     */
    private fun createSafeSpeechRecognizer(): SpeechRecognizer? {
        val appCtx = context.applicationContext
        val defaultRec = readDefaultRecognitionService(appCtx)
        val isSelf = isSelfRecognitionService(appCtx.packageName, defaultRec)

        // V3.1.12: Khi defaultRec rỗng hoặc đã là Google (không phải stub Lifepro),
        // LUÔN xóa failedComponents và dùng createSpeechRecognizer(appCtx) mặc định của hệ thống
        // để đi qua SpeechRecognitionManagerService (tránh bị kẹt nhánh explicit ComponentName).
        if (!isSelf) {
            failedComponents.clear()
            boundExplicitComponent = null
            return try {
                SpeechRecognizer.createSpeechRecognizer(appCtx)
            } catch (_: Exception) {
                null
            }
        }

        val candidates = queryExternalRecognitionServices(appCtx)
        // Nếu vòng trước đã thử hết tất cả ứng viên ngoài, reset để cho phép thử lại thay vì kẹt vĩnh viễn
        if (selectExternalService(appCtx.packageName, candidates, failedComponents) == null && failedComponents.isNotEmpty()) {
            failedComponents.clear()
        }
        val tried = LinkedHashSet<String>(failedComponents)
        while (true) {
            val chosen = selectExternalService(appCtx.packageName, candidates, tried) ?: break
            val comp = ComponentName(chosen.packageName, chosen.className)
            val key = chosen.componentKey
            try {
                val created = SpeechRecognizer.createSpeechRecognizer(appCtx, comp)
                boundExplicitComponent = comp
                try { TriggerSignals.record("Speech", "tránh tự gọi stub -> dùng ${comp.flattenToShortString()}") } catch (_: Exception) {}
                return created
            } catch (e: Exception) {
                tried.add(key)
                failedComponents.add(key)
                try { TriggerSignals.record("Speech", "bind ${comp.flattenToShortString()} lỗi: ${e.message}") } catch (_: Exception) {}
            }
        }

        // Đang trỏ vào stub Lifepro cũ nhưng không bind được engine ngoài nào -> báo lỗi rõ ràng
        try { TriggerSignals.record("Speech", "CẢNH BÁO: chỉ có stub Lifepro cũ, máy thiếu Google Speech") } catch (_: Exception) {}
        boundExplicitComponent = null
        return null
    }

    private fun shouldBypassDefaultRecognizer(appCtx: Context): Boolean {
        val defaultRec = readDefaultRecognitionService(appCtx)
        return isSelfRecognitionService(appCtx.packageName, defaultRec)
    }

    private fun readDefaultRecognitionService(appCtx: Context): String = try {
        Settings.Secure.getString(appCtx.contentResolver, "voice_recognition_service").orEmpty().trim()
    } catch (_: Exception) { "" }

    private fun queryExternalRecognitionServices(ctx: Context): List<RecognitionServiceCandidate> {
        return try {
            ctx.packageManager.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                0
            ).mapNotNull { it.serviceInfo }.map { info ->
                RecognitionServiceCandidate(
                    packageName = info.packageName,
                    className = info.name,
                    exported = info.exported,
                    enabled = info.enabled
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun cancel() {
        if (listening) {
            listening = false
            try { recognizer?.cancel() } catch (_: Exception) {}
        }
    }

    override fun destroy() {
        listening = false
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        stableRunnable?.let { mainHandler.removeCallbacks(it) }
        stableRunnable = null
        lastPartialText = ""
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        boundExplicitComponent = null
        failedComponents.clear()
    }

    // Câu ngắn gọn đã đủ nghĩa thì cho chốt sớm, không bắt đợi thêm
    private fun looksComplete(t: String): Boolean {
        val s = t.trim().lowercase()
        if (s.length < 4) return false
        // Có động từ rõ ràng + đối tượng là đủ chốt
        val hasVerb = s.contains("mở") || s.contains("bật") || s.contains("phát") || s.contains("dẫn") ||
            s.contains("đi ") || s.contains("tìm") || s.contains("chỉ ") || s.contains("tăng") ||
            s.contains("giảm") || s.contains("sáng") || s.contains("tối") || s.contains("youtube") ||
            s.contains("maps") || s.contains("bản đồ") || s.contains("nhạc") || s.contains("video")
        // Hoặc đã đủ dài (2 từ trở lên) thì cũng cho chốt sớm — tránh kẹt với tên riêng lạ
        val wordCount = s.split(Regex("\\s+")).size
        return hasVerb || wordCount >= 4
    }

    private fun createListener(
        onReady: () -> Unit,
        onRms: (Float) -> Unit,
        onSpeechDetected: () -> Unit,
        onPartial: (String) -> Unit,
        onResult: (SpeechResult) -> Unit
    ): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                failedComponents.clear()
                // V3.0: đồng bộ ngay tiếng "típ" + đổi UI sang "Tôi nghe"
                try {
                    com.lifepro.smartvoice.audio.ReadyBeep.play(context)
                } catch (_: Exception) {}
                onReady()
            }
            override fun onBeginningOfSpeech() { onSpeechDetected() }
            override fun onRmsChanged(rmsdB: Float) { onRms(rmsdB) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onResults(results: Bundle?) {
                listening = false
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onResult(SpeechResult.Success(text))
                else {
                    val partial = lastPartialText.trim()
                    if (partial.isNotEmpty()) onResult(SpeechResult.Success(partial))
                    else onResult(SpeechResult.Error(SpeechRecognizer.ERROR_NO_MATCH, "Không nhận được giọng nói", partial))
                }
            }
            override fun onError(error: Int) {
                listening = false
                if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_SERVER) {
                    boundExplicitComponent?.let { failedComponents.add("${it.packageName}/${it.className}") }
                }
                if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_SERVER
                ) {
                    needsRecreate = true
                }
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    val partial = lastPartialText.trim()
                    if (partial.isNotEmpty()) { onResult(SpeechResult.Success(partial)); return }
                }
                val partial = lastPartialText.trim()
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
                try { TriggerSignals.record("Speech", "onError code=$error ($msg)") } catch (_: Exception) {}
                onResult(SpeechResult.Error(error, msg, partial))
            }
        }

    data class RecognitionServiceCandidate(
        val packageName: String,
        val className: String,
        val exported: Boolean,
        val enabled: Boolean
    ) {
        val componentKey: String get() = "$packageName/$className"
    }

    companion object {
        // V3.1.22: ưu tiên com.google.android.tts (dịch vụ nhẹ, kêu "tút" nhanh trên Android 12-16)
        // trước com.google.android.googlequicksearchbox (app Google nặng).
        private val PREFERRED_PACKAGES = listOf(
            "com.google.android.tts",
            "com.google.android.googlequicksearchbox"
        )
        private const val LOW_PRIORITY_PACKAGE = "com.google.android.as"

        internal fun isSelfRecognitionService(ownPackage: String, defaultService: String): Boolean {
            val trimmed = defaultService.trim()
            if (trimmed.isEmpty()) return false
            val pkg = trimmed.substringBefore('/')
            return pkg == ownPackage
        }

        internal fun selectExternalService(
            ownPackage: String,
            candidates: List<RecognitionServiceCandidate>,
            excluded: Set<String> = emptySet()
        ): RecognitionServiceCandidate? {
            val valid = candidates.filter {
                it.packageName != ownPackage && it.exported && it.enabled && it.componentKey !in excluded
            }
            if (valid.isEmpty()) return null

            PREFERRED_PACKAGES.firstNotNullOfOrNull { pkg ->
                valid.firstOrNull { it.packageName == pkg }
            }?.let { return it }

            return valid.firstOrNull { it.packageName != LOW_PRIORITY_PACKAGE } ?: valid.first()
        }
    }
}
