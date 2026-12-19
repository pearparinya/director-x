package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Ordered action/frame evidence. A writer's assertion is not itself a verified result. */
internal object ShortStructuredEvidence {
    const val key="causalEvidence"
    data class Chain(val entity:String,val obstacleBeat:Int,val responseBeat:Int,val resultBeat:Int,
        val obstacle:String,val response:String,val outcome:String,val before:String,val after:String)
    private fun norm(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private fun contains(text:String,quote:String)=quote.length>=8 && norm(text).contains(norm(quote))
    fun parse(input:JSONObject):Chain? {
        val raw=input.optString(key)
        if(raw.isBlank() || raw.length>2500) return null
        return runCatching {
            val e=JSONObject(raw)
            val c=Chain(e.getString("entity"),e.getInt("obstacleBeat"),e.getInt("responseBeat"),e.getInt("resultBeat"),
                e.getString("obstacle"),e.getString("response"),e.getString("outcome"),e.getString("before"),e.getString("after"))
            require(c.obstacleBeat in 1..2 && c.responseBeat in 2..3 && c.resultBeat==4 && c.obstacleBeat<c.responseBeat)
            require(c.entity.isNotBlank() && c.entity.length<=60)
            require(contains(input.optString("beat"+c.obstacleBeat),c.obstacle))
            require(contains(input.optString("beat"+c.responseBeat),c.response))
            require(contains(input.optString("beat4"),c.outcome))
            require(contains(input.optString("end"+c.obstacleBeat),c.before))
            require(contains(input.optString("end4"),c.after))
            require(norm(c.before)!=norm(c.after))
            val entity=norm(c.entity)
            require(listOf(c.obstacle,c.response,c.outcome,c.before,c.after).all { Regex("(?<![a-z])"+Regex.escape(entity)+"(?![a-z])").containsMatchIn(norm(it)) })
            c
        }.getOrNull()
    }
    // Narrow independent verification for repair outcomes. Other story classes
    // continue through the existing validators rather than trusting AI self-grades.
    private val defect=Regex("""\b(?:hole|crack|leak(?:s|ing)?|loose|broken|stuck|blocked|torn)\b|รูรั่ว|รอยแตก|ชำรุด|ติดขัด""")
    private val intervention=Regex("""\b(?:plugs?|seals?|patches|covers?|tightens?|repairs?|unblocks?|clears?|untangles?|replaces?)\b|อุด|ปิดรู|ซ่อม|ขันให้แน่น|แก้ปม""")
    private val verified=Regex("""\b(?:stays inside|stops leaking|no longer leaks|holds water|works again|moves freely|opens freely|stays closed|stays tight|remains dry)\b|น้ำไม่รั่ว|น้ำอยู่ภายใน|หยุดรั่ว|เปิดได้|เคลื่อนได้|กลับมาใช้งานได้""")
    private val hypothetical=Regex("""\b(?:might|would|could|pretends|imagines|tries to|hopes|if|never)\b|แกล้ง|จินตนาการ|หวังว่า|พยายาม""")
    /**
     * A separate conservative route for explicit causal revelations, not just repairs.
     * The final action must explicitly refer to the established cause and the result
     * must be independently visible in the final frame. Unsupported claims abstain.
     */
    fun causalPayoff(input:JSONObject):Boolean {
        val c=parse(input) ?: return false
        val parts=listOf(c.obstacle,c.response,c.outcome,c.before,c.after).map(::norm)
        val cause=Regex("""\b(?:because|due to|caused by|as a result of)\b|เพราะ|เนื่องจาก""")
        val uncertain=Regex("""\b(?:not|never|might|would|could|pretends|imagines|tries to|hopes|if|fails? to)\b|ไม่|แกล้ง|จินตนาการ|หวังว่า|พยายาม""")
        if(parts.any { uncertain.containsMatchIn(it) }) return false
        val link=cause.find(parts[2]) ?: return false
        val result=parts[2].substring(0,link.range.first).trim().trimEnd(',')
        val reason=parts[2].substring(link.range.last+1).trim().trimEnd('.')
        if(result.length<12 || reason.length<12) return false
        // Require the explicit cause clause in a previous visible action, not a
        // newly invented explanation, and the result clause in the final frame.
        if(!contains(input.optString("beat"+c.responseBeat),reason) ||
            !contains(c.after,result) || contains(c.before,result)) return false
        if(!norm(input.optString("beat1")).contains(norm(c.entity))) return false
        if(!ShortBeatRules.hook(input.optString("beat1"))) return false
        // A reaction by itself is not an observable change in the affected entity.
        if(ShortBeatRules.emotion(result) && !ShortBeatRules.payoff(result)) return false
        // Do not turn quoted self-grading or generic completion into semantic proof.
        if(!ShortBeatRules.payoff(result)) return false
        return ShortStateTimeline.boundaryErrors(input).isEmpty() &&
            ShortPropMotion.missing(input).isEmpty() && ShortCausal.inspect(input).conflicts.isEmpty() &&
            ShortGroundedReview.issues(input).isEmpty() && ShortStoryEvidence.issues(input).isEmpty()
    }
    fun repairPayoff(input:JSONObject):Boolean {
        val c=parse(input) ?: return false
        val parts=listOf(c.obstacle,c.response,c.outcome,c.before,c.after).map(::norm)
        if(parts.any { hypothetical.containsMatchIn(it) }) return false
        // Negated intervention cannot establish a successful repair. Do not reject valid
        // negative outcome descriptions such as no longer leaks in the result fields.
        if(Regex("""\b(?:not|doesn.t|didn.t|fails? to|without)\b|ไม่|มิได้""").containsMatchIn(parts[1])) return false
        if(!defect.containsMatchIn(parts[0]) || !defect.containsMatchIn(parts[3]) ||
            !intervention.containsMatchIn(parts[1]) || !verified.containsMatchIn(parts[2]) ||
            !verified.containsMatchIn(parts[4])) return false
        return ShortStateTimeline.boundaryErrors(input).isEmpty() && ShortPropMotion.missing(input).isEmpty() && ShortCausal.inspect(input).conflicts.isEmpty() &&
            ShortGroundedReview.issues(input).isEmpty() && ShortStoryEvidence.issues(input).isEmpty()
    }
}
