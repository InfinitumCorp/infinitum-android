package com.infinitum.core.deeplink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkRouterTest {

    private val router = DeepLinkRouter(
        appScheme = "com.infinitum.scalvs",
        routes = listOf(
            DeepLinkRoute("dashboard", ""),
            DeepLinkRoute("agents", "agents"),
            DeepLinkRoute("agent", "agents/{id}"),
            DeepLinkRoute("approval", "approvals/{id}/{step}"),
        ),
    )

    private fun rejected(uri: String?): Reason {
        val result = router.resolve(uri)
        assertTrue("expected rejection for $uri but got $result", result is DeepLinkResult.Rejected)
        return (result as DeepLinkResult.Rejected).reason
    }

    private fun matched(uri: String): DeepLinkResult.Matched {
        val result = router.resolve(uri)
        assertTrue("expected match for $uri but got $result", result is DeepLinkResult.Matched)
        return result as DeepLinkResult.Matched
    }

    @Test
    fun rootLinkMatchesDashboard() {
        assertEquals("dashboard", matched("com.infinitum.scalvs://").route)
    }

    @Test
    fun literalRouteMatches() {
        assertEquals("agents", matched("com.infinitum.scalvs://agents").route)
    }

    @Test
    fun trailingSlashIsAllowed() {
        assertEquals("agents", matched("com.infinitum.scalvs://agents/").route)
    }

    @Test
    fun capturedSegmentIsReturned() {
        val m = matched("com.infinitum.scalvs://agents/a-42_x")
        assertEquals("agent", m.route)
        assertEquals(mapOf("id" to "a-42_x"), m.params)
    }

    @Test
    fun multipleCapturesKeepOrder() {
        val m = matched("com.infinitum.scalvs://approvals/77/review")
        assertEquals("approval", m.route)
        assertEquals(mapOf("id" to "77", "step" to "review"), m.params)
    }

    @Test
    fun schemeIsCaseInsensitive() {
        assertEquals("agents", matched("COM.Infinitum.SCALVS://agents").route)
    }

    @Test
    fun queryParamsAreAddedAndCapturesWin() {
        val m = matched("com.infinitum.scalvs://agents/5?id=9&tab=logs")
        assertEquals(mapOf("id" to "5", "tab" to "logs"), m.params)
    }

    @Test
    fun fragmentIsDropped() {
        assertEquals("agents", matched("com.infinitum.scalvs://agents#top").route)
    }

    @Test
    fun emptyAndNullAreRejected() {
        assertEquals(Reason.Empty, rejected(null))
        assertEquals(Reason.Empty, rejected(""))
    }

    @Test
    fun overlongLinkIsRejected() {
        val long = "com.infinitum.scalvs://agents/" + "a".repeat(DeepLinkRouter.MAX_LENGTH)
        assertEquals(Reason.TooLong, rejected(long))
    }

    @Test
    fun whitespaceAndControlCharsAreRejected() {
        assertEquals(Reason.WhitespaceOrControl, rejected("com.infinitum.scalvs://agents/ 1"))
        assertEquals(Reason.WhitespaceOrControl, rejected("com.infinitum.scalvs://agents/\u0007"))
    }

    @Test
    fun otherSchemeIsRejected() {
        assertEquals(Reason.WrongScheme, rejected("com.infinitum.metatron://agents"))
        assertEquals(Reason.WrongScheme, rejected("https://agents"))
    }

    @Test
    fun credentialsAreRejected() {
        assertEquals(Reason.Credentials, rejected("com.infinitum.scalvs://user@agents"))
    }

    @Test
    fun percentEscapesAreRejected() {
        assertEquals(Reason.MalformedPath, rejected("com.infinitum.scalvs://agents/%2e%2e"))
    }

    @Test
    fun traversalAndEmptySegmentsAreRejected() {
        assertEquals(Reason.MalformedPath, rejected("com.infinitum.scalvs://agents/../x"))
        assertEquals(Reason.MalformedPath, rejected("com.infinitum.scalvs://agents//42"))
        assertEquals(Reason.MalformedPath, rejected("com.infinitum.scalvs://./agents"))
    }

    @Test
    fun unknownRouteIsRejected() {
        assertEquals(Reason.UnknownRoute, rejected("com.infinitum.scalvs://settings"))
        assertEquals(Reason.UnknownRoute, rejected("com.infinitum.scalvs://agents/1/2"))
    }

    @Test
    fun badCapturedValueIsRejected() {
        assertEquals(Reason.InvalidParam, rejected("com.infinitum.scalvs://agents/a.b"))
    }

    @Test
    fun badQueryIsRejected() {
        assertEquals(Reason.InvalidParam, rejected("com.infinitum.scalvs://agents?Bad=1"))
        assertEquals(Reason.InvalidParam, rejected("com.infinitum.scalvs://agents?x=a+b"))
        assertEquals(Reason.InvalidParam, rejected("com.infinitum.scalvs://agents?x=1&x=2"))
        assertEquals(Reason.InvalidParam, rejected("com.infinitum.scalvs://agents?x=1&&y=2"))
    }

    @Test
    fun tooManyQueryParamsAreRejected() {
        val query = (1..(DeepLinkRouter.MAX_QUERY_PARAMS + 1)).joinToString("&") { "k$it=v" }
        assertEquals(Reason.TooManyParams, rejected("com.infinitum.scalvs://agents?$query"))
    }

    @Test
    fun invalidSchemeInConstructorFails() {
        var failed = false
        try {
            DeepLinkRouter("Bad Scheme", emptyList())
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun repeatedParameterNameInPatternFails() {
        var failed = false
        try {
            DeepLinkRouter("com.infinitum.scalvs", listOf(DeepLinkRoute("x", "x/{id}/{id}")))
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }
}
