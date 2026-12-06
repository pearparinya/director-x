package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KotlinStoryVariationTest {
    @Test fun episodeTitlesUseTheirOwnOpeningSceneOutsideStandMode() {
        val cast = listOf(JSONObject().put("name", "นที").put("master", "CHARACTER_1.png"))
        val author = KotlinStoryAuthor(JSONObject().put("story_situation", "จดหมายถึงครอบครัว"), 2, 4, cast, false)
        val episodes = author.outline().getJSONArray("episodes")
        for (ep in 1..2) {
            val opening = author.batch(ep, 1, 1).getJSONArray("scenes").getJSONObject(0)
            val action = opening.getString("action").removePrefix("นที ").take(60)
            assertTrue(action.isNotBlank())
            assertEquals("ตอนที่ $ep • $action", episodes.getJSONObject(ep - 1).getString("title"))
        }
    }

    @Test fun separateStoriesUseTheirBriefAndResumeTheirOwnScenes() {
        val cast = listOf(JSONObject().put("name","นที").put("master","CHARACTER_1.png"))
        fun author(topic: String, seed: String, count: Int) = KotlinStoryAuthor(
            JSONObject().put("story_situation", topic).put("creative_seed", seed), 1, count, cast, false)
        val topic = "การค้นพบพลังครั้งแรก"
        val first = author(topic, "first-job", 15)
        val second = author("จดหมายถึงครอบครัว", "second-job", 38)
        assertNotEquals(first.outline().getString("title"), second.outline().getString("title"))
        val a = first.batch(1,1,15).getJSONArray("scenes")
        val b = second.batch(1,1,38).getJSONArray("scenes")
        assertEquals(15, a.length())
        assertEquals(38, b.length())
        assertNotEquals(a.getJSONObject(5).getString("action"), b.getJSONObject(5).getString("action"))
        assertEquals(a.getJSONObject(5).toString(), author(topic, "first-job", 15).batch(1,6,1).getJSONArray("scenes").getJSONObject(0).toString())
        val variants = (1..8).map { author(topic, "job-$it", 15).batch(1,1,15).toString() }
        assertTrue(variants.distinct().size > 1)
    }

    @Test fun sameBriefVariesActualEventsInBothChannelsAndResumesDeterministically() {
        for (category in listOf(ChannelCatalog.piaStand.id, ChannelCatalog.universeStand.id)) {
            val pia = category == ChannelCatalog.piaStand.id
            val ownerId = if (pia) "PIEROS" else "CHAR_103"
            val owner = JSONObject().put("name",if (pia) "นายเปีย บ้านคลองขุด" else "กวิน")
                .put("master","MASTER.png").put("library_id",ownerId).put("stand_owner_id",ownerId)
                .put("stand_id",if (pia) "ST-013" else "ST-001").put("costume_id",if (pia) "CST-001" else "CST-002")
            val events = mutableSetOf<String>()
            val locations = mutableSetOf<String>()
            val obstacles = mutableSetOf<String>()
            for (i in 0 until 20) {
                val spec = JSONObject().put("category_id",category).put("story_situation","การค้นพบพลังครั้งแรก").put("creative_seed","job-$i")
                fun author() = KotlinStoryAuthor(spec,1,8,listOf(owner),false)
                val scenes = author().batch(1,1,8).getJSONArray("scenes")
                events.add(scenes.getJSONObject(5).getString("end_state"))
                obstacles.add(scenes.getJSONObject(1).getString("end_state"))
                locations.add(scenes.getJSONObject(0).getString("location"))
                assertEquals(scenes.getJSONObject(3).toString(),author().batch(1,4,1).getJSONArray("scenes").getJSONObject(0).toString())
                assertEquals(ownerId,FlowReferencePrompt.people(scenes.getJSONObject(3)).first().getString("stand_owner_id"))
            }
            assertTrue("Expected at least four distinct resolutions: $events", events.size >= 4)
            assertTrue("Expected at least four distinct locations: $locations", locations.size >= 4)
            assertTrue("Expected at least four distinct obstacles: $obstacles", obstacles.size >= 4)
        }
    }

    @Test fun twentyStandBriefsProduceDistinctNarratives() {
        val owner = JSONObject().put("name","กวิน").put("master","CHAR_103.png").put("library_id","CHAR_103")
            .put("stand_owner_id","CHAR_103").put("stand_id","ST-001").put("costume_id","CST-002")
        val titles = mutableSetOf<String>()
        val openings = mutableSetOf<String>()
        for (i in 0 until 20) {
            val topic = listOf("ช่วยผู้สูญหาย", "ประลองคู่แข่ง", "ค้นพบพลังครั้งแรก", "สืบความลับ")[i % 4] + " เหตุการณ์ ${i+1}"
            val spec = JSONObject().put("category_id",ChannelCatalog.universeStand.id).put("story_situation",topic).put("creative_seed","job-$i")
            val author = KotlinStoryAuthor(spec,1,8,listOf(owner),false)
            val outline = author.outline()
            titles.add(outline.getString("title"))
            val scenes = author.batch(1,1,8).getJSONArray("scenes")
            openings.add(scenes.getJSONObject(0).getString("action"))
            assertTrue(scenes.getJSONObject(0).getString("action").contains(topic))
            assertTrue((0 until 8).any { n -> FlowReferencePrompt.people(scenes.getJSONObject(n)).any { it.optBoolean("stand_active") } })
        }
        assertEquals(20,titles.size)
        assertEquals(20,openings.size)
    }

    @Test fun shortStandStoriesKeepCanonicalOwnerAndActiveMasterBinding() {
        val owner = JSONObject().put("name","กวิน").put("master","CHAR_103.png").put("library_id","CHAR_103")
            .put("stand_owner_id","CHAR_103").put("stand_id","ST-001").put("costume_id","CST-002")
        val companion = JSONObject().put("name","ชาญ").put("master","CHAR_142.png").put("library_id","CHAR_142")
            .put("stand_owner_id","CHAR_142").put("stand_id","").put("costume_id","CST-020")
        for (count in 1..3) {
            val author = KotlinStoryAuthor(JSONObject().put("category_id",ChannelCatalog.universeStand.id),1,count,listOf(owner,companion),false)
            val scenes = author.batch(1,1,count).getJSONArray("scenes")
            assertEquals(count,scenes.length())
            assertTrue(author.outline().getString("title").contains("สแตนด์"))
            var active = 0
            for (i in 0 until count) {
                val people = FlowReferencePrompt.people(scenes.getJSONObject(i))
                assertEquals("CHAR_103",people.first().getString("library_id"))
                for (person in people.filter { it.optBoolean("stand_active") }) {
                    assertEquals("CHAR_103",person.getString("stand_owner_id"))
                    assertEquals("ST-001",person.getString("stand_id"))
                    assertEquals("CST-002",person.getString("costume_id"))
                    assertEquals("CHAR_103.png",person.getString("master"))
                    active++
                }
                assertFalse(people.last().optBoolean("stand_active"))
            }
            assertTrue("No active Stand for $count scenes",active > 0)
        }
    }
}
