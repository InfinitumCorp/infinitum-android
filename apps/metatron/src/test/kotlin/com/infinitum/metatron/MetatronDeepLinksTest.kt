package com.infinitum.metatron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetatronDeepLinksTest {

    @Test
    fun eachTabLinkResolvesToItsRoute() {
        assertEquals(Route.Dashboard, MetatronDeepLinks.resolve("com.infinitum.metatron://dashboard"))
        assertEquals(Route.Commands, MetatronDeepLinks.resolve("com.infinitum.metatron://commands"))
        assertEquals(Route.Assistant, MetatronDeepLinks.resolve("com.infinitum.metatron://assistant"))
        assertEquals(Route.Settings, MetatronDeepLinks.resolve("com.infinitum.metatron://settings"))
    }

    @Test
    fun schemeAndHostAreCaseInsensitive() {
        assertEquals(Route.Commands, MetatronDeepLinks.resolve("COM.INFINITUM.METATRON://Commands"))
        assertEquals(Route.Settings, MetatronDeepLinks.resolve("Com.Infinitum.Metatron://SETTINGS"))
    }

    @Test
    fun trailingSlashQueryAndFragmentAreIgnored() {
        assertEquals(Route.Assistant, MetatronDeepLinks.resolve("com.infinitum.metatron://assistant/"))
        assertEquals(Route.Dashboard, MetatronDeepLinks.resolve("com.infinitum.metatron://dashboard?from=widget"))
        assertEquals(Route.Commands, MetatronDeepLinks.resolve("com.infinitum.metatron://commands#top"))
    }

    @Test
    fun cumulusCallbackIsNeverARoute() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://callback?code=abc&state=xyz"))
    }

    @Test
    fun signInIsNeverALinkTarget() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://signin"))
    }

    @Test
    fun unknownOrEmptyHostIsRefused() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://wallet"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron:///dashboard"))
    }

    @Test
    fun otherSchemesAreRefused() {
        assertNull(MetatronDeepLinks.resolve("https://metatron.example/commands"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatronx://commands"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron:commands"))
    }

    @Test
    fun embeddedCredentialsAreRefusedWhateverTheHost() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://user@settings"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://settings@evil.example"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://dashboard/x@y"))
    }

    @Test
    fun whitespaceAndControlCharactersAreRefused() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://comm ands"))
        assertNull(MetatronDeepLinks.resolve(" com.infinitum.metatron://commands"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://commands\n"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://commands\u0000"))
    }

    @Test
    fun pathAfterTheHostIsRefusedExceptOneTrailingSlash() {
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://commands/extra"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://dashboard//"))
        assertNull(MetatronDeepLinks.resolve("com.infinitum.metatron://settings/../signin"))
        assertEquals(Route.Settings, MetatronDeepLinks.resolve("com.infinitum.metatron://settings/?x=1"))
    }

    @Test
    fun missingOrBlankInputIsRefused() {
        assertNull(MetatronDeepLinks.resolve(null))
        assertNull(MetatronDeepLinks.resolve(""))
    }
}
