package com.lifepro.smartvoice.intent

class RuleEngine {

    fun parse(raw: String): VoiceIntent? {
        val text = IntentParser.normalize(raw)
        if (text.isEmpty()) return null

        // --- OPEN_APP ---
        Regex("""^mở\s+(youtube)$""").find(text)?.let { return VoiceIntent.OpenApp("youtube") }
        Regex("""^mở\s+(google\s*maps?|maps?|bản đồ)$""").find(text)?.let { return VoiceIntent.OpenApp("googleMaps") }
        Regex("""^mở\s+(vietmap(\s*live)?)$""").find(text)?.let { return VoiceIntent.OpenApp("vietmapLive") }
        Regex("""^mở\s+gofa$""").find(text)?.let { return VoiceIntent.OpenApp("gofa") }
        Regex("""^mở\s+cài đặt$""").find(text)?.let { return VoiceIntent.OpenSettings }

        // --- SEARCH YOUTUBE: tìm ... trên youtube / tìm nhạc ... ---
        Regex("""^tìm\s+(.+?)\s+trên\s+youtube$""").find(text)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }
        Regex("""^tìm\s+nhạc\s+(.+?)(?:\s+trên\s+youtube)?$""").find(text)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }

        // --- NAVIGATE: dẫn đường đến/tới ... [bằng ...] ---
        Regex("""^dẫn đường\s+(?:đến|tới)\s+(.+?)(?:\s+bằng\s+(.+))?$""").find(text)?.let {
            val dest = it.groupValues[1].trim()
            val appRaw = it.groupValues[2].trim().ifEmpty { null }
            if (dest.isNotEmpty()) {
                val appId = appRaw?.let { raw -> resolveNavAppId(raw) }
                return VoiceIntent.Navigate(dest, appId)
            }
        }
        // chỉ đường
        Regex("""^chỉ đường\s+(?:đến|tới)\s+(.+?)(?:\s+bằng\s+(.+))?$""").find(text)?.let {
            val dest = it.groupValues[1].trim()
            val appRaw = it.groupValues[2].trim().ifEmpty { null }
            if (dest.isNotEmpty()) return VoiceIntent.Navigate(dest, appRaw?.let { r -> resolveNavAppId(r) })
        }

        // --- VOLUME ---
        if (Regex("""^tăng\s+âm\s*lượng$""").matches(text)) return VoiceIntent.VolumeUp
        if (Regex("""^giảm\s+âm\s*lượng$""").matches(text)) return VoiceIntent.VolumeDown
        if (Regex("""^tắt\s+tiếng$""").matches(text) || Regex("""^tắt\s+âm$""").matches(text)) return VoiceIntent.Mute

        // --- MEDIA ---
        if (Regex("""^(phát|chơi)\s+(nhạc|nhac)?$""").matches(text) || text == "phát nhạc" || text == "phát") return VoiceIntent.PlayMedia
        if (Regex("""^(dừng|tạm dừng).*$""").matches(text)) return VoiceIntent.PauseMedia
        if (Regex("""^bài\s+tiếp\s+theo$""").matches(text) || text == "tiếp theo" || text == "next") return VoiceIntent.NextMedia
        if (Regex("""^bài\s+trước(\s+đó)?$""").matches(text) || text == "bài trước") return VoiceIntent.PreviousMedia

        // --- SYSTEM ---
        if (Regex("""^về\s+màn\s*hình\s*chính$""").matches(text) || text == "về trang chủ" || text == "home") return VoiceIntent.Home
        if (Regex("""^quay\s*lại$""").matches(text) || text == "back") return VoiceIntent.Back

        return null
    }

    private fun resolveNavAppId(raw: String): String? {
        return when (raw.lowercase().trim()) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "bản đồ", "googlemaps", "map" -> "googleMaps"
            else -> null
        }
    }
}
