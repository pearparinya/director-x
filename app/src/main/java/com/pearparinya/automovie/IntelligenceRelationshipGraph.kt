package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Explicit relationship observations only. Contradictory roles remain evidence, not inferred truth. */
internal object IntelligenceRelationshipGraph {
    data class Edge(val subject: String, val relation: String, val target: String,
                    val evidence: String, val episode: Int, val source: String)
    fun edges(episodes: JSONArray, beforeEpisode: Int): List<Edge> {
        require(beforeEpisode > 0)
        val result = linkedMapOf<Triple<String,String,String>,Edge>()
        for(i in 0 until episodes.length()) {
            val ep=episodes.optJSONObject(i) ?: continue
            val number=ep.optInt("ep",i+1)
            if(number !in 1 until beforeEpisode) continue
            val rows=ep.optJSONArray("character_relationships") ?: continue
            for(j in 0 until rows.length()) {
                val fact=rows.optJSONObject(j) ?: continue
                val subject=fact.optString("subject_id").trim()
                val target=fact.optString("object_id").trim()
                val relation=fact.optString("relation").trim()
                val evidence=fact.optString("evidence").trim()
                val source=fact.optString("source").trim()
                if(listOf(subject,target,relation,evidence,source).any { it.isBlank() } || subject==target) continue
                val key=Triple(subject,relation,target)
                if((result[key]?.episode ?: 0)>number) continue
                result[key]=Edge(subject,relation,target,evidence,number,source)
            }
        }
        return result.values.sortedByDescending { it.episode }
    }
    fun context(episodes: JSONArray, beforeEpisode: Int, maxChars: Int=1200): String {
        require(maxChars>=0)
        val result=mutableListOf<String>()
        var remaining=maxChars
        for(edge in edges(episodes,beforeEpisode)) {
            val line=JSONObject().put("subject_id",edge.subject).put("relation",edge.relation)
                .put("object_id",edge.target).put("evidence",edge.evidence)
                .put("ep",edge.episode).put("source",edge.source).toString()
            val cost=line.length+if(result.isEmpty()) 0 else 1
            if(cost>remaining) continue
            result.add(line)
            remaining-=cost
        }
        return result.joinToString("\n")
    }
}
