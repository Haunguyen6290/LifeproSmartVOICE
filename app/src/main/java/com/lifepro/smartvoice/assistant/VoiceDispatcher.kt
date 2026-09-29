package com.lifepro.smartvoice.assistant

import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * V2 — BỘ ĐIỀU KHIỂN TRUNG TÂM (1 cửa, kiểu KIKI).
 * Quy tắc: bấm voice chỉ để MỞ. Đang có phiên thì bỏ qua (không bao giờ bấm lần 2 để tắt).
 * Riêng khi phiên đang báo lỗi/đang đóng thì bấm lại = nghe lại từ đầu.
 * Tắt voice chỉ do: tự đóng sau khi làm xong, Home, Back, chạm ra ngoài.
 */
object VoiceDispatcher {

    private const val DEBOUNCE_MS = 800L
    @Volatile private var lastMs = 0L
    @Volatile private var pendingLauncherAssistAt = 0L

    // Giữ API cũ cho VoiceTriggerService phân biệt HOME/voice trên box dùng chung broadcast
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
        pendingLauncherAssistAt = 0L
        if (now - lastMs < DEBOUNCE_MS) {
            TriggerSignals.record("Dispatcher", "chống bấm dồn (${now - lastMs}ms) bỏ qua $source")
            return
        }
        lastMs = now

        if (isShowing()) {
            if (VoiceOverlayManager.isClosing()) {
                TriggerSignals.record("Dispatcher", "đang báo lỗi/đóng -> nghe lại từ đầu ($source)")
                VoiceOverlayManager.dismiss()
            } else {
                TriggerSignals.record("Dispatcher", "đang nghe/xử lý -> bỏ qua, KHÔNG tắt ($source)")
                return
            }
        }

        try { VoiceTriggerClock.mark(context) } catch (_: Exception) {}
        TriggerSignals.record("Dispatcher", "mở voice source=$source")

        val ctx = context.applicationContext
        if (VoiceOverlayManager.canDrawOverlay(ctx)) {
            val ok = try { VoiceOverlayManager.show(ctx, source) } catch (e: Exception) {
                TriggerSignals.record("Dispatcher", "overlay lỗi: ${e.message}"); false
            }
            if (ok) return
            TriggerSignals.record("Dispatcher", "overlay thất bại -> dùng màn trong suốt")
        } else {
            TriggerSignals.record("Dispatcher", "chưa có quyền overlay -> dùng màn trong suốt")
        }
        try {
            ctx.startActivity(
                Intent(ctx, VoiceTriggerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(VoiceTriggerActivity.EXTRA_SOURCE, source)
                }
            )
        } catch (e: Exception) {
            TriggerSignals.record("Dispatcher", "mở màn trong suốt lỗi: ${e.message}")
        }
    }

    fun isShowing(): Boolean =
        try { VoiceOverlayManager.isOverlayShowing() } catch (_: Exception) { false }

    /** Chỉ dùng cho Home/Back/tự đóng — không bao giờ gọi khi bấm nút voice. */
    fun dismissAll(context: Context) {
        try { VoiceOverlayManager.dismiss() } catch (_: Exception) {}
        try { context.sendBroadcast(Intent("com.lifepro.smartvoice.DISMISS_VOICE").setPackage(context.packageName)) } catch (_: Exception) {}
    }
}
