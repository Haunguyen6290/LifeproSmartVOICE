package com.lifepro.smartvoice.action

import com.lifepro.smartvoice.intent.VoiceAction

object ActionRegistry {
    val allowed: Set<VoiceAction> = setOf(
        VoiceAction.OPEN_APP, VoiceAction.SEARCH_YOUTUBE, VoiceAction.SEARCH_GOOGLE,
        VoiceAction.NAVIGATE, VoiceAction.SEARCH_PLACE,
        VoiceAction.PLAY_MEDIA, VoiceAction.PAUSE_MEDIA, VoiceAction.NEXT_MEDIA, VoiceAction.PREVIOUS_MEDIA,
        VoiceAction.VOLUME_UP, VoiceAction.VOLUME_DOWN, VoiceAction.MUTE,
        VoiceAction.HOME, VoiceAction.BACK, VoiceAction.OPEN_SETTINGS, VoiceAction.UNKNOWN
    )
    fun isAllowed(action: VoiceAction): Boolean = action in allowed
}
