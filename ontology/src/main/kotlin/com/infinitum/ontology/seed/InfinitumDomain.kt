package com.infinitum.ontology.seed

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.Filter
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionKind
import com.infinitum.ontology.action.ActionParameter
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.ActionType
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.agent.AgentToolSurface
import com.infinitum.ontology.lineage.LineageGraph
import com.infinitum.ontology.lineage.LineageNode
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import com.infinitum.ontology.query.QueryEngine

/**
 * The ontology of the Infinitum Android app's own data model: the master vault, the
 * encrypted records sealed under it (the `EncryptedRecordStore` purpose/recordId pairs),
 * and the purposes that classify them. Only metadata about records is modelled; record
 * contents and key material never enter the ontology.
 */
class InfinitumDomain private constructor(
    val ontology: Ontology,
    val store: ObjectStore,
    val metrics: GovernedMetricRegistry,
    val actions: ActionRegistry,
    val policy: AccessPolicy,
    val executor: ActionExecutor,
    val query: QueryEngine,
    val lineage: LineageGraph,
    val agent: AgentToolSurface,
) {
    companion object {
        const val VAULT = "MasterVault"
        const val RECORD = "EncryptedRecord"
        const val PURPOSE = "RecordPurpose"

        const val ROLE_OWNER = "owner"
        const val ROLE_SERVICE = "service"
        const val ROLE_AUDITOR = "auditor"
        const val ROLE_AGENT = "agent"

        /** Records at or above this many bytes count as "large" in the governed metric. */
        const val LARGE_RECORD_BYTES = 65_536L

        /** Builds the full domain around [store] contents (default: a new empty ontology). */
        fun create(audit: AuditLog = AuditLog(), restored: ObjectStore? = null): InfinitumDomain {
            val o = restored?.ontology ?: Ontology()
            fun ensure(t: ObjectType) { if (o.getObjectType(t.id) == null) o.registerObjectType(t) }
            fun ensureLink(l: LinkType) { if (o.getLinkType(l.id) == null) o.registerLinkType(l) }
            ensure(
                ObjectType(
                    VAULT, 1,
                    properties = linkedMapOf(
                        "vaultId" to PropertyType.STRING,
                        "provider" to PropertyType.STRING,
                        "createdAt" to PropertyType.TIMESTAMP,
                    ),
                    primaryKey = "vaultId",
                    required = setOf("provider"),
                    description = "An inf512 master key vault (metadata only, never key material).",
                    tags = mapOf("domain" to "crypto"),
                )
            )
            ensure(
                ObjectType(
                    PURPOSE, 1,
                    properties = linkedMapOf(
                        "purposeId" to PropertyType.STRING,
                        "description" to PropertyType.STRING,
                        "retentionDays" to PropertyType.INTEGER,
                    ),
                    primaryKey = "purposeId",
                    description = "The purpose namespace an EncryptedRecordStore record is filed under.",
                    tags = mapOf("domain" to "crypto"),
                )
            )
            ensure(
                ObjectType(
                    RECORD, 1,
                    properties = linkedMapOf(
                        "recordId" to PropertyType.STRING,
                        "purpose" to PropertyType.STRING,
                        "sizeBytes" to PropertyType.INTEGER,
                        "sealedAt" to PropertyType.TIMESTAMP,
                        "sensitivity" to PropertyType.STRING,
                        "vaultId" to PropertyType.STRING,
                    ),
                    primaryKey = "recordId",
                    required = setOf("purpose", "sizeBytes"),
                    description = "Metadata of one record sealed by Inf5Codec into the EncryptedRecordStore.",
                    tags = mapOf("domain" to "crypto", "pii" to "possible"),
                )
            )
            ensureLink(LinkType("sealsRecord", VAULT, RECORD, Cardinality.ONE_TO_MANY, description = "Vault whose master sealed the record"))
            ensureLink(LinkType("classifiesRecord", PURPOSE, RECORD, Cardinality.ONE_TO_MANY, description = "Purpose the record is filed under"))

            val store = restored ?: ObjectStore(o)
            val metrics = GovernedMetricRegistry(o)
            metrics.register(GovernedMetric("record_count", RECORD, Aggregation.COUNT, description = "Sealed records", owner = ROLE_OWNER))
            metrics.register(GovernedMetric("record_bytes_total", RECORD, Aggregation.SUM, "sizeBytes", description = "Sealed bytes", owner = ROLE_OWNER))
            metrics.register(
                GovernedMetric(
                    "large_record_count", RECORD, Aggregation.COUNT,
                    filter = Filter.Compare("sizeBytes", Filter.Op.GTE, LARGE_RECORD_BYTES),
                    description = "Records of at least $LARGE_RECORD_BYTES bytes", owner = ROLE_OWNER,
                )
            )

            val policy = AccessPolicy(o)
            val everyone = setOf(ROLE_OWNER, ROLE_SERVICE, ROLE_AUDITOR, ROLE_AGENT)
            policy.register(TypePolicy(VAULT, readRoles = everyone, writeRoles = setOf(ROLE_OWNER)))
            policy.register(TypePolicy(PURPOSE, readRoles = everyone, writeRoles = setOf(ROLE_OWNER)))
            policy.register(
                TypePolicy(
                    RECORD,
                    readRoles = everyone,
                    writeRoles = setOf(ROLE_OWNER, ROLE_SERVICE),
                    // Agents never see how sensitive a record is.
                    columnRoles = mapOf("sensitivity" to setOf(ROLE_OWNER, ROLE_SERVICE, ROLE_AUDITOR)),
                )
            )

            val actions = ActionRegistry(o)
            val writers = setOf(ROLE_OWNER, ROLE_SERVICE)
            actions.register(
                ActionType(
                    "registerRecord", RECORD, ActionKind.CREATE_OBJECT, writers,
                    parameters = listOf(
                        ActionParameter("recordId", PropertyType.STRING),
                        ActionParameter("purpose", PropertyType.STRING),
                        ActionParameter("sizeBytes", PropertyType.INTEGER),
                        ActionParameter("sealedAt", PropertyType.TIMESTAMP, required = false),
                        ActionParameter("sensitivity", PropertyType.STRING, required = false),
                        ActionParameter("vaultId", PropertyType.STRING, required = false),
                    ),
                    description = "Record that a record was sealed into the encrypted store",
                )
            )
            actions.register(
                ActionType(
                    "reclassifyRecord", RECORD, ActionKind.MODIFY_OBJECT, writers,
                    parameters = listOf(ActionParameter("sensitivity", PropertyType.STRING)),
                    description = "Change a record's sensitivity label",
                )
            )
            actions.register(
                ActionType(
                    "purgeRecord", RECORD, ActionKind.DELETE_OBJECT, setOf(ROLE_OWNER),
                    description = "Forget a record's metadata after it is removed from the store",
                )
            )
            actions.register(
                ActionType(
                    "sealUnderVault", VAULT, ActionKind.CREATE_LINK, setOf(ROLE_OWNER),
                    linkTypeId = "sealsRecord", description = "Link a record to the vault that sealed it",
                )
            )
            actions.register(
                ActionType(
                    "registerVault", VAULT, ActionKind.CREATE_OBJECT, setOf(ROLE_OWNER),
                    parameters = listOf(
                        ActionParameter("vaultId", PropertyType.STRING),
                        ActionParameter("provider", PropertyType.STRING),
                        ActionParameter("createdAt", PropertyType.TIMESTAMP, required = false),
                    ),
                )
            )
            actions.register(
                ActionType(
                    "registerPurpose", PURPOSE, ActionKind.CREATE_OBJECT, setOf(ROLE_OWNER),
                    parameters = listOf(
                        ActionParameter("purposeId", PropertyType.STRING),
                        ActionParameter("description", PropertyType.STRING, required = false),
                        ActionParameter("retentionDays", PropertyType.INTEGER, required = false),
                    ),
                )
            )
            actions.register(
                ActionType(
                    "classifyRecord", PURPOSE, ActionKind.CREATE_LINK, setOf(ROLE_OWNER, ROLE_SERVICE),
                    linkTypeId = "classifiesRecord", description = "File a record under a purpose",
                )
            )

            val executor = ActionExecutor(store, actions, policy, audit)
            val query = QueryEngine(executor, metrics)

            val lineage = LineageGraph(o)
            val by = "InfinitumDomain"
            val src = LineageNode.source("EncryptedRecordStore")
            val seal = LineageNode.transform("Inf5Codec.seal")
            lineage.addEdge(src, seal, by, "records are sealed before they reach disk")
            lineage.addEdge(seal, LineageNode.objectType(RECORD), by, "metadata extracted at seal time")
            lineage.addEdge(LineageNode.source("Inf512MasterVault"), LineageNode.objectType(VAULT), by)
            metrics.all().forEach { lineage.recordMetric(it, by) }
            val consumer = LineageNode.consumer("ontology-agent")
            metrics.all().forEach { lineage.addEdge(LineageNode.metric(it.id), consumer, by) }

            val agent = AgentToolSurface(executor, query, metrics, lineage)
            return InfinitumDomain(o, store, metrics, actions, policy, executor, query, lineage, agent)
        }
    }
}
