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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // V2.6.7: theo dõi app trên cùng để NavigationManager biết Maps đang nổi hay đang chìm dưới app khác
            try {
                // Chỉ tính màn hình chính, bỏ widget chạy trên màn ảo (Android 11+ mới có displayId)
                if (android.os.Build.VERSION.SDK_INT >= 30 && event.displayId != android.view.Display.DEFAULT_DISPLAY) return
                val cls = event.className?.toString() ?: ""
                val isIme = cls.contains("InputMethod", true) || cls.contains("Keyboard", true)
                ForegroundTracker.onWindowChanged(event.packageName?.toString(), isIme)
            } catch (_: Exception) {}
        }
        // Tự động thao tác Vietmap Live CHỈ khi đang có lệnh dẫn đường chờ xử lý (bình thường thoát ngay)
        if (VietmapAutomator.isActive() &&
            (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ) {
            try { VietmapAutomator.onAccessibilityEvent(this, event) } catch (_: Exception) {}
        }
    }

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
        // V2: chỉ mở; đang nghe thì Dispatcher bỏ qua — dùng chung 1 cửa, không vo.
        return try {
            VoiceDispatcher.request(this, "a11y-$kc")
            true // đã xử lý, không đẩy tiếp về launcher (tránh nhảy lung tung)
        } catch (_: Exception) { super.onKeyEvent(event) }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        VietmapAutomator.attachService(this)
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { TriggerSignals.record("A11y", "AccessibilityService connected") } catch (_: Exception) {}
    }

    override fun onDestroy() {
        VietmapAutomator.detachService()
        super.onDestroy()
    }
}
