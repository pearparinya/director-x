package com.pearparinya.automovie

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class IntelligenceMultimodalTest {
    @Test fun validatesFilesAndRejectsDuplicateIds() {
        val file = File.createTempFile("visual",".png")
        try {
            file.writeBytes(byteArrayOf(1,2,3))
            IntelligenceMultimodal.validateInputs(listOf("a" to file))
            assertTrue(runCatching { IntelligenceMultimodal.validateInputs(listOf("a" to file," A " to file)) }.isFailure)
            assertTrue(runCatching { IntelligenceMultimodal.validateInputs(listOf("" to file)) }.isFailure)
            assertTrue(runCatching { IntelligenceMultimodal.validateInputs(emptyList()) }.isFailure)
        } finally { file.delete() }
    }
    @Test fun refusesUnknownQuotaAndUnsupportedReference() {
        assertFalse(IntelligenceModelRouter.imageEligible(true,true,true,null))
        assertFalse(IntelligenceModelRouter.imageEligible(true,false,true,10))
        assertFalse(IntelligenceModelRouter.imageEligible(false,true,true,10))
        assertTrue(IntelligenceModelRouter.imageEligible(true,true,true,1))
    }
    @Test fun freeModelLabelIsNotPaidOrEmpty() {
        assertTrue(IntelligenceMultimodal.freeVisionModel("openrouter/free"))
        assertTrue(IntelligenceMultimodal.freeVisionModel("vendor/model:free"))
        assertFalse(IntelligenceMultimodal.freeVisionModel(":free"))
        assertFalse(IntelligenceMultimodal.freeVisionModel("vendor/model"))
    }
}
