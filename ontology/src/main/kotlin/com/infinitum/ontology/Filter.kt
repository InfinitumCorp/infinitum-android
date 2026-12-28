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
            if ((a is Double && a.isNaN()) || (a is Float && a.isNaN())) return false
            if ((b is Double && b.isNaN()) || (b is Float && b.isNaN())) return false
            if (a == b) return true
            return compareNumbers(a, b) == 0
        }

        internal fun compareValues(a: Any, b: Any): Int? {
            if (a is String && b is String) return a.compareTo(b)
            return compareNumbers(a, b)
        }

        /**
         * Exact comparison of numeric values, or null if either is not numeric (or is NaN).
         * Integral values are compared as Longs and Instants at full precision, so values
         * above 2^53 or differing by less than a millisecond are not conflated.
         */
        private fun compareNumbers(a: Any, b: Any): Int? {
            if (a is Instant || b is Instant) {
                // TIMESTAMP accepts epoch-millis Longs as well as Instants; compare them as instants.
                val x = asInstant(a) ?: return null
                val y = asInstant(b) ?: return null
                return x.compareTo(y)
            }
            val x = exact(a)
            val y = exact(b)
            if (x != null && y != null) return x.compareTo(y)
            // Infinities (and NaN, which never compares equal) fall back to double ordering.
            val dx = numeric(a) ?: return null
            val dy = numeric(b) ?: return null
            if (dx.isNaN() || dy.isNaN()) return null
            return dx.compareTo(dy)
        }

        private fun asInstant(v: Any): Instant? = when (v) {
            is Instant -> v
            is Long -> Instant.ofEpochMilli(v)
            is Int -> Instant.ofEpochMilli(v.toLong())
            else -> null
        }

        private fun exact(v: Any?): java.math.BigDecimal? = when (v) {
            is Int -> java.math.BigDecimal(v)
            is Long -> java.math.BigDecimal(v)
            is Double -> if (v.isFinite()) java.math.BigDecimal(v) else null
            is Float -> if (v.isFinite()) java.math.BigDecimal(v.toDouble()) else null
            else -> null
        }
    }
}
