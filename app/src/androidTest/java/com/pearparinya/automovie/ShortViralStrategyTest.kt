package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShortViralStrategyTest {
    private fun draft()=SocialShortVideo.procedural(8,"ตลกขบขัน",0,emptyList())
    private fun measurement(id:String,topic:String,seconds:Int,reach:Int,shares:Int,likes:Int)=JSONObject()
        .put("id",id).put("topic",topic).put("seconds",seconds)
        .put("engagement",JSONObject().put("source","manual").put("reach",reach).put("shares",shares).put("likes",likes))
    @Test fun missingEvidenceDoesNotInventTrendOrAudience() {
        val s=ShortViralStrategy.analyze(draft(),emptyList())
        assertEquals("unverified_offline",s.getString("trendStatus"))
        assertFalse(s.getBoolean("audienceEvidence"))
        assertFalse(s.has("observedShareRate"))
        assertFalse(s.has("observedLikeRate"))
        assertEquals(0,s.getInt("audienceSampleCount"))
    }
    @Test fun comparableEvidenceUsesOnlySameCategoryAndDuration() {
        val post=draft()
        val topic=post.getString("topic")
        val rows=listOf(measurement("a",topic,8,100,10,20),measurement("b",topic,8,100,30,40),measurement("c",topic,32,100,90,90),measurement("d","อื่น",8,100,90,90))
        val s=ShortViralStrategy.analyze(post,rows)
        assertTrue(s.getBoolean("audienceEvidence"))
        assertEquals(2,s.getInt("audienceSampleCount"))
        assertEquals(0.2,s.getDouble("observedShareRate"),0.00001)
        assertEquals(0.3,s.getDouble("observedLikeRate"),0.00001)
    }
    @Test fun lowScoreTriggersActionableAdvice() {
        val post=draft()
        post.getJSONObject("quality").getJSONObject("criteria").put("hook",0).put("originality",0)
        val s=ShortViralStrategy.analyze(post,emptyList())
        val report=ShortViralStrategy.report(s)
        assertTrue(report.contains("2 วินาทีแรก"))
        assertTrue(report.contains("แก่นเหตุการณ์"))
        assertTrue(report.contains("ไม่ใช่การพยากรณ์ยอดวิว"))
    }
}
