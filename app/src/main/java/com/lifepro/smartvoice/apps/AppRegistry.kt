package com.lifepro.smartvoice.apps

import android.content.pm.PackageManager

object AppRegistry {

    val all: List<AppDefinition> = listOf(
        AppDefinition("youtube", "YouTube", "com.google.android.youtube", supportsSearch = true),
        AppDefinition("googleMaps", "Google Maps", "com.google.android.apps.maps", supportsNavigation = true, supportsSearch = true),
        AppDefinition("vietmapLive", "Vietmap Live", "com.vietmap.live", supportsNavigation = true, supportsSearch = true),
        AppDefinition("gofa", "GOFA", "com.gofa.app", supportsNavigation = true, supportsSearch = true),
        AppDefinition("settings", "Cài đặt", "com.android.settings"),
        AppDefinition("chrome", "Chrome", "com.android.chrome", supportsSearch = true),
        AppDefinition("spotify", "Spotify", "com.spotify.music", supportsSearch = true),
    )

    private val byId = all.associateBy { it.id }

    fun findById(id: String): AppDefinition? = byId[id]

    fun findNavigationApp(preferredId: String?): AppDefinition? {
        if (preferredId != null) {
            byId[preferredId]?.takeIf { it.supportsNavigation }?.let { return it }
            // alias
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
}
