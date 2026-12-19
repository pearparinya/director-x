package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid741Test {
    private val r=ShortBeatRules
    private val recovery=ShortRecovery
    // Only these opening actions are transcribed from the phone; all endings below are synthetic.
    private val opening="นายเปียกินไอศกรีมด้วยความเอร็ดอร่อย"
    private val spill="นายเปียทำไอศกรีมละลายเลอะเสื้อ"
    private fun input()=JSONObject().apply {
        put("title","กางเกงหลุดขำ");put("caption","งานวัด #งานวัด");put("location","fair")
        put("outfit","blue shirt");put("support","")
        for(i in 1..4) { put("start$i","state $i");put("speech$i",if(i==1) "PIA: หวานชื่นใจ" else "") }
        put("beat1",opening);put("beat2",spill)
        put("beat3","PIA takes a fresh paper towel from the green wooden counter")
        put("beat4","PIA walks past a silent empty courtyard")
    }
    private fun story(seconds:Int=16,edit:JSONObject.()->Unit={}):JSONObject {
        val data=input().apply(edit)
        return SocialShortVideo.assess(SocialShortVideo.fromHybrid(seconds,"ตลกขบขัน",data).put("writerInput",data),emptyList())
    }
    private fun q(s:JSONObject)=s.getJSONObject("quality")
    private fun score(s:JSONObject,key:String)=q(s).getJSONObject("criteria").getInt(key)
    private fun pair(a:String,b:String,check:(String)->Boolean) { assertTrue(check(a));assertTrue(check(b)) }
    @Test fun l01()=pair("นายเปียเห็นรอยเปื้อน","PIA notices a stain",r::hook)
    @Test fun l02()=pair("นายเปียได้ยินเสียงดัง","PIA hears a crash",r::hook)
    @Test fun l03()=pair("เขาพยายามเปิดกล่อง","He tries to open a box",r::hook)
    @Test fun l04()=pair("นายเปียรีบคว้าถ้วย","PIA grabs a cup",r::hook)
    @Test fun l05()=pair("นายเปียซ่อมจักรยาน","PIA fixes the bike",r::payoff)
    @Test fun l06()=pair("นายเปียดึงกางเกงขึ้น","PIA pulls his trousers up",r::payoff)
    @Test fun l07()=pair("นายเปียส่งคืนกุญแจ","PIA returns the key",r::payoff)
    @Test fun l08()=pair("นายเปียเขินอาย","PIA looks embarrassed",r::emotion)
    @Test fun l09()=pair("เขาสะดุ้งสุดตัว","He is startled",r::emotion)
    @Test fun l10()=pair("เธอโล่งอก","She is relieved",r::emotion)

    @Test fun q01()=assertEquals(5,score(story(),"hook"))
    @Test fun q02()=assertFalse(r.hook("PIA never notices the key"))
    @Test fun q03()=assertFalse(r.hook("เขาไม่เห็นกุญแจ"))
    @Test fun q04()=assertFalse(r.hook("notices, sees, spots, tries"))
    @Test fun q05()=assertFalse(r.payoff("นายเปียยิ้มและหัวเราะ"))
    @Test fun q06()=assertFalse(r.payoff("PIA does not return the key"))
    @Test fun q07()=assertFalse(r.emotion("PIA is not embarrassed"))
    @Test fun q08()=assertFalse(r.emotion("นายเปียไม่เขิน"))
    @Test fun q09()=assertFalse(r.emotion("smiles, laughs, embarrassed"))
    @Test fun q10()=assertEquals(2,score(story { put("beat4","นายเปียซ่อมรถ") },"emotionalImpact"))
    @Test fun q11()=assertEquals(7,score(story { put("beat4","นายเปียหน้าแดง") },"payoff"))
    @Test fun q12() {
        val s=story { put("beat4","นายเปียดึงกางเกงขึ้นแล้วหน้าแดง") }
        assertEquals(15,score(s,"payoff"));assertEquals(5,score(s,"emotionalImpact"))
    }

    @Test fun r01()=assertTrue(recovery.prompt(story()).contains(spill))
    @Test fun r02()=assertTrue(recovery.prompt(story()).contains("beat4"))
    @Test fun r03()=assertTrue(recovery.nextAdvice(story(),story()).contains("Actions repeated"))
    @Test fun r04()=assertTrue(recovery.nextAdvice(story(),story { put("beat4","PIA walks along another empty road") }).contains("stalled"))
    @Test fun r05() {
        val before=story()
        val after=story { put("beat1","นายเปียเห็นรอยเปื้อน") }
        assertTrue(q(after).getInt("score")>q(before).getInt("score"))
        assertEquals(7,score(after,"payoff"))
        val advice=recovery.nextAdvice(before,after)
        assertTrue(advice.contains("Do not repeat this unsuccessful edit"))
        assertTrue(advice.contains("different physical cause or consequence"))
    }
    @Test fun r06()=assertTrue(recovery.compare(story(),story { put("beat4","PIA laughs") }).contains("1/2 ฉาก"))
    @Test fun r07() {
        val fixed=recovery.response(input().put("beat2","replace").put("beat4","PIA laughs"),story(),emptyList(),emptyList())
        assertEquals(spill,fixed.getString("beat2"));assertEquals("PIA laughs",fixed.getString("beat4"))
    }
    @Test fun r08()=assertTrue(recovery.allowsLocalResume(story { put("beat1","นายเปียเห็นรอยเปื้อน");put("beat4","นายเปียดึงกางเกงขึ้นแล้วหน้าแดง") },emptyList()))

    @Test fun d01()=assertFalse(recovery.better(story(),story()))
    @Test fun d02()=assertFalse(recovery.passes(SocialShortVideo.quality(story(),listOf(story()))))
    @Test fun d03()=assertTrue(recovery.compare(story(),story()).contains("0/2 ฉาก"))
    @Test fun d04()=assertFalse(recovery.allowsLocalResume(story { put("beat1","PIA notices a stain");put("beat4","PIA fixes the gate") },listOf("กางเกงหลุดขำ")))
    @Test fun d05()=assertEquals(1,Regex("#นายเปียบ้านคลองขุด").findAll(r.caption("#นายเปียบ้านคลองขุด #คลิป #นายเปียบ้านคลองขุด")).count())

    @Test fun c01()=assertTrue(r.conflict("มือทั้งสองข้างไม่ว่าง","นายเปียใช้มือที่ว่างหยิบของ"))
    @Test fun c02()=assertTrue(r.conflict("Both hands are full","PIA reaches with his free hand"))
    @Test fun c03()=assertFalse(r.conflict("Both hands full","PIA puts down the bag and reaches with a free hand"))
    @Test fun c04()=assertEquals(0,score(story { put("start1","มือเปล่า");put("beat1","นายเปียยังคงถือถ้วย") },"continuity"))
    @Test fun c05() {
        val post=story()
        post.getJSONArray("scenes").getJSONObject(1).put("start_state","unrelated")
        assertThrows(IllegalArgumentException::class.java) { SocialShortVideo.validate(post) }
    }

    private fun length(seconds:Int) {
        val scenes=story(seconds).getJSONArray("scenes")
        assertEquals(seconds/8,scenes.length())
        for(i in 0 until scenes.length()) {
            val scene=scenes.getJSONObject(i)
            assertEquals(8,scene.getInt("duration_seconds"))
            assertTrue(scene.getString("image_prompt").contains("FACE-ONLY MASTER"))
            assertTrue(scene.getString("flow_prompt").contains("exactly 8 seconds"))
        }
    }
    private fun speech(seconds:Int) {
        val post=story(seconds)
        val scenes=post.getJSONArray("scenes")
        for(i in 0 until scenes.length()) ShortAudioDirector.validate(scenes.getJSONObject(i).getJSONArray("audio_timeline"))
        assertTrue(ShortReviewText.draft(post).contains("หวานชื่นใจ"))
        assertEquals("Hybrid",post.getString("engine"))
    }
    @Test fun t01()=length(8)
    @Test fun t02()=length(16)
    @Test fun t03()=length(24)
    @Test fun t04()=length(32)
    @Test fun t05()=speech(8)
    @Test fun t06()=speech(16)
    @Test fun t07()=speech(24)
    @Test fun t08()=speech(32)

    @Test fun a01() { val b=SocialIntelligence.ShortApiBudget();repeat(5){b.takeCall()};assertFalse(b.takeRecovery()) }
    @Test fun a02() { val b=SocialIntelligence.ShortApiBudget();repeat(2){assertTrue(b.takeRecovery())};assertFalse(b.takeRecovery()) }
    @Test fun a03() { assertThrows(IllegalArgumentException::class.java) { recovery.response(input().put("beat1","123"),null,emptyList(),emptyList()) } }
    @Test fun a04() { assertThrows(IllegalArgumentException::class.java) { recovery.response(input().put("start2","API_KEY=secret"),null,emptyList(),emptyList()) } }
    @Test fun a05() { assertThrows(IllegalArgumentException::class.java) { recovery.response(input().put("beat2",true),null,emptyList(),emptyList()) } }
    @Test fun a06() { val b=SocialIntelligence.ShortApiBudget(); repeat(5){b.takeCall()};assertThrows(IllegalStateException::class.java){ b.takeCall() } }

    @Test fun u01()=assertFalse(ShortReviewText.draft(story()).contains("; then "))
    @Test fun u02()=assertTrue(ShortReviewText.draft(story()).contains("0.00–0.87"))
    @Test fun u03()=assertTrue(ShortReviewText.menu(true)[3].contains("✓"))
    @Test fun u04()=assertFalse(ShortReviewText.menu(false).any { it.first().isDigit() })
    @Test fun u05()=assertEquals("บันทึกร่างแล้ว รอปรับปรุง",ShortReviewText.status("QUALITY_REPAIR_REQUIRED"))
    @Test fun u06() {
        val header=ShortReviewText.header(JSONObject().put("candidate",story()).put("attempt",3).put("done",1).put("calls",3).put("status","QUALITY_FAILED"))
        assertTrue(header.contains("3/3") && header.contains("API 3/5"));assertFalse(header.contains("25%") || header.contains("100%"))
    }
    @Test fun u07() { val post=story();val before=post.toString();ShortReviewText.draft(post);assertEquals(before,post.toString()) }
}
