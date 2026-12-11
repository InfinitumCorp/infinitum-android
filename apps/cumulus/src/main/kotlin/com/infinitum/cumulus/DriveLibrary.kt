package com.infinitum.cumulus

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One file or folder in the demo drive. Demo data only; no real user files are read. */
data class DriveItem(
    val id: String,
    val parentId: String?,
    val name: String,
    val isFolder: Boolean,
    val sizeBytes: Long = 0L,
)

sealed interface DriveResult {
    data object Ok : DriveResult
    data class Rejected(val reason: String) : DriveResult
}

/**
 * Cumulus://Cloud file rules. Pure Kotlin so the rules are testable without Android.
 * Rules: names are required and trimmed, siblings cannot share a name, folders cannot
 * hold files of their own size, and total storage cannot exceed the quota.
 */
class DriveLibrary(
    initial: List<DriveItem> = DemoDrive.items,
    val quotaBytes: Long = DemoDrive.QUOTA_BYTES,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val startItems = initial
    private val mutableItems = MutableStateFlow(initial)
    val items: StateFlow<List<DriveItem>> = mutableItems.asStateFlow()

    private val mutableActivity = MutableStateFlow<List<String>>(emptyList())
    val activity: StateFlow<List<String>> = mutableActivity.asStateFlow()

    /** Back to the starting files with no activity. Called on sign-out. */
    fun reset() {
        mutableItems.value = startItems
        mutableActivity.value = emptyList()
        idSequence = 0L
    }

    fun childrenOf(parentId: String?): List<DriveItem> =
        items.value.filter { it.parentId == parentId }.sortedWith(
            compareBy<DriveItem> { !it.isFolder }.thenBy { it.name.lowercase() },
        )

    fun usedBytes(): Long = items.value.sumOf { it.sizeBytes }

    fun addFolder(parentId: String?, rawName: String): DriveResult =
        add(parentId, rawName, isFolder = true, sizeBytes = 0L)

    fun addFile(parentId: String?, rawName: String, sizeBytes: Long): DriveResult {
        if (sizeBytes < 0) return DriveResult.Rejected("File size cannot be negative.")
        return add(parentId, rawName, isFolder = false, sizeBytes = sizeBytes)
    }

    fun rename(id: String, rawName: String): DriveResult {
        val name = rawName.trim()
        val item = items.value.firstOrNull { it.id == id }
            ?: return DriveResult.Rejected("Unknown item.")
        validateName(name)?.let { return DriveResult.Rejected(it) }
        if (siblingNameTaken(item.parentId, name, exceptId = id)) {
            return DriveResult.Rejected("\"$name\" already exists here.")
        }
        mutableItems.value = items.value.map { if (it.id == id) it.copy(name = name) else it }
        log("Renamed to $name")
        return DriveResult.Ok
    }

    /** Deletes an item and everything inside it. */
    fun delete(id: String): DriveResult {
        val item = items.value.firstOrNull { it.id == id }
            ?: return DriveResult.Rejected("Unknown item.")
        val doomed = collectSubtree(id)
        mutableItems.value = items.value.filterNot { it.id in doomed }
        log("Deleted ${item.name}")
        return DriveResult.Ok
    }

    private fun add(parentId: String?, rawName: String, isFolder: Boolean, sizeBytes: Long): DriveResult {
        val name = rawName.trim()
        validateName(name)?.let { return DriveResult.Rejected(it) }
        if (parentId != null) {
            val parent = items.value.firstOrNull { it.id == parentId }
                ?: return DriveResult.Rejected("Folder not found.")
            if (!parent.isFolder) return DriveResult.Rejected("Files cannot hold other items.")
        }
        if (siblingNameTaken(parentId, name, exceptId = null)) {
            return DriveResult.Rejected("\"$name\" already exists here.")
        }
        // Compare against the space left so a huge size cannot overflow past the quota check.
        // An empty item (a folder) never needs space, even on a drive that is already over quota.
        if (sizeBytes > 0 && sizeBytes > quotaBytes - usedBytes()) {
            return DriveResult.Rejected("Not enough storage. Free up space or upgrade the plan.")
        }
        val id = nextId()
        mutableItems.value = items.value + DriveItem(id, parentId, name, isFolder, sizeBytes)
        log("Added ${if (isFolder) "folder" else "file"} $name")
        return DriveResult.Ok
    }

    /** Unique even when items are deleted and added again within the same millisecond. */
    private fun nextId(): String {
        val stamp = now()
        var id: String
        do {
            id = "item-$stamp-${idSequence++}"
        } while (items.value.any { it.id == id })
        return id
    }

    private var idSequence = 0L

    private fun validateName(name: String): String? = when {
        name.isBlank() -> "Name cannot be empty."
        name.length > MAX_NAME_LENGTH -> "Name is longer than $MAX_NAME_LENGTH characters."
        name.contains('/') -> "Name cannot contain a slash."
        // Invisible format characters count as control characters here: a right-to-left override
        // makes "invoice<RLO>fdp.exe" read as "invoiceexe.pdf", and a zero-width space lets a second
        // "Report.pdf" slip past the sibling-name check. ZWJ and ZWNJ stay allowed (emoji, Persian).
        name.any { it.isISOControl() || isHiddenFormatChar(it) } -> "Name cannot contain control characters."
        name == "." || name == ".." -> "Name cannot be \".\" or \"..\"."
        else -> null
    }

    private fun isHiddenFormatChar(ch: Char): Boolean =
        Character.getType(ch) == Character.FORMAT.toInt() && ch != '\u200C' && ch != '\u200D'

    private fun siblingNameTaken(parentId: String?, name: String, exceptId: String?): Boolean =
        items.value.any {
            it.parentId == parentId && it.id != exceptId && it.name.equals(name, ignoreCase = true)
        }

    private fun collectSubtree(rootId: String): Set<String> {
        val result = mutableSetOf(rootId)
        var frontier = listOf(rootId)
        while (frontier.isNotEmpty()) {
            val next = items.value.filter { it.parentId in frontier }.map { it.id }
            result += next
            frontier = next
        }
        return result
    }

    /** Newest first, capped at [MAX_ACTIVITY] entries so a long session cannot grow the log without bound. */
    private fun log(message: String) {
        mutableActivity.value = (listOf("${now()} · $message") + mutableActivity.value).take(MAX_ACTIVITY)
    }

    companion object {
        const val MAX_NAME_LENGTH = 120
        const val MAX_ACTIVITY = 200
    }
}

/** Demo drive: fake folders and files only. */
object DemoDrive {
    const val QUOTA_BYTES = 5L * 1024 * 1024 * 1024

    val items: List<DriveItem> = listOf(
        DriveItem("docs", null, "Documents", isFolder = true),
        DriveItem("media", null, "Media", isFolder = true),
        DriveItem("archive", null, "Archive", isFolder = true),
        DriveItem("f-brief", "docs", "Project brief.pdf", isFolder = false, sizeBytes = 812_000),
        DriveItem("f-notes", "docs", "Meeting notes.md", isFolder = false, sizeBytes = 14_000),
        DriveItem("f-photo", "media", "Office photo.jpg", isFolder = false, sizeBytes = 3_400_000),
        DriveItem("f-old", "archive", "2025 export.zip", isFolder = false, sizeBytes = 220_000_000),
    )
}
