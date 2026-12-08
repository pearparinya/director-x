package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceBenchmarkTest {
    @Test fun identicalSuiteAndChangedPrompt() {
        val id=SocialThaiBenchmark.suiteId()
        assertEquals(id,SocialThaiBenchmark.suiteId())
        assertNotEquals(id,IntelligenceBenchmark.suiteId(SocialThaiBenchmark.prompt+" changed",SocialThaiBenchmark.schema()))
    }
    @Test fun structuralPassIsNotHumanScore() {
        val samples=JSONArray().put("ตัวอย่างภาษาไทย")
        val a=IntelligenceBenchmark.record(JSONObject(),"suite-a",samples)
        val b=IntelligenceBenchmark.record(JSONObject(),"suite-a",samples)
        assertTrue(IntelligenceBenchmark.comparable(a,b))
        assertFalse(a.has("humanScore"))
        assertTrue(IntelligenceBenchmark.summary(a).contains("รอผู้ใช้ประเมิน"))
        assertFalse(IntelligenceBenchmark.comparable(a,b.put("suiteId","suite-b")))
        assertFalse(IntelligenceBenchmark.comparable(a,JSONObject()))
    }
    @Test fun actualThaiValidatorAndReviewRemainSeparate() {
        val samples=SocialThaiBenchmark.validate(JSONObject().put("samples",JSONArray(listOf("เงินเดือนหมดก่อนสิ้นเดือน","เพื่อนฝากงานให้ทุกวัน","แม่รอลูกกลับบ้าน"))))
        val row=IntelligenceBenchmark.record(JSONObject(),SocialThaiBenchmark.suiteId(),samples)
        assertEquals(3,row.getInt("sampleCount"))
        assertEquals("pending",row.getString("humanReview"))
        assertTrue(IntelligenceBenchmark.summary(row.put("humanScore",80).put("humanReview","manual")).contains("80/100"))
    }
}
