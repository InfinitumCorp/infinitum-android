package com.infinitum.ontology.action

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import java.time.Clock

/** A call to a governed action. [target] is the object key (source key for link actions). */
data class ActionRequest(
    val actionId: String,
    val target: String? = null,
    val linkTarget: String? = null,
    val params: Map<String, Any?> = emptyMap(),
    val dryRun: Boolean = false,
)

/** The change an action makes (or would make, for a dry run). */
data class PlannedChange(
    val kind: ActionKind,
    val typeId: String,
    val key: String,
    val before: Map<String, Any?>?,
    val after: Map<String, Any?>?,
    val linkTypeId: String? = null,
    val linkTarget: String? = null,
) {
    /** Properties whose value differs between [before] and [after]. */
    val changedProperties: Set<String>
        get() = ((before?.keys ?: emptySet()) + (after?.keys ?: emptySet()))
            .filter { before?.get(it) != after?.get(it) }.toSet()
}

data class ActionResult(
    val status: ActionStatus,
    val plan: PlannedChange?,
    val reason: String?,
    val audit: AuditEntry,
) {
    val ok: Boolean get() = status == ActionStatus.COMMITTED || status == ActionStatus.DRY_RUN
}

/**
 * Runs governed actions against an [ObjectStore]: parameter typing, action and type RBAC,
 * row/column ABAC on the before and after state, preconditions and store validation, then
 * commit (or, for a dry run, return the plan without writing). Every request, including
 * denied and invalid ones, is appended to the hash-chained [audit] log.
 *
 * Also offers policy-filtered reads, so agents only ever see rows and columns they may.
 */
class ActionExecutor(
    val store: ObjectStore,
    val actions: ActionRegistry,
    val policy: AccessPolicy,
    val audit: AuditLog = AuditLog(),
    private val clock: Clock = Clock.systemUTC(),
) {
    private class Refused(val status: ActionStatus, msg: String) : Exception(msg)

    fun execute(principal: Principal, req: ActionRequest): ActionResult = synchronized(store) {
        val plan: PlannedChange
        try {
            plan = planAndCheck(principal, req)
            if (!req.dryRun) commit(plan)
        } catch (r: Refused) {
            return record(principal, req, r.status, null, r.message ?: r.status.name)
        } catch (e: OntologyValidationException) {
            return record(principal, req, ActionStatus.INVALID, null, e.message ?: "invalid")
        }
        val status = if (req.dryRun) ActionStatus.DRY_RUN else ActionStatus.COMMITTED
        record(principal, req, status, plan, describe(plan))
    }

    /** Objects of [typeId] matching [filter] that [principal] may see, with hidden columns removed. */
    fun read(principal: Principal, typeId: String, filter: Filter? = null): List<OntologyObject> {
        val d = policy.checkTypeRead(principal, typeId)
        if (!d.allowed) throw SecurityException(d.reason)
        val type = store.ontology.getObjectType(typeId)
            ?: throw OntologyValidationException("Unknown object type '$typeId'")
        filter?.validate(type)
        // Filter before masking would let a caller probe hidden columns, so reject filters on them.
        if (filter != null) {
            val hidden = policy.policyFor(typeId)?.columnRoles
                ?.filter { (_, roles) -> principal.roles.none { it in roles } }?.keys ?: emptySet()
            val used = filterProperties(filter)
            if (used.any { it in hidden }) throw SecurityException("filter uses a column hidden from '${principal.id}'")
        }
        return store.all(typeId).filter { filter == null || filter.matches(it) }.mapNotNull { policy.mask(principal, it) }
    }

    private fun planAndCheck(p: Principal, req: ActionRequest): PlannedChange {
        val a = actions.get(req.actionId) ?: throw Refused(ActionStatus.INVALID, "unknown action '${req.actionId}'")
        if (p.roles.none { it in a.allowedRoles }) throw Refused(ActionStatus.DENIED, "'${p.id}' may not run '${a.id}'")
        deny(policy.checkTypeWrite(p, a.objectTypeId))
        val type = store.ontology.getObjectType(a.objectTypeId)
            ?: throw Refused(ActionStatus.INVALID, "object type '${a.objectTypeId}' is gone")
        checkParams(a, req.params)

        val plan = when (a.kind) {
            ActionKind.CREATE_OBJECT -> {
                if (req.target != null || req.linkTarget != null) throw Refused(ActionStatus.INVALID, "create takes no target")
                val after = LinkedHashMap(req.params)
                val key = after.getValue(type.primaryKey).toString()
                if (store.get(type.id, key) != null) throw Refused(ActionStatus.INVALID, "${type.id} '$key' already exists")
                PlannedChange(a.kind, type.id, key, null, after)
            }
            ActionKind.MODIFY_OBJECT -> {
                val obj = target(a, req)
                val after = LinkedHashMap(obj.properties).apply { putAll(req.params) }
                PlannedChange(a.kind, type.id, obj.key, obj.properties, after)
            }
            ActionKind.DELETE_OBJECT -> {
                val obj = target(a, req)
                PlannedChange(a.kind, type.id, obj.key, obj.properties, null)
            }
            ActionKind.CREATE_LINK, ActionKind.DELETE_LINK -> {
                val obj = target(a, req)
                val to = req.linkTarget ?: throw Refused(ActionStatus.INVALID, "link action needs a link target")
                val lt = store.ontology.getLinkType(a.linkTypeId!!)!!
                val targetObj = store.get(lt.targetTypeId, to)
                    ?: throw Refused(ActionStatus.INVALID, "no ${lt.targetTypeId} '$to'")
                // The far end must be in the caller's scope as well.
                deny(policy.checkTypeWrite(p, lt.targetTypeId))
                deny(policy.checkRow(p, lt.targetTypeId, targetObj.properties))
                if (a.kind == ActionKind.CREATE_LINK) store.checkLink(lt.id, obj.key, to)
                else if (!store.hasLink(lt.id, obj.key, to)) throw Refused(ActionStatus.INVALID, "no link '${lt.id}' ${obj.key} -> $to")
                PlannedChange(a.kind, type.id, obj.key, obj.properties, obj.properties, lt.id, to)
            }
        }

        plan.before?.let { deny(policy.checkRow(p, type.id, it)) }
        plan.after?.let { deny(policy.checkRow(p, type.id, it)) }
        val touched = when (a.kind) {
            ActionKind.CREATE_OBJECT -> plan.after!!.filterValues { it != null }.keys
            ActionKind.MODIFY_OBJECT -> req.params.keys
            ActionKind.DELETE_OBJECT -> plan.before!!.keys
            else -> emptySet()
        }
        deny(policy.checkColumns(p, type.id, touched))
        plan.after?.takeIf { a.kind == ActionKind.CREATE_OBJECT || a.kind == ActionKind.MODIFY_OBJECT }
            ?.let { store.checkWrite(type.id, it) }
        return plan
    }

    private fun target(a: ActionType, req: ActionRequest): OntologyObject {
        val key = req.target ?: throw Refused(ActionStatus.INVALID, "'${a.id}' needs a target")
        val obj = store.get(a.objectTypeId, key) ?: throw Refused(ActionStatus.INVALID, "no ${a.objectTypeId} '$key'")
        if (a.precondition != null && !a.precondition.matches(obj)) {
            throw Refused(ActionStatus.INVALID, "precondition of '${a.id}' does not hold for '$key'")
        }
        return obj
    }

    private fun checkParams(a: ActionType, params: Map<String, Any?>) {
        val declared = a.parameters.associateBy { it.name }
        val unknown = params.keys - declared.keys
        if (unknown.isNotEmpty()) throw Refused(ActionStatus.INVALID, "unknown parameters $unknown for '${a.id}'")
        for (d in a.parameters) {
            val v = params[d.name]
            if (v == null) {
                if (d.required) throw Refused(ActionStatus.INVALID, "'${a.id}' requires parameter '${d.name}'")
                continue
            }
            if (!d.type.accepts(v)) {
                throw Refused(ActionStatus.INVALID, "parameter '${d.name}' of '${a.id}' expects ${d.type}, got ${v::class.simpleName}")
            }
        }
    }

    private fun commit(plan: PlannedChange) {
        when (plan.kind) {
            ActionKind.CREATE_OBJECT, ActionKind.MODIFY_OBJECT -> store.upsert(plan.typeId, plan.after!!)
            ActionKind.DELETE_OBJECT -> store.delete(plan.typeId, plan.key)
            ActionKind.CREATE_LINK -> store.link(plan.linkTypeId!!, plan.key, plan.linkTarget!!)
            ActionKind.DELETE_LINK -> store.unlink(plan.linkTypeId!!, plan.key, plan.linkTarget!!)
        }
    }

    private fun deny(d: Decision) {
        if (!d.allowed) throw Refused(ActionStatus.DENIED, d.reason ?: "denied")
    }

    private fun record(p: Principal, req: ActionRequest, s: ActionStatus, plan: PlannedChange?, detail: String): ActionResult {
        val target = req.target?.let { t -> req.linkTarget?.let { "$t->$it" } ?: t }
        val e = audit.append(clock.instant(), p.id, req.actionId, target, req.params, s, detail)
        return ActionResult(s, plan, if (s == ActionStatus.DENIED || s == ActionStatus.INVALID) detail else null, e)
    }

    private fun describe(plan: PlannedChange): String = when (plan.kind) {
        ActionKind.CREATE_OBJECT -> "create ${plan.typeId} '${plan.key}'"
        ActionKind.MODIFY_OBJECT -> "modify ${plan.typeId} '${plan.key}' ${plan.changedProperties.sorted()}"
        ActionKind.DELETE_OBJECT -> "delete ${plan.typeId} '${plan.key}'"
        ActionKind.CREATE_LINK -> "link ${plan.linkTypeId} ${plan.key} -> ${plan.linkTarget}"
        ActionKind.DELETE_LINK -> "unlink ${plan.linkTypeId} ${plan.key} -> ${plan.linkTarget}"
    }

    private fun filterProperties(f: Filter): Set<String> = when (f) {
        is Filter.Eq -> setOf(f.property)
        is Filter.Ne -> setOf(f.property)
        is Filter.In -> setOf(f.property)
        is Filter.Compare -> setOf(f.property)
        is Filter.IsNull -> setOf(f.property)
        is Filter.And -> f.parts.flatMap { filterProperties(it) }.toSet()
        is Filter.Or -> f.parts.flatMap { filterProperties(it) }.toSet()
        is Filter.Not -> filterProperties(f.inner)
    }
}
