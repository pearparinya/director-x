package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Writer supplies the result of every action. Legacy snapshots remain readable unchanged. */
internal object ShortTransitions {
    val ends=(1..4).map { "end$it" }
    private fun normalized(text:String)=text.trim().trimEnd('.').lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    fun validate(input:JSONObject) {
        for(i in 1..4) {
            val result=input.optString("end$i")
            require(input.opt("end$i") is String && result.length in 2..1500 &&
                ShortBeatRules.language(result)!="ไม่พบข้อความ") { "ข้อมูล AI ไม่ครบ: end$i" }
            if(i<4) require(normalized(result)==normalized(input.optString("start"+(i+1)))) {
                "สถานะไม่ตรงกัน end$i กับ start"+(i+1)
            }
        }
    }

    // A change of holder or location needs an explicit reference to the prop in the action.
    val ledger=listOf("prop","place0","place1","place2","place3","place4")
    fun missingMoves(input:JSONObject):Set<Int> {
        val prop=input.optString("prop").trim()
        if(prop.isEmpty()) return emptySet()
        val word=Regex("(?<![A-Za-z])"+Regex.escape(prop)+"(?![A-Za-z])",RegexOption.IGNORE_CASE)
        return (1..4).filter { i ->
            val before=normalized(input.optString("place"+(i-1)))
            val after=normalized(input.optString("place$i"))
            val move=input.optString("beat$i")
            before.isNotEmpty() && after.isNotEmpty() && before!=after &&
                (!word.containsMatchIn(move) || denied.containsMatchIn(move))
        }.toSet()
    }

    private val dog=Regex("""\b(?:dog|puppy|hound)\b|สุนัข|หมา(?!ย)""",RegexOption.IGNORE_CASE)
    private val cat=Regex("""\b(?:cat|kitten)\b|แมว""",RegexOption.IGNORE_CASE)
    private val person=Regex("""\b(?:person|human|man|woman|boy|girl|owner|trainer|vendor|child|handler|neighbor)\b|เจ้าของ|คนขาย|ผู้ชาย|ผู้หญิง""",RegexOption.IGNORE_CASE)
    fun canonicalCast(value:String):String {
        val support=value.substringAfter("; SUPPORT: ","").substringBefore("; DOG:").substringBefore("; CAT:")
        if(support.isBlank() || person.containsMatchIn(support)) return value
        val kind=when {
            dog.containsMatchIn(support) && !cat.containsMatchIn(support)->"DOG"
            cat.containsMatchIn(support) && !dog.containsMatchIn(support)->"CAT"
            else->return value
        }
        // Drop only the generic descriptor injected by the previous audio planner.
        val generic=if(kind=="DOG") "small brown domestic dog" else "small orange domestic cat"
        val marker="; $kind:"
        return if(value.substringAfterLast(marker,"").trim()=="$generic, same markings throughout")
            value.substringBeforeLast(marker) else value
    }

    private val clothes=Regex("""\b(shorts|pants|trousers)\b|กางเกง""",RegexOption.IGNORE_CASE)
    private val resting=Regex("""\b(rock|stone|bench|table|ground|chair)\b|ก้อนหิน|บนโต๊ะ|บนเก้าอี้|บนพื้น""",RegexOption.IGNORE_CASE)
    private val wearing=Regex("""\b(wearing|head|muzzle|mouth|teeth)\b|คลุมหัว|ศีรษะ|ในปาก|คาบ""",RegexOption.IGNORE_CASE)
    private val taking=Regex("""\b(grabs?|snatches|picks up|takes|seizes|bites|tugs|pulls|lifts|scoops up|runs off with|steals|puts|slips|lands|falls|flies|drapes|catches)\b|คาบ|งับ|คว้า|ฉก|หยิบ|ลาก|สวม|ตก|ปลิว""",RegexOption.IGNORE_CASE)
    private val denied=Regex("""\b(never|not|without|doesn't)\b|ไม่(?:ได้)?(?:คาบ|งับ|หยิบ)""",RegexOption.IGNORE_CASE)

    // Conservative check for the observed jump. Do not infer unseen events from the caption.
    fun jumps(post:JSONObject):Set<Int> {
        val input=post.optJSONObject("writerInput")
        val scenes=post.getJSONArray("scenes")
        val result=mutableSetOf<Int>()
        if(input!=null) result.addAll(missingMoves(input))
        var restingAt:Int?=null
        fun step(index:Int,start:String,action:String,end:String) {
            if(clothes.containsMatchIn(start) && resting.containsMatchIn(start) && !wearing.containsMatchIn(start)) restingAt=index
            if(clothes.containsMatchIn(action) && taking.containsMatchIn(action) && !denied.containsMatchIn(action)) restingAt=null
            val source=restingAt
            if(source!=null && clothes.containsMatchIn(end) && (dog.containsMatchIn(end)||cat.containsMatchIn(end)) && wearing.containsMatchIn(end)) {
                result.addAll(source..index)
                restingAt=null
            }
        }
        if(input!=null && (1..4).all { input.has("beat$it") && input.has("start$it") }) {
            for(i in 1..4) step(i,input.getString("start$i"),input.getString("beat$i"),
                input.optString("end$i",input.optString("start"+(i+1))))
        } else {
            var first=1
            for(i in 0 until scenes.length()) {
                val row=scenes.getJSONObject(i)
                val count=row.optString("action").split("; then ").size
                step(first,row.optString("start_state"),row.optString("action"),row.optString("end_state"))
                if(first in result) result.addAll(first until first+count)
                first+=count
            }
        }
        return result
    }

    fun links(fields:MutableSet<String>,index:Int) {
        if(index !in 1..4) return
        fields.add("beat$index")
        fields.add("speech$index")
        fields.add("end$index")
        fields.add("place$index")
        if(index<4) fields.add("start"+(index+1))
        if(index>1) {
            fields.add("start$index")
            fields.add("end"+(index-1))
        }
    }

    fun changes(raw:JSONObject,merged:JSONObject,base:JSONObject?):String {
        if(base==null) return ""
        val prior=base.optJSONObject("writerInput")
        val restored=merged.keys().asSequence().filter { merged.opt(it)!=raw.opt(it) }.sorted().toList()
        val changed=merged.keys().asSequence().filter { prior!=null && prior.has(it) && prior.opt(it)!=merged.opt(it) }.sorted().toList()
        return "ปรับจริง "+changed.joinToString().ifEmpty { "ไม่มีข้อมูลเปลี่ยน" }+
            "\nคงค่าต้นฉบับ "+restored.joinToString().ifEmpty { "ไม่มีการคืนค่า" }
    }
}
