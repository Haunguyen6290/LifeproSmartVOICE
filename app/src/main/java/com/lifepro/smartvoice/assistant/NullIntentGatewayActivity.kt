package com.lifepro.smartvoice.assistant

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Cách A - NoDisplay gateway: hứng toàn bộ null-intent của ROM (Tucson/..)
 * bằng theme NoDisplay nên KHÔNG TẠO WINDOW -> không nháy launcher phía sau.
 * Quyết định 1/3 vs 2/3 / tự học y như MainActivity.onCreate cũ, nhưng finish() là
 * NoDisplay nên không chớp màn.
 */
class NullIntentGatewayActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // NoDisplay phải gọi super sau khi đã quyết nhưng trước setContentView (không set gì)
        super.onCreate(savedInstanceState)

        val it = intent
        val act = it?.action ?: "null"
        val cat = it?.categories?.joinToString(",") ?: "null"
        val src = it?.getStringExtra(VoiceTriggerActivity.EXTRA_SOURCE) ?: ""
        val fromNotif = it?.getBooleanExtra("from_notification", false) == true
        val isLauncher = Intent.ACTION_MAIN == act && it?.hasCategory(Intent.CATEGORY_LAUNCHER) == true
        val isNullIntent = act == "null" && cat == "null" && src.isEmpty() && !fromNotif

        // Nếu không phải null-intent mà vẫn vào đây (ví dụ cấu hình sai) -> đùn sang MainActivity
        if (!isNullIntent) {
            if (isLauncher) {
                startActivity(Intent(this, com.lifepro.smartvoice.MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN; addCategory(Intent.CATEGORY_LAUNCHER)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}
            return
        }

        val voiceOn = VoiceDispatcher.isShowing()
        val ctx = this
        try { TriggerTrace.log(ctx, mapOf("src" to "NullGateway.onCreate", "action" to "null", "category" to "null", "voiceOn" to "$voiceOn")) } catch (_: Exception) {}
        TriggerSignals.record("NullGateway", "null intent voiceOn=$voiceOn")

        val isLearning = LearnedTriggers.isLearning(ctx)
        val learnedMatch = LearnedTriggers.matches(ctx, "null", "null")
        if (isLearning) {
            val (done, msg) = LearnedTriggers.collectForLearning(ctx, mapOf("action" to "null", "category" to "null"))
            TriggerSignals.record("NullGateway", "HỌC null: $msg")
            try { android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
            if (!done) { finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return }
            try { VoiceDispatcher.request(ctx, "nullIntent-learned") } catch (_: Exception) {}
            // NoDisplay: không cần moveTaskToBack
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
        }
        if (learnedMatch) {
            if (voiceOn) {
                TriggerSignals.record("NullGateway", "đã học null bấm lần 2 -> tắt")
                try { VoiceDispatcher.dismissAll(ctx) } catch (_: Exception) {}
            } else {
                TriggerSignals.record("NullGateway", "đã học null -> gọi voice")
                try { VoiceDispatcher.request(ctx, "nullIntent-learned") } catch (_: Exception) {}
                try { LearnedTriggers.bumpHit(ctx) { it.action == "null" && it.category == "null" } } catch (_: Exception) {}
            }
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
        }
        val tucsonOn = try { runBlocking { com.lifepro.smartvoice.settings.SmartVoiceSettings(ctx).nullIntentVoiceEnabled.first() } } catch (_: Exception) { false }
        if (tucsonOn) {
            if (voiceOn) {
                TriggerSignals.record("NullGateway", "Tucson null bấm lần 2 -> tắt")
                try { VoiceDispatcher.dismissAll(ctx) } catch (_: Exception) {}
            } else {
                TriggerSignals.record("NullGateway", "Tucson null -> gọi voice (switch BẬT)")
                try { VoiceDispatcher.request(ctx, "nullIntent-tucson") } catch (_: Exception) {}
            }
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
        }
        val sampleNull = mapOf("action" to "null", "category" to "null", "broadcast" to "", "keyCode" to "-1")
        val (autoDone, autoMsg) = try { LearnedTriggers.observeAutoLearn(ctx, sampleNull) } catch (_: Exception) { Pair(false, "") }
        if (autoDone) {
            TriggerSignals.record("NullGateway", "TỰ HỌC null: $autoMsg")
            try { android.widget.Toast.makeText(ctx, autoMsg, android.widget.Toast.LENGTH_LONG).show() } catch (_: Exception) {}
            if (voiceOn) { try { VoiceDispatcher.dismissAll(ctx) } catch (_: Exception) {} }
            else { try { VoiceDispatcher.request(ctx, "nullIntent-auto") } catch (_: Exception) {} }
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
        }
        val prog = try { LearnedTriggers.autoProgress() } catch (_: Exception) { "" }
        // Cách A đã là NoDisplay không nháy — cho null 1/3 cũng mở tạm để bấm voice ra ngay,
        // không gom chung với broadcast 1/3. HOME thật vẫn được lọc bằng pending showSession ở Service.
        if (prog == "1/3 trong 25s" || prog == "2/3 trong 25s") {
            if (voiceOn) { try { VoiceDispatcher.dismissAll(ctx) } catch (_: Exception) {} }
            else { TriggerSignals.record("NullGateway", "null tự học ngầm $prog -> mở tạm"); try { VoiceDispatcher.request(ctx, "nullIntent-auto-$prog") } catch (_: Exception) {} }
            finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}; return
        }
        if (voiceOn) {
            TriggerSignals.record("NullGateway", "null bấm lần 2 -> tắt")
            try { VoiceDispatcher.dismissAll(this) } catch (_: Exception) {}
        } else {
            // Chưa đủ mẫu nhưng vẫn là null lạ — mở tạm để voice ra ngay (NoDisplay không sợ nháy)
            TriggerSignals.record("NullGateway", "null -> mở tạm (NoDisplay)")
            try { VoiceDispatcher.request(ctx, "nullIntent-auto") } catch (_: Exception) {}
        }
        finish(); try { overridePendingTransition(0, 0) } catch (_: Exception) {}
    }
}
