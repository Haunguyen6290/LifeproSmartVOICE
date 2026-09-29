package com.lifepro.smartvoice.ai.providers

import com.lifepro.smartvoice.action.ActionRegistry
import com.lifepro.smartvoice.intent.AiEngine
import com.lifepro.smartvoice.intent.IntentResult
import com.lifepro.smartvoice.intent.VoiceAction
import com.lifepro.smartvoice.intent.VoiceContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GeminiProvider(
    private val apiKey: String,
    private val model: String = "gemini-2.5-flash"
) : AiEngine {

    override suspend fun understand(text: String, context: VoiceContext): IntentResult =
        withContext(Dispatchers.IO) {
            try {
                val prompt = buildPrompt(text, context)
                val body = JSONObject().apply {
                    put("contents", org.json.JSONArray().apply {
                        put(JSONObject().apply {
                            put("parts", org.json.JSONArray().apply {
                                put(JSONObject().put("text", prompt))
                            })
                        })
                    })
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.2)
                        put("maxOutputTokens", 256)
                        put("responseMimeType", "application/json")
                    })
                }
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey)
                    doOutput = true
                    connectTimeout = 3500
                    readTimeout = 3500
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                if (conn.responseCode != 200) {
                    android.util.Log.w("SmartVoice", "Gemini HTTP ${conn.responseCode}")
                    return@withContext IntentResult(VoiceAction.UNKNOWN)
                }
                val resp = conn.inputStream.bufferedReader().readText()
                parseResponse(resp)
            } catch (_: Exception) {
                IntentResult(VoiceAction.UNKNOWN)
            }
        }

    private fun buildPrompt(text: String, context: VoiceContext): String = """
Bạn là bộ phân tích lệnh giọng nói cho Lifepro SmartVOICE trên ô tô.
Chỉ trả về JSON thuần, không giải thích.
Câu nói: "$text"
Ngôn ngữ: ${context.language}, mạng: ${if (context.networkAvailable) "có" else "không"}

Chỉ dùng các action sau:
- OPEN_APP (cần appId: youtube/googleMaps/vietmapLive/gofa/chrome/netflix/zingMp3/vtvGo/fptPlay/spotify/settings)
- SEARCH_YOUTUBE (cần query, ví dụ "mở nhạc Sơn Tùng trên youtube" -> query "Sơn Tùng")
- SEARCH_GOOGLE (cần query)
- NAVIGATE (cần destination, có thể kèm appId: googleMaps/vietmapLive/gofa; bắt cả "đi đến/đi tới/cho tôi dẫn đường")
- SEARCH_PLACE (cần category, location mặc định "current", ví dụ "phở", "cây xăng")
- PLAY_MEDIA, PAUSE_MEDIA, NEXT_MEDIA, PREVIOUS_MEDIA
- VOLUME_UP, VOLUME_DOWN, VOLUME_MAX, VOLUME_MIN, MUTE
- BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_MAX, BRIGHTNESS_MIN
- HOME, BACK, OPEN_SETTINGS, OPEN_WIFI_SETTINGS, OPEN_BLUETOOTH_SETTINGS, OPEN_SOUND_SETTINGS, OPEN_DISPLAY_SETTINGS, OPEN_APP_SETTINGS
- UNKNOWN (khi không hiểu)

Ví dụ:
"Tìm quán phở gần đây" -> {"action":"SEARCH_PLACE","category":"phở","location":"current"}
"Dẫn đường đến Hồ Gươm" -> {"action":"NAVIGATE","destination":"Hồ Gươm"}
"Mở nhạc Sơn Tùng bằng youtube" -> {"action":"SEARCH_YOUTUBE","query":"Sơn Tùng"}
"Đi đến sân bay Nội Bài" -> {"action":"NAVIGATE","destination":"sân bay Nội Bài"}
"Mở FPT Play" -> {"action":"OPEN_APP","appId":"fptPlay"}
"Mở wifi" -> {"action":"OPEN_WIFI_SETTINGS"}
Chỉ trả JSON một dòng.
""".trimIndent()

    internal fun parseResponse(json: String): IntentResult {
        return try {
            val root = JSONObject(json)
            val candidates = root.optJSONArray("candidates") ?: return IntentResult(VoiceAction.UNKNOWN)
            if (candidates.length() == 0) return IntentResult(VoiceAction.UNKNOWN)
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return IntentResult(VoiceAction.UNKNOWN)
            val parts = content.optJSONArray("parts") ?: return IntentResult(VoiceAction.UNKNOWN)
            var raw = parts.getJSONObject(0).optString("text", "").trim()
            // strip markdown fences
            raw = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj = JSONObject(raw)
            val actionStr = obj.optString("action", "UNKNOWN")
            val action = try { VoiceAction.valueOf(actionStr) } catch (_: Exception) { VoiceAction.UNKNOWN }
            if (!ActionRegistry.isAllowed(action)) return IntentResult(VoiceAction.UNKNOWN)
            IntentResult(
                action = action,
                appId = obj.optString("appId", null)?.takeIf { it.isNotEmpty() }
                    ?: obj.optString("app", null)?.takeIf { it.isNotEmpty() },
                query = obj.optString("query", null)?.takeIf { it.isNotEmpty() },
                destination = obj.optString("destination", null)?.takeIf { it.isNotEmpty() },
                category = obj.optString("category", null)?.takeIf { it.isNotEmpty() },
                location = obj.optString("location", null)?.takeIf { it.isNotEmpty() }
            )
        } catch (_: Exception) {
            IntentResult(VoiceAction.UNKNOWN)
        }
    }
}
