package com.infinitum.spectre

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** CRM data source. The demo implementation keeps everything on the device. */
interface SpectreRepository {
    val leads: StateFlow<List<Lead>>
    fun add(lead: Lead)
    fun update(lead: Lead)

    /** Back to the starting leads, dropping every add and edit. Called on sign-out. */
    fun reset()

    /** Replaces every lead with a saved copy. */
    fun restore(saved: List<Lead>)
}

/** Demo leads only. No CRM server is connected in this build. */
class FakeSpectreRepository : SpectreRepository {

    private val store = MutableStateFlow(demoLeads())

    override fun reset() {
        store.value = demoLeads()
    }

    override fun restore(saved: List<Lead>) {
        store.value = saved
    }

    private fun demoLeads(): List<Lead> =
        listOf(
            Lead("d1", "Maya Okafor", "Harbor Logistics", "maya@example.com", Stage.Proposal, 1_800_000, "Wants a pilot in Q1."),
            Lead("d2", "Tomas Reyes", "Reyes Dental", "tomas@example.com", Stage.Qualified, 450_000),
            Lead("d3", "Priya Nair", "Nair Studio", "priya@example.com", Stage.New, 120_000, "Came in from the webinar."),
            Lead("d4", "Leon Brandt", "Brandt Freight", "leon@example.com", Stage.Won, 960_000),
            Lead("d5", "Aiko Sato", "Sato Foods", "aiko@example.com", Stage.Lost, 300_000, "Chose an incumbent vendor."),
        )

    override val leads: StateFlow<List<Lead>> = store

    /** Adds a lead. A lead whose id is already present is ignored, so ids stay unique. */
    override fun add(lead: Lead) {
        store.update { list -> if (list.any { it.id == lead.id }) list else list + lead }
    }

    override fun update(lead: Lead) {
        store.update { list -> list.map { if (it.id == lead.id) lead else it } }
    }
}
