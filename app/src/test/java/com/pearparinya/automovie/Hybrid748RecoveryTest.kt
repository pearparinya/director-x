package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import com.pearparinya.automovie.SocialIntelligence.Route

class Hybrid748RecoveryTest {
    private fun request()=ShortWriterRequest("ตลก",16,emptyList(),null,"","")
    private fun raw(r:ShortWriterRequest)=JSONObject().apply {
        r.schema.getJSONObject("properties").keys().forEach { put(it,"value-$it") }
    }
    private fun rejected(field:String,value:Any?) {
        val r=request()
        val data=raw(r)
        assertTrue(data.has(field))
        if(value==null) data.remove(field) else data.put(field,value)
        assertTrue(runCatching { r.expand(data) }.exceptionOrNull() is IllegalArgumentException)
    }
    private val g=Route(StoryProvider.GEMINI,1,"gemini-test")
    private val q=Route(StoryProvider.GROQ,0,"groq-test")
    private val o=Route(StoryProvider.OPENROUTER,0,"router-test")
    private fun choose(review:Boolean=false,pinned:String="auto",model:String="",used:List<Route> = emptyList(),blocked:Set<StoryProvider> = emptySet(),signals:Map<Route,ShortModelRouting.Signal> = emptyMap(),exclude:Route?=null)=
        ShortModelRouting.choose(listOf(g,q,o),review,pinned,model,used,blocked,0,signals,exclude)
    @Test fun missingTitle()=rejected("title",null)
    @Test fun missingLocation()=rejected("location",null)
    @Test fun missingOutfit()=rejected("outfit",null)
    @Test fun missingCaption()=rejected("caption",null)
    @Test fun missingSupport()=rejected("support",null)
    @Test fun missingBeat1()=rejected("beat1",null)
    @Test fun missingBeat2()=rejected("beat2",null)
    @Test fun missingBeat3()=rejected("beat3",null)
    @Test fun missingBeat4()=rejected("beat4",null)
    @Test fun missingSpeech1()=rejected("speech1",null)
    @Test fun missingSpeech2()=rejected("speech2",null)
    @Test fun missingSpeech3()=rejected("speech3",null)
    @Test fun numericBeat()=rejected("beat1",123)
    @Test fun booleanSpeech()=rejected("speech1",true)
    @Test fun objectTitle()=rejected("title",JSONObject())
    @Test fun nullLocation()=rejected("location",JSONObject.NULL)
    @Test fun mirrorFirst() { val r=request(); assertEquals("value-end1",r.expand(raw(r)).getString("start2")) }
    @Test fun mirrorSecond() { val r=request(); assertEquals("value-end2",r.expand(raw(r)).getString("start3")) }
    @Test fun mirrorThird() { val r=request(); assertEquals("value-end3",r.expand(raw(r)).getString("start4")) }
    @Test fun conflictingMirror() { val r=request(); assertTrue(runCatching { r.expand(raw(r).put("start2","different")) }.exceptionOrNull() is IllegalArgumentException) }
    @Test fun writerDefault()=assertEquals(g,choose())
    @Test fun reviewerDefault()=assertEquals(q,choose(review=true))
    @Test fun pinnedProvider()=assertEquals(o,choose(pinned="openrouter"))
    @Test fun pinnedModel()=assertEquals(q,choose(model="groq-test"))
    @Test fun unknownModel()=assertNull(choose(model="missing"))
    @Test fun excludedRoute()=assertEquals(q,choose(exclude=g))
    @Test fun blockedProvider()=assertEquals(q,choose(blocked=setOf(StoryProvider.GEMINI)))
    @Test fun pinnedBlocked()=assertNull(choose(pinned="gemini",blocked=setOf(StoryProvider.GEMINI)))
    @Test fun diversifyModel()=assertEquals(q,choose(used=listOf(g)))
    @Test fun failedProbeDeprioritized()=assertEquals(q,choose(signals=mapOf(g to ShortModelRouting.Signal(failedProbe=true))))
    @Test fun meritPrioritized()=assertEquals(o,choose(signals=mapOf(o to ShortModelRouting.Signal(merit=50))))
    @Test fun measuredLatencyPrioritized()=assertEquals(q,choose(signals=mapOf(g to ShortModelRouting.Signal(millis=5000),q to ShortModelRouting.Signal(millis=500))))
    @Test fun retryBudgetLimit() { val b=SocialIntelligence.ShortApiBudget(); assertTrue(b.takeRecovery()); assertTrue(b.takeRecovery()); assertFalse(b.takeRecovery()); assertEquals(2,b.retries) }
    @Test fun callBudgetLimit() { val b=SocialIntelligence.ShortApiBudget(); repeat(5){b.takeCall()}; assertTrue(runCatching { b.takeCall() }.exceptionOrNull() is IllegalStateException); assertEquals(5,b.calls) }
    @Test fun noRecoveryAfterCallLimit() { val b=SocialIntelligence.ShortApiBudget(); repeat(5){b.takeCall()}; assertFalse(b.takeRecovery()); assertEquals(0,b.retries) }
    @Test fun retryableQuota()=assertTrue(ShortModelRouting.retryable(429))
    @Test fun authFailureTerminal()=assertFalse(ShortModelRouting.retryable(401))
    @Test fun missingModelTerminal()=assertFalse(ShortModelRouting.retryable(404))
}
