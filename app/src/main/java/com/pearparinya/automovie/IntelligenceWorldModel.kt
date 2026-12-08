package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Latest observed present-time character states, derived from saved scenes, never invented. */
internal object IntelligenceWorldModel {
    data class State(val name: String, val master: String, val outfit: String, val location: String,
                     val day: String, val time: String, val episode: Int, val scene: Int, val emotionalArc: String = "")
    fun latest(episodes: JSONArray, current: JSONArray, currentEpisode: Int): List<State> {
        require(currentEpisode > 0)
        val states = linkedMapOf<Pair<String,String>, State>()
        fun scan(rows: JSONArray, ep: Int) {
            val numbered=(0 until rows.length()).mapNotNull { i -> rows.optJSONObject(i)?.let { it.optInt("scene",i+1) to it } }
                .filter { it.first>0 }.groupBy { it.first }.filterValues { it.size==1 }.values.map { it.single() }.sortedBy { it.first }
            for ((number,row) in numbered) {
                if (row.optString("time_transition").trim().equals("flashback",ignoreCase=true) || row.optBoolean("flashback")) continue
                val cast = row.optJSONArray("characters") ?: continue
                for (j in 0 until cast.length()) {
                    val actor = cast.optJSONObject(j) ?: continue
                    val name = actor.optString("name").trim()
                    val master = actor.optString("master").trim()
                    if (name.isBlank() || master.isBlank()) continue
                    val key = UnifiedIntelligenceCore.characterKey(name) to master
                    states.remove(key)
                    states[key] = State(name, master, actor.optString("outfit"), row.optString("location"),
                        row.optString("story_day"), row.optString("story_time"), ep, number, actor.optJSONObject("performance")?.optString("emotional_arc").orEmpty())
                }
            }
        }
        val prior=(0 until episodes.length()).mapNotNull { i -> episodes.optJSONObject(i)?.let { it.optInt("ep",i+1) to it } }
            .filter { it.first in 1 until currentEpisode }.groupBy { it.first }.filterValues { it.size==1 }.values.map { it.single() }.sortedBy { it.first }
        for ((number,ep) in prior) scan(ep.optJSONArray("scenes") ?: JSONArray(),number)
        scan(current, currentEpisode)
        return states.values.toList()
    }
    fun context(episodes: JSONArray, current: JSONArray, currentEpisode: Int, maxChars: Int = 1800): String {
        require(maxChars >= 0)
        val states = latest(episodes, current, currentEpisode)
        val ambiguous = states.groupBy { UnifiedIntelligenceCore.characterKey(it.name) }.filterValues { it.size > 1 }.keys
        val lines = mutableListOf<String>()
        var remaining = maxChars
        for (state in states.asReversed()) {
            if (UnifiedIntelligenceCore.characterKey(state.name) in ambiguous) continue
            val line = JSONObject().put("name",state.name).put("master",state.master).put("outfit",state.outfit)
                .put("location",state.location).put("day",state.day).put("time",state.time)
                .put("ep",state.episode).put("scene",state.scene).put("emotional_arc",state.emotionalArc).toString()
            val cost = line.length + if (lines.isEmpty()) 0 else 1
            if (cost > remaining) continue
            lines.add(line)
            remaining -= cost
        }
        return lines.joinToString("\n")
    }
}
