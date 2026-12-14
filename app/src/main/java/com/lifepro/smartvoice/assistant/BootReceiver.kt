package com.lifepro.smartvoice.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Tự khởi động lại service hứng tín hiệu sau khi box khởi động lại (rút điện, restart...). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            VoiceTriggerService.start(context)
            // V2.6.11: boot xong là gửi telemetry ngầm luôn, không chờ mở app
            try { com.lifepro.smartvoice.telemetry.TelemetryScheduler.kick(context) } catch (_: Exception) {}
        }
    }
}
