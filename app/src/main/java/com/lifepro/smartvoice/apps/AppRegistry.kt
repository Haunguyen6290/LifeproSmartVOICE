package com.lifepro.smartvoice.apps

import android.content.pm.PackageManager

object AppRegistry {

    val all: List<AppDefinition> = listOf(
        AppDefinition("youtube", "YouTube", "com.google.android.youtube", supportsSearch = true),
        AppDefinition("googleMaps", "Google Maps", "com.google.android.apps.maps", supportsNavigation = true, supportsSearch = true),
        AppDefinition("vietmapLive", "Vietmap Live", "com.vietmap.live", supportsNavigation = true, supportsSearch = true),
        AppDefinition("gofa", "GOFA", "com.gofa.app", supportsNavigation = true, supportsSearch = true),
        AppDefinition("chrome", "Chrome", "com.android.chrome", supportsSearch = true),
        AppDefinition("netflix", "Netflix", "com.netflix.ninja", supportsSearch = false),
        AppDefinition("zingMp3", "Zing MP3", "com.zing.mp3", supportsSearch = true),
        AppDefinition("vtvGo", "VTV Go", "vn.com.vtv.vtvgo", supportsSearch = true),
        AppDefinition("fptPlay", "FPT Play", "vn.fpt.play", supportsSearch = true),
        AppDefinition("spotify", "Spotify", "com.spotify.music", supportsSearch = true),
        AppDefinition("settings", "Cài đặt", "com.android.settings"),
    )

    private val byId = all.associateBy { it.id }

    fun findById(id: String): AppDefinition? = byId[id]

    fun findNavigationApp(preferredId: String?): AppDefinition? {
        if (preferredId != null) {
            byId[preferredId]?.takeIf { it.supportsNavigation }?.let { return it }
            when (preferredId.lowercase()) {
                "vietmap", "vietmap live" -> return byId["vietmapLive"]
                "google maps", "maps", "bản đồ", "google map" -> return byId["googleMaps"]
                "gofa" -> return byId["gofa"]
            }
        }
        return byId["googleMaps"]
    }

    fun isInstalled(pm: PackageManager, id: String): Boolean {
        val pkg = byId[id]?.packageName ?: return false
        return try { pm.getPackageInfo(pkg, 0); true } catch (_: PackageManager.NameNotFoundException) { false }
    }

    fun resolveNavAppId(raw: String?): String? {
        if (raw == null) return null
        return when (raw.lowercase().trim()) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "bản đồ", "googlemaps" -> "googleMaps"
            else -> byId[raw]?.id
        }
    }

    fun resolveOpenAppId(rawName: String): String? {
        return when (rawName.lowercase().trim()) {
            "youtube", "you tube" -> "youtube"
            "google maps", "google map", "maps", "bản đồ", "map" -> "googleMaps"
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "chrome", "trình duyệt", "google chrome" -> "chrome"
            "netflix" -> "netflix"
            "zing mp3", "zing", "zingmp3", "mp3" -> "zingMp3"
            "vtv go", "vtvgo", "vtv" -> "vtvGo"
            "fpt play", "fptplay", "fpt" -> "fptPlay"
            "spotify" -> "spotify"
            "cài đặt", "cai dat", "settings" -> "settings"
            else -> null
        }
    }
}
