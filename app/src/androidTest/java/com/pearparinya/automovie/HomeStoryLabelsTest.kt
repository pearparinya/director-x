package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStoryLabelsTest {
    @Test fun legacyCategoryPrefixIsRemovedOnlyWhenItMatches() {
        assertEquals("ภาพสะท้อนที่มาช้า", HomeStoryLabels.title("การค้นพบพลังครั้งแรก", "การค้นพบพลังครั้งแรก • ภาพสะท้อนที่มาช้า"))
        assertEquals("ชื่ออื่น • ตอนใหม่", HomeStoryLabels.title("หมวดหมู่", "ชื่ออื่น • ตอนใหม่"))
        assertEquals("ชื่อเรื่องยาวมาก".repeat(20), HomeStoryLabels.title("หมวดหมู่", "ชื่อเรื่องยาวมาก".repeat(20)))
        assertEquals("ยังไม่มีเรื่องที่เปิด", HomeStoryLabels.title("", ""))
    }
}
