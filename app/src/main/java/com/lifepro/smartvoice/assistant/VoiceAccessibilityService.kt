package com.lifepro.smartvoice.assistant

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Tầng 2 — Lưới phím cứng toàn cục: bắt KeyEvent trước khi ROM đẩy về launcher.
 * Học Kiki/Google: không đuổi theo broadcast từng box, mà chặn ở cửa KeyEvent hệ thống.
 * Chỉ chuyển tiếp phím voice, không nuốt phím khác.
 */
class VoiceAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.onKeyEvent(event)
        val kc = event.keyCode
        // Chỉ chặn phím voice thực sự — không nuốt DPAD_CENTER/ENTER để tránh liệt điều hướng
        // Bổ sung KEYCODE_SEARCH (một số box map voice -> SEARCH) + MEDIA_* để ăn trước Kiki
        val isVoice = kc == KeyEvent.KEYCODE_VOICE_ASSIST
                || kc == KeyEvent.KEYCODE_ASSIST
                || kc == KeyEvent.KEYCODE_SEARCH
                || kc == 219 || kc == 231 || kc in 265..267
                || kc == KeyEvent.KEYCODE_HEADSETHOOK
                || kc == KeyEvent.KEYCODE_MEDIA_PLAY
                || kc == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || kc == KeyEvent.KEYCODE_MEDIA_STOP
        if (!isVoice) return super.onKeyEvent(event)
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { TriggerSignals.record("A11y-Key", "keyCode=$kc ${KeyEvent.keyCodeToString(kc)} -> Dispatcher") } catch (_: Exception) {}
        // Nếu đang hiện thì tắt (bấm lần 2), không thì mở — dùng chung 1 cửa, không vo.
        return try {
            VoiceDispatcher.request(this, "a11y-$kc")
            true // đã xử lý, không đẩy tiếp về launcher (tránh nhảy lung tung)
        } catch (_: Exception) { super.onKeyEvent(event) }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { TriggerSignals.record("A11y", "AccessibilityService connected") } catch (_: Exception) {}
    }
}
