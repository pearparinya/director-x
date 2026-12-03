package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandOwnershipRegistryTest {
    @Test fun canonicalRegistryHasUniqueOwnersAndCostumes() {
        val humans = StandOwnershipRegistry.all
        assertEquals(25, humans.size)
        assertEquals(25, humans.map { it.humanId }.toSet().size)
        assertEquals(25, humans.map { it.costumeId }.toSet().size)
        assertEquals(9, humans.count { it.standId == null })
        assertEquals(16, humans.count { it.standId != null })
        assertEquals(StandCatalog.all.map { it.id }.toSet(), humans.mapNotNull { it.standId }.toSet())
        assertEquals("PIEROS", StandOwnershipRegistry.owner("ST-013")?.humanId)
    }

    @Test fun bothChannelsRejectEveryWrongOwnerAndNonOwner() {
        for (channel in StandChannel.values()) {
            for (stand in StandCatalog.all) {
                for (human in StandOwnershipRegistry.all) {
                    assertEquals(human.standId == stand.id, StandCatalog.permitsOwner(channel, stand.id, human.humanId))
                }
                assertFalse(StandCatalog.permitsOwner(channel, stand.id, "UNKNOWN"))
                assertFalse(StandCatalog.permitsOwner(channel, stand.id, ""))
            }
            assertFalse(StandCatalog.permitsOwner(channel, "ST-999", "PIEROS"))
        }
    }
}
