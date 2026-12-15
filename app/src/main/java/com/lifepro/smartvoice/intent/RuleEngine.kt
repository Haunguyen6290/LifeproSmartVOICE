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

    // V2.6.5: chữ đi sau "đi/đến/tới" nhưng KHÔNG phải nơi chốn ("đi ngủ", "đến giờ", "tới bài tiếp theo"...)
    private val notADestinationExact = setOf(
        "ngu", "choi", "an", "uong", "gio", "lam", "hoc", "tam", "nhau", "dao", "bo", "thang", "tiep", "luon",
        "ngay", "thoi", "nao", "cai dat", "man hinh chinh", "man hinh", "trang chu", "nhac", "video", "youtube",
        "an com", "an trua", "an toi", "an sang", "ngu thoi", "choi thoi", "lam viec", "nghi", "nghi ngoi"
    )
    private val notADestinationPrefix = listOf("bai ", "kenh ", "phan tiep", "tap ", "cai dat", "man hinh chinh")

    private fun isRealDestination(raw: String): Boolean {
        val d = deaccent(raw).lowercase().trim()
        if (d.length < 2) return false
        if (d in notADestination) return false
        if (d in notADestinationExact) return false
        if (notADestinationPrefix.any { d.startsWith(it) }) return false
        if (d.contains("tiep theo")) return false
        return true
    }

    // V2.6.5: STT hay nghe nhầm "YouTube" -> "du túp", "diu túp", "giu túp", "you tub"... Đưa hết về "youtube".
    private val YT_MISHEARD = Regex("""\b(?:you|yu|iu|diu|du|giu|ziu|dziu)\s*(?:tube|tub|tup|tuyp|tiup|tiub|túp|típ)(?:\s*bo)?\b""", RegexOption.IGNORE_CASE)

    // V3.0.2 + V3.0.3: STT hay nghe "MVtube" -> "mờ vê túp", "em vi túp", "mv tube"...
    // và từ khóa thuần Việt: "(youtube) không quảng cáo" / "ko quảng cáo" -> đưa hết về "mvtube".
    private val MVTUBE_MISHEARD = Regex(
        """\b(?:(?:youtube\s+)?(?:khong|ko)\s+quan[g]?\s*cao|(?:mv|m\s*v|mo\s*ve|em\s*vi|em\s*ve|m\s*vi)\s*(?:tube|tub|tup|tuyp|tiup|tiub|tip))\b""",
        RegexOption.IGNORE_CASE
    )

    private fun normalizeMvtube(s: String): String {
        val d = deaccent(s)
        if (d.length != s.length) return s
        val matches = MVTUBE_MISHEARD.findAll(d).toList()
        if (matches.isEmpty()) return s
        val sb = StringBuilder(s)
        for (m in matches.asReversed()) sb.replace(m.range.first, m.range.last + 1, "mvtube")
        return sb.toString()
    }

    private fun normalizeYoutube(s: String): String {
        // So khớp trên bản không dấu để bắt cả "du túp" lẫn "du tup", rồi cắt đúng vị trí trên câu gốc
        val d = deaccent(s)
        if (d.length != s.length) return s
        val matches = YT_MISHEARD.findAll(d).toList()
        if (matches.isEmpty()) return s
        val sb = StringBuilder(s)
        for (m in matches.asReversed()) sb.replace(m.range.first, m.range.last + 1, "youtube")
        return sb.toString()
    }

    fun parse(raw: String): VoiceIntent? {
        // V2.6.5: bỏ lời lịch sự "cho tôi/giúp tôi/hãy" trước động từ nghe/xem/mở... (xét trên câu CÓ dấu).
        // Nếu không, bản không dấu "cho toi nghe X" bị regex dẫn đường hiểu thành "chở tới nghe X".
        // Chạy normalizeYoutube trước để "du túp không quảng cáo" -> "youtube không quảng cáo" -> "mvtube".
        val collapsed = normalizeMvtube(normalizeYoutube(raw.trim().replace(WS_REGEX, " ")))
            .replace(Regex("""^(?:(?:cho tôi|giúp tôi|hãy)\s+)+(?=(?:nghe|xem|mở|bật|phát|tìm)\s)""", RegexOption.IGNORE_CASE), "")
        if (collapsed.isEmpty()) return null
        fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        val t = collapsed
        val tn = deaccent(collapsed)
        val key = tn.lowercase().trim()

        // V2.6.5: "tới/sang/chuyển/phát bài tiếp theo", "quay lại bài trước" là lệnh nhạc — xét TRƯỚC YouTube
        // (nếu không "phát bài tiếp theo" bị tìm YouTube) và trước dẫn đường ("tới bài tiếp theo" bị mở Maps)
        if (rx("""^(?:toi|sang|qua|chuyen|chuyen sang|cho|mo|bat|phat|nghe)\s+(?:bai\s+)?(?:tiep theo|tiep|sau)\s*$""").matches(key)) return VoiceIntent.NextMedia
        if (rx("""^(?:ve|quay ve|quay lai|lui ve|tro ve|chuyen ve|mo|bat|phat|nghe)\s+(?:lai\s+)?bai\s+(?:truoc|truoc do|cu)\s*$""").matches(key)) return VoiceIntent.PreviousMedia

        // V2.6.8: mở app (GOFA/Netflix/VTV Go/FPT Play/Zing/Spotify/MVtube...) phải xét TRƯỚC YouTube
        // để "mở gâu pha / nét phlích / vê tê vê gô / mờ vê túp / em vi túp" không bị rơi vào YouTube fallback hay wifi
        rx("""^(?:mở|bật|vào)\s+(.+)\s*$""").find(t)?.let { val name = it.groupValues[1].trim(); val appId = AppRegistry.resolveOpenAppId(name); if (appId != null) { if (appId == "settings") return VoiceIntent.OpenSettings; return VoiceIntent.OpenApp(appId) } }
        rx("""^(?:mo|bat|vao)\s+(.+)\s*$""").find(tn)?.let { val name = it.groupValues[1].trim(); val appId = AppRegistry.resolveOpenAppIdAscii(name); if (appId != null) { if (appId == "settings") return VoiceIntent.OpenSettings; return VoiceIntent.OpenApp(appId) } }

        // ========== V3.0.2: MVTUBE (mờ vê túp / em vi túp) ==========
        parseMvtube(tn, t)?.let { return it }

        // ========== SEARCH YOUTUBE ==========
        rx("""^(?:mở|bật|phát|nghe|tìm|xem)\s+(?:nhạc|bài hát|bài|video)?\s*(.+?)\s+(?:trên|bằng|với|qua)\s+youtube\s*$""")
            .find(t)?.let { val raw = it.groupValues[1].trim(); val q = withNhacIfGenre(stripMusicPrefix(raw)).ifEmpty { raw }; if (q.isNotEmpty() && q.length >= 2) return VoiceIntent.SearchYoutube(youtubeStripMusicSmart(q).ifEmpty { q }, isAutoPlayVerb(t), "youtube") }
        rx("""^(?:mo|bat|phat|nghe|tim|xem)\s+(?:nhac|bai hat|bai|video)?\s*(.+?)\s+(?:tren|bang|voi|qua)\s+youtube\s*$""")
            .find(tn)?.let { val raw = it.groupValues[1].trim(); val q = withNhacIfGenre(stripMusicPrefixAscii(raw)).ifEmpty { raw }; if (q.isNotEmpty() && q.length >= 2) return VoiceIntent.SearchYoutube(youtubeStripMusicSmart(q).ifEmpty { q }, isAutoPlayVerb(tn), "youtube") }

        rx("""^(?:mở|bật|phát|nghe)\s+(?:nhạc|bài hát|bài|video)\s+(.+)\s*$""")
            .find(t)?.let { val q = it.groupValues[1].trim(); val cleaned = withNhacIfGenre(q.replace(Regex("^(nhạc|bài hát|bài|video)\\s+", RegexOption.IGNORE_CASE), "").trim()); if (cleaned.isNotEmpty() && cleaned.length >= 2) return VoiceIntent.SearchYoutube(cleaned, true) }
        rx("""^(?:mo|bat|phat|nghe)\s+(?:nhac|bai hat|bai|video)\s+(.+)\s*$""")
            .find(tn)?.let { val q = it.groupValues[1].trim(); val cleaned = withNhacIfGenre(q.replace(Regex("^(nhac|bai hat|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()); if (cleaned.isNotEmpty() && cleaned.length >= 2) return VoiceIntent.SearchYoutube(cleaned, true) }

        val explicitYtApp = if (tn.lowercase().contains("youtube") || tn.lowercase().contains("you tube")) "youtube" else null
        rx("""^tìm\s+nhạc\s+(.+?)(?:\s+(?:trên\s+)?youtube)?\s*$""").find(t)?.let {
            var q = it.groupValues[1].trim().replace(Regex("""\s+(?:trên\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+you\s+tube\s*$""", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                if (isGenreQuery(q)) return VoiceIntent.SearchYoutube("nhạc $q", false, explicitYtApp)
                return VoiceIntent.SearchYoutube(q, false, explicitYtApp)
            }
        }
        rx("""^tim\s+nhac\s+(.+?)(?:\s+(?:tren\s+)?youtube)?\s*$""").find(tn)?.let {
            var q = original(t, tn, it.groups[1]!!.range).trim().replace(Regex("""\s+(?:trên\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+(?:tren\s+)?youtube\s*$""", RegexOption.IGNORE_CASE), "").trim()
                .replace(Regex("""\s+you\s+tube\s*$""", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                if (isGenreQuery(q)) return VoiceIntent.SearchYoutube("nhạc $q", false, explicitYtApp)
                val smart = youtubeStripMusicSmart(q)
                if (smart.length >= 2) return VoiceIntent.SearchYoutube(smart, false, explicitYtApp)
                return VoiceIntent.SearchYoutube(q, false, explicitYtApp)
            }
        }
        rx("""^tìm\s+(.+?)\s+trên\s+youtube\s*$""").find(t)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q, false, "youtube") }
        rx("""^tim\s+(.+?)\s+tren\s+youtube\s*$""").find(tn)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q, false, "youtube") }
        rx("""^mở\s+youtube\s+tìm\s+(.+)\s*$""").find(t)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q, false, "youtube") }
        rx("""^mo\s+youtube\s+tim\s+(.+)\s*$""").find(tn)?.let { val q = it.groupValues[1].trim(); if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q, false, "youtube") }
        rx("""^mo\s+youtube\s+(.+)\s*$""").find(tn)?.let {
            val rawQ = original(t, tn, it.groups[1]!!.range)
            if (rawQ.length >= 2) {
                val q = youtubeStripMusicSmart(rawQ)
                if (q.length >= 2) return VoiceIntent.SearchYoutube(q, true, "youtube")
                if (q.isNotEmpty()) return VoiceIntent.SearchYoutube(q, true, "youtube")
                return VoiceIntent.SearchYoutube(rawQ, true, "youtube")
            }
        }

        parseYoutubeLoose(tn, t)?.let { return it }

        parseVolume(key)?.let { return it }
        parseBrightness(key, t)?.let { return it }
        parsePlaceSearch(tn, t)?.let { return it }
        parsePlaceNoVerb(tn, t)?.let { return it }
        parseNavigate(tn, t)?.let { return it }

        parseNavigate(tn, t)?.let { return it }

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

        parseYoutubeFallback(tn, t)?.let { return it }

        return null
    }

    // ========== V2.6.5: YOUTUBE DỰ PHÒNG (nhóm 2) ==========
    // Chạy CUỐI CÙNG, sau khi mọi lệnh app/cài đặt/dẫn đường/media đều không khớp.
    // Bắt các câu không nói "nhạc/bài" hay "YouTube": "Mở Sơn Tùng", "Nghe Đen Vâu", "Xem video hài", "Tìm bài Lạc Trôi"...
    // Chặn các danh từ thiết bị/app để "bật đèn", "mở zalo", "xem giờ" không bị nhảy vào YouTube.
    private val ytFallbackBlockExact = setOf(
        "den", "quat", "cua", "cop", "ghe", "kinh", "may lanh", "dieu hoa", "radio", "fm", "am", "gio", "lich",
        "thoi tiet", "tin nhan", "danh ba", "camera", "cam", "dinh vi", "gps", "nhac", "video", "bai", "bai hat",
        "phim", "duong", "ban do", "map", "maps", "zalo", "tiktok", "facebook", "messenger", "grab", "be", "xanh sm",
        "nhac cu", "dien thoai", "may", "app", "ung dung"
    )
    private val ytFallbackBlockPrefix = listOf(
        // "den " chung chung sẽ chặn nhầm "Đen Vâu" -> chỉ chặn các cụm đèn cụ thể
        "den xe", "den pha", "den nen", "den trong", "den ngoai", "den tran", "den cos", "den coi", "den hau",
        "den suong mu", "den cabin", "den ban do", "quat ", "cua ", "cop ", "ghe ", "kinh ", "may lanh", "dieu hoa", "wifi", "wi fi", "bluetooth",
        "blue tooth", "cai dat", "am luong", "do sang", "man hinh", "dinh vi", "camera", "che do", "goi ", "nhan tin",
        "duong ", "ban do", "thoi tiet", "radio", "zalo", "tiktok", "facebook", "messenger", "dien thoai", "nong ", "lanh "
    )

    private fun parseYoutubeFallback(tn: String, t: String): VoiceIntent? {
        val m = Regex("""^(?:cho tôi\s+|cho toi\s+|giúp tôi\s+|giup toi\s+|hãy\s+|hay\s+)?(mở|mo|bật|bat|phát|phat|nghe|xem|tìm|tim|kiếm|kiem)\s+(.+)$""", RegexOption.IGNORE_CASE).find(t)
            ?: return null
        val verb = deaccent(m.groupValues[1]).lowercase()
        var q = m.groupValues[2].trim()
        val hadMediaWord = Regex("^(nhạc|nhac|bài hát|bai hat|bài|bai|video|clip|phim)\\s+", RegexOption.IGNORE_CASE).containsMatchIn(q)
        // "Xem video hài" -> "hài"; nhưng giữ "nhạc vàng/bolero..."
        q = youtubeStripMusicSmart(q).trim()
        val qd = deaccent(q).lowercase().trim()
        if (qd.length < 2) return null
        // "Mở nhạc" / "Nghe nhạc" / "Xem video" không kèm tên -> mở app YouTube ("phát nhạc" đã là lệnh tiếp tục phát ở trên)
        if (qd in setOf("nhac", "video", "clip", "bai hat") && verb in setOf("mo", "bat", "nghe", "xem")) return VoiceIntent.OpenApp("youtube")
        if (!hadMediaWord) {
            if (qd in ytFallbackBlockExact) return null
            if (ytFallbackBlockPrefix.any { qd.startsWith(it) }) return null
            // "tìm"/"kiếm" + tên trơn dễ là tìm địa điểm/Google -> để AI quyết; chỉ nhận khi đã nói "bài/nhạc/video"
            if (verb == "tim" || verb == "kiem") return null
        }
        return VoiceIntent.SearchYoutube(q, verb != "tim" && verb != "kiem")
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
        return k.startsWith("mo ") || k.startsWith("bat ") || k.startsWith("phat ") || k.startsWith("nghe ") || k.startsWith("xem ")
    }

    private fun youtubeStripMusicSmart(q: String): String {
        val s = q.trim()
        val keep = Regex("^(nhạc|nhac)\\s+(đỏ|do|vàng|vang|trẻ|tre|trữ tình|tru tinh|tiền chiến|tien chien|cách mạng|cach mang|bolero|sến|sen|remix|edm|không lời|khong loi|hoà tấu|hoa tau|acoustic|rap)(\\s+remix)?\\b", RegexOption.IGNORE_CASE)
        if (keep.containsMatchIn(s)) return s
        val stripped = s.replace(Regex("^(nhạc|nhac|bài hát|bai hat|bài|bai|video)\\s+", RegexOption.IGNORE_CASE), "").trim()
        return withNhacIfGenre(stripped)
    }

    /** V3.0.2: Xử lý mọi câu có nhắc MVtube ("mờ vê túp", "em vi túp", "mvtube") — phát thẳng hoặc tìm. */
    private fun parseMvtube(tn: String, t: String): VoiceIntent? {
        val mvRegex = Regex("""\bmv\s*tube\b""", RegexOption.IGNORE_CASE)
        val m = mvRegex.find(tn) ?: return null
        val before = original(t, tn, IntRange(0, m.range.first - 1)).trim()
        val after = original(t, tn, IntRange(m.range.last + 1, tn.length - 1)).trim()
        val leadRx = Regex("^(cho tôi|cho toi|giúp tôi|giup toi|hãy|hay|mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|vào|vao|lên|len|kiếm|kiem)\\s+", RegexOption.IGNORE_CASE)
        val tailRx = Regex("""\s+(trên|tren|bằng|bang|với|voi|qua|vào|vao|lên|len)\s*$""", RegexOption.IGNORE_CASE)
        fun stripLead(s: String): String {
            var r = "$s "
            while (true) { val n = r.replace(leadRx, ""); if (n == r) break; r = n }
            return r.trim()
        }
        val cleanBefore = stripLead(before).replace(tailRx, "").trim()
        val cleanAfter = stripLead(after.replace(Regex("^(trên|tren|bằng|bang|với|voi|qua)\\s+", RegexOption.IGNORE_CASE), "")).trim()
        var keyword = listOf(cleanBefore, cleanAfter).filter { it.isNotEmpty() }.joinToString(" ").trim()
        keyword = keyword.replace(tailRx, "").trim()
        val verbOnly = Regex("^(mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|vào|vao|lên|len|cho tôi|cho toi)$", RegexOption.IGNORE_CASE)
        val mediaOnly = setOf("nhac", "video", "clip", "bai hat", "bai")
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword) || deaccent(keyword).lowercase() in mediaOnly) {
            return VoiceIntent.OpenApp("mvtube")
        }
        keyword = youtubeStripMusicSmart(keyword)
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword) || deaccent(keyword).lowercase() in mediaOnly) {
            return VoiceIntent.OpenApp("mvtube")
        }
        val k = deaccent(t).lowercase().trim()
        val isSearchOnly = k.startsWith("tim ") || k.startsWith("kiem ") || k.contains("mvtube tim ")
        return VoiceIntent.SearchYoutube(keyword, autoPlay = !isSearchOnly, appId = "mvtube")
    }

    private fun parseYoutubeLoose(tn: String, t: String): VoiceIntent? {
        val keyLower = tn.lowercase()
        if (!keyLower.contains("youtube") && !keyLower.contains("you tube")) return null
        val ytRegex = Regex("""you\s*tube""", RegexOption.IGNORE_CASE)
        val m = ytRegex.find(tn) ?: return null
        val before = original(t, tn, IntRange(0, m.range.first - 1)).trim()
        val after = original(t, tn, IntRange(m.range.last + 1, tn.length - 1)).trim()
        // V2.6.5: bóc lặp lại các tiền tố "cho tôi / giúp tôi / hãy / vào / xem / mở..." (trước đây chỉ bóc 1 lần nên
        // "cho tôi xem X" còn sót "cho tôi xem", và "vào youtube" bị hiểu là tìm chữ "vào")
        val leadRx = Regex("^(cho tôi|cho toi|giúp tôi|giup toi|hãy|hay|mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|vào|vao|lên|len|kiếm|kiem)\\s+", RegexOption.IGNORE_CASE)
        val tailRx = Regex("""\s+(trên|tren|bằng|bang|với|voi|qua|vào|vao|lên|len)\s*$""", RegexOption.IGNORE_CASE)
        fun stripLead(s: String): String {
            var r = "$s "
            while (true) { val n = r.replace(leadRx, ""); if (n == r) break; r = n }
            return r.trim()
        }
        val cleanBefore = stripLead(before).replace(tailRx, "").trim()
        val cleanAfter = stripLead(after.replace(Regex("^(trên|tren|bằng|bang|với|voi|qua)\\s+", RegexOption.IGNORE_CASE), "")).trim()
        var keyword = listOf(cleanBefore, cleanAfter).filter { it.isNotEmpty() }.joinToString(" ").trim()
        keyword = keyword.replace(tailRx, "").trim()
        val verbOnly = Regex("^(mở|mo|bật|bat|phát|phat|nghe|tìm|tim|xem|vào|vao|lên|len|cho tôi|cho toi)$", RegexOption.IGNORE_CASE)
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword)) return VoiceIntent.OpenApp("youtube")
        keyword = youtubeStripMusicSmart(keyword)
        if (keyword.isEmpty() || keyword.length < 2 || verbOnly.matches(keyword)) return VoiceIntent.OpenApp("youtube")
        return VoiceIntent.SearchYoutube(keyword, isAutoPlayVerb(t), "youtube")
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

        // V2.6.5: "cho tôi biết đường đến X" phải xét TRƯỚC nhóm "chở/cho tới", nếu không bản không dấu
        // "cho toi biet duong..." bị hiểu là "chở tới" + điểm đến "biết đường đến X"
        rxN("""^cho\s+(?:tôi\s+)?biết\s+đường\s+(?:đến|tới|ra|về)\s+(.+?)$appSuffix\s*$""").find(t)?.let {
            val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
        }
        rxN("""^cho\s+(?:toi\s+)?biet\s+duong\s+(?:den|toi|ra|ve)\s+(.+?)$appSuffixAscii\s*$""").find(tn)?.let {
            val dest = original(t, tn, it.groups[1]!!.range); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            if (isRealDestination(dest)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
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

        // V2.6.5: thêm "về" -> "về nhà", "đi về công ty"
        rxN("""^(?:đi\s+)?(?:đến|tới|về)\s+(.+?)$appSuffix\s*$""")
            .find(t)?.let {
                val dest = it.groupValues[1].trim(); val appRaw = it.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
                if (isRealDestination(dest) && dest.length >= 3 && !dest.equals("cài đặt", true)) { val (bare, appId) = resolveAppWithTrailing(dest, appRaw); return VoiceIntent.Navigate(bare, appId) }
            }
        rxN("""^(?:di\s+)?(?:den|toi|ve)\s+(.+?)$appSuffixAscii\s*$""")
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

    // V2.6.5: tìm địa điểm KHÔNG có chữ "tìm": "cây xăng gần nhất", "đổ xăng", "gần đây có ATM không".
    // Chỉ nhận khi bỏ cụm loại địa điểm đi, phần còn lại TOÀN là từ đệm — tránh bắt nhầm câu dài khác.
    private val placeFillerWords = setOf(
        "gan", "nhat", "day", "do", "dau", "o", "co", "khong", "nao", "cho", "can", "muon", "tim", "kiem",
        "mot", "cai", "chiec", "toi", "minh", "em", "anh", "di", "den", "toi", "nay", "quanh", "xung", "khu",
        "vuc", "bay", "gio", "ngay", "luon", "giup", "hay", "di", "ve", "phia", "truoc", "tren", "duong",
        "do", "doi", "sac", "nhanh", "xe", "oto", "o to"
    )

    private fun parsePlaceNoVerb(tn: String, t: String): VoiceIntent? {
        val low = deaccent(t).lowercase().trim()
        val cat = PlaceCategories.match(low, t) ?: return null
        // Bỏ từ khóa dài nhất khớp được, rồi kiểm phần dư
        val kw = (cat.keywords + cat.keywordsAccented.map { deaccent(it).lowercase() })
            .filter { " $low ".contains(" $it ") }.maxByOrNull { it.length } ?: return null
        val rest = " $low ".replace(" $kw ", " ").trim()
        val leftover = rest.split(Regex("\\s+")).filter { it.isNotEmpty() && it !in placeFillerWords }
        if (leftover.isNotEmpty()) return null
        return VoiceIntent.SearchPlace(cat.query, null)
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
