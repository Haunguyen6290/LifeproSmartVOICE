package com.lifepro.smartvoice.tts

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Đọc câu trả lời ra loa.
 *
 * Ba thứ quyết định tiếng nghe mượt hay giật trên box ô tô, đều xử lý ở đây:
 *
 * 1. XIN QUYỀN ƯU TIÊN LOA (audio focus). Không xin thì nhạc/radio đang phát vẫn giữ nguyên
 *    âm lượng, tiếng trợ lý chen vào giữa — khách nghe thành giật cục, chữ được chữ mất.
 *    Xin kiểu TRANSIENT_MAY_DUCK để box tự hạ nhạc trong lúc trợ lý nói rồi trả lại như cũ,
 *    thay vì tắt hẳn nhạc của khách.
 *
 * 2. KHAI ĐÚNG LOẠI ÂM THANH (AudioAttributes USAGE_ASSISTANT). Không khai thì tiếng đi ra
 *    luồng nhạc thường; nhiều box ô tô chạy hiệu ứng âm thanh (DSP) trên luồng nhạc nên
 *    giọng nói bị bóp méo, nghe rề rề nặng tiếng.
 *
 * 3. DÙNG LẠI MỘT BỘ ĐỌC DUY NHẤT cho cả app (xem [Shared]). Mỗi lần tạo TextToSpeech mới,
 *    máy phải kết nối lại engine mất vài trăm ms tới hơn một giây. Trước đây mỗi lần bấm gọi
 *    trợ lý lại tạo mới một bộ rồi đóng luôn khi tắt lớp nổi, nên câu trả lời nào cũng vào
 *    chậm và hay mất mấy chữ đầu.
 */
class TtsManager(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    var isEnabled: Boolean = true
    var voiceMissing: Boolean = false
        private set
    var currentVoiceLabel: String = ""
        private set

    /**
     * gender: "female" (mặc định Nữ) hoặc "male"
     */
    fun init(gender: String = "female", onReady: ((Boolean) -> Unit)? = null) {
        Shared.acquire(context) { engine, ok ->
            tts = engine
            if (ok && engine != null) {
                applyAudioAttributes(engine)
                Shared.ensureListener(engine)
                applyVoice(gender)
            } else {
                ready = false
            }
            onReady?.invoke(ready)
        }
    }

    /**
     * Khai với hệ thống rằng đây là tiếng trợ lý, không phải nhạc — để box route đúng đường
     * ra loa và không áp hiệu ứng của luồng nhạc lên giọng nói.
     */
    private fun applyAudioAttributes(engine: TextToSpeech) {
        try {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        } catch (_: Exception) {}
    }

    fun applyVoice(gender: String) {
        val t = tts ?: return
        val preferFemale = gender == "female"
        // Thử chọn voice vi-VN có sẵn trong engine
        val voices: Set<Voice> = try { t.voices ?: emptySet() } catch (_: Exception) { emptySet() }
        val viVoices = voices.filter { it.locale.language == "vi" || it.locale == Locale("vi", "VN") }
        val chosen = pickVoice(viVoices, preferFemale)
        if (chosen != null) {
            try { t.voice = chosen } catch (_: Exception) {}
            t.language = chosen.locale
            applyRateAndPitch(t, preferFemale)
            currentVoiceLabel = voiceDisplayName(chosen)
            voiceMissing = false
            ready = true
        } else {
            // Không có voice vi-VN trong engine -> thử setLanguage vi-VN (có thể trigger tải)
            val res = t.setLanguage(Locale("vi", "VN"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                voiceMissing = true
                ready = false
                currentVoiceLabel = "Chưa có giọng tiếng Việt"
            } else {
                applyRateAndPitch(t, preferFemale)
                currentVoiceLabel = if (preferFemale) "Nữ (vi-VN)" else "Nam (vi-VN)"
                voiceMissing = false
                ready = true
            }
        }
    }

    /**
     * Nhanh hơn mặc định một nhịp (1.08): câu trả lời của trợ lý đều ngắn, đọc đúng tốc độ
     * 1.0 nghe rề rà khi đang lái. Không đẩy cao hơn vì giọng vi-VN trên box hay bị nhòe chữ.
     */
    private fun applyRateAndPitch(t: TextToSpeech, preferFemale: Boolean) {
        t.setSpeechRate(1.08f)
        t.setPitch(if (preferFemale) 1.05f else 0.92f)
    }

    private fun pickVoice(candidates: List<Voice>, preferFemale: Boolean): Voice? {
        if (candidates.isEmpty()) return null
        // Ưu tiên theo chuẩn Voice: nhiều engine để quality/features/gender trong Voice
        // thay vì tên. Thử theo quality/features trước, rồi mới dò tên như fallback cho OEM cũ.
        val byQuality = candidates.sortedByDescending { try { it.quality } catch (_: Exception) { 0 } }
        // Voice có feature "female"/"male" hoặc networkRequirement thấp là voice offline tốt
        fun hasGenderFeature(v: Voice, gender: String): Boolean {
            return try { v.features?.any { f -> f.contains(gender, true) } == true } catch (_: Exception) { false }
        }
        val genderStr = if (preferFemale) "female" else "male"
        val oppositeGender = if (preferFemale) "male" else "female"
        byQuality.firstOrNull { hasGenderFeature(it, genderStr) }?.let { return it }
        // Fallback cũ: dò tên chứa female/male hoặc vi-vn-x-*
        val femaleHints = listOf("female", "nữ", "vie", "vi-vn-x-vie")
        val maleHints = listOf("male", "nam")
        val hints = if (preferFemale) femaleHints else maleHints
        val oppositeHints = if (preferFemale) maleHints else femaleHints
        pickByHints(candidates, hints)?.let { return it }
        val anyVi = candidates.filterNot { v -> oppositeHints.any { h -> v.name.contains(h, true) } || hasGenderFeature(v, oppositeGender) }
        if (anyVi.isNotEmpty()) return anyVi.first()
        return candidates.firstOrNull()
    }

    private fun pickByHints(candidates: List<Voice>, hints: List<String>): Voice? {
        for (h in hints) {
            candidates.firstOrNull { it.name.contains(h, true) }?.let { return it }
        }
        return null
    }

    private fun voiceDisplayName(v: Voice): String {
        val gender = if (v.name.contains("female", true) || v.name.contains("nữ", true)) "Nữ" else if (v.name.contains("male", true)) "Nam" else ""
        return if (gender.isNotEmpty()) "$gender — ${v.name}" else v.name
    }

    fun getAvailableViVoices(): List<Voice> {
        val t = tts ?: return emptyList()
        return try { t.voices?.filter { it.locale.language == "vi" }?.sortedBy { it.name } ?: emptyList() } catch (_: Exception) { emptyList() }
    }

    fun openTtsSettingsIntent(): Intent {
        // Mở màn hình TTS hệ thống để cài/thêm giọng
        return try {
            Intent("com.android.settings.TTS_SETTINGS").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        } catch (_: Exception) {
            Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
    }

    fun openInstallVoiceIntent(): Intent =
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    fun speak(text: String) {
        if (!isEnabled || text.isBlank()) return
        val t = tts ?: return
        // Xin ưu tiên loa TRƯỚC khi đọc — nhả lại do listener chung ở Shared ngay khi đọc xong.
        Shared.requestFocus(context)
        try {
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        } catch (_: Exception) {
            Shared.abandonFocus()
        }
    }

    fun isReady(): Boolean = ready

    /**
     * Chỉ dừng câu đang đọc và nhả loa — KHÔNG đóng engine, vì engine là của chung cả app
     * (xem [Shared]). Đóng ở đây thì lần gọi trợ lý sau lại phải chờ kết nối lại từ đầu,
     * đúng cái chậm mà bản này đang sửa.
     */
    fun shutdown() {
        ready = false
        try { tts?.stop() } catch (_: Exception) {}
        Shared.abandonFocus()
        tts = null
    }

    companion object {
        private const val UTTERANCE_ID = "smartvoice"
    }

    /**
     * Bộ đọc dùng chung cho cả app, kết nối một lần rồi giữ luôn.
     *
     * Vì sao giữ ở tầm process chứ không theo từng màn hình: lớp nổi giọng nói bị tạo/huỷ
     * liên tục (mỗi lần bấm gọi trợ lý là một lần), mà kết nối tới engine đọc là việc tốn
     * thời gian nhất trong cả luồng. Giữ lại thì từ lần thứ hai trở đi câu trả lời phát ra
     * gần như tức thì.
     *
     * C2 fix: UtteranceProgressListener và AudioFocus đều giữ ở Shared (1 lần duy nhất trên
     * engine chung), không để mỗi TtsManager tự setOnUtteranceProgressListener ghi đè nhau.
     */
    private object Shared {

        private var engine: TextToSpeech? = null
        private var ready = false
        private var connecting = false
        private val waiters = mutableListOf<(Boolean) -> Unit>()

        // Audio focus chung
        private var appContext: Context? = null
        private var holdingFocus = false
        private var focusRequest: AudioFocusRequest? = null
        private var listenerAttached = false

        fun isEngineAlive(): Boolean = synchronized(this) { ready && engine != null }

        fun release() {
            val toClose = synchronized(this) {
                val e = engine
                engine = null
                ready = false
                connecting = false
                listenerAttached = false
                waiters.clear()
                e
            }
            abandonFocus()
            try { toClose?.shutdown() } catch (_: Exception) {}
        }

        fun acquire(context: Context, onReady: (TextToSpeech?, Boolean) -> Unit) {
            synchronized(this) { if (appContext == null) appContext = context.applicationContext }
            val existing = synchronized(this) {
                if (ready && engine != null) engine
                else {
                    waiters += { ok -> onReady(engine, ok) }
                    if (!connecting) { connecting = true; null } else return
                }
            }
            if (existing != null) { onReady(existing, true); return }
            val created = try {
                TextToSpeech(context.applicationContext) { status -> onEngineStatus(status) }
            } catch (_: Exception) { null }
            synchronized(this) { engine = created }
            if (created == null) onEngineStatus(TextToSpeech.ERROR)
        }

        fun ensureListener(engine: TextToSpeech) {
            synchronized(this) { if (listenerAttached) return; listenerAttached = true }
            try {
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { abandonFocus() }
                    @Deprecated("Bản cũ của Android gọi hàm này", ReplaceWith("onError(utteranceId, errorCode)"))
                    override fun onError(utteranceId: String?) { abandonFocus() }
                    override fun onError(utteranceId: String?, errorCode: Int) { abandonFocus() }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) { abandonFocus() }
                })
            } catch (_: Exception) { synchronized(this) { listenerAttached = false } }
        }

        fun requestFocus(context: Context) {
            synchronized(this) { if (holdingFocus) return; holdingFocus = true }
            try {
                val ctx = appContext ?: context.applicationContext
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val req = synchronized(this) {
                        focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            .setWillPauseWhenDucked(false)
                            .build()
                            .also { focusRequest = it }
                    }
                    am.requestAudioFocus(req)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                }
            } catch (_: Exception) {}
        }

        fun abandonFocus() {
            val shouldAbandon = synchronized(this) {
                if (!holdingFocus) false else { holdingFocus = false; true }
            }
            if (!shouldAbandon) return
            try {
                val ctx = appContext ?: return
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val req = synchronized(this) { focusRequest }
                    if (req != null) am.abandonAudioFocusRequest(req) else {
                        @Suppress("DEPRECATION") am.abandonAudioFocus(null)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(null)
                }
            } catch (_: Exception) {}
        }

        private fun onEngineStatus(status: Int) {
            val ok = status == TextToSpeech.SUCCESS
            if (!ok) {
                synchronized(this) { engine = null }
            }
            val toNotify = synchronized(this) {
                ready = ok
                connecting = false
                val list = waiters.toList()
                waiters.clear()
                list
            }
            toNotify.forEach { it(ok) }
        }
    }
}
