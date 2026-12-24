package com.pearparinya.automovie

import org.json.JSONObject

/** Explicit user edit only: rebuild timing and Flow locally, then run the original gates. */
internal object ShortManualDialogue {
    fun fields(post:JSONObject):List<String> {
        if(post.optString("engine")!="Hybrid") return emptyList()
        val input=post.optJSONObject("writerInput") ?: return emptyList()
        return (1..4).map { "speech$it" }.filter { field ->
            val value=input.optString(field)
            value.substringBefore(":").trim() in setOf("PIA","SUPPORT","NARRATOR") &&
                value.substringAfter(":","").isNotBlank()
        }
    }
    fun revise(post:JSONObject,field:String,text:String,history:List<JSONObject>):JSONObject {
        require(field in fields(post)) { "ไม่พบรายการบทพูดเดิม" }
        val body=text.trim()
        require(body.isNotBlank() && body.length<=100 && body.any { it in '\u0E00'..'\u0E7F' }) { "กรุณาใส่บทพูดภาษาไทย ไม่เกิน 100 ตัวอักษร" }
        val input=post.getJSONObject("writerInput")
        val speaker=input.getString(field).substringBefore(":").trim()
        val line="$speaker: $body"
        require(line!=input.getString(field)) { "บทพูดยังไม่เปลี่ยน" }
        val raw=JSONObject(input.toString()).put(field,line)
        val checked=ShortRecovery.response(raw,null,history.map { it.optString("title") },emptyList(),
            explicitEnds=ShortTransitions.ends.any { raw.has(it) })
        require(checked.optString(field)==line && checked.length()==raw.length() &&
            raw.keys().asSequence().all { checked.has(it) && checked.optString(it)==raw.optString(it) }) { "แก้เฉพาะรายการนี้ไม่ได้โดยไม่กระทบบทเดิม" }
        val result=SocialShortVideo.fromHybrid(post.getInt("seconds"),post.getString("topic"),checked)
            .put("writerInput",checked).put("manualDialogueField",field)
        for(key in listOf("writerProvider","writerModel","writerSlot","attempts","jobId","originalId"))
            if(post.has(key)) result.put(key,post.get(key))
        require(result.getString("cast")==post.getString("cast")) { "ตัวละครต่างจากต้นฉบับ" }
        val before=post.getJSONArray("scenes")
        val after=result.getJSONArray("scenes")
        val beat=field.last().digitToInt()
        val target=when(before.length()) { 1->0; 2->(beat-1)/2; 3->if(beat==1) 0 else if(beat==4) 2 else 1; else->beat-1 }
        require(before.length()==after.length())
        for(i in 0 until before.length()) {
            val a=before.getJSONObject(i)
            val b=after.getJSONObject(i)
            for(key in listOf("action","start_state","end_state","image_prompt"))
                require(a.getString(key)==b.getString(key)) { "ฉากเดิมเปลี่ยน" }
            if(i!=target) for(key in listOf("audio_timeline","flow_prompt"))
                require(a.get(key).toString()==b.get(key).toString()) { "เสียงฉากอื่นเปลี่ยน" }
        }
        return SocialShortVideo.assess(SocialShortVideo.validate(result),history)
    }
}
