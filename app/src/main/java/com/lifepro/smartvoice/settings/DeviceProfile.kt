package com.lifepro.smartvoice.settings

data class DeviceProfile(
    val device: String = "Lifepro SmartBOX",
    val androidApi: Int = 34,
    val defaultLanguage: String = "vi-VN",
    val voiceAssistantMode: String = "VOICE_INTERACTION_SERVICE"
)
