package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class IntelligenceVisualContractTest {
    @Test fun sharedTemporalDirection() {
        assertTrue(IntelligenceVisualContract.IMAGE.contains("before motion begins"))
        assertTrue(IntelligenceVisualContract.VIDEO.contains("specified action towards its end state"))
        assertTrue(IntelligenceVisualContract.shortFlowDirection().contains("8-second vertical 9:16"))
        assertTrue(IntelligenceCreativePlanner.plan(1,1,1,false).direction().contains(IntelligenceVisualContract.PLANNING))
    }
    @Test fun compactFlowUsesSharedContract() {
        val spec = FlowSceneSpec(emptyList(),"","","","Still room","room","still","still",8,"9:16")
        val prompt = CompactFlowPrompt.build(spec,"Static camera",true)
        assertTrue(prompt.contains(IntelligenceVisualContract.VIDEO))
        assertTrue(prompt.contains("No speech"))
    }
    @Test fun shortFlowUsesSharedContract() {
        val spec = FlowSceneSpec(emptyList(),"","","","Still room","room","still","still",8,"9:16")
        val prompt = ShortFlowPrompt.build(spec,"Static camera",true)
        assertTrue(prompt.contains(IntelligenceVisualContract.VIDEO))
        assertTrue(prompt.contains("<duration>8</duration>"))
    }
}
