package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GenreLegacyAliasTest {
    private fun actor(alias: String, master: String = "CHAR_130_MASTER.png") =
        JSONObject().put("name","คมสัน").put("master",master).put("library_id","CHAR_130").put("english_name",alias)
    private fun scene(master: String = "CHAR_130_MASTER.png") =
        JSONObject().put("flow_action","KOMSAN walks. Khomsan turns.")
            .put("characters",org.json.JSONArray().put(actor("DRAEVEN",master)))
    @Test fun registeredLegacyNameRecoversWithoutApi() {
        val row = scene()
        CharacterAliasRegistry.applyRegistered(row,listOf(actor("DRAEVEN")),JSONObject())
        assertEquals("คมสัน walks. คมสัน turns.",row.getString("flow_action"))
    }
    @Test fun wrongMasterAndNormalModeDoNotResolve() {
        val wrong = scene("other.png")
        CharacterAliasRegistry.applyRegistered(wrong,listOf(actor("DRAEVEN")),JSONObject())
        assertTrue(wrong.getString("flow_action").contains("KOMSAN"))
        assertTrue(GenreCharacterNames.legacyAliases("CHAR_130","Komsan").isEmpty())
    }
    @Test fun everyRegisteredSupportingActorHasLegacyAliases() {
        GenreCharacterNames.entries.forEach { (id, entry) ->
            assertTrue(id,GenreCharacterNames.legacyAliases(id,entry.alias).isNotEmpty())
        }
    }
}
