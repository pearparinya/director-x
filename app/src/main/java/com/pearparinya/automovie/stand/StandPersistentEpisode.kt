package com.pearparinya.automovie.stand

import android.content.SharedPreferences
import org.json.JSONObject
import org.json.JSONArray
import com.pearparinya.automovie.SceneWeaponLedger
import com.pearparinya.automovie.WeaponStateMachine

data class StandVitals(val health: Int, val energy: Int) {
    init { require(health in 0..100 && energy in 0..100) }
}
data class StandPersistentEpisode(val number: Int, val narrative: String,
    val owners: Map<String,String>, val vitals: Map<String,StandVitals>,
    val relationships: List<StandCharacterRelationship> = emptyList(), val arc: StandLongTermArc? = null,
    val goals: List<StandCharacterGoal> = emptyList(), val plots: List<StandPlotThread> = emptyList(),
    val beats: List<StandStoryBeat> = emptyList(),
    val currentLocation: StandWorldBuilder.CurrentLocation? = null,
    val travelReason: String? = null) {
    init { require(number > 0 && narrative.isNotBlank()); require(vitals.keys.all { it in owners }) }
}
class StandUniverseArchive(private val prefs: SharedPreferences) {
    private fun key(project: StandProject) = "universe.v1:" + project.channel.id + ":" + project.projectId
    fun history(project: StandProject): List<StandPersistentEpisode> {
        val array = JSONArray(prefs.getString(key(project), "[]"))
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val owners = item.getJSONObject("owners")
            val vitals = item.getJSONObject("vitals")
            StandPersistentEpisode(item.getInt("number"), item.getString("narrative"),
                owners.keys().asSequence().associateWith { owners.getString(it) },
                vitals.keys().asSequence().associateWith {
                    val v = vitals.getJSONObject(it)
                    StandVitals(v.getInt("health"), v.getInt("energy"))
                }, (item.optJSONArray("relationships") ?: JSONArray()).let { arr ->
                    (0 until arr.length()).map { i -> val rel = arr.getJSONObject(i)
                        StandCharacterRelationship(rel.getString("first"),rel.getString("second"),StandRelationship.valueOf(rel.getString("relation"))) }
                }, item.optJSONObject("arc")?.let { StandLongTermArc(it.getString("goal"),it.getInt("finalEpisode")) },
                StandPlotJson.goals(item.optJSONArray("goals") ?: JSONArray()),
                StandPlotJson.plots(item.optJSONArray("plots") ?: JSONArray()),
                decodeBeats(item.optJSONArray("beats") ?: JSONArray()),
                item.optJSONObject("currentLocation")?.let { StandWorldBuilder.CurrentLocation(it.getString("country"), it.getString("city"), it.getString("environment")) },
                if (item.isNull("travelReason")) null else item.getString("travelReason")).also {
                    require(it.number == index + 1)
                    val ownership = StandOwnership.restoreHistorical(project, it.owners)
                    require(it.beats.isEmpty() || StandStoryRules.validate(ownership, it.beats.map { beat -> beat.scene }))
                }
        }
    }
    internal fun weaponStateBefore(project: StandProject, episode: Int): Map<String, WeaponStateMachine.State> {
        require(episode > 0)
        var state = emptyMap<String, WeaponStateMachine.State>()
        for (entry in history(project).filter { it.number < episode }) {
            state = SceneWeaponLedger.replayBeats(StandOwnership.restoreHistorical(project, entry.owners), entry.beats, state)
        }
        return state
    }
    fun migrateLegacy(project: StandProject, owners: StandOwnership): List<StandPersistentEpisode> = synchronized(lock) {
        require(owners.project == project)
        val existing = history(project)
        if (existing.isNotEmpty()) return@synchronized existing
        val legacy = StandEpisodeArchive(prefs).history(project)
        if (legacy.isEmpty()) return@synchronized emptyList()
        val array = JSONArray()
        legacy.forEachIndexed { index, text ->
            array.put(JSONObject().put("number",index+1).put("narrative",text)
                .put("owners",JSONObject(owners.snapshot())).put("vitals",JSONObject()))
        }
        check(prefs.edit().putString(key(project),array.toString()).commit())
        history(project)
    }
    fun appendAi(project: StandProject, expected: List<StandPersistentEpisode>,
                 episode: StandPersistentEpisode, response: JSONObject): Boolean {
        val ownership = StandOwnership.restore(project, episode.owners)
        val bound = StandAiStoryValidation.bindWeaponEvents(ownership, episode, response,
            weaponStateBefore(project, episode.number))
        return append(project, expected, bound)
    }
    fun append(project: StandProject, expected: List<StandPersistentEpisode>,
               episode: StandPersistentEpisode): Boolean = synchronized(lock) {
        if (history(project) != expected) return@synchronized false
        require(episode.number == expected.size + 1)
        require(StandOwnership.restore(project, episode.owners).snapshot() == episode.owners)
        require(expected.lastOrNull()?.owners.orEmpty().all { (id, owner) -> episode.owners[id] == owner })
        require(episode.beats.isEmpty() || StandStoryRules.validate(StandOwnership.restore(project, episode.owners), episode.beats.map { it.scene }))
        var weaponState = emptyMap<String, WeaponStateMachine.State>()
        for (entry in expected + episode) {
            weaponState = SceneWeaponLedger.replayBeats(StandOwnership.restore(project, entry.owners), entry.beats, weaponState)
        }
        val prior = expected.lastOrNull()
        val previousLocation = expected.lastOrNull { it.currentLocation != null }?.currentLocation
        if (previousLocation != null) {
            require(episode.currentLocation != null) { "Current location cannot be lost" }
            require(previousLocation == episode.currentLocation || !episode.travelReason.isNullOrBlank()) { "Location change requires a travel reason" }
        }
        require(prior?.arc == null || prior.arc == episode.arc)
        episode.arc?.let { require(StandPlotContinuity.validate(episode.number, episode.owners, it,
            prior?.goals.orEmpty(), episode.goals, prior?.plots.orEmpty(), episode.plots)) }
        val array = JSONArray()
        (expected + episode).forEach { e ->
            val vitals = JSONObject()
            e.vitals.forEach { (id,v) -> vitals.put(id, JSONObject().put("health",v.health).put("energy",v.energy)) }
            val relationships = JSONArray()
            e.relationships.forEach { rel -> relationships.put(JSONObject().put("first",rel.first)
                .put("second",rel.second).put("relation",rel.relation.name)) }
            array.put(JSONObject().put("beats",encodeBeats(e.beats)).put("goals",StandPlotJson.encodeGoals(e.goals))
                .put("plots",StandPlotJson.encodePlots(e.plots)).put("relationships",relationships)
                .put("arc",e.arc?.let { JSONObject().put("goal",it.goal).put("finalEpisode",it.finalEpisode) } ?: JSONObject.NULL)
                .put("currentLocation", e.currentLocation?.let { JSONObject().put("country",it.country).put("city",it.city).put("environment",it.environment) } ?: JSONObject.NULL)
                .put("travelReason", e.travelReason ?: JSONObject.NULL)
                .put("number",e.number).put("narrative",e.narrative)
                .put("owners",JSONObject(e.owners)).put("vitals",vitals))
        }
        prefs.edit().putString(key(project),array.toString())
            .putString("stand.ownership.v1:" + project.channel.id + ":" + project.projectId,
                StandOwnershipCodec.encode(StandOwnership.restore(project, episode.owners))).commit()
    }
    private fun encodeBeats(beats: List<StandStoryBeat>) = JSONArray(beats.map { beat ->
        JSONObject().put("number",beat.scene.number).put("narrative",beat.narrative)
            .put("weapon_events", JSONArray(beat.weaponEvents.map { e -> JSONObject().put("profile_id",e.profileId).put("owner_id",e.ownerId).put("weapon",e.weapon).put("event",e.event) }))
            .put("presences",JSONArray(beat.scene.presences.map { p ->
                JSONObject().put("stand",p.standId).put("owner",p.ownerId).put("summoned",p.summoned)
            }))
    })
    private fun decodeBeats(array: JSONArray): List<StandStoryBeat> = (0 until array.length()).map { i ->
        val beat = array.getJSONObject(i)
        val presences = beat.getJSONArray("presences")
        StandStoryBeat(StandStoryScene(beat.getInt("number"), (0 until presences.length()).map { j ->
            val p = presences.getJSONObject(j)
            StandPresence(p.getString("stand"),p.getString("owner"),p.getBoolean("summoned"))
        }),beat.getString("narrative"), (beat.optJSONArray("weapon_events") ?: JSONArray()).let { events ->
            (0 until events.length()).map { j -> val e = events.getJSONObject(j)
                StandWeaponEvent(e.getString("profile_id"),e.getString("owner_id"),e.getString("weapon"),e.getString("event")) }
        })
    }
    companion object { private val lock = Any() }
}
object StandAiStoryValidation {
    internal fun bindWeaponEvents(ownership: StandOwnership, expected: StandPersistentEpisode,
                                  response: JSONObject,
                                  initial: Map<String, WeaponStateMachine.State> = emptyMap()): StandPersistentEpisode {
        require(validate(ownership, expected, response))
        val rows = response.getJSONArray("weapon_events")
        val byScene = mutableMapOf<Int, MutableList<StandWeaponEvent>>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val number = row.getInt("scene")
            require(expected.beats.any { it.scene.number == number })
            byScene.getOrPut(number) { mutableListOf() }.add(StandWeaponEvent(
                row.getString("profile_id"), row.getString("owner_id"), row.getString("weapon"),
                row.getString("event").trim().uppercase(java.util.Locale.ROOT)))
        }
        val candidate = expected.copy(beats = expected.beats.map { beat ->
            beat.copy(weaponEvents = byScene[beat.scene.number]?.toList() ?: emptyList())
        })
        SceneWeaponLedger.replayBeats(ownership, candidate.beats, initial)
        return candidate
    }

    fun validate(ownership: StandOwnership, expected: StandPersistentEpisode,
                 response: JSONObject): Boolean = runCatching {
        val owners = response.getJSONObject("owners")
        val vitals = response.getJSONObject("vitals")
        (expected.currentLocation == null || response.optJSONObject("current_location")?.let { location ->
            location.optString("country") == expected.currentLocation.country &&
                location.optString("city") == expected.currentLocation.city &&
                location.optString("environment") == expected.currentLocation.environment
        } == true) && response.getInt("episode") == expected.number &&
            response.getString("text").isNotBlank() &&
            owners.keys().asSequence().associateWith { owners.getString(it) } == expected.owners &&
            expected.owners == ownership.snapshot() &&
            vitals.keys().asSequence().associateWith {
                val v = vitals.getJSONObject(it)
                StandVitals(v.getInt("health"),v.getInt("energy"))
            } == expected.vitals
    }.getOrDefault(false)
}
