package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Shared immutable timeline of explicit frames, actions, dialogue and principal prop positions. */
internal object ShortStateTimeline {
    data class Beat(val number:Int,val before:String,val action:String,val after:String,
        val speech:String,val from:String,val to:String)
    fun read(input:JSONObject):List<Beat> = (1..4).map { i ->
        Beat(i,input.optString("start$i"),input.optString("beat$i"),input.optString("end$i"),
            input.optString("speech$i"),input.optString("place"+(i-1)),input.optString("place$i"))
    }
    private fun norm(s:String)=s.trim().trimEnd('.').lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    /** Dependency closure for the structured repair route. Shared boundaries cannot be edited alone. */
    fun closure(fields:Set<String>,input:JSONObject):Set<String> {
        val result=fields.toMutableSet()
        for(i in 1..3) {
            if("end$i" in result || "start"+(i+1) in result) {
                result.add("end$i");result.add("start"+(i+1))
            }
        }
        if(input.optString("prop").isNotBlank()) {
            for(i in 0..4) if("place$i" in result) {
                if(i>0) { result.add("beat$i");result.add("end$i") }
                if(i<4) { result.add("start"+(i+1));result.add("beat"+(i+1)) }
            }
        }
        for(i in 1..3) if("end$i" in result || "start"+(i+1) in result) {
            result.add("end$i");result.add("start"+(i+1))
        }
        // A newly unlocked action needs its own speech and outgoing frame too.
        for(i in 1..4) if("beat$i" in result) ShortTransitions.links(result,i)
        return result
    }
    fun boundaryErrors(input:JSONObject):Set<Int> {
        val rows=read(input)
        return (1..3).filter { i ->
            val after=rows[i-1].after
            val before=rows[i].before
            after.isBlank() || before.isBlank() || norm(after)!=norm(before)
        }.toSet()
    }
}
