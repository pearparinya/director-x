package com.pearparinya.automovie
import com.pearparinya.automovie.stand.*
import org.junit.Assert.*
import org.junit.Test

class StandWeaponLedgerTest {
    private val ownership = StandOwnership.restore(StandProject(StandChannel.PIA,"weapon-test"))
    private val presence = StandPresence("ST-013","PIEROS",true)
    private fun beat(event: String, owner: String = "PIEROS") = StandStoryBeat(
        StandStoryScene(1,listOf(presence)), "test",
        listOf(StandWeaponEvent("ST-013",owner,"Void oracle sigil",event)))
    @Test fun crossEpisodeReplay() {
        val first = SceneWeaponLedger.replayBeats(ownership,listOf(beat(" activate ")))
        assertEquals(WeaponStateMachine.State.ACTIVE,first["ST-013"])
        val second = SceneWeaponLedger.replayBeats(ownership,listOf(beat("USE")),first)
        assertEquals(first,second)
        val dismissed = StandStoryBeat(StandStoryScene(1,listOf(presence.dismiss())),"dismiss")
        assertFalse(SceneWeaponLedger.replayBeats(ownership,listOf(dismissed),second).containsKey("ST-013"))
    }
    @Test fun dismissedStandCannotReusePreviousEpisodeActivation() {
        val active = SceneWeaponLedger.replayBeats(ownership,listOf(beat("ACTIVATE")))
        val dismissed = StandStoryBeat(StandStoryScene(1,listOf(presence.dismiss())),"dismiss")
        val cleared = SceneWeaponLedger.replayBeats(ownership,listOf(dismissed),active)
        assertFalse(cleared.containsKey("ST-013"))
        assertTrue(runCatching { SceneWeaponLedger.replayBeats(ownership,listOf(beat("USE")),cleared) }.isFailure)
        val reactivated = SceneWeaponLedger.replayBeats(ownership,listOf(beat("ACTIVATE")),cleared)
        assertEquals(WeaponStateMachine.State.ACTIVE,reactivated["ST-013"])
        assertEquals("PIEROS",ownership.ownerOf("ST-013"))
    }
    @Test fun rejectsWrongOwnerAndPrematureUse() {
        assertTrue(runCatching { SceneWeaponLedger.replayBeats(ownership,listOf(beat("ACTIVATE","CHAR_103"))) }.isFailure)
        assertTrue(runCatching { SceneWeaponLedger.replayBeats(ownership,listOf(beat("USE"))) }.isFailure)
    }
}
