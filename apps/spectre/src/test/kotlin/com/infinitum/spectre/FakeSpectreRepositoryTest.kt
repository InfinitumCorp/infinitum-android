package com.infinitum.spectre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSpectreRepositoryTest {

    private fun lead(id: String, email: String = "$id@example.com") =
        Lead(id, "Name $id", "Co $id", email, Stage.New, 100)

    @Test
    fun addAppendsNewLead() {
        val repo = FakeSpectreRepository()
        val before = repo.leads.value.size
        repo.add(lead("x1"))
        assertEquals(before + 1, repo.leads.value.size)
        assertEquals("x1", repo.leads.value.last().id)
    }

    @Test
    fun addWithExistingIdIsIgnored() {
        val repo = FakeSpectreRepository()
        repo.add(lead("x1"))
        val snapshot = repo.leads.value
        repo.add(lead("x1", email = "other@example.com"))
        assertEquals(snapshot, repo.leads.value)
    }

    @Test
    fun updateChangesOnlyTheMatchingLead() {
        val repo = FakeSpectreRepository()
        val target = repo.leads.value.first()
        val others = repo.leads.value.drop(1)
        repo.update(target.copy(note = "changed"))
        assertEquals("changed", repo.leads.value.first().note)
        assertEquals(others, repo.leads.value.drop(1))
    }

    @Test
    fun updateOfUnknownIdChangesNothing() {
        val repo = FakeSpectreRepository()
        val snapshot = repo.leads.value
        repo.update(lead("missing"))
        assertEquals(snapshot, repo.leads.value)
    }

    @Test
    fun newLeadIdsAreUniqueEvenWhenMadeBackToBack() {
        val ids = List(1000) { SpectreRules.newLeadId() }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { assertTrue(it, it.startsWith("lead-")) }
        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun demoLeadIdsAreUnique() {
        val ids = FakeSpectreRepository().leads.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun resetDropsAddedAndEditedLeads() {
        val repo = FakeSpectreRepository()
        val seeded = repo.leads.value
        repo.add(Lead("x1", "New Person", "New Co", "new@example.com", Stage.New, 1_000))
        repo.update(seeded.first().copy(note = "private"))

        repo.reset()

        assertEquals(seeded, repo.leads.value)
    }
}
