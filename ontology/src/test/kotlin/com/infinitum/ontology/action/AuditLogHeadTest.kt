package com.infinitum.ontology.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class AuditLogHeadTest {
    private fun add(l: AuditLog, i: Int) =
        l.append(Instant.ofEpochMilli(i.toLong()), "a", "act", "o$i", mapOf("n" to i), ActionStatus.COMMITTED, "ok")

    @Test
    fun emptyLogHeadIsGenesisAndVerifies() {
        val l = AuditLog()
        assertEquals(AuditLog.GENESIS, l.head())
        l.verify()
        AuditLog.fromJson(l.toJson()).verify()
    }

    @Test
    fun headAdvancesAndPinnedHeadDetectsTruncation() {
        val l = AuditLog()
        add(l, 1)
        val pinned = l.head()
        add(l, 2)
        assertNotEquals(pinned, l.head())
        // a truncated copy still verifies on its own, but no longer matches the later head
        val truncated = AuditLog().also { add(it, 1) }
        truncated.verify()
        assertEquals(pinned, truncated.head())
        assertNotEquals(l.head(), truncated.head())
    }

    @Test
    fun entriesSnapshotIsIndependentAndParamsReadOnly() {
        val l = AuditLog()
        val e = add(l, 1)
        val snap = l.entries()
        add(l, 2)
        assertEquals(1, snap.size)
        assertEquals(2, l.size())
        @Suppress("UNCHECKED_CAST")
        assertThrows(UnsupportedOperationException::class.java) { (e.params as MutableMap<String, Any?>)["n"] = 9 }
        l.verify()
    }
}
