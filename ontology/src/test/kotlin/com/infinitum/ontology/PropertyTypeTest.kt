package com.infinitum.ontology

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PropertyTypeTest {
    @Test fun stringAcceptsOnlyStrings() {
        assertTrue(PropertyType.STRING.accepts("x"))
        assertFalse(PropertyType.STRING.accepts(1))
    }

    @Test fun integerAcceptsIntAndLongOnly() {
        assertTrue(PropertyType.INTEGER.accepts(1))
        assertTrue(PropertyType.INTEGER.accepts(1L))
        assertFalse(PropertyType.INTEGER.accepts(1.5))
        assertFalse(PropertyType.INTEGER.accepts("1"))
    }

    @Test fun doubleRejectsNonFinite() {
        assertTrue(PropertyType.DOUBLE.accepts(1.5))
        assertTrue(PropertyType.DOUBLE.accepts(2))
        assertFalse(PropertyType.DOUBLE.accepts(Double.NaN))
        assertFalse(PropertyType.DOUBLE.accepts(Double.POSITIVE_INFINITY))
        assertFalse(PropertyType.DOUBLE.accepts(Float.NaN))
    }

    @Test fun booleanAndTimestamp() {
        assertTrue(PropertyType.BOOLEAN.accepts(true))
        assertFalse(PropertyType.BOOLEAN.accepts("true"))
        assertTrue(PropertyType.TIMESTAMP.accepts(5L))
        assertTrue(PropertyType.TIMESTAMP.accepts(Instant.EPOCH))
        assertFalse(PropertyType.TIMESTAMP.accepts(5))
    }
}
