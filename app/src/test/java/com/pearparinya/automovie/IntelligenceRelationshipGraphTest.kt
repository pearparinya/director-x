package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceRelationshipGraphTest {
    private fun fact(role:String="เพื่อน",evidence:String="ก เป็นเพื่อนของ ข",target:String="b") =
        JSONObject().put("subject_id","a").put("object_id",target).put("relation",role)
            .put("evidence",evidence).put("source","scene 1 action")
    private fun ep(n:Int,vararg facts:JSONObject) = JSONObject().put("ep",n).put("character_relationships",JSONArray(facts.toList()))
    @Test fun explicitDirectedObservationsOnly() {
        val rows=JSONArray().put(ep(1,fact(),fact(target="a"),fact(evidence=""))).put(ep(2,fact("คู่ขัดแย้ง","ก เป็นคู่ขัดแย้งของ ข")))
        val edges=IntelligenceRelationshipGraph.edges(rows,3)
        assertEquals(2,edges.size)
        assertEquals("คู่ขัดแย้ง",edges.first().relation)
        assertTrue(edges.all { it.subject=="a" && it.target=="b" })
        assertEquals(1,IntelligenceRelationshipGraph.edges(rows,2).size)
    }
    @Test fun duplicateUsesLatestEpisodeAndBudget() {
        val rows=JSONArray().put(ep(1,fact())).put(ep(2,fact(evidence="หลักฐานใหม่")))
        val edge=IntelligenceRelationshipGraph.edges(rows,3).single()
        assertEquals(2,edge.episode)
        assertEquals("หลักฐานใหม่",edge.evidence)
        assertEquals("",IntelligenceRelationshipGraph.context(rows,3,5))
        assertTrue(IntelligenceRelationshipGraph.context(rows,3).contains("หลักฐานใหม่"))
    }
}
