package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AiStatusLedgerTest {
    @Test fun realAttemptsAndMonotonicTimingAreSeparateFromQuality() {
        var now = 100L
        val ledger = AiStatusLedger { now }
        ledger.observe("MASTER AI DIRECTOR", AiStatusLedger.Work.STORY) {
            ledger.observe("Gemini", stage = AiStatusLedger.Stage.PREPARING,
                success = AiStatusLedger.Outcome.RESPONSE) {
                assertEquals(0L, ledger.snapshot().total)
                ledger.apiAttempt("Gemini", AiStatusLedger.Method.POST)
                ledger.apiAttempt("Gemini", AiStatusLedger.Method.POST)
                now += 1200
                val active = ledger.snapshot().active.last()
                assertEquals(AiStatusLedger.Work.STORY, active.work)
                assertEquals(AiStatusLedger.Stage.REQUEST, active.stage)
                assertEquals(1200L, active.elapsedMs)
            }
            assertNull(ledger.snapshot().quality)
            ledger.switched("Gemini","Groq")
            ledger.observe("Kotlin", stage = AiStatusLedger.Stage.VALIDATING,
                success = AiStatusLedger.Outcome.STRUCTURE_VALID) { now += 17 }
        }
        ledger.observe("SerpAPI", AiStatusLedger.Work.RESEARCH) {
            ledger.apiAttempt("SerpAPI", AiStatusLedger.Method.GET)
        }
        val s = ledger.snapshot()
        assertTrue(s.active.isEmpty())
        assertEquals(3L,s.total)
        assertEquals(2L,s.attempts[AiStatusLedger.Api("Gemini",AiStatusLedger.Method.POST)])
        assertEquals(1L,s.attempts[AiStatusLedger.Api("SerpAPI",AiStatusLedger.Method.GET)])
        assertEquals(AiStatusLedger.Outcome.STRUCTURE_VALID,s.quality?.outcome)
        assertEquals(17L,s.quality?.elapsedMs)
        assertEquals("Groq",s.switched?.to)
    }
    @Test fun cancellationAndFailuresCloseScopesWithoutNewRequests() {
        val ledger = AiStatusLedger()
        try {
            ledger.observe("Gemma 4 E2B", stage = AiStatusLedger.Stage.INFERENCE) { throw CancellationException() }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {}
        assertEquals(AiStatusLedger.Outcome.CANCELLED,ledger.snapshot().last?.outcome)
        try {
            ledger.observe("Kotlin", stage = AiStatusLedger.Stage.VALIDATING) { error("invalid") }
            fail("Validation failure must propagate")
        } catch (_: IllegalStateException) {}
        assertEquals(AiStatusLedger.Outcome.FAILED,ledger.snapshot().quality?.outcome)
        assertTrue(ledger.snapshot().active.isEmpty())
        assertEquals(0L,ledger.snapshot().total)
    }
    @Test fun detachedMediaClosesExactlyOnceFromTerminalCallback() {
        var now = 50L
        val ledger = AiStatusLedger { now }
        val finish = ledger.beginDetached("Media3",AiStatusLedger.Work.MEDIA,AiStatusLedger.Stage.PROCESSING)
        now += 450
        assertEquals(450L,ledger.snapshot().active.single().elapsedMs)
        finish(AiStatusLedger.Outcome.COMPLETED)
        finish(AiStatusLedger.Outcome.INTERRUPTED)
        assertTrue(ledger.snapshot().active.isEmpty())
        assertEquals(AiStatusLedger.Outcome.COMPLETED,ledger.snapshot().last?.outcome)
        assertEquals(0L,ledger.snapshot().total)
    }
    @Test fun parallelWorkRemainsIndependent() {
        val ledger = AiStatusLedger()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val thread = Thread {
            ledger.observe("Gemma", AiStatusLedger.Work.STORY, AiStatusLedger.Stage.INFERENCE) {
                started.countDown()
                release.await(5,TimeUnit.SECONDS)
            }
        }
        thread.start()
        try {
            assertTrue(started.await(5,TimeUnit.SECONDS))
            ledger.observe("Gemini", AiStatusLedger.Work.POST) {
                ledger.apiAttempt("Gemini",AiStatusLedger.Method.POST)
                val s = ledger.snapshot()
                assertEquals(setOf(AiStatusLedger.Work.STORY,AiStatusLedger.Work.POST),s.active.map { it.work }.toSet())
                assertEquals(AiStatusLedger.Stage.INFERENCE,s.active.first { it.brain == "Gemma" }.stage)
                assertEquals(1L,s.total)
            }
            assertEquals("Gemma",ledger.snapshot().active.single().brain)
        } finally { release.countDown(); thread.join(5000) }
        assertFalse(thread.isAlive)
        assertTrue(ledger.snapshot().active.isEmpty())
    }
}
