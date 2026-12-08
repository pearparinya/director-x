package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class CompactFlowOrderedTurnsTest {
    private val spec=FlowSceneSpec(
        listOf(FlowPerson("กวิน","adult man","left","blue shirt")),
        "","","","Still room","room","still","still",8,"9:16",
        offscreen=listOf("รินรดา"),
        turns=listOf(FlowDialogueTurn("กวิน","สวัสดีครับ"),FlowDialogueTurn("รินลดา","สวัสดีค่ะ")))
    @Test fun orderedTurnsAreNotDropped() {
        val prompt=CompactFlowPrompt.build(spec,"Static camera",false)
        assertTrue(prompt.contains("Turn 1: Only กวิน"))
        assertTrue(prompt.contains("Turn 2: Off-screen character รินลดา"))
        assertTrue(prompt.indexOf("สวัสดีครับ") in 0 until prompt.indexOf("สวัสดีค่ะ"))
        assertTrue(prompt.contains("all visible mouths remain closed"))
    }
    @Test fun silentOverrideSuppressesAllTurns() {
        val prompt=CompactFlowPrompt.build(spec,"Static camera",true)
        assertFalse(prompt.contains("สวัสดี"))
        assertTrue(prompt.contains("No speech"))
    }
}
