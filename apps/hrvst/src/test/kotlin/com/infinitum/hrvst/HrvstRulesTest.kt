package com.infinitum.hrvst

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HrvstRulesTest {

    private val allOn = CaptureScope.entries.associateWith { true }

    @Test
    fun undecidedUntilEveryScopeHasAnAnswer() {
        assertFalse(HrvstRules.isDecided(emptyMap()))
        assertFalse(HrvstRules.isDecided(mapOf(CaptureScope.Microphone to false)))
        assertTrue(HrvstRules.isDecided(allOn))
    }

    @Test
    fun everyScopeIsOffUnlessExplicitlyAllowed() {
        CaptureScope.entries.forEach { assertFalse(HrvstRules.isAllowed(it, emptyMap())) }
        assertFalse(HrvstRules.isAllowed(CaptureScope.Location, mapOf(CaptureScope.Location to false)))
    }

    @Test
    fun captureNeedsGlassesCameraConsent() {
        assertFalse(HrvstRules.canCapture(emptyMap()))
        assertEquals(CaptureScope.GlassesCamera, HrvstRules.captureBlocker(emptyMap()))
        assertTrue(HrvstRules.canCapture(mapOf(CaptureScope.GlassesCamera to true)))
        assertNull(HrvstRules.captureBlocker(mapOf(CaptureScope.GlassesCamera to true)))
    }

    @Test
    fun placeIsDroppedWhenLocationIsNotAllowed() {
        assertNull(HrvstRules.placeFor("Hall B", emptyMap()))
        assertEquals("Hall B", HrvstRules.placeFor("  Hall B  ", mapOf(CaptureScope.Location to true)))
        assertNull(HrvstRules.placeFor("   ", mapOf(CaptureScope.Location to true)))
    }

    @Test
    fun withAnswerKeepsOtherAnswers() {
        val start = mapOf(CaptureScope.Microphone to true)
        val next = HrvstRules.withAnswer(start, CaptureScope.Location, false)
        assertEquals(true, next[CaptureScope.Microphone])
        assertEquals(false, next[CaptureScope.Location])
        assertEquals(mapOf(CaptureScope.Microphone to true), start)
    }

    @Test
    fun revokeAllRefusesEveryScope() {
        val revoked = HrvstRules.revokeAll()
        assertTrue(HrvstRules.isDecided(revoked))
        CaptureScope.entries.forEach { assertFalse(HrvstRules.isAllowed(it, revoked)) }
    }

    @Test
    fun fromDraftTreatsMissingAsRefused() {
        val answers = HrvstRules.fromDraft(mapOf(CaptureScope.GlassesCamera to true))
        assertTrue(HrvstRules.isDecided(answers))
        assertTrue(HrvstRules.isAllowed(CaptureScope.GlassesCamera, answers))
        assertFalse(HrvstRules.isAllowed(CaptureScope.Microphone, answers))
    }

    private val sample = listOf(
        Capture("a", CaptureKind.Clip, "A", "t", 42, null, ReviewStatus.New),
        Capture("b", CaptureKind.Photo, "B", "t", null, null, ReviewStatus.Keep),
        Capture("c", CaptureKind.Clip, "C", "t", 5, null, ReviewStatus.Discard),
    )

    @Test
    fun withStatusChangesOnlyTheMatchingCapture() {
        val updated = HrvstRules.withStatus(sample, "a", ReviewStatus.Keep)
        assertEquals(ReviewStatus.Keep, updated.first { it.id == "a" }.status)
        assertEquals(ReviewStatus.Keep, updated.first { it.id == "b" }.status)
        assertEquals(sample, HrvstRules.withStatus(sample, "missing", ReviewStatus.Keep))
    }

    @Test
    fun filtersSelectByStatus() {
        assertEquals(3, HrvstRules.visible(sample, ReviewFilter.All).size)
        assertEquals(listOf("a"), HrvstRules.visible(sample, ReviewFilter.New).map { it.id })
        assertEquals(listOf("b"), HrvstRules.visible(sample, ReviewFilter.Keep).map { it.id })
        assertEquals(listOf("c"), HrvstRules.visible(sample, ReviewFilter.Discard).map { it.id })
    }

    @Test
    fun countsCoverEveryStatus() {
        val counts = HrvstRules.counts(sample)
        assertEquals(1, counts[ReviewStatus.New])
        assertEquals(1, counts[ReviewStatus.Keep])
        assertEquals(1, counts[ReviewStatus.Discard])
    }

    @Test
    fun formatsDurations() {
        assertEquals("0:42", HrvstRules.formatDuration(42))
        assertEquals("2:05", HrvstRules.formatDuration(125))
        assertEquals("", HrvstRules.formatDuration(null))
        assertEquals("", HrvstRules.formatDuration(-1))
    }

    @Test
    fun detailLineHidesPlaceUnlessLocationIsAllowed() {
        val clip = Capture("x", CaptureKind.Clip, "Walk", "Demo · 09:14", 42, "Demo place A", ReviewStatus.New)
        assertEquals("Clip · Demo · 09:14 · 0:42 · Demo place A", HrvstRules.detailLine(clip, allOn))
        val noLocation = HrvstRules.withAnswer(allOn, CaptureScope.Location, false)
        assertEquals("Clip · Demo · 09:14 · 0:42", HrvstRules.detailLine(clip, noLocation))
        assertEquals("Clip · Demo · 09:14 · 0:42", HrvstRules.detailLine(clip, emptyMap()))
        val photo = clip.copy(kind = CaptureKind.Photo, durationSeconds = null, place = "  ")
        assertEquals("Photo · Demo · 09:14", HrvstRules.detailLine(photo, allOn))
    }
}
