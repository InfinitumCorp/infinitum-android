package com.infinitum.core.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class AnalyticsTest {

    @Test
    fun noOpPageViewDoesNothing() {
        NoOpAnalytics.pageView("home")
    }

    @Test
    fun pageViewEventNameIsStable() {
        assertEquals("Page Viewed", AmplitudeAnalytics.EVENT_PAGE_VIEW)
    }
}
