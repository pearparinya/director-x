package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Distinct scripted fixtures; no live provider or rendered media is claimed. */
class ShortBatchProductionTest {
    private fun exercise(topic:String, actions:List<String>) {
        val source=JSONObject().put("title",topic).put("caption","เรื่องสั้น")
            .put("location","village courtyard").put("outfit","navy polo").put("support","")
        ShortTransitions.ledger.forEach { source.put(it,"") }
        for(i in 1..4) {
            source.put("start$i","PIA at the village courtyard, frame $i")
            source.put("end$i","PIA at the village courtyard, frame "+(i+1))
            source.put("beat$i",actions[i-1]).put("speech$i",if(i==2) "PIA: ดูสิ" else "")
        }
        val request=ShortWriterRequest(topic,16,emptyList(),null,"","",structuredWire=true)
        val raw=JSONObject().apply {
            request.schema.getJSONObject("properties").keys().forEach { key ->
                put(key,if(key==ShortStructuredEvidence.key) "" else source.getString(key))
            }
        }
        val input=ShortRecovery.response(request.expand(raw),null,emptyList(),emptyList(),explicitEnds=true)
        val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(16,topic,input).put("writerInput",input),emptyList())
        SocialShortVideo.validate(post)
        println("BATCH_QUALITY "+topic+" "+post.getJSONObject("quality").toString())
        assertEquals(2,post.getJSONArray("scenes").length())
        val scenes=post.getJSONArray("scenes")
        for(i in 0 until scenes.length()) {
            val scene=scenes.getJSONObject(i)
            assertTrue(scene.getString("image_prompt").contains(scene.getString("start_state")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("action")))
            assertTrue(scene.getString("flow_prompt").contains(scene.getString("end_state")))
            ShortAudioDirector.validate(scene.getJSONArray("audio_timeline"))
        }
        assertEquals(scenes.getJSONObject(0).getString("end_state"),scenes.getJSONObject(1).getString("start_state"))
        assertFalse(ShortRecovery.passes(SocialShortVideo.quality(post,listOf(post))))
    }
    @Test fun story1()=exercise("ตลกขบขัน",listOf("PIA notices rain falling through the porch roof","PIA slides a chair away from the drip","PIA sits beneath a second leak","PIA laughs as rain drips onto his shoulder"))
    @Test fun story2()=exercise("สะท้อนสังคม",listOf("PIA notices litter along the village path","PIA gathers the loose paper into a sack","PIA carries the sack to a waste bin","PIA empties the sack into the bin and smiles"))
    @Test fun story3()=exercise("อบอุ่นหัวใจ",listOf("PIA notices a wilted plant beside the porch","PIA pours water onto the dry soil","PIA moves the plant into the shade","PIA smiles at the watered plant"))
    @Test fun story4()=exercise("ปริศนา",listOf("PIA notices footprints beside a curtain","PIA follows the footprints across the room","PIA pulls the curtain aside","PIA discovers a muddy shoe and gasps"))
    @Test fun story5()=exercise("ข้อคิด",listOf("PIA notices a tangled rope beside a bench","PIA examines the tight knot","PIA loosens the knot with his fingers","PIA stretches the straight rope and smiles"))
    @Test fun story6()=exercise("ชีวิตประจำวัน",listOf("PIA notices dust on the wooden table","PIA dampens a cleaning cloth","PIA wipes the dusty surface","PIA smiles at the clean table"))
    @Test fun story7()=exercise("ความรู้",listOf("PIA notices a shadow beside a sundial","PIA marks the shadow position with chalk","PIA watches the sunlight move","PIA points to the changed shadow position"))
    @Test fun story8()=exercise("ผจญภัย",listOf("PIA notices a fallen branch blocking the path","PIA examines the narrow gap beside it","PIA steps carefully around the branch","PIA reaches the clear path and smiles"))
    @Test fun story9()=exercise("หักมุม",listOf("PIA notices a rattling empty tin","PIA tilts the tin toward his ear","PIA turns the tin upside down","PIA gasps as a small stone falls out"))
    @Test fun story10()=exercise("กำลังใจ",listOf("PIA notices scattered pages on the porch","PIA gathers the pages into a stack","PIA aligns the edges on the desk","PIA closes the completed notebook and smiles"))
}
