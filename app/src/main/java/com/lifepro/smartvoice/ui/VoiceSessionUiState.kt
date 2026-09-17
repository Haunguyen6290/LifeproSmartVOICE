package com.lifepro.smartvoice.ui

sealed class VoiceSessionUiState {
    object Idle : VoiceSessionUiState()
    data class Listening(val partialText: String = "") : VoiceSessionUiState()
    object Processing : VoiceSessionUiState()
    data class Error(val message: String) : VoiceSessionUiState()
    object Success : VoiceSessionUiState()
}
