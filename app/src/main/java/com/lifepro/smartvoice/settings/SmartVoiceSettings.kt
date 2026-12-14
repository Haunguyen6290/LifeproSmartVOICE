package com.lifepro.smartvoice.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val Context.dataStore by preferencesDataStore(name = "smartvoice")

class SmartVoiceSettings(private val context: Context) {

    companion object {
        val KEY_DEFAULT_NAV_APP = stringPreferencesKey("default_nav_app")
        val KEY_DEFAULT_MUSIC_APP = stringPreferencesKey("default_music_app") // "youtube" | "mvtube"
        val KEY_TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val KEY_TTS_VOICE = stringPreferencesKey("tts_voice") // "female" | "male"
        val KEY_FLOATING_ENABLED = booleanPreferencesKey("floating_enabled")
        val KEY_PLACE_CATEGORIES_JSON = stringPreferencesKey("place_categories_json")
        val KEY_ASSISTANT_BANNER_DISMISSED = booleanPreferencesKey("assistant_banner_dismissed")
        val KEY_NULL_INTENT_VOICE_ENABLED = booleanPreferencesKey("null_intent_voice_enabled")
    }

    val defaultNavApp: Flow<String> = context.dataStore.data.map { it[KEY_DEFAULT_NAV_APP] ?: "googleMaps" }
    /** App phát nhạc/video mặc định khi không nêu tên app ("mở nhạc Sơn Tùng"): youtube hoặc mvtube. */
    val defaultMusicApp: Flow<String> = context.dataStore.data.map { it[KEY_DEFAULT_MUSIC_APP] ?: "youtube" }
    val ttsEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_TTS_ENABLED] ?: true }
    val ttsVoice: Flow<String> = context.dataStore.data.map { it[KEY_TTS_VOICE] ?: "female" }
    /** Nút nổi trên màn hình — dự phòng khi phím vô-lăng không gửi tín hiệu chuẩn. */
    val floatingEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_FLOATING_ENABLED] ?: true }
    val placeCategoriesJson: Flow<String?> = context.dataStore.data.map { it[KEY_PLACE_CATEGORIES_JSON] }
    /** Người dùng đã bấm Để sau ở banner trợ lý thì không hỏi dồn. */
    val assistantBannerDismissed: Flow<Boolean> = context.dataStore.data.map { it[KEY_ASSISTANT_BANNER_DISMISSED] ?: false }
    /** Tucson: phím vô-lăng bắn thẳng về launcher (action=null, category=null) — bật thì dùng làm tín hiệu gọi voice. TẮT mặc định để không đụng Xpander. */
    val nullIntentVoiceEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_NULL_INTENT_VOICE_ENABLED] ?: false }

    suspend fun setDefaultNavApp(appId: String) { context.dataStore.edit { it[KEY_DEFAULT_NAV_APP] = appId } }
    suspend fun setDefaultMusicApp(appId: String) { context.dataStore.edit { it[KEY_DEFAULT_MUSIC_APP] = appId } }
    suspend fun setTtsEnabled(enabled: Boolean) { context.dataStore.edit { it[KEY_TTS_ENABLED] = enabled } }
    suspend fun setTtsVoice(voice: String) { context.dataStore.edit { it[KEY_TTS_VOICE] = voice } }
    suspend fun setFloatingEnabled(enabled: Boolean) { context.dataStore.edit { it[KEY_FLOATING_ENABLED] = enabled } }
    suspend fun setPlaceCategoriesJson(json: String?) {
        context.dataStore.edit { if (json == null) it.remove(KEY_PLACE_CATEGORIES_JSON) else it[KEY_PLACE_CATEGORIES_JSON] = json }
    }
    suspend fun setAssistantBannerDismissed(v: Boolean) { context.dataStore.edit { it[KEY_ASSISTANT_BANNER_DISMISSED] = v } }
    suspend fun setNullIntentVoiceEnabled(v: Boolean) { context.dataStore.edit { it[KEY_NULL_INTENT_VOICE_ENABLED] = v } }

    /** Đọc đồng bộ mặc định dẫn đường — NavigationManager cần ngay khi nhận lệnh voice. */
    fun defaultNavAppBlocking(): String = try {
        runBlocking { defaultNavApp.first() }
    } catch (_: Exception) { "googleMaps" }

    /** Đọc đồng bộ cho Service/Receiver (không có coroutine scope sẵn). */
    @Deprecated("Tránh gọi trên main thread — gây ANR. Dùng Flow + coroutine thay thế.")
    fun floatingEnabledBlocking(): Boolean = try {
        runBlocking { floatingEnabled.first() }
    } catch (_: Exception) { true }

    @Deprecated("Tránh gọi trên main thread — gây ANR. Dùng Flow + coroutine thay thế.")
    fun placeCategoriesJsonBlocking(): String? = try {
        runBlocking { placeCategoriesJson.first() }
    } catch (_: Exception) { null }
}
