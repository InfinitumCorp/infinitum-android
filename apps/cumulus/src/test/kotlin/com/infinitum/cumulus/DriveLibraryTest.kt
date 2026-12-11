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
    fun controlCharacterAndDotNamesAreRejected() {
        val lib = library()
        assertTrue(lib.addFolder(null, "a\nb") is DriveResult.Rejected)
        assertTrue(lib.addFile(null, "x\r\nDeleted everything", 1) is DriveResult.Rejected)
        assertTrue(lib.addFolder(null, ".") is DriveResult.Rejected)
        assertTrue(lib.addFolder(null, "..") is DriveResult.Rejected)
        assertTrue(lib.rename("docs", "a\u0000b") is DriveResult.Rejected)
        assertEquals(DriveResult.Ok, lib.addFolder(null, ".config"))
    }

    @Test
    fun bidiOverrideAndZeroWidthNamesAreRejected() {
        val lib = library()
        // Reads as "invoiceexe.pdf" but is an .exe.
        assertTrue(lib.addFile(null, "invoice\u202Efdp.exe", 1) is DriveResult.Rejected)
        assertTrue(lib.addFile("docs", "Br\u200Bief.pdf", 1) is DriveResult.Rejected)
        assertTrue(lib.rename("f1", "\uFEFFBrief.pdf") is DriveResult.Rejected)
        assertTrue(lib.addFolder(null, "a\u2066b") is DriveResult.Rejected)
        // Emoji sequences (ZWJ) and Persian names (ZWNJ) are real names.
        assertEquals(DriveResult.Ok, lib.addFolder(null, "\uD83D\uDC68\u200D\uD83D\uDC69 Family"))
        assertEquals(DriveResult.Ok, lib.addFolder(null, "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645"))
    }

    @Test
    fun emptyFolderCanBeAddedOnADriveOverQuota() {
        val lib = library(quota = 50L) // the loaded items already use 100 bytes
        assertEquals(DriveResult.Ok, lib.addFolder(null, "Archive"))
        assertTrue(lib.addFile(null, "one.bin", 1) is DriveResult.Rejected)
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

    @Test
    fun hugeFileCannotOverflowPastTheQuota() {
        val lib = library()
        assertTrue(lib.addFile(null, "huge.bin", Long.MAX_VALUE) is DriveResult.Rejected)
        assertTrue(lib.usedBytes() <= lib.quotaBytes)
    }

    @Test
    fun idsStayUniqueAfterDeleteAndReAddInTheSameMillisecond() {
        val lib = library()
        assertEquals(DriveResult.Ok, lib.addFolder(null, "A"))
        assertEquals(DriveResult.Ok, lib.addFolder(null, "B"))
        val a = lib.items.value.first { it.name == "A" }
        assertEquals(DriveResult.Ok, lib.delete(a.id))
        assertEquals(DriveResult.Ok, lib.addFolder(null, "C"))
        val ids = lib.items.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun resetRestoresTheStartingFilesAndClearsActivity() {
        val lib = library()
        assertEquals(DriveResult.Ok, lib.addFolder(null, "Private"))
        lib.delete("f1")

        lib.reset()

        assertEquals(items, lib.items.value)
        assertTrue(lib.activity.value.isEmpty())
    }

    @Test
    fun activityLogIsCappedNewestFirst() {
        val lib = library(quota = Long.MAX_VALUE)
        repeat(DriveLibrary.MAX_ACTIVITY + 25) { n -> lib.addFolder(null, "Folder $n") }
        assertEquals(DriveLibrary.MAX_ACTIVITY, lib.activity.value.size)
        assertTrue(lib.activity.value.first().endsWith("Folder ${DriveLibrary.MAX_ACTIVITY + 24}"))
    }
}
