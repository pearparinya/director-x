package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceMenuIntegrationTest {
    @Test fun menuDistinguishesWarningsFromApproval() {
        val report=IntelligenceQualityBrain.assess(emptyList(),listOf("ตรวจบทพูดซ้ำ"))
        val text=IntelligenceQualityBrain.menuSummary(report)
        assertTrue(text.contains("ต้องตรวจเพิ่มเติม"))
        assertTrue(text.contains("ตรวจบทพูดซ้ำ"))
        assertTrue(text.contains("ไม่ใช่การรับรองภาพหรือวิดีโอจริง"))
    }
    @Test fun structuralBlockersRemainVisible() {
        val text=IntelligenceQualityBrain.menuSummary(IntelligenceQualityBrain.assess(listOf("ขาด MASTER"),emptyList()))
        assertTrue(text.contains("ขาด MASTER"))
        assertTrue(text.contains("ข้อผิดพลาด: 1"))
    }
}
