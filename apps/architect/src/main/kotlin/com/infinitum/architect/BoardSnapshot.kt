package com.infinitum.architect

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the execution board. Pure JSON, so it is testable on the JVM. */
object BoardSnapshot {

    private const val VERSION = 1

    fun encode(board: ExecutionBoard): String = JSONObject()
        .put("version", VERSION)
        .put("projects", array(board.projects.value) { p ->
            JSONObject().put("id", p.id).put("name", p.name).put("summary", p.summary)
        })
        .put("items", array(board.items.value) { item ->
            JSONObject()
                .put("id", item.id)
                .put("projectId", item.projectId)
                .put("title", item.title)
                .put("stage", item.stage.name)
                .put("blockedBy", JSONArray().also { a -> item.blockedBy.forEach { a.put(it) } })
        })
        .put("activity", array(board.activity.value) { line ->
            JSONObject().put("at", line.timestampMillis).put("message", line.message)
        })
        .toString()

    /** Throws, leaving the board untouched, when [data] is not a snapshot this build can read. */
    fun restore(data: String, board: ExecutionBoard) {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val projects = json.getJSONArray("projects").objects { o ->
            Project(o.getString("id"), o.getString("name"), o.getString("summary"))
        }
        val items = json.getJSONArray("items").objects { o ->
            val blockers = o.getJSONArray("blockedBy")
            WorkItem(
                id = o.getString("id"),
                projectId = o.getString("projectId"),
                title = o.getString("title"),
                stage = Stage.valueOf(o.getString("stage")),
                blockedBy = List(blockers.length()) { blockers.getString(it) }.toSet(),
            )
        }
        val activity = json.getJSONArray("activity").objects { o ->
            BoardActivity(o.getLong("at"), o.getString("message"))
        }
        // The board screens key their lists by these ids; a repeat would crash every launch.
        require(projects.map { it.id }.toSet().size == projects.size) { "repeated project id" }
        require(items.map { it.id }.toSet().size == items.size) { "repeated item id" }
        requireBoardRules(projects, items)
        board.restore(projects, items, activity)
    }

    /**
     * The rules ExecutionBoard enforces on every edit must also hold for a restored board: an item
     * belongs to a known project, waits only on other known items, never in a cycle (which would
     * keep every item in it out of DONE and impossible to remove), and is DONE only when all its
     * blockers are DONE.
     */
    private fun requireBoardRules(projects: List<Project>, items: List<WorkItem>) {
        val projectIds = projects.map { it.id }.toSet()
        val byId = items.associateBy { it.id }
        items.forEach { item ->
            require(item.projectId in projectIds) { "item in an unknown project" }
            require(item.id !in item.blockedBy) { "item waits on itself" }
            require(byId.keys.containsAll(item.blockedBy)) { "item waits on an unknown item" }
            if (item.stage == Stage.DONE) {
                require(item.blockedBy.all { byId.getValue(it).stage == Stage.DONE }) { "done item with an open blocker" }
            }
        }
        // Depth-first search; an item met again while still on the current path closes a cycle.
        val finished = mutableSetOf<String>()
        val onPath = mutableSetOf<String>()
        items.forEach { start ->
            if (start.id in finished) return@forEach
            val stack = ArrayDeque<Pair<String, Iterator<String>>>()
            stack.addLast(start.id to byId.getValue(start.id).blockedBy.iterator())
            onPath += start.id
            while (stack.isNotEmpty()) {
                val (id, next) = stack.last()
                if (next.hasNext()) {
                    val child = next.next()
                    require(child !in onPath) { "waiting cycle" }
                    if (child !in finished) {
                        onPath += child
                        stack.addLast(child to byId.getValue(child).blockedBy.iterator())
                    }
                } else {
                    stack.removeLast()
                    onPath -= id
                    finished += id
                }
            }
        }
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
