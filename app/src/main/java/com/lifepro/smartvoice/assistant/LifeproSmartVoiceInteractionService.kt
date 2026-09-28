package com.lifepro.smartvoice.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.util.Log
import com.lifepro.smartvoice.BuildConfig

class LifeproSmartVoiceInteractionService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { VoiceVisibility.init(this) } catch (_: Exception) {}
        try { VoiceGate.init(this) } catch (_: Exception) {}
        if (BuildConfig.DEBUG) Log.i("SmartVoice", "VoiceInteractionService onReady pkg=$packageName")
        try { TriggerSignals.record("Service", "onReady pkg=$packageName held=${try{AssistantRoleHelper.isAssistantDefault(this)}catch(_:Exception){false}}") } catch (_: Exception) {}
    }

    override fun showSession(args: Bundle, flags: Int) {
        try { TriggerSignals.init(this) } catch (_: Exception) {}
        try { VoiceVisibility.init(this) } catch (_: Exception) {}
        try { VoiceGate.init(this) } catch (_: Exception) {}
        val showing = VoiceVisibility.isShowing
        val gate = VoiceGate.isHeld
        val overlay = VoiceOverlayManager.isOverlayShowing()
        val cd = VoiceVisibility.isDismissCooldown()
        val hasPending = try { VoiceDispatcher.hasPending() } catch (_: Exception) { false }
        try { TriggerSignals.record("Service", "showSession flags=$flags showing=$showing gate=$gate overlay=$overlay cooldown=$cd pending=$hasPending") } catch (_: Exception) {}
        Log.i("SmartVoice", "showSession flags=$flags showing=$showing gate=$gate overlay=$overlay cd=$cd pending=$hasPending")
        val isPendingVoice = try { VoiceDispatcher.consumePendingIfVoice() } catch (_: Exception) { false }
        if (isPendingVoice) {
            try { TriggerSignals.record("Service", "showSession -> pending voice -> Dispatcher") } catch (_: Exception) {}
            VoiceDispatcher.request(this, "showSession-pending")
            return
        }
        if (overlay || showing || gate) {
            VoiceDispatcher.request(this, "showSession")
            return
        }
        if (cd) {
            val rem = VoiceVisibility.dismissCooldownRemaining()
            try { TriggerSignals.record("Service", "showSession cooldown ${rem}ms -> bỏ qua") } catch (_: Exception) {}
            return
        }
        VoiceDispatcher.request(this, "showSession")
    }
}
