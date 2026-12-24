package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Fabricated writer responses only. None of these scores describe the phone transcript. */
class Hybrid744Test {
    private val samples=listOf(
        listOf("กล้วยหอมหลังบ้าน","the torn banana net","the garden fence","the ripped net","the net"),
        listOf("กุญแจ","a broken gate lock","the wooden gate","the loose latch","the lock"),
        listOf("ไหปลาร้าพารวย","a loose jar lid","the market stall","the bent metal clasp","the clasp"),
        listOf("จักรยาน","a twisted chain","the village road","the bent chain link","the bicycle chain"),
        listOf("ร่ม","a snapped umbrella rib","the rainy porch","the damaged joint","the umbrella")
    )
    private fun data(n:Int=0)=JSONObject().apply {
        val row=samples[n]
        put("title",row[0]).put("location",row[2]).put("outfit","blue shirt").put("support","").put("caption","เกิดอะไรขึ้น")
        for(i in 1..4) {
            put("start$i","PIA beside "+row[2]+" at stage "+i)
            put("end$i","PIA beside "+row[2]+" at stage "+(i+1))
            put("speech$i",if(i==2) "PIA: อ้าว!" else "")
        }
        ShortTransitions.ledger.forEach { put(it,"") }
        put("beat1","PIA walks past "+row[2])
        put("beat2","PIA bends down beside "+row[2])
        put("beat3","PIA carefully examines "+row[3])
        put("beat4","PIA walks into a silent courtyard")
    }
    private fun story(raw:JSONObject,seconds:Int=16)=SocialShortVideo.assess(
        SocialShortVideo.fromHybrid(seconds,"ตลกขบขัน",raw).put("writerInput",raw),emptyList())
    private fun request(base:JSONObject?,advice:String="")=ShortWriterRequest("ตลกขบขัน",base?.optInt("seconds") ?: 16,emptyList(),base,advice,"")
    private fun subset(req:ShortWriterRequest,input:JSONObject)=JSONObject().apply {
        req.schema.getJSONObject("properties").keys().forEach { key->put(key,input.getString(key)) }
    }
    private fun exercise(n:Int,seconds:Int) {
        val source=data(n)
        val before=story(source,seconds)
        val snapshot=before.toString()
        assertFalse(ShortRecovery.passes(before.getJSONObject("quality")))
        val req=request(before)
        val reply=subset(req,source).put("beat1","PIA notices "+samples[n][1])
            .put("beat4","PIA fixes "+samples[n][4]+" and smiles")
            .put("end4","PIA smiles beside "+samples[n][4]+" now repaired")
        val merged=ShortRecovery.response(req.expand(reply),before,emptyList(),emptyList(),explicitEnds=true)
        val after=story(merged,seconds)
        assertTrue(ShortRecovery.passes(after.getJSONObject("quality")))
        assertTrue(ShortRecovery.better(after,before))
        assertEquals(snapshot,before.toString())
        for(key in listOf("title","location","outfit","support","start1","beat2","beat3","caption"))
            assertEquals(source.getString(key),merged.getString(key))
        assertEquals("Hybrid",after.getString("engine"))
        val scenes=after.getJSONArray("scenes")
        assertEquals(seconds/8,scenes.length())
        for(i in 0 until scenes.length()) {
            val s=scenes.getJSONObject(i)
            val image=s.getString("image_prompt")
            val flow=s.getString("flow_prompt")
            assertTrue(image.contains("FACE-ONLY MASTER") && image.contains(s.getString("start_state")))
            assertTrue(flow.contains(s.getString("action")) && flow.contains(s.getString("end_state")))
        }
        assertFalse(ShortRecovery.passes(SocialShortVideo.quality(after,listOf(after))))
    }
    @Test fun scenario0_8()=exercise(0,8)
    @Test fun scenario0_16()=exercise(0,16)
    @Test fun scenario0_24()=exercise(0,24)
    @Test fun scenario0_32()=exercise(0,32)
    @Test fun scenario1_8()=exercise(1,8)
    @Test fun scenario1_16()=exercise(1,16)
    @Test fun scenario1_24()=exercise(1,24)
    @Test fun scenario1_32()=exercise(1,32)
    @Test fun scenario2_8()=exercise(2,8)
    @Test fun scenario2_16()=exercise(2,16)
    @Test fun scenario2_24()=exercise(2,24)
    @Test fun scenario2_32()=exercise(2,32)
    @Test fun scenario3_8()=exercise(3,8)
    @Test fun scenario3_16()=exercise(3,16)
    @Test fun scenario3_24()=exercise(3,24)
    @Test fun scenario3_32()=exercise(3,32)
    @Test fun scenario4_8()=exercise(4,8)
    @Test fun scenario4_16()=exercise(4,16)
    @Test fun scenario4_24()=exercise(4,24)
    @Test fun scenario4_32()=exercise(4,32)
    @Test fun actorBeforeRecipient() {
        assertTrue(ShortBeatRules.payoff("PIA smiles and returns the key to the vendor"))
        assertTrue(ShortBeatRules.payoff("PIA smiles and PIA returns the key to the vendor"))
        assertTrue(ShortBeatRules.hook("PIA pauses and notices the dog"))
    }
    @Test fun negative()=assertFalse(ShortBeatRules.payoff("PIA smiles and never returns the key to the vendor"))
    @Test fun recipientOnly()=assertFalse(ShortBeatRules.payoff("Returns the key to the vendor"))
    @Test fun sentenceBoundary()=assertFalse(ShortBeatRules.payoff("PIA smiles. Returns the key."))
    @Test fun reactionAlone()=assertFalse(ShortBeatRules.payoff("PIA smiles at the vendor"))
    @Test fun compactRepair() {
        val r=request(story(data()))
        val keys=r.schema.getJSONObject("properties")
        assertTrue(keys.has("beat1") && keys.has("beat4") && keys.has("end1"))
        assertFalse(keys.has("start2") || keys.has("place1") || keys.has("title") || keys.has("beat2"))
        assertEquals(keys.length(),r.schema.getJSONArray("required").length())
        assertTrue(r.prompt.contains("beat4") && r.prompt.contains("SC2") && r.prompt.contains("กล้วยหอมหลังบ้าน"))
        assertFalse(r.prompt.contains("Return full schema") || r.prompt.contains("Create an original"))
    }
    @Test fun mirrored() {
        val r=request(story(data()))
        val raw=subset(r,data()).put("end1","PIA looks up").put("title","changed")
        val a=r.expand(raw)
        assertEquals("PIA looks up",a.getString("start2"))
        assertEquals(data().getString("title"),a.getString("title"))
    }
    @Test fun mismatchedDuplicate() {
        val r=request(story(data()))
        assertThrows(IllegalArgumentException::class.java) { r.expand(subset(r,data()).put("start2","other")) }
    }
    @Test fun missingField() {
        val r=request(story(data()))
        assertThrows(IllegalArgumentException::class.java) { r.expand(JSONObject()) }
    }
    @Test fun rejectSecret() {
        val base=story(data())
        val r=request(base)
        val raw=r.expand(subset(r,data()).put("beat1","PIA notices SECRET"))
        assertThrows(IllegalArgumentException::class.java) { ShortRecovery.response(raw,base,emptyList(),listOf("SECRET"),explicitEnds=true) }
    }
    @Test fun legacyFullResponse() {
        val old=data().apply { ShortTransitions.ends.forEach { remove(it) }; ShortTransitions.ledger.forEach { remove(it) } }
        assertTrue(request(story(old)).schema.getJSONObject("properties").has("title"))
        val initial=request(null)
        assertFalse(initial.schema.getJSONObject("properties").has("start2"))
        assertEquals(data().getString("end1"),initial.expand(subset(initial,data())).getString("start2"))
    }
    @Test fun scoreEvidence() {
        val q=story(data()).getJSONObject("quality")
        val msg=ShortReviewText.decision(q)
        assertTrue(msg.contains("การเปิดเรื่อง 5/15") && msg.contains("บทสรุป 7/15") && msg.contains("อารมณ์ 2/5"))
        val blocked=ShortReviewText.decision(JSONObject(q.toString()).put("criticalSemanticErrors",1))
        assertTrue(blocked.contains("ข้อผิดพลาดทางความหมาย 1 จุด") && blocked.contains("ต้องแก้ไขก่อนผลิต"))
        assertTrue(blocked.contains("การเปิดเรื่อง 5/15") && blocked.contains("บทสรุป 7/15") && blocked.contains("อารมณ์ 2/5"))
        assertFalse(blocked.contains("ผ่านคะแนน รอตรวจการบันทึก"))
    }
}
