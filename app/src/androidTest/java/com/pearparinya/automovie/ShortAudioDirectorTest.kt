package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class ShortAudioDirectorTest {
    @Test fun everyCataloguePlotPreservesAllSpeechWithinSceneBudget() {
        for(topic in ShortStoryIdeas.categories.dropLast(1)) for(seed in listOf(0,27,54)) {
            val sketch=ShortStoryIdeas.candidate(topic,seed).first
            val plan=ShortAudioDirector.plan(sketch.title,topic,sketch.caption,sketch.beats)
            for(size in listOf(1,2,4)) {
                var count=0
                for(first in 0 until 4 step size) {
                    val timeline=ShortAudioDirector.timeline(plan,first until first+size)
                    ShortAudioDirector.validate(timeline)
                    count+=(0 until timeline.length()).count { timeline.getJSONObject(it).getString("type") in listOf("dialogue","narration") }
                }
                assertEquals(sketch.title,plan.lines.count { it!=null },count)
            }
        }
    }
    @Test fun comedyPreservesPunchlineAndDistinctSpeakers() {
        val sketch=ShortStoryIdeas.candidate("ตลกกวน ๆ บทสนทนา",0).first
        val plan=ShortAudioDirector.plan(sketch.title,"ตลกกวน ๆ บทสนทนา",sketch.caption,sketch.beats)
        val timeline=ShortAudioDirector.timeline(plan,0..3)
        ShortAudioDirector.validate(timeline)
        assertTrue(plan.cast.contains("SUPPORT:"))
        assertTrue((0 until timeline.length()).any { timeline.getJSONObject(it).optString("type")=="laughter" })
        assertTrue((0 until timeline.length()).any { timeline.getJSONObject(it).optString("speaker")=="SUPPORT" })
    }
    @Test fun impossibleSpeechIsRejectedInsteadOfLost() {
        val plan=ShortAudioDirector.Plan("PIA",listOf(ShortAudioDirector.Line("PIA","ทดสอบ".repeat(100)),null,null,null),"pop","music","")
        assertTrue(runCatching { ShortAudioDirector.timeline(plan,0..3) }.isFailure)
    }
    @Test fun hybridRejectsUnknownSpeakerAndMissingCast() {
        val plan=ShortAudioDirector.Plan("PIA",listOf(null,null,null,null),"pop","music","")
        assertTrue(runCatching { ShortAudioDirector.fromHybrid(plan,JSONObject().put("speech1","UNKNOWN: สวัสดี")) }.isFailure)
        assertTrue(runCatching { ShortAudioDirector.fromHybrid(plan,JSONObject().put("speech1","SUPPORT: สวัสดี")) }.isFailure)
    }
}
