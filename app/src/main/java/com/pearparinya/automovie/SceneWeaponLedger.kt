package com.pearparinya.automovie

import org.json.JSONObject
import com.pearparinya.automovie.stand.StandOwnership

/** Replay persisted structured events in episode order; never infer events from prose. */
internal object SceneWeaponLedger {
    data class Frame(val start: Map<String, WeaponStateMachine.State>,
                     val end: Map<String, WeaponStateMachine.State>,
                     val actions: List<WeaponStateMachine.Action> = emptyList())
    fun profile(person: JSONObject): String? {
        val id = person.optString("library_id")
        val alias = person.optString("genre_name").ifBlank { person.optString("english_name") }
        return UnifiedPowerRegistry.human(id)?.id
            ?: UnifiedPowerRegistry.humans.firstOrNull { it.alias.equals(alias, true) }?.id
    }
    fun replay(story: JSONObject): Map<Pair<Int, Int>, Frame> {
        val frames = linkedMapOf<Pair<Int, Int>, Frame>()
        var state = emptyMap<String, WeaponStateMachine.State>()
        val episodes = story.getJSONArray("episodes")
        for (ep in (0 until episodes.length()).map { episodes.getJSONObject(it) }.sortedBy { it.getInt("ep") }) {
            val scenes = ep.getJSONArray("scenes")
            for (scene in (0 until scenes.length()).map { scenes.getJSONObject(it) }.sortedBy { it.getInt("scene") }) {
                val visible = FlowReferencePrompt.people(scene).mapNotNull(::profile).toSet()
                val events = scene.optJSONArray("weapon_events")
                require(!scene.has("weapon_events") || events != null) { "Invalid weapon_events" }
                try {
                val actions = (0 until (events?.length() ?: 0)).map { i ->
                    val event = requireNotNull(events).getJSONObject(i)
                    WeaponStateMachine.Action(event.getString("profile_id"), event.getString("weapon"),
                        WeaponStateMachine.Event.valueOf(event.getString("event")), event.getString("owner_id"))
                }
                val start = state
                state = WeaponStateMachine.transition(start, actions, visible)
                val key = ep.getInt("ep") to scene.getInt("scene")
                require(frames.put(key, Frame(start, state, actions)) == null) { "Duplicate scene" }
                } catch (e: Exception) {
                    throw IllegalArgumentException("EP " + ep.getInt("ep") + " ซีน " + scene.getInt("scene") + ": weapon_events: " + e.message, e)
                }
            }
        }
        return frames
    }
    fun actions(beat: com.pearparinya.automovie.stand.StandStoryBeat): List<WeaponStateMachine.Action> =
        beat.weaponEvents.map { event ->
            WeaponStateMachine.Action(event.profileId, event.weapon,
                WeaponStateMachine.Event.valueOf(event.event.trim().uppercase(java.util.Locale.ROOT)), event.ownerId)
        }.distinctConsecutiveKeeps()
    private fun List<WeaponStateMachine.Action>.distinctConsecutiveKeeps(): List<WeaponStateMachine.Action> =
        filterIndexed { index, action -> action.event != WeaponStateMachine.Event.KEEP || index == 0 || this[index - 1] != action }
    fun replayBeats(ownership: StandOwnership, beats: List<com.pearparinya.automovie.stand.StandStoryBeat>,
                    initial: Map<String, WeaponStateMachine.State> = emptyMap()): Map<String, WeaponStateMachine.State> {
        var state = initial
        for (beat in beats.sortedBy { it.scene.number }) state = standFrame(ownership, beat.scene, state, actions(beat)).end
        return state
    }
    /** Dedicated STAND path: validate explicit events against actual project ownership and summoned presence. */
    fun standFrame(ownership: StandOwnership, scene: com.pearparinya.automovie.stand.StandStoryScene,
                   previous: Map<String, WeaponStateMachine.State>,
                   actions: List<WeaponStateMachine.Action>): Frame {
        val summoned = scene.presences.filter { it.visibleTo(true) }
        val visible = summoned.map { it.standId }.toSet() + scene.presences.map { it.ownerId }
        val dismissed = scene.presences.filterNot { it.visibleTo(true) }.map { it.standId }.toSet()
        val start = previous.filterKeys { it !in dismissed }
        val end = WeaponStateMachine.transition(start, actions, visible,
            ownership.project.channel, ownership.snapshot())
        return Frame(start, end, actions)
    }
    fun direction(frame: Frame?, people: List<JSONObject>, video: Boolean): String {
        if (frame == null) return ""
        return people.mapNotNull { person ->
            val id = profile(person) ?: return@mapNotNull null
            val start = frame.start[id] ?: WeaponStateMachine.State.DORMANT
            val end = frame.end[id] ?: WeaponStateMachine.State.DORMANT
            person.optString("name") + ": weapon at START=" + start.name +
                if (video) "; END=" + end.name + "; EVENTS=" + frame.actions.filter { it.profileId == id }.joinToString(",") { it.event.name } else ""
        }.joinToString(" | ")
    }
}
