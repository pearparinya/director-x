package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandStoryProductionTest {
    @Test fun previousLocationSurvivesNewEpisodeAcrossBothChannels() {
        val destination = StandWorldBuilder.homeLocation("CHAR_135")
        for (channel in StandChannel.values()) {
            val initial = StandOwnership.restore(StandProject(channel, "geography"))
            val first = StandStoryProduction.generate(initial, StandStoryType.ORIGIN)
            assertNotNull(first.currentLocation)
            val next = StandStoryProduction.generate(first.ownership, StandStoryType.RIVALRY,
                priorVitals = first.vitals, previousLocation = destination)
            assertEquals(destination, next.currentLocation)
            assertTrue(next.beats.all { it.narrative.startsWith("สถานที่: Tokyo, Japan") })
            val third = StandStoryProduction.generate(next.ownership, StandStoryType.RESCUE,
                priorVitals = next.vitals, previousLocation = next.currentLocation)
            assertEquals(destination, third.currentLocation)
            assertTrue(third.beats.all { it.narrative.startsWith("สถานที่: Tokyo, Japan") })
        }
        assertEquals("Satun", StandWorldBuilder.homeLocation(StandCatalog.PIEROS).city)
    }

    @Test fun allTypesAndChannelsProduceValidScenes() {
        for (channel in StandChannel.values()) for (type in StandStoryType.values()) {
            val initial = StandOwnership.restore(StandProject(channel, "production"))
            val result = StandStoryProduction.generate(initial, type)
            assertEquals(4, result.beats.size)
            assertTrue(StandStoryEngine.validate(result.ownership, result.episode))
            assertTrue(result.beats[2].narrative.contains("พลังชีวิต"))
            assertTrue(initial.snapshot().all { (id, owner) -> result.ownership.isOwner(id, owner) })
        }
    }
    @Test fun existingOwnersPreserved() {
        val initial = StandOwnership.restore(StandProject(StandChannel.UNIVERSE, "existing"))
            .assign("ST-001", "CHAR_103").assign("ST-002", "CHAR_138")
        val result = StandStoryProduction.generate(initial, StandStoryType.RIVALRY)
        assertEquals(initial.snapshot(), result.ownership.snapshot())
    }
    @Test fun piaLockRetained() {
        val initial = StandOwnership.restore(StandProject(StandChannel.PIA, "pia"))
        val result = StandStoryProduction.generate(initial, StandStoryType.RESCUE)
        assertEquals(StandCatalog.PIEROS, result.ownership.ownerOf("ST-013"))
    }
    @Test(expected = IllegalArgumentException::class)
    fun aiModeNeverSilentlyFallsBack() {
        StandStoryProduction.generate(StandOwnership.restore(StandProject(StandChannel.PIA, "ai")),
            StandStoryType.ORIGIN, StandWritingMode.AI_KOTLIN)
    }
}
