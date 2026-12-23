package com.lifepro.smartvoice.telemetry

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifepro.smartvoice.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gửi thông tin thiết bị lên Supabase (chạy ngầm)
 * V2.6.9 - 2026-10-03: BuildConfig key (không hardcode), scope + timeout, metadata JSON lồng
 * V2.6.13 - 2026-10-15: upsert theo android_id (bên Supabase đã khóa unique) —
 *   có rồi thì UPDATE version/serial/last_seen, chưa có mới INSERT; KHÔNG gửi activation từ app
 */
object SupabaseTelemetry {

    private const val TAG = "SupabaseTelemetry"
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    private fun supabaseUrl(): String = try { BuildConfig.SUPABASE_URL } catch (_: Exception) { "" }
    private fun supabaseKey(): String = try { BuildConfig.SUPABASE_KEY } catch (_: Exception) { "" }
    // PostgREST upsert: trùng android_id thì merge (UPDATE) thay vì báo 409
    private fun endpoint(): String = "${supabaseUrl()}/rest/v1/boxes?on_conflict=android_id"

    private val Context.telemetryDataStore by preferencesDataStore(name = "telemetry_prefs")
    private val KEY_TELEMETRY_SENT = booleanPreferencesKey("telemetry_sent")
    private val KEY_TELEMETRY_VERSION = intPreferencesKey("telemetry_version_code")
    private val KEY_LAST_SENT_AT = longPreferencesKey("telemetry_last_sent_at")
    private const val PERIODIC_REFRESH_MS = 6L * 60L * 60L * 1000L

    fun sendIfNeeded(context: Context) {
        val appCtx = context.applicationContext
        appScope.launch {
            sendOnce(appCtx)
        }
    }

    /**
     * V3.1.16: gửi 1 lượt đồng bộ (main-safe, chống chạy song song, tự merge metadata không làm mất key MVtube):
     * - Gửi ngay nếu chưa từng gửi hoặc đổi version.
     * - Gửi lại sau mỗi 6 giờ (hoặc khi đồng hồ box nhảy ngược) để cập nhật last_location & last_seen_at.
     * - Cho phép gửi sớm nếu first_location trước đó chỉ là IP nay vừa nâng cấp lên GPS; chỉ lưu cờ GPS sau khi gửi thành công.
     */
    suspend fun sendOnce(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!inFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Telemetry đang chạy ở luồng khác, bỏ qua lượt trùng")
            return@withContext true
        }
        val appCtx = context.applicationContext
        try {
            val prefs = withTimeout(8000) { appCtx.telemetryDataStore.data.first() }
            val alreadySent = prefs[KEY_TELEMETRY_SENT] ?: false
            val sentVersion = prefs[KEY_TELEMETRY_VERSION] ?: -1
            val lastSentAt = prefs[KEY_LAST_SENT_AT] ?: 0L
            val curVersion = BuildConfig.VERSION_CODE
            val now = System.currentTimeMillis()
            val isStale = (now - lastSentAt) >= PERIODIC_REFRESH_MS || now < lastSentAt
            val mustSend = !alreadySent || sentVersion != curVersion || isStale
            val mayUpgradeFirstToGps = !BoxLocationCollector.hasSavedGpsFirstLocation(appCtx)

            if (!mustSend && !mayUpgradeFirstToGps) {
                Log.d(TAG, "Telemetry đã gửi gần đây cho version $curVersion, bỏ qua")
                return@withContext true
            }

            val locationSnapshot = BoxLocationCollector.collect(appCtx, allowIpFallback = mustSend)
            if (!mustSend && !locationSnapshot.upgradedFirstToGps) {
                Log.d(TAG, "Chưa có nâng cấp GPS cho first_location và chưa tới hạn 6h, bỏ qua")
                return@withContext true
            }
            if (alreadySent) Log.d(TAG, "Đồng bộ telemetry (ver=$sentVersion->$curVersion, stale=$isStale, gpsUpgrade=${locationSnapshot.upgradedFirstToGps})")

            val key = supabaseKey()
            if (key.isBlank()) { Log.w(TAG, "Thiếu SUPABASE_KEY (BuildConfig), bỏ qua"); return@withContext false }

            val deviceInfo = DeviceInfoCollector.collect(appCtx, locationSnapshot).toMutableMap()
            // Merge metadata hiện có trên Supabase để bảo toàn key của MVtube (như mvtube_version) và last_location cũ nếu lần này trống
            val androidId = deviceInfo["android_id"] as? String
            val newMeta = (deviceInfo["metadata"] as? Map<*, *>)?.let { mapToJsonObject(it) } ?: JSONObject()
            val existingMeta = if (!androidId.isNullOrBlank()) fetchExistingMetadata(androidId, key) else null
            deviceInfo["metadata"] = mergeMetadata(existingMeta, newMeta)

            Log.d(TAG, "========== TELEMETRY DATA ==========")
            Log.d(TAG, "android_id: $androidId")
            Log.d(TAG, "device_model: ${deviceInfo["device_model"]}")
            Log.d(TAG, "Tổng số trường: ${deviceInfo.size}")
            Log.d(TAG, "=====================================")

            var success = false
            for (attempt in 1..3) {
                try {
                    sendToSupabase(deviceInfo)
                    success = true
                    Log.d(TAG, "Gửi telemetry thành công (lần thử $attempt)")
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "Lần thử $attempt thất bại: ${e.message}")
                    if (attempt < 3) kotlinx.coroutines.delay(2000L * attempt)
                }
            }

            if (success) {
                BoxLocationCollector.commitFirstLocation(appCtx, locationSnapshot.pendingFirstToPersist)
                appCtx.telemetryDataStore.edit { prefs2 ->
                    prefs2[KEY_TELEMETRY_SENT] = true
                    prefs2[KEY_TELEMETRY_VERSION] = BuildConfig.VERSION_CODE
                    prefs2[KEY_LAST_SENT_AT] = System.currentTimeMillis()
                }
                Log.d(TAG, "Đã lưu flag telemetry_sent version=${BuildConfig.VERSION_CODE}")
                true
            } else {
                Log.e(TAG, "Gửi telemetry thất bại sau 3 lần, sẽ thử lại lần sau")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi không mong đợi: ${e.message}", e)
            false
        } finally {
            inFlight.set(false)
        }
    }

    private fun fetchExistingMetadata(androidId: String, key: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val encodedId = URLEncoder.encode(androidId, "UTF-8")
            val url = URL("${supabaseUrl()}/rest/v1/boxes?android_id=eq.$encodedId&select=metadata&limit=1")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", key)
                setRequestProperty("Authorization", "Bearer $key")
                connectTimeout = 4000
                readTimeout = 4000
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            arr.optJSONObject(0)?.optJSONObject("metadata")
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /**
     * Merge metadata cũ trên Supabase với metadata mới từ SmartVOICE:
     * - Giữ nguyên mọi key của MVtube (mvtube_version, mvtube_build...) và key admin.
     * - Không hạ cấp first_location từ "gps" xuống "ip".
     * - Không xóa last_location cũ nếu lần gửi mới không lấy được vị trí.
     */
    internal fun mergeMetadata(existing: JSONObject?, incoming: JSONObject): JSONObject {
        if (existing == null) return incoming
        val merged = JSONObject(existing.toString())
        val keys = incoming.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val newVal = incoming.opt(k)
            if (k == "first_location") {
                val oldFirst = existing.optJSONObject("first_location")
                val newFirst = incoming.optJSONObject("first_location")
                if (oldFirst != null && oldFirst.optString("source") == "gps" && newFirst?.optString("source") != "gps") {
                    continue
                }
            }
            if (k == "last_location" && (newVal == null || newVal === JSONObject.NULL)) {
                continue
            }
            merged.put(k, newVal)
        }
        return merged
    }

    private suspend fun sendToSupabase(data: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val url = URL(endpoint())
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            val key = supabaseKey()
            conn.setRequestProperty("apikey", key)
            conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("Prefer", "resolution=merge-duplicates")
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000

            val json = buildJson(data)
            if (BuildConfig.DEBUG) Log.d(TAG, "Payload: $json")
            val os: OutputStream = conn.outputStream
            os.write(json.toByteArray(Charsets.UTF_8))
            os.close()

            val responseCode = conn.responseCode
            if (responseCode in 200..299) {
                val body = conn.inputStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (BuildConfig.DEBUG) Log.d(TAG, "Response: $responseCode ${conn.responseMessage} $body")
            } else {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                Log.e(TAG, "HTTP $responseCode: $err")
                throw Exception("HTTP $responseCode: $err")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun buildJson(data: Map<String, Any?>): String = mapToJsonObject(data).toString()

    internal fun mapToJsonObject(data: Map<*, *>): JSONObject {
        val j = JSONObject()
        for ((k, v) in data) {
            val key = k?.toString() ?: continue
            when (v) {
                null -> j.put(key, JSONObject.NULL)
                is JSONObject -> j.put(key, v)
                is Map<*, *> -> j.put(key, mapToJsonObject(v))
                is Number, is Boolean -> j.put(key, v)
                else -> j.put(key, v.toString())
            }
        }
        return j
    }
}
