package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SceneCommandCardsIntegrationTest {
    @Test fun exportedCardUsesSharedSceneMappingAndRecordedTime() {
        val actor=JSONObject().put("name","กวิน").put("visual_description","adult person")
            .put("screen_position","left").put("outfit","blue shirt").put("character_gender","man")
        val scene=JSONObject().put("scene",1).put("story_time","morning")
            .put("characters",JSONArray().put(actor)).put("location","room")
            .put("start_state","Standing").put("end_state","Standing").put("action","Still room")
        val story=JSONObject().put("aspect_ratio","9:16").put("episodes",JSONArray().put(
            JSONObject().put("ep",1).put("scenes",JSONArray().put(scene))))
        val spec=ProductionCommandCheck.spec(scene)
        assertEquals("morning",spec.storyTime)
        assertEquals("man",spec.cast.single().characterGender)
        val command=SceneCommandCards.videos(story,1).single().command
        assertTrue(command.contains("Story time: morning"))
        assertTrue(command.contains("The Man 1"))
        assertEquals(ShortFlowPrompt.build(spec,FlowVisualDirection.lockedCamera),command)
    }
}
