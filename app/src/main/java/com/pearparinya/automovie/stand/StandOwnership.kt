package com.pearparinya.automovie.stand

data class StandProject(val channel: StandChannel, val projectId: String) {
    init { require(projectId.isNotBlank()) }
}

/** Immutable project ownership state; persistence adapters must retain the project key. */
class StandOwnership private constructor(
    val project: StandProject,
    private val assignments: Map<String, String>
) {
    fun ownerOf(standId: String): String? = assignments[standId]
    fun standsOf(ownerId: String): Set<String> =
        assignments.filterValues { it == ownerId }.keys.toSet()

    fun isOwner(standId: String, ownerId: String): Boolean =
        ownerId.isNotBlank() && ownerOf(standId) == ownerId

    /** A scene may validate ownership but cannot silently transfer it. */
    fun requireOwner(standId: String, ownerId: String) {
        require(isOwner(standId, ownerId)) { "Stand ownership mismatch: $standId" }
    }

    fun snapshot(): Map<String, String> = assignments.toMap()

    val legacyReadOnly: Boolean get() = assignments.any { (stand, owner) ->
        !StandCatalog.permitsOwner(project.channel, stand, owner)
    }

    fun assign(standId: String, ownerId: String): StandOwnership {
        require(!legacyReadOnly) { "Legacy ownership is read-only; create a new project for V3 ownership" }
        require(StandCatalog.permitsOwner(project.channel, standId, ownerId))
        return StandOwnership(project, assignments + (standId to ownerId))
    }

    fun remove(standId: String): StandOwnership {
        require(!legacyReadOnly) { "Legacy ownership is read-only" }
        require(StandCatalog.find(standId) != null)
        require(project.channel != StandChannel.PIA || standId != StandCatalog.SUPREME_ID)
        return StandOwnership(project, assignments - standId)
    }

    companion object {
        /** Read historical assignments without transferring ownership or rewriting saved data. */
        internal fun restoreHistorical(project: StandProject, saved: Map<String, String>): StandOwnership {
            require(saved.all { (stand, owner) -> StandCatalog.find(stand) != null && owner.isNotBlank() })
            if (project.channel == StandChannel.PIA) {
                require(saved[StandCatalog.SUPREME_ID] == null || saved[StandCatalog.SUPREME_ID] == StandCatalog.PIEROS)
                require(saved.none { (stand, owner) -> stand != StandCatalog.SUPREME_ID && owner == StandCatalog.PIEROS })
            }
            return StandOwnership(project, if (project.channel == StandChannel.PIA)
                saved + (StandCatalog.SUPREME_ID to StandCatalog.PIEROS) else saved.toMap())
        }

        fun restore(project: StandProject, saved: Map<String, String> = emptyMap()): StandOwnership {
            require(saved.all { (stand, owner) -> StandCatalog.permitsOwner(project.channel, stand, owner) })
            val initial = if (project.channel == StandChannel.PIA)
                saved + (StandCatalog.SUPREME_ID to StandCatalog.PIEROS)
            else saved.toMap()
            return StandOwnership(project, initial)
        }
    }
}
