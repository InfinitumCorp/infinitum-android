package com.infinitum.ontology.action

import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException

/** Who is calling: a user, a service or an AI agent. [attributes] feed ABAC row rules. */
data class Principal(
    val id: String,
    val roles: Set<String>,
    val attributes: Map<String, String> = emptyMap(),
) {
    init {
        require(id.isNotBlank()) { "principal id must not be blank" }
    }
}

/**
 * ABAC row rule: a row is in scope for a principal only when the row's [property]
 * (rendered as a string) equals the principal's [principalAttribute]. A principal without
 * that attribute sees no rows. Roles in [TypePolicy.rowBypassRoles] skip the rule.
 */
data class RowRule(val property: String, val principalAttribute: String)

/**
 * Access policy for one object type.
 *
 * - [readRoles]: roles that may read the type at all (RBAC).
 * - [writeRoles]: roles that may change it through actions (RBAC). Each action type adds
 *   its own role list on top; both must allow the caller.
 * - [rowRule]: optional row-level ABAC rule, applied to reads and to both the before
 *   and after state of a write (so a caller cannot move a row out of, or into, scope).
 * - [columnRoles]: column-level rule. A listed column is masked on read and refused on
 *   write unless the caller holds one of its roles. Unlisted columns follow the type.
 */
data class TypePolicy(
    val typeId: String,
    val readRoles: Set<String>,
    val writeRoles: Set<String>,
    val rowRule: RowRule? = null,
    val rowBypassRoles: Set<String> = emptySet(),
    val columnRoles: Map<String, Set<String>> = emptyMap(),
)

/** Outcome of a policy check. [reason] is set when denied. */
data class Decision(val allowed: Boolean, val reason: String? = null) {
    companion object {
        val ALLOW = Decision(true)
        fun deny(reason: String) = Decision(false, reason)
    }
}

/**
 * Row- and column-level access policies, checked against the [Ontology] on registration.
 * Default deny: a type with no policy cannot be read or written by anyone. Thread-safe.
 */
class AccessPolicy(private val ontology: Ontology) {
    private val policies = LinkedHashMap<String, TypePolicy>()

    @Synchronized
    fun register(policy: TypePolicy) {
        val type = ontology.getObjectType(policy.typeId)
            ?: throw OntologyValidationException("Policy for unknown object type '${policy.typeId}'")
        policy.rowRule?.let {
            if (it.property !in type.properties) {
                throw OntologyValidationException("Row rule of '${type.id}' names unknown property '${it.property}'")
            }
            if (it.principalAttribute.isBlank()) throw OntologyValidationException("Row rule needs a principal attribute")
        }
        for (col in policy.columnRoles.keys) {
            if (col !in type.properties) {
                throw OntologyValidationException("Column rule of '${type.id}' names unknown property '$col'")
            }
            if (col == type.primaryKey) {
                throw OntologyValidationException("Primary key '${type.id}.$col' cannot be column-restricted")
            }
        }
        policies[policy.typeId] = policy
    }

    @Synchronized
    fun policyFor(typeId: String): TypePolicy? = policies[typeId]

    /** RBAC check on the type for reads. */
    fun checkTypeRead(p: Principal, typeId: String): Decision {
        val pol = policyFor(typeId) ?: return Decision.deny("no policy for '$typeId' (default deny)")
        return if (p.roles.any { it in pol.readRoles }) Decision.ALLOW
        else Decision.deny("'${p.id}' may not read '$typeId'")
    }

    /** RBAC check on the type for writes. */
    fun checkTypeWrite(p: Principal, typeId: String): Decision {
        val pol = policyFor(typeId) ?: return Decision.deny("no policy for '$typeId' (default deny)")
        return if (p.roles.any { it in pol.writeRoles }) Decision.ALLOW
        else Decision.deny("'${p.id}' may not write '$typeId'")
    }

    /** ABAC row check for a single row's property values. */
    fun checkRow(p: Principal, typeId: String, properties: Map<String, Any?>): Decision {
        val pol = policyFor(typeId) ?: return Decision.deny("no policy for '$typeId' (default deny)")
        val rule = pol.rowRule ?: return Decision.ALLOW
        if (p.roles.any { it in pol.rowBypassRoles }) return Decision.ALLOW
        val want = p.attributes[rule.principalAttribute]
            ?: return Decision.deny("'${p.id}' has no '${rule.principalAttribute}' attribute for row rule on '$typeId'")
        val have = properties[rule.property]?.toString()
        return if (have == want) Decision.ALLOW
        else Decision.deny("row of '$typeId' is outside the scope of '${p.id}'")
    }

    /** Column check: every column in [columns] must be writable by [p]. */
    fun checkColumns(p: Principal, typeId: String, columns: Collection<String>): Decision {
        val pol = policyFor(typeId) ?: return Decision.deny("no policy for '$typeId' (default deny)")
        for (c in columns) {
            val roles = pol.columnRoles[c] ?: continue
            if (p.roles.none { it in roles }) return Decision.deny("'${p.id}' may not access column '$typeId.$c'")
        }
        return Decision.ALLOW
    }

    /**
     * The object as [p] may see it: null when the type or the row is out of reach,
     * otherwise a copy with restricted columns removed.
     */
    fun mask(p: Principal, obj: OntologyObject): OntologyObject? {
        if (!checkTypeRead(p, obj.typeId).allowed) return null
        if (!checkRow(p, obj.typeId, obj.properties).allowed) return null
        val pol = policyFor(obj.typeId) ?: return null
        val hidden = pol.columnRoles.filter { (_, roles) -> p.roles.none { it in roles } }.keys
        if (hidden.isEmpty()) return obj
        return obj.copy(properties = LinkedHashMap(obj.properties.filterKeys { it !in hidden }))
    }
}
