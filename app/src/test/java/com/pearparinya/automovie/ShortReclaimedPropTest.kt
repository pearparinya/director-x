package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The four reported actions are verbatim. Frames, speech, unreported ledger entries,
 * evidence and alternative plots are synthetic. No network calls or device scores. */
class ShortReclaimedPropTest {
    private val phoneOpening="PIA notices the mango tree missing fruit"
    private val phoneTake="PIA watches the stray dog snatch a mango from the basket"
    private val phoneDrop="PIA pulls a rope, the dog lets go and the mango falls to the ground"
    private val phoneEnd="PIA picks up the mango from the ground and smiles"
    private fun draft(p:String="mango",actor:String="dog",source:String="basket"):JSONObject {
        val x=JSONObject().put("title","ของชิ้นสุดท้าย").put("caption","เกือบไปแล้ว")
            .put("location","garden").put("outfit","blue shirt").put("support","").put("prop",p)
        val places=listOf(source,source,actor,"ground","PIA")
        val frames=listOf("PIA stands by the $p in the $source with a rope in his left hand",
            "PIA faces the $actor near the $p in the $source, still holding the rope",
            "The $actor holds the $p in its mouth. PIA grips the rope",
            "The $p is on the ground. The $actor backs away as PIA holds the rope",
            "PIA holds the $p in his right hand and the rope in his left")
        val actions=listOf("PIA notices the $actor approaching and wants to protect the $p in the $source",
            "PIA watches the stray $actor snatch a $p from the $source",
            "PIA pulls a rope, the $actor lets go and the $p falls to the ground",
            "PIA picks up the $p from the ground and smiles")
        for(i in 0..4) {
            x.put("place$i",places[i])
            if(i>0) x.put("beat$i",actions[i-1]).put("speech$i",if(i==1) "PIA: ระวังของตก" else "")
                .put("start$i",frames[i-1]).put("end$i",frames[i])
        }
        return x
    }
    private fun replay(x:JSONObject,case:String):JSONObject {
        val evidence=JSONObject().put("entity",x.getString("prop")).put("obstacleBeat",2)
            .put("responseBeat",3).put("resultBeat",4).put("obstacle",x.getString("beat2"))
            .put("response",x.getString("beat3")).put("outcome",x.getString("beat4"))
            .put("before",x.getString("end2")).put("after",x.getString("end4"))
        x.put(ShortStructuredEvidence.key,evidence.toString())
        val req=ShortWriterRequest("ชีวิตและชุมชน",16,emptyList(),null,"","",true)
        val input=ShortRecovery.response(req.expand(x),null,emptyList(),emptyList(),explicitEnds=true)
        val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(16,"ชีวิตและชุมชน",input).put("writerInput",input),emptyList())
        SocialShortVideo.validate(post)
        for(i in 0..1) {
            val scene=post.getJSONArray("scenes").getJSONObject(i)
            ShortAudioDirector.validate(scene.getJSONArray("audio_timeline"))
            assertTrue(scene.getString("image_prompt").contains(input.getString("start"+(2*i+1))))
            assertTrue(scene.getString("flow_prompt").contains(input.getString("end"+(2*i+2))))
        }
        println("REPLAY "+case+" "+post.getJSONObject("quality"))
        return post
    }
    private fun original()=draft().put("beat1",phoneOpening)
        .put("beat2","PIA sees a stray dog chewing the mangoes")
        .put("beat3","PIA grabs a rope and pulls the dog away from the tree")
        .put("beat4","PIA picks up the mango and smiles")
    @Test fun roundOne() {
        val x=original()
        assertEquals(setOf(2,3),ShortPropMotion.missing(x))
        val q=replay(x,"round1").getJSONObject("quality")
        assertFalse(ShortRecovery.passes(q))
        assertEquals(0,q.getJSONObject("criteria").getInt("continuity"))
    }
    @Test fun roundTwo() {
        val x=original().put("place3","dog").put("end3","The dog holds the mango").put("start4","The dog holds the mango")
            .put("beat4","The dog, startled, drops the mango. PIA picks it up and smiles.")
        assertTrue(2 in ShortPropMotion.missing(x))
        assertFalse(ShortRecovery.passes(replay(x,"round2").getJSONObject("quality")))
    }
    @Test fun roundThreeSeparatesCustodyFromWrongSetup() {
        val x=draft().put("beat1",phoneOpening)
        assertEquals(phoneTake,x.getString("beat2"))
        assertEquals(phoneDrop,x.getString("beat3"))
        assertEquals(phoneEnd,x.getString("beat4"))
        assertTrue(ShortPropMotion.missing(x).isEmpty())
        val post=replay(x,"round3")
        val q=post.getJSONObject("quality")
        assertEquals(5,q.getJSONObject("criteria").getInt("continuity"))
        assertEquals(7,q.getJSONObject("criteria").getInt("payoff"))
        assertFalse(ShortRecovery.passes(q))
        val req=ShortWriterRequest("ชีวิตและชุมชน",16,emptyList(),post,"","",true)
        assertTrue(req.prompt.contains("Repair beat1 first"))
        val fields=req.schema.getJSONObject("properties")
        assertTrue(fields.has("beat1") && fields.has("end1") && fields.has("speech1"))
        val fixed=replay(draft(),"fixed")
        val input=fixed.getJSONObject("writerInput")
        val raw=JSONObject().apply { fields.keys().forEach { put(it,input.getString(it)) } }
        val answer=ShortRecovery.response(req.expand(raw),post,emptyList(),emptyList(),explicitEnds=true)
        assertEquals(input.getString("beat1"),answer.getString("beat1"))
        assertEquals(phoneOpening,post.getJSONObject("writerInput").getString("beat1"))
        assertTrue(ShortRecovery.better(fixed,post))
        assertFalse(ShortRecovery.better(post,fixed))
    }
    private fun accept(x:JSONObject,name:String) {
        val q=replay(x,name).getJSONObject("quality")
        assertEquals(15,q.getJSONObject("criteria").getInt("payoff"))
        assertTrue(q.toString(),ShortRecovery.passes(q))
    }
    @Test fun recoveredFruit()=accept(draft(),"fruit")
    @Test fun differentObjectAndActor()=accept(draft("scarf","cat","box"),"scarf")
    @Test fun differentSource()=accept(draft("toy","puppy","bag"),"toy")
    @Test fun wrongHolder()=assertTrue(2 in ShortPropMotion.missing(draft().put("place2","cat")))
    @Test fun wrongSource()=assertTrue(2 in ShortPropMotion.missing(draft().put("place1","shelf")))
    @Test fun wrongObject()=assertTrue(2 in ShortPropMotion.missing(draft().put("beat2",phoneTake.replace("mango","rope"))))
    @Test fun hypothetical()=assertTrue(2 in ShortPropMotion.missing(draft().put("beat2","PIA imagines the dog snatch a mango from the basket")))
    @Test fun noRelease()=assertFalse(ShortReclaimedProp.resolved(draft().put("beat3","PIA pulls the rope")))
    @Test fun noFinalPossession()=assertFalse(ShortReclaimedProp.resolved(draft().put("end4","PIA smiles beside the mango")))
    @Test fun differentLanding()=assertFalse(ShortReclaimedProp.resolved(draft().put("beat3",phoneDrop.replace("ground","bench"))))
    @Test fun unrelatedGoal()=assertFalse(ShortReclaimedProp.resolved(draft().put("beat1","PIA notices a mango in the basket and wants to fix the fence")))
}
