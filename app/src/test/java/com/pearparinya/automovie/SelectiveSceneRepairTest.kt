package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SelectiveSceneRepairTest {
    @Test fun repairCannotReplaceOriginalStory() {
        val original = JSONObject("""{"scene":4,"characters":[{"name":"PIAROS","master":"original","outfit":"purple"}],"dialogue":"original speech","action":"original event","stand_owner":"PIEROS","flow_action":"old"}""")
        val proposal = JSONObject("""{"scene":9,"characters":[],"dialogue":"changed","action":"changed","stand_owner":"other","flow_action":"new"}""")
        val result = SceneRepairGuard.mergeDirections(original, proposal)
        assertTrue(SceneRepairGuard.preservesStory(original, result))
        assertEquals("PIEROS", result.getString("stand_owner"))
        assertEquals("new", result.getString("flow_action"))
        assertEquals("old", original.getString("flow_action"))
        assertEquals(original.getJSONArray("characters").toString(), result.getJSONArray("characters").toString())
    }
}
