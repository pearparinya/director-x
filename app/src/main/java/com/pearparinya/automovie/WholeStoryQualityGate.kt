package com.pearparinya.automovie

import org.json.JSONObject

/** Structural checks only; narrative coherence requires separate review. */
internal object WholeStoryQualityGate {
    /** Advisory only: exact repeated substantive dialogue is a review signal, not proof of poor writing. */
    fun warnings(story: JSONObject): List<String> = buildList {
        val seen = mutableMapOf<String, String>()
        val seenSpeaker = mutableMapOf<Pair<String,String>, String>()
        val episodes = story.optJSONArray("episodes") ?: return@buildList
        for (i in 0 until episodes.length()) {
            val rows = episodes.optJSONObject(i)?.optJSONArray("scenes") ?: continue
            for (j in 0 until rows.length()) {
                val row = rows.optJSONObject(j) ?: continue
                val location = "EP ${i+1} ซีน ${j+1}"
                val turns = ProductionCommandCheck.dialogueTurns(row)
                if (turns.isEmpty()) {
                    val dialogue = row.optString("dialogue").trim().replace(Regex("\\s+"), " ")
                    if (dialogue.length < 40) continue
                    val prior = seen.putIfAbsent(dialogue, location)
                    val speaker = row.optString("speaker").trim()
                    val sameSpeakerPrior = if(speaker.isBlank()) null else
                        seenSpeaker.putIfAbsent(UnifiedIntelligenceCore.characterKey(speaker) to dialogue,location)
                    (prior ?: sameSpeakerPrior)?.takeIf { it != location }?.let { add("$location: ตรวจบทพูดซ้ำกับ $it") }
                } else {
                    for (turn in turns) {
                        val dialogue = turn.text.trim().replace(Regex("\\s+"), " ")
                        if (dialogue.length < 40 || turn.speaker.isBlank()) continue
                        val key = UnifiedIntelligenceCore.characterKey(turn.speaker) to dialogue
                        val prior = seenSpeaker.putIfAbsent(key,location)
                        if (prior != null && prior != location) add("$location: ตรวจบทพูดซ้ำกับ $prior")
                    }
                }
            }
        }
    }.distinct()

    fun issues(story: JSONObject, expectedEpisodes: Int, scenesPerEpisode: Int): List<String> = buildList {
        val episodes = story.optJSONArray("episodes")
        if (episodes == null || episodes.length() != expectedEpisodes) add("จำนวนตอนไม่ตรงตามแผน")
        if (story.optInt("episode_count", -1) != expectedEpisodes) add("ข้อมูลจำนวนตอนไม่ตรง")
        if (story.optInt("scene_count", -1) != expectedEpisodes * scenesPerEpisode) add("ข้อมูลจำนวนซีนไม่ตรง")
        for (i in 0 until (episodes?.length() ?: 0)) {
            val rows = episodes?.optJSONObject(i)?.optJSONArray("scenes")
            if (rows == null || rows.length() != scenesPerEpisode) add("EP ${i+1}: จำนวนซีนไม่ตรงตามแผน")
            for (j in 0 until (rows?.length() ?: 0)) {
                if (rows?.optJSONObject(j)?.optInt("scene", -1) != j+1) add("EP ${i+1} ซีน ${j+1}: หมายเลขซีนผิดลำดับหรือซ้ำ")
            }
        }
    }
}
