package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaStoryShadow.NativeAnswer
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class GemmaCreativePilotTest {
    private val source = "พบจดหมายเก่าที่ซ่อนใต้โต๊ะไม้"
    private val line = "จดหมายฉบับนี้ซ่อนความลับอะไรไว้"

    @Test fun createsOneGroundedThaiLineWithoutTransport() {
        var calls = 0
        val pilot = GemmaCreativePilot {
            calls++
            assertTrue(it.contains(source))
            NativeAnswer(line, "stop")
        }
        val before = AiStatusMonitor.snapshot().total
        assertEquals(line, pilot.line(source, "ช่องตัวอย่าง") { false })
        assertEquals(1, calls)
        assertEquals(before, AiStatusMonitor.snapshot().total)
    }

    @Test fun rejectsUnrelatedTruncatedEchoRepeatedAndChannelText() {
        for (answer in listOf(NativeAnswer(line,"length"), NativeAnswer(source,"stop"),
            NativeAnswer("เสียงลมพัดผ่านหน้าต่าง","stop"), NativeAnswer("จดหมายจดหมาย","stop"),
            NativeAnswer("จดหมายจากช่องตัวอย่าง","stop"), NativeAnswer("จดหมาย\nอีกฉบับ","stop"))) {
            assertNull(GemmaCreativePilot { answer }.line(source, "ช่องตัวอย่าง") { false })
        }
        assertNull(GemmaCreativePilot { error("busy") }.line(source, "") { false })
    }

    @Test fun createsBoundedGroundedStoryBeatWithoutProvider() {
        val beat = "จดหมายทำให้ตัวละครลังเลแต่ยังอยากรู้ความจริง"
        var calls = 0
        val before = AiStatusMonitor.snapshot().total
        val pilot = GemmaCreativePilot {
            calls++
            assertTrue(it.contains(source))
            assertTrue(it.contains("แรงจูงใจ"))
            NativeAnswer(beat, "stop")
        }
        assertEquals(beat, pilot.storyBeat(source, "ช่องตัวอย่าง") { false })
        assertEquals(1, calls)
        assertEquals(before, AiStatusMonitor.snapshot().total)
        for (answer in listOf(NativeAnswer(beat, "length"), NativeAnswer(source, "stop"),
            NativeAnswer("จดหมายฉบับนี้ซ่อนความลับอะไรไว้?", "stop"),
            NativeAnswer("จดหมายทำให้ช่องตัวอย่างอยากรู้เรื่องราว", "stop"),
            NativeAnswer("ความรู้สึกเศร้าจากการเดินทางไกล", "stop"))) {
            assertNull(GemmaCreativePilot { answer }.storyBeat(source, "ช่องตัวอย่าง") { false })
        }
        assertNull(GemmaCreativePilot { error("busy") }.storyBeat(source, "") { false })
        assertTrue(runCatching { pilot.storyBeat(source, "") { true } }.exceptionOrNull() is CancellationException)
        assertEquals(1, calls)
    }

    @Test fun proposesBoundedThaiDialogueWithoutProviderCalls() {
        val reply = "จดหมายฉบับนี้ทำให้ฉันต้องหาความจริง"
        var calls = 0
        val before = AiStatusMonitor.snapshot().total
        val pilot = GemmaCreativePilot { prompt ->
            calls++
            assertTrue(prompt.contains(source))
            assertTrue(prompt.contains("ผู้พูด: เมย์"))
            assertTrue(prompt.contains("แปดวินาที"))
            NativeAnswer(reply, "stop")
        }
        assertEquals(reply, pilot.dialogue(source, "เมย์", "ช่องตัวอย่าง") { false })
        assertEquals(1, calls)
        assertEquals(before, AiStatusMonitor.snapshot().total)
    }

    @Test fun dialogueRejectsTruncatedEchoIdentityNoiseAndCancellation() {
        val reply = "จดหมายฉบับนี้ทำให้ฉันต้องหาความจริง"
        for (answer in listOf(NativeAnswer(reply, "length"),
            NativeAnswer(source, "stop"),
            NativeAnswer("จดหมายของเมย์ซ่อนความลับ", "stop"),
            NativeAnswer("จดหมายจากช่องตัวอย่างน่ากลัว", "stop"),
            NativeAnswer("เสียงลมพัดผ่านหน้าต่าง", "stop"),
            NativeAnswer("จดหมาย\nฉันไม่เข้าใจ", "stop"))) {
            assertNull(GemmaCreativePilot { answer }.dialogue(source, "เมย์", "ช่องตัวอย่าง") { false })
        }
        assertNull(GemmaCreativePilot { NativeAnswer(reply, "stop") }
            .dialogue(source, "Amy123", "") { false })
        assertNull(GemmaCreativePilot { error("busy") }.dialogue(source, "เมย์", "") { false })
        assertTrue(runCatching {
            GemmaCreativePilot { NativeAnswer(reply, "stop") }.dialogue(source, "เมย์", "") { true }
        }.exceptionOrNull() is CancellationException)
    }

    @Test fun sceneDialogueKeepsCoordinatesAndCanonicalSpeakerOutsideModelOutput() {
        val reply = "จดหมายฉบับนี้ทำให้ฉันต้องหาความจริง"
        val prompts = mutableListOf<String>()
        val before = AiStatusMonitor.snapshot().total
        val pilot = GemmaCreativePilot { prompt ->
            prompts.add(prompt)
            NativeAnswer(reply, "stop")
        }
        assertEquals(reply, pilot.sceneDialogue(source, "เมย์", "", 2, 3) { false })
        assertEquals(reply, pilot.sceneDialogue(source, "เมย์", "", 2, 4) { false })
        assertTrue(prompts[0].contains("ตอน 2 ซีน 3"))
        assertTrue(prompts[1].contains("ตอน 2 ซีน 4"))
        assertTrue(prompts.all { it.contains("ผู้พูด: เมย์") && it.contains(source) })
        assertEquals(before, AiStatusMonitor.snapshot().total)
        assertTrue(runCatching { pilot.sceneDialogue(source, "เมย์", "", 2, 0) { false } }.isFailure)
        assertEquals(2, prompts.size)
    }

    @Test fun strictOfflineDialogueRejectsInvalidNativeOutputWithoutFallback() {
        val before = AiStatusMonitor.snapshot().total
        var calls = 0
        val pilot = GemmaCreativePilot(strictOffline = true) {
            calls++
            NativeAnswer(line, "length")
        }
        val failure = runCatching {
            pilot.sceneDialogue(source, "เมย์", "", 1, 1) { false }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals("Strict offline Gemma rejected scene dialogue; no fallback permitted", failure?.message)
        assertEquals(2, calls)
        assertEquals(before, AiStatusMonitor.snapshot().total)
    }

    @Test fun cancellationCannotFallThroughToProvider() {
        var stopped = false
        var calls = 0
        val pilot = GemmaCreativePilot { calls++; stopped = true; NativeAnswer(line, "stop") }
        repeat(2) {
            assertTrue(runCatching { pilot.line(source, "") { stopped } }.exceptionOrNull() is CancellationException)
        }
        assertEquals(1, calls)
    }
}
