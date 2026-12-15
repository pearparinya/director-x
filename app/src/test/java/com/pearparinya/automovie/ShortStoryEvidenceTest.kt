package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortStoryEvidenceTest {
    private fun fixture()=JSONObject().put("prop","bucket").put("start1","PIA stands beside a well holding an empty pot")
        .put("beat1","PIA looks at the cracked bucket on the ground").put("beat2","Water leaks from the bucket")
        .put("beat3","PIA lifts the bucket from the ground").put("beat4","PIA tips the bucket over the pot, but the water misses and spills on the ground. PIA looks surprised and disappointed.")
        .put("place3","hands").put("place4","ground").put("end4","bucket on ground, water on ground").put("speech4","PIA: สำเร็จ!")
    @Test fun observedFixture() {
        val codes=ShortStoryEvidence.issues(fixture()).map { it.getString("code") }
        assertTrue(codes.contains("UNSHOWN_PROP_RELEASE")); assertTrue(codes.contains("DIALOGUE_OUTCOME_CONFLICT"))
        assertFalse(ShortStoryEvidence.negativePayoff(fixture()))
    }
    @Test fun explicitRelease() {
        val x=fixture().put("beat4","PIA tips the bucket and puts the bucket on the ground")
        assertFalse(ShortStoryEvidence.issues(x).any { it.getString("code")=="UNSHOWN_PROP_RELEASE" })
    }
    @Test fun retainedHolder() {
        assertFalse(ShortStoryEvidence.issues(fixture().put("place4","hands")).any { it.getString("code")=="UNSHOWN_PROP_RELEASE" })
    }
    @Test fun causalFailure() {
        val x=fixture().put("beat4","Water leaks through the cracked bucket because the crack opens. PIA sighs.").put("end4","bucket leaks onto ground")
        assertTrue(ShortStoryEvidence.negativePayoff(x))
    }
    @Test fun unrelatedFailure() {
        assertFalse(ShortStoryEvidence.negativePayoff(fixture().put("beat4","PIA spills tea because the cup breaks")))
    }
    @Test fun explicitOccupiedHands() {
        val x=fixture().put("beat4","PIA tips the bucket over the pot with both hands")
        assertTrue(ShortStoryEvidence.issues(x).any { it.getString("code")=="SECONDARY_HAND_CONFLICT" })
    }
    @Test fun releaseSecondaryFirst() {
        val x=fixture().put("beat2","PIA puts the pot down. Water leaks from the bucket").put("beat4","PIA tips the bucket over the pot with both hands")
        assertFalse(ShortStoryEvidence.issues(x).any { it.getString("code")=="SECONDARY_HAND_CONFLICT" })
    }
}
