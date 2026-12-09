package com.infinitum.core.analytics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmplitudePrivacyTest {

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
