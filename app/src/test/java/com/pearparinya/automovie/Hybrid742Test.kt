package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid742Test {
    // Screen transcript, with synthetic intermediate states not visible in the two images.
    private fun phone()=JSONObject().apply {
        put("title","หมากับกางเกง");put("location","canal bank");put("outfit","blue shirt")
        put("caption","กางเกงหายไปไหน");put("support","A small brown stray dog")
        put("start1","นายเปีย stands holding a washing bucket by the canal bank with dry shorts placed on a rock.")
        put("beat1","นายเปีย drops his bucket in shock.")
        put("start2","The bucket is on the ground. Shorts are on the rock.")
        put("beat2","นายเปีย points at a brown stray dog trotting away.")
        put("start3","นายเปีย walks toward a stray dog wearing the shorts around its head.")
        put("beat3","นายเปีย chases the dog waving his arms.")
        put("start4","The dog stops, shorts around its head.")
        put("beat4","นายเปีย smiles and shakes his head.")
        put("speech1","PIA: อ้าว!");put("speech2","PIA: เฮ้ย!")
        put("speech3","PIA: หยุดนะ!");put("speech4","PIA: ฮ่าๆๆ")
    }
    // Synthetic repair, never a claim about what a live provider returned.
    private fun fixed()=phone().apply {
        put("beat2","The dog grabs the shorts from the rock and shakes them over its head.")
        put("beat4","นายเปีย returns the shorts to the rock and smiles.")
        for(i in 1..3) put("end$i",getString("start"+(i+1)))
        put("end4","The shorts are back on the rock next to the dog.")
        put("prop","shorts")
        listOf("rock","rock","dog","dog","rock").forEachIndexed { i,v -> put("place$i",v) }
    }
    private fun merge(raw:JSONObject,base:JSONObject?=null)=ShortRecovery.response(raw,base,emptyList(),emptyList(),explicitEnds=true)
    private fun story(input:JSONObject,seconds:Int=16)=SocialShortVideo.assess(
        SocialShortVideo.fromHybrid(seconds,"ตลกขบขัน",input).put("writerInput",input),emptyList())
    private fun rejects(input:JSONObject) {
        assertThrows(IllegalArgumentException::class.java) { merge(input) }
    }
    @Test fun visibleShock()=assertTrue(ShortBeatRules.hook(phone().getString("beat1")))
    @Test fun bareDropNotEnough()=assertFalse(ShortBeatRules.hook("PIA drops his bucket."))
    @Test fun negatedDrop()=assertFalse(ShortBeatRules.hook("PIA never drops his bucket in shock."))
    @Test fun reactionNotResolution()=assertFalse(ShortBeatRules.payoff(phone().getString("beat4")))
    @Test fun originalJumpDetected() {
        val post=story(phone())
        assertTrue(2 in ShortTransitions.jumps(post))
        assertFalse(ShortRecovery.passes(post.getJSONObject("quality")))
        assertTrue(ShortReviewText.decision(post.getJSONObject("quality")).contains("เคลื่อนย้าย"))
    }
    @Test fun repairScope() {
        val scope=ShortRecovery.editable(story(phone()))
        assertTrue(scope.containsAll(listOf("beat2","start3","end2","beat3","speech3","beat4")))
        assertTrue(scope.intersect(setOf("title","support","location","outfit","start1")).isEmpty())
    }
    @Test fun keepsIdentity() {
        val post=story(phone())
        val raw=fixed().put("title","other").put("support","cat").put("outfit","suit")
        val answer=merge(raw,post)
        for(key in listOf("title","support","outfit")) assertEquals(phone().getString(key),answer.getString(key))
        assertTrue(ShortTransitions.changes(raw,answer,post).contains("outfit"))
        assertEquals(fixed().getString("beat2"),answer.getString("beat2"))
    }
    @Test fun repairedStoryPasses() {
        val before=story(phone())
        val after=story(merge(fixed(),before))
        assertTrue(ShortTransitions.jumps(after).isEmpty())
        assertTrue(ShortRecovery.passes(after.getJSONObject("quality")))
        assertTrue(ShortRecovery.better(after,before))
        assertEquals(phone().getString("beat2"),before.getJSONObject("writerInput").getString("beat2"))
    }
    @Test fun oneAnimal() {
        val post=story(fixed())
        assertFalse(post.getString("cast").contains("; DOG:"))
        val scene=post.getJSONArray("scenes").getJSONObject(0)
        for(field in listOf("image_prompt","flow_prompt")) {
            val command=scene.getString(field)
            assertTrue(command.contains("A small brown stray dog"))
            assertFalse(command.contains("small brown domestic dog"))
        }
    }
    @Test fun humanAndAnimalSeparate()=assertTrue(story(fixed().put("support","a woman with a dog")).getString("cast").contains("; DOG:"))
    @Test fun catIdentity() {
        val cast="PIA: actor; SUPPORT: a white cat"
        assertEquals(cast,ShortTransitions.canonicalCast("$cast; CAT: small orange domestic cat, same markings throughout"))
    }
    @Test fun legacyDoubleSpace() {
        val cast="PIA: actor; SUPPORT: A small brown stray dog"
        assertEquals(cast,ShortTransitions.canonicalCast("$cast; DOG:  small brown domestic dog, same markings throughout"))
    }
    @Test fun keepCustomAnimal() {
        val cast="PIA: actor; SUPPORT: a brown dog; DOG: a second black puppy"
        assertEquals(cast,ShortTransitions.canonicalCast(cast))
    }
    @Test fun missingResult()=rejects(fixed().apply { remove("end2") })
    @Test fun brokenLink()=rejects(fixed().put("end2","unrelated location"))
    @Test fun brokenInternalLink()=rejects(fixed().put("start2","moved away"))
    @Test fun noEmptyLedgerEntry()=rejects(fixed().put("place1",""))
    @Test fun genericTransfer() {
        val input=fixed().put("prop","key").put("beat2","PIA waves at a friend.")
        assertTrue(2 in ShortTransitions.missingMoves(input))
        input.put("beat2","PIA takes the key from the box.")
        assertFalse(2 in ShortTransitions.missingMoves(input))
    }
    @Test fun noKeywordSubstring()=assertTrue(2 in ShortTransitions.missingMoves(fixed().put("prop","key").put("beat2","PIA watches a monkey")))
    @Test fun menuStatus()=assertTrue(ShortReviewText.draft(story(fixed())).contains("rock → rock → dog → dog → rock"))
    @Test fun noSilentOverwriteOfEnd() {
        for(t in SocialShortVideo.durations) {
            val rows=story(fixed(),t).getJSONArray("scenes")
            val last=rows.getJSONObject(rows.length()-1)
            assertEquals(fixed().getString("end4"),last.getString("end_state"))
            assertTrue(last.getString("flow_prompt").contains(fixed().getString("end4")))
        }
    }
    @Test fun stalledOpensAdjacentBeatOnly() {
        val post=story(fixed().put("beat4","นายเปีย smiles and shakes his head.").put("place4","dog"))
        assertFalse("beat3" in ShortRecovery.editable(post))
        assertTrue("beat3" in ShortRecovery.editable(post,true))
        assertFalse("beat1" in ShortRecovery.editable(post,true))
    }
    @Test fun legacyFramesUnchanged() {
        val post=story(phone())
        val before=post.toString()
        ShortRecovery.prompt(post,true)
        assertEquals(before,post.toString())
    }
    @Test fun promptIncludesCausalChain() {
        val prompt=SocialShortVideo.hybridPrompt("ตลก",16,emptyList())
        assertTrue(prompt.contains("place0") && prompt.contains("end1") && prompt.contains("visible consequence"))
    }
    @Test fun durationPlans() {
        for((seconds,count) in listOf(120 to 15,180 to 23,300 to 38,420 to 53,600 to 75))
            assertEquals(count,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",seconds)))
    }
}
