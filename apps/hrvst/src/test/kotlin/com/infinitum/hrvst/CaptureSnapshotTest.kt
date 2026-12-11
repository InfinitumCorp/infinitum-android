package com.infinitum.hrvst

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CaptureSnapshotTest {

    @Test
    fun capturesAndDecisionsSurviveARoundTrip() {
        val repo = FakeCaptureRepository()
        repo.setStatus("demo-1", ReviewStatus.Keep)
        repo.addStubCapture(CaptureKind.Photo, null)
        repo.addStubCapture(CaptureKind.Clip, "Somewhere")

        val restored = FakeCaptureRepository()
        restored.restore(CaptureSnapshot.decode(CaptureSnapshot.encode(repo.captures.value)))

        assertEquals(repo.captures.value, restored.captures.value)
    }

    @Test
    fun anEmptyListRoundTrips() {
        assertEquals(emptyList<Capture>(), CaptureSnapshot.decode(CaptureSnapshot.encode(emptyList())))
    }

    @Test
    fun damagedDataThrows() {
        val one = """{"id":"a","kind":"Photo","title":"t","capturedAt":"c","status":"New"}"""
        listOf(
            "not json",
            "{}",
            """{"version":2,"captures":[]}""",
            """{"version":1,"captures":[$one,$one]}""",
            """{"version":1,"captures":[{"id":"a","kind":"Video","title":"t","capturedAt":"c","status":"New"}]}""",
            """{"version":1,"captures":[{"id":"a","kind":"Photo","title":"t","capturedAt":"c","status":"New","place":5}]}""",
            """{"version":1,"captures":[{"id":"a","kind":"Clip","title":"t","capturedAt":"c","status":"New","durationSeconds":-3}]}""",
            """{"version":1,"captures":[{"id":"a","kind":"Clip","title":"t","capturedAt":"c","status":"New","durationSeconds":"9"}]}""",
        ).forEach { bad -> assertThrows(bad, Exception::class.java) { CaptureSnapshot.decode(bad) } }
    }

    @Test
    fun aJsonNullPlaceOrDurationReadsAsNoValue() {
        val decoded = CaptureSnapshot.decode(
            """{"version":1,"captures":[{"id":"a","kind":"Clip","title":"t","capturedAt":"c","status":"New","place":null,"durationSeconds":null}]}""",
        ).single()
        assertEquals(null, decoded.place)
        assertEquals(null, decoded.durationSeconds)
    }
}
