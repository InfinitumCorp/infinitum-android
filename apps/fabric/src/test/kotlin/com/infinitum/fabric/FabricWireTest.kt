package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FabricWireTest {

    private fun item(text: String) = OutboxItem(
        localId = 7L,
        conversationId = "ops",
        text = text,
        queuedAtMillis = 1234L,
    )

    @Test
    fun plainTextEncodesAsJsonObject() {
        assertEquals(
            """{"localId":7,"conversationId":"ops","text":"hello","queuedAtMillis":1234}""",
            FabricWire.encodeItem(item("hello")),
        )
    }

    @Test
    fun quotesBackslashesAndNewlinesAreEscaped() {
        assertEquals("\"say \\\"hi\\\"\\\\ now\\nnext\\tend\"", FabricWire.jsonString("say \"hi\"\\ now\nnext\tend"))
    }

    @Test
    fun otherControlCharactersAreUnicodeEscaped() {
        assertEquals("\"a\\u0001b\\u001fc\"", FabricWire.jsonString("a\u0001b\u001fc"))
    }

    @Test
    fun unicodeTextPassesThroughUnescaped() {
        assertEquals("\"привет ✓\"", FabricWire.jsonString("привет ✓"))
    }

    @Test
    fun httpsEndpointWithHostIsAcceptable() {
        assertTrue(FabricWire.isAcceptableEndpoint("https://fabric.example.org/v1/messages"))
        assertTrue(FabricWire.isAcceptableEndpoint("HTTPS://fabric.example.org"))
    }

    @Test
    fun plainHttpOrHostlessEndpointIsRefused() {
        assertFalse(FabricWire.isAcceptableEndpoint("http://fabric.example.org/v1"))
        assertFalse(FabricWire.isAcceptableEndpoint("https://"))
        assertFalse(FabricWire.isAcceptableEndpoint("https:///path"))
        assertFalse(FabricWire.isAcceptableEndpoint("fabric.example.org"))
    }

    @Test
    fun malformedOrCredentialEndpointsAreRefused() {
        for (bad in listOf(
            "https://#frag",
            "https://:443/x",
            "https://user:pw@evil.example/",
            "https://host\t/",
            " https://fabric.example.org",
            "https://fabric.example.org\\@evil.example/",
            "https://fabric.example.org:0/",
            "https://fabric.example.org:99999/",
            "https://fabric.example.org:abc/",
            "https://-bad.example/",
        )) {
            assertFalse("expected refusal for '$bad'", FabricWire.isAcceptableEndpoint(bad))
        }
    }

    @Test
    fun portAndIpv6EndpointsAreAcceptable() {
        assertTrue(FabricWire.isAcceptableEndpoint("https://fabric.example.org:8443/v1?x=1"))
        assertTrue(FabricWire.isAcceptableEndpoint("https://[2001:db8::1]:443/v1"))
    }

    @Test
    fun transportRefusesInsecureEndpointAtConstruction() {
        assertThrows(IllegalArgumentException::class.java) {
            FabricHttpTransport("http://insecure.example.org") { _, _ -> 200 }
        }
    }

    @Test
    fun transportPostsEncodedItemToEndpoint() {
        var seenUrl = ""
        var seenBody = ""
        val transport = FabricHttpTransport("https://fabric.example.org/v1/messages") { url, body ->
            seenUrl = url
            seenBody = body
            201
        }
        assertTrue(transport.send(item("hi")))
        assertEquals("https://fabric.example.org/v1/messages", seenUrl)
        assertEquals(FabricWire.encodeItem(item("hi")), seenBody)
    }

    @Test
    fun only2xxStatusIsAccepted() {
        val statuses = listOf(199, 200, 204, 299, 300, 400, 401, 500)
        val results = statuses.map { status ->
            FabricHttpTransport("https://fabric.example.org") { _, _ -> status }.send(item("x"))
        }
        assertEquals(listOf(false, true, true, true, false, false, false, false), results)
    }

    @Test
    fun dispatcherRetriesRefusedHttpStatusAndSucceedsLater() {
        var calls = 0
        val transport = FabricHttpTransport("https://fabric.example.org") { _, _ ->
            calls++
            if (calls < 2) 503 else 200
        }
        var q: List<OutboxItem> = emptyList()
        q = FabricOutbox.enqueue(q, "ops", "retry me", nowMillis = 1L)!!
        val out = FabricOutboxDispatcher.drain(q, transport)
        assertEquals(2, calls)
        assertEquals(OutboxState.Sent, out.single().state)
    }
}
