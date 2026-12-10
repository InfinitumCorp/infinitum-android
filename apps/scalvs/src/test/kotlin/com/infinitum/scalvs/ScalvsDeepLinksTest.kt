package com.infinitum.scalvs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScalvsDeepLinksTest {

    @Test
    fun eachTabLinkResolvesToItsRoute() {
        assertEquals(Route.Agents, ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents"))
        assertEquals(Route.Approvals, ScalvsDeepLinks.resolve("com.infinitum.scalvs://approvals"))
        assertEquals(Route.Activity, ScalvsDeepLinks.resolve("com.infinitum.scalvs://activity"))
        assertEquals(Route.Assistant, ScalvsDeepLinks.resolve("com.infinitum.scalvs://assistant"))
        assertEquals(Route.Settings, ScalvsDeepLinks.resolve("com.infinitum.scalvs://settings"))
    }

    @Test
    fun schemeAndHostAreCaseInsensitive() {
        assertEquals(Route.Approvals, ScalvsDeepLinks.resolve("COM.INFINITUM.SCALVS://Approvals"))
        assertEquals(Route.Activity, ScalvsDeepLinks.resolve("Com.Infinitum.Scalvs://ACTIVITY"))
    }

    @Test
    fun trailingSlashQueryAndFragmentAreIgnored() {
        assertEquals(Route.Agents, ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents/"))
        assertEquals(Route.Approvals, ScalvsDeepLinks.resolve("com.infinitum.scalvs://approvals?from=widget"))
        assertEquals(Route.Settings, ScalvsDeepLinks.resolve("com.infinitum.scalvs://settings#top"))
    }

    @Test
    fun oauthCallbackIsNeverATabLink() {
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://callback"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://callback?code=abc&state=xyz"))
    }

    @Test
    fun signInIsNeverALinkTarget() {
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://signin"))
    }

    @Test
    fun unknownEmptyOrMissingInputIsRefused() {
        assertNull(ScalvsDeepLinks.resolve(null))
        assertNull(ScalvsDeepLinks.resolve(""))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://unknown"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs:///agents"))
    }

    @Test
    fun otherSchemesAreRefused() {
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.metatron://agents"))
        assertNull(ScalvsDeepLinks.resolve("https://agents"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs.evil://agents"))
        assertNull(ScalvsDeepLinks.resolve("xcom.infinitum.scalvs://agents"))
    }

    @Test
    fun whitespaceAndControlCharactersAreRefused() {
        assertNull(ScalvsDeepLinks.resolve(" com.infinitum.scalvs://agents"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents\n"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://app rovals"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents\u0000"))
    }

    @Test
    fun embeddedCredentialsAreRefused() {
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://user@agents"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://evil.com@approvals"))
    }

    @Test
    fun refusesAnyPathBeyondATrailingSlash() {
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://approvals/appr-1"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents//"))
        assertNull(ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents/../settings"))
        assertEquals(Route.Agents, ScalvsDeepLinks.resolve("com.infinitum.scalvs://agents/?x=1"))
    }
}
