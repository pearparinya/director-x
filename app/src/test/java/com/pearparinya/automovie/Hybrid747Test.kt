package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid747Test {
    // Device excerpts. Unseen fields (intermediate frames, outfit, etc.) are synthetic.
    private val hand="นายเปีย's hand"
    private val floor="dirt floor"
    private val table="wooden table"
    private val crash="jar shatters on the wooden table"
    private val groq="PIA: อุ๊ย! นายเปีย accidentally lets the jar slip and it crashes onto the dirt floor."
    private val router="Nai Pia fumbles the jar onto the dirt floor"
    private fun phone()=JSONObject().apply {
        put("title","ไหใบงาม").put("location","porch").put("outfit","gray polo").put("support","")
        put("caption","ความจริงอยู่ที่เรามอง").put("prop","jar").put("start1","นายเปีย holds the jar")
        listOf(hand,floor,hand,table,table).forEachIndexed { i,s-> put("place$i",s) }
        listOf("อุ๊ย","อ้าว","ว้า","แตก").forEachIndexed { i,s-> put("speech"+(i+1),"PIA: $s") }
        put("beat1","นายเปีย drops the jar on the dirt floor").put("end1","jar on the dirt floor")
        put("beat2","นายเปีย picks up the jar from the dirt floor").put("end2","นายเปีย holds the jar")
        put("beat3","นายเปีย puts the jar on the wooden table").put("end3","jar on the wooden table")
        put("beat4","นายเปีย drops the jar on the wooden table").put("end4",crash)
    }
    private fun revised()=phone().put("beat1",groq)
        .put("beat2","PIA: อ้าว! He quickly grabs the jar from the dirt and lifts it back into his hand.")
        .put("beat3","PIA: ว้า! He carries the jar over and places it gently on the wooden table.")
        .put("beat4","PIA: แตก! The jar cracks open on the table, and นายเปีย gasps, eyes wide in shock.")
    private fun fixed()=phone().put("beat4","The jar cracks open on the table and นายเปีย gasps in shock")
    private fun request(base:JSONObject?=null)=ShortWriterRequest("ตลกหักมุม",16,emptyList(),base,"","")
    private fun data(raw:JSONObject)=ShortRecovery.response(request().expand(raw),null,emptyList(),emptyList(),explicitEnds=true)
    private fun story(raw:JSONObject=phone(),seconds:Int=16):JSONObject {
        val answer=data(raw)
        val post=SocialShortVideo.fromHybrid(seconds,"ตลกหักมุม",answer).put("writerInput",answer)
        return SocialShortVideo.assess(SocialShortVideo.validate(post),emptyList())
    }
    private fun facts(input:JSONObject)=ShortCausal.inspect(input)
    private fun mark(raw:JSONObject,name:String)=story(raw).getJSONObject("quality").getJSONObject("criteria").getInt(name)
    private fun silent()=fixed().apply { for(i in 1..4) put("speech$i","") }
    private fun invalid(raw:JSONObject)=runCatching { data(raw) }.exceptionOrNull() is IllegalArgumentException

    // Opening and payoff
    @Test fun accidentEvidence()=assertTrue(facts(phone()).accident)
    @Test fun slipWithConsequence()=assertTrue(facts(data(revised())).accident)
    @Test fun fumbleWithConsequence()=assertTrue(facts(phone().put("beat1",router)).accident)
    @Test fun disallowNoActor()=assertFalse(facts(phone().put("beat1","drops the jar on the dirt floor")).accident)
    @Test fun disallowNegation()=assertFalse(facts(phone().put("beat1","PIA never drops the jar")).accident)
    @Test fun disallowWrongProp()=assertFalse(facts(phone().put("prop","cup")).accident)
    @Test fun requireInitialPossession()=assertFalse(facts(phone().put("place0","shelf")).accident)
    @Test fun requireConsequence()=assertFalse(facts(phone().put("end1","empty view").put("beat1","PIA drops the jar")).accident)
    @Test fun thaiAccident()=assertTrue(facts(phone().put("prop","ขวด").put("place0","ในมือ").put("start1","นายเปียถือขวด").put("place1","พื้น").put("beat1","นายเปียทำขวดตกพื้น")).accident)
    @Test fun delayedBreak()=assertTrue(facts(fixed()).result)
    @Test fun visibleEndOnly()=assertTrue(facts(fixed().put("beat4","นายเปีย watches the jar and gasps")).result)
    @Test fun noResultFromSound()=assertFalse(facts(fixed().put("beat4","PIA gasps").put("end4","crash sound")).result)
    @Test fun noResultFromSpeech()=assertFalse(facts(fixed().put("beat4","PIA waits").put("end4","jar on table")).result)
    @Test fun requiresPriorCause()=assertFalse(facts(fixed().put("beat1","PIA opens the jar")).result)
    @Test fun differentEndingObject()=assertFalse(facts(fixed().put("beat4","cup shatters").put("end4","cup shatters")).result)

    // Causality
    @Test fun placedThenDropped()=assertTrue(4 in facts(phone()).conflicts)
    @Test fun priorPlacementNotProofOfLift()=assertFalse(facts(phone()).result)
    @Test fun pickupBeforeSecondDrop()=assertTrue(facts(phone().put("beat4","PIA lifts the jar and drops the jar")).conflicts.isEmpty())
    @Test fun impactNotRepeatedFromNewCause()=assertFalse(facts(fixed()).repeated)
    @Test fun sameFloorRepeat()=assertTrue(facts(phone().put("place4",floor)).repeated)
    @Test fun noUnbrokenAfterCrack()=assertTrue(4 in facts(fixed().put("end4","jar is intact")).conflicts)
    @Test fun breakContradictsAction()=assertTrue(4 in facts(phone().put("beat4","jar remains intact")).conflicts)
    @Test fun speechContradiction()=assertTrue(4 in facts(fixed().put("speech4","PIA: ยังไม่แตก")).conflicts)
    @Test fun earlierSpeechAllowed()=assertTrue(facts(fixed().put("speech2","PIA: ยังไม่แตก")).result)
    @Test fun impossibleBlocksAcceptance()=assertFalse(ShortRecovery.passes(story().getJSONObject("quality")))

    // State and transfer
    @Test fun cannotLiftShardsAsWhole()=assertTrue(2 in facts(fixed().put("end1","jar shatters")).conflicts)
    @Test fun noPlacementAfterBreak()=assertTrue(3 in facts(fixed().put("end2","jar breaks apart")).conflicts)
    @Test fun piecesAllowed()=assertFalse(2 in facts(fixed().put("end1","jar shatters").put("beat2","PIA picks up the jar pieces")).conflicts)
    @Test fun brokenBeforeResolution()=assertFalse(facts(fixed().put("end1","jar shatters")).result)
    @Test fun noLedgerInference()=assertFalse(facts(fixed().put("prop","")).result)
    @Test fun nullInput()=assertEquals(ShortCausal.Evidence(),ShortCausal.inspect(null))
    @Test fun unanchoredStart()=assertFalse(facts(fixed().put("start1","PIA stands still")).accident)
    @Test fun handRemains()=assertFalse(facts(fixed().put("place1",hand)).accident)
    @Test fun deniedSlip()=assertTrue(1 in ShortPropMotion.missing(fixed().put("beat1","PIA never lets the jar slip")))
    @Test fun actualSlip()=assertFalse(1 in ShortPropMotion.missing(data(revised())))
    @Test fun routerRetainsProblem() {
        val raw=phone().put("beat1",router).put("beat2","Nai Pia picks up the jar from the dirt floor")
            .put("beat3","Nai Pia lifts the jar to the wooden table")
            .put("beat4","Nai Pia drops the jar on the wooden table and gasps in shock")
        assertFalse(facts(raw).result)
    }
    @Test fun actualFumble()=assertFalse(1 in ShortPropMotion.missing(fixed().put("beat1",router)))
    @Test fun noLiftRecovery()=assertFalse(facts(fixed().put("beat2","PIA points at the jar")).result)
    @Test fun noMovementFromDialogue()=assertTrue(2 in ShortPropMotion.missing(fixed().put("beat2","PIA waits").put("speech2","PIA: หยิบเลย")))
    @Test fun otherContainer()=assertTrue(facts(JSONObject(fixed().toString().replace("jar","bottle"))).result)
    @Test fun lidIsDifferent()=assertFalse(facts(fixed().put("beat1","PIA drops the jar lid")).accident)

    // Synthetic alternatives trade a better visible ending for an unproven transfer.
    private fun anchor()=story(fixed().put("beat4","PIA waits beside the jar").put("end4","jar on table"))
    private fun improved()=story(fixed().put("beat2","PIA examines the bright green jar from the dusty ground").put("end2","PIA holds the jar"))
    private fun choose(a:JSONObject,b:JSONObject)=ShortRevision.next(a,b)
    @Test fun safeCheckpoint()=assertFalse(ShortRecovery.better(improved(),anchor()))
    @Test fun repairBetterStory() { val a=anchor(); val b=improved(); assertSame(a,choose(a,b)) }
    @Test fun rejectWrongDuration() { val a=anchor();assertSame(a,choose(a,improved().put("seconds",32))) }
    @Test fun rejectWrongCast() { val a=anchor();assertSame(a,choose(a,improved().put("cast","other"))) }
    @Test fun rejectWrongEngine() { val a=anchor();assertSame(a,choose(a,improved().put("engine","Kotlin"))) }
    @Test fun rejectBadStructure() { val a=anchor();assertSame(a,choose(a,improved().put("structuralValidation","FAIL"))) }
    @Test fun rejectDuplicate() { val a=anchor();val b=improved();b.getJSONObject("quality").put("maxActionTokenSimilarity",0.6);assertSame(a,choose(a,b)) }
    @Test fun keepEqual() { val a=anchor();assertSame(a,choose(a,anchor())) }
    @Test fun invalidFrame() { val a=anchor();val b=improved();b.getJSONObject("writerInput").put("end1","elsewhere");assertSame(a,choose(a,b)) }
    @Test fun rejectNewLocation() { val a=anchor();val b=improved();b.getJSONObject("writerInput").put("location","river");assertSame(a,choose(a,b)) }

    private fun context():String { val a=anchor();val b=improved();return ShortRevision.context(a,a,b,b) }
    @Test fun bothRoles()=assertTrue(context().let { it.contains("Best checkpoint") && it.contains("Repair source") })
    @Test fun restoreLostContinuity()=assertTrue(context().contains("Restore loss continuity"))
    @Test fun preserveFeeling()=assertTrue(context().contains("Preserve gain emotionalImpact"))
    @Test fun noContextForNewStory()=assertEquals("",ShortRevision.context(null,null,null,null))
    @Test fun sourceActions()=assertTrue(context().contains("PIA waits beside the jar"))
    @Test fun repairHasNextAction()=assertTrue(request(improved()).prompt.contains("bright green jar"))
    @Test fun keepsSharedFrame()=assertTrue(request(improved()).schema.getJSONObject("properties").has("end2"))
    @Test fun planBeforeWriting()=assertTrue(request().prompt.contains("silently plan goal"))
    @Test fun stopMixing()=assertTrue(context().contains("without splicing"))
    @Test fun preservePlot()=assertTrue(request(improved()).prompt.contains("Keep title, plot"))

    @Test fun stripDuplicate()=assertTrue(data(revised()).getString("beat1").startsWith("นายเปีย accidentally"))
    @Test fun preserveOriginalLine()=assertEquals("PIA: แตก",data(revised()).getString("speech4"))
    @Test fun mismatchedSpeech()=assertTrue(invalid(revised().put("speech1","PIA: หยุด")))
    @Test fun mismatchedSpeaker()=assertTrue(invalid(revised().put("speech1","NARRATOR: อุ๊ย")))
    @Test fun speechInFrame()=assertTrue(invalid(phone().put("end1","PIA: สวัสดี")))
    @Test fun voiceInAction()=assertTrue(invalid(phone().put("beat2","He lifts the jar. NARRATOR: จบ")))
    @Test fun soundInAction()=assertTrue(invalid(phone().put("beat4","SFX: crash")))
    @Test fun speechOnly()=assertTrue(invalid(phone().put("beat1","PIA: อุ๊ย!")))
    @Test fun noPartialPrefix()=assertTrue(invalid(phone().put("beat1","PIA: อุ๊ยตาย PIA drops jar")))
    @Test fun normalName()=assertTrue(ShortCausal.visualOnly("PIA carries the jar"))

    @Test fun weakLines()=assertTrue(ShortCausal.weakSpeech(listOf("อุ๊ย","อ้าว","ว้า","แตก")))
    @Test fun shortLineWithContext()=assertFalse(ShortCausal.weakSpeech(listOf("อ้าว","ของแม่!")))
    @Test fun noAutomaticDialogueFull()=assertTrue(mark(phone(),"dialogue")<10)
    @Test fun visualGag()=assertEquals(10,mark(silent(),"dialogue"))
    @Test fun silenceWithoutEnding()=assertTrue(mark(silent().put("beat4","PIA smiles").put("end4","jar on table"),"dialogue")<10)
    @Test fun thaiWordBoundaries()=assertTrue(ShortCausal.thaiWords("เด็กเดินไปตลาดซื้ออาหาร").size>=2)
    @Test fun uniqueWords()=assertEquals(ShortCausal.thaiWords("อาหาร"),ShortCausal.thaiWords("อาหาร อาหาร"))
    @Test fun noLatinInThaiCounts()=assertTrue(ShortCausal.thaiWords("PIA holds the jar").isEmpty())
    @Test fun measuredPayoff()=assertEquals(15,mark(fixed(),"payoff"))
    @Test fun measuredContinuity()=assertEquals(0,mark(phone(),"continuity"))

    private fun budget()=SocialIntelligence.ShortApiBudget()
    @Test fun noInventedTime()=assertFalse(budget().trace().contains(" ms"))
    @Test fun elapsedTime()=assertTrue(budget().apply { responseMs=213 }.trace().contains("213 ms"))
    @Test fun timingIsNotRetry()=assertEquals(0,budget().apply { responseMs=94000 }.retries)
    @Test fun contextNotAdditionalCall()=assertEquals(0,budget().apply { revisionContext=context() }.calls)
    @Test fun timeWithProvider()=assertTrue(budget().apply { used.add(SocialIntelligence.Route(StoryProvider.GEMINI,4,"flash"));responseMs=7 }.trace().contains("Project 4 • flash • 7 ms"))

    private fun scene(i:Int)=story(revised()).getJSONArray("scenes").getJSONObject(i)
    @Test fun firstImageClean()=assertFalse(scene(0).getString("image_prompt").contains("อุ๊ย"))
    @Test fun finalImageBeforeCrash()=assertFalse(scene(1).getString("image_prompt").contains("cracks open"))
    @Test fun actionNoSpeechTokens()=assertFalse(scene(1).getString("action").contains("PIA:"))
    @Test fun flowContainsDamage()=assertTrue(scene(1).getString("flow_prompt").contains(crash))
    @Test fun identitySurvives()=assertTrue(scene(1).getString("image_prompt").contains("original attached MASTER"))

    private fun palette(n:Int)=MenuChoiceStyle.palette("⚙️ ตั้งค่าและจัดการ AI","AI",n)
    @Test fun cyan()=assertEquals(0,palette(0))
    @Test fun amber()=assertEquals(1,palette(1))
    @Test fun violetAndOrdinaryAi() { assertEquals(2,palette(2));assertEquals(2,MenuChoiceStyle.palette("other","AI",4)) }
    @Test fun rose()=assertEquals(3,palette(3))
    @Test fun tealAndOtherEdit() { assertEquals(4,palette(4));assertEquals(1,MenuChoiceStyle.palette("other","แก้ไข",0)) }

    @Test fun keepCheckpointImmutable() { val a=anchor();val s=a.toString(); choose(a,improved());assertEquals(s,a.toString()) }
    @Test fun keepRepairImmutable() { val b=improved();val s=b.toString(); choose(anchor(),b);assertEquals(s,b.toString()) }
    @Test fun serializedSelection() { val a=anchor();val b=JSONObject(improved().toString());assertSame(b,choose(a,b)) }
    @Test fun noLegacyReplacement() { val a=anchor();a.remove("writerInput");assertSame(a,choose(a,improved())) }
    @Test fun noMutationFromCleaning() { val raw=revised();data(raw);assertEquals(groq,raw.getString("beat1")) }
}
