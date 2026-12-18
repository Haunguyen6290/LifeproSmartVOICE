package com.lifepro.smartvoice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.lifepro.smartvoice.assistant.LearnedTriggers
import com.lifepro.smartvoice.assistant.TriggerSignals
import com.lifepro.smartvoice.assistant.VoiceDispatcher
import com.lifepro.smartvoice.telemetry.SupabaseTelemetry

/**
 * V2.5.5: MainActivity là cửa TRONG SUỐT, không có giao diện.
 * Giữ nguyên tên để box gọi đích danh MainActivity hay gọi launcher mặc định đều trúng.
 * - Phím vô-lăng (null-intent) -> gọi voice -> finish() ngay, app đang mở vẫn nằm nguyên phía dưới.
 * - Người dùng bấm icon / thông báo -> chuyển sang SettingsActivity.
 * - Lần đầu chạy: tự động gửi thông tin box lên Supabase (telemetry).
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Gửi telemetry lên Supabase (chỉ lần đầu tiên, ngầm, không hiện gì)
        try { SupabaseTelemetry.sendIfNeeded(this) } catch (_: Exception) {}
        handle(intent, "onCreate")
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handle(intent, "onNewIntent")
    }

    private fun handle(it: Intent?, from: String) {
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        val act = it?.action ?: "null"
        val cat = it?.categories?.joinToString(",") ?: "null"
        val fromNotif = it?.getBooleanExtra("from_notification", false) == true
        // Chỉ ghi để chẩn đoán: box gọi đích danh component hay gọi launcher mặc định
        try {
            TriggerSignals.record("MainActivity", "$from act=$act cat=$cat comp=${it?.component?.flattenToShortString()} flags=0x${Integer.toHexString(it?.flags ?: 0)} notif=$fromNotif")
        } catch (_: Exception) {}

        val isUserOpen = fromNotif || (Intent.ACTION_MAIN == act && it?.hasCategory(Intent.CATEGORY_LAUNCHER) == true)
        if (isUserOpen) {
            try {
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
            close(); return
        }

        // Phím vô-lăng: đang học thủ công thì gom mẫu, còn lại mở voice luôn (không tự học ngầm nữa)
        if (LearnedTriggers.isLearning(this)) {
            val (done, msg) = try {
                LearnedTriggers.collectForLearning(this, mapOf("action" to act, "category" to cat))
            } catch (_: Exception) { Pair(false, "") }
            try { TriggerSignals.record("MainActivity", "HỌC: $msg") } catch (_: Exception) {}
            try { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
            if (!done) { close(); return }
        }

        if (VoiceDispatcher.isShowing() && !com.lifepro.smartvoice.assistant.VoiceOverlayManager.isClosing()) {
            try { TriggerSignals.record("MainActivity", "voice đang hiện -> bỏ qua") } catch (_: Exception) {}
        } else {
            val source = act.takeIf { it.isNotBlank() && it != "null" }?.substringAfterLast('.') ?: "nullIntent"
            try { TriggerSignals.record("MainActivity", "phím vô-lăng ($source) -> mở voice") } catch (_: Exception) {}
            try { VoiceDispatcher.request(this, source) } catch (_: Exception) {}
        }
        close()
    }

    @Suppress("DEPRECATION")
    private fun close() {
        finish()
        try { overridePendingTransition(0, 0) } catch (_: Exception) {}
    }
}
