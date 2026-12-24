package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale
import java.text.BreakIterator

/** Narrow, observable state transitions. Unknown state is never evidence of a transfer. */
internal object ShortCausal {
    private val speaker=Regex("""(?i)(?<![a-z])(?:PIA|SUPPORT|NARRATOR|SFX|MUSIC|ENV|นายเปีย|ผู้บรรยาย)\s*[:：]""")
    fun visualOnly(text:String)=!speaker.containsMatchIn(text)
    fun separate(input:JSONObject) {
        for(i in 1..4) {
            val key="beat$i"
            val action=input.getString(key).trim()
            val line=input.getString("speech$i").trim()
            // Strip only an exact duplicate of an already authorized spoken line.
            val clean=if(speaker.containsMatchIn(action) && line.contains(':') && line.substringAfter(':').isNotBlank() &&
                action.startsWith(line) && action.getOrNull(line.length)?.let { it.isWhitespace() || it in "!?.,…" }==true)
                action.drop(line.length).trimStart { it.isWhitespace() || it in "!?.,…" } else action
            require(clean.isNotBlank() && visualOnly(clean) && visualOnly(input.getString("start$i")) &&
                visualOnly(input.getString("end$i"))) { "แยกบทพูดออกจากภาพจังหวะ $i" }
            input.put(key,clean)
        }
    }
    private val denial=Regex("""\b(?:never|without|not|no|almost|tries to|pretends to|fails to|might|if|[a-z]+n't)\b|ไม่|เกือบ|แกล้ง|พยายาม""")
    private val actor=Regex("""\b(?:pia|he|she|support|man|woman|child|vendor)\b|นายเปีย|เขา|เธอ|เด็ก|แม่ค้า""")
    private val hand=Regex("""\bhands?\b|ในมือ|มือของ""")
    private val interjection=Regex("""(?:อุ๊ย|อุ้ย|อ้าว|ว้า|เฮ้ย|โอ๊ย|เอ๊ะ|อ๊ะ|โธ่|แตก)[!?.…\s]*""")
    fun weakSpeech(lines:List<String>)=lines.size>=2 && lines.all { interjection.matches(it.trim()) }
    fun thaiWords(text:String):Set<String> {
        val it=BreakIterator.getWordInstance(Locale("th"))
        it.setText(text)
        val words=mutableSetOf<String>()
        var start=it.first()
        while(true) {
            val end=it.next()
            if(end==BreakIterator.DONE) break
            val word=text.substring(start,end)
            if(word.length>=2 && word.all { c->c in 'ก'..'๙' } && word !in setOf("นาย","เปีย","และ","แล้ว","จาก","บน","ของ","ที่")) words.add(word)
            start=end
        }
        return words
    }

    data class Evidence(val accident:Boolean=false,val result:Boolean=false,val repeated:Boolean=false,
        val conflicts:Map<Int,String> = emptyMap())

    fun inspect(input:JSONObject?):Evidence {
        if(input==null) return Evidence()
        fun get(key:String)=input.optString(key).trim().lowercase(Locale.ROOT)
        val prop=get("prop")
        if(prop.isBlank() || prop.length>160) return Evidence()
        val noun="(?<![a-z])"+Regex.escape(prop)+"(?![a-z]|\\s+(?:lid|handle|cap)\\b)"
        val ref=Regex(noun)
        val obj="(?:the |a |his |her )?$noun"
        val drop=Regex("""(?:\b(?:drops?|fumbles?) $obj|\blets $obj slip|ทำ$obj(?:หล่น|ตก)|ปล่อย$obj|$noun (?:slips|falls))""")
        val put=Regex("""(?:\b(?:puts?|places?|sets?) (?:down )?$obj|วาง$obj)""")
        val lift=Regex("""(?:\b(?:picks? up|grabs?|lifts?|takes?) $obj|(?:หยิบ|ยก|คว้า)$obj)""")
        val breakage=Regex("""$noun(?: (?:shatters|breaks apart|cracks open|is shattered|splits in two)\b|แตก(?:ละเอียด|ออก|เป็นชิ้น)?)""")
        val intact=Regex("""$noun(?: (?:is |remains )?(?:intact|unbroken)\b|ยังสมบูรณ์|ไม่แตก)""")
        val brokenSpeech=get("speech4").substringAfter(":").trim().trimEnd('!','?','.') in listOf("ไม่แตก","ยังไม่แตก")
        val conflicts=mutableMapOf<Int,String>()
        var firstDrop=false
        var recovered=false
        var placed=false
        var broken=false
        var repeated=false
        var result=false
        for(i in 1..4) {
            val action=get("beat$i")
            val start=get("start$i")
            val end=get("end$i")
            val from=get("place"+(i-1))
            val to=get("place$i")
            val valid=!denial.containsMatchIn(action)
            val falls=valid && drop.containsMatchIn(action)
            val picks=valid && lift.containsMatchIn(action)
            val sets=valid && put.containsMatchIn(action)
            val breaksNow=valid && breakage.containsMatchIn(action)
            val endsBroken=!denial.containsMatchIn(end) && breakage.containsMatchIn(end)
            if(i==1) firstDrop=falls && actor.containsMatchIn(action) && hand.containsMatchIn(from) &&
                ref.containsMatchIn(start) && to.isNotBlank() && !hand.containsMatchIn(to) && from!=to &&
                (action.contains(to) || end.contains(to) && ref.containsMatchIn(end))
            if(i>1 && falls && firstDrop && !picks && to==get("place1")) repeated=true
            if(placed && falls && !picks && from==to && from.isNotBlank() && !hand.containsMatchIn(from))
                conflicts[i]="วางสิ่งของแล้ว ต้องระบุการหยิบหรือเหตุที่ทำให้ตกอีกครั้ง"
            if(broken && (picks || sets || intact.containsMatchIn(end)) && !action.contains("pieces") && !action.contains("เศษ"))
                conflicts[i]="สิ่งของแตกแล้ว ตรวจสภาพก่อนใช้งานต่อ"
            if(breaksNow && intact.containsMatchIn(end) || endsBroken && intact.containsMatchIn(action))
                conflicts[i]="การแตกขัดกับสภาพสิ่งของท้ายจังหวะ"
            if(i==4 && (breaksNow || endsBroken) && brokenSpeech) conflicts[i]="บทพูดท้ายเรื่องขัดกับสภาพสิ่งของ"
            if(i==4 && firstDrop && recovered && !broken && !repeated && !falls && (sets || placed) &&
                (breaksNow || endsBroken && ref.containsMatchIn(action)) && conflicts.isEmpty() &&
                to.isNotBlank() && !hand.containsMatchIn(to)) result=true
            if(picks && hand.containsMatchIn(to)) recovered=true
            if(picks || falls) placed=false
            if(sets) placed=true
            if(breaksNow || endsBroken) broken=true
        }
        return Evidence(firstDrop,result,repeated,conflicts)
    }
}
