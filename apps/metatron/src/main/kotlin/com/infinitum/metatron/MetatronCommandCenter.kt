package com.infinitum.metatron

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Which commands are running, shared by the Dashboard and Commands tabs and kept for the whole
 * process, so a pause is not undone by switching tabs or rotating the phone.
 */
class MetatronCommandCenter(private val catalog: List<MetatronCommand> = MetatronRules.demoCommands) {

    private val state = MutableStateFlow(catalog)
    val commands: StateFlow<List<MetatronCommand>> = state.asStateFlow()

    fun toggle(id: String) {
        state.update { MetatronRules.toggleRunning(it, id) }
    }

    /** Back to the starting states. Called on sign-out. */
    fun reset() {
        state.value = catalog
    }

    /** Saved form: only the running flag of each command, since the catalog comes with the build. */
    fun encode(): String = JSONObject()
        .put("version", VERSION)
        .put("commands", JSONArray().also { array ->
            state.value.forEach { array.put(JSONObject().put("id", it.id).put("running", it.running)) }
        })
        .toString()

    /**
     * Applies saved running flags. A command added since the save keeps its starting state and a
     * removed one is ignored. Throws, changing nothing, when [data] cannot be read.
     */
    fun restore(data: String) {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val array = json.getJSONArray("commands")
        val running = (0 until array.length()).associate { index ->
            val o = array.getJSONObject(index)
            o.getString("id") to o.getBoolean("running")
        }
        state.value = catalog.map { it.copy(running = running[it.id] ?: it.running) }
    }

    private companion object {
        const val VERSION = 1
    }
}
