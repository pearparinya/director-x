package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceAdaptiveLearningTest {
    private fun post(id: String, topic: String = "life", source: String = "manual", reach: Long = 100, theme: String = "A") =
        JSONObject().put("id",id).put("topic",topic).put("creativeTheme",theme)
            .put("engagement",JSONObject().put("source",source).put("reach",reach).put("shares",2).put("likes",3))
    @Test fun excludesOtherTopicsSyntheticAndDuplicateRows() {
        val rows=listOf(post("1"),post("1"),post("2",source="synthetic"),post("3",topic="other"),post("4",reach=0),post("5"))
        assertEquals(listOf("1","5"),IntelligenceAdaptiveLearning.measuredPosts(rows,"life").map { it.getString("id") })
        assertEquals(IntelligenceAdaptiveLearning.insufficient(),SocialEngagementLearning.guidance(rows,"life"))
    }
    @Test fun noEligibleThemeDoesNotPretendEvidenceExists() {
        val rows=listOf(post("1",theme="A"),post("2",theme="B"),post("3",theme="C"))
        assertEquals(IntelligenceAdaptiveLearning.insufficient(),SocialEngagementLearning.guidance(rows,"life"))
    }
    @Test fun actualFeedbackProducesQualifiedGuidance() {
        val result=SocialEngagementLearning.guidance(listOf(post("1"),post("2"),post("3")),"life")
        assertTrue(result.contains("A"))
        assertTrue(result.contains("ไม่ใช่เหตุและผล"))
        assertTrue(result.contains("ห้ามคัดลอก"))
    }
}
