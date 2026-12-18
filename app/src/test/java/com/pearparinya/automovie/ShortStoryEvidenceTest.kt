package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortStoryEvidenceTest {
    private fun fixture()=JSONObject().put("prop","bucket").put("start1","PIA stands beside a well holding an empty pot")
        .put("beat1","PIA looks at the cracked bucket on the ground").put("beat2","Water leaks from the bucket")
        .put("beat3","PIA lifts the bucket from the ground").put("beat4","PIA tips the bucket over the pot, but the water misses and spills on the ground. PIA looks surprised and disappointed.")
        .put("place3","hands").put("place4","ground").put("end4","bucket on ground, water on ground").put("speech4","PIA: สำเร็จ!")
    // Owner phone excerpt, not reconstructed missing intermediate frames.
    private fun ownerBowl()=JSONObject().put("prop","rice bowl")
        .put("start1","PIA stands on the porch floor looking down at the empty porch floor.")
        .put("beat1","PIA notices the empty rice bowl on the porch floor and reaches down to pick up the rice bowl from the porch floor.")
        .put("beat2","PIA watches as the greedy cat kicks the rice bowl across the porch floor.")
        .put("beat3","PIA slides the rice bowl across the porch floor toward the greedy cat.")
        .put("beat4","The greedy cat knocks the rice bowl onto its side, spilling the rice onto the porch floor.")
        .put("end4","The rice bowl lies on its side, spilling rice onto the porch floor, while the greedy cat sniffs the mess.")
    @Test fun ownerEmptyBowlCannotSpillWithoutRefill() {
        val issues=ShortStoryEvidence.issues(ownerBowl())
        assertTrue(issues.any { it.getString("code")=="CONTENT_STATE_CONFLICT" && it.getString("field")=="beat4" })
    }
    @Test fun reachingForBowlIsNotCompletedTransfer() {
        val x=ownerBowl().put("place0","porch floor").put("place1","PIA")
        assertTrue(1 in ShortPropMotion.missing(x))
        x.put("beat1","PIA picks up the rice bowl from the porch floor.")
        assertFalse(1 in ShortPropMotion.missing(x))
    }
    @Test fun explicitRefillOrUnrelatedSpillDoesNotTriggerEmptyBowlConflict() {
        val x=ownerBowl()
        fun conflict(row:JSONObject)=ShortStoryEvidence.issues(row).any { it.getString("code")=="CONTENT_STATE_CONFLICT" }
        assertFalse(conflict(JSONObject(x.toString()).put("beat3","PIA fills the rice bowl with rice.")))
        assertFalse(conflict(JSONObject(x.toString()).put("beat4","The cat knocks the rice bowl over. PIA spills water from a cup.")))
        assertFalse(conflict(JSONObject(x.toString()).put("beat4","The cat knocks the rice bowl over, but no rice spills.")))
        assertFalse(conflict(JSONObject(x.toString()).put("beat1","PIA notices the rice bowl.")))
    }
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
