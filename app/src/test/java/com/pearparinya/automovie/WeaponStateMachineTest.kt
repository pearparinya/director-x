package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test
import com.pearparinya.automovie.stand.StandChannel

class WeaponStateMachineTest {
    private val id = "CHAR_130"
    private fun action(event: WeaponStateMachine.Event) =
        WeaponStateMachine.Action(id, "Shadow blade", event)
    @Test fun activationUseAndDismissAcrossScenes() {
        val active = WeaponStateMachine.transition(emptyMap(), listOf(action(WeaponStateMachine.Event.ACTIVATE)), setOf(id))
        assertEquals(WeaponStateMachine.State.ACTIVE, active[id])
        assertEquals(active, WeaponStateMachine.transition(active, emptyList(), emptySet()))
        assertEquals(active, WeaponStateMachine.transition(active, listOf(action(WeaponStateMachine.Event.USE)), setOf(id)))
        assertEquals(WeaponStateMachine.State.DORMANT, WeaponStateMachine.transition(active, listOf(action(WeaponStateMachine.Event.DISMISS)), setOf(id))[id])
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsUseBeforeActivation() {
        WeaponStateMachine.transition(emptyMap(), listOf(action(WeaponStateMachine.Event.USE)), setOf(id))
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsAbsentActor() {
        WeaponStateMachine.transition(emptyMap(), listOf(action(WeaponStateMachine.Event.ACTIVATE)), emptySet())
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongStandOwner() {
        WeaponStateMachine.transition(emptyMap(), listOf(WeaponStateMachine.Action("ST-013", "Void oracle sigil", WeaponStateMachine.Event.ACTIVATE, id)), setOf("ST-013"), StandChannel.PIA, mapOf("ST-013" to "PIEROS"))
    }
}
