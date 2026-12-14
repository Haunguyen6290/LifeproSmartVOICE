package com.lifepro.smartvoice.action

import com.lifepro.smartvoice.intent.VoiceIntent

class ActionRouterImpl(
    private val appLauncher: AppLauncher,
    private val searchManager: SearchManager,
    private val navigationManager: NavigationManager,
    private val mediaController: MediaController,
    private val systemActionManager: SystemActionManager
) : ActionRouter {
    override suspend fun execute(intent: VoiceIntent): ActionResult = when (intent) {
        is VoiceIntent.OpenApp -> appLauncher.launch(intent.appId)
        is VoiceIntent.SearchYoutube -> searchManager.searchYoutube(intent.query, intent.autoPlay, intent.appId)
        is VoiceIntent.SearchGoogle -> searchManager.searchGoogle(intent.query)
        is VoiceIntent.Navigate -> navigationManager.navigateSmart(intent.destination, intent.appId, intent.origin, intent.previewOnly)
        is VoiceIntent.SearchPlace -> navigationManager.searchPlace(intent.category, intent.location, null, null)
        is VoiceIntent.PlayMedia -> mediaController.play()
        is VoiceIntent.PauseMedia -> mediaController.pause()
        is VoiceIntent.NextMedia -> mediaController.next()
        is VoiceIntent.PreviousMedia -> mediaController.previous()
        is VoiceIntent.VolumeUp -> mediaController.volumeUp()
        is VoiceIntent.VolumeDown -> mediaController.volumeDown()
        is VoiceIntent.VolumeMax -> mediaController.volumeMax()
        is VoiceIntent.VolumeMin -> mediaController.volumeMin()
        is VoiceIntent.Mute -> mediaController.mute()
        is VoiceIntent.BrightnessUp -> mediaController.brightnessUp()
        is VoiceIntent.BrightnessDown -> mediaController.brightnessDown()
        is VoiceIntent.BrightnessMax -> mediaController.brightnessMax()
        is VoiceIntent.BrightnessMin -> mediaController.brightnessMin()
        is VoiceIntent.Home -> systemActionManager.home()
        is VoiceIntent.Back -> systemActionManager.back()
        is VoiceIntent.OpenSettings -> systemActionManager.openSettings()
        is VoiceIntent.OpenWifiSettings -> systemActionManager.openWifiSettings()
        is VoiceIntent.OpenBluetoothSettings -> systemActionManager.openBluetoothSettings()
        is VoiceIntent.OpenSoundSettings -> systemActionManager.openSoundSettings()
        is VoiceIntent.OpenDisplaySettings -> systemActionManager.openDisplaySettings()
        is VoiceIntent.OpenAppSettings -> systemActionManager.openAppSettings()
        is VoiceIntent.Unknown -> ActionResult.Failure("UNKNOWN")
    }
}
