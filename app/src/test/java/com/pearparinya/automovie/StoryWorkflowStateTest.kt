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
    @Test fun recoveryRevalidatesReadinessAndRejectsBusyWork() {
        val state=StoryWorkflowState()
        assertTrue(state.canResume(true,true,true,false))
        assertFalse(state.canResume(false,true,true,false))
        assertFalse(state.canResume(true,false,true,false))
        assertFalse(state.canResume(true,true,false,false))
        assertFalse(state.canResume(true,true,true,true))
        assertTrue(state.begin(true,true,false))
        assertFalse(state.canResume(true,true,true,false))
        state.retry()
        assertTrue(state.canResume(true,true,true,false))
    }
    @Test fun restoredAutoSkipRequiresRolesAndEquipment() {
        val state=StoryWorkflowState()
        assertTrue(state.canSkipRestored(true,true,true,true,true))
        assertFalse(state.canSkipRestored(false,true,true,true,true))
        assertFalse(state.canSkipRestored(true,false,true,true,true))
        assertFalse(state.canSkipRestored(true,true,false,true,true))
        assertFalse(state.canSkipRestored(true,true,true,false,true))
        assertFalse(state.canSkipRestored(true,true,true,true,false))
        assertTrue(state.begin(true,true,false))
        assertFalse(state.canSkipRestored(true,true,true,true,true))
    }
}
