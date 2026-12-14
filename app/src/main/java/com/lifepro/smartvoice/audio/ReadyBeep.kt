package com.lifepro.smartvoice.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Phát âm "típ" ngắn báo hiệu micro đã sẵn sàng nghe.
 *
 * Giải quyết vấn đề: người dùng bấm voice và nói ngay trong 0,2 giây,
 * nhưng SpeechRecognizer cần 300-800ms để khởi động → miss 1-2 từ đầu.
 *
 * Giải pháp: phát âm "típ" khi onReadyForSpeech() → người dùng NGHE thấy
 * → biết giờ mới nói được → không bị mất từ đầu.
 */
object ReadyBeep {

    private const val BEEP_DURATION_MS = 80
    private const val BEEP_TONE = ToneGenerator.TONE_PROP_BEEP  // Âm "típ" ngắn, tần số ~800Hz

    @Volatile private var lastBeepAt = 0L
    private const val MIN_INTERVAL_MS = 200L  // Chống phát dồn

    /**
     * Phát âm "típ" ngắn qua loa xe, báo hiệu micro đã sẵn sàng.
     *
     * Gọi trong callback onReadyForSpeech() của SpeechRecognizer.
     * Âm thanh đi qua STREAM_NOTIFICATION để không bị nhạc/radio che.
     */
    fun play(context: Context) {
        val now = System.currentTimeMillis()
        // Chống phát dồn nếu onReadyForSpeech bị gọi nhiều lần (bug engine)
        if (now - lastBeepAt < MIN_INTERVAL_MS) return
        lastBeepAt = now

        try {
            // Dùng ToneGenerator thay vì MediaPlayer → phát tức thì, không cần load file
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)  // Volume 80/100
            toneGen.startTone(BEEP_TONE, BEEP_DURATION_MS)

            // Dọn sau khi phát xong
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try { toneGen.release() } catch (_: Exception) {}
            }, BEEP_DURATION_MS + 50L)
        } catch (_: Exception) {
            // Nếu ToneGenerator lỗi (hiếm), thử AudioManager.playSoundEffect
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.5f)
            } catch (_: Exception) {}
        }
    }

    /**
     * Phiên bản dùng âm thanh tùy chỉnh từ raw resource (nếu cần).
     * Hiện tại chưa dùng vì ToneGenerator đủ nhẹ và nhanh.
     */
    @Suppress("unused")
    fun playFromResource(context: Context, rawResId: Int) {
        try {
            val mp = android.media.MediaPlayer.create(
                context,
                rawResId,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                1  // Audio session ID
            )
            mp?.setOnCompletionListener { it.release() }
            mp?.start()
        } catch (_: Exception) {}
    }
}
