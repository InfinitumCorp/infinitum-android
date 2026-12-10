package com.infinitum.core.analytics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmplitudePrivacyTest {

    @Test
    fun staticRouteNamesAreSentUnchanged() {
        listOf("signin", "settings", "dashboard", "detail/{id}", "files.recent").forEach { page ->
            org.junit.Assert.assertEquals(page, AmplitudeAnalytics.safePageName(page))
        }
    }

    @Test
    fun pageNamesThatCouldCarryUserDataAreReplaced() {
        listOf(
            "profile/jane@example.com",
            "search?q=passport",
            "detail/123456",
            "my files",
            "",
            "x".repeat(65),
            "files/Иван",
        ).forEach { page ->
            org.junit.Assert.assertEquals(page, AmplitudeAnalytics.OTHER_PAGE, AmplitudeAnalytics.safePageName(page))
        }
    }

    @Test
    fun ipLocationAndAdvertisingFieldsAreOff() {
        val options = AmplitudeAnalytics.privacyTrackingOptions()
        assertFalse(options.shouldTrackIpAddress())
        assertFalse(options.shouldTrackCity())
        assertFalse(options.shouldTrackDma())
        assertFalse(options.shouldTrackLatLng())
        assertFalse(options.shouldTrackAdid())
        assertFalse(options.shouldTrackAppSetId())
    }

    @Test
    fun ordinaryDeviceFieldsStayOn() {
        val options = AmplitudeAnalytics.privacyTrackingOptions()
        assertTrue(options.shouldTrackOsVersion())
        assertTrue(options.shouldTrackVersionName())
    }
}
