package com.pearparinya.automovie

/** Deterministic proposals only; ownership requires explicit user confirmation. */
internal object KotlinEquipmentSelection {
    fun propose(text: String, catalog: List<Pair<String, String>>): Map<String, String> =
        catalog.filter { (id, name) -> id.isNotBlank() && name.isNotBlank() && text.contains(name, ignoreCase = true) }
            .associate { (id, _) -> id to "" }

    fun validate(assignments: Map<String, String>, catalogIds: Set<String>, actorIds: Set<String>): Boolean =
        assignments.all { (id, owner) -> id in catalogIds && (owner.isEmpty() || owner in actorIds) }
}
