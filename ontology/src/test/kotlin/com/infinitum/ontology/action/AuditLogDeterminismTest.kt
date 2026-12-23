package com.infinitum.ontology.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant

class AuditLogDeterminismTest {
    private fun build(p: Int): AuditLog = AuditLog().also {
        it.append(Instant.ofEpochMilli(5), "a", "act", "o1", mapOf("n" to p), ActionStatus.COMMITTED, "ok")
    }

    @Test
    fun identicalEntriesGiveIdenticalHeads() {
        assertEquals(build(1).head(), build(1).head())
    }

    @Test
    fun differentParamsChangeHead() {
        assertNotEquals(build(1).head(), build(2).head())
    }

    @Test
    fun jsonRoundTripPreservesHead() {
        val l = build(3)
        assertEquals(l.head(), AuditLog.fromJson(l.toJson()).head())
    }
}
