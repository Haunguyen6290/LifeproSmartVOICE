package com.lifepro.smartvoice.intent

class RuleEngine {

    fun parse(raw: String): VoiceIntent? {
        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
        if (collapsed.isEmpty()) return null
        fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        val text = collapsed // giữ nguyên chữ hoa để capture query/destination đúng

        // --- OPEN_APP ---
        rx("""^mở\s+(youtube)$""").find(text)?.let { return VoiceIntent.OpenApp("youtube") }
        rx("""^mở\s+(google\s*maps?|maps?|bản đồ)$""").find(text)?.let { return VoiceIntent.OpenApp("googleMaps") }
        rx("""^mở\s+(vietmap(\s*live)?)$""").find(text)?.let { return VoiceIntent.OpenApp("vietmapLive") }
        rx("""^mở\s+gofa$""").find(text)?.let { return VoiceIntent.OpenApp("gofa") }
        rx("""^mở\s+cài đặt$""").find(text)?.let { return VoiceIntent.OpenSettings }

        // --- SEARCH YOUTUBE: tìm nhạc ... trước để không nuốt prefix "nhạc" ---
        rx("""^tìm\s+nhạc\s+(.+?)(?:\s+trên\s+youtube)?$""").find(text)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }
        rx("""^tìm\s+(.+?)\s+trên\s+youtube$""").find(text)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }

        // --- NAVIGATE: dẫn đường đến/tới ... [bằng ...] ---
        rx("""^dẫn đường\s+(?:đến|tới)\s+(.+?)(?:\s+bằng\s+(.+))?$""").find(text)?.let {
            val dest = it.groupValues[1].trim()
            val appRaw = it.groupValues[2].trim().ifEmpty { null }
            if (dest.isNotEmpty()) {
                val appId = appRaw?.let { raw2 -> resolveNavAppId(raw2) }
                return VoiceIntent.Navigate(dest, appId)
            }
        }
        // chỉ đường
        rx("""^chỉ đường\s+(?:đến|tới)\s+(.+?)(?:\s+bằng\s+(.+))?$""").find(text)?.let {
            val dest = it.groupValues[1].trim()
            val appRaw = it.groupValues[2].trim().ifEmpty { null }
            if (dest.isNotEmpty()) return VoiceIntent.Navigate(dest, appRaw?.let { r -> resolveNavAppId(r) })
        }

        // --- VOLUME ---
        if (rx("""^tăng\s+âm\s*lượng$""").matches(text)) return VoiceIntent.VolumeUp
        if (rx("""^giảm\s+âm\s*lượng$""").matches(text)) return VoiceIntent.VolumeDown
        if (rx("""^tắt\s+tiếng$""").matches(text) || rx("""^tắt\s+âm$""").matches(text)) return VoiceIntent.Mute

        // --- MEDIA ---
        if (rx("""^(phát|chơi)\s+(nhạc|nhac)?$""").matches(text) || text.equals("phát nhạc", true) || text.equals("phát", true)) return VoiceIntent.PlayMedia
        if (rx("""^(dừng|tạm dừng).*$""").matches(text)) return VoiceIntent.PauseMedia
        if (rx("""^bài\s+tiếp\s+theo$""").matches(text) || text.equals("tiếp theo", true) || text.equals("next", true)) return VoiceIntent.NextMedia
        if (rx("""^bài\s+trước(\s+đó)?$""").matches(text) || text.equals("bài trước", true)) return VoiceIntent.PreviousMedia

        // --- SYSTEM ---
        if (rx("""^về\s+màn\s*hình\s*chính$""").matches(text) || text.equals("về trang chủ", true) || text.equals("home", true)) return VoiceIntent.Home
        if (rx("""^quay\s*lại$""").matches(text) || text.equals("back", true)) return VoiceIntent.Back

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
