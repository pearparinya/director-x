package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class SmartShortStoryTest {
    @Test fun allCategoriesAndDurationsHaveValidContinuity() {
        assertEquals(24,ShortStoryIdeas.categories.size)
        assertEquals(24,ShortStoryIdeas.categories.map(ShortStoryIdeas::categoryId).toSet().size)
        assertFalse(ShortStoryIdeas.categories.any { it.contains("กำหนดหัวข้อเอง") })
        for(topic in ShortStoryIdeas.categories) for(seconds in SocialShortVideo.durations) {
            val draft=SocialShortVideo.procedural(seconds,topic,0,emptyList())
            assertEquals("PASS",SocialShortVideo.validate(draft).getString("structuralValidation"))
            assertEquals(seconds/8,draft.getJSONArray("scenes").length())
            assertTrue(draft.getString("topic") in ShortStoryIdeas.categories.dropLast(1))
        }
    }
    @Test fun fingerprintAvoidsExactActionRepeatWhenAlternativeExists() {
        val topic=ShortStoryIdeas.categories.first()
        val first=SocialShortVideo.procedural(32,topic,0,emptyList())
        val next=SocialShortVideo.procedural(32,topic,0,listOf(first))
        assertNotEquals(SocialShortVideo.fingerprint(first),SocialShortVideo.fingerprint(next))
    }
    @Test fun rejectBrokenContinuity() {
        val draft=SocialShortVideo.procedural(32,ShortStoryIdeas.categories.first(),0,emptyList())
        draft.getJSONArray("scenes").getJSONObject(1).put("start_state","inconsistent")
        assertTrue(runCatching { SocialShortVideo.validate(draft) }.isFailure)
    }
    @Test fun qualityRubricHasBoundedScoresAndPenalizesDuplicates() {
        val draft=SocialShortVideo.procedural(16,ShortStoryIdeas.categories.first(),0,emptyList())
        val fresh=SocialShortVideo.quality(draft,emptyList())
        val repeated=SocialShortVideo.quality(draft,listOf(draft))
        assertTrue(fresh.getInt("score") in 0..100)
        assertEquals(10,fresh.getJSONObject("criteria").getInt("originality"))
        assertEquals(0,repeated.getJSONObject("criteria").getInt("originality"))
        assertEquals(1.0,repeated.getDouble("maxActionTokenSimilarity"),0.001)
        assertEquals(fresh.getInt("score")-10,repeated.getInt("score"))
        assertTrue(draft.getInt("attempts") in 1..81)
    }
    @Test fun eachGenreHasAlternativeStoryMechanism() {
        for(topic in ShortStoryIdeas.categories.dropLast(1)) {
            val first=ShortStoryIdeas.candidate(topic,0).first
            val alternate=ShortStoryIdeas.candidate(topic,27).first
            assertNotEquals(first.beats,alternate.beats)
        }
    }
    @Test fun conceptMatchingRecognizesParaphrasedActions() {
        val a=SocialShortVideo.procedural(8,ShortStoryIdeas.categories.first(),0,emptyList())
        val b=org.json.JSONObject(a.toString())
        a.getJSONArray("scenes").getJSONObject(0).put("action","searches phone; notices chair; laughs")
        b.getJSONArray("scenes").getJSONObject(0).put("action","looks for smartphone; discovers seat; chuckles")
        assertEquals(1.0,SocialShortVideo.conceptSimilarity(a,b),0.001)
    }
    @Test fun feedbackRequiresRealMeasurementsAndRespectsExplicitCategory() {
        val topic=ShortStoryIdeas.categories[5]
        val rows=(1..2).map { index ->
            org.json.JSONObject().put("id","feedback"+index).put("topic",topic).put("engagement",
                org.json.JSONObject().put("source","manual").put("reach",100).put("shares",12).put("likes",20))
        }
        assertEquals(topic,ShortStoryIdeas.resolveWithFeedback(ShortStoryIdeas.categories.last(),1,rows))
        assertEquals(ShortStoryIdeas.categories[0],ShortStoryIdeas.resolveWithFeedback(ShortStoryIdeas.categories[0],1,rows))
        assertEquals(ShortStoryIdeas.resolve(ShortStoryIdeas.categories.last(),1),ShortStoryIdeas.resolveWithFeedback(ShortStoryIdeas.categories.last(),1,emptyList()))
    }
    @Test fun threeDistinctMechanismsPerConcreteGenre() {
        for(topic in ShortStoryIdeas.categories.dropLast(1)) {
            assertEquals(3,listOf(0,27,54).map { ShortStoryIdeas.candidate(topic,it).first.beats }.toSet().size)
        }
    }
}
