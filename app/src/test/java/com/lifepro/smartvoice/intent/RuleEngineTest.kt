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
        assertEquals(VoiceIntent.SearchYoutube("Trịnh Công Sơn"), rule.parse("tìm nhạc Trịnh Công Sơn trên youtube"))
        assertEquals(VoiceIntent.SearchYoutube("Trịnh Công Sơn"), rule.parse("tìm Trịnh Công Sơn trên youtube"))
    }

    @Test fun navigate_default() {
        assertEquals(VoiceIntent.Navigate("sân bay Nội Bài"), rule.parse("dẫn đường đến sân bay Nội Bài"))
        assertEquals(VoiceIntent.Navigate("Hồ Gươm"), rule.parse("chỉ đường đến Hồ Gươm"))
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
}
