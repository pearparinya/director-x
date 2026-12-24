package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** A loss and recovery is a change in custody, even if the object never changes appearance. */
internal object ShortReclaimedProp {
    private fun clean(s:String)=s.lowercase(Locale.ROOT).trim().replace(Regex("\\s+")," ")
    private fun label(s:String)=clean(s).removePrefix("the ")
    private fun token(s:String)="\\b"+Regex.escape(s)+"\\b"
    private val denied=Regex("""\b(?:not|no|never|without|might|could|would|may|if|cannot|\w+n['’]t|hopes?|imagines?|pretends?|tries to|attempts to|fails to|about to|plans? to)\b""")
    private val taking="""(?:snatch(?:es)?|takes?|steals?|grabs?|seizes?|picks? up|catches|catch)"""
    private val article="""(?:the |a |an |his |her |its )?"""
    private val actorEnd=Regex("""^(?:pia|pia's hands?|his hands?|hands?)$""")
    private val loss="""(?:missing|lost|stolen|gone)"""
    private val goal="""(?:find|recover|retrieve|save|rescue|protect|get back|locate)"""
    private fun goalShown(opening:String,p:String,source:String):Boolean {
        val target=token(p)
        val intent=Regex("""\b(?:wants to|tries to|needs to|prepares to|must) $goal $article$target(?=$|[.,!]| from | in | on | before | and )|\b(?:searches|looks) for $article$target(?=$|[.,!]| in | on | from )|\b$loss $target(?=$|[.,!]| from | in | on )|$target (?:is |has gone )?$loss\b""")
        return ShortBeatRules.hook(opening) && !denied.containsMatchIn(opening.replace("tries to ","")) &&
            intent.containsMatchIn(opening) && Regex(token(source)).containsMatchIn(opening)
    }
    private fun takes(p:String,from:String,holder:String,action:String):Boolean {
        if(listOf(p,from,holder).any { it.isBlank() } || denied.containsMatchIn(action)) return false
        val who=token(holder)
        val verb=Regex("""(?:^(?:the |a |an )?|\b(?:sees|watches|notices|spots) (?:the |a |an )?(?:[a-z]+ ){0,2})$who $taking $article${token(p)} from $article${token(from)}(?=$|[.,!]| and | then )""")
        return verb.containsMatchIn(action)
    }
    fun witnessed(x:JSONObject,i:Int):Boolean {
        val p=label(x.optString("prop"))
        val from=label(x.optString("place"+(i-1)))
        val to=label(x.optString("place$i"))
        return takes(p,from,to,clean(x.optString("beat$i")))
    }
    fun pickup(x:JSONObject):Boolean {
        val p=label(x.optString("prop"))
        return p.isNotEmpty() && Regex("""\bpia (?:picks up|lifts|grabs|retrieves|recovers) $article${token(p)}(?=$|[.,!]| from | and )""").containsMatchIn(clean(x.optString("beat4")))
    }
    fun needsSetup(x:JSONObject)=pickup(x) && !goalShown(clean(x.optString("beat1")),label(x.optString("prop")),label(x.optString("place1")))
    fun resolved(x:JSONObject):Boolean {
        if(!pickup(x) || needsSetup(x) || ShortStateTimeline.boundaryErrors(x).isNotEmpty()) return false
        fun read(k:String)=clean(x.optString(k))
        val p=label(read("prop"))
        val places=(0..4).map { label(read("place$it")) }
        val (initial,source,holder,landing,owner)=places
        if(initial!=source || places.any { it.isBlank() } || places.drop(1).distinct().size!=4 ||
            !actorEnd.matches(owner) || !witnessed(x,2)) return false
        if((2..4).any { denied.containsMatchIn(read("beat$it")) } ||
            (1..4).any { denied.containsMatchIn(read("end$it")) }) return false
        val obj=token(p)
        val who=token(holder)
        val dest=token(landing)
        val atSource=Regex("""$obj (?:is |rests |lies )?(?:in|on|at) $article${token(source)}""")
        if(denied.containsMatchIn(read("start1")) || !atSource.containsMatchIn(read("start1")) || !atSource.containsMatchIn(read("end1"))) return false
        val possession=Regex("""$who (?:holds|carries|has|grips) $article$obj(?=$|[.,!]| in | with | and )|$obj (?:is )?in $article$who['’]s (?:mouth|hands?|beak|paws?)\b""")
        if(!possession.containsMatchIn(read("end2"))) return false
        val release=Regex("""$who (?:drops|releases|lets go of) $article$obj (?:onto|to|on) $article$dest|$who lets go,? and $article$obj (?:falls|lands|drops) (?:on|to|onto) $article$dest""")
        if(!release.containsMatchIn(read("beat3")) ||
            !Regex("""$obj (?:is |rests |lies )?on $article$dest""").containsMatchIn(read("end3"))) return false
        if(!Regex("""$obj from $article$dest(?=$|[.,!]| and )""").containsMatchIn(read("beat4"))) return false
        return Regex("""\bpia (?:holds|has|carries|grips) $article$obj(?=$|[.,!]| in | with | and )|$obj (?:is )?in pia['’]s hands?\b""").containsMatchIn(read("end4")) &&
            ShortPropMotion.missing(x).isEmpty() && ShortCausal.inspect(x).conflicts.isEmpty()
    }
}
