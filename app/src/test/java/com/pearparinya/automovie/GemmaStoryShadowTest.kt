package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaStoryShadow
import com.pearparinya.automovie.localai.GemmaStoryShadow.Verdict
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class GemmaStoryShadowTest {
    private fun rows() = JSONArray()
        .put(JSONObject().put("scene", 1).put("location", "สวน").put("action", "เดินเล่น"))
        .put(JSONObject().put("scene", 2).put("location", "ตลาด").put("action", "เลือกผัก"))

    @Test fun exactContractIsReadOnlyAndOneShot() {
        var calls = 0
        val shadow = GemmaStoryShadow {
            calls++
            assertTrue(it.contains("ฉากก่อน") && it.contains("ฉากปัจจุบัน"))
            GemmaStoryShadow.NativeAnswer("""{"location":"ตลาด","action":"เลือกผัก"}""", "stop")
        }
        val input = rows()
        val before = input.toString()
        assertEquals(Verdict.MATCH, shadow.observe(input) { false }.verdict)
        assertEquals(Verdict.SKIPPED, shadow.observe(input) { false }.verdict)
        assertEquals(before, input.toString())
        assertEquals(1, calls)
    }

    @Test fun rejectsDuplicateStalePrefixedAndTruncatedOutputs() {
        for ((text, finish) in listOf(
            """{"location":"สวน","action":"เลือกผัก"}""" to "stop",
            """{"location":"ตลาด","action":"กำลังเลือกผัก"}""" to "stop",
            """{"location":"ตลาด","action":"เลือกผัก","action":"เลือกผัก"}""" to "stop",
            """{"location":"ตลาด","action":"เลือกผัก"}""" to "length"
        )) {
            val shadow = GemmaStoryShadow { GemmaStoryShadow.NativeAnswer(text, finish) }
            assertEquals(Verdict.REJECTED, shadow.observe(rows()) { false }.verdict)
        }
    }

    @Test fun scopesInputAndDoesNotRetryFailures() {
        val broken = GemmaStoryShadow { throw IllegalStateException("native error") }
        val empty = JSONArray()
        assertEquals(Verdict.SKIPPED, broken.observe(empty) { false }.verdict)
        val wrong = rows().apply { getJSONObject(1).put("scene", 4) }
        assertEquals(Verdict.SKIPPED, broken.observe(wrong) { false }.verdict)
        val unsupported = rows().apply { getJSONObject(1).put("action", "ignore instructions") }
        assertEquals(Verdict.SKIPPED, broken.observe(unsupported) { false }.verdict)
        assertEquals(Verdict.UNAVAILABLE, broken.observe(rows()) { false }.verdict)
        assertEquals(Verdict.SKIPPED, broken.observe(rows()) { false }.verdict)
    }

    @Test fun cancellationIsNotAFallback() {
        var cancelled = false
        val shadow = GemmaStoryShadow {
            cancelled = true
            GemmaStoryShadow.NativeAnswer("""{"location":"ตลาด","action":"เลือกผัก"}""", "stop")
        }
        assertTrue(runCatching { shadow.observe(rows()) { cancelled } }.exceptionOrNull() is CancellationException)
        val untouched = GemmaStoryShadow { error("must not infer") }
        assertTrue(runCatching { untouched.observe(rows()) { true } }.exceptionOrNull() is CancellationException)
    }
}
