package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Conservative cross-beat state evidence, not a general natural-language simulator. */
internal object ShortStoryEvidence {
    private fun get(x:JSONObject,k:String)=x.optString(k).trim().lowercase(Locale.ROOT)
    private val hand=Regex("""^(?:pia|hands?|his hands?|นายเปีย|มือ|ในมือ)$""")
    private val ground=Regex("""^(?:the )?(?:floor|ground|พื้น|บนพื้น)$""")
    private val negative=Regex("""\b(?:never|not|pretends to|might|imagines|tries to)\b|ไม่ได้|แกล้ง""")
    private val failure=Regex("""\b(?:misses|fails|spill(?:s|ing|ed)|leak(?:s|ing|ed)|breaks|collapses|gets stuck)\b|พลาด|หก|รั่ว|แตก""")
    private val explicitCause=Regex("""\b(?:because|due to|through|from|caused by|so that)\b|เพราะ|เนื่องจาก|ผ่าน""")
    private val successSpeech=setOf("สำเร็จ","สำเร็จแล้ว","เรียบร้อยแล้ว","เรียบร้อย","ทำได้แล้ว")
    private fun ref(prop:String)=Regex("(?<![a-z])"+Regex.escape(prop)+"(?![a-z])")
    private fun complete(x:JSONObject)=(1..4).all { get(x,"beat$it").isNotBlank() }
    fun negativePayoff(x:JSONObject):Boolean {
        if(!complete(x)) return false
        val prop=get(x,"prop")
        if(prop.length !in 2..60) return false
        val name=ref(prop)
        val opening=get(x,"beat1")
        val cause=get(x,"beat2")
        val attempt=get(x,"beat3")
        val result=get(x,"beat4")
        val end=get(x,"end4")
        // Credit a failed attempt only with an explicit link to the established obstacle,
        // an observable consequence and matching final evidence, not a reaction alone.
        if(!name.containsMatchIn(opening) || !name.containsMatchIn(cause) ||
            !name.containsMatchIn(attempt) || !name.containsMatchIn(result) ||
            !failure.containsMatchIn(cause) || !failure.containsMatchIn(result) ||
            !explicitCause.containsMatchIn(result) || negative.containsMatchIn(result) ||
            !name.containsMatchIn(end) || !failure.containsMatchIn(end)) return false
        return failure.findAll(cause).map { it.value.take(4) }.any { stem ->
            failure.findAll(result).any { it.value.startsWith(stem) }
        }
    }
    fun issues(x:JSONObject):List<JSONObject> {
        if(!complete(x)) return emptyList()
        val result=mutableListOf<JSONObject>()
        fun add(code:String,field:String,i:Int,evidence:String,correction:String) {
            result.add(JSONObject().put("code",code).put("severity","CRITICAL").put("field",field)
                .put("beat",i).put("evidence",evidence).put("correction",correction))
        }
        val prop=get(x,"prop")
        val name=ref(prop)
        // Explicitly track a second held noun from the opening until a release is shown.
        val held=Regex("""\b(?:pia|he) (?:[^.;]{0,60} )?holding (?:an? |the )?(?:empty |full |small |large )?([a-z]+)\b""")
            .find(get(x,"start1"))?.groupValues?.get(1)
        var secondary=held?.takeIf { it!=prop && prop.isNotBlank() }
        for(i in 1..4) {
            val action=get(x,"beat$i")
            val end=get(x,"end$i")
            val speech=get(x,"speech$i").substringAfter(":").trim().trimEnd('!','?','.')
            val second=secondary
            if(second!=null) {
                val release=Regex("""\b(?:puts?|sets?|places?|drops?|releases?)\b[^.;]{0,35}"""+Regex.escape(second)+"""\b""")
                if(release.containsMatchIn(action) && !negative.containsMatchIn(action)) secondary=null
                else if(name.containsMatchIn(action) &&
                    Regex("""\b(?:with both hands|using both hands|in both hands)\b""").containsMatchIn(action))
                    add("SECONDARY_HAND_CONFLICT","beat$i",i,action,"Show how the previously held object is released before using both hands for another object.")
            }
            if(prop.isNotBlank() && hand.matches(get(x,"place"+(i-1))) && ground.matches(get(x,"place$i")) &&
                name.containsMatchIn(action) && name.containsMatchIn(end)) {
                val release=Regex("""\b(?:drops?|puts?|places?|sets?|lowers?|releases?|throws?|falls?|lands?|slips?)\b|วาง|ปล่อย|ตก|หล่น""")
                if(!release.containsMatchIn(action) && Regex("""\b(?:tips?|pours?|tilts?)\b|เท""").containsMatchIn(action))
                    add("UNSHOWN_PROP_RELEASE","beat$i",i,action,"Pouring or tipping does not establish that the container reached the ground. Show its release or preserve its holder in the final frame.")
            }
            if(speech.removeSuffix("ครับ").removeSuffix("ค่ะ").trim() in successSpeech && failure.containsMatchIn(action) &&
                !Regex("""\b(?:finally|successfully|then (?:fixes|repairs|fills))\b|จนสำเร็จ""").containsMatchIn(action))
                add("DIALOGUE_OUTCOME_CONFLICT","speech$i",i,speech,"Match the spoken claim to the actual result; if intended as irony, explicitly show that delivery and reaction.")
        }
        return result
    }
}
