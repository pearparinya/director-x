package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BenchmarkReferenceTest {
    private fun raw()=JSONObject().put("samples",JSONArray(listOf("เงินเดือนหายไว","เพื่อนโยนงานมา","แม่ยังรอลูกอยู่"))).toString()
    @Test fun importPreservesSourceAndDoesNotInventTimingOrScore() {
        val row=IntelligenceBenchmark.importReference(raw(),123)
        assertEquals("user_supplied_reference",row.getString("provenance"))
        assertEquals("pending",row.getString("humanReview"))
        assertFalse(row.has("elapsedMs"))
        assertFalse(row.has("humanScore"))
        assertTrue(IntelligenceBenchmark.comparable(row,row))
    }
    @Test fun comparisonRequiresManualScores() {
        val a=IntelligenceBenchmark.importReference(raw(),123)
        val b=IntelligenceBenchmark.importReference(raw(),124)
        assertTrue(IntelligenceBenchmark.comparison(a,b).contains("รอคะแนน"))
        a.put("humanScore",80).put("humanReview","manual")
        b.put("humanScore",90).put("humanReview","manual")
        assertTrue(IntelligenceBenchmark.comparison(a,b).contains("-10"))
        b.put("suiteId","different")
        assertEquals("ชุดทดสอบไม่ตรงกัน",IntelligenceBenchmark.comparison(a,b))
    }
    @Test fun malformedReferenceRejected() {
        assertTrue(runCatching { IntelligenceBenchmark.importReference("""{"samples":["ไม่ครบ"]}""",123) }.isFailure)
    }
}
