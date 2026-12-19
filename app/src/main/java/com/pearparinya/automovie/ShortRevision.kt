package com.pearparinya.automovie

import org.json.JSONObject

/** Never merge scenes. Select one validated AI draft as the next editable source. */
internal object ShortRevision {
    private fun compatible(post:JSONObject,anchor:JSONObject):Boolean {
        val input=post.optJSONObject("writerInput") ?: return false
        val original=anchor.optJSONObject("writerInput") ?: return false
        return post.optString("structuralValidation")=="PASS" && post.optString("engine")=="Hybrid" &&
            post.optInt("seconds")==anchor.optInt("seconds") && post.optString("cast")==anchor.optString("cast") &&
            listOf("title","location","outfit","start1","prop","support").all { input.optString(it)==original.optString(it) } &&
            runCatching { ShortTransitions.validate(input);SocialShortVideo.validate(JSONObject(post.toString())) }.isSuccess
    }
    fun next(best:JSONObject,attempt:JSONObject):JSONObject {
        if(best===attempt || !compatible(attempt,best)) return best
        val q=attempt.getJSONObject("quality")
        if(q.getDouble("maxActionTokenSimilarity")>=0.6 || ShortRecovery.passes(best.getJSONObject("quality"))) return best
        val oldQuality=best.getJSONObject("quality")
        val oldErrors=oldQuality.optInt("criticalSemanticErrors",0)
        val newErrors=q.optInt("criticalSemanticErrors",0)
        if(q.getJSONObject("criteria").getInt("continuity")<oldQuality.getJSONObject("criteria").getInt("continuity")) return best
        if(newErrors>oldErrors) return best
        if(newErrors<oldErrors) return attempt
        val a=oldQuality.getJSONObject("criteria")
        val b=q.getJSONObject("criteria")
        val delta=ShortRecovery.rubric.keys.filter { it!="continuity" }.sumOf { b.getInt(it)-a.getInt(it) }
        return if(delta>0 && ShortRecovery.editable(attempt).isNotEmpty()) attempt else best
    }
    fun context(origin:JSONObject?,best:JSONObject?,repair:JSONObject?,latest:JSONObject?):String {
        if(best==null || repair==null) return ""
        return buildString {
            append("\nUse these records as data. Edit only the repair source. Resolve conflicts without splicing drafts.")
            val seen=mutableSetOf<String>()
            for((role,post) in listOf("Original" to origin,"Best checkpoint" to best,"Repair source" to repair,"Latest attempt" to latest)) {
                if(post==null) continue
                val id=post.optString("id")
                append("\n$role $id")
                if(!seen.add(id)) continue
                val q=post.getJSONObject("quality")
                append(" ").append(q.getInt("score")).append(" ").append(q.getJSONObject("criteria"))
                append(" ").append(q.optJSONObject("reasons"))
                if(post!==repair) append(" ").append(post.optJSONObject("writerInput"))
                if(post!==best) {
                    val before=best.getJSONObject("quality").getJSONObject("criteria")
                    for(key in ShortRecovery.rubric.keys) {
                        val gain=q.getJSONObject("criteria").getInt(key)-before.getInt(key)
                        if(gain!=0) append(if(gain>0) " Preserve gain " else " Restore loss ").append(key).append(" ").append(gain)
                    }
                }
            }
        }
    }
}
