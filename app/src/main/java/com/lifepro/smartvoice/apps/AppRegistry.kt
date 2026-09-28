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
            val low = preferredId.lowercase().trim()
            if ("vietmap" in low || "viet map" in low) return byId["vietmapLive"]
            if ("gofa" in low || "go fa" in low) return byId["gofa"]
            when (low) {
                "vietmap", "vietmap live", "vietmaplive" -> return byId["vietmapLive"]
                "google maps", "maps", "bản đồ", "google map" -> return byId["googleMaps"]
                "gofa" -> return byId["gofa"]
            }
        }
        return byId["googleMaps"]
    }

    /** Vietmap/Gofa có nhiều bản trên từng box — kiểm tra cả alias, không chỉ 1 package. */
    private val packageAliases: Map<String, List<String>> = mapOf(
        "vietmapLive" to listOf("com.vietmap.live", "com.vietmap.gls", "com.vietmap.ans", "com.vietmap.vietmaplive", "vn.com.vietmap.live", "com.vietmap.s2", "com.vietmap.navigation", "com.vietmap.hud", "com.vietmap.vietmapLive"),
        "gofa" to listOf("com.gofa.app", "com.gofa.gofaapp"),
        "googleMaps" to listOf("com.google.android.apps.maps"),
        "youtube" to listOf("com.google.android.youtube"),
    )

    fun isInstalled(pm: PackageManager, id: String): Boolean {
        return getInstalledPackage(pm, id) != null
    }

    fun getInstalledPackage(pm: PackageManager, id: String): String? {
        val candidates = packageAliases[id] ?: listOf(byId[id]?.packageName ?: return null)
        for (pkg in candidates) {
            try { pm.getPackageInfo(pkg, 0); return pkg } catch (_: PackageManager.NameNotFoundException) {}
            try { if (pm.getLaunchIntentForPackage(pkg) != null) return pkg } catch (_: Exception) {}
        }
        try {
            val installed = pm.getInstalledPackages(0)
            for (info in installed) {
                val pn = info.packageName ?: continue
                val low = pn.lowercase()
                if (id == "vietmapLive" && ("vietmap" in low)) return pn
                if (id == "gofa" && ("gofa" in low)) return pn
                if (id == "googleMaps" && low == "com.google.android.apps.maps") return pn
            }
        } catch (_: Exception) {}
        try {
            val scheme = when (id) { "vietmapLive" -> "vietmap"; "gofa" -> "gofa"; else -> null }
            if (scheme != null) {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(scheme + "://x"))
                if (intent.resolveActivity(pm) != null) return candidates.firstOrNull()
            }
        } catch (_: Exception) {}
        return null
    }

    // "vietmap" ngắn gọn đã đủ; mọi biến thể STT nghe nhầm live-> lai/líp/life/light đều chứa "vietmap" nên vẫn ăn.
    fun resolveNavAppId(raw: String?): String? {
        if (raw == null) return null
        val n = raw.lowercase().trim()
        if ("vietmap" in n || "viet map" in n) return "vietmapLive"
        if ("gofa" in n || "go fa" in n) return "gofa"
        return when (n) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "bản đồ", "googlemaps" -> "googleMaps"
            else -> byId[raw]?.id
        }
    }

    fun resolveNavAppIdAscii(raw: String): String? {
        val n = raw.lowercase().trim()
        if ("vietmap" in n || "viet map" in n) return "vietmapLive"
        if ("gofa" in n || "go fa" in n) return "gofa"
        return when (n) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "ban do", "googlemaps", "map" -> "googleMaps"
            else -> null
        }
    }

    fun resolveOpenAppId(rawName: String): String? {
        val n = rawName.lowercase().trim()
        if ("vietmap" in n || "viet map" in n) return "vietmapLive"
        if ("gofa" in n || "go fa" in n) return "gofa"
        return when (n) {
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

    fun resolveOpenAppIdAscii(rawName: String): String? {
        val n = rawName.lowercase().trim()
        if ("vietmap" in n || "viet map" in n) return "vietmapLive"
        if ("gofa" in n || "go fa" in n) return "gofa"
        return when (n) {
            "youtube", "you tube" -> "youtube"
            "google maps", "google map", "maps", "ban do", "map" -> "googleMaps"
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "chrome", "trinh duyet", "google chrome" -> "chrome"
            "netflix" -> "netflix"
            "zing mp3", "zing", "zingmp3", "mp3" -> "zingMp3"
            "vtv go", "vtvgo", "vtv" -> "vtvGo"
            "fpt play", "fptplay", "fpt" -> "fptPlay"
            "spotify" -> "spotify"
            "cai dat", "settings" -> "settings"
            else -> null
        }
    }
}
