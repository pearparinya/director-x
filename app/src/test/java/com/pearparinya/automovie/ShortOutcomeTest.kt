package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Synthetic pairs. Last three topics reconstruct failure classes from phone
 * scores only. No live API, device transcripts or rendered media. */
class ShortOutcomeTest {
    private data class Case(val topic:String,val entity:String,val place:String,val goal:String,
        val initial:String,val problem:String,val intervention:String,val trigger:String,
        val result:String,val reaction:String,val line:String)
    private val cases=listOf(
        Case("ชีวิตประจำวัน","gate","entrance","enter the garden","closed","rust jams the latch","presses the latch down","latch down","open","smiles","ขอเข้าไปหน่อย"),
        Case("เตือนภัย","tent","campsite","keep his shelter dry","dry","rain strains the seam","pulls the seam apart","seam apart","wet","gasps","ฝนมาแล้ว"),
        Case("ตลกขบขัน","bell","counter","keep the shop quiet","silent","a spring strains the clapper","pins the clapper sideways","clapper sideways","ringing","laughs","เบา ๆ นะ"),
        Case("ครอบครัว","portrait","wall","see his father again","hidden","a curtain covers the frame","draws the curtain aside","curtain aside","visible","smiles through tears","คิดถึงพ่อ"),
        Case("ปริศนา","message","desk","read the secret note","hidden","wax obscures the ink","rubs the wax away","wax away","visible","gasps","เขาเขียนอะไร"),
        Case("ผจญภัย","wheel","axle","restart the mill","stuck","a wedge jams the spokes","knocks the wedge free","wedge free","spinning","grins","ลองอีกที"),
        Case("ประชดชีวิต","sign","post","keep the notice upright","upright","wind strains the clamp","twists the clamp loose","clamp loose","tilted","sighs","ต้องตั้งให้ตรง"),
        Case("สุขปนเศร้า","kite","tree","save his childhood kite","intact","a twig catches the fabric","bends the twig backwards","twig backwards","torn","sighs as the tail comes free","ของชิ้นสุดท้าย"),
        Case("ความรู้","globe","stand","light the exhibit","dark","dust blocks the sensor","brushes the sensor clean","sensor clean","glowing","grins","ลองปัดดู"),
        Case("ความล้มเหลว","basin","sink","save the last water","full","a gap surrounds the plug","nudges the plug upwards","plug upwards","empty","gasps","น้ำจะหมดแล้ว"),
        Case("กล้วย","banana","tray","keep the fruit whole","whole","pressure strains the peel","bends the peel backwards","peel backwards","split","sighs","เบามือนะ"),
        Case("มะม่วง","mango","basket","find the missing fruit","hidden","a cloth covers the basket","folds the cloth back","cloth back","visible","smiles","อยู่ไหนนะ"),
        Case("ตะเกียง","lantern","shelf","light the room","unlit","a loose contact blocks the circuit","presses the contact down","contact down","lit","smiles","มืดจังเลย")
    )
    private fun runCase(d:Case,fault:String):JSONObject {
        val e=d.entity
        val initial="the $e is "+d.initial
        val result="the $e is "+d.result
        val place=d.place
        val actions=listOf("PIA notices $initial and wants to "+d.goal,
            "PIA sees $initial as "+d.problem,
            when(fault) {
                "passive" -> "PIA watches the $e with the "+d.trigger
                "negated" -> "PIA never "+d.intervention+" beside the $e"
                else -> "PIA "+d.intervention+" on the $e"
            },
            when(fault) {
                "reaction" -> "PIA laughs beside the $e"
                "unrelated" -> "PIA closes the window beside the $e and smiles"
                "invented" -> "Under a sudden spell, $result. PIA gasps"
                else -> "With the "+d.trigger+", $result. PIA "+d.reaction
            })
        val frames=listOf("PIA stands beside the $e at the $place",
            "PIA faces the $place where $initial",
            "PIA leans closer, $initial at the $place, "+d.problem,
            "PIA holds the "+d.trigger+", $initial at the $place",
            if(fault in setOf("reaction","unrelated","contradiction")) "PIA smiles, $initial at the $place"
            else "At the $place, $result. PIA "+d.reaction)
        val draft=JSONObject().put("title",d.topic).put("caption",d.line).put("prop",e)
            .put("location","village courtyard").put("outfit","navy shirt").put("support","")
        for(i in 0..4) {
            val secondary=if(fault=="jump" && i>=2) "A pouch is in PIA's hand" else "A pouch is on the bench"
            draft.put("place$i",if(fault=="ledger" && i>=3) "floor" else place)
            draft.put(if(i==0) "start1" else "end$i",frames[i]+". "+secondary)
            if(i>0) draft.put("beat$i",actions[i-1]).put("speech$i",if(i==1) "PIA: "+d.line else "")
        }
        val proof=JSONObject().put("entity",e).put("obstacleBeat",2).put("responseBeat",3).put("resultBeat",4)
            .put("obstacle",actions[1]).put("response",actions[2]).put("outcome",actions[3])
            .put("before",frames[2]).put("after",frames[4])
        draft.put(ShortStructuredEvidence.key,proof.toString())
        val req=ShortWriterRequest(d.topic,16,emptyList(),null,"","",true)
        val input=ShortRecovery.response(req.expand(draft),null,emptyList(),emptyList(),explicitEnds=true)
        assertNotNull(ShortStructuredEvidence.parse(input))
        val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(16,d.topic,input).put("writerInput",input),emptyList())
        SocialShortVideo.validate(post)
        val scenes=post.getJSONArray("scenes")
        for(i in 0 until scenes.length()) {
            val scene=scenes.getJSONObject(i)
            ShortAudioDirector.validate(scene.getJSONArray("audio_timeline"))
            assertTrue(scene.getString("image_prompt").contains(scene.getString("start_state")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("end_state")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("action")))
        }
        val q=post.getJSONObject("quality")
        if(fault=="jump") {
            val fields=ShortRecovery.editable(post,structuredWire=true)
            assertTrue(fields.containsAll(setOf("beat1","beat2","beat3","end2","start3","speech2","place2")))
        }
        println("MATRIX "+d.topic+"/"+fault+" "+q)
        assertEquals(d.topic+"/"+fault+" "+q,fault=="valid",ShortRecovery.passes(q))
        if(fault=="valid") assertEquals(15,q.getJSONObject("criteria").getInt("payoff"))
        else assertTrue(q.getInt("criticalSemanticErrors")>0 || q.getJSONObject("criteria").getInt("continuity")==0)
        if(fault=="reaction") {
            val retry=ShortWriterRequest(d.topic,16,emptyList(),post,"retry","",true)
            val fields=retry.schema.getJSONObject("properties")
            assertTrue(fields.has("beat1") && fields.has("end2") && fields.has("speech3"))
            assertFalse(fields.has("title") || fields.has("prop") || fields.has("start3"))
            val frozen=input.toString()
            val patch=JSONObject().apply { fields.keys().forEach { put(it,input.getString(it)) } }
            patch.put("end2","changed shared state")
            val expanded=retry.expand(patch)
            assertEquals(expanded.getString("end2"),expanded.getString("start3"))
            assertNull(ShortStructuredEvidence.parse(expanded))
            assertEquals(frozen,input.toString())
        }
        return post
    }
    @Test fun valid0() { runCase(cases[0],"valid") }
    @Test fun reaction0() { runCase(cases[0],"reaction") }
    @Test fun valid1() { runCase(cases[1],"valid") }
    @Test fun negated1() { runCase(cases[1],"negated") }
    @Test fun valid2() { runCase(cases[2],"valid") }
    @Test fun unrelated2() { runCase(cases[2],"unrelated") }
    @Test fun valid3() { runCase(cases[3],"valid") }
    @Test fun invented3() { runCase(cases[3],"invented") }
    @Test fun valid4() { runCase(cases[4],"valid") }
    @Test fun passive4() { runCase(cases[4],"passive") }
    @Test fun valid5() { runCase(cases[5],"valid") }
    @Test fun contradiction5() { runCase(cases[5],"contradiction") }
    @Test fun valid6() { runCase(cases[6],"valid") }
    @Test fun jump6() { runCase(cases[6],"jump") }
    @Test fun valid7() { runCase(cases[7],"valid") }
    @Test fun reaction7() { runCase(cases[7],"reaction") }
    @Test fun valid8() { runCase(cases[8],"valid") }
    @Test fun passive8() { runCase(cases[8],"passive") }
    @Test fun valid9() { runCase(cases[9],"valid") }
    @Test fun invented9() { runCase(cases[9],"invented") }
    @Test fun valid10() { runCase(cases[10],"valid") }
    @Test fun reaction10() { runCase(cases[10],"reaction") }
    @Test fun valid11() { runCase(cases[11],"valid") }
    @Test fun ledger11() { runCase(cases[11],"ledger") }
    @Test fun valid12() { runCase(cases[12],"valid") }
    @Test fun contradiction12() { runCase(cases[12],"contradiction") }
}
