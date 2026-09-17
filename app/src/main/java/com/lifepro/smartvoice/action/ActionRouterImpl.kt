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
        is VoiceIntent.SearchYoutube -> searchManager.searchYoutube(intent.query)
        is VoiceIntent.SearchGoogle -> searchManager.searchGoogle(intent.query)
        is VoiceIntent.Navigate -> navigationManager.navigate(intent.destination, intent.appId)
        is VoiceIntent.SearchPlace -> navigationManager.searchPlace(intent.category, null, null)
        is VoiceIntent.PlayMedia -> mediaController.play()
        is VoiceIntent.PauseMedia -> mediaController.pause()
        is VoiceIntent.NextMedia -> mediaController.next()
        is VoiceIntent.PreviousMedia -> mediaController.previous()
        is VoiceIntent.VolumeUp -> mediaController.volumeUp()
        is VoiceIntent.VolumeDown -> mediaController.volumeDown()
        is VoiceIntent.Mute -> mediaController.mute()
        is VoiceIntent.Home -> systemActionManager.home()
        is VoiceIntent.Back -> systemActionManager.back()
        is VoiceIntent.OpenSettings -> systemActionManager.openSettings()
        is VoiceIntent.Unknown -> ActionResult.Failure("UNKNOWN")
    }
}
