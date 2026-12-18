package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecoveryHubTest {
    private fun row()=JSONObject().put("jobId","job").put("postId","post")
        .put("topic","หัวข้อเดิม").put("size",0).put("history","history")
        .put("state","RECOVERY_REQUIRED").put("clientCallsLifetime",6).put("httpPostsLifetime",5)

    @Test fun changedJobInputOrBudgetCannotResumeFromStaleMenu() {
        val original=row()
        assertTrue(RecoveryHub.samePost(original,JSONObject(original.toString())))
        for((key,value) in listOf("jobId" to "other","postId" to "other","topic" to "ใหม่",
            "size" to "1","history" to "changed","state" to "WRITER_RUNNING",
            "clientCallsLifetime" to "7","httpPostsLifetime" to "6")) {
            assertFalse(key,RecoveryHub.samePost(original,JSONObject(original.toString()).put(key,value)))
        }
        assertFalse(RecoveryHub.samePost(original,null))
    }

    @Test fun terminalBudgetRemainsExhaustedEvenWithFinalPayload() {
        assertFalse(RecoveryHub.postBudgetExhausted(row()))
        val terminal=row().put("clientCallsLifetime",7)
        assertTrue(RecoveryHub.postBudgetExhausted(terminal))
        assertTrue(RecoveryHub.postBudgetExhausted(terminal.put("final",JSONObject())))
    }

    @Test fun processLockRejectsDuplicateStartUntilWorkerFinishes() {
        assertTrue(HybridPostExecution.start())
        try {
            assertTrue(HybridPostExecution.running())
            assertFalse(HybridPostExecution.start())
        } finally { HybridPostExecution.finish() }
        assertFalse(HybridPostExecution.running())
    }
}
