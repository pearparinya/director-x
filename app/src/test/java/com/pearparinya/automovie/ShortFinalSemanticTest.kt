package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortFinalSemanticTest {
    private fun fixture()=JSONObject().put("prop","bowl").put("support","dog").put("beat1","PIA sees chicken grab bowl from table").put("beat2","Chicken runs toward pond with bowl").put("beat3","PIA grabs bowl from chicken").put("beat4","PIA drops bowl onto ground").put("speech2","SUPPORT: โฮ่ง!")
    @Test fun liveCastAndVoice() {
        val codes=ShortGroundedReview.issues(fixture()).map { it.getString("code") }
        assertTrue(codes.contains("UNUSED_ANIMAL_CAST"))
        assertTrue(codes.contains("ANIMAL_VOICE_AS_DIALOGUE"))
    }
    @Test fun absentAnimalLocalRepair() {
        val x=fixture(); ShortLocalSemantic.normalize(x)
        assertEquals("",x.getString("support")); assertEquals("",x.getString("speech2"))
        assertEquals("Chicken runs toward pond with bowl",x.getString("beat2"))
    }
    @Test fun lockedCastPreserved() {
        val x=fixture(); ShortLocalSemantic.normalize(x,setOf("beat4"))
        assertEquals("dog",x.getString("support")); assertEquals("SUPPORT: โฮ่ง!",x.getString("speech2"))
    }
    @Test fun birdTransferRequiresEvidence() {
        assertTrue(ShortGroundedReview.issues(fixture()).any { it.getString("code")=="UNSPECIFIED_ANIMAL_TRANSFER" })
    }
    @Test fun explicitBirdAnatomy() {
        val x=fixture().put("beat1","Chicken grabs bowl rim with beak").put("beat2","Chicken carries bowl with beak")
        assertFalse(ShortGroundedReview.issues(x).any { it.getString("code")=="UNSPECIFIED_ANIMAL_TRANSFER" })
    }
    @Test fun unrelatedEndingIsNotResolution() {
        assertFalse(ShortBeatRules.ending("PIA sees chicken grab bowl from table","PIA drops bowl onto ground","bowl on ground broken, PIA laughing","bowl"))
    }
}
