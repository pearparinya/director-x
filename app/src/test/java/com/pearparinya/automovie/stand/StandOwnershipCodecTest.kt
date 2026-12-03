package com.pearparinya.automovie.stand

import org.junit.Assert.*
import org.junit.Test

class StandOwnershipCodecTest {
    private val project = StandProject(StandChannel.PIA, "project-1")
    @Test fun historicalOwnershipRoundTripDoesNotRemap() {
        val old = mapOf("ST-001" to "legacy-rival", "ST-013" to "PIEROS")
        val historical = StandOwnership.restoreHistorical(project, old)
        val decoded = StandOwnershipCodec.decode(project, StandOwnershipCodec.encode(historical))
        assertEquals(old, decoded.snapshot())
        assertTrue(decoded.legacyReadOnly)
        assertTrue(runCatching { decoded.assign("ST-001", "CHAR_103") }.isFailure)
        assertTrue(runCatching { decoded.remove("ST-001") }.isFailure)
        assertTrue(runCatching { StandOwnership.restore(project, old) }.isFailure)
        assertEquals(old, decoded.snapshot())
    }

    @Test fun canonicalOwnershipRemainsWritable() {
        val canonical = StandOwnership.restore(project).assign("ST-001", "CHAR_103")
        val decoded = StandOwnershipCodec.decode(project, StandOwnershipCodec.encode(canonical))
        assertFalse(decoded.legacyReadOnly)
        assertEquals("CHAR_138", decoded.assign("ST-002", "CHAR_138").ownerOf("ST-002"))
    }

    @Test fun roundTrip() {
        val state = StandOwnership.restore(project).assign("ST-001", "CHAR_103")
        val restored = StandOwnershipCodec.decode(project, StandOwnershipCodec.encode(state))
        assertEquals(state.snapshot(), restored.snapshot())
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectDifferentChannel() {
        StandOwnershipCodec.decode(project.copy(channel = StandChannel.UNIVERSE),
            StandOwnershipCodec.encode(StandOwnership.restore(project)))
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectDifferentProject() {
        StandOwnershipCodec.decode(project.copy(projectId = "project-2"),
            StandOwnershipCodec.encode(StandOwnership.restore(project)))
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectTamperedOracle() {
        val raw = StandOwnershipCodec.encode(StandOwnership.restore(project)).replace("PIEROS", "CHAR_103")
        StandOwnershipCodec.decode(project, raw)
    }
}
