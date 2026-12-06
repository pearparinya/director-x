package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GenreCharacterNamesTest {
    @Test fun completeUniqueRegistry() {
        assertEquals(setOf("CHAR_103") + (130..152).map { "CHAR_$it" }, GenreCharacterNames.entries.keys)
        val all = GenreCharacterNames.entries.values + GenreCharacterNames.presenter
        assertEquals(25, all.map { it.alias.uppercase() }.toSet().size)
        assertEquals(25, all.map { it.stand }.toSet().size)
        assertTrue(all.all { it.reading.isNotBlank() && it.personality.isNotBlank() && it.ability.isNotBlank() })
    }
    @Test fun genreBindingPreservesMasterAndNormalMode() {
        val actor = JSONObject().put("library_id","CHAR_103").put("name","กวิน").put("master","ORIGINAL_MASTER.png").put("english_name","Gwin")
        val cast = JSONArray().put(actor)
        val before = actor.toString()
        GenreCharacterNames.apply("ละคร", "", cast, "", ChannelCatalog.channel)
        assertEquals(before, actor.toString())
        GenreCharacterNames.apply("film_fantasy", "", cast, "", ChannelCatalog.channel)
        assertEquals("VALTOR", actor.getString("english_name"))
        assertEquals("กวิน", actor.getString("name"))
        assertEquals("ORIGINAL_MASTER.png", actor.getString("master"))
        assertEquals("CHAR_103", actor.getString("library_id"))
    }
    @Test fun publicCaptionsUseGenreAliasWithoutVisualDirections() {
        val actor = JSONObject().put("library_id","CHAR_103").put("name","กวิน").put("master","ORIGINAL_MASTER.png").put("auto_cast",true)
        val cast = JSONArray().put(actor)
        GenreCharacterNames.apply("film_fantasy","",cast,"",ChannelCatalog.channel)
        val story = JSONObject().put("title","ศึกพลัง").put("category","film_fantasy").put("supporting_characters",cast)
            .put("synopsis","กวินค้นพบพลัง").put("social_caption","กวินค้นพบพลัง")
            .put("scenes",JSONArray().put(JSONObject().put("action","กล้องซูม Camera zoom")).put(JSONObject()))
        val before = story.toString()
        for (field in listOf(SocialPostText.Field.FACEBOOK,SocialPostText.Field.TIKTOK,SocialPostText.Field.INSTAGRAM,SocialPostText.Field.DESCRIPTION)) {
            val caption = SocialPostText.platform(story,-1,field)
            assertTrue(caption,caption.contains("VALTOR"))
            assertFalse(caption,caption.contains("Camera zoom"))
            assertTrue(caption.length <= field.limit)
        }
        assertEquals(before,story.toString())
    }
}
