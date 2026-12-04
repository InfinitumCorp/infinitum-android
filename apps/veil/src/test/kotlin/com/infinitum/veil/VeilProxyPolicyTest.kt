package com.infinitum.veil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VeilProxyPolicyTest {

    @Test
    fun parsesLoopbackEndpoint() {
        val e = VeilProxyPolicy.parse("127.0.0.1:8118")
        assertEquals(VeilProxyEndpoint("127.0.0.1", 8118), e)
        assertEquals("http://127.0.0.1:8118", e!!.asHttpProxyUrl())
    }

    @Test
    fun parsesLocalhostCaseInsensitively() {
        assertEquals(VeilProxyEndpoint("localhost", 8118), VeilProxyPolicy.parse(" LOCALHOST:8118 "))
    }

    @Test
    fun refusesRemoteHosts() {
        assertNull(VeilProxyPolicy.parse("10.0.0.5:8118"))
        assertNull(VeilProxyPolicy.parse("example.com:8118"))
    }

    @Test
    fun refusesSchemesCredentialsAndPaths() {
        assertNull(VeilProxyPolicy.parse("http://127.0.0.1:8118"))
        assertNull(VeilProxyPolicy.parse("user@127.0.0.1:8118"))
        assertNull(VeilProxyPolicy.parse("127.0.0.1:8118/x"))
    }

    @Test
    fun refusesBadPorts() {
        assertNull(VeilProxyPolicy.parse("127.0.0.1:0"))
        assertNull(VeilProxyPolicy.parse("127.0.0.1:65536"))
        assertNull(VeilProxyPolicy.parse("127.0.0.1:http"))
        assertNull(VeilProxyPolicy.parse("127.0.0.1"))
        assertNull(VeilProxyPolicy.parse(""))
    }

    @Test
    fun orbotDefaultIsHttpTunnelNotSocks() {
        assertEquals(8118, VeilProxyEndpoint.ORBOT_HTTP_TUNNEL.port)
        assertEquals("http://127.0.0.1:8118", VeilProxyEndpoint.ORBOT_HTTP_TUNNEL.asHttpProxyUrl())
    }

    @Test
    fun torRoutingNeedsBothEndpointAndDeviceVerification() {
        val e = VeilProxyEndpoint.ORBOT_HTTP_TUNNEL
        assertFalse(VeilProxyPolicy.torRoutingReportable(null, verifiedOnDevice = true))
        assertFalse(VeilProxyPolicy.torRoutingReportable(e, verifiedOnDevice = false))
        assertTrue(VeilProxyPolicy.torRoutingReportable(e, verifiedOnDevice = true))
    }

    @Test
    fun appStillReportsTorRoutingInactive() {
        // Until a device check verifies the route, the shell must keep saying so.
        assertFalse(VeilRules.torRoutingActive)
    }
}
