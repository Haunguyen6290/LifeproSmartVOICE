package com.lifepro.smartvoice.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

/**
 * Thu thập vị trí Android Box cho telemetry Supabase (`metadata.first_location` & `metadata.last_location`),
 * khớp chung định dạng JSON với app MVtube:
 * 1. Ưu tiên GPS thật (`LocationManager.getLastKnownLocation`) + `Geocoder(vi_VN)` -> `source = "gps"`.
 * 2. Fallback gọi `https://ipwho.is/...` (timeout 4s, lỗi bỏ qua) -> `source = "ip"`.
 * 3. Lưu cố định `first_location` trong SharedPreferences (cho phép nâng cấp 1 lần từ `ip` -> `gps`).
 */
object BoxLocationCollector {

    private const val TAG = "BoxLocationCollector"
    private const val PREFS_NAME = "smartvoice_location_prefs"
    private const val KEY_FIRST_LOCATION = "first_location_json"
    private const val IP_GEO_URL = "https://ipwho.is/?fields=success,city,region,country_code,latitude,longitude"
    private const val IP_TIMEOUT_MS = 4000

    data class LocationRecord(
        val label: String,
        val city: String,
        val district: String,
        val lat: Double?,
        val lng: Double?,
        val source: String,
        val at: String
    ) {
        fun toJsonObject(): JSONObject = JSONObject().apply {
            put("label", label)
            put("city", city)
            put("district", district)
            if (lat != null && lng != null) {
                put("lat", lat)
                put("lng", lng)
            }
            put("source", source)
            put("at", at)
        }
    }

    data class LocationSnapshot(
        val firstLocation: JSONObject?,
        val lastLocation: JSONObject?,
        val upgradedFirstToGps: Boolean,
        val pendingFirstToPersist: LocationRecord? = null
    )

    fun hasSavedGpsFirstLocation(context: Context): Boolean {
        return try {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_FIRST_LOCATION, null) ?: return false
            JSONObject(raw).optCleanString("source") == "gps"
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Chỉ lưu first_location vào SharedPreferences SAU KHI đã gửi Supabase thành công,
     * tránh mất cơ hội nâng cấp GPS khi mạng chập chờn.
     */
    fun commitFirstLocation(context: Context, record: LocationRecord?) {
        if (record == null) return
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FIRST_LOCATION, record.toJsonObject().toString())
                .apply()
        } catch (_: Exception) {}
    }

    /**
     * Chạy trên Dispatchers.IO. Không bao giờ ném ngoại lệ ra ngoài để tránh gián đoạn telemetry.
     * @param allowIpFallback false khi chỉ kiểm tra nhanh xem GPS đã sẵn sàng để nâng cấp first_location hay chưa (tránh spam ipwho.is).
     */
    fun collect(context: Context, allowIpFallback: Boolean = true): LocationSnapshot {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedFirst = parseStoredRecord(prefs.getString(KEY_FIRST_LOCATION, null))

        val current = tryGetGpsLocation(appCtx) ?: if (allowIpFallback) fetchIpLocation() else null
        val resolution = resolveFirstLocation(savedFirst, current)
        val firstJson = resolution.firstLocation?.toJsonObject()
        return LocationSnapshot(
            firstLocation = firstJson,
            lastLocation = current?.toJsonObject(),
            upgradedFirstToGps = resolution.upgradedFromIpToGps,
            pendingFirstToPersist = if (resolution.shouldPersist) resolution.firstLocation else null
        )
    }

    internal data class FirstLocationResolution(
        val firstLocation: LocationRecord?,
        val shouldPersist: Boolean,
        val upgradedFromIpToGps: Boolean
    )

    /**
     * Quy tắc chuẩn:
     * - Chưa có first_location -> lưu current.
     * - Đã có first_location là "ip" và current là "gps" -> nâng cấp 1 lần lên "gps".
     * - Đã có first_location là "gps" -> giữ cố định mãi mãi.
     */
    internal fun resolveFirstLocation(
        savedFirst: LocationRecord?,
        current: LocationRecord?
    ): FirstLocationResolution {
        if (savedFirst == null) {
            return if (current != null) {
                FirstLocationResolution(current, shouldPersist = true, upgradedFromIpToGps = false)
            } else {
                FirstLocationResolution(null, shouldPersist = false, upgradedFromIpToGps = false)
            }
        }
        if (savedFirst.source == "ip" && current?.source == "gps") {
            return FirstLocationResolution(current, shouldPersist = true, upgradedFromIpToGps = true)
        }
        return FirstLocationResolution(savedFirst, shouldPersist = false, upgradedFromIpToGps = false)
    }

    private fun parseStoredRecord(raw: String?): LocationRecord? {
        if (raw.isNullOrBlank()) return null
        return try {
            val j = JSONObject(raw)
            val label = j.optCleanString("label")
            if (label.isEmpty()) return null
            val lat = j.optDouble("lat", Double.NaN).takeUnless { it.isNaN() || it.isInfinite() }
            val lng = j.optDouble("lng", Double.NaN).takeUnless { it.isNaN() || it.isInfinite() }
            LocationRecord(
                label = label,
                city = j.optCleanString("city"),
                district = j.optCleanString("district"),
                lat = lat,
                lng = lng,
                source = j.optCleanString("source"),
                at = j.optCleanString("at")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun hasLocationPermission(ctx: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private fun tryGetGpsLocation(ctx: Context): LocationRecord? {
        if (!hasLocationPermission(ctx)) return null
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = mutableListOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                providers.add(0, LocationManager.FUSED_PROVIDER)
            }
            var best: Location? = null
            for (provider in providers) {
                val loc = try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null } ?: continue
                if (loc.latitude == 0.0 && loc.longitude == 0.0) continue
                if (best == null || loc.time > best.time) {
                    best = loc
                }
            }
            val chosen = best ?: return null
            val lat = roundCoord(chosen.latitude)
            val lng = roundCoord(chosen.longitude)
            val (district, city) = reverseGeocode(ctx, chosen.latitude, chosen.longitude)
            val label = buildLabel(district, city).ifBlank {
                String.format(Locale.US, "%.4f, %.4f", lat, lng)
            }
            LocationRecord(
                label = label,
                city = city,
                district = district,
                lat = lat,
                lng = lng,
                source = "gps",
                at = Instant.now().toString()
            )
        } catch (e: Exception) {
            Log.w(TAG, "GPS location error: ${e.message}")
            null
        }
    }

    private fun reverseGeocode(ctx: Context, lat: Double, lng: Double): Pair<String, String> {
        if (!Geocoder.isPresent()) return "" to ""
        return try {
            val geocoder = Geocoder(ctx, Locale("vi", "VN"))
            val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var result: List<Address> = emptyList()
                val latch = CountDownLatch(1)
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addrs: MutableList<Address>) {
                        result = addrs
                        latch.countDown()
                    }
                    override fun onError(errorMessage: String?) {
                        latch.countDown()
                    }
                })
                latch.await(IP_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
                result
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1).orEmpty()
            }
            val addr = addresses.firstOrNull() ?: return "" to ""
            val rawCity = addr.adminArea?.trim().orEmpty()
            val rawDistrict = addr.subAdminArea?.trim().orEmpty()
                .ifBlank { addr.locality?.trim().orEmpty() }
            val city = formatCity(rawCity)
            val district = formatDistrict(rawDistrict, city)
            district to city
        } catch (e: Exception) {
            Log.w(TAG, "Geocoder error: ${e.message}")
            "" to ""
        }
    }

    private fun fetchIpLocation(): LocationRecord? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(IP_GEO_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                connectTimeout = IP_TIMEOUT_MS
                readTimeout = IP_TIMEOUT_MS
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            parseIpWhoResponse(body, Instant.now().toString())
        } catch (e: Exception) {
            Log.w(TAG, "IP location fallback failed: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    internal fun parseIpWhoResponse(body: String, atIso: String): LocationRecord? {
        if (body.isBlank()) return null
        return try {
            val json = JSONObject(body)
            if (!json.optBoolean("success", false)) return null
            val city = json.optCleanString("city")
            val region = json.optCleanString("region")
            val label = when {
                city.isNotBlank() && region.isNotBlank() && !city.equals(region, ignoreCase = true) -> "$city, $region"
                city.isNotBlank() -> city
                region.isNotBlank() -> region
                else -> return null
            }
            val lat = json.optDouble("latitude", Double.NaN)
                .takeUnless { it.isNaN() || it.isInfinite() }?.let(::roundCoord)
            val lng = json.optDouble("longitude", Double.NaN)
                .takeUnless { it.isNaN() || it.isInfinite() }?.let(::roundCoord)
            LocationRecord(
                label = label,
                city = city.ifBlank { region },
                district = "",
                lat = lat,
                lng = lng,
                source = "ip",
                at = atIso
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun JSONObject.optCleanString(key: String): String =
        if (isNull(key)) "" else optString(key, "").trim()

    internal fun formatCity(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val prefixes = listOf("Thành phố ", "TP. ", "TP ", "Tỉnh ")
        for (p in prefixes) {
            if (t.startsWith(p, ignoreCase = true) && t.length > p.length) {
                return t.substring(p.length).trim()
            }
        }
        return t
    }

    internal fun formatDistrict(raw: String, city: String): String {
        val t = raw.trim()
        if (t.isEmpty() || t.equals(city, ignoreCase = true)) return ""
        // Giữ nguyên "Quận 1", "Quận 7"... khi theo sau là chữ số
        if (t.startsWith("Quận ", ignoreCase = true)) {
            val rest = t.substring(5).trim()
            return if (rest.isNotEmpty() && rest[0].isDigit()) t else rest
        }
        val prefixes = listOf("Huyện ", "Thị xã ", "Thành phố ")
        for (p in prefixes) {
            if (t.startsWith(p, ignoreCase = true) && t.length > p.length) {
                val stripped = t.substring(p.length).trim()
                return if (stripped.equals(city, ignoreCase = true)) "" else stripped
            }
        }
        return t
    }

    internal fun buildLabel(district: String, city: String): String = when {
        district.isNotBlank() && city.isNotBlank() && !district.equals(city, ignoreCase = true) -> "$district, $city"
        city.isNotBlank() -> city
        district.isNotBlank() -> district
        else -> ""
    }

    private fun roundCoord(v: Double): Double = (v * 10000.0).roundToLong() / 10000.0
}
