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
}
