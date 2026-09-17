package com.lifepro.smartvoice.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "smartvoice")

class SmartVoiceSettings(private val context: Context) {

    companion object {
        val KEY_DEFAULT_NAV_APP = stringPreferencesKey("default_nav_app")
        val KEY_TTS_ENABLED = booleanPreferencesKey("tts_enabled")
    }

    val defaultNavApp: Flow<String> = context.dataStore.data.map { it[KEY_DEFAULT_NAV_APP] ?: "googleMaps" }
    val ttsEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_TTS_ENABLED] ?: true }

    suspend fun setDefaultNavApp(appId: String) { context.dataStore.edit { it[KEY_DEFAULT_NAV_APP] = appId } }
    suspend fun setTtsEnabled(enabled: Boolean) { context.dataStore.edit { it[KEY_TTS_ENABLED] = enabled } }
}
