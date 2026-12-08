package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceWorldModelTest {
    private fun scene(number: Int, name: String, master: String, outfit: String, flashback: Boolean = false) =
        JSONObject().put("scene",number).put("flashback",flashback).put("location","room")
            .put("characters",JSONArray().put(JSONObject().put("name",name).put("master",master).put("outfit",outfit)))

    @Test fun presentStateSurvivesFlashbackAndAlias() {
        val prior = JSONArray().put(JSONObject().put("ep",1).put("scenes",JSONArray().put(scene(1,"รินรดา","R.png","red"))))
        val current = JSONArray().put(scene(1,"รินลดา","R.png","blue")).put(scene(2,"รินรดา","R.png","old",true))
        val state = IntelligenceWorldModel.latest(prior,current,2).single()
        assertEquals("blue",state.outfit)
        assertEquals(2,state.episode)
        assertEquals(1,state.scene)
    }
    @Test fun ambiguityDoesNotMergeDistinctMasters() {
        val current = JSONArray().put(scene(1,"กวิน","A.png","red")).put(scene(2,"กวิน","B.png","blue"))
        assertEquals(2,IntelligenceWorldModel.latest(JSONArray(),current,1).size)
        assertEquals("",IntelligenceWorldModel.context(JSONArray(),current,1))
    }
    @Test fun budgetAndNoInventedMaster() {
        val current = JSONArray().put(scene(1,"กวิน","A.png","red")).put(scene(2,"คนใหม่","","blue"))
        assertEquals(1,IntelligenceWorldModel.latest(JSONArray(),current,1).size)
        assertEquals("",IntelligenceWorldModel.context(JSONArray(),current,1,5))
        assertTrue(IntelligenceWorldModel.context(JSONArray(),current,1).contains("A.png"))
    }
}
