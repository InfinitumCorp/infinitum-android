package com.infinitum.ontology.query

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.Direction
import com.infinitum.ontology.Filter
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.action.RowRule
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class QueryEngineTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)
    private lateinit var o: Ontology
    private lateinit var store: ObjectStore
    private lateinit var policy: AccessPolicy
    private lateinit var ex: ActionExecutor
    private lateinit var metrics: GovernedMetricRegistry
    private lateinit var q: QueryEngine

    private val alice = Principal("alice", setOf("owner"), mapOf("region" to "eu"))
    private val bob = Principal("bob", setOf("owner"), mapOf("region" to "us"))
    private val admin = Principal("admin", setOf("admin"))
    private val guest = Principal("guest", setOf("viewer"))
    private val carol = Principal("carol", setOf("owner"))

    @Before
    fun setUp() {
        o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Team", 1,
                properties = linkedMapOf("teamId" to PropertyType.STRING, "name" to PropertyType.STRING, "region" to PropertyType.STRING),
                required = setOf("name", "region"),
            )
        )
        o.registerObjectType(
            ObjectType(
                "Person", 1,
                properties = linkedMapOf(
                    "personId" to PropertyType.STRING, "name" to PropertyType.STRING,
                    "region" to PropertyType.STRING, "salary" to PropertyType.DOUBLE,
                ),
                required = setOf("name", "region"),
            )
        )
        o.registerObjectType(
            ObjectType(
                "Task", 1,
                properties = linkedMapOf(
                    "taskId" to PropertyType.STRING, "title" to PropertyType.STRING, "region" to PropertyType.STRING,
                    "points" to PropertyType.INTEGER, "status" to PropertyType.STRING,
                ),
                required = setOf("title", "region"),
            )
        )
        o.registerLinkType(LinkType("memberOf", "Person", "Team", Cardinality.MANY_TO_ONE))
        o.registerLinkType(LinkType("assigned", "Person", "Task", Cardinality.ONE_TO_MANY))
        o.registerLinkType(LinkType("dependsOn", "Task", "Task", Cardinality.MANY_TO_MANY))
        store = ObjectStore(o, clock)
        policy = AccessPolicy(o)
        val row = RowRule("region", "region")
        policy.register(TypePolicy("Team", setOf("owner", "admin", "agent"), setOf("owner", "admin", "agent"), row, setOf("admin")))
        policy.register(
            TypePolicy(
                "Person", setOf("owner", "admin", "agent"), setOf("owner", "admin", "agent"),
                row, setOf("admin"), columnRoles = mapOf("salary" to setOf("admin")),
            )
        )
        policy.register(TypePolicy("Task", setOf("owner", "admin", "agent"), setOf("owner", "admin", "agent"), row, setOf("admin")))
        ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        metrics = GovernedMetricRegistry(o)
        metrics.register(GovernedMetric("task_points_total", "Task", Aggregation.SUM, "points"))
        metrics.register(GovernedMetric("task_count", "Task", Aggregation.COUNT))
        metrics.register(GovernedMetric("task_points_done", "Task", Aggregation.SUM, "points", filter = Filter.Eq("status", "done")))
        metrics.register(GovernedMetric("person_salary_avg", "Person", Aggregation.AVG, "salary"))
        metrics.register(GovernedMetric("person_count", "Person", Aggregation.COUNT))
        metrics.register(
            GovernedMetric(
                "senior_salary_total", "Person", Aggregation.SUM, "salary",
                filter = Filter.Compare("salary", Filter.Op.GT, 150.0),
            )
        )
        q = QueryEngine(ex, metrics)

        store.upsert("Team", mapOf("teamId" to "t-eu", "name" to "EU", "region" to "eu"))
        store.upsert("Team", mapOf("teamId" to "t-us", "name" to "US", "region" to "us"))
        store.upsert("Person", mapOf("personId" to "p1", "name" to "Ann", "region" to "eu", "salary" to 100.0))
        store.upsert("Person", mapOf("personId" to "p2", "name" to "Ben", "region" to "eu", "salary" to 200.0))
        store.upsert("Person", mapOf("personId" to "p3", "name" to "Cat", "region" to "us", "salary" to 300.0))
        store.upsert("Task", mapOf("taskId" to "k1", "title" to "A", "region" to "eu", "points" to 5, "status" to "open"))
        store.upsert("Task", mapOf("taskId" to "k2", "title" to "B", "region" to "eu", "points" to 8, "status" to "open"))
        store.upsert("Task", mapOf("taskId" to "k3", "title" to "C", "region" to "us", "points" to 3, "status" to "done"))
        store.upsert("Task", mapOf("taskId" to "k4", "title" to "D", "region" to "eu", "points" to 2, "status" to "done"))
        store.upsert("Task", mapOf("taskId" to "k5", "title" to "E", "region" to "eu", "points" to 1)) // status missing
        store.link("memberOf", "p1", "t-eu")
        store.link("memberOf", "p2", "t-eu")
        store.link("memberOf", "p3", "t-us")
        store.link("assigned", "p1", "k1")
        store.link("assigned", "p1", "k2")
        store.link("assigned", "p2", "k4")
        store.link("assigned", "p3", "k3")
        store.link("dependsOn", "k1", "k2")
        store.link("dependsOn", "k1", "k3")
        store.link("dependsOn", "k2", "k3")
        store.link("dependsOn", "k3", "k4")
        store.link("dependsOn", "k4", "k1") // cycle
    }

    private fun keys(list: List<com.infinitum.ontology.OntologyObject>) = list.map { it.key }

    // ---- search ----

    @Test
    fun searchFiltersSortsAndPages() {
        val all = q.search(admin, "Task", orderBy = listOf(SortKey("points", descending = true)))
        assertEquals(listOf("k2", "k1", "k3", "k4", "k5"), keys(all))
        val page = q.search(admin, "Task", orderBy = listOf(SortKey("points", descending = true)), limit = 2, offset = 1)
        assertEquals(listOf("k1", "k3"), keys(page))
        val open = q.search(admin, "Task", filter = Filter.Eq("status", "open"), orderBy = listOf(SortKey("points")))
        assertEquals(listOf("k1", "k2"), keys(open))
        // nulls sort first ascending, last descending
        assertEquals("k5", q.search(admin, "Task", orderBy = listOf(SortKey("status"))).first().key)
        assertEquals("k5", q.search(admin, "Task", orderBy = listOf(SortKey("status", descending = true))).last().key)
        // multi-key sort: region then points desc
        assertEquals(listOf("k2", "k1", "k4", "k5", "k3"), keys(q.search(admin, "Task", orderBy = listOf(SortKey("region"), SortKey("points", true)))))
        // offset past the end is empty, null limit returns the rest
        assertTrue(q.search(admin, "Task", offset = 99).isEmpty())
        assertEquals(3, q.search(admin, "Task", offset = 2).size)
    }

    @Test
    fun searchAppliesRowScopeAndMasksHiddenColumns() {
        assertEquals(setOf("k1", "k2", "k4", "k5"), keys(q.search(alice, "Task")).toSet())
        assertEquals(listOf("k3"), keys(q.search(bob, "Task")))
        val persons = q.search(alice, "Person")
        assertEquals(setOf("p1", "p2"), keys(persons).toSet())
        assertTrue(persons.all { "salary" !in it.properties })
        assertTrue(q.search(admin, "Person").all { "salary" in it.properties })
    }

    @Test
    fun searchRefusesHiddenColumnsInFilterAndSort() {
        assertThrows(SecurityException::class.java) {
            q.search(alice, "Person", filter = Filter.Eq("salary", 100.0))
        }
        assertThrows(SecurityException::class.java) {
            q.search(alice, "Person", orderBy = listOf(SortKey("salary")))
        }
        // admin may use the column
        assertEquals(listOf("p2", "p3"), keys(q.search(admin, "Person", filter = Filter.Compare("salary", Filter.Op.GT, 150.0))))
    }

    @Test
    fun searchValidatesArgumentsAndPolicy() {
        assertThrows(OntologyValidationException::class.java) { q.search(admin, "Task", limit = 0) }
        assertThrows(OntologyValidationException::class.java) { q.search(admin, "Task", limit = QueryEngine.MAX_LIMIT + 1) }
        assertThrows(OntologyValidationException::class.java) { q.search(admin, "Task", offset = -1) }
        assertThrows(OntologyValidationException::class.java) {
            q.search(admin, "Task", orderBy = listOf(SortKey("points"), SortKey("points", true)))
        }
        assertThrows(OntologyValidationException::class.java) { q.search(admin, "Task", orderBy = listOf(SortKey("nope"))) }
        assertThrows(OntologyValidationException::class.java) { q.search(admin, "Nope") }
        assertThrows(SecurityException::class.java) { q.search(guest, "Task") }
        // an owner without the row-rule attribute sees nothing
        assertTrue(q.search(carol, "Task").isEmpty())
    }

    @Test
    fun getObjectRespectsPolicy() {
        assertEquals("p1", q.getObject(alice, "Person", "p1")?.key)
        assertNull(q.getObject(alice, "Person", "p3"))
        assertNull(q.getObject(alice, "Person", "missing"))
        assertTrue("salary" !in q.getObject(alice, "Person", "p1")!!.properties)
        assertThrows(SecurityException::class.java) { q.getObject(guest, "Task", "k1") }
        assertThrows(OntologyValidationException::class.java) { q.getObject(admin, "Nope", "x") }
    }

    // ---- neighbours ----

    @Test
    fun neighboursArePolicyFiltered() {
        val aliceTeam = q.neighbours(alice, "Team", "t-eu", linkTypeId = "memberOf")
        assertEquals(setOf("p1", "p2"), aliceTeam.map { it.obj.key }.toSet())
        assertTrue(aliceTeam.all { it.linkTypeId == "memberOf" && !it.outgoing })
        assertTrue(q.neighbours(bob, "Team", "t-eu").isEmpty()) // t-eu is outside bob's scope
        assertEquals(setOf("p1", "p2"), q.neighbours(admin, "Team", "t-eu").map { it.obj.key }.toSet())
        // hidden row as origin: empty, not an error
        assertTrue(q.neighbours(alice, "Task", "k3").isEmpty())
        // hidden columns are masked on the neighbour too
        val p1 = q.neighbours(alice, "Team", "t-eu").first { it.obj.key == "p1" }
        assertTrue("salary" !in p1.obj.properties)
        // direction: memberOf points Person -> Team
        assertTrue(q.neighbours(admin, "Team", "t-eu", linkTypeId = "memberOf", direction = Direction.OUTGOING).isEmpty())
        assertEquals(2, q.neighbours(admin, "Team", "t-eu", direction = Direction.INCOMING).size)
        // a neighbour the caller may not read is dropped
        assertEquals(setOf("k1", "k2"), q.neighbours(alice, "Person", "p1", linkTypeId = "assigned").map { it.obj.key }.toSet())
        assertTrue(q.neighbours(alice, "Person", "p3").isEmpty())
    }

    @Test
    fun neighboursValidateArguments() {
        assertThrows(OntologyValidationException::class.java) { q.neighbours(admin, "Task", "k1", linkTypeId = "nope") }
        assertThrows(OntologyValidationException::class.java) { q.neighbours(admin, "Nope", "x") }
        assertThrows(SecurityException::class.java) { q.neighbours(guest, "Task", "k1") }
        assertTrue(q.neighbours(admin, "Task", "missing").isEmpty())
    }

    // ---- traverse ----

    @Test
    fun traverseFindsMultiHopPathsWithDepthLimit() {
        val d1 = q.traverse(admin, "Team", "t-eu", maxDepth = 1)
        assertEquals(listOf("p1", "p2"), d1.map { it.end.key })
        assertTrue(d1.all { it.depth == 1 && it.origin == ObjectRef("Team", "t-eu") })

        val d2 = q.traverse(admin, "Team", "t-eu", maxDepth = 2)
        assertEquals(listOf("p1", "p2", "k1", "k2", "k4"), d2.map { it.end.key })
        val k1 = d2.first { it.end.key == "k1" }
        assertEquals(listOf(ObjectRef("Team", "t-eu"), ObjectRef("Person", "p1"), ObjectRef("Task", "k1")), k1.nodes)
        assertEquals(listOf("memberOf", "assigned"), k1.linkTypes)

        val d4 = q.traverse(admin, "Team", "t-eu", maxDepth = 4)
        assertEquals(
            listOf("p1", "p2", "k1", "k2", "k4", "k3", "p3"),
            d4.map { it.end.key },
        )
        assertEquals(3, d4.first { it.end.key == "k3" }.depth)
        assertEquals(4, d4.first { it.end.key == "p3" }.depth)
        // every reachable object appears once (the cycle k4 -> k1 does not loop)
        assertEquals(d4.size, d4.map { it.end }.toSet().size)

        // targetType filters what is reported but not what is traversed
        val tasks = q.traverse(admin, "Team", "t-eu", maxDepth = 3, targetType = "Task")
        assertEquals(listOf("k1", "k2", "k4", "k3"), tasks.map { it.end.key })
        assertTrue(tasks.all { it.end.typeId == "Task" })
    }

    @Test
    fun traverseNeverWalksThroughInvisibleObjects() {
        val alicePaths = q.traverse(alice, "Team", "t-eu", maxDepth = 5)
        assertEquals(listOf("p1", "p2", "k1", "k2", "k4"), alicePaths.map { it.end.key })
        assertTrue(alicePaths.none { it.target.properties["region"] != "eu" })
        assertTrue(alicePaths.none { ObjectRef("Task", "k3") in it.nodes || ObjectRef("Person", "p3") in it.nodes })
        // invisible origin
        assertTrue(q.traverse(alice, "Team", "t-us", maxDepth = 3).isEmpty())
        assertTrue(q.traverse(admin, "Task", "missing", maxDepth = 3).isEmpty())
        // a cycle is bounded even at the maximum depth
        val fromK1 = q.traverse(admin, "Task", "k1", maxDepth = QueryEngine.MAX_DEPTH, linkTypeId = "dependsOn", direction = Direction.OUTGOING)
        assertTrue(fromK1.none { it.end == ObjectRef("Task", "k1") })
        assertEquals(setOf("k2", "k3", "k4"), fromK1.map { it.end.key }.toSet())
        assertEquals(2, fromK1.first { it.end.key == "k4" }.depth) // k1 -> k3 -> k4
    }

    @Test
    fun traverseValidatesArguments() {
        assertThrows(OntologyValidationException::class.java) { q.traverse(admin, "Team", "t-eu", maxDepth = 0) }
        assertThrows(OntologyValidationException::class.java) { q.traverse(admin, "Team", "t-eu", maxDepth = QueryEngine.MAX_DEPTH + 1) }
        assertThrows(OntologyValidationException::class.java) { q.traverse(admin, "Team", "t-eu", maxDepth = 2, linkTypeId = "nope") }
        assertThrows(OntologyValidationException::class.java) { q.traverse(admin, "Team", "t-eu", maxDepth = 2, targetType = "Nope") }
        assertThrows(OntologyValidationException::class.java) { q.traverse(admin, "Nope", "x", maxDepth = 2) }
        assertThrows(SecurityException::class.java) { q.traverse(guest, "Team", "t-eu", maxDepth = 2) }
    }

    // ---- findPaths ----

    @Test
    fun findPathsReturnsSimplePathsAndCaps() {
        val from = ObjectRef("Task", "k1")
        val to = ObjectRef("Task", "k4")
        val paths = q.findPaths(admin, from, to, maxDepth = 3, linkTypeId = "dependsOn", direction = Direction.OUTGOING)
        assertEquals(
            listOf(listOf("k1", "k2", "k3", "k4"), listOf("k1", "k3", "k4")),
            paths.map { p -> p.nodes.map { it.key } },
        )
        assertTrue(paths.all { it.linkTypes.all { l -> l == "dependsOn" } && it.end == to })
        assertEquals(listOf(3, 2), paths.map { it.depth })

        // depth limit excludes the longer path
        val short = q.findPaths(admin, from, to, maxDepth = 2, linkTypeId = "dependsOn", direction = Direction.OUTGOING)
        assertEquals(listOf(listOf("k1", "k3", "k4")), short.map { p -> p.nodes.map { it.key } })
        // one hop: only the direct edge (k4 -> k1 traversed backwards when direction allows it)
        val both = q.findPaths(admin, from, to, maxDepth = 1, linkTypeId = "dependsOn")
        assertEquals(listOf(listOf("k1", "k4")), both.map { p -> p.nodes.map { it.key } })
        // cap
        val capped = q.findPaths(admin, from, to, maxDepth = 3, linkTypeId = "dependsOn", direction = Direction.OUTGOING, maxPaths = 1)
        assertEquals(1, capped.size)
        // no zero-hop path
        assertTrue(q.findPaths(admin, from, from, maxDepth = 4, linkTypeId = "dependsOn").isEmpty())
        // unreachable
        assertTrue(q.findPaths(admin, from, ObjectRef("Person", "p3"), maxDepth = 1).isEmpty())
        assertTrue(q.findPaths(admin, from, to, maxDepth = 3, linkTypeId = "dependsOn", direction = Direction.OUTGOING).all { p ->
            p.nodes.toSet().size == p.nodes.size // simple paths only
        })
    }

    @Test
    fun findPathsRespectsPolicy() {
        val from = ObjectRef("Task", "k1")
        val to = ObjectRef("Task", "k4")
        // every directed path k1 -> ... -> k4 runs through k3, which alice may not see
        assertTrue(q.findPaths(alice, from, to, maxDepth = 4, linkTypeId = "dependsOn", direction = Direction.OUTGOING).isEmpty())
        // the one-hop backwards edge k4 -> k1 is visible to her, so it is returned
        val both = q.findPaths(alice, from, to, maxDepth = 1, linkTypeId = "dependsOn")
        assertEquals(listOf(listOf("k1", "k4")), both.map { p -> p.nodes.map { it.key } })
        // invisible origin and invisible target type
        assertTrue(q.findPaths(alice, ObjectRef("Task", "k3"), to, maxDepth = 2).isEmpty())
        assertTrue(q.findPaths(alice, from, ObjectRef("Task", "k3"), maxDepth = 2).isEmpty())
    }

    @Test
    fun findPathsValidatesArguments() {
        val from = ObjectRef("Task", "k1")
        val to = ObjectRef("Task", "k4")
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, to, maxDepth = 0) }
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, to, maxDepth = QueryEngine.MAX_DEPTH + 1) }
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, to, maxDepth = 2, maxPaths = 0) }
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, to, maxDepth = 2, maxPaths = QueryEngine.MAX_PATHS + 1) }
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, to, maxDepth = 2, linkTypeId = "nope") }
        assertThrows(OntologyValidationException::class.java) { q.findPaths(admin, from, ObjectRef("Nope", "x"), maxDepth = 2) }
        assertThrows(SecurityException::class.java) { q.findPaths(guest, from, to, maxDepth = 2) }
    }

    // ---- aggregate ----

    @Test
    fun aggregateGroupsOverVisibleRowsOnly() {
        val aliceTotal = q.aggregate(alice, "task_points_total", listOf("region"))
        assertEquals(listOf("region"), aliceTotal.groupBy)
        assertEquals(1, aliceTotal.rows.size)
        assertEquals("eu", aliceTotal.rows[0].group["region"])
        assertEquals(16.0, aliceTotal.rows[0].value!!, 0.0)
        assertEquals(4, aliceTotal.rows[0].count)

        val adminTotal = q.aggregate(admin, "task_points_total", listOf("region"))
        assertEquals(listOf("eu", "us"), adminTotal.rows.map { it.group["region"] })
        assertEquals(16.0, adminTotal.rows[0].value!!, 0.0)
        assertEquals(3.0, adminTotal.rows[1].value!!, 0.0)

        val bobTotal = q.aggregate(bob, "task_points_total", listOf("region"))
        assertEquals(1, bobTotal.rows.size)
        assertEquals("us", bobTotal.rows[0].group["region"])
        assertEquals(3.0, bobTotal.rows[0].value!!, 0.0)

        // no group-by: one row over the visible rows
        val aliceNoGroup = q.aggregate(alice, "task_points_total")
        assertEquals(1, aliceNoGroup.rows.size)
        assertEquals(16.0, aliceNoGroup.rows[0].value!!, 0.0)
        assertEquals(4, aliceNoGroup.rows[0].count)

        // the metric's own filter still applies inside the caller's scope
        val done = q.aggregate(alice, "task_points_done", listOf("region"))
        assertEquals(1, done.rows.size)
        assertEquals(2.0, done.rows[0].value!!, 0.0)
        assertEquals(1, done.rows[0].count)
    }

    @Test
    fun aggregateRefusesHiddenColumnsAndUnreadableTypes() {
        // the metric reads a column alice may not see
        assertThrows(SecurityException::class.java) { q.aggregate(alice, "person_salary_avg") }
        // the metric filters on a hidden column
        assertThrows(SecurityException::class.java) { q.aggregate(alice, "senior_salary_total", listOf("region")) }
        // grouping by a hidden column
        assertThrows(SecurityException::class.java) { q.aggregate(alice, "person_count", listOf("salary")) }
        assertEquals(2, q.aggregate(alice, "person_count", listOf("region")).rows[0].count)
        // admin sees the column
        val avg = q.aggregate(admin, "person_salary_avg")
        assertEquals(200.0, avg.rows[0].value!!, 0.0)
        assertEquals(3, avg.rows[0].count)
        assertEquals(500.0, q.aggregate(admin, "senior_salary_total").rows[0].value!!, 0.0)

        assertThrows(SecurityException::class.java) { q.aggregate(guest, "task_count") }
        assertThrows(OntologyValidationException::class.java) { q.aggregate(admin, "nope") }
        assertThrows(OntologyValidationException::class.java) { q.aggregate(admin, "task_count", listOf("nope")) }
        assertThrows(OntologyValidationException::class.java) { q.aggregate(admin, "task_count", listOf("region", "region")) }
    }

    @Test
    fun aggregateWithNoAttributeSeesNoRows() {
        val res = q.aggregate(carol, "task_count")
        assertEquals(1, res.rows.size)
        assertEquals(0.0, res.rows[0].value!!, 0.0)
        assertEquals(0, res.rows[0].count)
        val grouped = q.aggregate(carol, "task_points_total", listOf("region"))
        assertTrue(grouped.rows.isEmpty())
    }

    @Test
    fun scopedEvaluationRefusesRowsOfAnotherType() {
        val foreign = store.all("Person")
        assertThrows(OntologyValidationException::class.java) { metrics.evaluateScoped("task_count", emptyList(), foreign) }
        // the scoped path gives the same result as the full evaluation when every row is passed
        val full = metrics.evaluate(store, "task_points_total", listOf("region"))
        val scoped = metrics.evaluateScoped("task_points_total", listOf("region"), store.all("Task"))
        assertEquals(full, scoped)
        assertFalse(scoped.rows.isEmpty())
    }

    @Test
    fun findPathsReturnsSimplePathsOnlyAndNoZeroHopPath() {
        val k1 = ObjectRef("Task", "k1")
        // k1 -> k2 -> k3 -> k4 -> k1 is a cycle; a path from k1 to itself is never reported
        assertTrue(q.findPaths(admin, k1, k1, maxDepth = 5, linkTypeId = "dependsOn", direction = Direction.OUTGOING).isEmpty())
        val paths = q.findPaths(admin, k1, ObjectRef("Task", "k4"), maxDepth = 5, linkTypeId = "dependsOn", direction = Direction.OUTGOING)
        assertTrue(paths.isNotEmpty())
        for (p in paths) {
            assertEquals(p.nodes.size, p.nodes.toSet().size)
            assertEquals(k1, p.origin)
            assertEquals(ObjectRef("Task", "k4"), p.end)
            assertEquals(p.nodes.size - 1, p.depth)
        }
    }

    @Test
    fun pagesTileTheFullResultWithoutGapsOrOverlap() {
        val order = listOf(SortKey("points", descending = true), SortKey("region"))
        val full = keys(q.search(admin, "Task", orderBy = order))
        for (size in 1..full.size + 1) {
            val stitched = mutableListOf<String>()
            var off = 0
            while (true) {
                val page = keys(q.search(admin, "Task", orderBy = order, limit = size, offset = off))
                if (page.isEmpty()) break
                assertTrue(page.size <= size)
                stitched += page
                off += size
            }
            assertEquals("page size $size", full, stitched)
        }
        // scoped caller: pages only ever contain rows that caller may see
        val aliceAll = keys(q.search(alice, "Task", orderBy = order))
        val alicePaged = (0 until aliceAll.size).flatMap { keys(q.search(alice, "Task", orderBy = order, limit = 1, offset = it)) }
        assertEquals(aliceAll, alicePaged)
        assertFalse("k3" in alicePaged)
    }

    @Test
    fun traverseHonoursDirectionAndNeverReportsRootInCycle() {
        val out = q.traverse(admin, "Task", "k1", maxDepth = 4, linkTypeId = "dependsOn", direction = Direction.OUTGOING)
        assertEquals(listOf("k2", "k3", "k4"), out.map { it.end.key })
        assertEquals(listOf(1, 1, 2), out.map { it.depth })
        assertFalse(out.any { it.end.key == "k1" })

        val inc = q.traverse(admin, "Task", "k1", maxDepth = 4, linkTypeId = "dependsOn", direction = Direction.INCOMING)
        assertEquals(listOf("k4", "k3", "k2"), inc.map { it.end.key })
        assertEquals(listOf(1, 2, 3), inc.map { it.depth })
        assertTrue(inc.all { it.linkTypes.all { l -> l == "dependsOn" } })
    }

    @Test
    fun traverseResultsAreSortedAndDepthOneMatchesNeighbourSet() {
        val all = q.traverse(admin, "Task", "k1", maxDepth = 4)
        assertEquals(all.sortedWith(compareBy({ it.depth }, { it.end.typeId }, { it.end.key })), all)
        assertEquals(all.map { it.end }.toSet().size, all.size) // one shortest path per object
        val d1 = q.traverse(admin, "Task", "k1", maxDepth = 1)
        assertTrue(d1.all { it.depth == 1 })
        assertEquals(d1.map { it.end }.toSet(), all.filter { it.depth == 1 }.map { it.end }.toSet())
    }
}
