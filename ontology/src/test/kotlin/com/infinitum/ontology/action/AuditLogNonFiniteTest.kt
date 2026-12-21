package com.infinitum.ontology.action

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class AuditLogNonFiniteTest {
    @Test
    fun nonFiniteNumbersAreRecordedAndSurviveRoundTrip() {
        val log = AuditLog()
        val e = log.append(
            Instant.ofEpochMilli(1), "a", "act", null,
            mapOf("d" to Double.NaN, "f" to Float.POSITIVE_INFINITY, "x" to Double.NEGATIVE_INFINITY, "ok" to 1.5),
            ActionStatus.INVALID, "bad",
        )
        assertEquals("NaN", e.params["d"])
        assertEquals("Infinity", e.params["f"])
        assertEquals("-Infinity", e.params["x"])
        assertEquals(1.5, e.params["ok"])
        log.verify()
        assertEquals(log.head(), AuditLog.fromJson(log.toJson()).head())
    }
}
