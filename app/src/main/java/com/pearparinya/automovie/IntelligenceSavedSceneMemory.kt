package com.pearparinya.automovie

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Read-only persistent source of accepted scene batches for this job.
 * Pending, recovery and unrecognized files are never treated as accepted evidence.
 */
internal object IntelligenceSavedSceneMemory {
    private val batchName = Regex("""EP([0-9]{2,})_([0-9]{2,})[.]json""")
    data class Batch(val episode: Int, val start: Int, val scenes: JSONArray)
    fun read(folder: File, episode: Int, beforeScene: Int): List<Batch> {
        require(episode > 0 && beforeScene > 0)
        val canonical = folder.canonicalFile
        val files = canonical.listFiles() ?: return emptyList()
        val batches = files.mapNotNull { file ->
            val match = batchName.matchEntire(file.name) ?: return@mapNotNull null
            val ep = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val start = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if(ep <= 0 || start <= 0 || ep > episode || (ep == episode && start >= beforeScene)) return@mapNotNull null
            runCatching {
                if(!file.isFile || file.canonicalFile.parentFile != canonical || file.length() !in 1..4_000_000L) return@runCatching null
                // AtomicFile.openRead may perform recovery mutations and requires Android.
                // This diagnostic must never alter a checkpoint or read an in-flight revision.
                fun pendingWrite() = File(file.path+".new").exists() || File(file.path+".bak").exists()
                if(pendingWrite()) return@runCatching null
                val bytes = file.inputStream().use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while(true) {
                        val n = input.read(buffer)
                        if(n < 0) break
                        if(out.size()+n > 4_000_000) return@use ByteArray(0)
                        out.write(buffer,0,n)
                    }
                    out.toByteArray()
                }
                if(bytes.size !in 1..4_000_000 || pendingWrite()) return@runCatching null
                val rows = JSONObject(String(bytes,Charsets.UTF_8)).getJSONArray("scenes")
                if(rows.length() !in 1..6) return@runCatching null
                if((0 until rows.length()).any { rows.optJSONObject(it)?.optInt("scene",-1) != start+it }) return@runCatching null
                if(ep == episode && start.toLong()+rows.length() > beforeScene.toLong()) return@runCatching null
                Batch(ep,start,rows)
            }.getOrNull()
        }.sortedWith(compareBy<Batch> { it.episode }.thenBy { it.start })
        // An overlap may indicate a superseded batch. Do not choose a version arbitrarily.
        val conflicts = mutableSetOf<Pair<Int,Int>>()
        val seen = mutableSetOf<Pair<Int,Int>>()
        for(batch in batches) for(i in 0 until batch.scenes.length()) {
            val key = batch.episode to (batch.start+i)
            if(!seen.add(key)) conflicts.add(key)
        }
        return batches.filter { batch -> (0 until batch.scenes.length()).none { (batch.episode to (batch.start+it)) in conflicts } }
    }

    private fun equivalent(a: Any?, b: Any?): Boolean = when {
        a is JSONObject && b is JSONObject -> a.keys().asSequence().toSet()==b.keys().asSequence().toSet() &&
            a.keys().asSequence().all { equivalent(a.opt(it),b.opt(it)) }
        a is JSONArray && b is JSONArray -> a.length()==b.length() &&
            (0 until a.length()).all { equivalent(a.opt(it),b.opt(it)) }
        a==null || b==null -> a==null && b==null
        else -> a==b
    }
    private fun sourceMatches(saved: JSONObject, live: JSONObject): Boolean {
        val scalar=listOf("action","start_state","end_state","speaker","dialogue","narration","location",
            "story_day","story_time","continuity_group","time_transition","activity","wardrobe_event","flow_action")
        if(!scalar.all { saved.optString(it)==live.optString(it) }) return false
        val structured=listOf("dialogue_turns","mentioned_characters","offscreen_characters","props","cinematic_props","weapon_events","flashback")
        if(!structured.all { equivalent(saved.opt(it),live.opt(it)) }) return false
        fun cast(row:JSONObject):JSONArray? = row.optJSONArray("characters")?.let { people ->
            JSONArray((0 until people.length()).map { i ->
                val actor=people.getJSONObject(i)
                JSONObject().apply {
                    for(key in listOf("name","master","outfit","screen_position","visual_description","character_age","character_type","character_gender","performance"))
                        if(actor.has(key)) put(key,actor.opt(key))
                }
            })
        }
        return equivalent(cast(saved),cast(live))
    }

    /** Only use persisted rows that agree exactly with the replayed current job.
     * No stale on-disk data can override the engine's validated in-memory state.
     */
    fun corroborated(folder: File, episodes: JSONArray, current: JSONArray, episode: Int, beforeScene: Int): Int {
        val known = mutableMapOf<Pair<Int,Int>,JSONObject>()
        val ambiguous = mutableSetOf<Pair<Int,Int>>()
        fun add(ep: Int, rows: JSONArray) {
            for(i in 0 until rows.length()) {
                val scene = rows.optJSONObject(i) ?: continue
                val key=ep to scene.optInt("scene",-1)
                if(key.second<=0) continue
                if(known.putIfAbsent(key,scene)!=null) ambiguous.add(key)
            }
        }
        for(i in 0 until episodes.length()) {
            val ep = episodes.optJSONObject(i) ?: continue
            val number=ep.optInt("ep",i+1)
            if(number in 1 until episode) add(number,ep.optJSONArray("scenes") ?: JSONArray())
        }
        add(episode,current)
        return read(folder,episode,beforeScene).sumOf { batch ->
            (0 until batch.scenes.length()).count { i ->
                val saved = batch.scenes.getJSONObject(i)
                // Compare explicit source fields only: generated output may contain derived metadata.
                val key=batch.episode to saved.optInt("scene")
                if(key in ambiguous) return@count false
                val live=known[key] ?: return@count false
                sourceMatches(saved,live)
            }
        }
    }
}
