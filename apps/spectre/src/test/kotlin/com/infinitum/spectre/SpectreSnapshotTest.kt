package com.infinitum.spectre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SpectreSnapshotTest {

    @Test
    fun addedAndMovedLeadsSurviveARoundTrip() {
        val repo = FakeSpectreRepository()
        val added = Lead("lead-1", "Анна \"A\"", "Север, LLC", "anna@example.com", Stage.New, 12_345, "line one\nline two")
        repo.add(added)
        repo.update(repo.leads.value.first().copy(stage = Stage.Won))

        val restored = FakeSpectreRepository()
        restored.restore(SpectreSnapshot.decode(SpectreSnapshot.encode(repo.leads.value)))

        assertEquals(repo.leads.value, restored.leads.value)
    }

    @Test
    fun damagedDataThrows() {
        val lead = """{"id":"a","name":"n","company":"c","email":"e@x.io","stage":"New","valueCents":1,"note":""}"""
        listOf(
            "not json",
            "{}",
            """{"version":2,"leads":[]}""",
            """{"version":1,"leads":[$lead,$lead]}""",
            """{"version":1,"leads":[${lead.replace("\"New\"", "\"Gone\"")}]}""",
            """{"version":1,"leads":[${lead.replace("\"valueCents\":1", "\"valueCents\":-1")}]}""",
        ).forEach { bad ->
            assertThrows(bad, Exception::class.java) { SpectreSnapshot.decode(bad) }
        }
    }

    @Test
    fun resetDropsRestoredLeads() {
        val repo = FakeSpectreRepository()
        val demo = repo.leads.value
        repo.restore(emptyList())
        repo.reset()
        assertEquals(demo, repo.leads.value)
    }
}
