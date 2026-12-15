package com.lifepro.smartvoice.intent

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RuleEngineTest {

    private lateinit var rule: RuleEngine

    @Before fun setUp() { rule = RuleEngine() }

    @Test fun openYoutube() {
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở youtube"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("Mở YouTube"))
    }

    @Test fun openMaps() {
        assertEquals(VoiceIntent.OpenApp("googleMaps"), rule.parse("mở google maps"))
        assertEquals(VoiceIntent.OpenApp("googleMaps"), rule.parse("mở bản đồ"))
    }

    @Test fun openSettings() {
        assertEquals(VoiceIntent.OpenSettings, rule.parse("mở cài đặt"))
    }

    @Test fun searchYoutube() {
        assertEquals(VoiceIntent.SearchYoutube("Trịnh Công Sơn", false, "youtube"), rule.parse("tìm nhạc Trịnh Công Sơn trên youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Trịnh Công Sơn", false, "youtube"), rule.parse("tìm Trịnh Công Sơn trên youtube"))
    }

    // "mở/bật nhạc ..." có thể bật autoPlay (tính năng V1) — ở đây chỉ kiểm tra đúng loại lệnh + từ khóa
    private fun ytQuery(text: String): String? = (rule.parse(text) as? VoiceIntent.SearchYoutube)?.query

    @Test fun searchYoutube_openMusicVariants() {
        assertEquals("Sơn Tùng", ytQuery("mở nhạc Sơn Tùng trên youtube"))
        assertEquals("Sơn Tùng", ytQuery("mở nhạc Sơn Tùng bằng youtube"))
        assertEquals("Sơn Tùng", ytQuery("mở nhạc Sơn Tùng với youtube"))
        assertEquals("Sơn Tùng", ytQuery("bật nhạc Sơn Tùng qua youtube"))
        assertEquals("Sơn Tùng", ytQuery("mở nhạc Sơn Tùng"))
        assertEquals("Sơn Tùng", ytQuery("mở youtube tìm Sơn Tùng"))
    }

    @Test fun openApp_newApps() {
        assertEquals(VoiceIntent.OpenApp("chrome"), rule.parse("mở chrome"))
        assertEquals(VoiceIntent.OpenApp("chrome"), rule.parse("mở trình duyệt"))
        assertEquals(VoiceIntent.OpenApp("netflix"), rule.parse("mở netflix"))
        assertEquals(VoiceIntent.OpenApp("netflix"), rule.parse("bật netflix"))
        assertEquals(VoiceIntent.OpenApp("zingMp3"), rule.parse("mở zing mp3"))
        assertEquals(VoiceIntent.OpenApp("vtvGo"), rule.parse("mở vtv go"))
        assertEquals(VoiceIntent.OpenApp("fptPlay"), rule.parse("mở fpt play"))
        assertEquals(VoiceIntent.OpenApp("fptPlay"), rule.parse("vào fpt play"))
    }

    @Test fun settingsSubScreens() {
        assertEquals(VoiceIntent.OpenWifiSettings, rule.parse("mở wifi"))
        assertEquals(VoiceIntent.OpenWifiSettings, rule.parse("cài đặt wifi"))
        assertEquals(VoiceIntent.OpenBluetoothSettings, rule.parse("mở bluetooth"))
        assertEquals(VoiceIntent.OpenSoundSettings, rule.parse("mở cài đặt âm thanh"))
        assertEquals(VoiceIntent.OpenDisplaySettings, rule.parse("mở cài đặt màn hình"))
        assertEquals(VoiceIntent.OpenAppSettings, rule.parse("mở cài đặt ứng dụng"))
    }

    @Test fun volumeExtended() {
        assertEquals(VoiceIntent.VolumeUp, rule.parse("tăng âm lượng"))
        assertEquals(VoiceIntent.VolumeMax, rule.parse("âm lượng tối đa"))
        assertEquals(VoiceIntent.VolumeMin, rule.parse("âm lượng nhỏ nhất"))
    }

    @Test fun brightness() {
        assertEquals(VoiceIntent.BrightnessUp, rule.parse("tăng độ sáng"))
        assertEquals(VoiceIntent.BrightnessDown, rule.parse("giảm độ sáng"))
        assertEquals(VoiceIntent.BrightnessMax, rule.parse("độ sáng tối đa"))
        assertEquals(VoiceIntent.BrightnessMin, rule.parse("độ sáng nhỏ nhất"))
    }

    @Test fun navigate_default() {
        assertEquals(VoiceIntent.Navigate("sân bay Nội Bài"), rule.parse("dẫn đường đến sân bay Nội Bài"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", previewOnly = true), rule.parse("chỉ đường đến Hồ Gươm"))
    }

    @Test fun navigate_variants() {
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", "vietmapLive", previewOnly = true), rule.parse("chỉ đường tới Hồ Gươm bằng vietmap live"))
        assertEquals(VoiceIntent.Navigate("123 Trần Duy Hưng"), rule.parse("đi đến 123 Trần Duy Hưng"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("đi tới Hồ Gươm"))
        assertEquals(VoiceIntent.Navigate("sân bay Nội Bài"), rule.parse("dẫn đường đến sân bay Nội Bài"))
    }

    @Test fun navigate_withVietmap() {
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", "vietmapLive"), rule.parse("dẫn đường đến Hồ Gươm bằng vietmap"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", "vietmapLive"), rule.parse("dẫn đường tới Hồ Gươm bằng vietmap live"))
    }

    @Test fun navigate_withGofa() {
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", "gofa"), rule.parse("dẫn đường đến Hồ Gươm bằng gofa"))
    }

    @Test fun volume() {
        assertEquals(VoiceIntent.VolumeUp, rule.parse("tăng âm lượng"))
        assertEquals(VoiceIntent.VolumeDown, rule.parse("giảm âm lượng"))
        assertEquals(VoiceIntent.Mute, rule.parse("tắt tiếng"))
    }

    @Test fun media() {
        assertEquals(VoiceIntent.PlayMedia, rule.parse("phát nhạc"))
        assertEquals(VoiceIntent.PauseMedia, rule.parse("tạm dừng"))
        assertEquals(VoiceIntent.NextMedia, rule.parse("bài tiếp theo"))
        assertEquals(VoiceIntent.PreviousMedia, rule.parse("bài trước"))
    }

    @Test fun system() {
        assertEquals(VoiceIntent.Home, rule.parse("về màn hình chính"))
        assertEquals(VoiceIntent.Back, rule.parse("quay lại"))
    }

    @Test fun unknown_returnsNull() {
        assertNull(rule.parse("tìm quán phở gần đây"))
        assertNull(rule.parse("thời tiết hôm nay thế nào"))
    }

    /** Câu "tìm ..." không khớp danh mục thì phải trả null để AI hiểu tiếp, không được đẩy sang YouTube. */
    @Test fun timBatKy_khongBienThanhTimYoutube() {
        assertNull(rule.parse("tìm số điện thoại cứu hộ"))
        assertNull(rule.parse("tìm chỗ nào vui vui"))
        assertNull(rule.parse("tim so dien thoai cuu ho"))
        // Nói rõ "trên youtube" thì vẫn phải là tìm YouTube
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("tìm Sơn Tùng trên youtube"))
    }

    @Test fun searchPlace_quanhXe() {
        assertEquals(VoiceIntent.SearchPlace("cây xăng"), rule.parse("tìm cây xăng gần đây"))
        assertEquals(VoiceIntent.SearchPlace("trạm sạc xe điện"), rule.parse("tìm trạm sạc xe điện gần nhất"))
        assertEquals(VoiceIntent.SearchPlace("bệnh viện"), rule.parse("tìm bệnh viện"))
        assertEquals(VoiceIntent.SearchPlace("nhà vệ sinh"), rule.parse("tim nha ve sinh gan day"))
    }

    /** Chữ "o" cuối từ ("cho" trong "chỗ") từng bị nhận là "ở", làm địa phương thành rác. */
    @Test fun searchPlace_khongNhamChuO_giuaTu() {
        assertEquals(VoiceIntent.SearchPlace("bãi đỗ xe"), rule.parse("tìm chỗ đỗ xe"))
        assertEquals(VoiceIntent.SearchPlace("bãi đỗ xe"), rule.parse("tim cho do xe"))
        assertEquals(VoiceIntent.SearchPlace("khách sạn"), rule.parse("tim cho nghi"))
    }

    @Test fun searchPlace_theoDiaPhuong() {
        assertEquals(VoiceIntent.SearchPlace("quán ăn", "Đà Lạt"), rule.parse("tìm quán ăn ở Đà Lạt"))
        assertEquals(VoiceIntent.SearchPlace("khách sạn", "Sa Pa"), rule.parse("tìm khách sạn tại Sa Pa"))
    }

    @Test fun brightnessMin_nhieuCachNoi() {
        assertEquals(VoiceIntent.BrightnessMin, rule.parse("độ sáng nhỏ nhất"))
        assertEquals(VoiceIntent.BrightnessMin, rule.parse("độ sáng tối thiểu"))
        assertEquals(VoiceIntent.BrightnessMin, rule.parse("tối nhất"))
        assertEquals(VoiceIntent.BrightnessMin, rule.parse("mờ nhất"))
        // Không được lẫn sang Max dù cùng có chữ "nhất"
        assertEquals(VoiceIntent.BrightnessMax, rule.parse("sáng nhất"))
        assertEquals(VoiceIntent.BrightnessMax, rule.parse("độ sáng tối đa"))
    }

    /** Từ khoá đẩy sang YouTube phải giữ dấu, không thì tìm ra kết quả khác. */
    @Test fun youtube_giuDauTiengViet() {
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "youtube"), rule.parse("mở youtube Sơn Tùng"))
        assertEquals(VoiceIntent.SearchYoutube("Trịnh Công Sơn", true, "youtube"), rule.parse("mở youtube nhạc Trịnh Công Sơn"))
        assertEquals(VoiceIntent.SearchYoutube("Mỹ Tâm", true), rule.parse("mở nhạc Mỹ Tâm"))
    }

    /** Nới YouTube: chỉ cần có youtube là hiểu, trước hay sau đều được. */
    @Test fun youtube_noiLoose() {
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("youtube"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("YouTube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("youtube Sơn Tùng"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("Sơn Tùng youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("Sơn Tùng trên youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("youtube nhạc Sơn Tùng"))
    }

    /** Bỏ nhạc thông minh: nhạc đỏ/vàng/bolero giữ, nhạc Sơn Tùng bỏ. */
    @Test fun youtube_nhacThongMinh() {
        assertEquals(VoiceIntent.SearchYoutube("nhạc đỏ", true, "youtube"), rule.parse("mở youtube nhạc đỏ"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc vàng", false, "youtube"), rule.parse("youtube nhạc vàng"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc bolero", false, "youtube"), rule.parse("tìm nhạc bolero youtube"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc tiền chiến", false, "youtube"), rule.parse("youtube nhạc tiền chiến"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc trữ tình", true, "youtube"), rule.parse("mở youtube nhạc trữ tình"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "youtube"), rule.parse("mở youtube nhạc Sơn Tùng"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true), rule.parse("mở nhạc Sơn Tùng"))
    }

    /** Tên địa điểm gửi sang app bản đồ cũng phải giữ dấu. */
    @Test fun navigate_giuDauTiengViet() {
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("đường đến Hồ Gươm"))
        assertEquals(VoiceIntent.Navigate("Đà Nẵng"), rule.parse("đưa tôi đến Đà Nẵng"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm", null, "Nhà hát lớn"), rule.parse("dẫn đường từ Nhà hát lớn đến Hồ Gươm"))
    }

    /** Mic nuốt mất "tìm/chỉ/dẫn" chỉ còn "đường đi..." vẫn phải hiểu. */
    @Test fun navigate_duongDi_variants() {
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("đường đi Hồ Gươm"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("đường đi đến Hồ Gươm"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("đường đi tới Hồ Gươm"))
        assertEquals(VoiceIntent.Navigate("Đà Nẵng"), rule.parse("đường đi Đà Nẵng"))
        assertEquals(VoiceIntent.Navigate("Ho Guom"), rule.parse("duong di den Ho Guom"))
    }
}
