package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class GlobalChannelCreditTest {
    @Test fun exactChannelAndNoDuplicate() {
        val source="No text or watermark. Preserve MASTER."
        for(channel in listOf("นายเปีย บ้านคลองขุด","ร้อยฉาก","ช่องใหม่")) {
            val output=GlobalChannelCredit.handoff(source,channel)
            assertTrue(output.startsWith(source))
            assertTrue(output.contains("“$channel”"))
            assertEquals(output,GlobalChannelCredit.handoff(output,channel))
        }
        assertEquals(source,GlobalChannelCredit.handoff(source,""))
        assertTrue(GlobalChannelCredit.handoff(source,"ร้อยฉาก - ซีรีส์สั้นหลากชีวิต").contains("“ร้อยฉาก”"))
    }
    @Test fun flowPreservesXmlAndDialogue() {
        val source="<flow><scene><prompt>Walk.</prompt><dialogue>สวัสดี</dialogue></scene></flow>"
        val output=GlobalChannelCredit.handoff(source,"ร้อยฉาก",true)
        assertTrue(output.contains("stable in position"))
        assertTrue(output.endsWith("</prompt><dialogue>สวัสดี</dialogue></scene></flow>"))
        assertEquals(output,GlobalChannelCredit.handoff(output,"ร้อยฉาก",true))
        assertTrue(runCatching { GlobalChannelCredit.handoff(output,"นายเปีย บ้านคลองขุด",true) }.isFailure)
    }
}
