package com.infinitum.eidetic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EideticConsentControllerTest {

    /** In-memory store that records every save, so tests can check what was persisted. */
    private class RecordingStore(initial: Map<ConsentScope, Boolean> = emptyMap()) : ConsentStore {
        var stored: Map<ConsentScope, Boolean> = initial
        val saves = mutableListOf<Map<ConsentScope, Boolean>>()

        override fun load(): Map<ConsentScope, Boolean> = stored

        override fun save(answers: Map<ConsentScope, Boolean>) {
            stored = answers
            saves += answers
        }
    }

    @Test
    fun startsFromWhatTheStoreHoldsAndDoesNotSaveOnLoad() {
        val store = RecordingStore(mapOf(ConsentScope.Location to true))

        val controller = ConsentController(store)

        assertEquals(mapOf(ConsentScope.Location to true), controller.answers.value)
        assertTrue(store.saves.isEmpty())
    }

    @Test
    fun undecidedStoreStartsEmptyAndOff() {
        val controller = ConsentController(RecordingStore())

        assertFalse(EideticRules.isDecided(controller.answers.value))
        ConsentScope.entries.forEach { assertFalse(EideticRules.isAllowed(it, controller.answers.value)) }
    }

    @Test
    fun setAnswerUpdatesStateAndPersistsIt() {
        val store = RecordingStore()
        val controller = ConsentController(store)

        controller.setAnswer(ConsentScope.Camera, true)

        assertEquals(true, controller.answers.value[ConsentScope.Camera])
        assertEquals(controller.answers.value, store.stored)
        assertEquals(1, store.saves.size)
    }

    @Test
    fun setAnswerKeepsTheOtherScopes() {
        val store = RecordingStore(mapOf(ConsentScope.Contacts to true))
        val controller = ConsentController(store)

        controller.setAnswer(ConsentScope.Camera, false)

        assertEquals(true, controller.answers.value[ConsentScope.Contacts])
        assertEquals(false, controller.answers.value[ConsentScope.Camera])
    }

    @Test
    fun revokeAllRefusesEveryScopeAndPersistsTheRefusal() {
        val store = RecordingStore(ConsentScope.entries.associateWith { true })
        val controller = ConsentController(store)

        controller.revokeAll()

        assertTrue(EideticRules.isDecided(controller.answers.value))
        ConsentScope.entries.forEach { assertFalse(EideticRules.isAllowed(it, store.stored)) }
        assertEquals(controller.answers.value, store.stored)
    }

    @Test
    fun saveAllReplacesTheWholeDraftAndTreatsMissingAsRefused() {
        val store = RecordingStore(ConsentScope.entries.associateWith { true })
        val controller = ConsentController(store)

        controller.saveAll(mapOf(ConsentScope.Location to true))

        assertEquals(
            mapOf(
                ConsentScope.Camera to false,
                ConsentScope.Contacts to false,
                ConsentScope.IdentityDocuments to false,
                ConsentScope.Location to true,
            ),
            store.stored,
        )
        assertEquals(controller.answers.value, store.stored)
        assertEquals(1, store.saves.size)
    }

    @Test
    fun resetOnSignOutLeavesEveryScopeUndecidedInMemoryAndStorage() {
        val store = RecordingStore(ConsentScope.entries.associateWith { true })
        val controller = ConsentController(store)

        controller.reset()

        assertTrue(controller.answers.value.isEmpty())
        assertTrue(store.stored.isEmpty())
        assertEquals(emptyMap<ConsentScope, Boolean>(), store.saves.last())
    }
}
