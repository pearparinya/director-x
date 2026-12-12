package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShortIntelligenceV2Test {
    @Test fun directionTechniquesAreDistinctAndOperational() {
        val techniques=ShortStoryDirection.techniques
        assertEquals(18,techniques.size)
        assertEquals(18,techniques.map { it.id }.toSet().size)
        assertEquals(18,techniques.map { ShortStoryDirection.scene(it,true,true) }.toSet().size)
        for(t in techniques) {
            val prompt=ShortStoryDirection.scene(t,true,true)
            assertTrue(prompt.contains(t.camera))
            assertTrue(prompt.contains(t.hook))
            assertTrue(prompt.contains(t.reaction))
            assertTrue(prompt.contains(t.finish))
        }
        assertEquals("seamless_loop",ShortStoryDirection.choose("กระแสและเทรนด์","ท่าประจำตัว",listOf("PIA returns to the opening pose")).id)
    }
    @Test fun conservativeRewriteRetainsNegationAndPunchline() {
        val before="ในตอนนี้ ผมไม่ซื้ออีกครั้งหนึ่ง เพราะแพงเป็นอย่างมาก"
        val after=ShortAudioDirector.compactSpeech(before)
        assertEquals("ตอนนี้ ผมไม่ซื้ออีกครั้ง เพราะแพงมาก",after)
        assertTrue(ShortAudioDirector.speechSeconds(after)<ShortAudioDirector.speechSeconds(before))
        assertEquals("ลดไปหนึ่งลูก",ShortAudioDirector.compactSpeech("ลดไปหนึ่งลูก"))
    }
    @Test fun qualityV2BoundedAndRepeatedStoryPenalized() {
        val post=SocialShortVideo.procedural(8,"ตลกขบขัน",0,emptyList())
        val fresh=SocialShortVideo.quality(post,emptyList())
        val repeated=SocialShortVideo.quality(post,listOf(post))
        assertEquals(2,fresh.getInt("rubricVersion"))
        assertEquals(90,fresh.getInt("target"))
        val limits=mapOf("hook" to 15,"creativity" to 10,"retention" to 15,"payoff" to 15,"dialogue" to 10,"audio" to 10,"originality" to 10,"emotionalImpact" to 5,"timing" to 5,"continuity" to 5)
        assertEquals(100,limits.values.sum())
        val criteria=fresh.getJSONObject("criteria")
        for((key,max) in limits) assertTrue(key,criteria.getInt(key) in 0..max)
        assertEquals(limits.keys.sumOf { criteria.getInt(it) },fresh.getInt("score"))
        assertEquals(fresh.getInt("score")>=90,fresh.getBoolean("targetMet"))
        assertEquals(0,repeated.getJSONObject("criteria").getInt("originality"))
    }
    @Test fun measuredLearningUsesRealSharesAndLikes() {
        fun row(id:String,shares:Long,likes:Long)=JSONObject().put("id",id).put("engagement",JSONObject().put("source","manual").put("reach",100).put("shares",shares).put("likes",likes))
        assertEquals(0.12,ShortStoryIdeas.observedScore(listOf(row("a",10,20))),0.00001)
        assertEquals(0.0,ShortStoryIdeas.observedScore(listOf(JSONObject())),0.00001)
        assertTrue(ShortStoryIdeas.observedScore(listOf(row("b",10,40)))>ShortStoryIdeas.observedScore(listOf(row("c",10,20))))
    }
    @Test fun comedyKeepsPayoffBeforeLaughter() {
        val sketch=ShortStoryIdeas.candidate("ตลกกวน ๆ บทสนทนา",0).first
        val plan=ShortAudioDirector.plan(sketch.title,"ตลกกวน ๆ บทสนทนา",sketch.caption,sketch.beats)
        val timeline=ShortAudioDirector.timeline(plan,0..3)
        val events=(0 until timeline.length()).map { timeline.getJSONObject(it) }
        val speech=events.filter { it.optString("type")=="dialogue" }
        assertTrue(speech.any { it.optString("text").contains("ลดไปหนึ่งลูก") })
        assertTrue(speech.map { it.optString("speaker") }.toSet().containsAll(listOf("PIA","SUPPORT")))
        val laugh=events.first { it.optString("type")=="laughter" }
        assertTrue(speech.last().getDouble("end")<=laugh.getDouble("start"))
    }
}
