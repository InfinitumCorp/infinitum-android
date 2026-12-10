package com.infinitum.architect

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where a work item sits in the execution flow, in order. */
enum class Stage { BACKLOG, IN_PROGRESS, REVIEW, DONE;

    /** The next stage in the flow, or null when already done. */
    fun next(): Stage? = entries.getOrNull(ordinal + 1)
}

/** A named body of work, such as a client deliverable or an internal build. */
data class Project(val id: String, val name: String, val summary: String)

/**
 * One unit of execution. [blockedBy] holds ids of other items that must be DONE first.
 */
data class WorkItem(
    val id: String,
    val projectId: String,
    val title: String,
    val stage: Stage = Stage.BACKLOG,
    val blockedBy: Set<String> = emptySet(),
)

/** Outcome of an attempted board change. Rejections carry a reason the screen can show. */
sealed interface BoardResult {
    data object Ok : BoardResult
    data object NoChange : BoardResult
    data class Rejected(val reason: String) : BoardResult
}

/** Counts for one project, used by the Projects screen. */
data class Progress(val total: Int, val done: Int) {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

/** One line in the board's activity log. */
data class BoardActivity(val timestampMillis: Long, val message: String)

/**
 * In-memory execution board for ARCHITECT. Pure Kotlin, so the flow rules are unit-tested on the JVM.
 *
 * Rules:
 * - Items move forward one stage at a time, or back to any earlier stage (reopening).
 * - An item cannot enter DONE while any item it is blocked by is not DONE.
 * - An item cannot block itself, and blockers must exist in the same board.
 * - An item that other items wait on cannot be removed.
 * - Blank titles are rejected.
 */
class ExecutionBoard(
    projects: List<Project> = DemoPlan.projects,
    items: List<WorkItem> = DemoPlan.items,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val initialProjects = projects
    private val initialItems = items
    private val projectsState = MutableStateFlow(initialProjects)
    private val itemsState = MutableStateFlow(initialItems)
    private val activityState = MutableStateFlow<List<BoardActivity>>(emptyList())
    private var nextId = 1000

    val projects: StateFlow<List<Project>> = projectsState.asStateFlow()
    val items: StateFlow<List<WorkItem>> = itemsState.asStateFlow()
    val activity: StateFlow<List<BoardActivity>> = activityState.asStateFlow()

    /**
     * Back to the board this one was built with: every move, added item, block and activity line
     * is dropped. Called on sign-out so the next person on this device starts from a clean board.
     */
    fun reset() {
        projectsState.value = initialProjects
        itemsState.value = initialItems
        activityState.value = emptyList()
        nextId = 1000
    }

    /** Replaces the board with a saved copy. */
    fun restore(projects: List<Project>, items: List<WorkItem>, activity: List<BoardActivity>) {
        projectsState.value = projects
        itemsState.value = items
        activityState.value = activity.take(MAX_ACTIVITY)
        nextId = 1000
    }

    /** Moves an item to [target]. Returns [BoardResult.NoChange] when it is already there. */
    fun move(itemId: String, target: Stage): BoardResult {
        val item = find(itemId) ?: return BoardResult.Rejected("Unknown item")
        if (item.stage == target) return BoardResult.NoChange
        if (target == Stage.DONE) {
            val open = openBlockers(item)
            if (open.isNotEmpty()) {
                return BoardResult.Rejected("Blocked by ${open.joinToString { it.title }}")
            }
        }
        // Reopening an item that a DONE item waits on would leave that item done with an open
        // blocker, the same state block() refuses. Reopen the done dependants first.
        if (item.stage == Stage.DONE) {
            val doneDependants = itemsState.value.filter { itemId in it.blockedBy && it.stage == Stage.DONE }
            if (doneDependants.isNotEmpty()) {
                return BoardResult.Rejected("Done items wait on it: ${doneDependants.joinToString { it.title }}")
            }
        }
        replace(item.copy(stage = target))
        log("Moved \"${item.title}\" to ${target.label()}")
        return BoardResult.Ok
    }

    /** Advances an item to the next stage. */
    fun advance(itemId: String): BoardResult {
        val item = find(itemId) ?: return BoardResult.Rejected("Unknown item")
        val next = item.stage.next() ?: return BoardResult.NoChange
        return move(itemId, next)
    }

    /** Adds a new backlog item to [projectId]. Returns the new item, or null when the input is rejected. */
    fun addItem(projectId: String, title: String): WorkItem? {
        val clean = title.trim()
        if (clean.isEmpty()) return null
        if (projectsState.value.none { it.id == projectId }) return null
        // Skip ids already on the board (seeded or injected items), so a new item never shares an id.
        var id: String
        do { id = "w${nextId++}" } while (find(id) != null)
        val item = WorkItem(id = id, projectId = projectId, title = clean)
        itemsState.value = itemsState.value + item
        log("Added \"$clean\"")
        return item
    }

    /** Makes [itemId] wait for [blockerId]. */
    fun block(itemId: String, blockerId: String): BoardResult {
        if (itemId == blockerId) return BoardResult.Rejected("An item cannot block itself")
        val item = find(itemId) ?: return BoardResult.Rejected("Unknown item")
        val blocker = find(blockerId) ?: return BoardResult.Rejected("Unknown blocker")
        if (blockerId in item.blockedBy) return BoardResult.NoChange
        // An item may only be DONE with no open blockers; adding one afterwards would break that rule.
        if (item.stage == Stage.DONE && blocker.stage != Stage.DONE) {
            return BoardResult.Rejected("A done item cannot wait on an open one")
        }
        // Adding itemId -> blockerId closes a waiting cycle whenever blockerId already waits,
        // directly or transitively, on itemId. A cycle would keep both items out of DONE forever
        // (each is blocked by the other) while also letting neither be removed. Refuse it.
        if (itemId in closure(blockerId)) {
            return BoardResult.Rejected("Blocking relationship would form a cycle")
        }
        replace(item.copy(blockedBy = item.blockedBy + blockerId))
        log("\"${item.title}\" now waits on \"${find(blockerId)?.title}\"")
        return BoardResult.Ok
    }

    /** Removes a wait. Returns [BoardResult.NoChange] when the wait did not exist. */
    fun unblock(itemId: String, blockerId: String): BoardResult {
        val item = find(itemId) ?: return BoardResult.Rejected("Unknown item")
        if (blockerId !in item.blockedBy) return BoardResult.NoChange
        replace(item.copy(blockedBy = item.blockedBy - blockerId))
        log("\"${item.title}\" no longer waits on \"${find(blockerId)?.title}\"")
        return BoardResult.Ok
    }

    /**
     * Deletes an item. Rejected while other items still wait on it, so no wait points at a missing item.
     * Returns [BoardResult.Rejected] with the names of the dependants when removal is refused.
     */
    fun removeItem(itemId: String): BoardResult {
        val item = find(itemId) ?: return BoardResult.Rejected("Unknown item")
        val dependants = itemsState.value.filter { itemId in it.blockedBy }
        if (dependants.isNotEmpty()) {
            return BoardResult.Rejected("Other items wait on it: ${dependants.joinToString { it.title }}")
        }
        itemsState.value = itemsState.value.filter { it.id != itemId }
        log("Removed \"${item.title}\"")
        return BoardResult.Ok
    }

    /** Items in [stage], across every project. */
    fun itemsIn(stage: Stage): List<WorkItem> = itemsState.value.filter { it.stage == stage }

    /** Items that are blocked by something not yet DONE. */
    fun openBlockers(item: WorkItem): List<WorkItem> =
        item.blockedBy.mapNotNull { find(it) }.filter { it.stage != Stage.DONE }

    fun progressOf(projectId: String): Progress {
        val mine = itemsState.value.filter { it.projectId == projectId }
        return Progress(total = mine.size, done = mine.count { it.stage == Stage.DONE })
    }

    /** All ids that [fromId] waits on, directly or transitively (via blockedBy), including itself. */
    private fun closure(fromId: String): Set<String> {
        val seen = mutableSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.addLast(fromId)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (!seen.add(current)) continue
            find(current)?.blockedBy?.forEach { stack.addLast(it) }
        }
        return seen
    }

    private fun find(id: String): WorkItem? = itemsState.value.firstOrNull { it.id == id }

    private fun replace(updated: WorkItem) {
        itemsState.value = itemsState.value.map { if (it.id == updated.id) updated else it }
    }

    private fun log(message: String) {
        activityState.value = (listOf(BoardActivity(clock(), message)) + activityState.value).take(MAX_ACTIVITY)
    }

    companion object {
        /** Newest activity lines kept; older ones are dropped so a long session cannot grow memory without bound. */
        const val MAX_ACTIVITY = 200
    }

    private fun Stage.label(): String = when (this) {
        Stage.BACKLOG -> "Backlog"
        Stage.IN_PROGRESS -> "In progress"
        Stage.REVIEW -> "Review"
        Stage.DONE -> "Done"
    }
}

/** Demo plan shown until a real ARCHITECT backend is connected. Clearly fake data, no client names. */
object DemoPlan {
    val projects = listOf(
        Project("p-site", "Marketing site", "Launch page and pricing"),
        Project("p-ops", "Operations", "Internal runbooks and handoffs"),
    )

    val items = listOf(
        WorkItem("w1", "p-site", "Write hero copy", Stage.DONE),
        WorkItem("w2", "p-site", "Build pricing table", Stage.IN_PROGRESS, blockedBy = setOf("w4")),
        WorkItem("w3", "p-site", "Review analytics events", Stage.REVIEW),
        WorkItem("w4", "p-ops", "Confirm hosting plan", Stage.BACKLOG),
        WorkItem("w5", "p-ops", "Draft handoff checklist", Stage.BACKLOG),
    )
}
