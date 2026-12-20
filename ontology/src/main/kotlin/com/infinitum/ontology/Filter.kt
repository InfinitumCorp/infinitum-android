package com.infinitum.ontology

import java.time.Instant

/**
 * A typed predicate over one object's properties. Used by governed metrics and object
 * search. [validate] checks property names and value types against an [ObjectType]
 * so a bad filter fails when it is defined, not when it is evaluated.
 */
sealed class Filter {
    abstract fun matches(obj: OntologyObject): Boolean
    abstract fun validate(type: ObjectType)

    data class Eq(val property: String, val value: Any) : Filter() {
        override fun matches(obj: OntologyObject) = obj.properties[property]?.let { same(it, value) } ?: false
        override fun validate(type: ObjectType) = checkValue(type, property, value)
    }

    data class Ne(val property: String, val value: Any) : Filter() {
        override fun matches(obj: OntologyObject) = obj.properties[property]?.let { !same(it, value) } ?: true
        override fun validate(type: ObjectType) = checkValue(type, property, value)
    }

    data class In(val property: String, val values: Set<Any>) : Filter() {
        override fun matches(obj: OntologyObject): Boolean {
            val v = obj.properties[property] ?: return false
            return values.any { same(v, it) }
        }
        override fun validate(type: ObjectType) {
            if (values.isEmpty()) throw OntologyValidationException("IN filter on '$property' needs values")
            values.forEach { checkValue(type, property, it) }
        }
    }

    enum class Op { GT, GTE, LT, LTE }

    /** Ordered comparison; only for INTEGER, DOUBLE, TIMESTAMP and STRING properties. */
    data class Compare(val property: String, val op: Op, val value: Any) : Filter() {
        override fun matches(obj: OntologyObject): Boolean {
            val v = obj.properties[property] ?: return false
            val c = compareValues(v, value) ?: return false
            return when (op) {
                Op.GT -> c > 0
                Op.GTE -> c >= 0
                Op.LT -> c < 0
                Op.LTE -> c <= 0
            }
        }
        override fun validate(type: ObjectType) {
            checkValue(type, property, value)
            if (type.properties[property] == PropertyType.BOOLEAN) {
                throw OntologyValidationException("Cannot order-compare BOOLEAN '${type.id}.$property'")
            }
        }
    }

    data class IsNull(val property: String) : Filter() {
        override fun matches(obj: OntologyObject) = obj.properties[property] == null
        override fun validate(type: ObjectType) { checkProperty(type, property) }
    }

    data class And(val parts: List<Filter>) : Filter() {
        override fun matches(obj: OntologyObject) = parts.all { it.matches(obj) }
        override fun validate(type: ObjectType) = parts.forEach { it.validate(type) }
    }

    data class Or(val parts: List<Filter>) : Filter() {
        override fun matches(obj: OntologyObject) = parts.any { it.matches(obj) }
        override fun validate(type: ObjectType) {
            if (parts.isEmpty()) throw OntologyValidationException("OR filter needs at least one part")
            parts.forEach { it.validate(type) }
        }
    }

    data class Not(val inner: Filter) : Filter() {
        override fun matches(obj: OntologyObject) = !inner.matches(obj)
        override fun validate(type: ObjectType) = inner.validate(type)
    }

    companion object {
        internal fun checkProperty(type: ObjectType, property: String): PropertyType =
            type.properties[property]
                ?: throw OntologyValidationException("'${type.id}' has no property '$property'")

        internal fun checkValue(type: ObjectType, property: String, value: Any) {
            val kind = checkProperty(type, property)
            if (!kind.accepts(value)) {
                throw OntologyValidationException(
                    "Filter value for '${type.id}.$property' must be $kind, got ${value::class.simpleName}"
                )
            }
        }

        /** Numeric view of a property value, or null if it is not numeric. */
        internal fun numeric(v: Any?): Double? = when (v) {
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            is Double -> v
            is Float -> v.toDouble()
            is Instant -> v.toEpochMilli().toDouble()
            else -> null
        }

        internal fun same(a: Any, b: Any): Boolean {
            if (a == b) return true
            val x = numeric(a) ?: return false
            val y = numeric(b) ?: return false
            return x == y
        }

        internal fun compareValues(a: Any, b: Any): Int? {
            if (a is String && b is String) return a.compareTo(b)
            val x = numeric(a) ?: return null
            val y = numeric(b) ?: return null
            return x.compareTo(y)
        }
    }
}
