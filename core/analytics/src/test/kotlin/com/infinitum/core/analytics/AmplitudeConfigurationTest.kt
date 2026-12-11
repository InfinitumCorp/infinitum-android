package com.infinitum.core.analytics

import android.content.ContextWrapper
import com.amplitude.android.AutocaptureOption
import com.amplitude.android.Configuration
import com.amplitude.core.ServerZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Pins the whole Amplitude configuration the Infinitum analytics rule asks for, not only the
 * tracking fields: sessions are the only autocapture, and remote config, diagnostics, location
 * listening and advertising / App Set device ids stay off. A dependency bump that renames or
 * re-enables one of these fails here instead of shipping.
 */
class AmplitudeConfigurationTest {

    private fun configured(): Configuration =
        Configuration(
            apiKey = "public-test-key",
            context = ContextWrapper(null),
            serverZone = ServerZone.US,
        ).also { AmplitudeAnalytics.applyPrivacyDefaults(it) }

    @Test
    fun sessionsAreTheOnlyAutocapture() {
        assertEquals(setOf(AutocaptureOption.SESSIONS), configured().autocapture)
    }

    @Test
    fun remoteConfigDiagnosticsAndLocationAreOff() {
        val configuration = configured()
        assertFalse(configuration.enableAutocaptureRemoteConfig)
        assertFalse(configuration.enableDiagnostics)
        assertFalse(configuration.locationListening)
    }

    @Test
    fun advertisingAndAppSetIdsAreNeverTheDeviceId() {
        val configuration = configured()
        assertFalse(configuration.useAdvertisingIdForDeviceId)
        assertFalse(configuration.useAppSetIdForDeviceId)
    }

    @Test
    fun trackingOptionsDropIpAndLocation() {
        val options = configured().trackingOptions
        assertFalse(options.shouldTrackIpAddress())
        assertFalse(options.shouldTrackCity())
        assertFalse(options.shouldTrackDma())
        assertFalse(options.shouldTrackLatLng())
        assertFalse(options.shouldTrackAdid())
        assertFalse(options.shouldTrackAppSetId())
    }

    @Test
    fun regionIsUs() {
        assertEquals(ServerZone.US, configured().serverZone)
    }
}
