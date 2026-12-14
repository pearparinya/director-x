package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid746PersistenceTest {
    private val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"test-"+UUID.randomUUID())
    @org.junit.After fun cleanup() { root.deleteRecursively() }
    private val first="นายเปีย reaches for the jar on the wooden table"
    private val last="นายเปีย places the jar on the wooden floor, discovers it is empty and sighs"
    private val table="wooden table"
    private val hands="นายเปีย's hands"
    private fun wire()=JSONObject().apply {
        put("title","โหลปริศนา").put("caption","เมื่อความจริงไม่เป็นดั่งฝัน").put("support","")
        put("outfit","gray polo").put("location","porch").put("start1","นายเปีย stands by the table")
        put("prop","jar").put("place0",table).put("place1",hands).put("place2",hands).put("place3",hands).put("place4","wooden floor")
        put("beat1",first).put("beat2","นายเปีย lifts the jar and the lid pops off")
        put("beat3","นายเปีย looks inside the jar").put("beat4",last)
        put("end1","jar on the wooden table").put("end2","jar in both hands").put("end3","jar still in both hands").put("end4","jar on the wooden floor")
        for(i in 1..4) put("speech$i",if(i==2) "PIA: อ้าว!" else "")
    }
    private fun request(base:JSONObject?=null)=ShortWriterRequest("ตลกหักมุม",16,emptyList(),base,"","")
    private fun decode(raw:JSONObject,base:JSONObject?=null)=ShortRecovery.response(request(base).expand(raw),base,emptyList(),emptyList(),explicitEnds=true)
    private fun story(raw:JSONObject=wire(),seconds:Int=16):JSONObject {
        val answer=decode(raw)
        val post=SocialShortVideo.fromHybrid(seconds,"ตลกหักมุม",answer).put("writerInput",answer)
        SocialShortVideo.validate(post)
        return SocialShortVideo.assess(post,emptyList())
    }
    private fun job()=JSONObject().put("jobId",UUID.randomUUID().toString()).put("status","QUALITY_FAILED")
        .put("candidate",story().put("writerProvider","groq").put("writerModel","oss"))
        .put("route","OpenRouter").put("attempt",3).put("assessed",2).put("calls",4).put("recoveries",1)
    private fun save(row:JSONObject)=ShortDraftStore(root).save(row)
    private fun reopen()=ShortDraftStore(root).pending()
    @Test fun persistedWriter() { save(job());assertEquals("groq",reopen().single().getJSONObject("candidate").getString("writerProvider")) }
    @Test fun persistedLedger() { save(job());assertEquals(hands,reopen().single().getJSONObject("candidate").getJSONObject("writerInput").getString("place1")) }
    @Test fun preserveTwoFailures() { save(job());save(job());assertEquals(2,reopen().map { it.getString("jobId") }.distinct().size) }
    @Test fun apiFailureKeepsDraft() { save(job().put("diagnostic","API ERROR"));assertEquals("โหลปริศนา",reopen().single().getJSONObject("candidate").getString("title")) }
    @Test fun reopenBothCandidatesAfterNetworkFailure() {
        val row=job()
        val best=row.getJSONObject("candidate")
        val other=story().put("writerProvider","openrouter")
        save(row.put("repairCandidate",other).put("origin",best).put("diagnostic","API ERROR"))
        val restored=reopen().single()
        assertEquals(best.getString("id"),restored.getJSONObject("candidate").getString("id"))
        assertEquals(other.getString("id"),restored.getJSONObject("repairCandidate").getString("id"))
        assertEquals(best.getString("id"),restored.getJSONObject("origin").getString("id"))
    }
}
