package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class ShortRecoveryDeviceTest {
    @Test fun reopen() {
        val args=InstrumentationRegistry.getArguments()
        val id=UUID.fromString(args.getString("fixture") ?: UUID.randomUUID().toString()).toString()
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"recovery-test-$id")
        val store=ShortDraftStore(root)
        val master=File(store.folder(id),"master")
        if(args.getString("phase")!="verify") {
            val input=JSONObject().put("title","ทดสอบ").put("location","pier").put("outfit","shirt").put("caption","ร่าง")
            for(i in 1..4) input.put("start$i","state $i").put("beat$i","walks")
            val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(8,"ตลก",input),emptyList())
            assertFalse(ShortRecovery.passes(post.getJSONObject("quality")))
            store.save(JSONObject().put("candidate",post).put("jobId",id).put("status","QUALITY_FAILED"))
            master.writeText(id)
        }
        val restored=ShortDraftStore(root).pending().single()
        assertEquals("QUALITY_FAILED",restored.getString("status"))
        assertEquals("ทดสอบ",restored.getJSONObject("candidate").getString("title"))
        assertEquals(id,master.readText())
        assertFalse(File(store.folder(id),"draft.json").exists())
    }
}
