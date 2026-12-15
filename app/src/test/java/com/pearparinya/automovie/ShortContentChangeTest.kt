package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** User-reported actions, final frames and dialogue. The other frames, ledger,
 * title and evidence are reconstructed, not captured responses or live runs. */
class ShortContentChangeTest {
    private val refill="PIA refills the bucket from the well, then places it back on the ground."
    private val spill="PIA pours water into the bucket from the well, spilling it completely onto the ground."
    private fun draft(round:Int=2):JSONObject {
        val x=JSONObject().put("title","น้ำจากบ่อ").put("caption","เกือบได้แล้ว")
            .put("location","courtyard by a well").put("outfit","navy shirt").put("support","")
            .put("prop","bucket")
        val frames=listOf("PIA stands beside an empty bucket on the ground",
            "PIA faces the empty bucket on the ground as a dog approaches",
            "The dog holds the empty bucket in its mouth",
            "PIA holds the empty bucket beside the well",
            when(round) { 1->"bucket on well, PIA smiles."; 2->"full bucket on ground, PIA smiles."; else->"empty bucket on ground, PIA smiles." })
        val places=listOf("ground","ground","dog","PIA",if(round==1) "well" else "ground")
        val actions=listOf(if(round==1) "PIA notices the empty bucket on the ground." else
            "PIA notices the empty bucket on the ground, intending to fetch water.",
            "dog snatches the bucket from the ground.",
            if(round==1) "PIA grabs the bucket from dog." else "PIA grabs the bucket from dog, checking its condition.",
            when(round) { 1->"PIA places the bucket on the well."; 2->refill; else->spill })
        x.put("place0",places[0])
        for(i in 1..4) x.put("start$i",frames[i-1]).put("end$i",frames[i]).put("beat$i",actions[i-1])
            .put("place$i",places[i]).put("speech$i",when(i) {
                3->"PIA: หยิบคืนแล้ว"
                4->if(round==3) "PIA: เรียบร้อย" else "PIA: ขอบคุณครับ"
                else->""
            })
        return x
    }
    private fun runCase(x:JSONObject,id:String,expected:Boolean,base:JSONObject?=null):JSONObject {
        val proof=JSONObject().put("entity",x.getString("prop")).put("obstacleBeat",2).put("responseBeat",3)
            .put("resultBeat",4).put("obstacle",x.getString("beat2")).put("response",x.getString("beat3"))
            .put("outcome",x.getString("beat4")).put("before",x.getString("end2")).put("after",x.getString("end4"))
        x.put(ShortStructuredEvidence.key,proof.toString())
        val req=ShortWriterRequest("ชีวิตและชุมชน",16,emptyList(),base,"","",true)
        val raw=JSONObject().apply { req.schema.getJSONObject("properties").keys().forEach { put(it,x.getString(it)) } }
        val input=ShortRecovery.response(req.expand(raw),base,emptyList(),emptyList(),explicitEnds=true)
        if(id=="other") {
            // A claim about the tracked vessel quoting only another object is stale.
            assertNull(ShortStructuredEvidence.parse(input))
            assertFalse(input.has(ShortStructuredEvidence.key))
        } else assertNotNull(ShortStructuredEvidence.parse(input))
        val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(16,"ชีวิตและชุมชน",input).put("writerInput",input),emptyList())
        SocialShortVideo.validate(post)
        for(i in 0..1) {
            val scene=post.getJSONArray("scenes").getJSONObject(i)
            ShortAudioDirector.validate(scene.getJSONArray("audio_timeline"))
            assertTrue(scene.getString("image_prompt").contains(scene.getString("start_state")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("action")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("end_state")))
        }
        val q=post.getJSONObject("quality")
        println("CONTENT "+id+"/"+(if(expected) "valid" else "invalid")+" "+q)
        assertEquals(id+" "+q,expected,ShortRecovery.passes(q))
        return post
    }
    @Test fun replayAndRollback() {
        val first=runCase(draft(1),"round1",false)
        val second=runCase(draft(2),"round2",true,first)
        val third=runCase(draft(3),"round3",false,first)
        val q=second.getJSONObject("quality").getJSONObject("criteria")
        assertEquals(15,q.getInt("payoff"))
        assertEquals(5,q.getInt("continuity"))
        assertTrue(ShortRecovery.better(second,first))
        assertFalse(ShortRecovery.better(third,second))
        val issues=third.getJSONObject("quality").getJSONArray("semanticIssues")
        val codes=(0 until issues.length()).map { issues.getJSONObject(it).getString("code") }
        assertTrue(codes.containsAll(listOf("UNSHOWN_PROP_RELEASE","DIALOGUE_OUTCOME_CONFLICT")))
        assertEquals("well",first.getJSONObject("writerInput").getString("place4"))
        assertEquals("ground",second.getJSONObject("writerInput").getString("place4"))
    }
    @Test fun differentMaterialAndObject() {
        val x=draft()
        x.keys().asSequence().toList().forEach { k-> x.put(k,x.getString(k).replace("bucket","pitcher").replace("well","tap").replace("water","juice")) }
        x.put("beat4","PIA fills the pitcher with juice and sets the pitcher on the ground.")
        runCase(x,"pitcher",true)
    }
    @Test fun remainsHeld() {
        runCase(draft().put("beat4","PIA fills the bucket with water.").put("place4","PIA")
            .put("end4","PIA holds the full bucket and smiles."),"held",true)
    }
    @Test fun failedFetchWithVisibleCause() {
        val frame="PIA holds the empty bucket and sees a crack beside the handle"
        runCase(draft().put("end3",frame).put("start4",frame).put("place4","PIA")
            .put("beat3","PIA grabs the bucket from dog and sees a crack.")
            .put("beat4","PIA fills the bucket with water, but water spills through the crack. PIA gasps.")
            .put("end4","PIA holds the empty bucket. Spilled water pools below. PIA sighs.")
            .put("speech4","PIA: รั่วหมดเลย"),"leak",true)
    }
    @Test fun wrongDestination() { runCase(draft().put("place4","shelf"),"destination",false) }
    @Test fun noFinalWater() { runCase(draft().put("end4","empty bucket on ground, PIA smiles."),"empty",false) }
    @Test fun wrongSubstance() { runCase(draft().put("beat4","PIA fills the bucket with sand and places the bucket on the ground."),"material",false) }
    @Test fun differentVessel() { runCase(draft().put("beat4",refill.replace("bucket","cup")),"other",false) }
    @Test fun inventedFill() { runCase(draft().put("beat4","PIA places the bucket on the ground."),"invented",false) }
    @Test fun brokenMiddle() { runCase(draft().put("beat3","PIA looks at the bucket beside the well."),"broken",false) }
    @Test fun attemptedFill() { runCase(draft().put("beat4","PIA imagines he refills the bucket, then places it back on the ground."),"imagined",false) }
    @Test fun ambiguousPronoun() { runCase(draft().put("beat4","PIA fills the bucket and grabs a towel, then places it on the ground."),"ambiguous",false) }
    @Test fun unrelatedGoal() { runCase(draft().put("beat1","PIA notices the empty bucket and wants to wash the dog."),"goal",false) }
    @Test fun conflictingFinalContents()=assertFalse(ShortContentChange.resolved(draft().put("end4","bucket full of sand on ground, PIA smiles.")))
    @Test fun contradictoryVesselWithNamedEvidence() {
        runCase(draft().put("beat4","PIA fills the cup with water and sets the bucket on the ground."),"wrongTarget",false)
    }
    @Test fun noTransferOnSpill()=assertTrue(4 in ShortPropMotion.missing(draft(3)))
    @Test fun wrongFrame()=assertFalse(ShortContentChange.placement(draft().put("end4","full bucket on shelf"),4))
    @Test fun negatedMove()=assertFalse(ShortContentChange.placement(draft().put("beat4",refill.replace("then","but never")),4))
    @Test fun unrelatedActor()=assertFalse(ShortContentChange.placement(draft().put("beat4",refill.replace("then","then a child")),4))
}
