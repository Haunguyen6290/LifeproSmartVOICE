package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import com.lifepro.smartvoice.apps.AppRegistry
import com.lifepro.smartvoice.assistant.VietmapAutomator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

class NavigationManager(private val context: Context) {

    private val appContext: Context = context.applicationContext
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    companion object {
        // V2.6.5: BỎ RESET_TASK_IF_NEEDED. Cờ này là cờ của launcher: khi task Maps đã tồn tại (widget/chạy ngầm)
        // Android chỉ kéo task cũ lên và NUỐT intent mới -> Maps mở ra nhưng không nhận điểm đến.
        private const val MAPS_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        private const val TAG = "SmartVoiceNav"
        private const val GEOCODE_TIMEOUT_MS = 4000L
        private val geocodeCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Double, Double>>()
    }

    /** Phiên bản suspend dùng từ ActionRouterImpl: hỗ trợ geocode tọa độ cho Vietmap Live không block Main thread. */
    suspend fun navigateSmart(destination: String, appId: String?, origin: String? = null, previewOnly: Boolean = false): ActionResult {
        if (destination.isBlank()) return ActionResult.Failure("EMPTY_DESTINATION")
        val effectiveAppId = appId ?: try {
            withContext(Dispatchers.IO) {
                com.lifepro.smartvoice.settings.SmartVoiceSettings(appContext).defaultNavAppBlocking()
            }
        } catch (_: Exception) { null }
        val target = AppRegistry.findNavigationApp(effectiveAppId)
        if (target?.id == "vietmapLive") {
            val coords = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { geocodeVietnam(destination) }
            return launchVietmapLive(destination, previewOnly, coords)
        }
        return navigate(destination, effectiveAppId, origin, previewOnly)
    }

    fun navigate(destination: String, appId: String?, origin: String? = null, previewOnly: Boolean = false): ActionResult {
        if (destination.isBlank()) return ActionResult.Failure("EMPTY_DESTINATION")
        // Ưu tiên: app nói mồm trong câu ("bằng Vietmap/Gofa") đè mặc định; không nói thì dùng mặc định đã chọn trong Cài đặt.
        val effectiveAppId = appId ?: try { com.lifepro.smartvoice.settings.SmartVoiceSettings(appContext).defaultNavAppBlocking() } catch (_: Exception) { null }
        val target = AppRegistry.findNavigationApp(effectiveAppId)
        val encoded = Uri.encode(destination)
        return when (target?.id) {
            "vietmapLive" -> launchVietmapLive(destination, previewOnly, null)
            "gofa" -> {
                val pkg = AppRegistry.getInstalledPackage(appContext.packageManager, "gofa")
                if (pkg == null) return ActionResult.Failure("NOT_INSTALLED:GOFA")
                val candidates = listOf(
                    "gofa://search?q=$encoded",
                    "geo:0,0?q=$encoded"
                )
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                        appContext.startActivity(i); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                return launchUri(candidates.first(), "geo:0,0?q=$encoded")
            }
            else -> {
                // V2.5.3: KHÔNG gỡ overlay trước khi mở Maps. Overlay đang hiện = app còn "được nhìn thấy",
                // Android 15 mới cho phép mở Activity. Gỡ overlay sau khi Maps đã lên (releaseOverlayLater).
                val pkg = AppRegistry.getInstalledPackage(appContext.packageManager, "googleMaps") ?: "com.google.android.apps.maps"
                val candidates = mutableListOf<String>()
                if (!origin.isNullOrBlank()) {
                    candidates += "https://www.google.com/maps/dir/?api=1&origin=${Uri.encode(origin)}&destination=$encoded&travelmode=driving"
                } else {
                    if (previewOnly) {
                        // "Tìm đường": hiện lộ trình xem trước
                        candidates += "https://www.google.com/maps/dir/?api=1&destination=$encoded&travelmode=driving"
                    } else {
                        // "Dẫn đường": vào thẳng chế độ dẫn đường từng chặng (intent chính thức của Google Maps)
                        candidates += "google.navigation:q=$encoded&mode=d"
                        candidates += "https://www.google.com/maps/dir/?api=1&destination=$encoded&travelmode=driving&dir_action=navigate"
                    }
                }
                candidates += "geo:0,0?q=$encoded"
                // V2.6.7: Maps đang chìm dưới app khác thì lần gửi đầu chỉ kéo Maps lên, lệnh bị nuốt.
                // Ghi lại Maps có đang trên cùng không để quyết định có gửi lần 2 hay không.
                val wasOnTop = com.lifepro.smartvoice.assistant.ForegroundTracker.isOnTop(pkg)
                // Thu tung URI voi dung package truoc (khong qua resolveActivity de tranh queries chan)
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                            addFlags(MAPS_FLAGS)
                            setPackage(pkg)
                        }
                        startForeground(i); afterMapsLaunch(uri, pkg, pkg, wasOnTop)
                        return ActionResult.Success
                    } catch (e: Exception) { navLog("lỗi gửi uri=$uri pkg=$pkg: ${e.message}") }
                }
                // Thu khong setPackage
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                            addFlags(MAPS_FLAGS)
                        }
                        startForeground(i); afterMapsLaunch(uri, null, pkg, wasOnTop); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                releaseOverlayLater()
                return ActionResult.Failure("NAV_FAILED")
            }
        }
    }

    fun searchPlace(category: String, location: String?, lat: Double?, lng: Double?): ActionResult {
        if (category.isBlank()) return ActionResult.Failure("EMPTY_CATEGORY")
        val query = if (!location.isNullOrBlank()) "$category $location" else category
        val encoded = Uri.encode(query)
        val uri = if (lat != null && lng != null) "geo:$lat,$lng?q=$encoded" else "geo:0,0?q=$encoded"
        return launchUri(uri, null)
    }

    // V2.5.3: mở Maps lên màn chính kể cả khi Maps đang chạy trong widget trang chủ.
    private fun startForeground(i: Intent) {
        // Ép mở trên màn hình chính (display 0), phòng khi widget chạy Maps trên display ảo riêng.
        // Nếu box không cho chọn display thì rơi về cách mở cũ.
        try {
            val opts = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY)
            appContext.startActivity(i, opts.toBundle())
        } catch (_: Exception) {
            appContext.startActivity(i)
        }
    }

    private fun navLog(msg: String) {
        android.util.Log.i(TAG, msg)
        try { com.lifepro.smartvoice.assistant.TriggerSignals.record("Maps", msg) } catch (_: Exception) {}
    }

    /**
     * V2.6.7: sau lần gửi đầu. Khi không biết Maps có trên cùng không (wasOnTop==null, accessibility tắt)
     * thì chỉ gửi 1 lần, không retry để tránh dội đôi.
     */
    private fun afterMapsLaunch(uri: String, sendPkg: String?, mapsPkg: String, wasOnTop: Boolean?) {
        navLog("gửi lần 1 uri=$uri mapsTrênCùng=${wasOnTop ?: "không rõ"}")
        if (wasOnTop == true) { releaseOverlayLater(); return }
        if (wasOnTop == null) { releaseOverlayLater(); return }
        val h = handler
        fun resend(attempt: Int) {
            val onTop = com.lifepro.smartvoice.assistant.ForegroundTracker.isOnTop(mapsPkg)
            // Lần 2 luôn gửi; lần 3 chỉ gửi khi đã biết chắc Maps đang trên cùng (tránh gửi dồn khi không rõ)
            if (attempt == 3 && onTop != true) { navLog("bỏ lần 3, mapsTrênCùng=${onTop ?: "không rõ"}"); return }
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (sendPkg != null) setPackage(sendPkg)
                }
                startForeground(i)
                navLog("gửi lần $attempt, mapsTrênCùng=${onTop ?: "không rõ"}")
            } catch (e: Exception) { navLog("gửi lần $attempt lỗi: ${e.message}") }
        }
        h.postDelayed({
            val onTop = com.lifepro.smartvoice.assistant.ForegroundTracker.isOnTop(mapsPkg)
            resend(2)
            // Lúc 800ms mà Maps chưa lên hẳn (máy chậm/mở nguội) thì thử thêm lần nữa
            if (onTop != true) h.postDelayed({ resend(3) }, 800)
        }, 800)
        // Giữ overlay qua cả lần gửi lại (Android 15 cần app còn hiển thị mới được mở Activity)
        h.postDelayed({
            try { com.lifepro.smartvoice.assistant.VoiceOverlayManager.dismiss() } catch (_: Exception) {}
            try { com.lifepro.smartvoice.assistant.VoiceVisibility.isShowing = false } catch (_: Exception) {}
            try { com.lifepro.smartvoice.assistant.VoiceGate.release() } catch (_: Exception) {}
        }, 1900)
    }

    // Gỡ overlay/gate sau khi Maps đã lên, thay vì gỡ trước (Android 15 chặn mở Activity khi app không hiển thị).
    private fun releaseOverlayLater() {
        handler.postDelayed({
            try { com.lifepro.smartvoice.assistant.VoiceOverlayManager.dismiss() } catch (_: Exception) {}
            try { com.lifepro.smartvoice.assistant.VoiceVisibility.isShowing = false } catch (_: Exception) {}
            try { com.lifepro.smartvoice.assistant.VoiceGate.release() } catch (_: Exception) {}
        }, 700)
    }

    private fun launchUriWithPackage(primary: String, fallback: String?, pkg: String?): ActionResult {
        // Thu gui dung package da cai (box hay chan VIEW chung nhung cho phep dung package)
        if (pkg != null) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                if (i.resolveActivity(context.packageManager) != null) { context.startActivity(i); return ActionResult.Success }
            } catch (_: Exception) {}
            // Thu fallback cung dung package
            if (fallback != null) {
                try {
                    val i2 = Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                    if (i2.resolveActivity(context.packageManager) != null) { context.startActivity(i2); return ActionResult.Success }
                } catch (_: Exception) {}
            }
        }
        return launchUri(primary, fallback)
    }

    private fun launchUri(primary: String, fallback: String?): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (intent.resolveActivity(context.packageManager) != null) { context.startActivity(intent); ActionResult.Success }
            else if (fallback != null) {
                val fb = Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                if (fb.resolveActivity(context.packageManager) != null) { context.startActivity(fb); ActionResult.Success }
                else ActionResult.Failure("NO_APP_FOR_URI")
            } else ActionResult.Failure("NO_APP_FOR_URI")
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "NAV_FAILED") }
    }

    /**
     * Vietmap Live (2 tầng):
     * - Tầng 1: Geocode tọa độ (nếu có) + bắn deep link ưu tiên tọa độ/tên vào đúng package Vietmap.
     * - Tầng 2: Kích hoạt VietmapAutomator (qua VoiceAccessibilityService) để nếu Vietmap chỉ mở màn hình chính
     *   hoặc dừng ở màn xem trước thì tự tìm, chọn kết quả đầu và bấm "Đi ngay / Bắt đầu".
     */
    private fun launchVietmapLive(
        destination: String,
        previewOnly: Boolean,
        coords: Pair<Double, Double>?
    ): ActionResult {
        val pkg = AppRegistry.getInstalledPackage(appContext.packageManager, "vietmapLive")
            ?: return ActionResult.Failure("NOT_INSTALLED:Vietmap Live")
        val encoded = Uri.encode(destination)

        // V3.1.1: Dùng đúng deep link chính thức của Vietmap Live (vn.vietmap.live) mà Kiki Auto sử dụng:
        // vietmaplive://companion/navigation?lat=...&lng=...&long=...&poiName=...
        // -> Nhảy thẳng vào dẫn đường, không hiện hộp thoại "Thông tin chia sẻ", không cần bật Trợ năng!
        val candidates = mutableListOf<String>()
        if (coords != null) {
            val (lat, lng) = coords
            candidates += "vietmaplive://companion/navigation?lat=$lat&lng=$lng&long=$lng&poiName=$encoded"
            if (previewOnly) {
                candidates += "https://www.google.com/maps/search/?api=1&query=$lat,$lng"
                candidates += "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng&travelmode=driving"
            } else {
                candidates += "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng&travelmode=driving"
                candidates += "https://www.google.com/maps/search/?api=1&query=$lat,$lng"
            }
            navLog("Vietmap geocode ok: $destination -> $lat,$lng")
        }
        candidates += "https://www.google.com/maps/search/?api=1&query=$encoded"
        candidates += "vietmaplive://search?q=$encoded"

        for (uri in candidates) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    setPackage(pkg)
                }
                startForeground(i)
                // Bật auto-pilot chế độ deepLinkSent=true (đợi 3.5s cho Vietmap tính lộ trình, chỉ bấm "Đi ngay" sớm)
                VietmapAutomator.start(pkg, destination, previewOnly, deepLinkSent = true)
                navLog("Vietmap mở uri=$uri pkg=$pkg")
                releaseOverlayLater()
                return ActionResult.Success
            } catch (_: Exception) {}
        }

        // Nếu mọi URI đều không được nhận bởi package, mở thẳng app để VietmapAutomator tự gõ tìm kiếm
        try {
            val launch = appContext.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null) {
                startForeground(launch)
                VietmapAutomator.start(pkg, destination, previewOnly, deepLinkSent = false)
                navLog("Vietmap mở launcher pkg=$pkg (auto-nav sẽ nhập điểm đến)")
                releaseOverlayLater()
                return ActionResult.Success
            }
        } catch (e: Exception) {
            navLog("Vietmap mở launcher lỗi: ${e.message}")
        }

        VietmapAutomator.cancel("không mở được Vietmap")
        releaseOverlayLater()
        return ActionResult.Failure("NAV_FAILED")
    }

    @Suppress("DEPRECATION")
    private suspend fun geocodeVietnam(destination: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        val cacheKey = destination.trim().lowercase(Locale.ROOT)
        geocodeCache[cacheKey]?.let { return@withContext it }

        val query = if ("việt nam" in cacheKey || "viet nam" in cacheKey) {
            destination.trim()
        } else {
            "${destination.trim()}, Việt Nam"
        }

        // 1. Android Geocoder (ưu tiên)
        try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(appContext, Locale("vi", "VN"))
                val list = geocoder.getFromLocationName(query, 1)
                val first = list?.firstOrNull()
                if (first != null) {
                    val res = first.latitude to first.longitude
                    geocodeCache[cacheKey] = res
                    return@withContext res
                }
            }
        } catch (_: Exception) {}

        // 2. Fallback OpenStreetMap Nominatim (phòng box chậm/lỗi Google Geocoder)
        var conn: java.net.HttpURLConnection? = null
        try {
            val url = java.net.URL(
                "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=vn&q=${Uri.encode(destination.trim())}"
            )
            conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("User-Agent", "LifeproSmartVOICE/3.1")
                setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().readText()
                val arr = org.json.JSONArray(body)
                if (arr.length() > 0) {
                    val obj = arr.getJSONObject(0)
                    val lat = obj.optString("lat").toDoubleOrNull()
                    val lon = obj.optString("lon").toDoubleOrNull()
                    if (lat != null && lon != null) {
                        val res = lat to lon
                        geocodeCache[cacheKey] = res
                        return@withContext res
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
        null
    }
}
