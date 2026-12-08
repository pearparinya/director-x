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
    @Test fun chronologyUsesSceneAndEpisodeNumbersNotArrayOrder() {
        fun episode(n:Int,vararg rows:JSONObject)=JSONObject().put("ep",n).put("scenes",JSONArray(rows.toList()))
        val past=JSONArray().put(episode(2,scene(5,"กวิน","A.png","latest"),scene(1,"กวิน","A.png","early")))
            .put(episode(1,scene(9,"กวิน","A.png","older")))
            .put(episode(4,scene(1,"กวิน","A.png","future")))
            .put(episode(3,scene(99,"กวิน","A.png","unaccepted current")))
        assertEquals("latest",IntelligenceWorldModel.latest(past,JSONArray(),3).single().outfit)
        val current=JSONArray().put(scene(3,"กวิน","A.png","current")).put(scene(1,"กวิน","A.png","start"))
        assertEquals("current",IntelligenceWorldModel.latest(past,current,3).single().outfit)
    }
    @Test fun ambiguousDuplicateScenesAndEpisodesDoNotOverrideEvidence() {
        val known=JSONObject().put("ep",1).put("scenes",JSONArray().put(scene(1,"กวิน","A.png","known")))
        val duplicate=JSONObject().put("ep",2).put("scenes",JSONArray().put(scene(1,"กวิน","A.png","ambiguous")))
        val past=JSONArray().put(known).put(duplicate).put(duplicate)
        val current=JSONArray().put(scene(2,"กวิน","A.png","conflictA")).put(scene(2,"กวิน","A.png","conflictB"))
        assertEquals("known",IntelligenceWorldModel.latest(past,current,3).single().outfit)
    }
}
