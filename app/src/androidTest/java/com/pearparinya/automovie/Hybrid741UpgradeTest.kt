package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

/** Reopen an isolated 7.40 fixture after adb install -r. Debug runs seed an isolated fixture locally. */
class Hybrid741UpgradeTest {
    private val args=InstrumentationRegistry.getArguments()
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val id=UUID.fromString(args.getString("fixture") ?: UUID.randomUUID().toString()).toString()
    private val root=File(context.filesDir,"recovery-test-$id")
    private val store=ShortDraftStore(root)
    init {
        if(args.getString("phase")!="upgrade741") {
            val data=org.json.JSONObject().put("title","ทดสอบ").put("location","pier").put("outfit","shirt").put("caption","ร่าง")
            for(i in 1..4) data.put("start$i","state $i").put("beat$i","walks")
            val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(8,"ตลก",data),emptyList())
            store.save(org.json.JSONObject().put("candidate",post).put("jobId",id).put("status","QUALITY_FAILED"))
            File(store.folder(id),"master").writeText(id)
        }
    }
    private fun row()=store.pending().single()
    private fun post()=row().getJSONObject("candidate")
    @Test fun draftIdentity()=assertEquals(id,row().getString("jobId"))
    @Test fun draftStatus()=assertEquals("QUALITY_FAILED",row().getString("status"))
    @Test fun draftIsNotPublished()=assertFalse(File(store.folder(id),"draft.json").exists())
    @Test fun draftQuality()=assertFalse(ShortRecovery.passes(post().getJSONObject("quality")))
    @Test fun draftArchive() {
        val file=File(store.folder(id),"round-"+post().getString("id")+".json")
        assertEquals(post().toString(),GeminiStoryFiles.read(file).toString())
    }
    @Test fun masterBytes()=assertArrayEquals(id.toByteArray(),File(store.folder(id),"master").readBytes())
    @Test fun retainedTitle()=assertEquals("ทดสอบ",post().getString("title"))
    @Test fun retainedCaption()=assertTrue(post().getString("caption").startsWith("ร่าง"))
    @Test fun retainedImage()=assertTrue(post().getJSONArray("scenes").getJSONObject(0).getString("image_prompt").contains("pier, shirt"))
    @Test fun retainedFlow()=assertTrue(post().getJSONArray("scenes").getJSONObject(0).getString("flow_prompt").contains("walks; then walks"))
}
