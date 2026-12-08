package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class SocialAgentRoleIntegrationTest {
    @Test fun newWriterAndReviewerGetDistinctResponsibilities() {
        val writer=IntelligenceAgentRoles.socialPrompt("brief",false) { false }
        val reviewer=IntelligenceAgentRoles.socialPrompt("review",true) { false }
        assertTrue(writer.contains(IntelligenceAgentRoles.Role.LEARNING.direction))
        assertTrue(reviewer.contains(IntelligenceAgentRoles.Role.QUALITY_REVIEWER.direction))
        assertFalse(reviewer.contains(IntelligenceAgentRoles.Role.LEARNING.direction))
        assertTrue(writer.contains(IntelligenceAgentRoles.Role.PRODUCT_CONTENT.direction))
    }
    @Test fun matchedLegacyPromptIsUnchanged() {
        for(review in listOf(false,true)) {
            assertEquals("exact original",IntelligenceAgentRoles.socialPrompt("exact original",review) { it=="exact original" })
        }
    }
}
