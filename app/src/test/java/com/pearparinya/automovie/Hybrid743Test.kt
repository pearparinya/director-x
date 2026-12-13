package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid743Test {
    // Synthetic, not a transcription of the user's API payload.
    private fun jar(action:String="PIA points at the fermented fish jar and smiles.")=JSONObject().apply {
        put("title","ไหปลาร้าพารวย").put("location","market").put("outfit","blue shirt").put("support","").put("caption","ไหนี้มีอะไร")
        put("prop","fermented fish jar")
        for(i in 0..4) put("place$i",if(i<4) "table" else "PIA")
        for(i in 1..4) {
            put("start$i","The fermented fish jar is on the table.")
            put("end$i",if(i<4) getString("start$i") else "PIA holds the fermented fish jar.")
            put("speech$i","PIA: อ้าว!")
        }
        put("beat1","PIA notices a surprising price on the market sign.")
        put("beat2","PIA checks his wallet.")
        put("beat3","PIA counts the last coins in his palm.")
        put("beat4",action)
    }
    private fun blocked(input:JSONObject)=4 in ShortTransitions.missingMoves(input)
    private fun post(input:JSONObject,seconds:Int=16)=SocialShortVideo.assess(
        SocialShortVideo.fromHybrid(seconds,"ตลกขบขัน",input).put("writerInput",input),emptyList())
    @Test fun direct()=assertFalse(blocked(jar("PIA lifts the fermented fish jar.")))
    @Test fun anchoredShortName()=assertFalse(blocked(jar("PIA picks up the jar.")))
    @Test fun isolatedReference()=assertFalse(blocked(jar("PIA picks it up.")))
    @Test fun unknownPronoun()=assertTrue(blocked(jar("PIA lifts it.").put("start4","A cup and a jar are on a table.")))
    @Test fun competingJars()=assertTrue(blocked(jar("PIA lifts the jar.").put("start4","The fermented fish jar and a tea jar are here.")))
    @Test fun missingAnchor()=assertTrue(blocked(jar("PIA lifts the jar.").put("start4","A coin on a table.")))
    @Test fun notTheLid()=assertTrue(blocked(jar("PIA lifts the jar lid.")))
    @Test fun notAnotherObject()=assertTrue(blocked(jar("PIA takes the coin beside the fermented fish jar.")))
    @Test fun staticMention()=assertTrue(blocked(jar()))
    @Test fun negation()=assertTrue(blocked(jar("PIA does not pick up the fermented fish jar.")))
    @Test fun attempt()=assertTrue(blocked(jar("PIA tries to lift the jar.")))
    @Test fun noActor()=assertTrue(blocked(jar("Lifts the jar.")))
    @Test fun selfMotion()=assertFalse(blocked(jar("The jar rolls into PIA's hands.")))
    @Test fun unchanged()=assertFalse(blocked(jar().put("place4"," Table.")))
    @Test fun thaiTransfer()=assertFalse(blocked(jar("นายเปียหยิบไหปลาร้า").put("prop","ไหปลาร้า")))
    @Test fun thaiDenied()=assertTrue(blocked(jar("นายเปียไม่ได้หยิบไหปลาร้า").put("prop","ไหปลาร้า")))
    @Test fun noLabelOnlyRepair() {
        val source=jar()
        val merged=ShortRecovery.response(jar().put("place4","table"),post(source),emptyList(),emptyList(),explicitEnds=true)
        assertTrue(blocked(merged))
        assertEquals("PIA",source.getString("place4"))
    }
    @Test fun noUnsupportedIncomingLabel() {
        val source=jar()
        val answer=jar().put("place3","PIA")
        ShortPropMotion.protect(source,answer)
        assertEquals("table",answer.getString("place3"))
    }
    @Test fun incomingRepair() {
        val source=jar().put("place3","floor")
        val answer=jar("PIA lifts the jar.")
        ShortPropMotion.protect(source,answer)
        assertEquals("table",answer.getString("place3"))
        assertTrue(ShortTransitions.missingMoves(answer).isEmpty())
    }
    @Test fun noRewriteWhenOldLocationStillVisible() {
        val source=jar().put("place3","floor").put("end3","The fermented fish jar falls from the table to the floor.")
        source.put("start4",source.getString("end3"))
        val answer=JSONObject(source.toString()).put("place3","table")
        ShortPropMotion.protect(source,answer)
        assertEquals("floor",answer.getString("place3"))
    }
    @Test fun repairContext() {
        val base=post(jar())
        val scope=ShortRecovery.editable(base,true)
        assertTrue(scope.containsAll(listOf("beat3","place3","beat4","place4")))
        assertFalse(scope.contains("title") || scope.contains("prop"))
        assertTrue(ShortRecovery.prompt(base,true).contains("table → PIA"))
    }
    @Test fun headerEvidence() {
        val q=post(jar()).getJSONObject("quality")
        val result=ShortReviewText.decision(q)
        for(item in listOf("0/5","5/5","table → PIA","จังหวะ 4","PIA points")) assertTrue(result.contains(item))
    }
    @Test fun gateAt87And95() {
        val q=post(jar()).getJSONObject("quality")
        for(n in listOf(87,95)) assertFalse(ShortRecovery.passes(q.put("score",n).put("targetMet",true)))
    }
    @Test fun recheckAllDurations() {
        for(seconds in listOf(8,16,24,32)) {
            val before=post(jar(),seconds)
            val fixed=ShortRecovery.response(jar("PIA returns the jar to his hands and smiles."),before,emptyList(),emptyList(),explicitEnds=true)
            val after=post(fixed,seconds)
            assertEquals(5,after.getJSONObject("quality").getJSONObject("criteria").getInt("continuity"))
            assertEquals(0,before.getJSONObject("quality").getJSONObject("criteria").getInt("continuity"))
            assertTrue(after.getJSONArray("scenes").getJSONObject(seconds/8-1).getString("flow_prompt").contains("PIA returns the jar"))
        }
    }
}
