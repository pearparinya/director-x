package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceAgentRolesTest {
    @Test fun registryAndStoryResponsibilities() {
        assertEquals(20,IntelligenceAgentRoles.Role.entries.size)
        val roles=IntelligenceAgentRoles.story(false)
        assertEquals(roles.size,roles.distinct().size)
        assertTrue(roles.contains(IntelligenceAgentRoles.Role.IMAGE_PROMPT))
        assertTrue(roles.contains(IntelligenceAgentRoles.Role.FLOW_PROMPT))
        assertTrue(IntelligenceAgentRoles.guidance(roles).contains("eight seconds"))
    }
    @Test fun recoveryDoesNotRequestFreshWriting() {
        val roles=IntelligenceAgentRoles.story(true)
        assertTrue(roles.contains(IntelligenceAgentRoles.Role.RECOVERY))
        assertFalse(roles.contains(IntelligenceAgentRoles.Role.STORY_WRITER))
        assertTrue(IntelligenceAgentRoles.guidance(roles).contains("only requested fields"))
    }
}
