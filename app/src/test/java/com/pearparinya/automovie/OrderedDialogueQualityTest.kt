package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrderedDialogueQualityTest {
    private val text = "This is a substantive repeated dialogue line with enough words for review."
    private fun scene(vararg names:String) = JSONObject().put("dialogue_turns",JSONArray(names.map {
        JSONObject().put("speaker",it).put("text",text)
    }))
    private fun story(vararg scenes:JSONObject) = JSONObject().put("episodes",JSONArray().put(JSONObject().put("scenes",JSONArray(scenes.toList()))))
    @Test fun sameSpeakerAcrossScenesWarnsButWithinSceneDoesNot() {
        assertTrue(WholeStoryQualityGate.warnings(story(scene("กวิน","กวิน"))).isEmpty())
        assertEquals(1,WholeStoryQualityGate.warnings(story(scene("กวิน"),scene("กวิน","กวิน"))).size)
    }
    @Test fun distinctSpeakersAreNotConfused() {
        assertTrue(WholeStoryQualityGate.warnings(story(scene("กวิน"),scene("รินรดา"))).isEmpty())
    }
    @Test fun legacyAndOrderedTurnsShareSameSpeakerEvidence() {
        val legacy=JSONObject().put("speaker","กวิน").put("dialogue",text)
        assertEquals(1,WholeStoryQualityGate.warnings(story(legacy,scene("กวิน"))).size)
        assertEquals(1,WholeStoryQualityGate.warnings(story(scene("กวิน"),legacy)).size)
    }
}
