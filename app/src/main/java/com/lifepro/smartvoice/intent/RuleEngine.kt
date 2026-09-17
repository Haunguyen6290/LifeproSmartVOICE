package com.lifepro.smartvoice.intent

import com.lifepro.smartvoice.apps.AppRegistry

class RuleEngine {

    fun parse(raw: String): VoiceIntent? {
        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
        if (collapsed.isEmpty()) return null
        fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        val t = collapsed

        // ========== SEARCH YOUTUBE (ưu tiên trước OPEN_APP để "mở nhạc ... youtube" không nuốt) ==========
        // Dạng 1: (mở|bật|phát|nghe|tìm) [nhạc|bài hát|bài|video] <query> [trên|bằng|với|qua] youtube
        rx("""^(?:mở|bật|phát|nghe|tìm)\s+(?:nhạc|bài hát|bài|video)?\s*(.+?)\s+(?:trên|bằng|với|qua)\s+youtube\s*$""")
            .find(t)?.let {
                val q = stripMusicPrefix(it.groupValues[1].trim())
                if (q.isNotEmpty() && q.length >= 2) return VoiceIntent.SearchYoutube(q)
            }
        // Dạng 2: (mở|bật|phát|nghe) [nhạc|bài hát|bài|video] <query>  (ngầm youtube nếu có từ nhạc/bài)
        rx("""^(?:mở|bật|phát|nghe)\s+(?:nhạc|bài hát|bài|video)\s+(.+)\s*$""")
            .find(t)?.let {
                val q = it.groupValues[1].trim()
                // loại "nhạc" dư nếu query bắt đầu bằng "nhạc"
                val cleaned = q.replace(Regex("^(nhạc|bài hát|bài|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
                if (cleaned.isNotEmpty() && cleaned.length >= 2) return VoiceIntent.SearchYoutube(cleaned)
            }
        // Dạng 3: tìm nhạc <query> [trên youtube]  (đã có nhưng giữ)
        rx("""^tìm\s+nhạc\s+(.+?)(?:\s+trên\s+youtube)?\s*$""").find(t)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }
        rx("""^tìm\s+(.+?)\s+trên\s+youtube\s*$""").find(t)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }
        // Dạng 4: mở youtube tìm <query>
        rx("""^mở\s+youtube\s+tìm\s+(.+)\s*$""").find(t)?.let {
            val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
        }

        // ========== NAVIGATE (đa dạng) ==========
        // Ưu tiên bắt NAVIGATE trước khi check "mở bản đồ" đơn thuần
        // Mẫu gộp: [cho tôi|giúp tôi|hãy] [dẫn đường|chỉ đường|tìm đường|điều hướng|đi|đưa tôi|chở tôi] (đến|tới|ra) <dest> [bằng|với|qua|dùng <app>]
        val navVerbs = "(?:dẫn đường|chỉ đường|tìm đường|điều hướng)"
        val navPre = "(?:cho tôi|giúp tôi|hãy|đi|đưa tôi|chở tôi|chạy)?\\s*"
        // Dạng chuẩn có động từ dẫn/chỉ
        rx("""^(?:cho tôi\s+|giúp tôi\s+|hãy\s+)?$navVerbs\s+(?:đến|tới|ra)\s+(.+?)(?:\s+(?:bằng|với|qua|dùng)\s+(.+))?\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim(); val appRaw = it.groupValues[2].trim().ifEmpty { null }
                if (dest.isNotEmpty() && dest.length >= 2) return VoiceIntent.Navigate(dest, appRaw?.let { r -> resolveNavAppId(r) })
            }
        // Dạng tắt: đi đến / đi tới / đến / tới <dest> [bằng app] — chỉ khi có "đi/đến/tới" đầu câu
        rx("""^(?:đi\s+)?(?:đến|tới)\s+(.+?)(?:\s+(?:bằng|với|qua|dùng)\s+(.+))?\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim(); val appRaw = it.groupValues[2].trim().ifEmpty { null }
                // tránh nuốt "đến cài đặt" hay câu quá ngắn
                if (dest.isNotEmpty() && dest.length >= 3 && !dest.equals("cài đặt", true)) {
                    // chỉ coi là NAVIGATE nếu dest trông như địa danh (≥2 ký tự, không phải 1 từ hệ thống)
                    return VoiceIntent.Navigate(dest, appRaw?.let { r -> resolveNavAppId(r) })
                }
            }
        // Dạng: mở bản đồ dẫn đến ... / mở bản đồ chỉ đường tới ...
        rx("""^mở\s+(?:bản đồ|maps?|google maps?)\s+(?:dẫn|chỉ).*(?:đến|tới)\s+(.+)\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim(); if (dest.isNotEmpty()) return VoiceIntent.Navigate(dest, null)
            }

        // ========== OPEN APP (mở rộng) ==========
        rx("""^(?:mở|bật|vào)\s+(.+)\s*$""").find(t)?.let {
            val name = it.groupValues[1].trim()
            // nếu đã bắt youtube search ở trên thì không tới đây; còn lại thử map app
            val appId = AppRegistry.resolveOpenAppId(name)
            if (appId != null) {
                if (appId == "settings") return VoiceIntent.OpenSettings
                return VoiceIntent.OpenApp(appId)
            }
        }

        // ========== SETTINGS CON ==========
        // wifi
        if (rx("""^(?:mở|bật|vào)?\s*(?:cài đặt\s+)?wifi\s*$""").matches(t) ||
            rx("""^(?:mở|bật)\s+wifi\s*$""").matches(t) ||
            rx("""^tắt\s+wifi\s*$""").matches(t)) return VoiceIntent.OpenWifiSettings
        if (rx("""^cài đặt\s+wifi\s*$""").matches(t)) return VoiceIntent.OpenWifiSettings
        // bluetooth
        if (rx("""^(?:mở|bật|vào)?\s*(?:cài đặt\s+)?bluetooth\s*$""").matches(t) ||
            rx("""^cài đặt\s+bluetooth\s*$""").matches(t)) return VoiceIntent.OpenBluetoothSettings
        // âm thanh
        if (rx("""^(?:mở|vào)?\s*cài đặt\s+âm\s*thanh\s*$""").matches(t) ||
            rx("""^cài đặt\s+âm\s*lượng\s*$""").matches(t)) return VoiceIntent.OpenSoundSettings
        // màn hình / hiển thị
        if (rx("""^(?:mở|vào)?\s*cài đặt\s+(?:màn hình|hiển thị|độ sáng)\s*$""").matches(t)) return VoiceIntent.OpenDisplaySettings
        // ứng dụng
        if (rx("""^(?:mở|vào)?\s*cài đặt\s+(?:ứng dụng|app)\s*$""").matches(t)) return VoiceIntent.OpenAppSettings

        // ========== VOLUME ==========
        if (rx("""^tăng\s+âm\s*lượng(\s+nhiều)?\s*$""").matches(t)) return VoiceIntent.VolumeUp
        if (rx("""^giảm\s+âm\s*lượng(\s+nhiều)?\s*$""").matches(t)) return VoiceIntent.VolumeDown
        if (rx("""^(?:âm lượng\s+)?tối đa\s*$""").matches(t) || rx("""^mở\s+âm\s*lượng\s+tối đa\s*$""").matches(t) ||
            rx("""^tăng\s+âm\s*lượng\s+tối đa\s*$""").matches(t)) return VoiceIntent.VolumeMax
        if (rx("""^(?:âm lượng\s+)?nhỏ nhất\s*$""").matches(t) || rx("""^giảm\s+âm\s*lượng\s+nhỏ nhất\s*$""").matches(t) ||
            rx("""^âm lượng\s+tối thiểu\s*$""").matches(t)) return VoiceIntent.VolumeMin
        if (rx("""^tắt\s+tiếng\s*$""").matches(t) || rx("""^tắt\s+âm\s*$""").matches(t) || rx("""^mute\s*$""").matches(t)) return VoiceIntent.Mute

        // ========== BRIGHTNESS ==========
        if (rx("""^tăng\s+độ\s*sáng(\s+nhiều)?\s*$""").matches(t)) return VoiceIntent.BrightnessUp
        if (rx("""^giảm\s+độ\s*sáng(\s+nhiều)?\s*$""").matches(t)) return VoiceIntent.BrightnessDown
        if (rx("""^độ\s*sáng\s+tối đa\s*$""").matches(t) || rx("""^tăng\s+độ\s*sáng\s+tối đa\s*$""").matches(t)) return VoiceIntent.BrightnessMax
        if (rx("""^độ\s*sáng\s+nhỏ nhất\s*$""").matches(t) || rx("""^độ\s*sáng\s+tối thiểu\s*$""").matches(t) ||
            rx("""^giảm\s+độ\s*sáng\s+nhỏ nhất\s*$""").matches(t)) return VoiceIntent.BrightnessMin

        // ========== MEDIA ==========
        if (rx("""^(phát|chơi)\s+(nhạc|nhac)?\s*$""").matches(t) || t.equals("phát nhạc", true) || t.equals("phát", true)) return VoiceIntent.PlayMedia
        if (rx("""^(dừng|tạm dừng).*$""").matches(t)) return VoiceIntent.PauseMedia
        if (rx("""^bài\s+tiếp\s+theo\s*$""").matches(t) || t.equals("tiếp theo", true) || t.equals("next", true)) return VoiceIntent.NextMedia
        if (rx("""^bài\s+trước(\s+đó)?\s*$""").matches(t) || t.equals("bài trước", true)) return VoiceIntent.PreviousMedia

        // ========== SYSTEM ==========
        if (rx("""^về\s+màn\s*hình\s*chính\s*$""").matches(t) || t.equals("về trang chủ", true) || t.equals("home", true)) return VoiceIntent.Home
        if (rx("""^quay\s*lại\s*$""").matches(t) || t.equals("back", true)) return VoiceIntent.Back

        return null
    }

    private fun stripMusicPrefix(q: String): String {
        return q.replace(Regex("^(nhạc|bài hát|bài|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
    }

    private fun resolveNavAppId(raw: String): String? {
        val id = AppRegistry.resolveNavAppId(raw)
        if (id != null) return id
        return when (raw.lowercase().trim()) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "bản đồ", "googlemaps", "map" -> "googleMaps"
            else -> null
        }
    }
}
