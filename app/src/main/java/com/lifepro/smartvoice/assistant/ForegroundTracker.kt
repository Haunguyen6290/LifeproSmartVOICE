package com.lifepro.smartvoice.assistant

import android.os.SystemClock

/**
 * V2.6.7: biết app nào đang ở trên cùng màn hình chính, nhờ sự kiện TYPE_WINDOW_STATE_CHANGED
 * mà VoiceAccessibilityService vốn đã nhận (typeAllMask). Không cần thêm quyền.
 * Bỏ qua cửa sổ của chính SmartVOICE, bàn phím và SystemUI để không ghi đè app thật phía dưới.
 */
object ForegroundTracker {

    @Volatile var topPackage: String? = null
        private set
    @Volatile var updatedAt: Long = 0L
        private set

    private val ignored = setOf("com.android.systemui", "com.lifepro.smartvoice")

    fun onWindowChanged(pkg: String?, isImeOrSystem: Boolean) {
        if (pkg.isNullOrBlank() || isImeOrSystem || pkg in ignored) return
        topPackage = pkg
        updatedAt = SystemClock.elapsedRealtime()
    }

    /** true = chắc chắn đang trên cùng; false = chắc chắn không; null = chưa biết (trợ năng chưa bật). */
    fun isOnTop(pkg: String): Boolean? {
        val top = topPackage ?: return null
        return top == pkg
    }
}
