package com.pearparinya.automovie
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class ShortStateTimelineTest {
    private fun fixture(prop:String)=JSONObject().put("prop",prop).apply {
        for(i in 1..4) put("start$i","$prop state "+(i-1)).put("end$i","$prop state $i").put("beat$i","action $i").put("speech$i","")
        for(i in 0..4) put("place$i","ground")
    }
    @Test fun boundary0() {
        val x=fixture("chair")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary1() {
        val x=fixture("basket")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary2() {
        val x=fixture("door")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary3() {
        val x=fixture("rope")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary4() {
        val x=fixture("wheel")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary5() {
        val x=fixture("box")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary6() {
        val x=fixture("cup")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary7() {
        val x=fixture("umbrella")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary8() {
        val x=fixture("book")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
    @Test fun boundary9() {
        val x=fixture("lantern")
        assertTrue(ShortStateTimeline.boundaryErrors(x).isEmpty())
        val before=x.toString()
        val fields=ShortStateTimeline.closure(setOf("place2"),x)
        assertTrue(fields.containsAll(setOf("beat2","end2","start3","beat3")))
        assertEquals(before,x.toString())
        x.put("start3","unrelated state")
        assertEquals(setOf(2),ShortStateTimeline.boundaryErrors(x))
    }
}
