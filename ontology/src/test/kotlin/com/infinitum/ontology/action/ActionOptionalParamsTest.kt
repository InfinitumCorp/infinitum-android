package com.infinitum.ontology.action

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ActionOptionalParamsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC)
    private lateinit var store: ObjectStore
    private lateinit var ex: ActionExecutor
    private val owner = Principal("alice", setOf("owner"))

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Note", 1,
                properties = linkedMapOf("noteId" to PropertyType.STRING, "title" to PropertyType.STRING, "body" to PropertyType.STRING, "pinned" to PropertyType.BOOLEAN),
            )
        )
        store = ObjectStore(o, clock)
        val actions = ActionRegistry(o)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Note", setOf("owner"), setOf("owner")))
        actions.register(
            ActionType(
                "note.edit", "Note", ActionKind.MODIFY_OBJECT, setOf("owner"),
                listOf(ActionParameter("title", PropertyType.STRING, required = false), ActionParameter("pinned", PropertyType.BOOLEAN, required = false)),
            )
        )
        actions.register(
            ActionType(
                "note.create", "Note", ActionKind.CREATE_OBJECT, setOf("owner"),
                listOf(ActionParameter("noteId", PropertyType.STRING), ActionParameter("title", PropertyType.STRING, required = false)),
            )
        )
        ex = ActionExecutor(store, actions, policy, AuditLog(), clock)
        store.upsert("Note", mapOf("noteId" to "n1", "title" to "T", "body" to "B", "pinned" to false))
    }

    @Test
    fun omittedOptionalParametersLeaveOtherPropertiesUnchanged() {
        val r = ex.execute(owner, ActionRequest("note.edit", target = "n1", params = mapOf("pinned" to true)))
        assertEquals(ActionStatus.COMMITTED, r.status)
        assertEquals(setOf("pinned"), r.plan!!.changedProperties)
        val n = store.get("Note", "n1")!!.properties
        assertEquals("T", n["title"])
        assertEquals("B", n["body"])
        assertEquals(true, n["pinned"])
    }

    @Test
    fun emptyParamsModifyIsANoOpButStillAudited() {
        val before = store.get("Note", "n1")!!.properties
        val r = ex.execute(owner, ActionRequest("note.edit", target = "n1"))
        assertEquals(ActionStatus.COMMITTED, r.status)
        assertTrue(r.plan!!.changedProperties.isEmpty())
        assertEquals(before, store.get("Note", "n1")!!.properties)
        assertEquals(1, ex.audit.entries().size)
    }

    @Test
    fun dryRunDoesNotWriteButIsAudited() {
        val r = ex.execute(owner, ActionRequest("note.edit", target = "n1", params = mapOf("title" to "New"), dryRun = true))
        assertEquals(ActionStatus.DRY_RUN, r.status)
        assertEquals("New", r.plan!!.after!!["title"])
        assertEquals("T", store.get("Note", "n1")!!.properties["title"])
        assertEquals(1, ex.audit.entries().size)
    }

    @Test
    fun refusedRequestsAreInvalidAndNeverWrite() {
        val bad = listOf(
            ActionRequest("note.edit", target = "n1", params = mapOf("title" to 5)),
            ActionRequest("note.edit", target = "n1", params = mapOf("body" to "x")),
            ActionRequest("note.edit", target = "missing", params = mapOf("title" to "x")),
            ActionRequest("note.edit", params = mapOf("title" to "x")),
            ActionRequest("note.create", target = "n1", params = mapOf("noteId" to "n9")),
            ActionRequest("note.create", params = mapOf("noteId" to "n1")),
            ActionRequest("note.create", params = mapOf("title" to "no key")),
            ActionRequest("nope"),
        )
        for (req in bad) {
            val r = ex.execute(owner, req)
            assertEquals(req.toString(), ActionStatus.INVALID, r.status)
            assertFalse(r.ok)
        }
        assertEquals(bad.size, ex.audit.entries().size)
        assertEquals(1, store.all("Note").size)
        assertEquals("T", store.get("Note", "n1")!!.properties["title"])
    }
}
