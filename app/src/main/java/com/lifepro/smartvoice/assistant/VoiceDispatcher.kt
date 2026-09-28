package com.lifepro.smartvoice.assistant

import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * CỬA NGÕ DUY NHẤT cho mọi tín hiệu gọi voice (1 cửa).
 * Tách cờ pending HOME/voice khỏi isShowing để không tắt oan lần đầu / sau để lâu.
 * Dedup: 1 lần bấm cứng gửi 2 tín hiệu (broadcast + showSession) cách ~100ms — tín hiệu thứ 2 là trùng, bỏ.
 */
object VoiceDispatcher {

    private const val DEBOUNCE_MS = 350L
    private const val DUPLICATE_WINDOW_MS = 500L
    @Volatile private var lastMs = 0L
    @Volatile private var lastOpenAt = 0L
    @Volatile private var lastDismissAt = 0L
    @Volatile private var pendingLauncherAssistAt = 0L

    fun hasPending(): Boolean = pendingLauncherAssistAt != 0L
    fun markLauncherAssistPending() { pendingLauncherAssistAt = SystemClock.elapsedRealtime() }
    fun consumePendingIfVoice(): Boolean {
        val at = pendingLauncherAssistAt
        if (at == 0L) return false
        if (SystemClock.elapsedRealtime() - at < 800L) { pendingLauncherAssistAt = 0L; return true }
        return false
    }
    fun clearPendingIfHome(): Boolean {
        val at = pendingLauncherAssistAt
        if (at == 0L) return false
        if (SystemClock.elapsedRealtime() - at >= 380L) { pendingLauncherAssistAt = 0L; return true }
        return false
    }

    @Synchronized
    fun request(context: Context, source: String) {
        val now = SystemClock.elapsedRealtime()

        // Đang hiện -> bấm lần 2 tắt, nhưng bỏ tín hiệu trùng của CÙNG 1 lần bấm (broadcast + showSession cách ~120ms)
        if (isShowing()) {
            if (lastOpenAt != 0L && now - lastOpenAt < DUPLICATE_WINDOW_MS) {
                TriggerSignals.record("Dispatcher", "bỏ qua trùng (vừa mở ${now - lastOpenAt}ms) source=$source")
                return
            }
            try { VoiceTriggerClock.mark(context) } catch (_: Exception) {}
            TriggerSignals.record("Dispatcher", "đang hiện -> tắt (bấm lần 2) source=$source")
            // Giữ debounce sau tắt để tín hiệu thừa của CÙNG 1 lần bấm (showSession đi sau broadcast 100ms) không mở lại ngay
            lastDismissAt = now
            lastMs = now
            lastOpenAt = 0L
            pendingLauncherAssistAt = 0L
            dismissAll(context)
            return
        }

        // Vừa tắt xong, tín hiệu thừa của cùng 1 lần bấm (showSession chậm) không được mở lại
        if (lastDismissAt != 0L && now - lastDismissAt < DUPLICATE_WINDOW_MS) {
            TriggerSignals.record("Dispatcher", "bỏ qua trùng sau tắt (${now - lastDismissAt}ms) source=$source")
            return
        }
        if (now - lastMs < DEBOUNCE_MS) {
            TriggerSignals.record("Dispatcher", "debounce bỏ qua $source (${now - lastMs}ms)")
            return
        }
        lastMs = now

        try { VoiceTriggerClock.mark(context) } catch (_: Exception) {}
        TriggerSignals.record("Dispatcher", "request source=$source")

        val ctx = context.applicationContext
        if (VoiceOverlayManager.canDrawOverlay(ctx)) {
            val ok = try { VoiceOverlayManager.show(ctx, source) } catch (e: Exception) {
                TriggerSignals.record("Dispatcher", "overlay lỗi: ${e.message}"); false
            }
            if (ok) { lastOpenAt = SystemClock.elapsedRealtime(); lastDismissAt = 0L; pendingLauncherAssistAt = 0L; return }
            TriggerSignals.record("Dispatcher", "overlay thất bại -> fallback Activity")
        } else {
            TriggerSignals.record("Dispatcher", "chưa có quyền overlay -> Activity")
        }
        VoiceVisibility.isShowing = true
        lastOpenAt = SystemClock.elapsedRealtime()
        lastDismissAt = 0L
        pendingLauncherAssistAt = 0L
        try {
            ctx.startActivity(
                Intent(ctx, VoiceTriggerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(VoiceTriggerActivity.EXTRA_SOURCE, source)
                }
            )
        } catch (e: Exception) {
            VoiceVisibility.isShowing = false
            lastOpenAt = 0L
            TriggerSignals.record("Dispatcher", "Activity fallback lỗi: ${e.message}")
        }
    }

    fun isShowing(): Boolean =
        try { VoiceOverlayManager.isOverlayShowing() || VoiceGate.isHeld || VoiceVisibility.isShowing } catch (_: Exception) { false }

    fun dismissAll(context: Context) {
        try { VoiceOverlayManager.dismiss() } catch (_: Exception) {}
        try { context.sendBroadcast(Intent(VoiceVisibility.ACTION_DISMISS_VOICE)) } catch (_: Exception) {}
        VoiceVisibility.isShowing = false
    }
}
