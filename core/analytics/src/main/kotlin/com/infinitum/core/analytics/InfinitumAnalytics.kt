package com.infinitum.core.analytics

import android.content.Context
import com.amplitude.android.Amplitude
import com.amplitude.android.AutocaptureOption
import com.amplitude.android.Configuration
import com.amplitude.android.TrackingOptions
import com.amplitude.core.ServerZone

/**
 * Analytics seam for every Infinitum commercial app. Tracks page views and sessions only.
 * Apps pass the PUBLIC Amplitude key from BuildConfig; the key is never hard-coded here.
 */
interface InfinitumAnalytics {
    fun pageView(page: String)
}

/** Used when no key is configured (local debug builds, CI). Nothing leaves the device. */
object NoOpAnalytics : InfinitumAnalytics {
    override fun pageView(page: String) = Unit
}

/**
 * Amplitude-backed analytics: US region, page views and sessions only.
 * Autocapture, session replay, remote config, diagnostics, IP and location tracking stay off.
 * Advertising IDs are never collected.
 */
class AmplitudeAnalytics private constructor(private val amplitude: Amplitude) : InfinitumAnalytics {

    override fun pageView(page: String) {
        amplitude.track(EVENT_PAGE_VIEW, mapOf("page" to safePageName(page)))
    }

    companion object {
        const val EVENT_PAGE_VIEW = "Page Viewed"

        /** Sent instead of a page name that does not look like a static route. */
        const val OTHER_PAGE = "other"

        private const val MAX_PAGE_CHARS = 64

        /** Route templates such as `home` or `detail/{id}`: no '@', spaces, digits-only ids or queries. */
        private val PAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_./{}-]*")

        /**
         * Page names go to a third party, so only static route names are sent. Anything that
         * could carry user data (an e-mail, a query string, a long or numeric segment) becomes
         * [OTHER_PAGE]. Navigation routes are templates, so real routes pass unchanged.
         */
        fun safePageName(page: String): String {
            if (page.length > MAX_PAGE_CHARS || !PAGE_NAME.matches(page)) return OTHER_PAGE
            // A segment with a run of digits is likely an id filled into the route.
            if (page.split('/').any { segment -> segment.count(Char::isDigit) >= 4 }) return OTHER_PAGE
            return page
        }

        /** Returns [NoOpAnalytics] when the key is blank, otherwise an Amplitude client. */
        fun create(context: Context, apiKey: String): InfinitumAnalytics {
            if (apiKey.isBlank()) return NoOpAnalytics
            val configuration = Configuration(
                apiKey = apiKey,
                context = context.applicationContext,
                serverZone = ServerZone.US,
            ).apply { applyPrivacyDefaults(this) }
            return AmplitudeAnalytics(Amplitude(configuration))
        }

        /**
         * The SDK defaults collect IP, city, DMA and lat/lng, listen for location and send
         * diagnostics. The Infinitum rule turns all of that off: sessions only, US region,
         * no autocapture beyond sessions, no remote config, no advertising or App Set IDs.
         */
        internal fun applyPrivacyDefaults(configuration: Configuration) {
            configuration.autocapture = setOf(AutocaptureOption.SESSIONS)
            configuration.enableAutocaptureRemoteConfig = false
            configuration.enableDiagnostics = false
            configuration.locationListening = false
            configuration.useAdvertisingIdForDeviceId = false
            configuration.useAppSetIdForDeviceId = false
            configuration.trackingOptions = privacyTrackingOptions()
        }

        /** Tracking fields that must never be collected. Public so it can be unit tested on the JVM. */
        fun privacyTrackingOptions(): TrackingOptions = TrackingOptions()
            .disableIpAddress()
            .disableCity()
            .disableDma()
            .disableLatLng()
            .disableAdid()
            .disableAppSetId()
            .disableCarrier()
    }
}
