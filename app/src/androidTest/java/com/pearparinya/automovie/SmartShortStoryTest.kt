package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class SmartShortStoryTest {
    @Test fun allCategoriesAndDurationsHaveValidContinuity() {
        assertEquals(14,ShortStoryIdeas.categories.size)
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
        assertTrue(draft.getInt("attempts") in 1..54)
    }
    @Test fun eachGenreHasAlternativeStoryMechanism() {
        for(topic in ShortStoryIdeas.categories.dropLast(1)) {
            val first=ShortStoryIdeas.candidate(topic,0).first
            val alternate=ShortStoryIdeas.candidate(topic,27).first
            assertNotEquals(first.beats,alternate.beats)
        }
    }
}
