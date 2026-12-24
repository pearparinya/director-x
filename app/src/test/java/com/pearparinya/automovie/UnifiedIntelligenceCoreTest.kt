package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class UnifiedIntelligenceCoreTest {
    @Test fun explicitCommandRoutesPreserveThaiBriefs() {
        val core=UnifiedIntelligenceCore
        assertEquals(UnifiedIntelligenceCore.Command("ชีวิตหน้าฝน",UnifiedIntelligenceCore.CommandRoute.POST),core.routeCommand("เขียนแคปชั่นเกี่ยวกับชีวิตหน้าฝน"))
        assertEquals(UnifiedIntelligenceCore.Command("แมวขโมยปลา",UnifiedIntelligenceCore.CommandRoute.SHORT),core.routeCommand("สร้างคลิปสั้น: แมวขโมยปลา"))
        assertEquals(UnifiedIntelligenceCore.Command("เพื่อนเก่ากลับบ้าน",UnifiedIntelligenceCore.CommandRoute.STORY),core.routeCommand("สร้างเรื่องใหม่ เพื่อนเก่ากลับบ้าน"))
        assertEquals(UnifiedIntelligenceCore.Command("ข่าวท้องถิ่น",UnifiedIntelligenceCore.CommandRoute.RESEARCH),core.routeCommand("ค้นหาข้อมูล ข่าวท้องถิ่น"))
    }

    @Test fun unclearOrMixedCommandRequiresChoice() {
        val raw="วันนี้ฝนตก ทำอะไรดี"
        assertEquals(UnifiedIntelligenceCore.Command(raw,null),UnifiedIntelligenceCore.routeCommand(raw))
        assertNull(UnifiedIntelligenceCore.routeCommand("ค้นหาข้อมูลฝนแล้วสร้างคลิปสั้น").route)
        assertEquals("",UnifiedIntelligenceCore.routeCommand("สร้างเรื่องใหม่").topic)
    }

    @Test fun aliasesUseSameIdentity() {
        assertEquals(UnifiedIntelligenceCore.characterKey("รินรดา"), UnifiedIntelligenceCore.characterKey(" รินลดา "))
        assertEquals(UnifiedIntelligenceCore.characterKey("เมย์"), UnifiedIntelligenceCore.characterKey("มายด์"))
        assertNotEquals(UnifiedIntelligenceCore.characterKey("กวิน"), UnifiedIntelligenceCore.characterKey("เมย์"))
        assertEquals("ตัวละครใหม่", UnifiedIntelligenceCore.characterKey(" ตัวละครใหม่ "))
    }
    @Test fun formatRejectsInconsistentVideo() {
        assertTrue(UnifiedIntelligenceCore.formatIssues("9:16", 8).isEmpty())
        assertEquals(1, UnifiedIntelligenceCore.formatIssues("16:9", 8).size)
        assertEquals(1, UnifiedIntelligenceCore.formatIssues("9:16", 6).size)
        assertEquals(2, UnifiedIntelligenceCore.formatIssues("16:9", 0).size)
    }
    @Test fun actualImageAndFlowUseSharedDirection() {
        val image = ImagePromptPolicy.scene("กวิน", "ห้อง", "ยืน")
        assertTrue(image.contains(UnifiedIntelligenceCore.STILL_FRAME))
        val s = FlowSceneSpec(emptyList(), "", "", "", "", "room", "still", "still", 8, "9:16")
        assertTrue(FlowScenePrompt.issues(s.copy(duration = 6)).contains("คำสั่งวิดีโอต้องมีความยาว 8 วินาที"))
        assertTrue(UnifiedIntelligenceCore.flowDirection().contains("8-second vertical 9:16"))
    }
}
