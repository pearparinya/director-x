package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Contents and the vessel have independent transitions. Only credit a witnessed
 * result with a consistent goal, transfer history and matching final frame. */
internal object ShortContentChange {
    private fun norm(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private fun word(s:String)="\\b"+Regex.escape(s)+"\\b"
    private const val article="(?:the |a |an |his |her |its )?"
    private val denied=Regex("""\b(?:not|no|never|without|might|may|would|could|if|pretends?|imagines?|hopes?|fails? to|tries to|about to|cannot|\w+n['’]t)\b""")
    private val loss=Regex("""\b(?:spill(?:s|ed|ing)?|leak(?:s|ed|ing)?|drain(?:s|ed|ing)?|empties|pours? out|overturns?)\b""")
    private val owner=Regex("""^(?:pia|pia['’]s (?:left |right )?hands?|his hands?|hands?)$""")
    private fun state(p:String,s:String)=Regex("""\b$s $p|$p (?:is |remains |now |looks )?$s\b""")
    private fun at(p:String,d:String)=Regex("""$p (?:is |rests |lies )?(?:back )?(?:on|onto|in|at) $article$d""")

    // Resolve "it" only when the same subject places its single direct object.
    // A source phrase is permitted. An intervening object, denial or spill is not.
    fun placement(x:JSONObject,i:Int):Boolean {
        fun get(k:String)=norm(x.optString(k))
        val name=get("prop")
        val target=get("place$i").removePrefix("the ")
        if(name.isBlank() || target.isBlank() || !owner.matches(get("place"+(i-1)))) return false
        val p=word(name)
        val d=word(target)
        val a=get("beat$i")
        if(denied.containsMatchIn(a) || loss.containsMatchIn(a) ||
            !Regex(p).containsMatchIn(get("start$i")) || !at(p,d).containsMatchIn(get("end$i"))) return false
        val direct="""(?:re)?fills?|washes|cleans|rinses|checks|inspects|carries|lifts|holds|dries|polishes|examines"""
        val source="""(?: from $article[a-z-]+)?"""
        // After "with X", require the object to be named again to avoid an ambiguous pronoun.
        val complement="""(?: with $article[a-z-]+)?$source"""
        val joint="""(?:,? (?:and then|then|and) |, )"""
        val prefix="""^(?:pia|he) (?:$direct) $article$p"""
        val place="""$joint(?:pia |he )?(?:places|puts|sets|lowers) """
        val where=""" (?:back |down |gently )?(?:onto|on|in|at) $article$d(?:[.!]|$| and (?:smiles|sighs|laughs)[.!]?$)"""
        return Regex(prefix+source+place+"it"+where).matches(a) ||
            Regex(prefix+complement+place+article+p+where).matches(a)
    }

    fun needsGoal(x:JSONObject):Boolean {
        val name=norm(x.optString("prop"))
        val open=norm(x.optString("beat1"))
        return name.isNotBlank() && state(word(name),"empty").containsMatchIn(open) &&
            !Regex("""\b(?:fetch|collect|get|draw|bring|carry|gather|fill|refill)\b""").containsMatchIn(open)
    }

    fun resolved(x:JSONObject):Boolean {
        fun get(k:String)=norm(x.optString(k))
        val name=get("prop")
        if(name.length !in 2..60) return false
        val p=word(name)
        val empty=state(p,"empty")
        val full=state(p,"full")
        val opening=get("beat1")
        if(!empty.containsMatchIn(opening) || !ShortBeatRules.hook(opening) ||
            full.containsMatchIn(get("start1")) || denied.containsMatchIn(opening)) return false
        val need=Regex("""\b(?:to|must|needs to|will) (?:fetch|collect|get|draw|bring|carry|gather) $article([a-z-]+)\b""").find(opening)
        val fillGoal=Regex("""\b(?:to|must|will) (?:re)?fill $article$p""").containsMatchIn(opening)
        if(need==null && !fillGoal) return false
        val material=need?.groupValues?.get(1)
        val rows=ShortStateTimeline.read(x)
        if(rows.any { it.before.isBlank() || it.after.isBlank() || it.from.isBlank() || it.to.isBlank() ||
                !Regex(p).containsMatchIn(norm(it.action)) || !Regex(p).containsMatchIn(norm(it.after)) } ||
            ShortStateTimeline.boundaryErrors(x).isNotEmpty() || ShortPropMotion.missing(x).isNotEmpty() ||
            ShortCausal.inspect(x).conflicts.isNotEmpty()) return false
        // Distinguish a diversion followed by recovery from a change of contents.
        for(i in 2..3) {
            val r=rows[i-1]
            val a=norm(r.action)
            val end=norm(r.after)
            if(denied.containsMatchIn(a) || full.containsMatchIn(end) || loss.containsMatchIn(a)) return false
            if(r.from!=r.to) {
                val dest=norm(r.to).removePrefix("the ")
                val from=norm(r.from).removePrefix("the ")
                val holder=if(owner.matches(dest)) "pia" else dest
                if(!Regex(word(holder)).containsMatchIn(end)) return false
                if(!Regex(word(holder)).containsMatchIn(a) && !at(p,word(dest)).containsMatchIn(end)) return false
                val src=Regex("""$p from $article([a-z-]+)""").find(a)
                if(src!=null && !Regex(word(src.groupValues[1])).containsMatchIn(from)) return false
            }
        }
        val action=get("beat4")
        val end=get("end4")
        if(denied.containsMatchIn(action) || denied.containsMatchIn(end) ||
            !owner.matches(get("place3")) || !Regex("""\bpia\b""").containsMatchIn(get("start4"))) return false
        val dest=get("place4").removePrefix("the ")
        if(owner.matches(dest)) {
            if(!Regex("""\bpia (?:holds|carries|grips|keeps) $article(?:full |empty )?$p|$p in (?:his|pia's) hands?\b""").containsMatchIn(end)) return false
        } else {
            if(!at(p,word(dest)).containsMatchIn(end)) return false
            val setDown=Regex("""\b(?:places|puts|sets|lowers) $article(?:full |empty )?$p (?:back |down )?(?:on|onto|in|at) $article${word(dest)}""")
            if(!placement(x,4) && !setDown.containsMatchIn(action)) return false
        }
        val fill=Regex("""\bpia (?:re)?fills $article$p(?=$|[.,!]| from | with | and | to )""").find(action)
        val pour=Regex("""\bpia (?:pours|scoops|draws) $article([a-z-]+) into $article$p""").find(action)
        if(fill==null && pour==null) return false
        val substance=pour?.groupValues?.get(1) ?: Regex("""$p (?:with|full of) $article([a-z-]+)""").find(action)?.groupValues?.get(1)
        val finalMaterial=Regex("""$p (?:is )?full of $article([a-z-]+)""").find(end)?.groupValues?.get(1)
        if(listOfNotNull(material,substance,finalMaterial).distinct().size>1) return false
        if(!loss.containsMatchIn(action)) return full.containsMatchIn(end) && !empty.containsMatchIn(end) && !loss.containsMatchIn(end)
        // A failed fetch needs a visible cause, loss and final evidence beyond an empty vessel.
        val cause=Regex("""\b(?:crack|hole|split|leak)\b""").find(get("start4"))?.value ?: return false
        val spill=loss.find(action) ?: return false
        return spill.range.first>(fill ?: pour ?: return false).range.last &&
            Regex("""\b(?:through|from) $article${word(cause)}""").containsMatchIn(action) &&
            empty.containsMatchIn(end) && !full.containsMatchIn(end) && loss.containsMatchIn(end)
    }
}
