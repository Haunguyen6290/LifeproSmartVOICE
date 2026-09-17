package com.lifepro.smartvoice.intent

enum class VoiceAction {
    OPEN_APP, SEARCH_YOUTUBE, SEARCH_GOOGLE, NAVIGATE, SEARCH_PLACE,
    PLAY_MEDIA, PAUSE_MEDIA, NEXT_MEDIA, PREVIOUS_MEDIA,
    VOLUME_UP, VOLUME_DOWN, MUTE, HOME, BACK, OPEN_SETTINGS, UNKNOWN
}

sealed class VoiceIntent {
    data class OpenApp(val appId: String) : VoiceIntent()
    data class SearchYoutube(val query: String) : VoiceIntent()
    data class SearchGoogle(val query: String) : VoiceIntent()
    data class Navigate(val destination: String, val appId: String? = null) : VoiceIntent()
    data class SearchPlace(val category: String, val location: String = "current") : VoiceIntent()
    object PlayMedia : VoiceIntent()
    object PauseMedia : VoiceIntent()
    object NextMedia : VoiceIntent()
    object PreviousMedia : VoiceIntent()
    object VolumeUp : VoiceIntent()
    object VolumeDown : VoiceIntent()
    object Mute : VoiceIntent()
    object Home : VoiceIntent()
    object Back : VoiceIntent()
    object OpenSettings : VoiceIntent()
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
    val location: String? = null
) {
    fun toVoiceIntent(): VoiceIntent = when (action) {
        VoiceAction.OPEN_APP -> VoiceIntent.OpenApp(appId ?: "unknown")
        VoiceAction.SEARCH_YOUTUBE -> VoiceIntent.SearchYoutube(query ?: "")
        VoiceAction.SEARCH_GOOGLE -> VoiceIntent.SearchGoogle(query ?: "")
        VoiceAction.NAVIGATE -> VoiceIntent.Navigate(destination ?: "", appId)
        VoiceAction.SEARCH_PLACE -> VoiceIntent.SearchPlace(category ?: "", location ?: "current")
        VoiceAction.PLAY_MEDIA -> VoiceIntent.PlayMedia
        VoiceAction.PAUSE_MEDIA -> VoiceIntent.PauseMedia
        VoiceAction.NEXT_MEDIA -> VoiceIntent.NextMedia
        VoiceAction.PREVIOUS_MEDIA -> VoiceIntent.PreviousMedia
        VoiceAction.VOLUME_UP -> VoiceIntent.VolumeUp
        VoiceAction.VOLUME_DOWN -> VoiceIntent.VolumeDown
        VoiceAction.MUTE -> VoiceIntent.Mute
        VoiceAction.HOME -> VoiceIntent.Home
        VoiceAction.BACK -> VoiceIntent.Back
        VoiceAction.OPEN_SETTINGS -> VoiceIntent.OpenSettings
        VoiceAction.UNKNOWN -> VoiceIntent.Unknown
    }
}
