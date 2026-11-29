package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandWorldBuilderTest {
    @Test fun allStoryTypesHaveDistinctLocations() {
        val locations = StandStoryType.values().map { StandWorldBuilder.location(it) }
        assertTrue(locations.all { it.isNotBlank() })
        assertEquals(locations.size, locations.toSet().size)
    }
    @Test fun permanentPresenterOutfitDoesNotExposeHiddenStandId() {
        val first = StandOwnership.restore(StandProject(StandChannel.PIA, "one"))
        val second = StandOwnership.restore(StandProject(StandChannel.PIA, "two"))
        val a = StandSignatureFashion.direction(first, setOf(StandCatalog.PIEROS))
        assertEquals(a, StandSignatureFashion.direction(second, setOf(StandCatalog.PIEROS)))
        assertTrue(a.contains("royal purple black gold"))
        assertFalse(a.contains(StandCatalog.SUPREME_ID))
    }
}
