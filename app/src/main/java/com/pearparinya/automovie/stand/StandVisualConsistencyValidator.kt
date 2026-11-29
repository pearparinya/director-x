package com.pearparinya.automovie.stand

object StandVisualConsistencyValidator {
    fun validate(ownership: StandOwnership, scene: StandStoryScene,
                 masters: List<StandMasterRecord>, observerIsStandUser: Boolean,
                 references: List<StandOriginalReference>) {
        val expected = StandCinematicRules.bindings(ownership, scene, masters, observerIsStandUser)
        require(references.map { it.binding } == expected) { "STAND reference order or identity mismatch" }
        references.forEach { ref ->
            require(ownership.isOwner(ref.binding.standId, ref.binding.ownerId))
            val record = masters.first { it.standId == ref.binding.standId }
            require(ref.file.inputStream().use { StandMasterIntegrity.verify(record, it) }) {
                "STAND MASTER integrity mismatch"
            }
        }
    }
}
