package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SocialShortVideoTest {
    @Test fun offlineDurationsAndContinuity() {
        for(seconds in SocialShortVideo.durations) for(seed in -3..3) {
            val draft=SocialShortVideo.create(seconds,"เรื่องตลก",seed)
            assertEquals(seconds,draft.getInt("seconds"))
            assertEquals("Kotlin",draft.getString("engine"))
            val scenes=draft.getJSONArray("scenes")
            assertEquals(seconds/8,scenes.length())
            for(i in 0 until scenes.length()) {
                val scene=scenes.getJSONObject(i)
                assertEquals(i+1,scene.getInt("scene"))
                assertEquals(8,scene.getInt("duration_seconds"))
                assertTrue(scene.getString("image_prompt").contains("START STATE"))
                assertTrue(scene.getString("image_prompt").contains("FACE-ONLY MASTER"))
                assertTrue(scene.getString("flow_prompt").contains("exactly 8 seconds"))
                assertTrue(scene.getString("flow_prompt").contains("9:16"))
            }
            val caption=draft.getString("caption")
            assertTrue("New short retains a relevant topic hashtag",caption.contains("#เรื่องตลก"))
            assertTrue("New short retains the short-video hashtag",caption.contains("#คลิปสั้น"))
            assertFalse("No automatic owner name in a new public caption",PublicContentPolicy.issue("caption",caption))
            assertEquals(draft.toString(),JSONObject(draft.toString()).toString())
        }
    }
    @Test fun offlineHistoryAvoidsRepeatingUntilCatalogueExhausted() {
        val history=mutableListOf<String>()
        repeat(9) {
            val title=SocialShortVideo.createFresh(8,"เรื่องตลก",0,history).getString("title")
            assertFalse(history.contains(title))
            history.add(0,title)
        }
        val next=SocialShortVideo.createFresh(32,"เรื่องตลก",0,history)
        assertNotEquals(history.first(),next.getString("title"))
        assertEquals(4,next.getJSONArray("scenes").length())
    }
    @Test fun hybridValidationAndDurations() {
        val answer=JSONObject().put("title","มุกใหม่").put("location","village shop").put("outfit","blue polo shirt").put("caption","มุกใหม่ #คลิปสั้น")
        for(i in 1..4) answer.put("start"+i,"start state "+i).put("beat"+i,"action "+i)
        for(seconds in SocialShortVideo.durations) {
            val draft=SocialShortVideo.fromHybrid(seconds,"ตลก",answer)
            assertEquals("Hybrid",draft.getString("engine"))
            val scenes=draft.getJSONArray("scenes")
            assertEquals(seconds/8,scenes.length())
            for(i in 0 until scenes.length()) {
                val scene=scenes.getJSONObject(i)
                assertEquals(8,scene.getInt("duration_seconds"))
                if(i>0) assertEquals(scenes.getJSONObject(i-1).getString("end_state"),scene.getString("start_state"))
                assertTrue(scene.getString("image_prompt").contains("village shop"))
                assertTrue(scene.getString("flow_prompt").contains("blue polo shirt"))
            }
        }
        answer.remove("start4")
        assertTrue(runCatching { SocialShortVideo.fromHybrid(32,"ตลก",answer) }.isFailure)
        assertTrue(runCatching { SocialShortVideo.create(25,"ตลก",0) }.isFailure)
        assertTrue(runCatching { SocialShortVideo.fromHybrid(25,"ตลก",answer.put("start4","start state 4")) }.isFailure)
    }
}
