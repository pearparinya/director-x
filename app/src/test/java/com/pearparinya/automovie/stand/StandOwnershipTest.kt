package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandOwnershipTest {
    private val pia = StandProject(StandChannel.PIA, "p1")
    private val universe = StandProject(StandChannel.UNIVERSE, "p1")

    @Test fun piaStartsWithOracle() {
        assertEquals("PIEROS", StandOwnership.restore(pia).ownerOf("ST-013"))
    }
    @Test fun universeStartsWithoutPiaOwner() {
        assertNull(StandOwnership.restore(universe).ownerOf("ST-013"))
    }
    @Test(expected = IllegalArgumentException::class)
    fun cannotRemoveOracleFromPia() { StandOwnership.restore(pia).remove("ST-013") }
    @Test(expected = IllegalArgumentException::class)
    fun cannotRestoreWrongPiaOwner() { StandOwnership.restore(pia, mapOf("ST-013" to "other")) }
    @Test(expected = IllegalArgumentException::class)
    fun cannotAssignWrongPiaOwner() { StandOwnership.restore(pia).assign("ST-013", "other") }
    @Test fun projectIsolation() {
        val first = StandOwnership.restore(universe).assign("ST-013", "PIEROS")
        val second = StandOwnership.restore(StandProject(StandChannel.UNIVERSE, "p2")).assign("ST-001", "CHAR_103")
        assertEquals("PIEROS", first.ownerOf("ST-013"))
        assertNull(second.ownerOf("ST-013"))
        assertEquals("CHAR_103", second.ownerOf("ST-001"))
        assertEquals("PIEROS", StandOwnership.restore(pia).ownerOf("ST-013"))
    }
    @Test fun immutableAssignment() {
        val original = StandOwnership.restore(universe)
        val changed = original.assign("ST-001", "CHAR_103")
        assertNull(original.ownerOf("ST-001"))
        assertEquals("CHAR_103", changed.ownerOf("ST-001"))
        assertNull(changed.remove("ST-001").ownerOf("ST-001"))
    }
    @Test fun roundTrip() {
        val state = StandOwnership.restore(pia).assign("ST-002", "CHAR_138")
        assertEquals(state.snapshot(), StandOwnership.restore(pia, state.snapshot()).snapshot())
    }
}
