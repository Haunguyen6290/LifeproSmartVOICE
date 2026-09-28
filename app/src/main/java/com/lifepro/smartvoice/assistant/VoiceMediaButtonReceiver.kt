package com.lifepro.smartvoice.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Tầng 2b — MediaButton: bắt MEDIA/VOICE qua headset hook khi AccessibilityService
 * chưa được bật. Nhiều box gửi phím vô-lăng dưới dạng MEDIA_BUTTON.
 */
class VoiceMediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Intent.ACTION_MEDIA_BUTTON != intent.action) return
        val event = intent.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (event.action != android.view.KeyEvent.ACTION_DOWN) return
        val kc = event.keyCode
        val isVoice = kc == android.view.KeyEvent.KEYCODE_VOICE_ASSIST
                || kc == android.view.KeyEvent.KEYCODE_ASSIST
                || kc == 219 || kc == 231 || kc in 265..267
                || kc == android.view.KeyEvent.KEYCODE_HEADSETHOOK
                || kc == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || kc == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || kc == android.view.KeyEvent.KEYCODE_CALL
        if (!isVoice) return
        try { TriggerSignals.init(context) } catch (_: Exception) {}
        try { TriggerSignals.record("MediaButton", "keyCode=$kc -> Dispatcher") } catch (_: Exception) {}
        try { VoiceDispatcher.request(context, "media-$kc") } catch (_: Exception) {}
        // Không abort — để hệ thống không báo lỗi
    }
}
