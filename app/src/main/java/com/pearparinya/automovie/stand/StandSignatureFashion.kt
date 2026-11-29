package com.pearparinya.automovie.stand

/** Human tailoring only; actual MASTER colors override any suggested palette. */
object StandSignatureFashion {
    private val silhouettes = listOf(
        "structured imperial long coat", "clockwork tailored waistcoat", "architectural double-breasted coat",
        "layered expedition jacket", "serpentine embroidered fitted coat", "industrial paneled jacket",
        "faceted asymmetric formal jacket", "streamlined high-collar capelet", "celestial embroidered long coat",
        "sharp asymmetric dueling coat", "heat-resistant sculpted battle jacket", "ceremonial geometric mantle",
        "ornate royal purple and black tailored coat with gold filigree", "structured martial coat",
        "precision-cut temporal traveler coat", "radiant embroidered formal jacket"
    )
    fun outfit(standId: String): String {
        requireNotNull(StandCatalog.find(standId))
        return silhouettes[standId.substringAfter("ST-").toInt()-1] +
            "; fitted trousers, distinct boots and matching restrained accessories"
    }
    fun direction(ownership: StandOwnership, owners: Set<String>): String =
        owners.sorted().mapNotNull { owner ->
            val ids = ownership.standsOf(owner).sorted()
            if (ids.isEmpty()) null else owner +
                " | signature human outfit: " + (com.pearparinya.automovie.CharacterCostumeRegistry.outfit(if (owner == StandCatalog.PIEROS) "PIAROS" else com.pearparinya.automovie.GenreCharacterNames.entries[owner]?.alias ?: owner) ?: outfit(ids.first())) +
                ". Keep this design across scenes, including when STAND is dismissed. Never copy human MASTER clothing or change STAND armor."
        }.joinToString("\n")
}
