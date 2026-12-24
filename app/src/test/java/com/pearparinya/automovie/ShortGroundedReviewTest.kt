package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortGroundedReviewTest {
    private fun fixture()=JSONObject().put("prop","ladle").put("place0","table").put("place1","table").put("place2","floor").put("place3","hand").put("place4","hand")
        .put("beat1","PIA looks at the empty ladle holder").put("beat2","Cat pushes the ladle off the table").put("beat3","PIA picks up the ladle from floor").put("beat4","PIA pours soup with ladle into bowl").put("speech4","PIA: อร่อย!")
    @Test fun observedLiveFixture() {
        assertEquals(setOf("UNCLEAN_FOOD_CONTACT","UNOBSERVED_TASTE"),ShortGroundedReview.issues(fixture()).map { it.getString("code") }.toSet())
    }
    @Test fun cleaningBeforeUse() {
        val x=fixture().put("beat3","PIA picks up the ladle from floor and washes the ladle").put("speech4","PIA: เสร็จแล้ว!")
        assertTrue(ShortGroundedReview.issues(x).isEmpty())
    }
    @Test fun otherUtensil() {
        val x=fixture().put("prop","fork").put("beat4","PIA serves food with fork")
        assertTrue(ShortGroundedReview.issues(x).any { it.getString("code")=="UNCLEAN_FOOD_CONTACT" })
    }
    @Test fun noInventedProp() {
        assertEquals("",ShortGroundedReview.propState(JSONObject(),0))
    }
    @Test fun boundaryUsesLedger() {
        assertEquals("Principal prop: ladle; recorded location or holder: floor.",ShortGroundedReview.propState(fixture(),2))
    }
}
