package com.lifepro.smartvoice.audio

import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Tắt loa xe tạm thời khi nghe giọng nói để tránh tiếng nhạc/radio nhảy vào micro.
 *
 * Vấn đề V2.2: Loa xe đang phát nhạc → tiếng nhạc nhảy vào micro → hệ thống tưởng
 * "đang nói" → phải chờ 15 giây mới tắt.
 *
 * Giải pháp V2.3: Giảm âm lượng STREAM_MUSIC xuống 0 khi bắt đầu nghe, phục hồi
 * sau khi xong. Người dùng thấy: bấm nút → nhạc tắt 1-2 giây → nói → nhạc bật lại.
 */
object AudioDucker {
    private const val TAG = "AudioDucker"

    // Lưu âm lượng cũ để phục hồi
    private var previousMusicVolume: Int? = null
    private var isDucked = false

    /**
     * Giảm âm lượng loa xuống 0 (tắt nhạc/radio tạm thời).
     * Gọi khi bắt đầu nghe giọng nói.
     */
    fun duck(context: Context) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager == null) {
                Log.w(TAG, "AudioManager null, không thể duck")
                return
            }

            // Lưu âm lượng hiện tại
            if (!isDucked) {
                previousMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                Log.d(TAG, "Duck: lưu âm lượng cũ = $previousMusicVolume")
            }

            // Tắt loa (set volume = 0)
            audioManager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                0,
                0 // Không hiển thị UI volume
            )
            isDucked = true
            Log.d(TAG, "Duck: đã tắt loa (STREAM_MUSIC = 0)")

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi duck audio", e)
        }
    }

    /**
     * Phục hồi âm lượng loa về trạng thái ban đầu.
     * Gọi khi kết thúc nghe (thành công, timeout, hoặc cancel).
     */
    fun unduck(context: Context) {
        try {
            if (!isDucked) {
                Log.d(TAG, "Unduck: chưa duck, bỏ qua")
                return
            }

            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager == null) {
                Log.w(TAG, "AudioManager null, không thể unduck")
                return
            }

            val prev = previousMusicVolume
            if (prev != null) {
                // Phục hồi âm lượng cũ
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    prev,
                    0 // Không hiển thị UI volume
                )
                Log.d(TAG, "Unduck: phục hồi âm lượng = $prev")
            } else {
                Log.w(TAG, "Unduck: không có âm lượng cũ để phục hồi")
            }

            isDucked = false
            previousMusicVolume = null

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi unduck audio", e)
        }
    }
}
