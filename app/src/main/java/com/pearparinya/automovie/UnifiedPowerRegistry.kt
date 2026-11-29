package com.pearparinya.automovie

import com.pearparinya.automovie.stand.StandCatalog
import com.pearparinya.automovie.stand.StandCombatCatalog
import com.pearparinya.automovie.stand.StandChannel

/** Local authority over powers. Ownership remains project-scoped, never inferred from a name. */
internal object UnifiedPowerRegistry {
    data class Human(val id: String, val alias: String, val power: String,
        val control: String, val weapon: String?, val condition: String)
    data class Stand(val id: String, val name: String, val power: String, val weakness: String,
        val weapon: String?, val condition: String)
    private val controls = listOf(
        "impact", "pressure", "shadow", "gravity", "future possibilities", "metal",
        "lightning", "dimensions", "plants", "reflections", "motion", "heat", "earth",
        "anomaly detection", "machines", "light", "object positions", "power attenuation",
        "sound", "shadow illusions", "healing", "energy threads", "energy restraints", "wind", "barriers")
    val humans: List<Human> by lazy {
        val entries = listOf(StandCatalog.PIEROS to GenreCharacterNames.presenter) +
            GenreCharacterNames.entries.toList()
        entries.mapIndexed { index, (id, entry) ->
            Human(id, entry.alias, entry.ability, controls[index], null,
                "Use only registered power when plot requires it; no unregistered weapon or additional ability.")
        }
    }
    val stands: List<Stand> by lazy {
        StandCatalog.all.map { definition ->
            val combat = StandCombatCatalog.profile(definition.id)
            Stand(definition.id, definition.name, combat.ability, combat.weakness, null,
                "Requires authorized project owner, summoned presence and sufficient combat energy.")
        }
    }
    fun human(id: String): Human? = humans.firstOrNull { it.id == id }
    fun permitsStand(channel: StandChannel, ownerId: String, standId: String,
                     assignments: Map<String, String>): Boolean =
        human(ownerId) != null && assignments[standId] == ownerId &&
            StandCatalog.permitsOwner(channel, standId, ownerId)
    fun humanDirection(id: String): String = human(id)?.let {
        "Registered personal power: ${it.power}; controls: ${it.control}; weapon: ${it.weapon ?: "not registered"}; ${it.condition}"
    }.orEmpty()
    fun standDirection(id: String): String = stands.firstOrNull { it.id == id }?.let {
        "Registered STAND power: ${it.power}; weakness: ${it.weakness}; weapon: ${it.weapon ?: "not registered"}; ${it.condition}"
    }.orEmpty()
}
