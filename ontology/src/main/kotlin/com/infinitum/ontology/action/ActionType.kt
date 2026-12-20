package com.infinitum.ontology.action

import com.infinitum.ontology.Filter
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType

/** The single kind of change an action type may make. */
enum class ActionKind { CREATE_OBJECT, MODIFY_OBJECT, DELETE_OBJECT, CREATE_LINK, DELETE_LINK }

/** A typed action parameter. For object actions the name is the property it sets. */
data class ActionParameter(val name: String, val type: PropertyType, val required: Boolean = true)

/**
 * A declarative, governed action bound to one object type.
 *
 * - CREATE_OBJECT: parameters are the new object's properties; the primary key must be one.
 * - MODIFY_OBJECT: the request names a target key; parameters are the properties to set
 *   (never the primary key). Omitted optional parameters leave the property unchanged.
 * - DELETE_OBJECT: the request names a target key; no parameters.
 * - CREATE_LINK / DELETE_LINK: the request names the source key (an object of
 *   [objectTypeId]) and the link target key; [linkTypeId] must start at [objectTypeId].
 *
 * [precondition] must hold on the target object before MODIFY/DELETE/LINK actions run.
 * [allowedRoles] is the action's own RBAC list; the type's [TypePolicy] applies as well.
 */
data class ActionType(
    val id: String,
    val objectTypeId: String,
    val kind: ActionKind,
    val allowedRoles: Set<String>,
    val parameters: List<ActionParameter> = emptyList(),
    val precondition: Filter? = null,
    val linkTypeId: String? = null,
    val version: Int = 1,
    val description: String = "",
)

/**
 * Registry of action types, validated against the [Ontology]. Changing an action needs a
 * higher version; earlier versions are kept. Thread-safe.
 */
class ActionRegistry(private val ontology: Ontology) {
    private val current = LinkedHashMap<String, ActionType>()
    private val history = LinkedHashMap<String, MutableList<ActionType>>()

    @Synchronized
    fun register(a: ActionType) {
        validate(a)
        val existing = current[a.id]
        if (existing != null) {
            if (existing == a) return
            if (a.version <= existing.version) {
                throw OntologyValidationException(
                    "Action '${a.id}' v${existing.version} exists; a change needs a higher version (got v${a.version})"
                )
            }
        }
        current[a.id] = a
        history.getOrPut(a.id) { ArrayList() }.add(a)
    }

    @Synchronized
    fun get(id: String): ActionType? = current[id]

    @Synchronized
    fun all(): List<ActionType> = current.values.toList()

    @Synchronized
    fun versionHistory(id: String): List<ActionType> = history[id]?.toList() ?: emptyList()

    private fun validate(a: ActionType) {
        if (!ID.matches(a.id)) throw OntologyValidationException("Invalid action id '${a.id}'")
        if (a.version < 1) throw OntologyValidationException("Action '${a.id}' version must be >= 1")
        if (a.allowedRoles.isEmpty() || a.allowedRoles.any { it.isBlank() }) {
            throw OntologyValidationException("Action '${a.id}' needs at least one non-blank role")
        }
        val type = ontology.getObjectType(a.objectTypeId)
            ?: throw OntologyValidationException("Action '${a.id}' is bound to unknown object type '${a.objectTypeId}'")
        val names = a.parameters.map { it.name }
        if (names.size != names.toSet().size) throw OntologyValidationException("Action '${a.id}' repeats a parameter")
        a.precondition?.validate(type)
        when (a.kind) {
            ActionKind.CREATE_OBJECT, ActionKind.MODIFY_OBJECT -> {
                if (a.linkTypeId != null) throw OntologyValidationException("Object action '${a.id}' must not name a link type")
                for (p in a.parameters) {
                    val kind = type.properties[p.name] ?: throw OntologyValidationException(
                        "Action '${a.id}' parameter '${p.name}' is not a property of '${type.id}'"
                    )
                    if (kind != p.type) {
                        throw OntologyValidationException(
                            "Action '${a.id}' parameter '${p.name}' is ${p.type} but '${type.id}.${p.name}' is $kind"
                        )
                    }
                }
                if (a.kind == ActionKind.CREATE_OBJECT) {
                    if (a.precondition != null) throw OntologyValidationException("Create action '${a.id}' has no target for a precondition")
                    val pk = a.parameters.find { it.name == type.primaryKey }
                    if (pk == null || !pk.required) {
                        throw OntologyValidationException("Create action '${a.id}' needs required parameter '${type.primaryKey}'")
                    }
                } else {
                    if (a.parameters.any { it.name == type.primaryKey }) {
                        throw OntologyValidationException("Modify action '${a.id}' must not change primary key '${type.primaryKey}'")
                    }
                    if (a.parameters.isEmpty()) throw OntologyValidationException("Modify action '${a.id}' sets nothing")
                }
            }
            ActionKind.DELETE_OBJECT -> {
                if (a.parameters.isNotEmpty() || a.linkTypeId != null) {
                    throw OntologyValidationException("Delete action '${a.id}' takes no parameters or link type")
                }
            }
            ActionKind.CREATE_LINK, ActionKind.DELETE_LINK -> {
                val lt = a.linkTypeId?.let { ontology.getLinkType(it) }
                    ?: throw OntologyValidationException("Link action '${a.id}' needs a registered link type")
                if (lt.sourceTypeId != type.id) {
                    throw OntologyValidationException("Link action '${a.id}': '${lt.id}' starts at '${lt.sourceTypeId}', not '${type.id}'")
                }
                if (a.parameters.isNotEmpty()) throw OntologyValidationException("Link action '${a.id}' takes no parameters")
            }
        }
    }

    private companion object {
        val ID = Regex("^[A-Za-z][A-Za-z0-9_.]{0,63}$")
    }
}
