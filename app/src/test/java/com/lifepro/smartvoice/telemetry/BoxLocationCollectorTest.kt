package com.lifepro.smartvoice.telemetry

import com.lifepro.smartvoice.telemetry.BoxLocationCollector.LocationRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxLocationCollectorTest {

    private val ipLoc = LocationRecord(
        label = "Hanoi",
        city = "Hanoi",
        district = "",
        lat = 21.0285,
        lng = 105.8542,
        source = "ip",
        at = "2026-12-22T02:00:00Z"
    )

    private val gpsLoc1 = LocationRecord(
        label = "Cầu Giấy, Hà Nội",
        city = "Hà Nội",
        district = "Cầu Giấy",
        lat = 21.0362,
        lng = 105.7906,
        source = "gps",
        at = "2026-12-22T02:10:00Z"
    )

    private val gpsLoc2 = LocationRecord(
        label = "Quận 1, Hồ Chí Minh",
        city = "Hồ Chí Minh",
        district = "Quận 1",
        lat = 10.7769,
        lng = 106.7009,
        source = "gps",
        at = "2026-12-22T08:00:00Z"
    )

    @Test
    fun resolveFirstLocation_savesFirstWhenEmpty() {
        val res = BoxLocationCollector.resolveFirstLocation(savedFirst = null, current = ipLoc)
        assertEquals(ipLoc, res.firstLocation)
        assertTrue(res.shouldPersist)
        assertFalse(res.upgradedFromIpToGps)
    }

    @Test
    fun resolveFirstLocation_upgradesOnceFromIpToGps() {
        val res = BoxLocationCollector.resolveFirstLocation(savedFirst = ipLoc, current = gpsLoc1)
        assertEquals(gpsLoc1, res.firstLocation)
        assertTrue(res.shouldPersist)
        assertTrue(res.upgradedFromIpToGps)
    }

    @Test
    fun resolveFirstLocation_keepsGpsFixedForever() {
        val res = BoxLocationCollector.resolveFirstLocation(savedFirst = gpsLoc1, current = gpsLoc2)
        assertEquals(gpsLoc1, res.firstLocation)
        assertFalse(res.shouldPersist)
        assertFalse(res.upgradedFromIpToGps)
    }

    @Test
    fun resolveFirstLocation_doesNotOverwriteIpWithAnotherIp() {
        val res = BoxLocationCollector.resolveFirstLocation(savedFirst = ipLoc, current = ipLoc.copy(city = "Da Nang"))
        assertEquals(ipLoc, res.firstLocation)
        assertFalse(res.shouldPersist)
        assertFalse(res.upgradedFromIpToGps)
    }

    @Test
    fun resolveFirstLocation_returnsNullWhenBothMissing() {
        val res = BoxLocationCollector.resolveFirstLocation(savedFirst = null, current = null)
        assertNull(res.firstLocation)
        assertFalse(res.shouldPersist)
    }

    @Test
    fun formatCityAndDistrict_cleanVietnameseAdminNames() {
        assertEquals("Hà Nội", BoxLocationCollector.formatCity("Thành phố Hà Nội"))
        assertEquals("Bình Dương", BoxLocationCollector.formatCity("Tỉnh Bình Dương"))
        assertEquals("Cầu Giấy", BoxLocationCollector.formatDistrict("Quận Cầu Giấy", "Hà Nội"))
        assertEquals("Quận 1", BoxLocationCollector.formatDistrict("Quận 1", "Hồ Chí Minh"))
        assertEquals("Đông Anh", BoxLocationCollector.formatDistrict("Huyện Đông Anh", "Hà Nội"))
        assertEquals("Cầu Giấy, Hà Nội", BoxLocationCollector.buildLabel("Cầu Giấy", "Hà Nội"))
        assertEquals("Hà Nội", BoxLocationCollector.buildLabel("", "Hà Nội"))
    }
}
