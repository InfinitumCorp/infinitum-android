package com.infinitum.ontology.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class AuditLogRoundTripTest {
    private fun sample(): AuditLog {
        val log = AuditLog()
        log.append(
            Instant.ofEpochMilli(1_700_000_000_123), "alice é\"\n", "act", "obj-1",
            mapOf(
                "whole" to 2.0, "neg0" to -0.0, "big" to 1.0e21, "tiny" to 1.0e-7,
                "long" to Long.MAX_VALUE, "int" to 7, "float" to 1.1f, "when" to Instant.ofEpochMilli(5),
                "flag" to true, "none" to null, "text" to "☃ \\ /",
            ),
            ActionStatus.COMMITTED, "ok",
        )
        log.append(Instant.ofEpochMilli(2), "bob", "act2", null, emptyMap(), ActionStatus.DENIED, "no")
        return log
    }

    @Test
    fun diverseParamsSurviveRoundTripWithIdenticalChain() {
        val log = sample()
        val loaded = AuditLog.fromJson(log.toJson())
        assertEquals(log.head(), loaded.head())
        assertEquals(log.size(), loaded.size())
        assertEquals(log.toJson(), loaded.toJson())
        loaded.verify()
    }

    @Test
    fun loadedLogCanBeExtendedAndStillVerifies() {
        val loaded = AuditLog.fromJson(sample().toJson())
        loaded.append(Instant.ofEpochMilli(9), "c", "a", null, mapOf("n" to 1), ActionStatus.DRY_RUN, "d")
        loaded.verify()
        assertEquals(3, AuditLog.fromJson(loaded.toJson()).size())
    }

    @Test
    fun malformedDocumentsAreRejectedWithIntegrityException() {
        val good = sample().toJson()
        val bad = listOf(
            "[]", "{}", """{"format":"nope","entries":[]}""",
            """{"format":"${AuditLog.FORMAT}"}""",
            """{"format":"${AuditLog.FORMAT}","entries":[1]}""",
            """{"format":"${AuditLog.FORMAT}","entries":[{}]}""",
            good.replace("\"DENIED\"", "\"BOGUS\""),
            good.replace("\"bob\"", "\"mallory\""),
        )
        for (text in bad) {
            try {
                AuditLog.fromJson(text)
                fail("accepted: $text")
            } catch (e: AuditIntegrityException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
    }
}
