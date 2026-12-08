package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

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

    @Test fun productionContextRecoversOmittedEvidenceWithoutReplacingRecentState() {
        val earlier = JSONObject().put("scene",1).put("action","red jacket garden")
        val later = JSONObject().put("scene",2).put("action","blue shoes "+ "x".repeat(100))
        val episodes = JSONArray().put(JSONObject().put("ep",1).put("scenes",JSONArray().put(earlier)))
        val current = JSONArray().put(later)
        val context = StoryContinuityLedger.generationContext("project-a","red jacket",episodes,current,"past","recent state",true,80)
        assertTrue(context.contains("red jacket garden"))
        assertTrue(context.contains("recent state"))
        assertTrue(context.contains("RETRIEVED EARLIER SCENE EVIDENCE"))
        val full = StoryContinuityLedger.generationContext("project-a","red jacket",episodes,current,"past","recent state",true)
        assertFalse(full.contains("RETRIEVED EARLIER SCENE EVIDENCE"))
    }

    @Test fun latestRevisionWinsBeforeRanking() {
        val rows = listOf(
            IntelligenceMemory.Entry("a","1","red jacket garden"),
            IntelligenceMemory.Entry("a","1","blue coat"),
            IntelligenceMemory.Entry("b","1","red jacket garden"))
        assertTrue(IntelligenceMemory.retrieve("a","red jacket garden",rows).isEmpty())
        assertEquals(listOf("blue coat"),IntelligenceMemory.retrieve("a","blue",rows).map { it.text })
    }

    @Test fun blankRevisionDoesNotResurrectDeletedMemory() {
        val rows = listOf(IntelligenceMemory.Entry("a","1","red jacket"),IntelligenceMemory.Entry("a","1",""))
        assertTrue(IntelligenceMemory.retrieve("a","red",rows).isEmpty())
    }

    @Test fun separatorsCountAgainstBudget() {
        val rows = listOf(IntelligenceMemory.Entry("a","1","red"),IntelligenceMemory.Entry("a","2","red"))
        assertEquals(1,IntelligenceMemory.retrieve("a","red",rows,maxChars=6).size)
        assertEquals(2,IntelligenceMemory.retrieve("a","red",rows,maxChars=7).size)
    }

    @Test fun thaiExactWordRetrieval() {
        val row = IntelligenceMemory.Entry("a", "1", "กวิน")
        assertEquals(listOf(row), IntelligenceMemory.retrieve("a", "กวิน", listOf(row)))
    }
    @Test fun rareEvidenceWinsTiesWithoutCrossProjectInfluence() {
        val rows=listOf(
            IntelligenceMemory.Entry("a","rare","heirloom"),
            IntelligenceMemory.Entry("a","common1","room"),
            IntelligenceMemory.Entry("a","common2","room"),
            IntelligenceMemory.Entry("b","other","heirloom"))
        assertEquals(listOf("rare","common2","common1"),
            IntelligenceMemory.retrieve("a","heirloom room",rows).map { it.id })
    }
    @Test fun supersededRevisionsDoNotInflateFrequency() {
        val rows=listOf(
            IntelligenceMemory.Entry("a","rare","heirloom"),
            IntelligenceMemory.Entry("a","common1","room"),
            IntelligenceMemory.Entry("a","common2","room"),
            IntelligenceMemory.Entry("a","deleted","heirloom"),
            IntelligenceMemory.Entry("a","deleted",""))
        assertEquals("rare",IntelligenceMemory.retrieve("a","room heirloom",rows,limit=1).single().id)
    }
}
