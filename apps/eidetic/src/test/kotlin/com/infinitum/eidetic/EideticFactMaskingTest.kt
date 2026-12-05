package com.infinitum.eidetic

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EideticFactMaskingTest {

    private fun fact(value: String) = IdentityFact(id = "x", label = "X", value = value, verified = false)

    @Test
    fun emailFactShowsMaskedLocalPartAndDomain() {
        assertEquals("d***@example.com", EideticRules.maskedFactValue(fact("demo@example.com")))
    }

    @Test
    fun phoneFactShowsOnlyLastFourDigits() {
        assertEquals("****0123", EideticRules.maskedFactValue(fact("+15550100123")))
    }

    @Test
    fun shortValueIsFullyHidden() {
        assertEquals("****", EideticRules.maskedFactValue(fact("AB1")))
    }

    @Test
    fun demoFactsNeverShowTheirRawValueOnScreen() {
        val facts = runBlocking { FakeEideticRepository().facts.first() }

        assertTrue(facts.isNotEmpty())
        facts.forEach { fact ->
            val shown = EideticRules.maskedFactValue(fact)
            assertTrue("masked value must start with * or a letter: $shown", shown.startsWith("*") || shown.contains("***"))
            assertFalse("raw value leaked for ${fact.id}", shown == fact.value)
        }
    }

    @Test
    fun demoFactIdsAreUnique() {
        val facts = runBlocking { FakeEideticRepository().facts.first() }

        assertEquals(facts.size, facts.map { it.id }.toSet().size)
    }
}
