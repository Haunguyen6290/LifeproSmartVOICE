package com.lifepro.smartvoice.places

/**
 * Danh mục loại địa điểm tìm quanh xe.
 *
 * Mặc định lấy từ [allDefaults] (seed cứng). Khi ông chủ chỉnh trong Cài đặt, danh sách
 * được lưu vào DataStore (SmartVoiceSettings.placeCategoriesJson) và [all] trả về bản đã
 * chỉnh thay vì seed. Nhờ vậy danh mục KHÔNG hardcode — thỏa quy tắc "bảng riêng chỉnh được
 * trong Cài đặt" mà vẫn giữ cách nói cũ của RuleEngine không phải đổi.
 *
 * `keywords` viết KHÔNG DẤU, chữ thường — vì RuleEngine bỏ dấu câu nói trước khi so.
 * `query` là chữ có dấu đẩy sang app bản đồ.
 */
object PlaceCategories {

    /**
     * @param keywords viết KHÔNG DẤU, chữ thường.
     * @param keywordsAccented dành cho từ ngắn mà bỏ dấu thì trùng nghĩa khác — ví dụ "chợ" bỏ dấu
     * thành "cho", trùng luôn với "chỗ" và "chở", làm câu "tìm chỗ nào vui vui" bị hiểu là tìm chợ.
     * Những từ này chỉ so trên chuỗi CÓ DẤU nên phải viết đủ dấu.
     */
    data class PlaceCategory(
        val id: String,
        val query: String,
        val keywords: List<String>,
        val keywordsAccented: List<String> = emptyList()
    )

    /** Seed mặc định — dùng khi chưa có bản chỉnh trong Cài đặt. */
    val allDefaults: List<PlaceCategory> = listOf(
        PlaceCategory("fuel", "cây xăng", listOf("cay xang", "tram xang", "xang", "cay dau", "tram nhien lieu")),
        PlaceCategory("charging", "trạm sạc xe điện", listOf("tram sac", "tru sac", "sac xe dien", "tram sac xe dien")),
        PlaceCategory("parking", "bãi đỗ xe", listOf("bai do xe", "bai dau xe", "cho do xe", "cho dau xe", "diem do xe", "bai xe")),
        PlaceCategory("restaurant", "quán ăn", listOf("quan an", "nha hang", "cho an", "quan com", "com binh dan", "do an")),
        PlaceCategory("coffee", "quán cà phê", listOf("quan ca phe", "ca phe", "cafe", "quan cafe", "tra sua")),
        PlaceCategory("hotel", "khách sạn", listOf("khach san", "nha nghi", "cho nghi", "homestay", "resort")),
        PlaceCategory("atm", "ATM", listOf("atm", "cay atm", "may atm", "rut tien", "cho rut tien")),
        PlaceCategory("bank", "ngân hàng", listOf("ngan hang", "chi nhanh ngan hang", "phong giao dich")),
        PlaceCategory("hospital", "bệnh viện", listOf("benh vien", "tram y te", "phong kham", "cap cuu", "trung tam y te")),
        PlaceCategory("pharmacy", "nhà thuốc", listOf("nha thuoc", "hieu thuoc", "quay thuoc", "tiem thuoc")),
        PlaceCategory("garage", "gara sửa xe", listOf("gara", "ga ra", "sua xe", "tiem sua xe", "cua hang sua xe", "vet lop", "va lop")),
        PlaceCategory("carwash", "rửa xe", listOf("rua xe", "tiem rua xe", "cho rua xe")),
        PlaceCategory("restroom", "nhà vệ sinh", listOf("nha ve sinh", "toilet", "wc", "cho di ve sinh")),
        PlaceCategory("reststop", "trạm dừng nghỉ", listOf("tram dung nghi", "diem dung nghi", "tram nghi", "cho nghi chan")),
        // V2.6.5: tách "siêu thị" khỏi "chợ" (trước đây "tìm siêu thị" ra kết quả chợ)
        PlaceCategory("market", "chợ", emptyList(), keywordsAccented = listOf("chợ")),
        PlaceCategory("supermarket", "siêu thị", listOf("sieu thi", "bach hoa", "bach hoa xanh", "trung tam thuong mai", "aeon", "lotte mart", "go mart", "coopmart", "co op mart")),
        PlaceCategory("police", "công an", listOf("cong an", "don cong an", "canh sat", "tru so cong an")),
        PlaceCategory("gas", "cửa hàng tiện lợi", listOf("tien loi", "cua hang tien loi", "circle k", "vinmart", "winmart", "family mart", "familymart", "ministop", "gs25", "7 eleven")),
    )

    /** Danh mục đang dùng — seed cứng hoặc bản đã chỉnh trong Cài đặt (nếu có). */
    @Volatile
    var all: List<PlaceCategory> = allDefaults
        private set

    /**
     * Nạp danh mục đã chỉnh từ DataStore. Gọi khi app khởi động hoặc khi Settings lưu mới.
     * Nếu json rỗng/sai thì giữ nguyên seed.
     */
    fun loadFromJson(json: String?) {
        if (json.isNullOrBlank()) { all = allDefaults; return }
        try {
            val arr = org.json.JSONArray(json)
            val list = mutableListOf<PlaceCategory>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id", "").trim()
                val query = o.optString("query", "").trim()
                if (id.isEmpty() || query.isEmpty()) continue
                val kws = o.optJSONArray("keywords")?.let { ja -> (0 until ja.length()).mapNotNull { ja.optString(it, "").trim().takeIf { s -> s.isNotEmpty() } } } ?: emptyList()
                val kwsAcc = o.optJSONArray("keywordsAccented")?.let { ja -> (0 until ja.length()).mapNotNull { ja.optString(it, "").trim().takeIf { s -> s.isNotEmpty() } } } ?: emptyList()
                if (kws.isEmpty() && kwsAcc.isEmpty()) continue
                list += PlaceCategory(id, query, kws, kwsAcc)
            }
            if (list.isNotEmpty()) all = list
        } catch (_: Exception) {}
    }

    fun toJson(): String {
        val arr = org.json.JSONArray()
        for (c in all) {
            val o = org.json.JSONObject()
            o.put("id", c.id); o.put("query", c.query)
            o.put("keywords", org.json.JSONArray(c.keywords))
            if (c.keywordsAccented.isNotEmpty()) o.put("keywordsAccented", org.json.JSONArray(c.keywordsAccented))
            arr.put(o)
        }
        return arr.toString()
    }

    fun resetToDefaults() { all = allDefaults }

    /** Ghi đè toàn bộ danh mục (dùng khi người dùng sửa trong Cài đặt). */
    fun setAll(newAll: List<PlaceCategory>) { all = newAll }

    /**
     * Tìm loại địa điểm xuất hiện trong câu.
     *
     * @param deaccentedText câu đã bỏ dấu — so với [PlaceCategory.keywords].
     * @param accentedText câu gốc còn dấu — so với [PlaceCategory.keywordsAccented].
     * Truyền null khi khách nói không dấu, lúc đó bỏ qua nhóm từ khóa có dấu.
     *
     * Ưu tiên từ khóa DÀI nhất để "tram sac xe dien" không bị "sac xe dien" hay "xang" cắt trước.
     */
    fun match(deaccentedText: String, accentedText: String? = null): PlaceCategory? {
        // Đệm khoảng trắng hai đầu để so "cụm từ nguyên vẹn", tránh "xang" khớp nhầm vào giữa chữ khác.
        val hay = " ${deaccentedText.lowercase().trim()} "
        val hayAccented = accentedText?.let { " ${it.lowercase().trim()} " }
        var best: PlaceCategory? = null
        var bestLen = 0
        for (cat in all) {
            for (kw in cat.keywords) {
                if (hay.contains(" $kw ") && kw.length > bestLen) { best = cat; bestLen = kw.length }
            }
            if (hayAccented != null) {
                for (kw in cat.keywordsAccented) {
                    if (hayAccented.contains(" ${kw.lowercase()} ") && kw.length > bestLen) { best = cat; bestLen = kw.length }
                }
            }
        }
        return best
    }
}
