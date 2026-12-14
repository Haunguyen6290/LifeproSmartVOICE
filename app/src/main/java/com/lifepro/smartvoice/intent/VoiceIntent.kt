package com.lifepro.smartvoice.intent

enum class VoiceAction {
    OPEN_APP, SEARCH_YOUTUBE, SEARCH_GOOGLE, NAVIGATE, SEARCH_PLACE,
    PLAY_MEDIA, PAUSE_MEDIA, NEXT_MEDIA, PREVIOUS_MEDIA,
    VOLUME_UP, VOLUME_DOWN, VOLUME_MAX, VOLUME_MIN, MUTE,
    BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_MAX, BRIGHTNESS_MIN,
    HOME, BACK, OPEN_SETTINGS, OPEN_WIFI_SETTINGS, OPEN_BLUETOOTH_SETTINGS,
    OPEN_SOUND_SETTINGS, OPEN_DISPLAY_SETTINGS, OPEN_APP_SETTINGS, UNKNOWN
}

sealed class VoiceIntent {
    data class OpenApp(val appId: String) : VoiceIntent()
    data class SearchYoutube(val query: String, val autoPlay: Boolean = false, val appId: String? = null) : VoiceIntent()
    data class SearchGoogle(val query: String) : VoiceIntent()
    data class Navigate(val destination: String, val appId: String? = null, val origin: String? = null, val previewOnly: Boolean = false) : VoiceIntent()
    data class SearchPlace(val category: String, val location: String? = null) : VoiceIntent()
    object PlayMedia : VoiceIntent()
    object PauseMedia : VoiceIntent()
    object NextMedia : VoiceIntent()
    object PreviousMedia : VoiceIntent()
    object VolumeUp : VoiceIntent()
    object VolumeDown : VoiceIntent()
    object VolumeMax : VoiceIntent()
    object VolumeMin : VoiceIntent()
    object Mute : VoiceIntent()
    object BrightnessUp : VoiceIntent()
    object BrightnessDown : VoiceIntent()
    object BrightnessMax : VoiceIntent()
    object BrightnessMin : VoiceIntent()
    object Home : VoiceIntent()
    object Back : VoiceIntent()
    object OpenSettings : VoiceIntent()
    object OpenWifiSettings : VoiceIntent()
    object OpenBluetoothSettings : VoiceIntent()
    object OpenSoundSettings : VoiceIntent()
    object OpenDisplaySettings : VoiceIntent()
    object OpenAppSettings : VoiceIntent()
    object Unknown : VoiceIntent()
}

data class VoiceContext(
    val currentApp: String? = null,
    val currentLocation: android.location.Location? = null,
    val installedApps: List<String> = emptyList(),
    val language: String = "vi-VN",
    val networkAvailable: Boolean = true
)

data class IntentResult(
    val action: VoiceAction,
    val appId: String? = null,
    val query: String? = null,
    val destination: String? = null,
    val category: String? = null,
    val location: String? = null,
    val origin: String? = null,
    val previewOnly: Boolean = false
) {
    fun toVoiceIntent(): VoiceIntent = when (action) {
        VoiceAction.OPEN_APP -> VoiceIntent.OpenApp(appId ?: "unknown")
        VoiceAction.SEARCH_YOUTUBE -> VoiceIntent.SearchYoutube(query ?: "", previewOnly == false)
        VoiceAction.SEARCH_GOOGLE -> VoiceIntent.SearchGoogle(query ?: "")
        VoiceAction.NAVIGATE -> VoiceIntent.Navigate(destination ?: "", appId, origin, previewOnly)
        VoiceAction.SEARCH_PLACE -> VoiceIntent.SearchPlace(category ?: "", location)
        VoiceAction.PLAY_MEDIA -> VoiceIntent.PlayMedia
        VoiceAction.PAUSE_MEDIA -> VoiceIntent.PauseMedia
        VoiceAction.NEXT_MEDIA -> VoiceIntent.NextMedia
        VoiceAction.PREVIOUS_MEDIA -> VoiceIntent.PreviousMedia
        VoiceAction.VOLUME_UP -> VoiceIntent.VolumeUp
        VoiceAction.VOLUME_DOWN -> VoiceIntent.VolumeDown
        VoiceAction.VOLUME_MAX -> VoiceIntent.VolumeMax
        VoiceAction.VOLUME_MIN -> VoiceIntent.VolumeMin
        VoiceAction.MUTE -> VoiceIntent.Mute
        VoiceAction.BRIGHTNESS_UP -> VoiceIntent.BrightnessUp
        VoiceAction.BRIGHTNESS_DOWN -> VoiceIntent.BrightnessDown
        VoiceAction.BRIGHTNESS_MAX -> VoiceIntent.BrightnessMax
        VoiceAction.BRIGHTNESS_MIN -> VoiceIntent.BrightnessMin
        VoiceAction.HOME -> VoiceIntent.Home
        VoiceAction.BACK -> VoiceIntent.Back
        VoiceAction.OPEN_SETTINGS -> VoiceIntent.OpenSettings
        VoiceAction.OPEN_WIFI_SETTINGS -> VoiceIntent.OpenWifiSettings
        VoiceAction.OPEN_BLUETOOTH_SETTINGS -> VoiceIntent.OpenBluetoothSettings
        VoiceAction.OPEN_SOUND_SETTINGS -> VoiceIntent.OpenSoundSettings
        VoiceAction.OPEN_DISPLAY_SETTINGS -> VoiceIntent.OpenDisplaySettings
        VoiceAction.OPEN_APP_SETTINGS -> VoiceIntent.OpenAppSettings
        VoiceAction.UNKNOWN -> VoiceIntent.Unknown
    }
}
