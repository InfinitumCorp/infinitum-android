package com.infinitum.gnosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GnosisRepositoryTest {

    @Test
    fun seededFindingIdsAreUnique() {
        val ids = FakeGnosisRepository().findings.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun setStatusOnUnknownIdChangesNothing() {
        val repo = FakeGnosisRepository()
        val before = repo.findings.value
        repo.setStatus("does-not-exist", FindingStatus.Resolved)
        assertEquals(before, repo.findings.value)
    }

    @Test
    fun setStatusOnlyTouchesTheMatchingFinding() {
        val repo = FakeGnosisRepository()
        val before = repo.findings.value.associateBy { it.id }
        repo.setStatus("f1", FindingStatus.Accepted)
        val after = repo.findings.value.associateBy { it.id }
        assertEquals(FindingStatus.Accepted, after.getValue("f1").status)
        before.keys.filter { it != "f1" }.forEach { id ->
            assertEquals(before.getValue(id), after.getValue(id))
        }
    }

    @Test
    fun acceptedFindingLeavesTheOpenQueueAndScoreRecovers() {
        val repo = FakeGnosisRepository()
        val scoreBefore = GnosisRules.score(repo.findings.value)
        repo.setStatus("f2", FindingStatus.Accepted) // Critical, was open
        val list = repo.findings.value
        assertFalse(GnosisRules.openQueue(list).any { it.id == "f2" })
        assertEquals(scoreBefore + Severity.Critical.weight, GnosisRules.score(list))
    }

    @Test
    fun statusChangeFromReopenReturnsFindingToQueue() {
        val repo = FakeGnosisRepository()
        val resolved = repo.findings.value.first { it.id == "f7" }
        assertEquals(FindingStatus.Resolved, resolved.status)
        repo.setStatus("f7", GnosisRules.nextStatus(resolved.status)) // Reopen
        assertTrue(GnosisRules.openQueue(repo.findings.value).any { it.id == "f7" })
    }

    @Test
    fun resetRestoresTheSeededStatuses() {
        val repo = FakeGnosisRepository()
        val seeded = repo.findings.value
        repo.setStatus("f2", FindingStatus.Resolved)
        repo.setStatus("f6", FindingStatus.Open)

        repo.reset()

        assertEquals(seeded, repo.findings.value)
    }
}
