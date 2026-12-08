package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceCreativePlannerTest {
    @Test fun normalAndRepairRoles() {
        val normal = IntelligenceCreativePlanner.plan(1,1,6,false)
        val repair = IntelligenceCreativePlanner.plan(2,3,3,true)
        assertEquals(4,normal.roles.size)
        assertTrue(repair.roles.contains(IntelligenceCreativePlanner.Role.RECOVERY))
        assertTrue(repair.direction().contains("only requested fields"))
        assertTrue(normal.direction().contains("eight seconds"))
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedBatch() { IntelligenceCreativePlanner.plan(1,1,7,false) }

    @Test fun contextUsesSourceAndExplicitLocks() {
        val actor = JSONObject().put("name","กวิน").put("master","GAWIN_MASTER.png").put("outfit","blue")
            .put("performance",JSONObject().put("emotional_arc","calm"))
        val current = JSONArray().put(JSONObject().put("scene",1).put("characters",JSONArray().put(actor)))
        val planned = JSONObject().put("synopsis","กวิน")
        val snapshot = current.toString()
        val result = IntelligenceCreativePlanner.context("project-a",planned,JSONArray(),current,"","",true,
            IntelligenceCreativePlanner.plan(1,2,2,false))
        assertTrue(result.contains("GAWIN_MASTER.png"))
        assertTrue(result.contains("calm"))
        assertTrue(result.contains("explicit wardrobe locks"))
        assertTrue(result.contains("DIRECTOR PLANNING GUIDANCE"))
        assertEquals(snapshot,current.toString())
    }
}
