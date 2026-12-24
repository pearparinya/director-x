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
        val all=beats.joinToString(" ").lowercase(java.util.Locale.ROOT)
        val role=when {
            "vendor" in all -> "fruit vendor, adult Thai woman, short black hair, beige apron, friendly clear female voice"
            "neighbor" in all -> "adult Thai male neighbor, short black hair, brown shirt, warm male voice distinct from PIA"
            "sibling" in all -> "adult Thai sibling, short black hair, cream shirt, gentle voice distinct from PIA"
            else -> ""
        }
        val animal=when {
            Regex("\\bcat\\b").containsMatchIn(all) -> "; CAT: small orange domestic cat, same markings throughout"
            Regex("\\bdog\\b").containsMatchIn(all) -> "; DOG: small brown domestic dog, same markings throughout"
            else -> ""
        }
        val additionalAnimals=listOf("GOAT" to "goat", "SHEEP" to "sheep", "CHICKEN" to "chicken", "DUCK" to "duck", "BUFFALO" to "buffalo", "COW" to "cow").filter { (_,name) ->
            Regex("\\b"+name+"\\b").containsMatchIn(all)
        }.joinToString("") { (id,name) -> "; $id: $name, consistent appearance throughout" }
        val cast=pia+(if(role.isNotEmpty()) "; SUPPORT: "+role else "")+animal+additionalAnimals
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
            "ของข้างใน" -> listOf(line("PIA","นึกว่ากล่องเปล่า"),null,null,line("PIA","นี่ของเก่านี่นา"))
            "ก่อนออกจากบ้าน" -> listOf(line("PIA","เช็กของก่อน"),null,null,line("PIA","ครบแล้ว ไปได้"))
            "ขอพักก่อน" -> listOf(line("PIA","เหนื่อยจัง"),null,null,line("PIA","พักสักหน่อย"))
            "ของที่ไม่มีใครเก็บ" -> listOf(line("PIA","ของใครนะ"),null,null,line("PIA","ฝากไว้จุดรับของหาย"))
            "ความทรงจำยังอยู่" -> listOf(line("PIA","ยังเก็บไว้อยู่เลย"),null,null,line("PIA","คิดถึงวันนั้นจัง"))
            "ค่อย ๆ ไป" -> listOf(line("PIA","วันนี้เหนื่อยหน่อย"),null,null,line("PIA","ค่อยเป็นค่อยไป"))
            "เงาที่ขยับ" -> listOf(line("PIA","เงาอะไรนั่น"),null,null,line("PIA","ทำไมมาอีกแล้ว"))
            "เสียงจากมุมเงียบ" -> listOf(line("PIA","เสียงอะไร"),null,null,line("PIA","กระดาษโดนลมนี่เอง"))
            "มุมมองเปลี่ยน" -> listOf(line("PIA","ลองขยับดู"),null,null,line("PIA","เงาเปลี่ยนไปแล้ว"))
            "หยุดก่อนกด" -> listOf(line("PIA","ใครส่งลิงก์มา"),null,null,line("PIA","ไม่รู้ที่มา ไม่กด"))
            "แบ่งปันกัน" -> listOf(line("PIA","เอามาฝากชุมชน"),null,null,line("PIA","ใครต้องการหยิบได้"))
            "ลมพาเรื่องมา" -> listOf(line("PIA","ใบไม้ปลิวมา"),null,null,line("PIA","ลงตะกร้าพอดี"))
            "เตรียมตัวรับวันใหม่" -> listOf(line("PIA","โต๊ะมีฝุ่น"),null,null,line("PIA","สะอาดแล้ว"))
            "เวลาของตัวเอง" -> listOf(line("PIA","พักจากมือถือบ้าง"),null,null,line("PIA","สบายใจขึ้นเยอะ"))
            "เก้าอี้ตัวสุดท้าย" -> listOf(line("PIA","ขวางทางอยู่นี่"),null,null,line("PIA","ย้ายให้เดินสะดวก"))
            "จดหมายที่ยังเก็บไว้" -> listOf(line("PIA","ลายมือนี้คุ้นจัง"),null,null,line("PIA","ยังคิดถึงเสมอ"))
            "เริ่มใหม่อีกครั้ง" -> listOf(line("PIA","ไม่เป็นไร"),null,null,line("PIA","ลองเขียนใหม่"))
            "ประตูที่ค่อย ๆ เปิด" -> listOf(line("PIA","ใครเปิดประตู"),null,null,line("PIA","มาอีกแล้วเหรอ"))
            "รอยที่หายไป" -> listOf(line("PIA","รอยอะไรนะ"),null,null,line("PIA","น้ำจากแก้วนี่เอง"))
            "ภาพในกระจก" -> listOf(line("PIA","ลองเอียงกระจก"),null,null,line("PIA","ภาพเปลี่ยนตามมุม"))
            "ทางเดินเปียก" -> listOf(line("PIA","พื้นเปียกนะ"),null,null,line("PIA","เดินอ้อมดีกว่า"))
            "มุมชุมชนที่น่าอยู่" -> listOf(line("PIA","ใบไม้หล่นเต็มเลย"),null,null,line("PIA","เก็บทิ้งให้เรียบร้อย"))
            "เมล็ดที่งอก" -> listOf(line("PIA","โตขึ้นแล้วนี่"),null,null,line("PIA","มีใบใหม่ด้วย"))
            "น้ำแก้วแรก" -> listOf(line("PIA","คอแห้งจัง"),null,null,line("PIA","สดชื่นจริง"))
            "กลับถึงบ้านเสียที" -> listOf(line("PIA","ถึงบ้านแล้ว"),null,null,line("PIA","ได้พักเสียที"))
            "ก๊อกที่ไม่มีใครปิด" -> listOf(line("PIA","น้ำไหลทิ้งอยู่"),null,null,line("PIA","ปิดก่อนดีกว่า"))
            "ที่นั่งเดิมของพ่อ" -> listOf(line("PIA","เก้าอี้ตัวเดิม"),null,null,line("PIA","คิดถึงพ่อจัง"))
            "ปมที่ค่อย ๆ คลาย" -> listOf(line("PIA","ปมแน่นจัง"),null,null,line("PIA","ค่อยแกะก็ออก"))
            "เก้าอี้โยกกลางคืน" -> listOf(line("PIA","ใครนั่งอยู่"),null,null,line("PIA","ทำไมโยกอีกแล้ว"))
            "กระดาษที่ขยับเอง" -> listOf(line("PIA","กระดาษขยับเองเหรอ"),null,null,line("PIA","พัดลมนี่เอง"))
            "เสียงจากแก้วเปล่า" -> listOf(line("PIA","ลองเคาะเบา ๆ"),null,null,line("PIA","เสียงต่างกันนะ"))
            "สายไฟขวางทาง" -> listOf(line("PIA","ระวังสะดุด"),null,null,line("PIA","ถอดปลั๊กแล้วเก็บสาย"))
            "ม้านั่งสำหรับทุกคน" -> listOf(line("PIA","ฝุ่นเต็มเลย"),null,null,line("PIA","นั่งได้แล้วครับ"))
            "แก้วที่เผื่อไว้" -> listOf(line("PIA","เอาน้ำไหม"),null,null,line("PIA","นี่แก้วของเธอ"))
            "โทรกลับบ้าน" -> listOf(line("PIA","สายใครนะ"),null,null,line("PIA","ครับ ผมสบายดี"))
            "แบ่งขนม" -> listOf(line("PIA","เหลือชิ้นเดียว"),null,null,line("PIA","แบ่งกันคนละครึ่ง"))
            "คำแรกของวัน" -> listOf(line("PIA","ร้อนจัง"),null,null,line("PIA","อร่อยจริง"))
            "กลิ่นหอมหน้าร้าน" -> listOf(line("PIA","หอมจัง"),null,null,line("PIA","ขอหนึ่งห่อครับ"))
            "จัดจานใหม่" -> listOf(line("PIA","ลองจัดแบบนี้"),null,null,line("PIA","น่ากินขึ้นเยอะ"))
            "คำขอโทษ" -> listOf(line("PIA","ผมทำแตกเอง"),null,null,line("PIA","ผมชดใช้ให้นะ"))
            "คืนของสำคัญ" -> listOf(line("PIA","หาใบนี้อยู่ไหม"),null,null,line("PIA","รับคืนเลยครับ"))
            "โอกาสอีกครั้ง" -> listOf(line("PIA","ตรงนี้ยังไม่เรียบ"),null,null,line("PIA","ผมแก้ให้แล้ว"))
            "สมุดวันแรก" -> listOf(line("PIA","สมุดเล่มเก่า"),null,null,line("PIA","จำวันนั้นได้เลย"))
            "เสียงวิทยุเก่า" -> listOf(line("PIA","ลองหมุนคลื่นดู"),null,null,line("PIA","เสียงนี้คุ้นจัง"))
            "รองเท้าคู่เดิม" -> listOf(line("PIA","เก่ามากแล้ว"),null,null,line("PIA","ยังจำได้ทุกก้าว"))
            "เก็บสายให้เรียบร้อย" -> listOf(line("PIA","ถอดปลั๊กก่อน"),null,null,line("PIA","ม้วนหลวม ๆ ไว้"))
            "หาของง่ายขึ้น" -> listOf(line("PIA","กุญแจวางตรงนี้"),null,null,line("PIA","ทีนี้หาเจอง่าย"))
            "พับถุงผ้า" -> listOf(line("PIA","พับด้านข้างเข้า"),null,null,line("PIA","เก็บง่ายขึ้นแล้ว"))
            "หยุดก่อนส่ง" -> listOf(line("PIA","ผิดคนแล้ว"),null,null,line("PIA","เช็กผู้รับอีกที"))
            "แจ้งเตือนเยอะ" -> listOf(line("PIA","เด้งไม่หยุดเลย"),null,null,line("PIA","ปิดเฉพาะที่ไม่จำเป็น"))
            "ข้อมูลก่อนแชร์" -> listOf(line("PIA","จริงหรือเปล่า"),null,null,line("PIA","ยังไม่ชัวร์ ไม่แชร์"))
            "กระดาษกับลม" -> listOf(line("PIA","ลองเปิดพัดลม"),null,null,line("PIA","ออกจากลมก็หยุด"))
            "เงาสองมุม" -> listOf(line("PIA","ดูเงาตรงนี้"),null,null,line("PIA","หมุนแล้วรูปเปลี่ยน"))
            "ตั้งของให้สมดุล" -> listOf(line("PIA","ค่อย ๆ วาง"),null,null,line("PIA","ตั้งได้แล้ว"))
            "เปลี่ยนมุมมอง" -> listOf(line("PIA","โต๊ะรกจัง"),null,null,line("PIA","ดูใหม่สิ"))
            "มุมกล้องหลอกตา" -> listOf(line("PIA","แก้วดูใหญ่จัง"),null,null,line("PIA","ใกล้กล้องเท่านั้นเอง"))
            "ท่าประจำตัว" -> listOf(line("PIA","เริ่มกวาดได้"),null,null,line("PIA","กลับมาท่าเดิม"))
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
    /** Conservative phrase substitutions only; no arbitrary truncation. */
    fun compactSpeech(text:String):String {
        var result=text.trim()
        val equivalents=listOf("ในตอนนี้" to "ตอนนี้","ในขณะนี้" to "ตอนนี้","ในวันนี้" to "วันนี้","เป็นอย่างมาก" to "มาก","ด้วยตัวของตัวเอง" to "ด้วยตัวเอง","เป็นครั้งแรก" to "ครั้งแรก","อีกครั้งหนึ่ง" to "อีกครั้ง","ในความเป็นจริง" to "จริง ๆ","ในที่สุดแล้ว" to "ในที่สุด","ผมอยากจะ" to "ผมอยาก","ฉันอยากจะ" to "ฉันอยาก")
        equivalents.forEach { (long,short) -> result=result.replace(long,short) }
        return result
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
        var utterances=range.mapNotNull { beat -> plan.lines.getOrNull(beat)?.let { beat to it } }
        val speechLimit=if(range.last==3) 7.1 else 7.85
        val gap=0.12
        fun duration(lines:List<Pair<Int,Line>>)=lines.sumOf { speechSeconds(it.second.text) }+gap*maxOf(0,lines.size-1)
        if(duration(utterances)>speechLimit) utterances=utterances.map { (beat,l) -> beat to l.copy(text=compactSpeech(l.text)) }
        require(duration(utterances)<=speechLimit) { "บทพูดยาวเกินเวลา กรุณาสร้างบทใหม่" }
        var cursor=0.0
        utterances.forEachIndexed { i,(beat,l) ->
            val remaining=utterances.drop(i).sumOf { speechSeconds(it.second.text) }+gap*(utterances.size-i-1)
            val preferred=(beat-range.first)*step + if(l.text.trim().trimEnd('!','?','.') in setOf("จับได้","หาแล้ว","เจอแล้ว","เสร็จแล้ว")) minOf(0.8,step/3) else 0.0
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
    internal class TimelineFailure(val event:Int,val field:String,val detail:String):IllegalArgumentException(
        "เสียงรายการที่ ${event+1}: $detail (audio_timeline[$event].$field)")

    private fun audioRequire(ok:Boolean,event:Int,field:String,detail:()->String) {
        if(!ok) throw TimelineFailure(event,field,detail())
    }

    fun validate(events:JSONArray) {
        var lastSpeechEnd=0.0
        val speech=mutableListOf<Triple<Int,Double,Double>>()
        val effects=mutableListOf<Triple<Int,Double,Double>>()
        for(i in 0 until events.length()) {
            val e=events.getJSONObject(i)
            val start=(e.opt("start") as? Number)?.toDouble() ?: Double.NaN
            val end=(e.opt("end") as? Number)?.toDouble() ?: Double.NaN
            audioRequire(start.isFinite() && start>=0 && start<8,i,"start") { "เวลาเริ่ม $start ต้องอยู่ในช่วง 0–8 วินาที" }
            audioRequire(end.isFinite() && end<=8 && end>start,i,"end") { "เวลาสิ้นสุด $end ต้องมากกว่าเวลาเริ่ม $start และไม่เกิน 8 วินาที" }
            if(e.getString("type") in listOf("dialogue","narration")) {
                audioRequire(start>=lastSpeechEnd,i,"start") { "บทพูดเริ่ม $start ก่อนบทพูดก่อนหน้าจบที่ $lastSpeechEnd วินาที" }
                audioRequire(e.opt("text") is String && e.getString("text").isNotBlank(),i,"text") { "ข้อความเสียงต้องไม่ว่าง" }
                val required=speechSeconds(e.getString("text"))
                audioRequire(end-start+0.00001>=required,i,"end") { "เวลาพูด ${end-start} วินาที ไม่พอต่อข้อความ (ต้องอย่างน้อย $required วินาที)" }
                val narration=e.getString("type")=="narration"
                audioRequire((e.opt("speaker") as? String ?: "") in if(narration) listOf("NARRATOR") else listOf("PIA","SUPPORT"),i,"speaker") { "ผู้พูดไม่ตรงกับประเภทเสียง" }
                audioRequire(e.opt("lipSync") == !narration,i,"lipSync") { "การขยับปากไม่ตรงกับประเภทเสียง" }
                lastSpeechEnd=end
                speech.add(Triple(i,start,end))
            } else if(e.getString("type") in listOf("effect","laughter")) effects.add(Triple(i,start,end))
        }
        for(a in speech) for(b in effects) {
            audioRequire(!(a.second<b.third && b.second<a.third),a.first,"start") {
                "บทพูดช่วง ${a.second}–${a.third} วินาที ทับเสียงรายการที่ ${b.first+1} ช่วง ${b.second}–${b.third} วินาที"
            }
        }
    }

    /**
     * Conservative local repair: preserve every event and its content, never move effects or
     * advance speech earlier than its authored start. Only extend/shift speech within an
     * unoccupied interval. If it cannot fit, return the original unchanged for AI repair.
     */
    fun scheduleSpeech(events:JSONArray):JSONArray {
        val failure=try { validate(events); return events } catch(e:TimelineFailure) { e }
        if(failure.field !in setOf("start","end")) return events
        val candidate=JSONArray(events.toString())
        val rows=(0 until candidate.length()).map { candidate.getJSONObject(it) }
        val obstacles=mutableListOf<Pair<Double,Double>>()
        for(e in rows) {
            val kind=e.optString("type")
            val start=(e.opt("start") as? Number)?.toDouble() ?: return events
            val end=(e.opt("end") as? Number)?.toDouble() ?: return events
            if(!start.isFinite() || !end.isFinite() || start<0 || start>=8 || end<=start || end>8) return events
            if(kind in listOf("effect","laughter")) obstacles.add(start to end)
        }
        var cursor=0.0
        for(e in rows) {
            if(e.optString("type") !in listOf("dialogue","narration")) continue
            val text=e.opt("text") as? String ?: return events
            if(text.isBlank()) return events
            val originalStart=e.getDouble("start")
            val originalEnd=e.getDouble("end")
            val length=maxOf(originalEnd-originalStart,speechSeconds(text))
            val start=maxOf(cursor,originalStart)
            val end=start+length
            // An effect is an authored event anchor. Do not move speech across it.
            if(end>8 || obstacles.any { start<it.second && it.first<end }) return events
            if(start!=originalStart || end>originalEnd+0.00001) {
                e.put("start",start).put("end",end)
            }
            cursor=e.getDouble("end")
        }
        return try { validate(candidate); candidate } catch(_:IllegalArgumentException) { events }
    }
    /**
     * V2 preserves the V1 forward-only solution when possible. Otherwise reallocate
     * speech within its original effect/laughter-bounded window, including unused
     * time before the authored start. Never move an anchor, shorten a line, change
     * text, transfer a line across an anchor, or publish an invalid candidate.
     */
    fun scheduleSpeechWindowed(events:JSONArray):JSONArray {
        val forward=scheduleSpeech(events)
        if(forward!==events) return forward
        val failure=try { validate(events); return events } catch(e:TimelineFailure) { e }
        if(failure.field !in setOf("start","end")) return events
        val candidate=JSONArray(events.toString())
        val rows=(0 until candidate.length()).map { candidate.optJSONObject(it) ?: return events }
        val bounds=rows.map { row ->
            val start=(row.opt("start") as? Number)?.toDouble() ?: return events
            val end=(row.opt("end") as? Number)?.toDouble() ?: return events
            if(!start.isFinite() || !end.isFinite() || start<0 || start>=8 || end<=start || end>8) return events
            start to end
        }
        val anchors=rows.indices.filter { rows[it].optString("type") in setOf("effect","laughter") }
            .map { bounds[it] }.sortedBy { it.first }
        val windows=mutableListOf<Pair<Double,Double>>()
        var edge=0.0
        for(anchor in anchors) {
            if(anchor.first>edge) windows.add(edge to anchor.first)
            edge=maxOf(edge,anchor.second)
        }
        if(edge<8.0) windows.add(edge to 8.0)
        val groups=linkedMapOf<Int,MutableList<Int>>()
        var previousWindow=-1
        for(i in rows.indices) {
            if(rows[i].optString("type") !in setOf("dialogue","narration")) continue
            val (start,end)=bounds[i]
            val window=windows.indexOfFirst { start>=it.first && end<=it.second }
            // Ambiguous authored positioning that overlaps a sound anchor is not safe to repair.
            if(window<0 || window<previousWindow) return events
            previousWindow=window
            groups.getOrPut(window) { mutableListOf() }.add(i)
        }
        for((window,indices) in groups) {
            val (left,right)=windows[window]
            val lengths=indices.map { i ->
                val content=rows[i].opt("text") as? String ?: return events
                if(content.isBlank()) return events
                maxOf(bounds[i].second-bounds[i].first,speechSeconds(content))
            }
            if(lengths.sum()>right-left+0.0000001) return events
            val latest=DoubleArray(indices.size)
            var limit=right
            for(j in indices.indices.reversed()) {
                latest[j]=limit-lengths[j]
                limit=latest[j]
            }
            var cursor=left
            for(j in indices.indices) {
                if(cursor>latest[j]+0.0000001) return events
                val i=indices[j]
                val start=maxOf(cursor,minOf(bounds[i].first,latest[j]))
                val end=start+lengths[j]
                if(end>right+0.0000001) return events
                rows[i].put("start",start).put("end",minOf(end,right))
                cursor=minOf(end,right)
            }
        }
        return try { validate(candidate); candidate } catch(_:IllegalArgumentException) { events }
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
        val cast=pia+(if(support.isNotEmpty()) "; SUPPORT: "+support else "")+base.cast.substringAfter("; CAT:","").let { if(it.isNotEmpty()) "; CAT: "+it.trimStart() else base.cast.substringAfter("; DOG:","").let { dog -> if(dog.isNotEmpty()) "; DOG: "+dog.trimStart() else "" } }
        val extra=base.cast.split("; ").filter { entry ->
            val id=entry.substringBefore(":")
            id in setOf("GOAT","SHEEP","CHICKEN","DUCK","BUFFALO","COW") &&
                !cast.contains("; $id:") &&
                !Regex("\\b"+Regex.escape(id)+"\\b",RegexOption.IGNORE_CASE).containsMatchIn(support)
        }
        return base.copy(cast=ShortTransitions.canonicalCast(cast)+extra.joinToString("") { "; $it" },lines=lines)
    }
    fun prompt(events:JSONArray):String {
        validate(events)
        return (0 until events.length()).joinToString("; ") { i ->
            val e=events.getJSONObject(i)
            "${String.format(java.util.Locale.ROOT,"%.2f",e.getDouble("start"))}-${String.format(java.util.Locale.ROOT,"%.2f",e.getDouble("end"))}s ${e.getString("type")} ${e.getString("speaker")}: ${e.getString("text")} [${e.getString("level")}, lip-sync=${e.getBoolean("lipSync")}]"
        }
    }
}
