package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShortRecoveryTest {
    private fun input()=JSONObject().put("title","กุญแจ").put("location","market").put("outfit","blue shirt")
        .put("caption","ลืมอะไร").put("support","").put("beat1","PIA walks past a wooden gate")
        .put("beat2","takes a copper key from a broken pouch").put("beat3","turns the heavy rusty lock")
        .put("beat4","steps into a silent courtyard").apply {
            for(i in 1..4) put("start$i","state $i").put("speech$i",if(i==2) "PIA: ได้แล้ว" else "")
        }
    private fun story(data:JSONObject=input(),seconds:Int=32)=SocialShortVideo.assess(
        SocialShortVideo.fromHybrid(seconds,"ชีวิตประจำวัน",data).put("writerInput",data),emptyList())
    @Test fun synthetic79IsNotTheUnknownPhoneBreakdown() {
        for(seconds in listOf(8,16,24,32)) {
            val post=story(seconds=seconds)
            assertEquals(seconds/8,post.getJSONArray("scenes").length())
            assertEquals("Hybrid",post.getString("engine"))
            val q=post.getJSONObject("quality")
            assertEquals(79,q.getInt("score"))
            assertFalse(ShortRecovery.passes(q))
            val c=q.getJSONObject("criteria")
            assertEquals(10,c.length())
            assertEquals(79,c.keys().asSequence().sumOf { c.getInt(it) })
            val report=ShortRecovery.report(q)
            assertEquals(10,Regex("ขาด [0-9]").findAll(report).count())
            assertTrue(report.contains(q.getJSONObject("reasons").getString("hook")))
            val prompt=ShortRecovery.prompt(post)
            assertTrue(prompt.contains("79/100") && prompt.contains("copper key") && prompt.contains("beat4"))
            assertFalse(prompt.contains("new original story"))
        }
    }
    @Test fun lexicalPairsAndSeparateOutcomeAndEmotion() {
        fun scores(first:String,last:String)=story(input().put("beat1","PIA $first a wooden gate").put("beat4",last))
            .getJSONObject("quality").getJSONObject("criteria")
        assertFalse(Regex("notices|sees|finds").containsMatchIn("PIA spots a wooden gate"))
        val a=scores("notices","PIA laughs")
        val b=scores("spots","PIA chuckles")
        for(key in listOf("hook","payoff","emotionalImpact")) assertEquals(a.getInt(key),b.getInt(key))
        assertEquals(15,b.getInt("hook"))
        assertEquals(5,b.getInt("emotionalImpact"))
        val neutral=scores("walks past","PIA finishes the task")
        assertEquals(15,neutral.getInt("payoff"))
        assertEquals(2,neutral.getInt("emotionalImpact"))
        assertEquals(5,neutral.getInt("hook"))
    }
    @Test fun revisionLocksAndOtherHistory() {
        val base=story()
        val other=story()
        val rows=listOf(base,other)
        assertEquals(rows,ShortRecovery.history(rows,null))
        assertEquals(listOf(other),ShortRecovery.history(rows,base))
        val raw=input().put("title","เปลี่ยน").put("beat2","changed").put("beat1","PIA spots a wooden gate").put("beat4","PIA chuckles")
        val repaired=ShortRecovery.response(raw,base,emptyList(),emptyList())
        for(key in listOf("title","location","outfit","beat2","beat3","speech2")) assertEquals(input().getString(key),repaired.getString(key))
        val next=story(repaired)
        assertNotEquals(base.getString("id"),next.getString("id"))
        assertTrue(ShortRecovery.better(next,base))
        assertFalse(ShortRecovery.better(base,next))
        assertFalse(ShortRecovery.passes(SocialShortVideo.quality(base,listOf(other))))
        assertThrows(IllegalArgumentException::class.java) { ShortRecovery.response(raw,base,listOf("กุญแจ"),emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { ShortRecovery.response(input().put("beat4","PRIVATE"),null,emptyList(),listOf("PRIVATE")) }
        assertThrows(IllegalArgumentException::class.java) { ShortRecovery.response(JSONObject(),null,emptyList(),emptyList()) }
    }
    @Test fun ownerObservedRoundsPreferHigherQualityAtEqualGates() {
        fun candidate(score:Int,similarity:Double,emotion:Int,errors:Int)=JSONObject()
            .put("structuralValidation","PASS").put("quality",JSONObject()
                .put("score",score).put("targetMet",score>=90).put("maxActionTokenSimilarity",similarity)
                .put("criticalSemanticErrors",errors).put("criteria",JSONObject().put("continuity",5).put("emotionalImpact",emotion)))
        val round2=candidate(87,0.2759,5,1)
        val round3=candidate(84,0.2333,2,1)
        assertTrue(ShortRecovery.better(round2,round3))
        assertFalse(ShortRecovery.better(round3,round2))
        assertFalse(ShortRecovery.better(JSONObject().put("structuralValidation","FAIL"),round2))
        assertFalse(ShortRecovery.passes(round2.getJSONObject("quality")))
        assertFalse(ShortRecovery.passes(round3.getJSONObject("quality")))
        val passed=candidate(90,0.59,5,0)
        assertTrue(ShortRecovery.better(passed,round2))
        assertFalse(ShortRecovery.better(candidate(100,0.60,5,0),passed))
        assertFalse(ShortRecovery.better(candidate(99,0.1,5,1),passed))
    }
    @Test fun retainedArchiveRecheckedWithoutChangingJobOrBudget() {
        val root=java.nio.file.Files.createTempDirectory("short-archive").toFile()
        try {
            val id=java.util.UUID.randomUUID().toString()
            val store=ShortDraftStore(root)
            val base=story().put("jobId",id).put("originalId","").put("attempts",3)
            val raw=input().put("beat1","PIA spots a wooden gate").put("beat4","PIA chuckles")
            val better=story(ShortRecovery.response(raw,base,emptyList(),emptyList()))
                .put("jobId",id).put("originalId","").put("attempts",2)
            assertTrue(ShortRecovery.better(better,base))
            val job=JSONObject().put("jobId",id).put("originalId","").put("calls",3)
                .put("status","QUALITY_FAILED").put("candidate",base)
            store.save(job)
            store.archive(id,better)
            val before=java.io.File(store.folder(id),"job.json").readText()
            val archive=java.io.File(store.folder(id),"round-"+better.getString("id")+".json")
            val archiveBytes=archive.readText()
            val selected=store.betterArchived(job,emptyList())!!
            assertEquals(better.getString("id"),selected.getString("id"))
            assertEquals(before,java.io.File(store.folder(id),"job.json").readText())
            assertEquals(archiveBytes,archive.readText())
            assertFalse(HybridShortRecovery.canUseApi(job,"history"))
            store.betterArchived(job,listOf(better))
            assertEquals(before,java.io.File(store.folder(id),"job.json").readText())
            store.archive(id,JSONObject(better.toString()).put("jobId",java.util.UUID.randomUUID().toString()))
            assertNull(store.betterArchived(job,emptyList()))
        } finally { root.deleteRecursively() }
    }
    @Test fun boundedBudget() {
        val b=SocialIntelligence.ShortApiBudget()
        repeat(2) { b.takeCall(); assertTrue(b.takeRecovery()) }
        assertFalse(b.takeRecovery())
        repeat(3) { b.takeCall() }
        assertThrows(IllegalStateException::class.java) { b.takeCall() }
        assertEquals(5,b.calls)
    }
}
