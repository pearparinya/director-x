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
