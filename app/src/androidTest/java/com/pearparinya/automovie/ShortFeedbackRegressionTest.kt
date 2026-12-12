package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShortFeedbackRegressionTest {
    private val now=1767225600000L
    private val basic=mapOf("reach" to 100.0,"shares" to 10.0,"likes" to 20.0)
    private fun row(id:String, values:Map<String,Double>, time:Long=now)=
        ShortFeedback.record(JSONObject().put("id",id),values,time)

    @Test fun allElevenMetricsPersistAndMissingMetricsStayAbsent() {
        val all=basic+mapOf("comments" to 3.0,"views" to 120.0,"followers" to 2.0,
            "revenueBaht" to 4.5,"watchTimeSeconds" to 600.0,
            "averageViewDurationSeconds" to 5.0,"completionRate" to 0.5,"rewatches" to 6.0)
        assertEquals(11,ShortFeedback.keys.size)
        val result=ShortFeedback.aggregate(listOf(row("a",all)))
        for((key,value) in all) {
            assertEquals(key,value,result.getDouble(key),0.000001)
            assertEquals(1,result.getInt(key+"SampleCount"))
        }
        val sparse=ShortFeedback.aggregate(listOf(row("b",basic)))
        assertFalse(sparse.has("views"))
        assertFalse(sparse.has("viewsSampleCount"))
    }

    @Test fun aggregationCountsOnlyLatestRevisionAndAvailableSamples() {
        val result=ShortFeedback.aggregate(listOf(
            row("a",basic+mapOf("completionRate" to 0.1)),
            row("a",basic+mapOf("completionRate" to 0.8,"averageViewDurationSeconds" to 6.0),now+1),
            row("b",basic+mapOf("completionRate" to 0.4,"averageViewDurationSeconds" to 2.0)),
            row("c",basic)))
        assertEquals(300.0,result.getDouble("reach"),0.000001)
        assertEquals(3,result.getInt("reachSampleCount"))
        assertEquals(0.6,result.getDouble("completionRate"),0.000001)
        assertEquals(2,result.getInt("completionRateSampleCount"))
        assertEquals(4.0,result.getDouble("averageViewDurationSeconds"),0.000001)
        assertEquals(2,result.getInt("averageViewDurationSecondsSampleCount"))
    }

    @Test fun invalidMeasurementsAreRejected() {
        for(values in listOf(basic+("views" to -1.0),basic+("shares" to 1.5),
            basic+("completionRate" to 1.01),basic+("watchTimeSeconds" to Double.NaN),
            basic+("revenueBaht" to Double.POSITIVE_INFINITY),basic- "reach")) {
            assertTrue(runCatching { row("a",values) }.isFailure)
        }
    }

    @Test fun trendReferenceNeverClaimsExternalVerification() {
        val reference=ShortFeedback.trendReference("https://example.org/source","2026-01-01","Manual test reference",now)
        assertEquals("manual_reference_unverified",reference.getString("status"))
        for(url in listOf("http://example.org","https://user@example.org","not a URL")) {
            assertTrue(runCatching { ShortFeedback.trendReference(url,"2026-01-01","Test",now) }.isFailure)
        }
        for(date in listOf("2026-01-02","2025-11-30","not a date")) {
            assertTrue(runCatching { ShortFeedback.trendReference("https://example.org",date,"Test",now) }.isFailure)
        }
    }

    @Test fun adaptiveLearningUsesRepeatedMeasuredRetentionWithoutInventingMissingValues() {
        fun clip(id:String, completion:Double)=row(id,basic+("completionRate" to completion)).put("seconds",8)
        val baseline=ShortStoryIdeas.observedScore(listOf(row("a",basic),row("b",basic)))
        assertEquals(0.12,baseline,0.000001)
        assertEquals(baseline,ShortStoryIdeas.observedScore(listOf(clip("a",0.9),row("b",basic))),0.000001)
        val high=ShortStoryIdeas.observedScore(listOf(clip("a",0.9),clip("b",0.8)))
        val low=ShortStoryIdeas.observedScore(listOf(clip("a",0.2),clip("b",0.1)))
        assertTrue(high>low)
        assertTrue(high in 0.0..1.0)
        assertTrue(low in 0.0..1.0)
    }
}
