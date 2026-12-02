package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KotlinStoryVariationTest {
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
}
