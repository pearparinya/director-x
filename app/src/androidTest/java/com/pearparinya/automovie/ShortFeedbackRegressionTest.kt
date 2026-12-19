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

    @Test fun malformedRestoredMetricsDoNotPolluteTheMeanOrResurrectOldValues() {
        val damaged=row("a",basic,now+1)
        damaged.getJSONObject("engagement").put("reach",1.5)
        val b=row("b",basic)
        b.getJSONObject("engagement").put("views",1.5).put("comments","invalid").put("completionRate",2)
        val c=row("c",basic+mapOf("views" to 0.0,"reach" to 200.0))
        val result=ShortFeedback.aggregate(listOf(row("a",basic),damaged,b,c,c))
        assertEquals(150.0,result.getDouble("reachMean"),0.0)
        assertEquals(2,result.getInt("reachSampleCount"))
        assertEquals(1,result.getInt("viewsSampleCount"))
        assertEquals(0.0,result.getDouble("viewsMean"),0.0)
        assertFalse(result.has("comments"))
        assertFalse(result.has("completionRate"))
    }

    @Test fun refreshSurvivesDiskReopenFeedbackAndTrendEditsWithoutReplacingMaster() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val folder=java.io.File(context.cacheDir,java.util.UUID.randomUUID().toString())
        val file=java.io.File(folder,"draft.json")
        try {
            val legacy=row(folder.name,basic).put("seconds",8).put("topic","topic").put("referenceSha256","original")
            legacy.getJSONObject("engagement").remove("recordedAt")
            legacy.getJSONObject("engagement").put("publishedAt","legacy")
            GeminiStoryFiles.write(file,legacy)
            val other=row("other",basic).put("seconds",8).put("topic","topic")
            val history=listOf(legacy,legacy,other)
            for(shares in listOf(15.0,30.0)) {
                ShortViralStrategy.refresh(file,history) { ShortFeedback.record(it,basic+("shares" to shares),now) }
                val stored=GeminiStoryFiles.read(file)
                assertEquals("legacy",stored.getJSONObject("engagement").getString("publishedAt"))
                val strategy=stored.getJSONObject("viralStrategy")
                assertEquals(2,strategy.getInt("audienceSampleCount"))
                assertEquals((shares+10)/200,strategy.getDouble("observedShareRate"),0.000001)
            }
            val time=System.currentTimeMillis()
            val today=java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.of("Asia/Bangkok")).toLocalDate()
            for(note in listOf("first","edited")) {
                val ref=ShortFeedback.trendReference("https://example.org/news#part",today.toString(),note,time)
                assertEquals("https://example.org/news",ref.getString("url"))
                ShortViralStrategy.refresh(file,history) { it.put("trendReference",ref) }
                val reopened=ShortViralStrategy.refresh(file,emptyList())
                val strategy=reopened.getJSONObject("viralStrategy")
                assertEquals(1,strategy.getInt("audienceSampleCount"))
                assertTrue(strategy.getString("trendAdvice").contains(note))
                assertEquals("original",reopened.getString("referenceSha256"))
                assertEquals("manual_reference_unverified",strategy.getString("trendStatus"))
            }
        } finally { folder.deleteRecursively() }
    }

    @Test fun articleEvidenceRequiresPublisherAccessMatchingDatesAndRelevantHeadline() {
        val post=JSONObject().put("title","ข่าวการศึกษา")
        val ref=ShortFeedback.trendReference("https://www.thaipbs.or.th/news/test","2026-01-01","การศึกษา",now)
        assertFalse(ShortTrend.verified(ref,post,now))
        ref.put("httpStatus",200).put("access","available").put("headline","การศึกษา")
            .put("publishedAt","2026-01-01T00:00:00Z").put("fetchedAt",now)
        assertTrue(ShortTrend.verified(ref,post,now))
        assertFalse(ShortTrend.verified(ref,post,now+86400001L))
        assertFalse(ShortTrend.verified(ref,JSONObject(),now))
        for((key,value) in mapOf("source" to "example.org","httpStatus" to "403","date" to "2025-12-31",
            "publishedAt" to "2026-01-01T01:00:00Z","access" to "unavailable","headline" to "unrelated")) {
            assertFalse(key,ShortTrend.verified(JSONObject(ref.toString()).put(key,value),post,now))
        }
    }

    @Test fun selectionRespectsDurationExplorationAndRecentRepetition() {
        val topics=ShortStoryIdeas.categories
        val auto=topics.last()
        val rows=(1..2).map { row(it.toString(),basic).put("topic",topics[5]).put("seconds",8) }
        assertEquals(topics[5],ShortStoryIdeas.resolveWithFeedback(auto,1,rows,8))
        assertEquals(ShortStoryIdeas.resolve(auto,1),ShortStoryIdeas.resolveWithFeedback(auto,1,rows,16))
        assertEquals(ShortStoryIdeas.resolve(auto,3),ShortStoryIdeas.resolveWithFeedback(auto,3,rows,8))
        rows.forEachIndexed { index,post -> post.put("createdAt",index+1) }
        assertNotEquals(topics[5],ShortStoryIdeas.resolveWithFeedback(auto,1,rows,8))
    }

    @Test fun formNumbersKeepTheirPrecisionAndReportTheirOwnSampleSizes() {
        for(input in listOf("1.1","9007199254740990.5","1e-400","Infinity","NaN","-1","")) {
            assertTrue(input,runCatching { ShortFeedback.parse("views",input) }.isFailure)
        }
        assertEquals(0.25,ShortFeedback.parse("completionRate","0.25"),0.0)
        assertTrue(runCatching { ShortFeedback.parse("completionRate","1.00000000000000001") }.isFailure)
        val a=row("a",basic+("views" to 42.0)).put("topic","test").put("seconds",8)
        val b=row("b",basic).put("topic","test").put("seconds",8)
        val report=ShortViralStrategy.report(ShortViralStrategy.analyze(a,listOf(a,b)))
        assertTrue(report.contains("ยอดวิว 42"))
        assertTrue(report.lines().single { it.startsWith("ยอดวิว ") }.contains("(1 คลิป)"))
        assertTrue(report.lines().single { it.startsWith("ยอดเข้าถึง ") }.contains("(2 คลิป)"))
    }
}
