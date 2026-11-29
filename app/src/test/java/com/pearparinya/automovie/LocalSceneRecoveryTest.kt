package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalSceneRecoveryTest {
    @Test fun mechanicalRepairPreservesNarrativeAndCast() {
        val original = JSONObject("""{"scene":4,"duration_seconds":10,"camera_movement":"invalid","characters":[{"name":"PIAROS","master":"original","outfit":"purple"}],"action":"original","dialogue":"original speech"}""")
        val repaired = requireNotNull(LocalSceneRecovery.repair(original,"ซีนต้องใช้ 8 วินาที; การเคลื่อนกล้องไม่รองรับ"))
        assertEquals(8,repaired.getInt("duration_seconds"))
        assertEquals("locked",repaired.getString("camera_movement"))
        assertTrue(SceneRepairGuard.preservesStory(original,repaired))
        assertEquals(10,original.getInt("duration_seconds"))
    }
    @Test fun unknownIdentityIsNotGuessed() {
        val original = JSONObject("""{"scene":4,"characters":[]}""")
        assertNull(LocalSceneRecovery.repair(original,"พบชื่อภาษาอังกฤษ Komsan"))
    }
}
