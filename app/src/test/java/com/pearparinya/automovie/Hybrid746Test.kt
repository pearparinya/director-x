package com.pearparinya.automovie

import com.pearparinya.automovie.SocialIntelligence.Route
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Phone excerpts plus explicit synthetic frames and middle action, never a real API run. */
class Hybrid746Test {
    private val g=Route(StoryProvider.GEMINI,1,"flash")
    private val o=Route(StoryProvider.OPENROUTER,0,"openrouter/free")
    private val c=Route(StoryProvider.COHERE,0,"command")
    private fun id(r:Route=g,key:String="fixture")=ShortModelRouting.fingerprint(r,key)
    private fun pick(routes:List<Route>,failed:Route?=null,used:List<Route> = listOf(g),pin:String="auto")=
        ShortModelRouting.choose(routes,true,pin,"",used,emptySet(),0,routes.associateWith { ShortModelRouting.Signal(it==failed) })
    @Test fun slotFingerprint()=assertEquals(5,(1..5).map { id(g.copy(slot=it)) }.distinct().size)
    @Test fun differentKey()=assertNotEquals(id(),id(key="rotated"))
    @Test fun differentModel()=assertNotEquals(id(),id(g.copy(model="other")))
    @Test fun differentService()=assertNotEquals(id(c),id(c.copy(provider=o.provider)))
    @Test fun hashOnly()=assertTrue(id().matches(Regex("health_gemini_1_[a-f0-9]{64}")))
    @Test fun productionSupersedesFailure()=assertFalse(ShortModelRouting.failedProbe("ทดสอบไม่ผ่าน",5,4))
    @Test fun failedAfterProduction()=assertTrue(ShortModelRouting.failedProbe("ทดสอบไม่ผ่าน 11.21",4,5))
    @Test fun legacyFailure()=assertTrue(ShortModelRouting.failedProbe("ทดสอบไม่ผ่าน",0,0))
    @Test fun legacySuccess()=assertFalse(ShortModelRouting.failedProbe("ทดสอบผ่าน",0,0))
    @Test fun failedRouterYieldsToCohere()=assertEquals(c,pick(listOf(g,o,c),o))
    @Test fun failedSlotDoesNotBlockOtherSlot()=assertEquals(g.copy(slot=5),pick(listOf(g,g.copy(slot=5)),g))
    @Test fun explicitPinDespiteBetterProbe()=assertEquals(o,pick(listOf(o,c),o,pin=o.provider.id))

    private fun envelope(text:String="{}",stop:String="stop",refusal:String="")=JSONObject().put("choices",JSONArray().put(
        JSONObject().put("finish_reason",stop).put("message",JSONObject().put("content",text).put("refusal",refusal))))
    private fun parse(raw:JSONObject)=CompatibleStoryClient.parse(raw,CompatibleService.OPENROUTER)
    private fun failure(raw:JSONObject)=runCatching { parse(raw) }.exceptionOrNull()
    @Test fun emptyEnvelope()=assertTrue(failure(JSONObject()) is EmptyProviderResponse)
    @Test fun emptyChoices()=assertTrue(failure(JSONObject().put("choices",JSONArray())) is EmptyProviderResponse)
    @Test fun absentMessage()=assertTrue(failure(JSONObject().put("choices",JSONArray().put(JSONObject()))) is EmptyProviderResponse)
    @Test fun blankContent()=assertTrue(failure(envelope("  ")) is EmptyProviderResponse)
    @Test fun nullContent()=assertTrue(failure(envelope().apply { getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",JSONObject.NULL) }) is EmptyProviderResponse)
    @Test fun refusalNotRetried()=assertTrue(failure(envelope("",refusal="no")) is ProviderDeclined)
    @Test fun filteredNotRetried()=assertTrue(failure(envelope("",stop="content_filter")) is ProviderDeclined)
    @Test fun truncatedJson()=assertTrue(failure(envelope("{",stop="length")) is InvalidStoryResponse)
    @Test fun brokenJson()=assertTrue(failure(envelope("{")) is InvalidStoryResponse)
    @Test fun errorBodyRedacted()=assertFalse(failure(JSONObject().put("error","private"))!!.message!!.contains("private"))
    @Test fun noFallbackOnProviderError()=assertTrue(failure(JSONObject().put("error","quota")) is IllegalStateException)
    @Test fun routerSuccess()=assertEquals(1,parse(envelope("{\"ok\":1}")).getInt("ok"))

    private val first="นายเปีย reaches for the jar on the wooden table"
    private val last="นายเปีย places the jar on the wooden floor, discovers it is empty and sighs"
    private val table="wooden table"
    private val hands="นายเปีย's hands"
    private fun wire()=JSONObject().apply {
        put("title","โหลปริศนา").put("caption","เมื่อความจริงไม่เป็นดั่งฝัน").put("support","")
        put("outfit","gray polo").put("location","porch").put("start1","นายเปีย stands by the table")
        put("prop","jar").put("place0",table).put("place1",hands).put("place2",hands).put("place3",hands).put("place4","wooden floor")
        put("beat1",first).put("beat2","นายเปีย lifts the jar and the lid pops off")
        put("beat3","นายเปีย looks inside the jar").put("beat4",last)
        put("end1","jar on the wooden table").put("end2","jar in both hands").put("end3","jar still in both hands").put("end4","jar on the wooden floor")
        for(i in 1..4) put("speech$i",if(i==2) "PIA: อ้าว!" else "")
    }
    private fun request(base:JSONObject?=null)=ShortWriterRequest("ตลกหักมุม",16,emptyList(),base,"","")
    private fun decode(raw:JSONObject,base:JSONObject?=null)=ShortRecovery.response(request(base).expand(raw),base,emptyList(),emptyList(),explicitEnds=true)
    private fun story(raw:JSONObject=wire(),seconds:Int=16):JSONObject {
        val answer=decode(raw)
        val post=SocialShortVideo.fromHybrid(seconds,"ตลกหักมุม",answer).put("writerInput",answer)
        SocialShortVideo.validate(post)
        return SocialShortVideo.assess(post,emptyList())
    }
    private fun repair()=request(story())
    private fun patch()=wire().put("place1",table)
    private fun fields()=repair().schema.getJSONObject("properties")
    @Test fun promptTransfer()=assertTrue(repair().prompt.contains("Check transfer at beat 1"))
    @Test fun promptNextLift()=assertTrue(repair().prompt.contains("versus beat 2: นายเปีย lifts"))
    @Test fun promptTouch()=assertTrue(request().prompt.contains("touching an object alone"))
    @Test fun promptLocation()=assertTrue(repair().prompt.contains("location AFTER beat"))
    @Test fun unlockBoundary()=assertTrue(fields().has("end1") && fields().has("place1"))
    @Test fun unlockLift()=assertTrue(fields().has("beat2") && fields().has("place2"))
    @Test fun patchLocksProp()=assertEquals("jar",decode(patch().put("prop","bowl"),story()).getString("prop"))
    @Test fun patchLocksOutfit()=assertEquals("gray polo",decode(patch().put("outfit","blue"),story()).getString("outfit"))
    @Test fun patchLocksStart()=assertEquals("นายเปีย stands by the table",decode(patch(),story()).getString("start1"))
    @Test fun repairRetainsLift()=assertEquals(wire().getString("beat2"),decode(patch(),story()).getString("beat2"))
    @Test fun repairSharedEnd()=assertEquals("jar on the wooden table",decode(patch(),story()).getString("start2"))
    @Test fun repairConfirmedLocation()=assertTrue(ShortPropMotion.missing(decode(patch(),story())).isEmpty())

    private fun payoff(end:String=last,setup:String=first,prop:String="jar")=ShortBeatRules.payoff(setup,end,prop)
    @Test fun sighs()=assertTrue(ShortBeatRules.emotion(last))
    @Test fun pastSigh()=assertTrue(ShortBeatRules.emotion("PIA sighed"))
    @Test fun presentSigh()=assertTrue(ShortBeatRules.emotion("PIA is sighing"))
    @Test fun noSigh()=assertFalse(ShortBeatRules.emotion("PIA never sighs"))
    @Test fun noActor()=assertFalse(ShortBeatRules.emotion("sighs"))
    @Test fun thaiSigh()=assertTrue(ShortBeatRules.emotion("นายเปียถอนหายใจ"))
    @Test fun jarDiscovery()=assertTrue(payoff())
    @Test fun directDiscovery()=assertTrue(payoff("PIA discovers that the jar is empty"))
    @Test fun thaiDiscovery()=assertTrue(payoff("นายเปียพบว่าโหลว่างเปล่า","นายเปียเปิดโหล","โหล"))
    @Test fun otherSetup()=assertFalse(payoff(setup="PIA opens the bottle"))
    @Test fun noLedger()=assertFalse(payoff(prop=""))
    @Test fun noSubject()=assertFalse(payoff("discovers the jar is empty"))
    @Test fun ambiguousIt()=assertFalse(payoff("PIA examines a box, discovers it is empty"))
    @Test fun deniedDiscovery()=assertFalse(payoff("PIA never discovers the jar is empty"))
    @Test fun hypothetical()=assertFalse(payoff("PIA wonders if he discovers the jar is empty"))
    @Test fun onlyReaction()=assertFalse(payoff("PIA sighs at the jar"))

    private fun missing(action:String)=ShortPropMotion.missing(wire().put("beat1",action))
    @Test fun reachNotLift()=assertEquals(setOf(1),missing(first))
    @Test fun touchNotLift()=assertEquals(setOf(1),missing("นายเปีย touches the jar"))
    @Test fun attemptsNotLift()=assertEquals(setOf(1),missing("นายเปีย tries to lift the jar"))
    @Test fun liftLidOnly()=assertEquals(setOf(1),missing("นายเปีย lifts the jar lid"))
    @Test fun liftOtherObject()=assertEquals(setOf(1),missing("นายเปีย lifts the tray beside the jar"))
    @Test fun thaiLift()=assertTrue(ShortPropMotion.missing(wire().put("prop","โหล").put("beat1","นายเปียยกโหล").put("beat4","นายเปียวางโหล")).isEmpty())
    @Test fun actualLift()=assertTrue(missing("นายเปีย lifts the jar off the table").isEmpty())
    @Test fun deniedLift()=assertEquals(setOf(1),missing("นายเปีย never lifts the jar"))
    @Test fun wrongBeat()=assertEquals(setOf(2),ShortPropMotion.missing(patch().put("beat2","PIA waits")))
    @Test fun noPlaceDown()=assertEquals(setOf(4),ShortPropMotion.missing(patch().put("beat4","PIA sighs")))
    @Test fun twoTransfersMissing()=assertEquals(setOf(1,4),ShortPropMotion.missing(wire().put("beat4","PIA sighs")))
    @Test fun blockEarlyTransfer()=assertFalse(ShortRecovery.passes(story().getJSONObject("quality")))

    private fun invalid(raw:JSONObject)=runCatching { decode(raw) }.exceptionOrNull() is IllegalArgumentException
    @Test fun wrongStart()=assertTrue(invalid(wire().put("start2","jar already in hand")))
    @Test fun noOrigin()=assertTrue(invalid(wire().put("place0","")))
    @Test fun oversizedDestination()=assertTrue(invalid(wire().put("place4","x".repeat(161))))
    @Test fun invalidEnd()=assertTrue(invalid(wire().put("end3","...")))
    @Test fun nonStringBeat()=assertTrue(invalid(wire().put("beat2",123)))
    @Test fun missingPlace()=assertTrue(invalid(wire().apply { remove("place2") }))
    @Test fun secretInEnd()=assertTrue(invalid(wire().put("end4","api_key=fixture")))
    @Test fun conflictingLastJoin()=assertTrue(invalid(wire().put("start4","jar on floor")))

    private fun job()=JSONObject().put("jobId",UUID.randomUUID().toString()).put("status","QUALITY_FAILED")
        .put("candidate",story().put("writerProvider","groq").put("writerModel","oss"))
        .put("route","OpenRouter").put("attempt",3).put("assessed",2).put("calls",4).put("recoveries",1)
    @Test fun correctedWins()=assertTrue(ShortRecovery.better(story(patch()),story()))
    @Test fun preserveCorrected()=assertFalse(ShortRecovery.better(story(),story(patch())))
    @Test fun writerAndLastCall()=assertTrue(ShortReviewText.header(job()).let { it.contains("Groq") && it.contains("ล่าสุด • OpenRouter") })
    @Test fun actualAssessments()=assertTrue(ShortReviewText.header(job()).contains("ประเมินแล้ว 2/3"))
    @Test fun actualRecovery()=assertTrue(ShortReviewText.header(job()).contains("กู้คืน 1/2"))
    @Test fun noInventedAuthor()=assertFalse(ShortReviewText.header(job().put("candidate",story())).contains("ผู้เขียนร่างที่เลือก"))

    private fun scene(index:Int=0,seconds:Int=32)=story(patch(),seconds).getJSONArray("scenes").getJSONObject(index)
    @Test fun firstFrame()=assertTrue(scene().getString("image_prompt").contains("นายเปีย stands by the table"))
    @Test fun noEarlyLift()=assertFalse(scene().getString("image_prompt").contains("lifts the jar"))
    @Test fun secondFrame()=assertTrue(scene(1).getString("image_prompt").contains("jar on the wooden table"))
    @Test fun lastFrame()=assertTrue(scene(3).getString("flow_prompt").contains("END STATE: jar on the wooden floor"))
    @Test fun flowLift()=assertTrue(scene(1).getString("flow_prompt").contains("นายเปีย lifts the jar"))
    @Test fun wardrobeRetained()=assertTrue(scene(2).getString("image_prompt").contains("porch, gray polo"))
    @Test fun noTransferMaster()=assertTrue(scene(3).getString("image_prompt").contains("Never transfer PIA MASTER"))
    @Test fun singleSceneFlow()=assertTrue(scene(0,8).getString("flow_prompt").contains(last))
    @Test fun twoSceneJoin()=assertEquals(scene(0,16).getString("end_state"),scene(1,16).getString("start_state"))
    @Test fun threeSceneJoin()=assertEquals(scene(1,24).getString("end_state"),scene(2,24).getString("start_state"))

    private fun spent(n:Int)=SocialIntelligence.ShortApiBudget().apply { repeat(n) { takeCall() } }
    @Test fun fourthCanRecover()=assertTrue(spent(4).takeRecovery())
    @Test fun fifthCannotRecover()=assertFalse(spent(5).takeRecovery())
    @Test fun noImplicitCalls() { val b=spent(2); b.takeRecovery();assertEquals(2,b.calls) }
    @Test fun noSixthCall() { val b=spent(5);assertThrows(IllegalStateException::class.java){ b.takeCall() }; assertEquals(5,b.calls) }
    @Test fun independentJobs() { val b=spent(3);b.takeRecovery();assertEquals(0,spent(1).retries) }
    @Test fun recoveryCeilingDespiteCallsLeft() { val b=spent(3);repeat(2){ b.takeRecovery() };assertFalse(b.takeRecovery()) }

    @Test fun oldDraftRetainsOriginalBoundaries() {
        val source=story()
        val old=source.getJSONObject("writerInput")
        decode(patch(),source)
        assertEquals(hands,old.getString("place1"))
        assertEquals("jar on the wooden table",old.getString("end1"))
    }
    @Test fun historyExcludesOnlySourceId() {
        val source=story()
        val other=story(patch())
        val rows=listOf(source,other)
        assertSame(other,ShortRecovery.history(rows,source).single())
        assertEquals(2,rows.size)
    }
    @Test fun oldReportRetainsMissingTransfer() {
        val restored=JSONObject(job().toString()).getJSONObject("candidate")
        assertEquals(setOf(1),ShortTransitions.jumps(restored))
        assertFalse(ShortRecovery.passes(SocialShortVideo.quality(restored,emptyList())))
    }
    @Test fun reviewDoesNotChangeMasterBinding() {
        val row=job().put("masterHash","fixture-hash")
        val before=row.toString()
        ShortReviewText.header(row)
        ShortReviewText.draft(row.getJSONObject("candidate"))
        assertEquals(before,row.toString())
    }
}
