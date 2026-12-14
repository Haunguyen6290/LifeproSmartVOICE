package com.lifepro.smartvoice.intent

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

// V2.6.5: bộ câu lệnh dẫn đường dùng cho tài liệu đào tạo — gồm các lỗi nhóm 3 đã sửa
class NaviProbeTest {

    private lateinit var rule: RuleEngine
    @Before fun setUp() { rule = RuleEngine() }

    private fun nav(text: String) = rule.parse(text) as? VoiceIntent.Navigate
    private fun dest(text: String) = nav(text)?.destination
    private fun place(text: String) = (rule.parse(text) as? VoiceIntent.SearchPlace)?.category

    @Test fun danDuongThang() {
        for (p in listOf("dẫn đường đến Hồ Gươm", "điều hướng tới Hồ Gươm", "đưa tôi đến Hồ Gươm", "chở tôi tới Hồ Gươm",
            "đi Hồ Gươm", "đến Hồ Gươm", "đường đến Hồ Gươm", "làm sao đến Hồ Gươm", "hãy dẫn đường đến Hồ Gươm",
            "cho tôi đến Hồ Gươm")) {
            assertEquals(p, "hồ gươm", dest(p)?.lowercase())
            assertFalse(p, nav(p)!!.previewOnly)
        }
        assertEquals("Ho Guom", dest("dan duong den Ho Guom"))
    }

    @Test fun xemTruoc() {
        assertTrue(nav("tìm đường đến Hồ Gươm")!!.previewOnly)
        assertTrue(nav("chỉ đường tới Hồ Gươm")!!.previewOnly)
        val ab = nav("từ Hồ Gươm đến Nội Bài")!!
        assertEquals("Hồ Gươm", ab.origin); assertEquals("Nội Bài", ab.destination)
    }

    @Test fun chonApp() {
        assertEquals("vietmapLive", nav("dẫn đường đến Hồ Gươm bằng Vietmap")?.appId)
        assertEquals("vietmapLive", nav("dẫn đường đến Hồ Gươm Vietmap")?.appId)
        assertEquals("gofa", nav("đi Hồ Gươm bằng gofa")?.appId)
        assertEquals("Hồ Gươm", dest("đi Hồ Gươm bằng gofa"))
    }

    // ===== Nhóm 3 đã sửa =====
    @Test fun nhom3_choToiBietDuong() {
        assertEquals("Hồ Gươm", dest("cho tôi biết đường đến Hồ Gươm"))
        assertEquals("Hồ Gươm", dest("cho biết đường tới Hồ Gươm"))
    }

    @Test fun nhom3_veNha() {
        assertEquals("nhà", dest("đi về nhà"))
        assertEquals("nhà", dest("về nhà"))
        assertEquals("công ty", dest("về công ty"))
        assertEquals("nhà", dest("đưa tôi về nhà"))
    }

    @Test fun nhom3_khongPhaiNoiChon() {
        for (p in listOf("đi ngủ", "đi chơi", "đến giờ", "đi ăn", "chỉ đường tới cài đặt", "tới bài tiếp theo",
            "về màn hình chính", "về trang chủ"))
            assertNull(p, nav(p))
    }

    @Test fun nhom3_lenhNhac() {
        assertEquals(VoiceIntent.NextMedia, rule.parse("tới bài tiếp theo"))
        assertEquals(VoiceIntent.NextMedia, rule.parse("chuyển bài tiếp theo"))
        assertEquals(VoiceIntent.NextMedia, rule.parse("sang bài tiếp"))
        assertEquals(VoiceIntent.NextMedia, rule.parse("phát bài tiếp theo"))
        assertEquals(VoiceIntent.NextMedia, rule.parse("bài tiếp theo"))
        assertEquals(VoiceIntent.PreviousMedia, rule.parse("quay lại bài trước"))
        assertEquals(VoiceIntent.PreviousMedia, rule.parse("bài trước"))
        assertEquals(VoiceIntent.Home, rule.parse("về màn hình chính"))
        assertEquals(VoiceIntent.Home, rule.parse("về trang chủ"))
    }

    @Test fun nhom3_sieuThi() {
        assertEquals("siêu thị", place("tìm siêu thị"))
        assertEquals("chợ", place("tìm chợ"))
        assertEquals("cửa hàng tiện lợi", place("tìm cửa hàng tiện lợi"))
    }

    @Test fun nhom3_diaDiemKhongChuTim() {
        assertEquals("cây xăng", place("cây xăng gần nhất"))
        assertEquals("cây xăng", place("đổ xăng"))
        assertEquals("cây xăng", place("chỗ đổ xăng"))
        assertEquals("cây xăng", place("gần đây có cây xăng không"))
        assertEquals("ATM", place("ATM gần đây"))
        assertEquals("nhà vệ sinh", place("nhà vệ sinh ở đâu"))
        assertEquals("trạm sạc xe điện", place("trạm sạc gần nhất"))
        assertEquals("bãi đỗ xe", place("chỗ đỗ xe"))
    }

    // Không được bắt nhầm
    @Test fun khongBatNham() {
        assertEquals(VoiceIntent.OpenApp("googleMaps"), rule.parse("mở bản đồ"))
        assertEquals(VoiceIntent.OpenApp("vietmapLive"), rule.parse("mở vietmap"))
        assertEquals("Sơn Tùng", (rule.parse("mở nhạc Sơn Tùng") as? VoiceIntent.SearchYoutube)?.query)
        assertTrue(rule.parse("nghe nhạc cà phê") is VoiceIntent.SearchYoutube)
        assertTrue(rule.parse("bật bài Đường đến ngày vinh quang") is VoiceIntent.SearchYoutube)
        assertTrue(rule.parse("mở bài Đi về nhà") is VoiceIntent.SearchYoutube)
        assertEquals("sân bay Nội Bài", dest("đi sân bay Nội Bài"))
        assertEquals("23 Lê Lợi quận 1", dest("dẫn đường đến 23 Lê Lợi quận 1"))
        assertEquals("cây xăng", place("tìm đường đến cây xăng"))
        assertNull(place("cây xăng này đắt quá"))
        assertEquals(VoiceIntent.Back, rule.parse("quay lại"))
    }
}
