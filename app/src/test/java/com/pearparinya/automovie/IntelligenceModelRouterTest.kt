package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceModelRouterTest {
    @Test fun checkpointAndReadyRoutesRankFirst() {
        val scores = mapOf(
            "slow" to IntelligenceModelRouter.RouteScore(false,500,0,100,false),
            "ready" to IntelligenceModelRouter.RouteScore(false,0,0,200,false),
            "saved" to IntelligenceModelRouter.RouteScore(true,999,5,999,false))
        assertEquals(listOf("saved","ready","slow"),IntelligenceModelRouter.rank(scores.keys.toList()) { scores.getValue(it) })
    }
    @Test fun stableTieAndMeasuredLatency() {
        val a=IntelligenceModelRouter.RouteScore(false,0,0,20,false)
        val b=a.copy(latencyMillis=10)
        assertEquals(listOf("b","a","c"),IntelligenceModelRouter.rank(listOf("a","b","c")) { if(it=="b") b else a })
    }
    @Test fun explicitCandidateScopeAndRoundRobin() {
        val rows=listOf("g1","g2","c1")
        assertEquals("g2",IntelligenceModelRouter.select(listOf('g','c'),rows,{ it.first() },{ false },1))
        assertEquals("c1",IntelligenceModelRouter.select(listOf('g','c'),listOf("c1"),{ it.first() },{ false },0))
        assertNull(IntelligenceModelRouter.select(listOf('g'),listOf("c1"),{ it.first() },{ false },0))
    }
    @Test(expected=IllegalStateException::class)
    fun quotaDoesNotSwitchProvider() {
        IntelligenceModelRouter.select(listOf('g','c'),listOf("g1","c1"),{ it.first() },{ it=='g' },0)
    }
}
