package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class SocialResearchCacheRegressionTest {
    @Test fun cacheLifecycleAndEvidenceIntegrity() {
        val topic="กลอน"
        var now=1L
        var calls=0
        val html="<html><body>สาระสำคัญ/ความคิดรวมยอด กลอนแปด มีหลักการแต่งและสัมผัสที่ถูกต้อง ตัวชี้วัด/จุดประสงค์การเรียนรู้</body></html>"
        val fetch:(String)->String={ calls++; html }
        val first=SocialContentResearch.retrieveCached(topic,fetch,{now})
        assertEquals("retrieved",first.getString("status"))
        assertEquals(0,first.getInt("modelRequests"))
        first.put("sha256","tampered")
        val hit=SocialContentResearch.retrieveCached(topic,fetch,{now})
        assertEquals(1,calls)
        assertNotEquals("tampered",hit.getString("sha256"))
        now+=3600000L
        val expired=SocialContentResearch.retrieveCached(topic,fetch,{now})
        assertEquals(2,calls)
        assertEquals(now,expired.getLong("retrievedAt"))
        val isolated=SocialContentResearch.retrieve(topic) { error("offline") }
        assertEquals("unavailable",isolated.getString("status"))
        now+=3600000L
        val invalid=SocialContentResearch.retrieveCached(topic,{"invalid"},{now})
        assertEquals("unavailable",invalid.getString("status"))
        assertFalse(invalid.has("url"))
        assertEquals(0,invalid.getInt("modelRequests"))
        assertEquals("retrieved",SocialContentResearch.retrieveCached(topic,fetch,{now}).getString("status"))
        assertEquals(3,calls)
        now+=3600000L
        SocialContentResearch.retrieveCached(topic,{"invalid"},{now})
    }
}
