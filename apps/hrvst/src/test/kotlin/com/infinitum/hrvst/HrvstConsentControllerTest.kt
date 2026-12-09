package com.infinitum.hrvst

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HrvstConsentControllerTest {

    /** In-memory store that records every save, so tests can check what was persisted. */
    private class RecordingStore(initial: HrvstAnswers = emptyMap()) : HrvstConsentStore {
        var stored: HrvstAnswers = initial
        val saves = mutableListOf<HrvstAnswers>()

        override fun load(): HrvstAnswers = stored

        override fun save(answers: HrvstAnswers) {
            stored = answers
            saves += answers
        }
    }

    @Test
    fun startsFromWhatTheStoreHoldsAndDoesNotSaveOnLoad() {
        val store = RecordingStore(mapOf(CaptureScope.Location to true))

        val controller = HrvstConsentController(store)

        assertEquals(mapOf(CaptureScope.Location to true), controller.answers.value)
        assertTrue(store.saves.isEmpty())
    }

    @Test
    fun setAnswerUpdatesStateAndPersistsIt() {
        val store = RecordingStore()
        val controller = HrvstConsentController(store)

        controller.setAnswer(CaptureScope.GlassesCamera, true)

        assertTrue(HrvstRules.canCapture(controller.answers.value))
        assertEquals(controller.answers.value, store.stored)
        assertEquals(1, store.saves.size)
    }

    @Test
    fun setAnswerKeepsTheOtherScopes() {
        val store = RecordingStore(mapOf(CaptureScope.Microphone to true))
        val controller = HrvstConsentController(store)

        controller.setAnswer(CaptureScope.GlassesCamera, false)

        assertEquals(true, controller.answers.value[CaptureScope.Microphone])
        assertEquals(false, controller.answers.value[CaptureScope.GlassesCamera])
    }

    @Test
    fun revokeAllRefusesEveryScopeAndPersistsTheRefusal() {
        val store = RecordingStore(CaptureScope.entries.associateWith { true })
        val controller = HrvstConsentController(store)

        controller.revokeAll()

        assertTrue(HrvstRules.isDecided(controller.answers.value))
        CaptureScope.entries.forEach { assertFalse(HrvstRules.isAllowed(it, store.stored)) }
        assertEquals(controller.answers.value, store.stored)
    }

    @Test
    fun saveAllReplacesTheWholeDraftAndTreatsMissingAsRefused() {
        val store = RecordingStore(CaptureScope.entries.associateWith { true })
        val controller = HrvstConsentController(store)

        controller.saveAll(mapOf(CaptureScope.Location to true))

        assertEquals(
            mapOf(
                CaptureScope.GlassesCamera to false,
                CaptureScope.Microphone to false,
                CaptureScope.Location to true,
            ),
            store.stored,
        )
        assertEquals(controller.answers.value, store.stored)
    }

    @Test
    fun resetOnSignOutLeavesEveryScopeUndecidedInMemoryAndStorage() {
        val store = RecordingStore(CaptureScope.entries.associateWith { true })
        val controller = HrvstConsentController(store)

        controller.reset()

        assertTrue(controller.answers.value.isEmpty())
        assertTrue(store.stored.isEmpty())
        assertFalse(HrvstRules.isDecided(controller.answers.value))
        assertFalse(HrvstRules.canCapture(controller.answers.value))
    }
}
