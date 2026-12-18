package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

internal object ShortReviewText {
    fun status(code:String)=when(code) {
        "QUALITY_FAILED" -> "คุณภาพยังไม่ผ่านเกณฑ์"
        "QUALITY_PAUSED" -> "พักงาน • มีจุดทำต่อ"
        "QUALITY_REPAIR_REQUIRED" -> "บันทึกร่างแล้ว รอปรับปรุง"
        "QUALITY_PASSED" -> "ผ่านเกณฑ์คุณภาพ"
        else -> "รอตรวจสอบคุณภาพ"
    }
    fun menu(saved:Boolean)=listOf("ตรวจสอบรายละเอียดคุณภาพ","ปรับปรุงเฉพาะจุดที่ไม่ผ่าน",
        "ตรวจสอบบทฉบับร่าง",if(saved) "บันทึกร่างแล้ว ✓" else "บันทึกร่างไว้ปรับปรุงต่อ","กลับเมนูก่อนหน้า")
    fun decision(q:JSONObject):String {
        val issues=mutableListOf<String>()
        if(q.getJSONObject("criteria").getInt("continuity")<5)
            issues.add("ความต่อเนื่อง "+q.getJSONObject("criteria").getInt("continuity")+"/5 • ต้องครบ 5/5 แม้คะแนนรวมถึง 90 แล้ว")
        if(q.getJSONObject("criteria").getInt("continuity")<5)
            issues.add(q.optJSONObject("reasons")?.optString("continuity").orEmpty().ifBlank { "ตรวจความต่อเนื่อง" })
        if(q.getDouble("maxActionTokenSimilarity")>=0.6) issues.add("ความคล้ายต้องต่ำกว่า 60%")
        if(q.optInt("criticalSemanticErrors",0)>0) issues.add("ข้อผิดพลาดทางความหมาย "+q.optInt("criticalSemanticErrors")+" จุด • ต้องแก้ก่อนผลิต")
        return when {
            issues.isNotEmpty()->"ต้องแก้ไขก่อนผลิต\n"+issues.joinToString("\n")
            ShortRecovery.passes(q)->"ผ่านคะแนน รอตรวจการบันทึก"
            else->{
                val gaps=ShortRecovery.gaps(q)
                "โครงสร้างผ่าน • รอปรับคุณภาพ"+(if(gaps.isBlank()) "" else "\n"+gaps)
            }
        }
    }
    fun header(job:JSONObject):String {
        val post=job.getJSONObject("candidate")
        val q=post.getJSONObject("quality")
        val need=(90-q.getInt("score")).coerceAtLeast(0)
        val diagnostic=job.optString("diagnostic").replace("QUALITY ERROR • ไม่ผ่านเกณฑ์","")
            .replace("API ERROR","ติดต่อผู้ให้บริการไม่สำเร็จ").replace("STRUCTURAL ERROR","โครงสร้างไม่ผ่าน")
        val selected=StoryProvider.activeProviders.firstOrNull { it.id==post.optString("writerProvider") }
            ?.let { SocialIntelligence.Route(it,post.optInt("writerSlot"),post.optString("writerModel")).label() }
        return post.getString("title")+" • "+status(job.optString("status"))+"\n"+ShortRecovery.summary(q)+"\n"+decision(q)+
            (if(need>0) "\nต้องเพิ่มอีก $need คะแนน" else "")+
            (if(selected==null) "" else "\nผู้เขียนร่างที่เลือก • "+selected)+
            "\nประเมินแล้ว "+job.optInt("assessed",job.optInt("attempt"))+"/3 • API "+job.optInt("calls")+"/5"+(if(job.optInt("budgetVersion")==1) " • HTTP POST "+job.optLong("httpPosts") else " (ประวัติงบก่อนเริ่มนับไม่ครบ)")+" • ใช้เวลา "+job.optLong("elapsed")+" วินาที"+
            "\nล่าสุด • "+job.optString("route")+" • กู้คืน "+job.optInt("recoveries")+"/2"+if(diagnostic.isEmpty()) "" else "\n"+diagnostic
    }
    fun audio(scene:JSONObject):String {
        val events=scene.optJSONArray("audio_timeline") ?: return "ไม่มีข้อมูลเสียง"
        return (0 until events.length()).joinToString("\n") { i->
            val e=events.getJSONObject(i)
            val role=when(e.optString("type")) {
                "dialogue"-> if(e.optString("speaker")=="PIA") "นายเปีย" else "ตัวละครสมทบ"
                "narration"->"ผู้บรรยาย"
                "ambient"->"เสียงบรรยากาศ"
                "effect"->"เสียงประกอบ"
                "music"->"ดนตรี"
                "laughter"->"เสียงหัวเราะ"
                else->e.optString("type")
            }
            "%.2f–%.2f วินาที • ".format(Locale.ROOT,e.optDouble("start"),e.optDouble("end"))+role+"  "+e.optString("text")
        }
    }
    fun draft(post:JSONObject):String {
        val scenes=post.getJSONArray("scenes")
        val input=post.optJSONObject("writerInput")
        val ledger=if(input!=null && input.optString("prop").isNotBlank()) "\nสิ่งของหลัก  "+input.optString("prop")+"\n"+
            (0..4).joinToString(" → ") { input.optString("place$it") } else ""
        return ShortBeatRules.caption(post.optString("caption"))+ledger+"\nตัวละคร  "+post.optString("cast")+
            (0 until scenes.length()).joinToString("") { i->
                val s=scenes.getJSONObject(i)
                "\n\nฉาก "+(i+1)+" • "+s.optInt("duration_seconds",8)+" วินาที\nเริ่มฉาก\n"+s.optString("start_state")+
                    "\n\nการแสดง\n"+s.optString("action").replace("; then ","\nจากนั้น ")+
                    "\n\nบทพูดและเสียง\n"+audio(s)+"\n\nจบฉาก\n"+s.optString("end_state")
            }
    }
}
