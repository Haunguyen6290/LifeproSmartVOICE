package com.lifepro.smartvoice.apps

import android.content.pm.PackageManager

object AppRegistry {

    val all: List<AppDefinition> = listOf(
        AppDefinition("youtube", "YouTube", "com.google.android.youtube", supportsSearch = true),
        AppDefinition("mvtube", "MVtube", "com.mvtube.car", supportsSearch = true),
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
            if (isGofa(low)) return byId["gofa"]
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
        "vietmapLive" to listOf("vn.vietmap.live", "com.vietmap.live", "com.vietmap.gls", "com.vietmap.ans", "com.vietmap.vietmaplive", "vn.com.vietmap.live", "com.vietmap.s2", "com.vietmap.navigation", "com.vietmap.hud", "com.vietmap.vietmapLive"),
        // com.gofa.mobile là gói trên Play Store (tra cứu 10/2026)
        "gofa" to listOf("com.gofa.mobile", "com.gofa.app", "com.gofa.gofaapp"),
        "googleMaps" to listOf("com.google.android.apps.maps"),
        "youtube" to listOf("com.google.android.youtube"),
        "mvtube" to listOf("com.mvtube.car"),
        "netflix" to listOf("com.netflix.ninja", "com.netflix.mediaclient"),
        "zingMp3" to listOf("com.zing.mp3"),
        "vtvGo" to listOf("vn.com.vtv.vtvgo"),
        "fptPlay" to listOf("vn.fpt.play", "com.fptplay.ottbox"),
        "spotify" to listOf("com.spotify.music"),
        "chrome" to listOf("com.android.chrome"),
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
                if (id == "mvtube" && ("mvtube" in low)) return pn
                if (id == "netflix" && ("netflix" in low)) return pn
                if (id == "zingMp3" && ("zing" in low)) return pn
                if (id == "vtvGo" && ("vtv" in low)) return pn
                if (id == "fptPlay" && ("fpt" in low)) return pn
                if (id == "spotify" && ("spotify" in low)) return pn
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

    // ===== Helpers nhận diện STT nghe nhầm (dùng cho cả 2 hàm resolve) =====
    private fun isGofa(n: String): Boolean {
        if ("gofa" in n || "go fa" in n) return true
        // "go pha" / "gau pha" / "gop pha" / "go fa" deaccented
        if (Regex("""\bg[ao]u?p?\s*pha\b""").containsMatchIn(n)) return true
        return false
    }
    private fun isNetflix(n: String): Boolean {
        if ("netflix" in n) return true
        // "net phlich" / "net flit" / "net phlit"
        if (Regex("""\bnet\s*(phl|fli|flix|flit)""").containsMatchIn(n)) return true
        return false
    }
    private fun isVtvGo(n: String): Boolean {
        if ("vtv" in n) return true
        if ("ve te ve" in n || "ve ti vi" in n || "vo te vo" in n) return true
        if (Regex("""\bv\s*t\s*v\b""").containsMatchIn(n)) return true
        return false
    }
    private fun isFptPlay(n: String): Boolean {
        if ("fpt" in n) return true
        if ("ep pe te" in n || "e pe te" in n) return true
        if (Regex("""\be\s*p\s*t\b""").containsMatchIn(n)) return true
        return false
    }
    private fun isZingMp3(n: String): Boolean {
        if ("zing" in n) return true
        if (Regex("""\b(zing|dinh)\s*mp\s*3\b""").containsMatchIn(n)) return true
        return false
    }
    private fun isSpotify(n: String): Boolean {
        if ("spotify" in n || "spotifi" in n) return true
        if (Regex("""\bspo""").containsMatchIn(n) && "ti" in n && ("phi" in n || "fai" in n || "fi" in n)) return true
        return false
    }
    private fun isMvtube(n: String): Boolean {
        val s = n.trim()
        if (s in setOf("mvtube", "mv tube", "mv tup", "mv túp", "không quảng cáo", "khong quang cao", "youtube không quảng cáo", "youtube khong quang cao")) return true
        if (Regex("""^(?:mo|mờ)\s*(?:ve|vê|về|v)\s*(?:tube|tub|tup|túp|tiup|tuyp)$""").matches(s)) return true
        if (Regex("""^(?:em|m)\s*(?:vi|vì|ve|vê)\s*(?:tube|tub|tup|túp|tiup|tuyp)$""").matches(s)) return true
        return false
    }

    // "vietmap" ngắn gọn đã đủ; mọi biến thể STT nghe nhầm live-> lai/líp/life/light đều chứa "vietmap" nên vẫn ăn.
    fun resolveNavAppId(raw: String?): String? {
        if (raw == null) return null
        val n = raw.lowercase().trim()
        if ("vietmap" in n || "viet map" in n) return "vietmapLive"
        if (isGofa(n)) return "gofa"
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
        if (isGofa(n)) return "gofa"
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
        if (isGofa(n)) return "gofa"
        if (isNetflix(n)) return "netflix"
        if (isVtvGo(n)) return "vtvGo"
        if (isFptPlay(n)) return "fptPlay"
        if (isZingMp3(n)) return "zingMp3"
        if (isSpotify(n)) return "spotify"
        if (isMvtube(n)) return "mvtube"
        return when (n) {
            "youtube", "you tube" -> "youtube"
            "mvtube", "mv tube", "mờ vê túp", "em vi túp" -> "mvtube"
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
        if (isGofa(n)) return "gofa"
        if (isNetflix(n)) return "netflix"
        if (isVtvGo(n)) return "vtvGo"
        if (isFptPlay(n)) return "fptPlay"
        if (isZingMp3(n)) return "zingMp3"
        if (isSpotify(n)) return "spotify"
        if (isMvtube(n)) return "mvtube"
        return when (n) {
            "youtube", "you tube" -> "youtube"
            "mvtube", "mv tube", "mo ve tup", "em vi tup" -> "mvtube"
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
