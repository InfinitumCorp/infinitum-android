package com.infinitum.ontology.action

import com.infinitum.ontology.persist.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class AuditLogTamperTest {
    private fun log3(): AuditLog {
        val l = AuditLog()
        for (i in 1..3) l.append(Instant.ofEpochMilli(i.toLong()), "a$i", "act", "o$i", mapOf("n" to i), ActionStatus.COMMITTED, "ok")
        return l
    }

    @Suppress("UNCHECKED_CAST")
    private fun entries(json: String) = (Json.parse(json) as Map<String, Any?>)["entries"] as List<Map<String, Any?>>

    private fun withEntries(list: List<Map<String, Any?>>) =
        Json.write(mapOf("format" to AuditLog.FORMAT, "entries" to list))

    @Test
    fun reorderedEntriesAreRejected() {
        val e = entries(log3().toJson())
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(withEntries(listOf(e[1], e[0], e[2]))) }
    }

    @Test
    fun removedMiddleEntryIsRejected() {
        val e = entries(log3().toJson())
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(withEntries(listOf(e[0], e[2]))) }
    }

    @Test
    fun malformedEntriesReportIntegrityErrorNotCrash() {
        val e = entries(log3().toJson())
        val noActor = e[0].filterKeys { it != "actor" }
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(withEntries(listOf(noActor) + e.drop(1))) }
        val badStatus = e[0] + ("status" to "APPROVED")
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(withEntries(listOf(badStatus) + e.drop(1))) }
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(withEntries(listOf(mapOf("x" to 1)))) }
    }

    @Test
    fun truncatedTailStillVerifiesButHeadDiffersSoAnchoringDetectsIt() {
        val full = log3()
        val e = entries(full.toJson())
        val truncated = AuditLog.fromJson(withEntries(e.take(2)))
        assertEquals(2, truncated.size())
        assertNotEquals(full.head(), truncated.head())
    }
}
