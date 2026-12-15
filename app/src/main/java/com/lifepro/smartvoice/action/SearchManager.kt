package com.lifepro.smartvoice.action

import android.app.SearchManager as AndroidSearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.lifepro.smartvoice.apps.AppRegistry
import com.lifepro.smartvoice.assistant.TriggerSignals
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL

class SearchManager(private val context: Context) {

    private val appContext: Context = context.applicationContext

    companion object {
        private const val YT_FETCH_TIMEOUT_MS = 4000L
        // Ưu tiên videoRenderer thật (tránh quảng cáo / kênh / playlist rỗng)
        private val VIDEO_RENDERER_ID_RX = Regex(""""videoRenderer"\s*:\s*\{\s*"videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
        private val COMPACT_VIDEO_ID_RX = Regex(""""compactVideoRenderer"\s*:\s*\{\s*"videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
        private val ANY_VIDEO_ID_RX = Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
        // Dự phòng cho m.youtube.com (escape \x22)
        private val ESCAPED_VIDEO_ID_RX = Regex("""videoId\\x22:\\x22([a-zA-Z0-9_-]{11})\\x22""")

        internal fun extractFirstVideoId(html: CharSequence): String? {
            VIDEO_RENDERER_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
            COMPACT_VIDEO_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
            ANY_VIDEO_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
            ESCAPED_VIDEO_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
            return null
        }
    }

    suspend fun searchYoutube(query: String, autoPlay: Boolean = false, appId: String? = null): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")

        // V3.0.2: ưu tiên app người dùng nêu rõ ("mờ vê túp / em vi túp"), không nêu thì theo mặc định trong Cài đặt
        val effectiveAppId = appId ?: try {
            withContext(Dispatchers.IO) { SmartVoiceSettings(appContext).defaultMusicApp.first() }
        } catch (_: Exception) { "youtube" }

        if (effectiveAppId == "mvtube") {
            val mvRes = launchMvtube(query, autoPlay, explicit = (appId == "mvtube"))
            if (mvRes != null) return mvRes
        }

        val encoded = Uri.encode(query)
        val ytPkg = AppRegistry.getInstalledPackage(appContext.packageManager, "youtube")
            ?: "com.google.android.youtube"

        // Khi autoPlay = true: tìm videoId đầu tiên qua InnerTube JSON API (nhanh, JSON sạch, không bị escape \x22)
        val videoId: String? = if (autoPlay) {
            withTimeoutOrNull(YT_FETCH_TIMEOUT_MS) { fetchFirstVideoId(query, encoded) }
        } else null

        if (autoPlay && !videoId.isNullOrBlank()) {
            log("autoPlay videoId=$videoId query=$query")
            val launched = launchVideo(videoId, ytPkg)
            if (launched) {
                dismissOverlayLater()
                return ActionResult.Success
            }
        }

        // Tầng 2 cho autoPlay: chuẩn Android MEDIA_PLAY_FROM_SEARCH (giống Google Assistant / Kiki)
        if (autoPlay) {
            try {
                val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(ytPkg)
                    putExtra(AndroidSearchManager.QUERY, query)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                appContext.startActivity(playIntent)
                log("autoPlay MEDIA_PLAY_FROM_SEARCH pkg=$ytPkg query=$query")
                dismissOverlayLater()
                return ActionResult.Success
            } catch (e: Exception) {
                log("MEDIA_PLAY_FROM_SEARCH lỗi: ${e.message}")
            }
        }

        // Tầng 3: Mở trang kết quả tìm kiếm (khi user nói "tìm ..." hoặc 2 tầng trên không khả dụng)
        return try {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    setPackage(ytPkg)
                }
                appContext.startActivity(i)
                log("search fallback vnd.youtube query=$query")
                dismissOverlayLater()
                return ActionResult.Success
            } catch (_: Exception) {}

            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            appContext.startActivity(web)
            dismissOverlayLater()
            ActionResult.Success
        } catch (e: Exception) {
            dismissOverlayNow()
            ActionResult.Failure(e.message ?: "SEARCH_FAILED")
        }
    }

    /**
     * V3.0.2: Mở/phát trực tiếp trên MVtube (com.mvtube.car).
     * - autoPlay = true  -> MEDIA_PLAY_FROM_SEARCH (MVtube tự tìm & phát thẳng bài đầu tiên)
     * - autoPlay = false -> ACTION_SEARCH (MVtube mở danh sách tìm kiếm)
     * Trả về null nếu không cài MVtube và người dùng không yêu cầu đích danh (để fallback sang YouTube).
     */
    private fun launchMvtube(query: String, autoPlay: Boolean, explicit: Boolean): ActionResult? {
        val mvPkg = AppRegistry.getInstalledPackage(appContext.packageManager, "mvtube")
        if (mvPkg == null) {
            return if (explicit) ActionResult.Failure("NOT_INSTALLED:MVtube") else null
        }
        val action = if (autoPlay) MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH else Intent.ACTION_SEARCH
        // MVtube MainActivity đưa ACTION_SEARCH qua VietnameseVoiceParser: cần tiền tố "tìm " để nhảy đúng CarTab.SEARCH
        // (vẫn giữ nhạc đang phát ở mini-player, không tạm dừng).
        val mvQuery = if (autoPlay) query else "tìm $query"
        return try {
            val i = Intent(action).apply {
                setPackage(mvPkg)
                putExtra(AndroidSearchManager.QUERY, mvQuery)
                if (autoPlay) putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            appContext.startActivity(i)
            log("MVtube action=${if (autoPlay) "PLAY" else "SEARCH"} pkg=$mvPkg query=$query")
            dismissOverlayLater()
            ActionResult.Success
        } catch (e: Exception) {
            log("MVtube lỗi: ${e.message}")
            if (explicit) ActionResult.Failure(e.message ?: "MVTUBE_FAILED") else null
        }
    }

    private fun launchVideo(videoId: String, ytPkg: String): Boolean {
        val candidates = listOf(
            "vnd.youtube:$videoId",
            "https://www.youtube.com/watch?v=$videoId"
        )
        for (uri in candidates) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    setPackage(ytPkg)
                }
                appContext.startActivity(i)
                return true
            } catch (_: Exception) {}
        }
        for (uri in candidates) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                appContext.startActivity(i)
                return true
            } catch (_: Exception) {}
        }
        return false
    }

    private suspend fun fetchFirstVideoId(rawQuery: String, encodedQuery: String): String? = withContext(Dispatchers.IO) {
        // Cách 1 (chính): YouTube InnerTube JSON API — nhẹ, JSON chuẩn, trả đúng videoRenderer đầu tiên
        fetchViaInnerTube(rawQuery)?.let { return@withContext it }
        if (!currentCoroutineContext().isActive) return@withContext null
        // Cách 2 (dự phòng): trang mobile web (hỗ trợ cả \x22videoId\x22)
        fetchViaMobileWeb(encodedQuery)
    }

    private suspend fun fetchViaInnerTube(rawQuery: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://www.youtube.com/youtubei/v1/search")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2500
                readTimeout = 3000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            }
            val payload = org.json.JSONObject().apply {
                put("context", org.json.JSONObject().apply {
                    put("client", org.json.JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20240501.00.00")
                        put("hl", "vi")
                        put("gl", "VN")
                    })
                })
                put("query", rawQuery)
            }.toString()
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                log("InnerTube HTTP ${conn.responseCode}")
                return null
            }
            val sb = StringBuilder(65536)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                var total = 0
                while (total < 350_000 && currentCoroutineContext().isActive) {
                    val prevLen = sb.length
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    total += n
                    val scanFrom = (prevLen - 80).coerceAtLeast(0)
                    VIDEO_RENDERER_ID_RX.find(sb, scanFrom)?.groupValues?.getOrNull(1)?.let { return it }
                }
            }
            extractFirstVideoId(sb)
        } catch (e: Exception) {
            log("InnerTube lỗi: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private suspend fun fetchViaMobileWeb(encodedQuery: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://m.youtube.com/results?search_query=$encodedQuery&hl=vi&gl=VN")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2200
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9")
            }
            if (conn.responseCode !in 200..299) return null
            val sb = StringBuilder(65536)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                var total = 0
                while (total < 450_000 && currentCoroutineContext().isActive) {
                    val prevLen = sb.length
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    total += n
                    val scanFrom = (prevLen - 80).coerceAtLeast(0)
                    extractFirstVideoId(sb.subSequence(scanFrom, sb.length))?.let { return it }
                }
            }
            extractFirstVideoId(sb)
        } catch (e: Exception) {
            log("MobileWeb lỗi: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun dismissOverlayNow() {
        try { com.lifepro.smartvoice.assistant.VoiceOverlayManager.dismiss() } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceVisibility.isShowing = false } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceGate.release() } catch (_: Exception) {}
    }

    private fun dismissOverlayLater() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            dismissOverlayNow()
        }, 250L)
    }

    private fun log(msg: String) {
        try { TriggerSignals.record("YouTube", msg) } catch (_: Exception) {}
    }

    fun searchGoogle(query: String): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            dismissOverlayLater()
            ActionResult.Success
        } catch (e: Exception) {
            dismissOverlayNow()
            ActionResult.Failure(e.message ?: "SEARCH_FAILED")
        }
    }
}
