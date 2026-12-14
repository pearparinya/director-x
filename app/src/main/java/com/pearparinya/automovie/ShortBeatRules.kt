package com.pearparinya.automovie

/** Observable bilingual patterns only. Never infer a missing event from a caption or title. */
internal object ShortBeatRules {
    private val thai=Regex("[ก-๙]")
    private val english=Regex("[A-Za-z]{2,}")
    fun language(text:String)=when {
        thai.containsMatchIn(text) && english.containsMatchIn(text.replace("PIA","")) -> "ไทยและอังกฤษ"
        thai.containsMatchIn(text) -> "ไทย"
        english.containsMatchIn(text) -> "อังกฤษ"
        else -> "ไม่พบข้อความ"
    }
    private val split=Regex("""[;.!?。,\n]|\b(?:but|then|and)\b|แต่กลับ|จากนั้น""",RegexOption.IGNORE_CASE)
    private val negated=Regex("""\b(?:no|not|never|without|cannot|doesn't|didn't|isn't|can't|won't)\b|ไม่|มิได้|ห้าม|ไร้""",RegexOption.IGNORE_CASE)
    private val actor=Regex("""\b(?:pia|he|she|man|woman|boy|girl|vendor|child|father|mother|neighbor|support|cat|dog)\b|นายเปีย|เขา|เธอ|เด็ก|แม่ค้า|พ่อค้า|ตัวละคร|ชาย|หญิง|แมว|สุนัข""",RegexOption.IGNORE_CASE)
    private val opening=Regex("""\b(?:notices|hears|tries|looks|holds|sees|stops|opens|reaches|checks|finds|asks|points|searches|prepares|spots|discovers|observes|inspects|pauses|halts|realizes|catches|grabs|quickly grabs)\b|สังเกตเห็น|สังเกต|เห็น|ได้ยิน|พยายาม|มอง|หยุด|เปิด|เอื้อม|ตรวจดู|พบ|ถาม|ชี้|ค้นหา|เตรียม|ชะงัก|สะดุ้ง|รีบคว้า|รู้ตัวว่า""",RegexOption.IGNORE_CASE)
    private val outcome=Regex("""\b(?:returns?|restores?|fix(?:es|ed)|resolves?|finishes|completes|settles|repairs?|clears|accepts|recognizes|adjusts|pulls .{1,45}(?:up|back)|puts .{1,45}back|reveals|unlocks|closes)\b|ส่งคืน|คืนให้|คืนที่|แก้ไข|แก้ปัญหา|ซ่อม|จัด.{0,25}เข้าที่|ดึง.{1,35}(?:ขึ้น|กลับ)|เก็บ.{1,35}เข้าที่|ทำ.{0,25}เสร็จ|ปิด.{1,25}ลง|เฉลย|ปลดล็อก""",RegexOption.IGNORE_CASE)
    private val feeling=Regex("""\b(?:smil(?:e|es|ing|ed)|laugh(?:s|ing|ed)?|chuckl(?:e|es|ing)|surprised|calm|tender|confused|flinches|determination|recognition|satisfaction|relie(?:f|ved)|grins?|disbelief|embarrassed|awkwardly|awkward|blush(?:es|ing)|ashamed|panicked|mortified|startled|shocked|gasps|sighs|sighed|sighing)\b|ยิ้ม|หัวเราะ|กลั้นขำ|ตกใจ|สะดุ้ง|ประหลาดใจ|เขิน|หน้าแดง|อาย|โล่งใจ|โล่งอก|ถอนหายใจ|ตื่นตระหนก|ช็อก|ผงะ""",RegexOption.IGNORE_CASE)
    private fun matches(text:String,pattern:Regex,needsObject:Boolean):Boolean {
        return text.split('.', '!', '?', '。', '\n', ';').any { sentence ->
            var subject=false
            split.split(sentence).any { part ->
                val who=actor.find(part)
                val hit=pattern.find(part)
                // In "PIA smiles and returns the key to the vendor", vendor is the
                // recipient. It must not replace the subject of a coordinated verb.
                val inherited=subject && hit!=null && part.substring(0,hit.range.first).isBlank()
                if(who!=null && (hit==null || who.range.first<=hit.range.first)) subject=true
                if(hit==null || !subject || negated.containsMatchIn(part) || (!inherited && who!=null && who.range.first>hit.range.first)) false
                else {
                    val tail=part.substring(hit.range.last+1).trim()
                    !needsObject || hit.value.endsWith("ขึ้น") || hit.value.endsWith("กลับ") ||
                        hit.value.endsWith("เข้าที่") || hit.value.endsWith("เสร็จ") || hit.value.endsWith(" up") ||
                        hit.value.endsWith(" back") || (tail.count { it.isLetter() }>=2 &&
                        !opening.matches(tail) && !feeling.matches(tail) && !outcome.matches(tail))
                }
            }
        }
    }
    // Require both the physical event and its immediate reaction.
    private val reactionEvent=Regex("""\b(?:drops|spills|knocks over)\s+(?:his |her |the |a |an )?[\p{L} -]{2,45}\s+in (?:shock|surprise|alarm)\b|ตกใจจนทำ.{1,25}(?:หล่น|หก|ตก)""",RegexOption.IGNORE_CASE)
    fun hook(text:String)=matches(text,opening,true) || matches(text,reactionEvent,false)
    fun payoff(text:String)=matches(text,outcome,true)
    // A discovery must resolve the contents of the same named prop in the setup.
    fun payoff(first:String,last:String,prop:String):Boolean {
        if(payoff(last)) return true
        val name=prop.trim()
        if(name.length !in 2..60 || !hook(first) || negated.containsMatchIn(first) ||
            negated.containsMatchIn(last) || !actor.containsMatchIn(last)) return false
        val noun=Regex.escape(name)
        val ref=Regex("""(?<![a-z])$noun(?![a-z])""",RegexOption.IGNORE_CASE)
        if(!ref.containsMatchIn(first)) return false
        val discovery=Regex("""(?:\b(?:discovers|finds) (?:that )?(?:the $noun|it) is empty|พบว่า${noun}ว่างเปล่า)(?=$|[,!.]| and |แล้ว|และ)""",RegexOption.IGNORE_CASE)
        val found=discovery.find(last) ?: return false
        val before=last.take(found.range.first)
        if(!actor.containsMatchIn(before) || Regex("""[.!?;]|\b(?:if|might|pretends|wonders|imagines)\b""",RegexOption.IGNORE_CASE).containsMatchIn(before)) return false
        return ref.containsMatchIn(found.value) ||
            Regex("""(?:the )?$noun(?: on the [a-z ]{1,35})?,\s*$""",RegexOption.IGNORE_CASE).containsMatchIn(before) && ref.containsMatchIn(before)
    }
    /** The last frame may show a completed result, but never credit an unrelated prop. */
    fun ending(first:String,last:String,end:String,prop:String):Boolean {
        if(payoff(first,last,prop)) return true
        if(ShortLocalSemantic.resolvedPlacement(first,last,end,prop)) return true
        val name=prop.trim()
        if(name.length !in 2..60 || !hook(first) || negated.containsMatchIn(end)) return false
        val ref=Regex("(?<![a-z])"+Regex.escape(name)+"(?![a-z])",RegexOption.IGNORE_CASE)
        if(!ref.containsMatchIn(first) || !ref.containsMatchIn(last) || !ref.containsMatchIn(end)) return false
        // The end frame supplements the final action, not an unrelated invented event.
        return payoff(first,end,prop) && !negated.containsMatchIn(last)
    }
    fun emotion(text:String)=matches(text,feeling,false)

    // Narrow contradiction checks. State equality alone cannot establish physical continuity.
    private val impossible=listOf(
        Regex("""\b(?:both hands (?:are )?(?:full|occupied)|holding .{1,30}in both hands)\b|มือทั้งสองข้างไม่ว่าง|ถือ.{1,30}ด้วยมือทั้งสอง""",RegexOption.IGNORE_CASE) to
            Regex("""\b(?:with (?:his |her )?free hand|with a free hand)\b|ใช้มือที่ว่าง""",RegexOption.IGNORE_CASE),
        Regex("""\b(?:empty hands|empty-handed)\b|มือเปล่า""",RegexOption.IGNORE_CASE) to
            Regex("""\b(?:still holding|continues holding)\b|ยังคงถือ""",RegexOption.IGNORE_CASE)
    )
    fun conflict(start:String,action:String):Boolean {
        val first=action.substringBefore(";")
        if(Regex("""puts down|releases|sets down|วาง|ปล่อย""",RegexOption.IGNORE_CASE).containsMatchIn(first)) return false
        return impossible.any { (state,move)->state.containsMatchIn(start) && move.containsMatchIn(first) }
    }
    fun conflicts(scenes:org.json.JSONArray)=(0 until scenes.length()).filter { i->
        val s=scenes.getJSONObject(i)
        conflict(s.optString("start_state"),s.optString("action"))
    }
    fun caption(text:String):String {
        val seen=mutableSetOf<String>()
        return Regex("""#[\p{L}\p{M}\p{N}_]+""").replace(text) {
            if(seen.add(it.value.lowercase(java.util.Locale.ROOT))) it.value else ""
        }.replace(Regex(" +\n"),"\n").replace(Regex(" {2,}")," ").trim()
    }
}
