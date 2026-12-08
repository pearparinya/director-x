package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeedbackRevisionTest {
    private fun post(id:String,time:Long,reach:Long,shares:Long) = JSONObject().put("id",id).put("topic","topic")
        .put("engagement",JSONObject().put("source","manual").put("recordedAt",time)
            .put("reach",reach).put("shares",shares).put("likes",0))
    @Test fun correctedFeedbackWinsRegardlessOfListOrder() {
        val old=post("a",1,100,50)
        val corrected=post("a",2,100,2)
        for(rows in listOf(listOf(old,corrected),listOf(corrected,old))) {
            assertEquals(1,IntelligenceAdaptiveLearning.measuredPosts(rows,"topic").size)
            assertEquals(2.0,SocialEngagementLearning.summary(rows).shares,0.0)
        }
    }
    @Test fun invalidLatestRevisionDoesNotRestoreOldMetrics() {
        val rows=listOf(post("a",1,100,50),post("a",2,-1,0))
        assertTrue(IntelligenceAdaptiveLearning.measuredPosts(rows,"topic").isEmpty())
        assertEquals(0,SocialEngagementLearning.summary(rows).count)
    }
    @Test fun missingOptionalNumbersRemainUnknown() {
        val row=post("a",1,100,2)
        row.getJSONObject("engagement").put("revenueBaht","invalid").put("views",-1)
        val summary=SocialEngagementLearning.summary(listOf(row))
        assertNull(summary.revenue)
        assertNull(summary.views)
    }
}
