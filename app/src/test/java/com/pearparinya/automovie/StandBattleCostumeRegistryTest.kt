package com.pearparinya.automovie

import com.pearparinya.automovie.stand.StandOwnershipRegistry
import org.junit.Assert.*
import org.junit.Test

class StandBattleCostumeRegistryTest {
    @Test fun everyCanonicalHumanHasDistinctBattleCostume() {
        val entries = StandOwnershipRegistry.all
        val outfits = entries.map { requireNotNull(StandBattleCostumeRegistry.outfit(it.alias)) }
        assertEquals(25, outfits.size)
        assertEquals(25, outfits.toSet().size)
        assertEquals(25, outfits.map { it.substringBefore("; Bottom:") }.toSet().size)
        assertEquals(entries.map { it.alias }.toSet(), StandBattleCostumeRegistry.outfits.keys)
        for (outfit in outfits) {
            assertTrue(outfit.contains("Bottom:") && outfit.contains("Shoes:") && outfit.contains("Accessories:"))
            assertFalse(Regex("royal coat|imperial jacket|double-breasted", RegexOption.IGNORE_CASE).containsMatchIn(outfit))
        }
        assertTrue(requireNotNull(CharacterCostumeRegistry.outfit("PIAROS")).contains("filigree coat"))
    }
}
