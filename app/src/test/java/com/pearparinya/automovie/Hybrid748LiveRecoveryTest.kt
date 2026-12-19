package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid748LiveRecoveryTest {
    private fun broom(action:String)=JSONObject().put("prop","broom")
        .put("place3","PIA's hand").put("place4","ground")
        .put("start4","PIA holds the bent broom").put("beat4",action)
        .put("end4","PIA sits on the ground with the bent broom beside him")
    @Test fun observedBroomPlacement() {
        assertFalse(4 in ShortPropMotion.missing(broom("PIA gives up and sits on the ground, placing the bent broom beside him. PIA laughs at the situation.")))
    }
    @Test fun explicitBroomPlacement() {
        assertFalse(4 in ShortPropMotion.missing(broom("PIA sits on the ground and puts the bent broom on the ground.")))
    }
    @Test fun deniedPlacement() {
        assertTrue(4 in ShortPropMotion.missing(broom("PIA does not put the bent broom on the ground.")))
    }
    @Test fun wrongObject() {
        assertTrue(4 in ShortPropMotion.missing(broom("PIA puts the bent rake on the ground.")))
    }
    @Test fun ambiguousBeside() {
        assertTrue(4 in ShortPropMotion.missing(broom("PIA places the bent broom beside him.")))
    }
    @Test fun openRouterCap() { assertEquals(8000L,ShortModelRouting.timeoutCap(StoryProvider.OPENROUTER)) }
    @Test fun sharedDeadline() {
        var now=0L
        val b=SocialIntelligence.ShortApiBudget { now }
        assertEquals(8000,b.timeoutMillis(StoryProvider.OPENROUTER))
        now=27000L
        assertEquals(3000,b.timeoutMillis(StoryProvider.GEMINI))
        now=30000L
        assertTrue(runCatching { b.timeoutMillis(StoryProvider.GROQ) }.isFailure)
    }
    @Test fun temporary503() { assertTrue(ShortModelRouting.retryable(503)) }
}
