package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class HybridShortProcessAcceptanceTest {
    @Test fun localDialogueEditPreservesOtherScenesAndSource() {
        val input=JSONObject().put("title","ทดสอบบทพูด").put("location","Thai porch")
            .put("outfit","blue shirt").put("caption","เรื่องในชุมชน").put("support","")
        for(i in 1..4) input.put("start$i","PIA stands at porch step $i").put("beat$i","PIA walks to porch step ${i+1}")
            .put("speech$i",if(i==2) "PIA: เจอแล้ว" else "")
        val post=SocialShortVideo.assess(SocialShortVideo.validate(SocialShortVideo.fromHybrid(32,"ตลก",input)
            .put("writerInput",input)),emptyList())
        val original=post.toString()
        val revised=ShortManualDialogue.revise(post,"speech2","อยู่นี่เอง",emptyList())
        assertEquals(original,post.toString())
        assertEquals("PIA: อยู่นี่เอง",revised.getJSONObject("writerInput").getString("speech2"))
        assertEquals("PASS",revised.getString("structuralValidation"))
        assertTrue(revised.getJSONArray("scenes").getJSONObject(1).getString("flow_prompt").contains("อยู่นี่เอง"))
        assertNotEquals(post.getString("id"),revised.getString("id"))
        assertTrue(runCatching { ShortManualDialogue.revise(post,"speech2","ก".repeat(101),emptyList()) }.isFailure)
        assertEquals(original,post.toString())
    }

    @Test fun reservationSurvivesProcessDeath() {
        val args=InstrumentationRegistry.getArguments()
        val id=UUID.fromString(args.getString("hybrid_fixture") ?: UUID.randomUUID().toString()).toString()
        val phase=args.getString("hybrid_phase") ?: "both"
        require(phase in setOf("write","read","both"))
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"hybrid-process-$id")
        val store=ShortDraftStore(root)
        val master=File(store.folder(id),"master")
        val history=HybridShortRecovery.historyKey(emptyList())
        val bytes=("MASTER fixture "+id).toByteArray()
        val hash=MasterLibrary.digest(bytes)
        try {
            if(phase!="read") {
                check(master.parentFile!!.mkdirs() || master.parentFile!!.isDirectory)
                master.writeBytes(bytes)
                val row=JSONObject().put("jobId",id).put("budgetVersion",1).put("seconds",8)
                    .put("topic","ตลก").put("historyKey",history).put("originalId","").put("masterHash",hash)
                    .put("status","QUALITY_PENDING").put("calls",0).put("recoveries",0).put("attempt",0)
                    .put("apiRemainingMs",30_000L).put("httpPosts",0L)
                store.saveState(row)
                val budget=SocialIntelligence.ShortApiBudget { 100L }
                budget.restore(0,0,30_000L) {
                    row.put("calls",budget.calls).put("recoveries",budget.retries).put("attempt",1)
                        .put("apiRemainingMs",budget.remainingForRecovery())
                    store.saveState(row)
                }
                val timeout=budget.timeoutMillis(StoryProvider.GROQ)
                budget.takeCall()
                assertEquals(1,store.read(id)!!.getInt("calls"))
                assertEquals(30_000L-timeout,store.read(id)!!.getLong("apiRemainingMs"))
                // Simulate interruption after durable reservation, before any network call.
                assertFalse(row.has("candidate"))
                File(root,"expected.txt").writeText((30_000L-timeout).toString())
            }
            if(phase!="write") {
                val restored=ShortDraftStore(root).pending().single()
                assertEquals(id,restored.getString("jobId"))
                assertArrayEquals(bytes,master.readBytes())
                assertEquals(hash,restored.getString("masterHash"))
                assertEquals(history,restored.getString("historyKey"))
                assertEquals(1,restored.getInt("calls"))
                assertEquals(1,restored.getInt("attempt"))
                assertEquals(0L,restored.getLong("httpPosts"))
                assertFalse(restored.has("candidate"))
                val remaining=File(root,"expected.txt").readText().toLong()
                assertEquals(remaining,restored.getLong("apiRemainingMs"))
                assertTrue(remaining in 0L..29_999L)
                val resumed=SocialIntelligence.ShortApiBudget { 900_000L }
                resumed.restore(restored.getInt("calls"),restored.getInt("recoveries"),remaining) {
                    restored.put("calls",resumed.calls).put("recoveries",resumed.retries)
                        .put("apiRemainingMs",resumed.remainingForRecovery())
                    store.saveState(restored)
                }
                assertEquals(1,resumed.calls)
                assertEquals(remaining,resumed.remainingMillis())
                assertEquals(remaining>=500L,HybridShortRecovery.canUseApi(restored,history))
                assertFalse(HybridShortRecovery.canUseApi(restored,"changed"))
                assertTrue(runCatching { store.saveState(JSONObject(restored.toString()).put("calls",0)) }.isFailure)
                assertEquals(1,store.read(id)!!.getInt("calls"))
            }
        } finally {
            if(phase!="write") root.deleteRecursively()
        }
    }
}
