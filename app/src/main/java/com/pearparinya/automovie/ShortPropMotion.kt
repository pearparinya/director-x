package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Textual evidence only. Ambiguous references stay in review. */
internal object ShortPropMotion {
    private fun norm(s:String)=s.trim().trimEnd('.').lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private fun word(s:String)=Regex("(?<![a-z])"+Regex.escape(s)+"(?![a-z])")
    private val transfer=Regex("""\b(?:pick(?:s|ed)? up|put(?:s)?(?: down)?|set(?:s)?(?: down)?|takes?|took|grabs?|snatches|lift[s]?|raise[s]?|move[s]?|hand[s]?|pass(?:es)?|give[s]?|gave|return[s]?|bring[s]?|carr(?:y|ies)|place[s]?|drop[s]?|throw[s]?|toss(?:es)?|catch(?:es)?|pull[s]?|push(?:es)?|slide[s]?|tip[s]?|pour[s]?|knock[s]?|kick[s]?|remove[s]?|release[s]?|deliver[s]?|drag[s]?|collect[s]?|steal[s]?|tuck[s]?|lower[s]?|tug[s]?|send[s]?|fling[s]?|scoop[s]? up|run[s]? off with|walk[s]? away with|pick[s]?)\b""")
    private val self=Regex("""^(?:falls?|drops?|flies|lands?|rolls?|slides?|tumbles?|spills?|slips?|bounces?|moves?|tips?)\b""")
    private val denied=Regex("""\b(?:never|no|not|without|can['’]t|won['’]t|[a-z]+n['’]t|tries to|attempts to|pretends to|fails to|about to|reaches? (?:down |out |over )?to pick up)\b""")
    private val thai=Regex("""(?:หยิบ|คว้า|ยก|เคลื่อน|ขยับ|ดึง|วาง|ส่ง|โยน|ปล่อย|ผลัก|ย้าย|คาบ|งับ|ลาก|นำ|เก็บ|รับ|คืน|ยื่น|เท)""")
    private val split=Regex("""[.;!?]|\b(?:and then|then|but|and)\b""")
    private val modifier=Regex("""^(?:(?:the|his|her|my|your|their|its|a|an|this|that|up|down|back|over|out|off|away)\s+)*""")
    private fun moved(input:JSONObject,i:Int,prop:String):Boolean {
        val start=norm(input.optString("start$i"))
        val action=norm(input.optString("beat$i"))
        // Perception verbs take a bare infinitive ("watches ... snatch").
        // Bind actor, exact direct object and source before accepting that construction.
        if(ShortReclaimedProp.witnessed(input,i) || ShortContentChange.placement(input,i)) return true
        val name=word(prop)
        val noun=prop.substringAfterLast(' ')
        val head=word(noun)
        val anchored=name.containsMatchIn(start) && head.findAll(start).count()==1
        val alias=anchored && noun.matches(Regex("[a-z]{3,}")) && !prop.contains(" of ") &&
            !prop.contains(" and ") && head.findAll(action).count()==1
        // Accept "it" only for an isolated, explicitly identified subject in the start state.
        val pronoun=anchored && start.removePrefix("the ").let { s ->
            s==prop || s=="$prop is on the "+norm(input.optString("place"+(i-1))) ||
                s=="$prop is on "+norm(input.optString("place"+(i-1)))
        }
        val refs=listOfNotNull(name,if(alias) head else null,if(pronoun) word("it") else null)
        // Keep coordinated placement in its original sentence: splitting on "and"
        // otherwise loses the actor and the preceding seated position.
        if(norm(input.optString("place$i")) in setOf("ground","floor","the ground","the floor") &&
            Regex("""\b(?:hand|hands)\b""").containsMatchIn(norm(input.optString("place"+(i-1)))) &&
            anchored && action.split(Regex("""[.!?;]""")).any { sentence ->
                val clause=sentence.trim()
                !denied.containsMatchIn(clause) &&
                    Regex("""^(?:pia|nai pia|he|she|the man|the woman)\s+(?:(?:gives up and )?(?:sits|kneels) on (?:the )?(?:ground|floor)(?:,\s*|\s+and\s+))?(?:puts?|places?|sets?|placing|putting|setting)\s+(?:the |his |her |a )?(?:(?:bent|broken|wet|dirty|damaged|old) )?${Regex.escape(prop)}\s+(?:on (?:the )?(?:ground|floor)|beside (?:him|her))\s*$""").matches(clause) &&
                    (Regex("""\bon (?:the )?(?:ground|floor)$""").containsMatchIn(clause) ||
                        Regex("""\b(?:sits|kneels) on (?:the )?(?:ground|floor)\b""").containsMatchIn(clause))
            }) return true
        return action.split(split).any { raw ->
            val clause=raw.trim()
            if(denied.containsMatchIn(clause)) return@any false
            val escaped=Regex.escape(prop)
            if(Regex("""^(?:nai pia|pia|he|she|นายเปีย) (?:accidentally )?(?:lets (?:the )?$escaped slip|fumbles (?:the )?$escaped onto)\b""").containsMatchIn(clause) ||
                Regex("""^(?:นายเปีย|เขา|เธอ)ทำ$escaped(?:หล่น|ตก)""").containsMatchIn(clause)) return@any true
            if(prop.any { it in '\u0E00'..'\u0E7F' } && !clause.contains("ไม่") && !clause.contains("ไม่ได้")) {
                val at=clause.indexOf(prop)
                if(at>0 && thai.findAll(clause.substring(0,at)).any { it.range.first>0 && it.range.last==at-1 }) return@any true
            }
            refs.any refLoop@{ ref ->
                val body=clause.removePrefix("the ").removePrefix("a ")
                val subject=ref.find(body)
                if(subject!=null && subject.range.first==0 && self.containsMatchIn(body.substring(subject.range.last+1).trimStart())) return@refLoop true
                transfer.findAll(clause).any verbLoop@{ verb ->
                    if(verb.range.first==0 || !clause[verb.range.first-1].isWhitespace()) return@verbLoop false
                    val obj=clause.substring(verb.range.last+1).trimStart().replaceFirst(modifier,"")
                    val match=ref.find(obj)
                    match!=null && match.range.first==0 &&
                        !Regex("""^\s+(?:lid|handle|label|cover|cap|strap|shadow)\b|^['’]s""").containsMatchIn(obj.substring(match.range.last+1))
                }
            }
        }
    }
    fun missing(input:JSONObject):Set<Int> {
        val prop=norm(input.optString("prop"))
        if(prop.isEmpty()) return emptySet()
        return (1..4).filter { i ->
            val from=norm(input.optString("place"+(i-1)))
            val to=norm(input.optString("place$i"))
            from.isNotEmpty() && to.isNotEmpty() && from!=to && !moved(input,i,prop)
        }.toSet()
    }
    // A stale intermediate label can contradict both original boundary frames.
    private fun confirmedBoundary(source:JSONObject,answer:JSONObject,i:Int,label:String):Boolean {
        if(i>=4 || label.isBlank()) return false
        val old=norm(source.optString("place$i"))
        if(old.isBlank() || old==label) return false
        val prop=word(norm(source.getString("prop")))
        val original=word(old)
        val corrected=word(label)
        return listOf("end$i","start"+(i+1)).all { key ->
            val frame=norm(source.optString(key))
            frame==norm(answer.optString(key)) && prop.containsMatchIn(frame) &&
                corrected.containsMatchIn(frame) && !original.containsMatchIn(frame) && !denied.containsMatchIn(frame)
        }
    }
    // Never erase a transfer just to satisfy the gate.
    fun protect(source:JSONObject,answer:JSONObject) {
        for(i in missing(source)) {
            val incoming="place"+(i-1)
            val outgoing="place$i"
            if(i>1 && norm(answer.optString(incoming))!=norm(source.optString(incoming))) {
                val label=norm(answer.optString(incoming))
                val frame=norm(answer.optString("start$i"))
                if(label.isBlank() || !word(label).containsMatchIn(frame)) answer.put(incoming,source.getString(incoming))
            }
            if(norm(answer.optString(outgoing))==norm(answer.optString(incoming))) {
                val unchanged=(listOf("start$i","beat$i","end$i")).all { norm(source.optString(it))==norm(answer.optString(it)) }
                val label=norm(answer.optString(outgoing))
                if((unchanged && !confirmedBoundary(source,answer,i,label)) || label.isBlank() || !word(label).containsMatchIn(norm(answer.optString("end$i")))) {
                    answer.put(incoming,source.getString(incoming))
                    answer.put(outgoing,source.getString(outgoing))
                }
            }
        }
    }
    fun detail(post:JSONObject,indices:Set<Int>):String {
        val input=post.optJSONObject("writerInput") ?: return ""
        if(input.optString("prop").isBlank()) return ""
        return indices.joinToString("") { i ->
            "\nจังหวะ $i • "+input.optString("prop")+" • "+input.optString("place"+(i-1))+" → "+input.optString("place$i")+
                "\nการกระทำ  "+input.optString("beat$i")
        }
    }
}
