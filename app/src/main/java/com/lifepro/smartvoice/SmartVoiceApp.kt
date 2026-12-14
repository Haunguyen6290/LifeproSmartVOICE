package com.lifepro.smartvoice

import android.app.Application
import com.lifepro.smartvoice.assistant.TriggerSignals
import com.lifepro.smartvoice.assistant.VoiceGate
import com.lifepro.smartvoice.assistant.VoiceVisibility

class SmartVoiceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { VoiceVisibility.init(this) } catch (_: Exception) {}
        try { VoiceGate.init(this) } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.TriggerTrace.init(this) } catch (_: Exception) {}
        // Giữ service hứng phím vô-lăng luôn sống — lần đầu / sau để lâu mà service chưa chạy
        // thì bấm lần 2 giữa chừng (trong 12s) sẽ bị nuốt vì không ai nghe broadcast để tắt
        try { com.lifepro.smartvoice.assistant.VoiceTriggerService.start(this) } catch (_: Exception) {}
        // V2.6.11: telemetry chạy ngầm ngay khi app process khởi động (kể cả service/boot),
        // không chờ kỹ thuật mở app; có mạng lại + WorkManager 6h sẽ tự gửi bù
        try { com.lifepro.smartvoice.telemetry.TelemetryScheduler.kick(this) } catch (_: Exception) {}
    }
}
