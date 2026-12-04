package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandWorldBuilderTest {
    @Test fun approvedGeographyCoversEveryCanonicalHuman() {
        val registry = StandWorldBuilder.geography
        assertEquals(25, registry.size)
        assertEquals(StandOwnershipRegistry.all.map { it.humanId }.toSet(), registry.keys)
        assertEquals(25, registry.values.map { it.country }.toSet().size)
        assertEquals(25, registry.values.map { it.city }.toSet().size)
        registry.forEach { (id, home) ->
            val current = StandWorldBuilder.homeLocation(id)
            assertEquals(home.country, current.country)
            assertEquals(home.city, current.city)
            assertEquals(home.environment, current.environment)
            assertTrue(home.environment.isNotBlank())
            StandStoryType.values().forEach { type ->
                val setting = StandWorldBuilder.location(type, "test", id)
                assertTrue(setting.contains(home.city + ", " + home.country))
            }
        }
        assertEquals("Satun", StandWorldBuilder.homeLocation(StandCatalog.PIEROS).city)
        assertEquals("Thailand", StandWorldBuilder.homeLocation(StandCatalog.PIEROS).country)
    }
    @Test fun currentLocationDoesNotRewriteHomeIdentity() {
        val home = StandWorldBuilder.homeLocation(StandCatalog.PIEROS)
        val destination = StandWorldBuilder.homeLocation("CHAR_135")
        val setting = StandWorldBuilder.location(StandStoryType.ORIGIN, "test", destination)
        assertTrue(setting.contains("Tokyo, Japan"))
        assertEquals(home, StandWorldBuilder.homeLocation(StandCatalog.PIEROS))
        assertFalse(setting.contains("Satun"))
    }

    @Test fun allStoryTypesHaveDistinctLocations() {
        val locations = StandStoryType.values().map { StandWorldBuilder.location(it) }
        assertTrue(locations.all { it.isNotBlank() })
        assertEquals(locations.size, locations.toSet().size)
    }
    @Test fun projectLocationVariesWithoutBreakingContinuity() {
        val locations = StandStoryType.values().flatMap { type ->
            val a = StandWorldBuilder.location(type, "a")
            val b = StandWorldBuilder.location(type, "b")
            assertNotEquals(a, b)
            assertEquals(a, StandWorldBuilder.location(type, "a"))
            listOf(a, b)
        }
        assertEquals(20, locations.toSet().size)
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
