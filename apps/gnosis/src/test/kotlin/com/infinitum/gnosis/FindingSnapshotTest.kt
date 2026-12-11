package com.infinitum.gnosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FindingSnapshotTest {

    @Test
    fun statusChangesSurviveARoundTrip() {
        val repo = FakeGnosisRepository()
        repo.setStatus("f1", FindingStatus.Resolved)
        repo.setStatus("f2", FindingStatus.Accepted)

        val restored = FakeGnosisRepository()
        restored.restore(FindingSnapshot.decode(FindingSnapshot.encode(repo.findings.value)))

        assertEquals(repo.findings.value, restored.findings.value)
    }

    @Test
    fun unknownSavedFindingsAreIgnoredAndNewOnesKeepTheirStart() {
        val repo = FakeGnosisRepository()
        val start = repo.findings.value

        repo.restore(mapOf("f1" to FindingStatus.Resolved, "gone" to FindingStatus.Open))

        assertEquals(
            start.map { if (it.id == "f1") it.copy(status = FindingStatus.Resolved) else it },
            repo.findings.value,
        )
    }

    @Test
    fun damagedDataThrows() {
        listOf("not json", "{}", """{"version":2,"statuses":{}}""", """{"version":1,"statuses":{"f1":"Gone"}}""")
            .forEach { bad -> assertThrows(bad, Exception::class.java) { FindingSnapshot.decode(bad) } }
    }
}
