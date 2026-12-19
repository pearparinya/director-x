package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortLocalSemanticTest {
    @Test fun explicitSubjectPreservesCondition() {
        val x=JSONObject().put("prop","broom").put("beat4","PIA sits on the ground, placing the bent broom beside him")
        ShortLocalSemantic.normalize(x)
        assertEquals("PIA sits on the ground and PIA places the bent broom beside him",x.getString("beat4"))
    }
    @Test fun lockedBeatIsUntouched() {
        val x=JSONObject().put("prop","broom").put("beat4","PIA sits on the ground, placing the bent broom beside him")
        val before=x.toString()
        ShortLocalSemantic.normalize(x,setOf("beat3"))
        assertEquals(before,x.toString())
    }
    @Test fun explicitGoalAndVisibleResult() {
        assertTrue(ShortLocalSemantic.resolvedPlacement("PIA prepares to place the broom on the ground","PIA places the broom on the ground","The broom rests on the ground","broom"))
    }
    @Test fun unrelatedGoalCannotPass() {
        assertFalse(ShortLocalSemantic.resolvedPlacement("PIA tries to sweep with the broom","PIA places the broom on the ground","The broom rests on the ground","broom"))
    }
    @Test fun unseenActionCannotPass() {
        assertFalse(ShortLocalSemantic.resolvedPlacement("PIA prepares to place the broom on the ground","PIA laughs","The broom rests on the ground","broom"))
    }
}
