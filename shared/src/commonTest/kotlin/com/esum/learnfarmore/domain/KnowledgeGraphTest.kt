package com.esum.learnfarmore.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KnowledgeGraphTest {

    @Test
    fun assignsUniqueIdsAndLinksPremises() {
        val (first, a) = KnowledgeGraph().add("A", emptyList(), "s1", 1)
        val (second, b) = first.add("B", listOf(a.id), "s1", 2)

        assertTrue(a.id != b.id)
        assertEquals(listOf(b), second.conclusionsOf(a.id))
    }

    @Test
    fun rejectsUnknownPremises() {
        assertFailsWith<IllegalArgumentException> {
            KnowledgeGraph().add("B", listOf("missing"), "s1", 1)
        }
    }
}
