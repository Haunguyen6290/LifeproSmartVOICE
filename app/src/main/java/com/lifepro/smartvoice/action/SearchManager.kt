package com.lifepro.smartvoice.action

import android.app.SearchManager as AndroidSearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.lifepro.smartvoice.apps.AppRegistry
import com.lifepro.smartvoice.assistant.TriggerSignals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL

class SearchManager(private val context: Context) {

    private val appContext: Context = context.applicationContext

    companion object {
        private const val YT_FETCH_TIMEOUT_MS = 2600L
        // Ưu tiên videoRenderer thật (tránh quảng cáo / kênh / playlist rỗng)
        private val VIDEO_RENDERER_ID_RX = Regex(""""videoRenderer"\s*:\s*\{\s*"videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
        private val COMPACT_VIDEO_ID_RX = Regex(""""compactVideoRenderer"\s*:\s*\{\s*"videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
        private val ANY_VIDEO_ID_RX = Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""")
    }

    suspend fun searchYoutube(query: String, autoPlay: Boolean = false): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        val ytPkg = AppRegistry.getInstalledPackage(appContext.packageManager, "youtube")
            ?: "com.google.android.youtube"

        // Khi autoPlay = true: tìm videoId đầu tiên trên IO thread (tối đa 2.6s) TRƯỚC khi gỡ overlay
        // để giữ cửa sổ app còn "visible" trên Android 14/15 khi gọi startActivity.
        val videoId: String? = if (autoPlay) {
            withTimeoutOrNull(YT_FETCH_TIMEOUT_MS) { fetchFirstVideoId(encoded) }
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

    private suspend fun fetchFirstVideoId(encodedQuery: String): String? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://www.youtube.com/results?search_query=$encodedQuery&hl=vi&gl=VN")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2200
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9")
            }
            if (conn.responseCode !in 200..299) return@withContext null
            // Đọc tối đa ~450KB đủ chứa ytInitialData với video đầu tiên, không tốn RAM/thời gian đọc hết trang
            val sb = StringBuilder(65536)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                var total = 0
                while (total < 450_000) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    total += n
                    // Tìm thấy sớm là dừng đọc ngay cho nhanh
                    if (total >= 32_768) {
                        val quick = extractFirstVideoId(sb)
                        if (quick != null) return@withContext quick
                    }
                }
            }
            extractFirstVideoId(sb)
        } catch (e: Exception) {
            log("fetchFirstVideoId lỗi: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    internal fun extractFirstVideoId(html: CharSequence): String? {
        VIDEO_RENDERER_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        COMPACT_VIDEO_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        ANY_VIDEO_ID_RX.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        return null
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
