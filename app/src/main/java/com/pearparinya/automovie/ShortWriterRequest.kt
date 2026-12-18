package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Only AI-authored fields are used. Shared frame boundaries have one value on the wire. */
internal class ShortWriterRequest(
    topic:String, seconds:Int, previous:List<String>, private val base:JSONObject?, advice:String, repair:String, private val structuredWire:Boolean=false
) {
    private val stalled=advice.isNotBlank()
    private val original=base?.optJSONObject("writerInput")
    private val full=SocialShortVideo.hybridSchema()
    private val keys=full.getJSONObject("properties").keys().asSequence().toList()
    private val allowed=base?.let { ShortRecovery.editable(it,stalled,structuredWire) }.orEmpty()
    private val patch=original!=null && keys.all { original.opt(it) is String } && allowed.isNotEmpty()
    private val boundaries=(1..3).filter { !patch || "end$it" in allowed && "start"+(it+1) in allowed }
    private val mirrored=boundaries.map { i->"start"+(i+1) }.toSet()
    private val requested=keys.filter { key ->
        key !in mirrored && (!patch || key in allowed && !(key.startsWith("place") && original?.optString("prop").isNullOrBlank()))
    }.sorted()
    val schema=JSONObject().put("type","object")
        .put("properties",JSONObject().apply { requested.forEach { put(it,JSONObject().put("type","string")) }; if(structuredWire) put(ShortStructuredEvidence.key,JSONObject().put("type","string")) })
        .put("required",JSONArray(if(structuredWire) requested+ShortStructuredEvidence.key else requested))

    val prompt=buildString {
        if(!patch) append(SocialShortVideo.hybridPrompt(topic,seconds,previous,base!=null))
        else {
            append("Repair the supplied safe Thai short story for ").append(topic).append(", ").append(seconds).append(" seconds. ")
            append("Return a JSON object with exactly these string fields: ").append(if(structuredWire) requested+ShortStructuredEvidence.key else requested).append(". ")
            append("Only these fields are writable. Keep other facts and unrelated actions unchanged. ")
            append("Use English visual directions with an explicit subject and no semicolons. Keep one action per beat. ")
            append("Use Thai speech in PIA: text, SUPPORT: text or NARRATOR: text format, or empty for silence. ")
            append("Keep all end states consistent with the next action. Use the original prop name for any transfer, and reuse exact place labels unless the holder or location changes. ")
            if(seconds==8) append("Keep each line under 12 Thai letters. ")
            for(i in boundaries) append("end$i also sets start"+(i+1)+"; provide this shared frame only once. ")
        }
        append(" Before writing, silently plan goal, obstacle, cause, physical response, consequence, payoff and reaction. Check every beat against the previous result. For a comic reversal establish an expectation, then visibly overturn it. No repeated drop after placement without a new cause. Track damage separately from location. ")
        append(" Put speaker labels and utterances ONLY in speech fields. Never copy them into actions or frames. Keep dialogue in character and timed to the action. Use silence for a clear visual gag instead of filler. ")
        append(" For beat i, place i is the location AFTER beat i. Reaching for or touching an object alone leaves it in place. Change the holder only on the beat that actually lifts or passes it. Name the prop and its resulting location in the end frame. ")
        append(" Keep each supporting cast member grounded in a visible action or a speaking role. Do not insert offscreen animals as human speaking roles. Keep each boundary frame explicit about actor posture, principal prop, and location. Maintain hygienic food contact: after a utensil touches a dirty floor, visibly clean or replace it before use. Speech reporting a sensory result must follow its actual observation; do not say food tastes good before tasting. For a twist, show the cause and its visible surprising consequence, not just ordinary completion. ")
        append(" All visual fields must use English, including location, outfit, prop and ledger labels; Thai is for speech, title and caption. If repairing a Thai draft, preserve the meaning and keep shared frame boundaries consistent. An object already held in the opening cannot begin on a different surface. Describe the actual content change before declaring a container empty. Speech reporting completion must follow the visible result. ")
        append(" Track every object introduced in the opening, including secondary objects, until it is visibly released or remains held. A failed attempt is a valid ending only if the established obstacle visibly causes the final consequence. For a reversal, show how that obstacle becomes useful. Do not claim success over an observable failure unless ironic delivery is explicit. Keep the already valid emotional reaction and unrelated actions. ")
        if(structuredWire) append(" Plan the final visible consequence first, then establish its necessary cause in earlier beats. For mystery or horror show what explains or confirms the opening anomaly; for emotional or social stories show a changed relationship or decision through action; for comedy establish an expectation and visibly reverse it. An ordinary activity followed by laughter is not a reversal. Distinguish an already visible floating object from an object that begins to rise during the beat. Track every relevant object separately in shared frames, including its holder, condition and contents. A fantasy mechanism must be established before it produces a result. Do not imply an unshown consumption, cleaning or damage in the end frame. ") 
        if(structuredWire) append(" Separate each object's location from the state of its contents. When the goal concerns contents, name the material and intended change in beat1. Show what actually enters or leaves the same object. Describe the resulting content level and holder in the final frame. A spill moves contents only. Keep the holder unchanged unless a separate action moves the object. If space is tight, keep the object held and show the outcome clearly. Avoid claiming completion in dialogue during a failed attempt. ")
        append(" Keep each eight-second shot within 240 action characters including separators. ").append(PublicContentPolicy.guidance)
        if(base!=null) {
            append("Review the provided original and its measured gaps before editing. Verify the evidence in the actual action, not the title or caption. Never output a score, commentary or an unrelated replacement plot. ")
            val source=base.optJSONObject("writerInput")
            if(source!=null) for(i in ShortPropMotion.missing(source)) {
                append(" Check transfer at beat $i: ").append(source.optString("beat$i"))
                if(i<4) append(" versus beat "+(i+1)+": ").append(source.optString("beat"+(i+1)))
                append(". Align the shared frame and location with the actual transfer. Keep a valid later lift in its original beat. ")
            }
            val q=base.getJSONObject("quality").getJSONObject("criteria")
            if(structuredWire && source!=null && q.optInt("payoff")<15 &&
                Regex("""(?i)\b(?:empty|full|fills?|refills?|pours?|spills?|spilling|drains?)\b""")
                    .containsMatchIn(source.optString("beat1")+" "+source.optString("beat4"))) {
                append(" Repair the missing content outcome, not just the placement. Preserve the identity of ").append(source.optString("prop"))
                append(". Check what the opening requires, show the actual change, and keep end4, place4 and speech4 aligned. If the attempt fails, establish its physical cause earlier and show the loss and reaction. ")
                if(stalled) append(" Keep the established holder through the result. Omit any nonessential second transfer. ")
            }
            if(structuredWire && source!=null && q.optInt("payoff")<15 && ShortReclaimedProp.pickup(source)) {
                val prop=source.optString("prop")
                val origin=source.optString("place1")
                append(" This is a custody problem. Preserve the plot. Track one singular ").append(prop)
                    .append(" from ").append(origin).append(". Do not switch to a different source or a group of objects. ")
                if(ShortReclaimedProp.needsSetup(source))
                    append(" Repair beat1 first: PIA notices the threat and wants to protect the exact prop in its actual source. Show that prop in the source in start1 and end1. ")
                append(" Beat2: show the new holder taking the prop from that source. End2 explicitly shows who holds it. Beat3: that holder drops the prop onto a named surface in response to the intervention. End3 shows it on that surface. Beat4: PIA picks up the prop from that surface. End4 visibly shows PIA holding it. Use place2=holder, place3=surface, place4=PIA. Keep every other prop accounted for. ")
            }
            if(q.optInt("hook")<15 && q.optInt("payoff")<15)
                append("Link the opening problem and final result to the same specific object or goal. Retain the middle beats unless unlocked and necessary. ")
            if(q.optInt("hook")<15) append("Rewrite beat1 in 8–110 characters. Show what PIA notices or tries to do and the concrete problem in the first two seconds. ")
            if(structuredWire && q.optInt("payoff")<15) append(" Diagnose why the opening and ending do not connect. Repair the earliest missing cause within the unlocked fields, then align the consequence, frames, prop ledger and related speech. Preserve the emotional reaction. Do not merely paraphrase the ending. ") 
            if(q.optInt("payoff")<15) append("In beat4 show exactly how the actor resolves or reveals the original problem, naming the affected object. A reaction alone cannot resolve it. Show the causal event itself (for example the coconut visibly detaches and falls after an established cause), not merely that it has already fallen. Name the original prop without inserting descriptive adjectives between the transfer verb and prop name; describe its condition separately. Preserve the other high-scoring beats. ")
            if(q.optInt("emotionalImpact")<5) append("In beat4 show the actor's visible emotional reaction to the result, separately from the outcome. ")
            val issues=base.getJSONObject("quality").optJSONArray("semanticIssues")
            if(issues!=null) for(i in 0 until issues.length()) {
                val issue=issues.optJSONObject(i) ?: continue
                append("\nSemantic correction in ").append(issue.optString("field")).append(": ").append(issue.optString("correction"))
            }
            if(q.optInt("dialogue")<10) append("Use a brief Thai line revealing stakes or surprise unless the physical setup, reversal and reaction alone tell the story. ")
            append("\n").append(ShortRecovery.prompt(base,stalled,patch))
        }
        if(structuredWire) append(" Include causalEvidence (empty string if no supported chain) as a JSON-encoded string with entity, obstacleBeat, responseBeat, resultBeat, obstacle, response, outcome, before, after. Quote exact visible action excerpts and end-frame excerpts; each must name the same affected entity. Use chronological beat numbers. Do not invent evidence or supply scores. For a loss or rescue plot, explicitly establish PIA’s goal to protect or recover the singular prop at its original location in beat1. State who takes it from that location, show who holds it, then the release and exact landing, then retrieval from that landing with visible final possession. Use a consistent noun across all four actions. For changes of custody use actual successive holders and locations instead of adjective changes. For all other stories prefer visible state evidence. When the obstacle is a temporary loss of control, the response may restore custody and the final consequence may change the contents. In beat1 show PIA noticing the initial state and pursuing a goal. In beat2 show the same state and its concrete cause. In beat3 act on that cause, repeating the mechanism noun and its changed condition verbatim in beat3, end3 and beat4 before the consequence. In beat4 show how that mechanism leaves the same entity in a visibly different state, then a separate reaction. Use natural clauses like the entity is open or closed. Name the entity in each action and frame, repeat the beat2 state in end2 and only retain it in end3 if unchanged, and the new state in end4. Quote full actions and frames, obstacleBeat 2, responseBeat 3, resultBeat 4. Negative, ironic, emotional and mixed outcomes are valid. A causal connective is optional. Preserve explicit locations and holders for every secondary object. Recompute evidence after every edit. ")
        if(stalled && structuredWire) append(" Work backwards from the last visible frame. Replace the failed mechanism within this plot and rebuild its setup, transfers and speech together, retaining all unaffected details. ")
        if(advice.isNotBlank()) append("\n").append(advice)
        if(repair.isNotBlank()) append("\nCorrect the JSON structure: ").append(repair)
    }

    fun expand(raw:JSONObject):JSONObject {
        val merged=if(patch) JSONObject(requireNotNull(original).toString()) else JSONObject()
        for(key in requested) {
            require(raw.opt(key) is String) { "ข้อมูล AI ไม่ครบ: $key" }
            merged.put(key,raw.getString(key))
        }
        merged.remove(ShortStructuredEvidence.key)
        if(raw.opt(ShortStructuredEvidence.key) is String) merged.put(ShortStructuredEvidence.key,raw.getString(ShortStructuredEvidence.key))
        for(i in boundaries) {
            val next="start"+(i+1)
            require(!raw.has(next) || raw.opt(next)==merged.getString("end$i")) { "สถานะไม่ตรงกัน end$i กับ $next" }
            merged.put(next,merged.getString("end$i"))
        }
        return merged
    }
}
