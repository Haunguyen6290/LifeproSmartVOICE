package com.lifepro.smartvoice.assistant

import android.content.Context
import android.os.SystemClock

/**
 * Đồng hồ chặn ROM kéo MainActivity lên khi vừa bấm vô-lăng.
 * Lưu lastTriggerAt bằng elapsedRealtime + persist vào SharedPreferences
 * nên sống qua process death và thắng race Looper (Service chưa kịp set isShowing).
 */
object VoiceTriggerClock {
    private const val PREF = "voice_trigger_clock"
    private const val KEY = "last_trigger_elapsed"

    fun mark(context: Context) {
        val now = SystemClock.elapsedRealtime()
        try {
            context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putLong(KEY, now).apply()
        } catch (_: Exception) {}
        // Giữ bản RAM để đọc nhanh, không cần I/O
        lastRam = now
    }

    @Volatile private var lastRam: Long = 0L

    fun isRecent(context: Context, windowMs: Long = 2000L): Boolean {
        val now = SystemClock.elapsedRealtime()
        // Thử RAM trước
        if (lastRam != 0L && now - lastRam < windowMs) return true
        return try {
            val stored = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getLong(KEY, 0L)
            if (stored == 0L) false else now - stored < windowMs
        } catch (_: Exception) { false }
    }
}
