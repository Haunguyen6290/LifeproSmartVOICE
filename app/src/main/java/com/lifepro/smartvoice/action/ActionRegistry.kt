package com.lifepro.smartvoice.action

import com.lifepro.smartvoice.intent.VoiceAction

object ActionRegistry {
    val allowed: Set<VoiceAction> = setOf(
        VoiceAction.OPEN_APP, VoiceAction.SEARCH_YOUTUBE, VoiceAction.SEARCH_GOOGLE,
        VoiceAction.NAVIGATE, VoiceAction.SEARCH_PLACE,
        VoiceAction.PLAY_MEDIA, VoiceAction.PAUSE_MEDIA, VoiceAction.NEXT_MEDIA, VoiceAction.PREVIOUS_MEDIA,
        VoiceAction.VOLUME_UP, VoiceAction.VOLUME_DOWN, VoiceAction.VOLUME_MAX, VoiceAction.VOLUME_MIN, VoiceAction.MUTE,
        VoiceAction.BRIGHTNESS_UP, VoiceAction.BRIGHTNESS_DOWN, VoiceAction.BRIGHTNESS_MAX, VoiceAction.BRIGHTNESS_MIN,
        VoiceAction.HOME, VoiceAction.BACK, VoiceAction.OPEN_SETTINGS,
        VoiceAction.OPEN_WIFI_SETTINGS, VoiceAction.OPEN_BLUETOOTH_SETTINGS,
        VoiceAction.OPEN_SOUND_SETTINGS, VoiceAction.OPEN_DISPLAY_SETTINGS, VoiceAction.OPEN_APP_SETTINGS,
        VoiceAction.UNKNOWN
    )
    fun isAllowed(action: VoiceAction): Boolean = action in allowed
}
