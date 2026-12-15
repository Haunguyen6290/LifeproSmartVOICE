package com.lifepro.smartvoice.intent

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

// V2.6.5: bộ câu lệnh YouTube dùng cho tài liệu đào tạo — nhóm 2 (câu thiếu "nhạc/YouTube") + nhóm 3 (lỗi cũ)
class YoutubeProbeTest {

    private lateinit var rule: RuleEngine
    @Before fun setUp() { rule = RuleEngine() }

    private fun yt(text: String): String? = (rule.parse(text) as? VoiceIntent.SearchYoutube)?.query

    @Test fun nhom2_tenTron() {
        assertEquals("Sơn Tùng", yt("mở Sơn Tùng"))
        assertEquals("Sơn Tùng", yt("nghe Sơn Tùng"))
        assertEquals("Sơn Tùng", yt("phát Sơn Tùng"))
        assertEquals("Sơn Tùng", yt("xem Sơn Tùng"))
        assertEquals("Đen Vâu", yt("nghe Đen Vâu"))
        assertEquals("Sơn Tùng", yt("xem video Sơn Tùng"))
        assertEquals("Lạc Trôi", yt("tìm bài Lạc Trôi"))
        assertEquals("Sơn Tùng", yt("cho tôi nghe Sơn Tùng"))
    }

    @Test fun nhom2_khongTen_moApp() {
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở nhạc"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("bật nhạc"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("nghe nhạc"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở video"))
        assertEquals(VoiceIntent.PlayMedia, rule.parse("phát nhạc"))
    }

    @Test fun nhom3_vaoYoutube() {
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("vào youtube"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("lên youtube"))
    }

    @Test fun nhom3_choToiXem() {
        assertEquals("Sơn Tùng", yt("cho tôi xem Sơn Tùng trên youtube"))
        assertEquals("Sơn Tùng", yt("hãy mở Sơn Tùng trên youtube"))
    }

    @Test fun nhom3_ngheNhamYoutube() {
        assertEquals("Sơn Tùng", yt("mở du túp Sơn Tùng"))
        assertEquals("Sơn Tùng", yt("mở diu túp Sơn Tùng"))
        assertEquals("Sơn Tùng", yt("Sơn Tùng trên giu túp"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở diu túp"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở you tube"))
    }

    // Không được nhảy nhầm vào YouTube
    @Test fun khongNhamSangYoutube() {
        assertNull(yt("bật đèn"))
        assertNull(yt("mở điều hòa"))
        assertNull(yt("bật wifi"))
        assertNull(yt("mở zalo"))
        assertNull(yt("xem giờ"))
        assertNull(yt("xem bản đồ"))
        assertNull(yt("tìm Sơn Tùng"))
        assertNull(yt("tìm khách sạn Mường Thanh"))
        assertNull(yt("nghe radio"))
        assertEquals(VoiceIntent.OpenApp("googleMaps"), rule.parse("mở bản đồ"))
        assertEquals(VoiceIntent.OpenApp("zingMp3"), rule.parse("mở zing mp3"))
        assertEquals(VoiceIntent.OpenSettings, rule.parse("mở cài đặt"))
        assertEquals(VoiceIntent.OpenWifiSettings, rule.parse("mở wifi"))
        assertTrue(rule.parse("dẫn đường đến Hồ Gươm") is VoiceIntent.Navigate)
        assertTrue(rule.parse("đi Nội Bài") is VoiceIntent.Navigate)
        assertTrue(rule.parse("chở tôi tới Hồ Gươm") is VoiceIntent.Navigate)
        assertTrue(rule.parse("cho tôi tới Hồ Gươm") is VoiceIntent.Navigate)
        assertEquals(VoiceIntent.VolumeUp, rule.parse("tăng âm lượng"))
    }

    // Các câu cũ vẫn chạy như trước
    @Test fun cauCuVanChay() {
        assertEquals("Sơn Tùng", yt("mở nhạc Sơn Tùng"))
        assertEquals("nhạc vàng", yt("mở nhạc vàng"))
        assertEquals("Đường đến ngày vinh quang", yt("bật bài Đường đến ngày vinh quang"))
        assertEquals("công thức nấu phở", yt("tìm công thức nấu phở trên youtube"))
        assertEquals("Sơn Tùng", yt("Sơn Tùng youtube"))
        assertEquals(VoiceIntent.OpenApp("youtube"), rule.parse("mở youtube"))
    }

    @Test fun mvtube_moVaPhatThang() {
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở mờ vê túp"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở em vi túp"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("vào mờ vê túp"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở MVtube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "mvtube"), rule.parse("mở nhạc Sơn Tùng trên mờ vê túp"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc vàng", true, "mvtube"), rule.parse("phát nhạc vàng bằng em vi túp"))
        assertEquals(VoiceIntent.SearchYoutube("Đen Vâu", true, "mvtube"), rule.parse("mở mờ vê túp Đen Vâu"))
        assertEquals(VoiceIntent.SearchYoutube("Lạc Trôi", true, "mvtube"), rule.parse("nghe Lạc Trôi em vi túp"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "mvtube"), rule.parse("tìm Sơn Tùng trên mờ vê túp"))
    }

    @Test fun mvtube_khongQuangCao() {
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở youtube không quảng cáo"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("vào youtube không quảng cáo"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở nhạc không quảng cáo"))
        assertEquals(VoiceIntent.OpenApp("mvtube"), rule.parse("mở không quảng cáo"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "mvtube"), rule.parse("mở nhạc Sơn Tùng không quảng cáo"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "mvtube"), rule.parse("mở Sơn Tùng trên youtube không quảng cáo"))
        assertEquals(VoiceIntent.SearchYoutube("nhạc vàng", true, "mvtube"), rule.parse("phát nhạc vàng không quảng cáo"))
        assertEquals(VoiceIntent.SearchYoutube("Đen Vâu", true, "mvtube"), rule.parse("nghe Đen Vâu không quảng cáo"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "mvtube"), rule.parse("mở youtube không quảng cáo Sơn Tùng"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "mvtube"), rule.parse("tìm Sơn Tùng trên youtube không quảng cáo"))
    }

    @Test fun explicitYoutubeOverridesDefault() {
        // Khi người dùng nói đích danh "trên youtube" -> appId phải là "youtube" (không bị defaultMusicApp="mvtube" đè)
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "youtube"), rule.parse("mở nhạc Sơn Tùng trên youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, "youtube"), rule.parse("xem Sơn Tùng trên youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", false, "youtube"), rule.parse("tìm Sơn Tùng trên youtube"))
        // Không nêu tên app -> appId = null để dùng mặc định trong Cài đặt
        assertEquals(VoiceIntent.SearchYoutube("Sơn Tùng", true, null), rule.parse("mở nhạc Sơn Tùng"))
    }
}
