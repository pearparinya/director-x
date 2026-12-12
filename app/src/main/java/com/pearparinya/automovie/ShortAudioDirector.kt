package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Structured directions for external video generation, not synthesized audio. */
internal object ShortAudioDirector {
    data class Line(val speaker:String,val text:String)
    data class Plan(val cast:String,val lines:List<Line?>,val effect:String,val music:String,val laughter:String)
    private val pia="PIA: นายเปีย บ้านคลองขุด, original attached MASTER only, natural middle-aged Thai male voice"
    private fun line(s:String,t:String)=Line(s,t)
    fun plan(title:String,topic:String,caption:String,beats:List<String>):Plan {
        val comedy=topic.startsWith("ตลก") || topic=="สัตว์เลี้ยงแสนฮา"
        val all=beats.joinToString(" ").lowercase()
        val role=when {
            "vendor" in all -> "fruit vendor, adult Thai woman, short black hair, beige apron, friendly clear female voice"
            "neighbor" in all -> "adult Thai male neighbor, short black hair, brown shirt, warm male voice distinct from PIA"
            "sibling" in all -> "adult Thai sibling, short black hair, cream shirt, gentle voice distinct from PIA"
            else -> ""
        }
        val animal=when {
            "cat" in all -> "; CAT: small orange domestic cat, same markings throughout"
            "dog" in all -> "; DOG: small brown domestic dog, same markings throughout"
            else -> ""
        }
        val cast=pia+(if(role.isNotEmpty()) "; SUPPORT: "+role else "")+animal
        val lines=when(title.substringBefore(" • ").substringBefore(" ยาม")) {
            "ลดราคา" -> listOf(line("PIA","ลดหน่อยได้ไหมครับ"),null,line("SUPPORT","ได้ค่ะ ลดไปหนึ่งลูก"),line("PIA","อ้าว!"))
            "เงินเดือนสามวินาที" -> listOf(line("SUPPORT","เงินเดือนออก รวยไหม"),line("PIA","รวยอยู่สามวิ"),null,null)
            "ขยันพัก" -> listOf(line("SUPPORT","กวาดเสร็จแล้วเหรอ"),null,line("PIA","ยัง แต่พักก่อน"),null)
            "เจ้าของเก้าอี้" -> listOf(null,null,line("PIA","บ้านใครกันแน่"),null)
            "ผู้ช่วยพับผ้า" -> listOf(null,null,line("PIA","ช่วยได้ดีมาก"),null)
            "หมาเลือกของเล่น" -> listOf(null,null,null,line("PIA","แพ้แกนกระดาษเลย"))
            "ของหายอยู่ตรงหน้า" -> listOf(line("PIA","หายไปไหนเนี่ย"),null,null,line("PIA","อยู่ข้างตัวเอง!"))
            "แว่นอยู่บนหัว" -> listOf(line("PIA","แว่นไปไหน"),null,null,line("PIA","อยู่บนหัว!"))
            "ถุงที่ไม่ยอมเปิด" -> listOf(null,null,null,line("PIA","เปิดผิดด้านนี่เอง"))
            "แขกที่มาก่อน" -> listOf(null,null,null,line("PIA","เชิญครับเจ้าของบ้าน"))
            "รางวัลของคนขยัน" -> listOf(null,line("PIA","เสร็จแล้ว!"),null,line("PIA","เริ่มใหม่อีกแล้ว"))
            "เจ้าของเสียงเคาะ" -> listOf(line("PIA","ใครมา"),null,null,line("PIA","อ๋อ มู่ลี่"))
            else -> listOf(null,null,null,caption.substringBefore("\n").takeIf { it.length in 3..40 }?.let { line("NARRATOR",it) })
        }
        val effect=when {
            comedy && "cat" in all -> "soft cartoon pop"
            comedy && "wallet" in all -> "short record scratch"
            comedy -> "short comedic rimshot"
            topic=="สยองขวัญ" || topic=="ลึกลับชวนสงสัย" -> "subtle suspense sting"
            else -> "natural synchronized object sound"
        }
        return Plan(cast,lines,effect,if(comedy) "light original comedy instrumental" else if(topic=="สยองขวัญ") "quiet suspense texture" else "subtle original instrumental",if(comedy) if("laugh" in all && role.isNotEmpty()) "character laughter" else "brief audience laughter" else "")
    }
    fun speechSeconds(text:String):Double = maxOf(0.45, text.count { it.isLetterOrDigit() } / 12.0 + 0.2)
    fun timeline(plan:Plan,range:IntRange):JSONArray {
        val result=JSONArray()
        val step=8.0/range.count()
        fun event(type:String,start:Double,end:Double,speaker:String,text:String,level:String,lip:Boolean) {
            result.put(JSONObject().put("type",type).put("start",start).put("end",end).put("speaker",speaker).put("text",text).put("level",level).put("lipSync",lip))
        }
        event("ambient",0.0,8.0,"ENV","natural location ambience","low",false)
        event("music",0.0,8.0,"MUSIC",plan.music+"; duck beneath speech","low",false)
        val utterances=range.mapNotNull { beat -> plan.lines.getOrNull(beat)?.let { beat to it } }
        val speechLimit=if(range.last==3) 7.1 else 7.85
        val gap=0.12
        val required=utterances.sumOf { speechSeconds(it.second.text) }+gap*maxOf(0,utterances.size-1)
        require(required<=speechLimit) { "บทพูดยาวเกินเวลา กรุณาสร้างบทใหม่" }
        var cursor=0.0
        utterances.forEachIndexed { i,(beat,l) ->
            val remaining=utterances.drop(i).sumOf { speechSeconds(it.second.text) }+gap*(utterances.size-i-1)
            val preferred=(beat-range.first)*step
            val start=maxOf(cursor,minOf(preferred,speechLimit-remaining))
            val end=start+speechSeconds(l.text)
            require(l.speaker!="SUPPORT" || plan.cast.contains("; SUPPORT:"))
            event(if(l.speaker=="NARRATOR") "narration" else "dialogue",start,end,l.speaker,l.text,"foreground",l.speaker!="NARRATOR")
            cursor=end+gap
        }
        if(range.last==3) {
            event("effect",7.25,7.65,"SFX",plan.effect,"low",false)
            if(plan.laughter.isNotEmpty()) event("laughter",7.25,8.0,if(plan.laughter=="character laughter") "SUPPORT" else "AUDIENCE",plan.laughter,"low",false)
        }
        return result
    }
    fun validate(events:JSONArray) {
        var lastSpeechEnd=0.0
        val speech=mutableListOf<Pair<Double,Double>>()
        val foregroundEffects=mutableListOf<Pair<Double,Double>>()
        for(i in 0 until events.length()) {
            val e=events.getJSONObject(i)
            val start=e.getDouble("start"); val end=e.getDouble("end")
            require(start>=0 && end<=8 && end>start)
            if(e.getString("type") in listOf("dialogue","narration")) {
                require(start>=lastSpeechEnd && e.getString("text").isNotBlank())
                require(end-start+0.00001>=speechSeconds(e.getString("text")))
                require(e.getString("speaker") in if(e.getString("type")=="narration") listOf("NARRATOR") else listOf("PIA","SUPPORT"))
                require(e.getBoolean("lipSync")== (e.getString("type")=="dialogue"))
                lastSpeechEnd=end
                speech.add(start to end)
            } else if(e.getString("type") in listOf("effect","laughter")) foregroundEffects.add(start to end)
        }
        require(speech.none { a -> foregroundEffects.any { b -> a.first<b.second && b.first<a.second } })
    }
    fun fromHybrid(base:Plan,answer:JSONObject):Plan {
        val lines=(1..4).map { i ->
            val raw=answer.optString("speech"+i).trim()
            if(raw.isEmpty()) null else {
                val speaker=raw.substringBefore(":").trim()
                val text=raw.substringAfter(":","").trim()
                require(speaker in listOf("PIA","SUPPORT","NARRATOR") && text.any { it in '\u0E00'..'\u0E7F' })
                require(text.length<=100)
                Line(speaker,text)
            }
        }
        val support=answer.optString("support").trim()
        require(support.length<=300)
        require(lines.none { it?.speaker=="SUPPORT" } || support.isNotEmpty())
        val cast=pia+(if(support.isNotEmpty()) "; SUPPORT: "+support else "")+base.cast.substringAfter("; CAT:","").let { if(it.isNotEmpty()) "; CAT: "+it else base.cast.substringAfter("; DOG:","").let { dog -> if(dog.isNotEmpty()) "; DOG: "+dog else "" } }
        return base.copy(cast=cast,lines=lines)
    }
    fun prompt(events:JSONArray):String {
        validate(events)
        return (0 until events.length()).joinToString("; ") { i ->
            val e=events.getJSONObject(i)
            "${e.getDouble("start")}-${e.getDouble("end")}s ${e.getString("type")} ${e.getString("speaker")}: ${e.getString("text")} [${e.getString("level")}, lip-sync=${e.getBoolean("lipSync")}]"
        }
    }
}
