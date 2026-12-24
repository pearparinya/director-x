package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.UUID

class HybridShortDurableRecoveryTest {
    private fun initial(id:String,history:String="history")=JSONObject().put("jobId",id)
        .put("budgetVersion",1).put("topic","ตลก").put("seconds",8).put("historyKey",history)
        .put("status","QUALITY_PENDING").put("calls",0).put("recoveries",0).put("attempt",0)
        .put("apiRemainingMs",30_000L).put("httpPosts",0L)
    @Test fun interruptedBeforeFirstCandidateRetainsIdBudgetAndReservedTime() {
        val dir=Files.createTempDirectory("hybrid-short-budget").toFile()
        try {
            val id=UUID.randomUUID().toString()
            val store=ShortDraftStore(dir)
            val row=initial(id)
            store.saveState(row)
            assertEquals(id,ShortDraftStore(dir).pending().single().getString("jobId"))
            var now=100L
            val budget=SocialIntelligence.ShortApiBudget { now }
            budget.restore(0,0,30_000L) {
                row.put("calls",budget.calls).put("recoveries",budget.retries)
                    .put("attempt",1).put("apiRemainingMs",budget.remainingForRecovery())
                store.saveState(row)
            }
            val timeout=budget.timeoutMillis(StoryProvider.GROQ)
            budget.takeCall()
            val interrupted=ShortDraftStore(dir).pending().single()
            assertFalse(interrupted.has("candidate"))
            assertEquals(1,interrupted.getInt("calls"))
            assertEquals(0L,interrupted.getLong("httpPosts"))
            assertEquals(30_000L-timeout,interrupted.getLong("apiRemainingMs"))
            assertEquals(id,interrupted.getString("jobId"))
            assertThrows(IllegalArgumentException::class.java) { store.saveState(JSONObject(interrupted.toString()).put("calls",0)) }
            assertEquals(1,store.read(id)!!.getInt("calls"))
            // A new process clock cannot reset the existing job's budget.
            now=500_000L
            val restored=SocialIntelligence.ShortApiBudget { now }
            restored.restore(interrupted.getInt("calls"),interrupted.getInt("recoveries"),interrupted.getLong("apiRemainingMs")) {}
            assertEquals(1,restored.calls)
            assertEquals(30_000L-timeout,restored.remainingMillis())
            repeat(4) { restored.takeCall() }
            assertThrows(IllegalStateException::class.java) { restored.takeCall() }
        } finally { dir.deleteRecursively() }
    }
    @Test fun settledRequestRefundsOnlyUnusedReservedTimeAndRetriesStayBounded() {
        var clock=100L
        val budget=SocialIntelligence.ShortApiBudget { clock }
        var savedRemaining=-1L
        budget.restore(0,0,30_000L) { savedRemaining=budget.remainingForRecovery() }
        val timeout=budget.timeoutMillis(StoryProvider.GROQ)
        budget.takeCall()
        assertEquals(30_000L-timeout,savedRemaining)
        clock+=1_000
        budget.settleCall()
        assertEquals(29_000L,savedRemaining)
        assertTrue(budget.takeRecovery())
        assertTrue(budget.takeRecovery())
        val next=SocialIntelligence.ShortApiBudget { 800L }
        next.restore(budget.calls,budget.retries,savedRemaining) {}
        assertFalse(next.takeRecovery())
        assertEquals(1,next.calls)
    }
    @Test fun staleHistoryLegacyOrTerminalJobsCannotSendApi() {
        val row=initial(UUID.randomUUID().toString())
        assertTrue(HybridShortRecovery.canUseApi(row,"history"))
        assertFalse(HybridShortRecovery.canUseApi(row,"changed"))
        for((key,value) in listOf("calls" to 5,"attempt" to 3,"apiRemainingMs" to 0,"budgetVersion" to 0)) {
            assertFalse(key,HybridShortRecovery.canUseApi(JSONObject(row.toString()).put(key,value),"history"))
        }
    }
    @Test fun persistenceFailureStopsReservationBeforeProviderAndLockIsProcessWide() {
        val budget=SocialIntelligence.ShortApiBudget { 100L }
        budget.restore(0,0,30_000L) { error("disk unavailable") }
        var network=false
        assertThrows(IllegalStateException::class.java) { budget.takeCall(); network=true }
        assertFalse(network)
        assertTrue(HybridShortRecovery.start())
        try { assertFalse(HybridShortRecovery.start()) } finally { HybridShortRecovery.finish() }
        assertFalse(HybridShortRecovery.running())
    }
}
