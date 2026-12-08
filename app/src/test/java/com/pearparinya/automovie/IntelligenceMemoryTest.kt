package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceMemoryTest {
    @Test fun scopeAndRanking() {
        val rows = listOf(
            IntelligenceMemory.Entry("a", "1", "red jacket"),
            IntelligenceMemory.Entry("b", "2", "red jacket garden"),
            IntelligenceMemory.Entry("a", "3", "red jacket garden"),
            IntelligenceMemory.Entry("a", "4", "blue shoes"))
        assertEquals(listOf("3", "1"), IntelligenceMemory.retrieve("a", "red jacket garden", rows).map { it.id })
        assertTrue(IntelligenceMemory.retrieve("c", "red", rows).isEmpty())
        assertTrue(IntelligenceMemory.retrieve("a", "", rows).isEmpty())
    }

    @Test fun budgetAndDeduplication() {
        val rows = listOf(IntelligenceMemory.Entry("a", "1", "red jacket"), IntelligenceMemory.Entry("a", "1", "red coat"), IntelligenceMemory.Entry("a", "2", "red hat"))
        val result = IntelligenceMemory.retrieve("a", "red", rows, maxChars = 15)
        assertTrue(result.sumOf { it.text.length } <= 15)
        assertEquals(result.size, result.map { it.id }.distinct().size)
        assertTrue(IntelligenceMemory.retrieve("a", "red", rows, limit = 0).isEmpty())
    }

    @Test fun thaiExactWordRetrieval() {
        val row = IntelligenceMemory.Entry("a", "1", "กวิน")
        assertEquals(listOf(row), IntelligenceMemory.retrieve("a", "กวิน", listOf(row)))
    }
}
