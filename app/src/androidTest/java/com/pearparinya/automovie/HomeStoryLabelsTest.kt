package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStoryLabelsTest {
    @Test fun generatedSituationMatchesLegacyTitleButUnrelatedSituationDoesNot() {
        val topic = "การค้นพบพลังครั้งแรก"
        val raw = "$topic • ภาพสะท้อนที่มาช้า"
        val category = HomeStoryLabels.category("สแตนด์", topic, raw)
        assertEquals(topic, category)
        assertEquals("ภาพสะท้อนที่มาช้า", HomeStoryLabels.title(category, raw))
        assertEquals("สแตนด์", HomeStoryLabels.category("สแตนด์", "เรื่องอื่น", raw))
        assertEquals("สแตนด์", HomeStoryLabels.category("สแตนด์", "", raw))
    }

    @Test fun legacyCategoryPrefixIsRemovedOnlyWhenItMatches() {
        assertEquals("ภาพสะท้อนที่มาช้า", HomeStoryLabels.title("การค้นพบพลังครั้งแรก", "การค้นพบพลังครั้งแรก • ภาพสะท้อนที่มาช้า"))
        assertEquals("ชื่ออื่น • ตอนใหม่", HomeStoryLabels.title("หมวดหมู่", "ชื่ออื่น • ตอนใหม่"))
        assertEquals("ชื่อเรื่องยาวมาก".repeat(20), HomeStoryLabels.title("หมวดหมู่", "ชื่อเรื่องยาวมาก".repeat(20)))
        assertEquals("ยังไม่มีเรื่องที่เปิด", HomeStoryLabels.title("", ""))
    }
}
