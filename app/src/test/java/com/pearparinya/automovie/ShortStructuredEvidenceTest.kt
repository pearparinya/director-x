package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortStructuredEvidenceTest {
    private fun fixture(entity:String, obstacle:String, response:String, outcome:String):JSONObject {
        val x=JSONObject().put("prop",entity).put("beat1","PIA notices the "+entity)
            .put("beat2",obstacle).put("beat3",response).put("beat4",outcome)
            .put("end2",obstacle).put("end4",outcome)
            .put("end1","PIA near "+entity).put("start2","PIA near "+entity)
            .put("start3",obstacle).put("end3",response).put("start4",response)
        val evidence=JSONObject().put("entity",entity).put("obstacleBeat",2).put("responseBeat",3).put("resultBeat",4)
            .put("obstacle",obstacle).put("response",response).put("outcome",outcome).put("before",obstacle).put("after",outcome)
        return x.put(ShortStructuredEvidence.key,evidence.toString())
    }
    @Test fun grounded0() { assertTrue(ShortStructuredEvidence.repairPayoff(fixture("bucket","bucket has a hole","PIA plugs the bucket","bucket holds water"))) }
    @Test fun stale0() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("bucket","bucket has a hole","PIA plugs the bucket","bucket holds water").put("end4","PIA smiles"))) }
    @Test fun grounded1() { assertTrue(ShortStructuredEvidence.repairPayoff(fixture("door","door is stuck","PIA clears the door","door opens freely"))) }
    @Test fun stale1() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("door","door is stuck","PIA clears the door","door opens freely").put("end4","PIA smiles"))) }
    @Test fun grounded2() { assertTrue(ShortStructuredEvidence.repairPayoff(fixture("wheel","wheel is blocked","PIA clears the wheel","wheel moves freely"))) }
    @Test fun stale2() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("wheel","wheel is blocked","PIA clears the wheel","wheel moves freely").put("end4","PIA smiles"))) }
    @Test fun grounded3() { assertTrue(ShortStructuredEvidence.repairPayoff(fixture("lid","lid is loose","PIA tightens the lid","lid stays tight"))) }
    @Test fun stale3() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("lid","lid is loose","PIA tightens the lid","lid stays tight").put("end4","PIA smiles"))) }
    @Test fun grounded4() { assertTrue(ShortStructuredEvidence.repairPayoff(fixture("box","box is broken","PIA repairs the box","box stays closed"))) }
    @Test fun stale4() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("box","box is broken","PIA repairs the box","box stays closed").put("end4","PIA smiles"))) }
    @Test fun negatedIntervention() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("door","door is stuck","PIA does not clear the door","door opens freely"))) }
    @Test fun explicitCausalReveal() {
        val x=fixture("letter","letter is missing","PIA opens the letter drawer","PIA reveals the letter because PIA opens the letter drawer")
        assertTrue(ShortStructuredEvidence.causalPayoff(x))
    }
    @Test fun inventedCauseRejected() {
        val x=fixture("letter","letter is missing","PIA opens the letter drawer","PIA reveals the letter because PIA opens the letter box")
        assertFalse(ShortStructuredEvidence.causalPayoff(x))
    }
    @Test fun reactionNotCausalResult() {
        val x=fixture("letter","letter is missing","PIA opens the letter drawer","PIA smiles at the letter because PIA opens the letter drawer")
        assertFalse(ShortStructuredEvidence.causalPayoff(x))
    }
    @Test fun missingEvidence() { assertFalse(ShortStructuredEvidence.repairPayoff(JSONObject())) }
    @Test fun imaginedResult() { assertFalse(ShortStructuredEvidence.repairPayoff(fixture("bucket","bucket has a hole","PIA plugs the bucket","bucket might hold water"))) }
}
