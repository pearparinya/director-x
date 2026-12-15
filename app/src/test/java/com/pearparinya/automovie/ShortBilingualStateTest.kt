package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortBilingualStateTest {
    private fun fixture()=JSONObject().put("prop","ขัน").put("place0","โอ่งน้ำ").put("start1","นายเปียยืนถือขันเปล่าข้างโอ่ง")
        .put("support","แมวสีส้ม").put("beat4","โคลนละลาย น้ำไหลเต็มขัน นายเปียตะกายกรีดกรีด").put("end4","นายเปียถือขันเปล่า")
    @Test fun liveThaiConflict() {
        val codes=ShortGroundedReview.issues(fixture()).map { it.getString("code") }
        assertTrue(codes.containsAll(listOf("INITIAL_HOLDER_CONFLICT","CONTENT_STATE_CONFLICT","UNUSED_ANIMAL_CAST")))
    }
    @Test fun matchingThaiHolder() {
        assertFalse(ShortGroundedReview.issues(fixture().put("place0","นายเปีย")).any { it.getString("code")=="INITIAL_HOLDER_CONFLICT" })
    }
    @Test fun explicitDrain() {
        assertFalse(ShortGroundedReview.issues(fixture().put("beat4","น้ำไหลเต็มขันแล้วไหลออก")).any { it.getString("code")=="CONTENT_STATE_CONFLICT" })
    }
    @Test fun bilingualAnimal() {
        assertFalse(ShortGroundedReview.absentAnimal("แมวสีส้ม","An orange cat sits nearby"))
        assertTrue(ShortGroundedReview.absentAnimal("แมวสีส้ม","นายเปียถือขัน"))
    }
    @Test fun localThaiCastRepair() {
        val x=fixture(); ShortLocalSemantic.normalize(x)
        assertEquals("",x.getString("support"))
        assertEquals("โอ่งน้ำ",x.getString("place0"))
    }
}
