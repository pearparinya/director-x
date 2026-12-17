package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class DirectorThaiUiTest {
    @Test fun genericRequirementRetainsDiagnosticAndDoesNotInventCauseOrDataSafety() {
        for (message in listOf("Failed requirement.", "ดำเนินการไม่สำเร็จ: Failed requirement.")) {
            val explained = DirectorThaiUi.explainNotice(message)
            assertTrue(explained.contains("ยังไม่ระบุสาเหตุ"))
            assertTrue(explained.contains("ตรวจข้อมูลและสถานะ"))
            assertTrue(explained.contains("ยังยืนยันไม่ได้ว่าข้อมูลเดิมได้รับผลกระทบหรือไม่"))
            assertTrue(explained.endsWith(message))
        }
    }

    @Test fun specificReasonsAndCommandPayloadsAreNotRewritten() {
        for (message in listOf("นำเข้าภาพเริ่มต้นของฉากนี้ก่อน", "ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน", "<flow>Failed requirement.</flow>", "JSON ไม่ถูกต้อง")) {
            assertEquals(message, DirectorThaiUi.explainNotice(message))
        }
    }
}
