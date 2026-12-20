package com.infinitum.ontology

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class OntologyTest {

    @Test
    fun `test link type registration`() {
        val link = LinkType(
            id = "user_owned_device",
            sourceTypeId = "user",
            targetTypeId = "device",
            cardinality = Cardinality.ONE_TO_MANY
        )
        
        assertEquals("user_owned_device", link.id)
        assertEquals("user", link.sourceTypeId)
        assertEquals("device", link.targetTypeId)
        assertEquals(Cardinality.ONE_TO_MANY, link.cardinality)
    }
}
