package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RegistryCostumeRegressionTest {
    @Test fun allRegisteredCostumesResolveAndSurviveKotlinScenes() {
        val entries = listOf(GenreCharacterNames.presenter) + GenreCharacterNames.entries.values
        assertEquals(25, entries.size)
        assertEquals(25, CharacterCostumeRegistry.outfits.size)
        entries.forEach { entry ->
            val outfit = requireNotNull(CharacterCostumeRegistry.outfit(entry.alias))
            AutoDirectorWardrobe.parts(outfit)
            val actor = JSONObject().put("name", entry.reading).put("master", "TEST_MASTER")
                .put("genre_name", entry.alias).put("signature_outfit", outfit)
            val spec = JSONObject().put("category", ChannelCatalog.piaStand.name)
                .put("story_situation", "การค้นพบพลังครั้งแรก")
            val scene = KotlinStoryAuthor(spec, 1, 8, listOf(actor), false)
                .batch(1, 1, 1).getJSONArray("scenes").getJSONObject(0)
            val person = scene.getJSONArray("characters").getJSONObject(0)
            assertEquals(outfit, person.getString("outfit"))
            assertEquals(outfit, person.getString("signature_outfit"))
            assertEquals(entry.alias, person.getString("genre_name"))
            val resolved = SimpleProductionCommands.permanentCast(spec, listOf(JSONObject(person.toString()).put("outfit", "wrong outfit").put("wardrobe_source", "MASTER_OUTFIT")))
            assertEquals(outfit, resolved.single().getString("outfit"))
            assertTrue(resolved.single().getBoolean("registry_costume_locked"))
            val prompt = SimpleProductionCommands.withWardrobeSources("Image or poster", resolved, setOf("TEST_MASTER"))
            assertTrue(prompt.contains(outfit))
            assertTrue(prompt.contains("PERMANENT REGISTERED COSTUMES"))
            assertFalse(prompt.contains("ORIGINAL MASTER APPEARANCE"))
            val flow = SimpleProductionCommands.registeredFlowWardrobe("Start frame", resolved)
            assertTrue(flow.contains(outfit))
            assertTrue(flow.contains("do not redesign"))
            val later = KotlinStoryAuthor(spec, 2, 8, listOf(actor), false)
                .batch(2, 1, 1).getJSONArray("scenes").getJSONObject(0)
                .getJSONArray("characters").getJSONObject(0)
            assertEquals(outfit, later.getString("outfit"))
            assertEquals(entry.alias, later.getString("genre_name"))

        }
    }
    @Test fun explicitlyNamedEnsembleIsNotTruncatedToThree() {
        val entries = (listOf(GenreCharacterNames.presenter) + GenreCharacterNames.entries.values).take(5)
        val actors = entries.mapIndexed { i, entry ->
            JSONObject().put("name", entry.reading).put("master", "TEST_${i}_MASTER")
                .put("genre_name", entry.alias).put("signature_outfit", requireNotNull(CharacterCostumeRegistry.outfit(entry.alias)))
        }
        val spec = JSONObject().put("category", ChannelCatalog.piaStand.name)
            .put("story_situation", entries.joinToString(" ") { it.reading })
        val author = KotlinStoryAuthor(spec, 2, 8, actors, false)
        val people = author.batch(1, 1, 1).getJSONArray("scenes").getJSONObject(0).getJSONArray("characters")
        assertEquals(5, people.length())
        val positions = (0 until people.length()).map { people.getJSONObject(it).getString("screen_position") }
        assertEquals(5, positions.distinct().size)
        for (i in 0 until people.length()) {
            val person = people.getJSONObject(i)
            assertEquals(CharacterCostumeRegistry.outfit(person.getString("genre_name")), person.getString("outfit"))
        }
    }

}
