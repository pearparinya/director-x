package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Evidence for an observed change. The axes describe properties, never individual props.
 * Abstain on ambiguous clauses. A change of polarity can be good or bad for the actor. */
internal object ShortOutcome {
    private val axes=listOf(
        "closed shut locked blocked" to "open unlocked clear",
        "hidden missing covered concealed" to "visible exposed uncovered",
        "wet soaked damp" to "dry",
        "dark unlit dim" to "lit bright glowing",
        "empty drained" to "full filled",
        "dirty dusty stained" to "clean spotless",
        "intact whole sealed" to "split torn cracked broken",
        "loose tangled bent" to "tight straight taut",
        "still stationary stuck" to "moving spinning rolling",
        "apart separated" to "together joined reunited",
        "silent quiet" to "ringing sounding",
        "upright balanced" to "overturned tilted",
        "raw uncut" to "sliced chopped",
        "flat deflated" to "inflated expanded"
    )
    private val opposite=buildMap<String,Set<String>> {
        for((a,b) in axes) {
            for(s in a.split(' ')) put(s,b.split(' ').toSet())
            for(s in b.split(' ')) put(s,a.split(' ').toSet())
        }
    }
    private val denied=Regex("""\b(?:not|never|without|might|may|would|could|if|pretends?|hopes?|imagines?|tries to|fails to|cannot|\w+n['’]t)\b""")
    private val observation=Regex("""\b(?:sees|looks|notices|watches|waits|smiles|laughs|gasps|sighs|stands|hopes|thinks|points|examines|inspects|checks)\b""")
    private val tokens=Regex("[a-z]{3,}")
    private val stop="pia a an on is at to it in by he the his her and with from for into near beside that this over under through toward against while onto now still there then".split(' ').toSet()
    private fun terms(s:String)=tokens.findAll(s).map { it.value }.filterNot { it in stop }.toSet()
    private fun norm(s:String)=s.trim().lowercase(Locale.ROOT)
    private fun named(s:String)=Regex("(?<![a-z])"+Regex.escape(s)+"(?![a-z])")
    private fun state(entity:String,s:String):String? {
        val e=Regex.escape(entity)
        return Regex("""\b$e (?:is |are |remains? |becomes? |turns? |looks? |stays? )?(?:now )?([a-z]+)\b|\b(${opposite.keys.joinToString("|")}) $e\b""")
            .findAll(s).flatMap { it.groupValues.drop(1) }.filter { it in opposite }.distinct().singleOrNull()
    }

    fun changed(x:JSONObject,c:ShortStructuredEvidence.Chain):Boolean {
        val rows=ShortStateTimeline.read(x)
        val e=norm(c.entity)
        val name=named(e)
        if(e.length<2 || e in stop || !ShortBeatRules.hook(rows.first().action) ||
            ShortStateTimeline.boundaryErrors(x).isNotEmpty()) return false
        val actions=rows.map { norm(it.action) }
        if(actions.any { !name.containsMatchIn(it) } || actions.distinct().size!=4 ||
            rows.any { it.before.isBlank() || it.after.isBlank() || it.before==it.after }) return false
        if((actions.drop(1)+rows.map { norm(it.after) }).any { denied.containsMatchIn(it) }) return false
        val before=state(e,norm(c.before)) ?: return false
        val after=state(e,norm(c.after)) ?: return false
        if(after !in opposite.getValue(before) || state(e,norm(c.outcome))!=after ||
            state(e,norm(c.obstacle))!=before || state(e,actions[0])!=before ||
            state(e,norm(rows.last().before))!=before) return false
        // The obstacle's mechanism must be acted upon and its new condition
        // carried through the shared frame into the consequence.
        val response=norm(c.response)
        if(observation.containsMatchIn(response) || !response.startsWith("pia ")) return false
        val anchors=terms(norm(c.obstacle)).intersect(terms(norm(c.before)))
            .intersect(terms(response)).intersect(terms(norm(rows[c.responseBeat-1].after)))
            .intersect(terms(actions.last())) - terms(e) - opposite.keys
        if(anchors.isEmpty()) return false
        val effect=terms(response)-terms(e)-anchors-terms(norm(c.before))
        if(effect.intersect(terms(norm(rows[c.responseBeat-1].after))).intersect(terms(actions.last())).isEmpty()) return false
        return ShortPropMotion.missing(x).isEmpty() && ShortCausal.inspect(x).conflicts.isEmpty()
    }

    // Read explicit per-object statements in shared frames, even for secondary props.
    private val fact=Regex("""\b([a-z]+) is (?:now )?([a-z]+)\b""")
    private val position=Regex("""\b([a-z]+) is (?:on|in|at) (?:the )?([a-z]+(?:'s hand)?)\b""")
    private val motion=Regex("""\b(?:puts?|sets?|moves?|takes?|picks? up|places?|lifts?|passes?|drops?|slides?|carries|rolls?|falls?|lands?|hands? over|releases?)\b""")
    fun conflicts(x:JSONObject):Map<Int,String> {
        val errors=mutableMapOf<Int,String>()
        fun facts(pattern:Regex,s:String)=pattern.findAll(norm(s)).groupBy({it.groupValues[1]},{it.groupValues[2]})
            .mapValues { it.value.distinct().singleOrNull() }
        for(row in ShortStateTimeline.read(x)) {
            val action=norm(row.action)
            for(pattern in listOf(fact,position)) {
                val prior=facts(pattern,row.before)
                for((id,next) in facts(pattern,row.after)) {
                    if(next==null || id in stop) continue
                    val old=prior[id] ?: continue
                    val movement=pattern==position
                    if(movement && old==next) continue
                    if(!movement && opposite[old]?.contains(next)!=true) {
                        if(old==next && state(id,action) in opposite[old].orEmpty() && !denied.containsMatchIn(action))
                            errors[row.number]="$id remains $old in the frame despite the action. Align the result."
                        continue
                    }
                    if(id==norm(x.optString("prop")) && movement && next==norm(row.to).removePrefix("the ") &&
                        ShortContentChange.placement(x,row.number)) continue
                    val shown=action.split(Regex("""[.,;]|\b(?:and|then|but)\b""")).any { clause ->
                        named(id).containsMatchIn(clause) && !denied.containsMatchIn(clause) &&
                            if(movement) motion.containsMatchIn(clause) && named(next).containsMatchIn(clause)
                            else state(id,clause)==next || (!observation.containsMatchIn(clause) &&
                                Regex("""\b(?:(?:re)?fills?|drains?|empties|spills?|breaks?|opens?|shuts?|cleans?|dries|wipes?|splits?|tears?|lights?|uncovers?|cuts?|slices?)\b""").containsMatchIn(clause))
                    }
                    if(!shown) errors[row.number]="$id: $old → $next. Show this change for the same object or restore the prior frame."
                }
            }
        }
        return errors
    }
}
