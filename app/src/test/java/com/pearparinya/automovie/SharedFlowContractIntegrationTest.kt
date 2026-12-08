package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SharedFlowContractIntegrationTest {
    @Test fun studioWardrobeOverrideRetainsRegisteredIdentityAndFormat() {
        val person=JSONObject().put("name","กวิน").put("english_name","Gawin")
            .put("character_type","human").put("character_gender","man")
            .put("visual_description","adult man").put("screen_position","left").put("outfit","red shirt")
        val scene=JSONObject().put("characters",JSONArray().put(person)).put("flow_action","Gawin stands still")
        val story=JSONObject().put("duration_seconds",8).put("aspect_ratio","9:16")
        val spec=ProductionCommandCheck.spec(scene,story) { "blue shirt" }
        assertEquals("blue shirt",spec.cast.single().outfit)
        assertEquals("Gawin",spec.cast.single().englishName)
        assertEquals("man",spec.cast.single().characterGender)
        assertEquals("human",spec.cast.single().characterType)
        assertEquals("9:16",spec.aspect)
        assertTrue(FlowScenePrompt.issues(spec).isEmpty())
    }
    @Test fun bothFlowFormatsCarryExplicitPropInventory() {
        val spec=FlowSceneSpec(listOf(FlowPerson("กวิน","adult man","left","blue shirt")),
            "","","","stands still","room","standing","standing",8,"9:16",
            cinematicProps=listOf(CinematicProp("cup",true,true,"left","left",1,1)))
        val expected="Prop cup: exactly 1 visible at start, screen side left"
        assertTrue(ShortFlowPrompt.build(spec,"Locked camera").contains(expected))
        assertTrue(CompactFlowPrompt.build(spec,"Locked camera",false).contains(expected))
    }
}
