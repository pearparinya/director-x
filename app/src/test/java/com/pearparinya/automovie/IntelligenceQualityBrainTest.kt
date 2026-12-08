package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceQualityBrainTest {
    @Test fun blockersOverrideApproval() {
        val report=IntelligenceQualityBrain.assess(listOf("missing master","missing master"),emptyList(),true,true)
        assertEquals(IntelligenceQualityBrain.Status.BLOCKED,report.status)
        assertEquals(1,report.blockers.size)
    }
    @Test fun structureAndHumanApprovalAreDistinct() {
        assertEquals(IntelligenceQualityBrain.Status.STRUCTURE_VALID,IntelligenceQualityBrain.assess(emptyList(),emptyList()).status)
        assertEquals(IntelligenceQualityBrain.Status.NEEDS_REVIEW,IntelligenceQualityBrain.assess(emptyList(),emptyList(),true,false).status)
        assertEquals(IntelligenceQualityBrain.Status.HUMAN_APPROVED,IntelligenceQualityBrain.assess(emptyList(),emptyList(),true,true).status)
        assertEquals(IntelligenceQualityBrain.Status.NEEDS_REVIEW,IntelligenceQualityBrain.assess(emptyList(),listOf("uncertain"),true,true).status)
    }
    @Test fun changedEvidenceCannotPass() {
        assertFalse(IntelligenceQualityBrain.currentApproval("old","new"))
        assertFalse(IntelligenceQualityBrain.currentApproval("",null))
        assertTrue(IntelligenceQualityBrain.currentApproval("same","same"))
        val result=IntelligenceQualityBrain.visionResult(false) { error("stale observation must not be used") }
        assertEquals(AccessoryVisionReview.Decision.REVIEW,result.decision)
    }
}
