package com.lifepro.smartvoice.action

import org.junit.Assert.*
import org.junit.Test

class SearchManagerTest {

    @Test fun extractFirstVideoId_innerTubeVideoRenderer() {
        val json = """{"contents":{"videoRenderer":{"videoId":"GWvXjyAFb2Q","title":{"runs":[{"text":"Test"}]}}}}"""
        assertEquals("GWvXjyAFb2Q", SearchManager.extractFirstVideoId(json))
    }

    @Test fun extractFirstVideoId_prefersVideoRendererOverOtherIds() {
        val json = """{"ad":{"videoId":"aaaaaaaaaaa"},"item":{"videoRenderer":{"videoId":"abPmZCZZrFA"}}}"""
        assertEquals("abPmZCZZrFA", SearchManager.extractFirstVideoId(json))
    }

    @Test fun extractFirstVideoId_mobileWebHexEscaped() {
        val html = """var ytInitialData = '\x7b\x22videoId\x22:\x22abPmZCZZrFA\x22\x7d';"""
        assertEquals("abPmZCZZrFA", SearchManager.extractFirstVideoId(html))
    }

    @Test fun extractFirstVideoId_returnsNullWhenMissing() {
        assertNull(SearchManager.extractFirstVideoId("<html><body>No results</body></html>"))
    }
}
