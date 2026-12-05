package com.infinitum.cumulus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class DriveLibraryTest {

    private val items = listOf(
        DriveItem("docs", null, "Documents", isFolder = true),
        DriveItem("f1", "docs", "Brief.pdf", isFolder = false, sizeBytes = 100),
    )

    private fun library(quota: Long = 1_000L) = DriveLibrary(items, quota) { 42L }

    @Test
    fun childrenAreSortedFoldersFirstThenName() {
        val lib = DriveLibrary(
            listOf(
                DriveItem("z", null, "zeta.txt", isFolder = false),
                DriveItem("b", null, "Beta", isFolder = true),
                DriveItem("a", null, "alpha", isFolder = true),
            ),
            quotaBytes = 1_000L,
        ) { 0L }
        assertEquals(listOf("alpha", "Beta", "zeta.txt"), lib.childrenOf(null).map { it.name })
    }

    @Test
    fun blankAndSlashNamesAreRejected() {
        val lib = library()
        assertTrue(lib.addFolder(null, "   ") is DriveResult.Rejected)
        assertTrue(lib.addFolder(null, "a/b") is DriveResult.Rejected)
        assertEquals(items.size, lib.items.value.size)
    }

    @Test
    fun siblingNamesAreUniqueIgnoringCase() {
        val lib = library()
        assertTrue(lib.addFile("docs", "brief.PDF", 10) is DriveResult.Rejected)
        assertEquals(DriveResult.Ok, lib.addFile("docs", "Other.pdf", 10))
    }

    @Test
    fun filesCannotHoldChildren() {
        val lib = library()
        assertTrue(lib.addFolder("f1", "inside") is DriveResult.Rejected)
    }

    @Test
    fun quotaBlocksOversizeUploads() {
        val lib = library(quota = 500L)
        assertEquals(DriveResult.Ok, lib.addFile(null, "small.bin", 300))
        assertTrue(lib.addFile(null, "big.bin", 200) is DriveResult.Rejected)
        assertEquals(400L, lib.usedBytes())
    }

    @Test
    fun deleteRemovesSubtree() {
        val lib = library()
        assertEquals(DriveResult.Ok, lib.delete("docs"))
        assertFalse(lib.items.value.any { it.id == "f1" || it.id == "docs" })
    }

    @Test
    fun renameKeepsUniqueness() {
        val lib = library()
        assertEquals(DriveResult.Ok, lib.rename("f1", "  Renamed.pdf  "))
        assertEquals("Renamed.pdf", lib.items.value.first { it.id == "f1" }.name)
        assertEquals(DriveResult.Ok, lib.addFile("docs", "Other.pdf", 10))
        assertTrue(lib.rename("f1", "other.PDF") is DriveResult.Rejected)
    }

    @Test
    fun activityIsNewestFirst() {
        val lib = library()
        lib.addFolder(null, "One")
        lib.addFolder(null, "Two")
        assertTrue(lib.activity.value.first().endsWith("Added folder Two"))
    }

    @Test
    fun demoDriveFitsItsQuota() {
        val lib = DriveLibrary()
        assertTrue(lib.usedBytes() <= lib.quotaBytes)
    }
}
