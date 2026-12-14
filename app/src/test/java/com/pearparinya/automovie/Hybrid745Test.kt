package com.pearparinya.automovie

import com.pearparinya.automovie.SocialIntelligence.Route
import com.pearparinya.automovie.ShortModelRouting.Signal
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Offline fixtures. No generated success statistics or real provider credentials. */
class Hybrid745Test {
    @get:Rule val tmp=TemporaryFolder()
    private val g=Route(StoryProvider.GEMINI,1,"flash")
    private val g2=g.copy(slot=2)
    private val q=Route(StoryProvider.GROQ,0,"oss")
    private val o=Route(StoryProvider.OPENROUTER,0,"other")
    private val c=Route(StoryProvider.COHERE,0,"command")
    private fun pick(used:List<Route> = emptyList(), pool:List<Route> = listOf(g,g2,q,o,c),
                     blocked:Set<StoryProvider> = emptySet(), pin:String="auto", model:String="",
                     cursor:Int=0,signals:Map<Route,Signal> = emptyMap(),exclude:Route?=null)=
        ShortModelRouting.choose(pool,used.isNotEmpty(),pin,model,used,blocked,cursor,signals,exclude)
    @Test fun routeWriter()=assertEquals(g,pick())
    @Test fun routeReviewer()=assertEquals(q,pick(listOf(g)))
    @Test fun routeEditor()=assertEquals(o,pick(listOf(g,q)))
    @Test fun routeCohere()=assertEquals(c,pick(listOf(g,q,o)))
    @Test fun routeAlias()=assertEquals(c,pick(listOf(g,q),listOf(o.copy(model="openai/oss:free"),c)))
    @Test fun routeSameKeyFamily()=assertEquals(o,pick(listOf(g),listOf(g2,o)))
    @Test fun routeOtherGeminiModel() {
        val alt=g2.copy(model="pro")
        assertEquals(alt,pick(listOf(g),listOf(g,alt)))
    }
    @Test fun routeEmpty()=assertNull(pick(pool=emptyList()))
    @Test fun routeManualProvider()=assertEquals(c,pick(pin="cohere"))
    @Test fun routeManualModel()=assertEquals(o,pick(model="other"))
    @Test fun routeManualUnavailable()=assertNull(pick(pin="groq",model="other"))
    @Test fun routePause()=assertEquals(q,pick(blocked=setOf(g.provider)))
    @Test fun routePausePinned()=assertNull(pick(pin="gemini",blocked=setOf(g.provider)))
    @Test fun routeCursor()=assertEquals(g2,pick(cursor=1))
    @Test fun routeOneAllowed()=assertEquals(g,pick(listOf(g),listOf(g)))
    @Test fun routeHealth()=assertEquals(q,pick(signals=mapOf(g to Signal(true),g2 to Signal(true))))
    @Test fun routeQuality()=assertEquals(o,pick(signals=mapOf(o to Signal(merit=25))))
    @Test fun routeLatency()=assertEquals(c,pick(signals=mapOf(o to Signal(millis=400),c to Signal(millis=125))))
    @Test fun routeInactive()=assertNull(pick(pool=listOf(Route(StoryProvider.DEEPSEEK,0,"x"))))
    @Test fun routeAvoidLatest()=assertEquals(g,pick(listOf(g,q),listOf(g,q)))

    private fun wire()=JSONObject().apply {
        put("title","ยาดมเจ้าปัญหา").put("location","village market").put("outfit","navy polo")
        put("caption","ใครลืมไว้").put("support","").put("start1","PIA beside the old wooden stall")
        put("beat1","PIA walks along the quiet village street")
        put("beat2","PIA bends toward the dusty wooden counter")
        put("beat3","PIA examines a loose green inhaler cap")
        put("beat4","PIA smiles at the small plastic bottle")
        for(i in 1..4) put("end$i","PIA beside the market counter at moment $i").put("speech$i",if(i==2) "PIA: อ้าว!" else "")
        ShortTransitions.ledger.forEach { put(it,"") }
    }
    private fun req(base:JSONObject?=null,advice:String="")=ShortWriterRequest("ตลกหักมุม",16,emptyList(),base,advice,"")
    private fun decode(input:JSONObject)=ShortRecovery.response(req().expand(input),null,emptyList(),emptyList(),explicitEnds=true)
    private fun story(input:JSONObject=wire(),seconds:Int=16):JSONObject {
        val data=decode(input)
        return SocialShortVideo.assess(SocialShortVideo.fromHybrid(seconds,"ตลกหักมุม",data).put("writerInput",data),emptyList())
    }
    private fun quality(input:JSONObject=wire())=story(input).getJSONObject("quality")
    private fun reject(input:JSONObject) { assertThrows(IllegalArgumentException::class.java){ decode(input) } }
    @Test fun structFields()=assertEquals(wire().keys().asSequence().toSet(),req().schema.getJSONObject("properties").keys().asSequence().toSet())
    @Test fun structRequired()=assertEquals(wire().length(),req().schema.getJSONArray("required").length())
    @Test fun structFirst()=assertEquals(wire().getString("end1"),decode(wire()).getString("start2"))
    @Test fun structSecond()=assertEquals(wire().getString("end2"),decode(wire()).getString("start3"))
    @Test fun structThird()=assertEquals(wire().getString("end3"),decode(wire()).getString("start4"))
    @Test fun structMissingFirst()=reject(wire().apply { remove("start1") })
    @Test fun structMissingEnd()=reject(wire().apply { remove("end4") })
    @Test fun structNullBoundary()=reject(wire().put("end1",JSONObject.NULL))
    @Test fun structNumericBoundary()=reject(wire().put("end2",3))
    @Test fun structEmptyBoundary()=reject(wire().put("end3",""))
    @Test fun structUnexpectedConflict()=reject(wire().put("start2","contradictory state"))
    @Test fun structConsistentLegacy()=assertEquals("PIA at gate",decode(wire().put("end1","PIA at gate").put("start2","PIA at gate")).getString("start2"))
    @Test fun structNoDuplicatePrompt()=assertFalse(req().prompt.contains("Copy each of end1"))
    @Test fun structNoMutation() { val raw=wire();decode(raw);assertFalse(raw.has("start2")) }
    @Test fun structLedger()=reject(wire().put("prop","bottle"))

    private fun solved()=wire().put("beat1","PIA notices a loose inhaler cap").put("beat4","PIA fixes the inhaler cap and smiles")
    @Test fun quality82()=assertEquals(82,quality().getInt("score"))
    @Test fun qualityOpening()=assertEquals(5,quality().getJSONObject("criteria").getInt("hook"))
    @Test fun qualityEnding()=assertEquals(7,quality().getJSONObject("criteria").getInt("payoff"))
    @Test fun qualityEmotion()=assertEquals(5,quality().getJSONObject("criteria").getInt("emotionalImpact"))
    @Test fun qualityReject82()=assertFalse(ShortRecovery.passes(quality()))
    @Test fun qualityReject79()=assertFalse(ShortRecovery.passes(quality(wire().put("beat4","PIA walks down the road"))))
    @Test fun qualityReject87()=assertFalse(ShortRecovery.passes(quality(solved()).put("score",87)))
    @Test fun qualityMin90()=assertTrue(ShortRecovery.passes(quality(solved()).put("score",90)))
    @Test fun qualityReject89()=assertFalse(ShortRecovery.passes(quality(solved()).put("score",89)))
    @Test fun qualityRejectSimilarity()=assertFalse(ShortRecovery.passes(quality(solved()).put("maxActionTokenSimilarity",0.6)))
    @Test fun qualityRejectJump() {
        val score=quality(solved()); score.getJSONObject("criteria").put("continuity",0)
        assertFalse(ShortRecovery.passes(score))
    }
    @Test fun qualityNoSelfGrade()=assertEquals(82,quality(wire().put("score",100)).getInt("score"))
    @Test fun qualityPreserveHook()=assertTrue(ShortBeatRules.hook("PIA notices a loose cap"))
    @Test fun qualityNegativeHook()=assertFalse(ShortBeatRules.hook("PIA never notices the bottle"))
    @Test fun qualityReactionOnly()=assertFalse(ShortBeatRules.payoff("PIA smiles at the inhaler"))
    @Test fun qualityNegativeOutcome()=assertFalse(ShortBeatRules.payoff("PIA never fixes the cap"))
    @Test fun qualityThaiOutcome()=assertTrue(ShortBeatRules.payoff("นายเปียซ่อมฝายาดม"))
    @Test fun qualityThaiReaction()=assertTrue(ShortBeatRules.emotion("นายเปียยิ้ม"))
    @Test fun qualitySum() {
        val score=quality();val parts=score.getJSONObject("criteria")
        assertEquals(score.getInt("score"),parts.keys().asSequence().sumOf { parts.getInt(it) })
    }
    @Test fun qualityRejectHistory() {
        val post=story(solved())
        assertFalse(ShortRecovery.passes(SocialShortVideo.quality(post,listOf(post))))
    }
    private fun scope()=req(story()).schema.getJSONObject("properties")
    private fun repaired(extra:JSONObject=JSONObject()):JSONObject {
        val base=story()
        val r=req(base)
        val result=solved()
        val patch=JSONObject()
        r.schema.getJSONObject("properties").keys().forEach { key->patch.put(key,result.get(key)) }
        extra.keys().forEach { key->patch.put(key,extra.get(key)) }
        return ShortRecovery.response(r.expand(patch),base,emptyList(),emptyList(),explicitEnds=true)
    }
    @Test fun repairOpening()=assertTrue(scope().has("beat1"))
    @Test fun repairEnding()=assertTrue(scope().has("beat4"))
    @Test fun repairMiddle()=assertFalse(scope().has("beat2") || scope().has("beat3"))
    @Test fun repairLocksAudio()=assertFalse(scope().keys().asSequence().any { it.startsWith("speech") })
    @Test fun repairLocksTitle()=assertEquals("ยาดมเจ้าปัญหา",repaired(JSONObject().put("title","ใหม่")).getString("title"))
    @Test fun repairLocksSpeech()=assertEquals("PIA: อ้าว!",repaired(JSONObject().put("speech2","PIA: อื่น")).getString("speech2"))
    @Test fun repairCast()=assertEquals("",repaired(JSONObject().put("support","a cat")).getString("support"))
    @Test fun repairContext()=assertTrue(req(story()).prompt.contains("82/100"))
    @Test fun repairKeepsPlot()=assertTrue(req(story()).prompt.contains("loose green inhaler cap"))
    @Test fun repairNoScore()=assertTrue(req(story()).prompt.contains("Never output a score"))
    @Test fun repairStall()=assertTrue(req(story(),"Actions repeated").schema.getJSONObject("properties").has("beat3"))
    @Test fun repairCandidate()=assertTrue(ShortRecovery.better(story(solved()),story()))
    @Test fun repairRegression()=assertFalse(ShortRecovery.better(story(),story(solved())))
    @Test fun repairInvalid()=assertFalse(ShortRecovery.better(story(solved()).put("structuralValidation","FAIL"),story()))
    @Test fun repairRescore() {
        val answer=repaired()
        val post=SocialShortVideo.fromHybrid(16,"ตลกหักมุม",answer).put("writerInput",answer)
        assertTrue(ShortRecovery.passes(SocialShortVideo.quality(post,emptyList())))
    }

    @Test fun api401()=assertFalse(ShortModelRouting.retryable(401))
    @Test fun api403()=assertFalse(ShortModelRouting.retryable(403))
    @Test fun api404()=assertFalse(ShortModelRouting.retryable(404))
    @Test fun api400()=assertFalse(ShortModelRouting.retryable(400))
    @Test fun api429()=assertTrue(ShortModelRouting.retryable(429))
    @Test fun api500()=assertTrue(ShortModelRouting.retryable(500))
    @Test fun api502()=assertTrue(ShortModelRouting.retryable(502))
    @Test fun api503()=assertTrue(ShortModelRouting.retryable(503))
    @Test fun api504()=assertTrue(ShortModelRouting.retryable(504))
    @Test fun apiNetwork()=assertTrue(ShortModelRouting.retryable(null))
    @Test fun apiNoBlockedProvider()=assertNull(pick(pool=listOf(g,g2),blocked=setOf(g.provider)))
    @Test fun apiExcludeFailedRoute()=assertEquals(g2,pick(exclude=g))
    @Test fun apiBudgetFive() {
        val b=SocialIntelligence.ShortApiBudget()
        repeat(5){b.takeCall()}
        assertThrows(IllegalStateException::class.java){b.takeCall()}
        assertFalse(b.takeRecovery())
    }
    @Test fun apiRecoveryTwo() {
        val b=SocialIntelligence.ShortApiBudget()
        repeat(2){b.takeCall();assertTrue(b.takeRecovery())}
        assertFalse(b.takeRecovery())
    }
    @Test fun apiImprovementSignal() {
        assertTrue(ShortModelRouting.evidence(82,88,false)>ShortModelRouting.evidence(82,79,false))
        assertTrue(ShortModelRouting.evidence(82,90,true)>ShortModelRouting.evidence(82,88,false))
    }

    private fun master()=tmp.newFile().apply { writeText("original image bytes") }
    @Test fun masterCopy() {
        val file=master();val target=tmp.root.resolve("copy")
        ReferenceSnapshot.copyVerified(file,target,MasterLibrary.digest(file.readBytes()))
        assertArrayEquals(file.readBytes(),target.readBytes())
    }
    @Test fun masterNoSelfOverwrite() {
        val file=master()
        assertThrows(IllegalArgumentException::class.java){ReferenceSnapshot.copyVerified(file,file,"wrong")}
        assertEquals("original image bytes",file.readText())
    }
    @Test fun masterWrongDigest() {
        val file=master();val dest=tmp.root.resolve("bad")
        assertThrows(IllegalArgumentException::class.java){ReferenceSnapshot.copyVerified(file,dest,"bad")}
        assertFalse(dest.exists())
        assertTrue(file.exists())
    }
    @Test fun masterMissing() {
        assertThrows(IllegalArgumentException::class.java){ReferenceSnapshot.capture(listOf("PIA" to tmp.root.resolve("absent")))}
    }
    @Test fun masterRepeatedId() {
        assertThrows(IllegalArgumentException::class.java){ReferenceSnapshot.capture(listOf("PIA" to master(),"pia" to master()))}
    }
    @Test fun masterIdentity()=assertTrue(story().getString("cast").contains("original attached MASTER only"))
    @Test fun masterLocation()=assertEquals("village market",repaired(JSONObject().put("location","forest")).getString("location"))
    @Test fun masterWardrobe()=assertEquals("navy polo",repaired(JSONObject().put("outfit","coat")).getString("outfit"))
    @Test fun masterNoSecret() {
        assertThrows(IllegalArgumentException::class.java){ShortRecovery.response(decode(wire()),null,emptyList(),listOf("navy"),explicitEnds=true)}
    }
    @Test fun masterOriginalHistory() {
        val original=story();val other=story(solved())
        assertEquals(listOf(other),ShortRecovery.history(listOf(original,other),original))
    }

    private fun production(seconds:Int) {
        val post=story(solved(),seconds)
        assertTrue(ShortRecovery.passes(post.getJSONObject("quality")))
        assertEquals("Hybrid",post.getString("engine"))
        val rows=post.getJSONArray("scenes")
        assertEquals(seconds/8,rows.length())
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i)
            val image=row.getString("image_prompt")
            val flow=row.getString("flow_prompt")
            assertTrue(image.contains("FACE-ONLY MASTER") && image.contains(row.getString("start_state")))
            assertTrue(flow.contains(row.getString("action")) && flow.contains(row.getString("end_state")))
            assertTrue(flow.contains("navy polo") && image.contains("navy polo"))
            ShortAudioDirector.validate(row.getJSONArray("audio_timeline"))
            if(i>0) assertEquals(rows.getJSONObject(i-1).getString("end_state"),row.getString("start_state"))
        }
    }
    @Test fun production8()=production(8)
    @Test fun production16()=production(16)
    @Test fun production24()=production(24)
    @Test fun production32()=production(32)
    @Test fun productionBadDuration() {
        assertThrows(IllegalArgumentException::class.java){story(seconds=17)}
    }
    @Test fun productionWrongSceneCount() {
        assertThrows(IllegalArgumentException::class.java){SocialShortVideo.validate(story().put("seconds",32))}
    }
    @Test fun productionBadImage() {
        val post=story();post.getJSONArray("scenes").getJSONObject(0).put("image_prompt","")
        assertThrows(IllegalArgumentException::class.java){SocialShortVideo.validate(post)}
    }
    @Test fun productionBadFlow() {
        val post=story();post.getJSONArray("scenes").getJSONObject(1).put("flow_prompt","")
        assertThrows(IllegalArgumentException::class.java){SocialShortVideo.validate(post)}
    }
    @Test fun productionBrokenBoundary() {
        val post=story();post.getJSONArray("scenes").getJSONObject(1).put("start_state","unrelated")
        assertThrows(IllegalArgumentException::class.java){SocialShortVideo.validate(post)}
    }
    @Test fun productionTrace() {
        val b=SocialIntelligence.ShortApiBudget()
        b.stage="ตรวจและซ่อม"; b.used.add(q)
        assertTrue(b.trace().contains("Groq") && b.trace().contains("oss"))
    }
    @Test fun production120()=assertEquals(15,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",120)))
    @Test fun production180()=assertEquals(23,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",180)))
    @Test fun production300()=assertEquals(38,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",300)))
    @Test fun production420()=assertEquals(53,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",420)))
    @Test fun production600()=assertEquals(75,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",600)))
}
