package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SocialIntelligenceTest {
    private fun candidates()=JSONObject().put("candidates",JSONArray((0..2).map { JSONObject().put("quote","ทางเลือก $it") }))
    private fun reviews()=JSONObject().put("reviews",JSONArray((0..2).map { i ->
        JSONObject().put("index",i).put("fatal",false).put("reason","เหตุผลเฉพาะทางเลือก $i")
            .put("scores",JSONObject().apply { SocialReviewContract.weights.forEach { (k,v) -> put(k,v) } })
    }))
    @Test fun rejectsFatalEvenAtFullScore() {
        val review=reviews()
        review.getJSONArray("reviews").getJSONObject(0).put("fatal",true)
        val result=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertEquals("ทางเลือก 1",result.getJSONObject(0).getString("quote"))
        assertEquals(100,result.getJSONObject(0).getInt("reviewScore"))
        assertEquals(0,result.getJSONObject(2).length())
    }
    @Test fun rejectsMalformedReviews() {
        for(value in listOf<Any>(0.5,"0",3,-1)) {
            val review=reviews()
            review.getJSONArray("reviews").getJSONObject(0).put("index",value)
            assertTrue(runCatching { SocialReviewContract.approved(candidates(),review) }.isFailure)
        }
        val duplicate=reviews()
        duplicate.getJSONArray("reviews").getJSONObject(1).put("index",0)
        assertTrue(runCatching { SocialReviewContract.approved(candidates(),duplicate) }.isFailure)
        val bad=reviews()
        bad.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores").put("thai",16)
        assertTrue(runCatching { SocialReviewContract.approved(candidates(),bad) }.isFailure)
    }
    @Test fun lowThaiOrSenseCannotPass() {
        val review=reviews()
        review.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores").put("thai",11)
        val result=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertEquals("ทางเลือก 1",result.getJSONObject(0).getString("quote"))
    }
    @Test fun roofMosquitoNetRejected() {
        val p=JSONObject().put("quote","นั่งกินข้าวที่มุ้งหลังคา").put("caption","อาหารเย็นที่บ้าน")
        assertTrue(SocialPostContract.editorialIssues(p).contains("สำนวนไทยผิดธรรมชาติ"))
    }
    @Test fun measuredRevenueDistinguishesMissingAndZero() {
        val p=SocialPostContract.recordEngagement(JSONObject(),100,20,5,1)
        assertNull(SocialEngagementLearning.summary(listOf(p)).revenue)
        SocialEngagementLearning.extend(p,200,2,0.0,"2026-12-07 20:00")
        val result=SocialEngagementLearning.summary(listOf(p))
        assertEquals(0.0,result.revenue!!,0.0)
        assertEquals(0.05,result.shareRate!!,0.00001)
        assertEquals(200.0,result.views!!,0.0)
        assertTrue(runCatching { SocialEngagementLearning.extend(p,1,1,-1.0,null) }.isFailure)
    }
    @Test fun noUnmeasuredLearningClaims() {
        assertTrue(SocialEngagementLearning.guidance(emptyList(),"ตลกจากชีวิตจริง").contains("ไม่พอ"))
        assertNull(SocialEngagementLearning.summary(emptyList()).shareRate)
    }
}
