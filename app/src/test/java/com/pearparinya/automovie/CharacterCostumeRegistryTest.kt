package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class CharacterCostumeRegistryTest {
    @Test fun everyRegisteredCharacterHasUniqueCompleteCostume() {
        val aliases = GenreCharacterNames.entries.values.map { it.alias } + GenreCharacterNames.presenter.alias
        assertEquals(25, aliases.size)
        val outfits = aliases.map { requireNotNull(CharacterCostumeRegistry.outfit(it)) }
        assertEquals(25, outfits.toSet().size)
        outfits.forEach { outfit ->
            listOf("Top:", "Bottom:", "Shoes:", "Accessories:").forEach { assertTrue(outfit.contains(it)) }
        }
        assertEquals(CharacterCostumeRegistry.outfit("PIAROS"), CharacterCostumeRegistry.outfit("Piaros"))
        assertNull(CharacterCostumeRegistry.outfit("unknown"))
    }
}
