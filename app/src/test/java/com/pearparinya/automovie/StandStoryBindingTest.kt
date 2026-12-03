package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StandStoryBindingTest {
    @Test fun canonicalBindingsPreservePhysicalMasterAndNonOwners() {
        val actors = JSONArray()
            .put(JSONObject().put("library_id", "H041").put("name", "Presenter").put("master", "original-presenter.png"))
            .put(JSONObject().put("library_id", "CHAR_136").put("name", "Eldros").put("master", "original-eldros.png"))
        GenreCharacterNames.apply("PIA_STAND", "PIA_STAND", actors, "H041")
        val lead = actors.getJSONObject(0)
        val other = actors.getJSONObject(1)
        assertEquals("H041", lead.getString("library_id"))
        assertEquals("original-presenter.png", lead.getString("master"))
        assertEquals("ST-013", lead.getString("stand_id"))
        assertEquals("CST-001", lead.getString("costume_id"))
        assertEquals("", other.getString("stand_id"))
        assertEquals("", other.getString("preferred_stand_name"))
        assertEquals("CST-017", other.getString("costume_id"))
        val spec = JSONObject().put("category", "PIA_STAND").put("category_id", "PIA_STAND")
        val author = KotlinStoryAuthor(spec, 2, 2, listOf(lead, other), false)
        for (ep in 1..2) {
            val people = author.batch(ep, 1, 1).getJSONArray("scenes").getJSONObject(0).getJSONArray("characters")
            assertEquals("ST-013", people.getJSONObject(0).getString("stand_id"))
            assertEquals("CST-001", people.getJSONObject(0).getString("costume_id"))
            assertEquals("original-presenter.png", people.getJSONObject(0).getString("master"))
            assertEquals("", people.getJSONObject(1).getString("stand_id"))
        }
    }
}
