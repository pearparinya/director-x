package com.pearparinya.automovie

import com.pearparinya.automovie.stand.StandChannel

/** Explicit state transitions; absent events never invent an activation. */
internal object WeaponStateMachine {
    enum class State { DORMANT, ACTIVE }
    enum class Event { KEEP, ACTIVATE, USE, DISMISS }
    data class Action(val profileId: String, val weapon: String, val event: Event,
        val ownerId: String = profileId)
    fun transition(previous: Map<String, State>, actions: List<Action>,
                   visibleProfiles: Set<String>, channel: StandChannel? = null,
                   assignments: Map<String, String> = emptyMap()): Map<String, State> {
        val next = previous.toMutableMap()
        for (action in actions) {
            require(action.profileId in visibleProfiles) { "Weapon user not present" }
            require(UnifiedPowerRegistry.permitsWeapon(action.profileId, action.weapon)) { "Unregistered weapon" }
            if (action.profileId.startsWith("ST-")) {
                require(channel != null && UnifiedPowerRegistry.permitsStand(channel, action.ownerId,
                    action.profileId, assignments)) { "Unauthorized STAND owner" }
            } else require(action.ownerId == action.profileId) { "Wrong weapon owner" }
            val state = next[action.profileId] ?: State.DORMANT
            next[action.profileId] = when (action.event) {
                Event.KEEP -> state
                Event.ACTIVATE -> { require(state == State.DORMANT); State.ACTIVE }
                Event.USE -> { require(state == State.ACTIVE); State.ACTIVE }
                Event.DISMISS -> { require(state == State.ACTIVE); State.DORMANT }
            }
        }
        return next.toMap()
    }
}
