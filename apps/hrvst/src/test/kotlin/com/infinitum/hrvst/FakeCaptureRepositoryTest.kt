package com.infinitum.hrvst

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FakeCaptureRepositoryTest {

    @Test
    fun demoCaptureIdsAreUnique() {
        val ids = FakeCaptureRepository().captures.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun setStatusOnUnknownIdChangesNothing() {
        val repo = FakeCaptureRepository()
        val before = repo.captures.value
        repo.setStatus("no-such-id", ReviewStatus.Discard)
        assertEquals(before, repo.captures.value)
    }

    @Test
    fun setStatusTouchesOnlyTheMatchingCapture() {
        val repo = FakeCaptureRepository()
        val before = repo.captures.value.associateBy { it.id }
        repo.setStatus("demo-1", ReviewStatus.Keep)

        val after = repo.captures.value.associateBy { it.id }
        assertEquals(ReviewStatus.Keep, after.getValue("demo-1").status)
        // Every other field of the changed capture is preserved.
        assertEquals(before.getValue("demo-1").copy(status = ReviewStatus.Keep), after.getValue("demo-1"))
        // The other captures are untouched.
        assertEquals(before.getValue("demo-2"), after.getValue("demo-2"))
        assertEquals(before.getValue("demo-3"), after.getValue("demo-3"))
    }

    @Test
    fun addStubCaptureNumbersFromTheCurrentSize() {
        val repo = FakeCaptureRepository()
        val start = repo.captures.value.size

        repo.addStubCapture(CaptureKind.Clip, place = "Hall B")
        repo.addStubCapture(CaptureKind.Photo, place = null)

        val added = repo.captures.value.drop(start)
        assertEquals(listOf("stub-${start + 1}", "stub-${start + 2}"), added.map { it.id })
        assertEquals(ReviewStatus.New, added[0].status)
        assertEquals("Hall B", added[0].place)
        assertEquals(10, added[0].durationSeconds)
        assertNull(added[1].durationSeconds)
        assertNull(added[1].place)
    }

    @Test
    fun resetDropsStubsAndReviewDecisions() {
        val repo = FakeCaptureRepository()
        val demo = repo.captures.value
        repo.addStubCapture(CaptureKind.Photo, place = "Hall B")
        repo.setStatus("demo-1", ReviewStatus.Discard)

        repo.reset()

        assertEquals(demo, repo.captures.value)
        // Numbering restarts from the demo set, so ids stay unique after a reset.
        repo.addStubCapture(CaptureKind.Clip, place = null)
        assertEquals("stub-${demo.size + 1}", repo.captures.value.last().id)
    }
}
