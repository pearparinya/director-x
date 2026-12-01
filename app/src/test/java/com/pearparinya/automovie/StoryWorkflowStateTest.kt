package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class StoryWorkflowStateTest {
    @Test fun readinessAndBacktracking() {
        val state=StoryWorkflowState()
        assertEquals(StoryWorkflowState.Step.STORY,state.step(false,true))
        assertEquals(StoryWorkflowState.Step.CAST,state.step(true,false))
        assertEquals(StoryWorkflowState.Step.CREATE,state.step(true,true))
        assertEquals(StoryWorkflowState.Step.CAST,state.step(true,false))
        assertFalse(state.begin(false,true,false))
        assertFalse(state.begin(true,false,false))
    }
    @Test fun duplicateAndRetry() {
        val state=StoryWorkflowState()
        assertFalse(state.begin(true,true,true))
        assertTrue(state.begin(true,true,false))
        assertFalse(state.begin(true,true,false))
        state.retry()
        assertTrue(state.begin(true,true,false))
    }
}
