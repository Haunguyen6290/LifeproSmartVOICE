package com.lifepro.smartvoice.intent

import com.lifepro.smartvoice.apps.AppRegistry
import com.lifepro.smartvoice.places.PlaceCategories
import java.text.Normalizer

class RuleEngine {

    companion object {
        private val MN_REGEX = Regex("\\p{Mn}+")
        private val WS_REGEX = Regex("\\s+")
    }

    private fun deaccent(s: String): String {
        var r = Normalizer.normalize(s, Normalizer.Form.NFD)
        r = r.replace(MN_REGEX, "")
        r = r.replace('đ', 'd').replace('Đ', 'd').replace('Ð', 'd')
        return r
    }

    private fun original(source: String, deaccented: String, range: IntRange): String {
        if (source.length != deaccented.length) return deaccented.substring(range).trim()
        return source.substring(range.first, range.last + 1).trim()
    }

    private val notADestination = listOf(
        "bao xa", "bao lau", "bao nhieu", "o dau", "dau", "day", "do", "kia",
        "gi", "the nao", "kieu gi", "duong nao", "may gio"
    )

    private fun isRealDestination(raw: String): Boolean {
        val d = deaccent(raw).lowercase().trim()
        if (d.length < 2) return false
        if (d in notADestination) return false
        return true
    }

    fun parse(raw: String): VoiceIntent? {
        val collapsed = raw.trim().replace(WS_REGEX, " ")
        if (collapsed.isEmpty()) return null
        fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        val t = collapsed
        val tn = deaccent(collapsed)
        val key = tn.lowercase().trim()

        // ========== SEARCH YOUTUBE ==========
        rx("""^(?:mở|bật|phát|nghe|tìm)\s+(?:nhạc|bài hát|bài|video)?\s*(.+?)\s+(?:trên|bằng|với|qua)\s+youtube\s*$""")
            .find(t)?.let { val raw = it.groupValues[1].trim(); val q = withNhacIfGenre(stripMusicPrefix(raw)).ifEmpty { raw }; if (q.isNotEmpty() && q.length >= 2) return VoiceIntent.SearchYoutube(youtubeStripMusicSmart(q).ifEmpty { q }, isAutoPlayVerb(t)) }
        rx("""^(?:mo|bat|phat|nghe|tim)\s+(?:nhac|bai hat|bai|video)?\s*(.+?)\s+(?:tren|bang|voi|qua)\s+youtube\s*$""")
            .find(tn)?.let { val raw = it.groupValues[1].trim(); val q = withNhacIfGenre(stripMusicPrefixAscii(raw)).ifEmpty { raw }; if (q.isNotEmpty() && q.length >= 2) return VoiceIntent.SearchYoutube(youtubeStripMusicSmart(q).ifEmpty { q }, isAutoPlayVerb(tn)) }

        rx("""^(?:mở|bật|phát|nghe)\s+(?:nhạc|bài hát|bài|video)\s+(.+)\s*$""")
            .find(t)?.let { val q = it.groupValues[1].trim(); val cleaned = withNhacIfGenre(q.replace(Regex("^(nhạc|bài hát|bài|video)\\s+", RegexOption.IGNORE_CASE), "").trim()); if (cleaned.isNotEmpty() && cleaned.length >= 2) return VoiceIntent.SearchYoutube(cleaned) }
        rx("""^(?:mo|bat|phat|nghe)\s+(?:nhac|bai hat|bai|video)\s+(.+)\s*$""")
            .find(tn)?.let { val q = it.groupValues[1].trim(); val cleaned = withNhacIfGenre(q.replace(Regex("^(nhac|bai hat|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()); if (cleaned.isNotEmpty() && cleaned.length >= 2) return VoiceIntent.SearchYoutube(cleaned) }

        rx("""^tìm\s+nhạc\s+(.+?)(?:\s+(?:trên\s+)?youtube)?\s*$""").find(t)?.let {
            var q = it.groupValues[1].trim().replace(Regex("""\s+(?:trên\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+you\s+tube\s*$""", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                if (isGenreQuery(q)) return VoiceIntent.SearchYoutube("nhạc $q")
                return VoiceIntent.SearchYoutube(q)
            }
        }
        rx("""^tim\s+nhac\s+(.+?)(?:\s+(?:tren\s+)?youtube)?\s*$""").find(tn)?.let {
            var q = original(t, tn, it.groups[1]!!.range).trim().replace(Regex("""\s+(?:trên\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+(?:tren\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+you\s+tube\s*$""", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                if (isGenreQuery(q)) return VoiceIntent.SearchYoutube("nhạc $q")
                val smart = youtubeStripMusicSmart(q)
                if (smart.length >= 2) return VoiceIntent.SearchYoutube(smart)
                return VoiceIntent.SearchYoutube(q)
            }
        }
        rx("""^tìm\s+(.+?)\s+trên\s+youtube\s*$""").find(t)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q) }
        rx("""^tim\s+(.+?)\s+tren\s+youtube\s*$""").find(tn)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q) }
        rx("""^mở\s+youtube\s+tìm\s+(.+)\s*$""").find(t)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q) }
        rx("""^mo\s+youtube\s+tim\s+(.+)\s*$""").find(tn)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q) }
        rx("""^mo\s+youtube\s+(.+)\s*$""").find(tn)?.let {
            val rawQ = original(t, tn, it.groups[1]!!.range)
            if (rawQ.length >= 2) {
                val q = youtubeStripMusicSmart(rawQ)
                if (q.length >= 2) return VoiceIntent.SearchYoutube(q)
                if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q)
                return VoiceIntent.SearchYoutube(rawQ)
            }
        }

        parseYoutubeLoose(tn, t)?.let { return it }

        parseVolume(key)?.let { return it }
        parseBrightness(key, t)?.let { return it }
        parsePlaceSearch(tn, t)?.let { return it }
        parseNavigate(tn, t)?.let { return it }

        rx("""^(?:mở|bật|vào)\s+(.+)\s*$""").find(t)?.let { val name = it.groupValues[1].trim(); val appId = AppRegistry.resolveOpenAppId(name); if (appId != null) { if (appId == "settings") return VoiceIntent.OpenSettings; return VoiceIntent.OpenApp(appId) } }
        rx("""^(?:mo|bat|vao)\s+(.+)\s*$""").find(tn)?.let { val name = it.groupValues[1].trim(); val appId = AppRegistry.resolveOpenAppIdAscii(name); if (appId != null) { if (appId == "settings") return VoiceIntent.OpenSettings; return VoiceIntent.OpenApp(appId) } }

        if (rx("""^(?:mo|bat|vao)?\s*(?:cai dat\s+)?wifi\s*$""").matches(key) || rx("""^tat\s+wifi\s*$""").matches(key)) return VoiceIntent.OpenWifiSettings
        if (rx("""^(?:mo|bat|vao)?\s*(?:cai dat\s+)?bluetooth\s*$""").matches(key) || rx("""^cai dat\s+bluetooth\s*$""").matches(key)) return VoiceIntent.OpenBluetoothSettings
        if (rx("""^(?:mo|vao)?\s*cai dat\s+am\s*thanh\s*$""").matches(key) || rx("""^cai dat\s+am\s*luong\s*$""").matches(key)) return VoiceIntent.OpenSoundSettings
        if (rx("""^(?:mo|vao)?\s*cai dat\s+(?:man hinh|hien thi|do sang)\s*$""").matches(key)) return VoiceIntent.OpenDisplaySettings
        if (rx("""^(?:mo|vao)?\s*cai dat\s+(?:ung dung|app)\s*$""").matches(key)) return VoiceIntent.OpenAppSettings

        if (rx("""^(phat|choi)(\s+nhac)?\s*$""").matches(key)) return VoiceIntent.PlayMedia
        if (rx("""^(dung|tam dung)(\s+nhac)?\s*$""").matches(key)) return VoiceIntent.PauseMedia
        if (rx("""^(?:bai\s+)?tiep\s+theo\s*$""").matches(key) || key == "next") return VoiceIntent.NextMedia
        if (rx("""^bai\s+truoc(\s+do)?\s*$""").matches(key) || key == "previous") return VoiceIntent.PreviousMedia

        if (rx("""^ve\s+man\s*hinh\s*chinh\s*$""").matches(key) || key == "ve trang chu" || key == "home") return VoiceIntent.Home
        if (rx("""^quay\s*lai\s*$""").matches(key) || key == "back") return VoiceIntent.Back

        rx("""^mo\s+nhac\s+(.+)\s*$""").find(tn)?.let {
            val qRaw = original(t, tn, it.groups[1]!!.range)
            if (qRaw.length >= 2) {
                val q = youtubeStripMusicSmart(qRaw)
                val final = if (q.length >= 2) q else qRaw
                return VoiceIntent.SearchYoutube(final, true)
            }
        }

        return null
    }

    private fun stripMusicPrefix(q: String): String {
        return q.replace(Regex("^(nhạc|bài hát|bài|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
    }
    private fun stripMusicPrefixAscii(q: String): String {
        return q.replace(Regex("^(nhac|bai hat|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
    }
    private fun stripMusicPrefixAny(q: String): String {
        return q.replace(Regex("^(nhạc|nhac|bài hát|bai hat|bài|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
    }

    // Giữ "nhạc vàng/đỏ/bolero..." kể cả kèm đuôi "remix" -> "nhạc vàng remix"
    private fun isGenreQuery(q: String): Boolean {
        val low = deaccent(q).lowercase().trim()
        val single = Regex("^(do|vang|tre|tru tinh|tien chien|cach mang|bolero|sen|remix|edm|khong loi|hoa tau|acoustic|rap)$", RegexOption.IGNORE_CASE)
        if (single.matches(low)) return true
        val withRemix = Regex("^(do|vang|tre|tru tinh|tien chien|cach mang|bolero|sen|edm|khong loi|hoa tau|acoustic|rap)\\s+remix$", RegexOption.IGNORE_CASE)
        if (withRemix.matches(low)) return true
        val remixWithGenre = Regex("^(remix)\\s+(do|vang|tre|bolero|sen)$", RegexOption.IGNORE_CASE)
        if (remixWithGenre.matches(low)) return true
        return false
    }

    private fun withNhacIfGenre(q: String): String {
        val t = q.trim()
        if (t.isEmpty()) return t
        if (t.lowercase().startsWith("nhạc ") || t.lowercase().startsWith("nhac ")) return t
        if (isGenreQuery(t)) return "nhạc $t"
        return t
    }

    private fun isAutoPlayVerb(t: String): Boolean {
        val k = deaccent(t).lowercase().trim()
        return k.startsWith("mo ") || k.startsWith("bat ") || k.startsWith("phat ") || k.startsWith("nghe ")
    }

    private fun youtubeStripMusicSmart(q: String): String {
        val s = q.trim()
        val keep = Regex("^(nhạc|nhac)\\s+(đỏ|do|vàng|vang|trẻ|tre|trữ tình|tru tinh|tiền chiến|tien chien|cách mạng|cach mang|bolero|sến|sen|remix|edm|không lời|khong loi|hoà tấu|hoa tau|acoustic|rap)(\\s+remix)?\\b", RegexOption.IGNORE_CASE)
        if (keep.containsMatchIn(s)) return s
        val stripped = s.replace(Regex("^(nhạc|nhac|bài hát|bai hat|bài|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
        return withNhacIfGenre(stripped)
    }

    private fun parseYoutubeLoose(tn: String, t: String): VoiceIntent? {
        val keyLower = tn.lowercase()
        if (!keyLower.contains("youtube") && !keyLower.contains("you tube")) return null
        val ytRegex = Regex("""you\s*tube""", RegexOption.IGNORE_CASE)
        val m = ytRegex.find(tn) ?: return null
        val before = original(t, tn, IntRange(0, m.range.first - 1)).trim()
        val after = original(t, tn, IntRange(m.range.last + 1, tn.length - 1)).trim()
        var keyword = when {
            before.isEmpty() && after.isEmpty() -> ""
            before.isEmpty() -> after
            after.isEmpty() -> before
            else -> {
                val cleanBefore = before.replace(Regex("^(mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|cho tôi|cho toi|hãy|hay)\\s+", RegexOption.IGNORE_CASE), "").trim()
                val cleanAfter = after.replace(Regex("^(trên|tren|bằng|bang|với|voi|qua)\\s+", RegexOption.IGNORE_CASE), "").trim()
                when {
                    cleanBefore.isEmpty() -> cleanAfter
                    cleanAfter.isEmpty() -> cleanBefore
                    else -> "$cleanBefore $cleanAfter"
                }
            }
        }.trim()
        keyword = keyword.replace(Regex("""\s+(trên|tren|bằng|bang|với|voi|qua)\s*$""", RegexOption.IGNORE_CASE), "").trim()
        keyword = keyword.replace(Regex("^(mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem)\\s+", RegexOption.IGNORE_CASE), "").trim()
        val verbOnly = Regex("^(mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|cho tôi|cho toi)$", RegexOption.IGNORE_CASE)
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword)) return VoiceIntent.OpenApp("youtube")
        keyword = youtubeStripMusicSmart(keyword)
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword)) return VoiceIntent.OpenApp("youtube")
        return VoiceIntent.SearchYoutube(keyword, isAutoPlayVerb(t))
    }

    private fun resolveNavAppId(raw: String): String? {
        val id = AppRegistry.resolveNavAppId(raw)
        if (id != null) return id
        val id2 = AppRegistry.resolveNavAppIdAscii(raw)
        if (id2 != null) return id2
        return when (deaccent(raw).lowercase().trim()) {
            "vietmap", "vietmap live", "vietmaplive" -> "vietmapLive"
            "gofa" -> "gofa"
            "google maps", "google map", "maps", "map", "ban do", "googlemaps",
            "ban do google", "google" -> "googleMaps"
            else -> null
        }
    }

    // Thiếu giới từ: "... Hồ Gươm Vietmap" thì dest đang ngậm app ở đuôi — tách ra
    private fun stripTrailingNavApp(dest: String): Pair<String, String?> {
        val low = deaccent(dest).lowercase().trim()
        fun cut(suffix: String, id: String): Pair<String, String?>? {
            if (low.endsWith(suffix)) {
                val bare = dest.substring(0, dest.length - suffix.length).trim().trimEnd(',', '.', ' ')
                if (bare.length >= 2) return Pair(bare, id)
            }
            return null
        }
        cut(" vietmap live", "vietmapLive")?.let { return it }
        cut(" vietmaplive", "vietmapLive")?.let { return it }
        cut(" vietmap", "vietmapLive")?.let { return it }
        cut(" gofa", "gofa")?.let { return it }
        cut(" google maps", "googleMaps")?.let { return it }
        cut(" google map", "googleMaps")?.let { return it }
        if (low.endsWith(" ban do")) cut(" ban do", "googleMaps")?.let { return it }
        if (deaccent(dest).lowercase().trim().endsWith("bản đồ") || dest.lowercase().trim().endsWith("bản đồ")) {
            val idx = dest.lowercase().lastIndexOf("bản đồ")
            if (idx > 1) {
                val bare = dest.substring(0, idx).trim().trimEnd(',', '.', ' ')
                if (bare.length >= 2) return Pair(bare, "googleMaps")
            }
        }
        return Pair(dest, null)
    }

    private fun resolveAppWithTrailing(dest: String, appRaw: String?): Pair<String, String?> {
        appRaw?.let { r -> resolveNavAppId(r)?.let { id -> return Pair(dest, id) } }
        if (!appRaw.isNullOrBlank()) {
            val (b2, id2) = stripTrailingNavApp("$dest $appRaw")
            if (id2 != null) return Pair(b2, id2)
        }
        val (bare, id) = stripTrailingNavApp(dest)
        if (id != null) return Pair(bare, id)
        return Pair(dest, null)
    }

    private val appSuffix = """(?:\s+(?:bằng|với|qua|dùng)\s+(.+))?"""
    private val appSuffixAscii = """(?:\s+(?:bang|voi|qua|dung)\s+(.+))?"""

    private fun parseNavigate(tn: String, t: String): VoiceIntent? {
        fun rxN(p: String) = Regex(p, RegexOption.IGNORE_CASE)

        rxN("""^(?:cho tôi\s+|giúp tôi\s+|hãy\s+)?(?:dẫn đường|chỉ đường|tìm đường|điều hướng|đi)?\s*từ\s+(.+?)\s+(?:đến|tới|ra)\s+(.+?)$appSuffix\s*$""")
            .find(t)?.let {
                val origin = it.groupValues[1].trim()
                val dest = it.groupValues[2].trim()
                val appRaw = it.groupValues.getOrNull(3)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest) && origin.isNotEmpty()) {
                    val (bare, appId) = resolveAppWithTrailing(dest, appRaw)
                    return VoiceIntent.Navigate(bare, appId, origin)
                }
            }
        rxN("""^(?:cho toi\s+|giup toi\s+|hay\s+)?(?:dan duong|chi duong|tim duong|dieu huong|di)?\s*tu\s+(.+?)\s+(?:den|toi|ra)\s+(.+?)$appSuffixAscii\s*$""")
            .find(tn)?.let {
                val range1 = it.groups[1]!!.range
                val range2 = it.groups[2]!!.range
                val origin = original(t, tn, range1)
                val dest = original(t, tn, range2)
                val appRaw = it.groupValues.getOrNull(3)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest) && origin.isNotEmpty()) {
                    val (bare, appId) = resolveAppWithTrailing(dest, appRaw)
                    return VoiceIntent.Navigate(bare, appId, origin)
                }
            }

        val navVerbsPreview = """(?:chỉ đường|tìm đường)"""
        val navVerbsPreviewAscii = """(?:chi duong|tim duong)"""
        val navVerbsAuto = """(?:dẫn đường|điều hướng|đường|đưa tôi|chở tôi|dắt tôi|đưa|chở|dắt)"""
        val navVerbsAutoAscii = """(?:dan duong|dieu huong|duong|dua toi|cho toi|dat toi|dua|cho|dat)"""

        rxN("""^(?:cho tôi\s+|giúp tôi\s+|hãy\s+)?$navVerbsPreview\s+(?:đến|tới|ra|về)\s+(.+?)$appSuffix\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim()
                val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId, previewOnly = true) }
            }
        rxN("""^(?:cho toi\s+|giup toi\s+|hay\s+)?$navVerbsPreviewAscii\s+(?:den|toi|ra|ve)\s+(.+?)$appSuffixAscii\s*$""")
            .find(tn)?.let {
                val range = it.groups[1]!!.range
                val dest = original(t, tn, range)
                val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId, previewOnly = true) }
            }

        rxN("""^(?:cho tôi\s+|giúp tôi\s+|hãy\s+)?$navVerbsAuto\s+(?:đến|tới|ra|về)\s+(.+?)$appSuffix\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim()
                val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
            }
        rxN("""^(?:cho toi\s+|giup toi\s+|hay\s+)?$navVerbsAutoAscii\s+(?:den|toi|ra|ve)\s+(.+?)$appSuffixAscii\s*$""")
            .find(tn)?.let {
                val range = it.groups[1]!!.range
                val dest = original(t, tn, range)
                val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
            }

        rxN("""^cho\s+(?:tôi\s+)?biết\s+đường\s+(?:đến|tới|ra)\s+(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^cho\s+(?:toi\s+)?biet\s+duong\s+(?:den|toi|ra)\s+(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }

        rxN("""^làm\s+(?:sao|thế nào(?:\s+để)?)\s+(?:đến|tới)\s+(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^lam\s+(?:sao|the nao(?:\s+de)?)\s+(?:den|toi)\s+(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^(?:đến|tới)\s+(.+?)\s+đi\s+đường\s+nào\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }
        rxN("""^(?:den|toi)\s+(.+?)\s+di\s+duong\s+nao\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }
        rxN("""^đi\s+(.+?)\s+(?:kiểu gì|thế nào)\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }
        rxN("""^di\s+(.+?)\s+(?:kieu gi|the nao)\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }

        rxN("""^đường\s+(?:đến|tới|ra)\s+(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^duong\s+(?:den|toi|ra)\s+(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }

        rxN("""^đường\s+đi\s+(?:đến|tới|ra)?\s*(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^duong\s+di\s+(?:den|toi|ra)?\s*(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }

        rxN("""^(?:đi\s+)?(?:đến|tới)\s+(.+?)$appSuffix\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest) && dest.length >= 3 && !dest.equals("cài đặt", true)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
            }
        rxN("""^(?:di\s+)?(?:den|toi)\s+(.+?)$appSuffixAscii\s*$""")
            .find(tn)?.let {
                val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest) && dest.length >= 3 && !deaccent(dest).equals("cai dat", true)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
            }
        rxN("""^đi\s+(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest) && dest.length >= 3) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^di\s+(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest) && dest.length >= 3) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }

        rxN("""^mở\s+(?:bản đồ|maps?|google maps?|vietmap(?:\s+live)?|gofa)\s+(?:dẫn|chỉ|đến|tới).*(?:đến|tới)\s+(.+)\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }
        rxN("""^mo\s+(?:ban do|maps?|google maps?|vietmap(?:\s+live)?|gofa)\s+(?:dan|chi|den|toi).*(?:den|toi)\s+(.+)\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); if (isRealDestination(dest)) return VoiceIntent.Navigate(dest, null)
        }

        return null
    }

    private fun parsePlaceSearch(tn: String, t: String): VoiceIntent? {
        fun rxN(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        val findVerb = rxN("""^(?:tìm|kiếm)\s+(.+)\s*$""").find(t) ?: rxN("""^(?:tim|kiem)\s+(.+)\s*$""").find(tn)
        val body = findVerb?.groupValues?.getOrNull(1)?.trim() ?: return null
        val category = PlaceCategories.match(deaccent(body), body) ?: return null
        val location = rxN("""(?:^|\s)(?:ở|tại)\s+(.+?)\s*$""").find(t)?.groupValues?.getOrNull(1)?.trim()
            ?: rxN("""(?:^|\s)(?:o|tai)\s+(.+?)\s*$""").find(tn)?.let { original(t, tn, it.groups[1]!!.range) }
        return VoiceIntent.SearchPlace(category.query, location?.takeIf { it.isNotEmpty() })
    }

    private val volumeUpPhrases = setOf(
        "tang am luong", "tang am luong nhieu", "to len", "to hon", "lon len", "lon hon",
        "mo to len", "mo to", "tang tieng", "tang volume", "volume len"
    )
    private val volumeDownPhrases = setOf(
        "giam am luong", "giam am luong nhieu", "nho lai", "nho hon", "nho tieng",
        "bot tieng", "giam tieng", "hoi nho lai", "volume xuong", "giam volume"
    )
    private val volumeMaxPhrases = setOf(
        "am luong toi da", "mo am luong toi da", "tang am luong toi da", "to nhat",
        "to toi da", "volume toi da", "mo to nhat", "am luong lon nhat"
    )
    private val volumeMinPhrases = setOf(
        "am luong nho nhat", "giam am luong nho nhat", "am luong toi thieu", "nho nhat",
        "volume nho nhat", "am luong be nhat"
    )
    private val mutePhrases = setOf("tat tieng", "tat am", "mute", "cam mic", "im lang")

    private fun parseVolume(key: String): VoiceIntent? {
        if (key in volumeMaxPhrases) return VoiceIntent.VolumeMax
        if (key in volumeMinPhrases) return VoiceIntent.VolumeMin
        if (key in mutePhrases) return VoiceIntent.Mute
        if (key in volumeUpPhrases) return VoiceIntent.VolumeUp
        if (key in volumeDownPhrases) return VoiceIntent.VolumeDown
        return null
    }

    private val brightnessUpPhrasesAscii = setOf(
        "tang do sang", "tang do sang nhieu", "sang len", "sang hon", "mo sang len"
    )
    private val brightnessDownPhrasesAscii = setOf(
        "giam do sang", "giam do sang nhieu", "bot sang", "giam sang"
    )
    private val brightnessMaxPhrasesAscii = setOf(
        "do sang toi da", "tang do sang toi da", "sang nhat", "man hinh sang nhat"
    )
    private val brightnessMinPhrasesAscii = setOf(
        "do sang toi thieu", "do sang nho nhat", "giam do sang toi thieu",
        "giam do sang nho nhat", "man hinh toi thieu"
    )
    private val brightnessDownPhrasesAccented = setOf("tối đi", "tối hơn", "màn hình tối đi", "mờ đi", "mờ màn hình")
    private val brightnessMinPhrasesAccented = setOf("tối nhất", "màn hình tối nhất", "để tối nhất", "mờ nhất")

    private fun parseBrightness(key: String, t: String): VoiceIntent? {
        val tLower = t.lowercase().trim()
        if (key in brightnessMinPhrasesAscii || tLower in brightnessMinPhrasesAccented) return VoiceIntent.BrightnessMin
        if (key in brightnessMaxPhrasesAscii) return VoiceIntent.BrightnessMax
        if (key in brightnessUpPhrasesAscii) return VoiceIntent.BrightnessUp
        if (key in brightnessDownPhrasesAscii) return VoiceIntent.BrightnessDown
        if (tLower in brightnessDownPhrasesAccented) return VoiceIntent.BrightnessDown
        return null
    }
}
