package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GlobalChannelContextTest {
    private val pia=SocialPostContract.brandCredit
    private val film=ChannelCatalog.channel
    private val custom="ช่องทดสอบ"
    private val topic="ชีวิตชุมชน"
    private fun row(id:String,channel:String?=null)=JSONObject()
        .put("id",id).put("topic",topic).put("title",id)
        .put("caption","เรื่องราวในชีวิตชุมชน "+id).put("quote","เรื่องราวในชีวิตชุมชน "+id)
        .apply { if(channel!=null) put("channel",channel) }

    @Test fun legacySocialHistoryNeverFollowsSelectedChannelAndConflictsFailClosed() {
        for(source in listOf(SharedSocialContext.Source.POST,SharedSocialContext.Source.SHORT)) {
            val legacy=row("legacy")
            assertTrue(SharedSocialContext.inScope(legacy,source,pia))
            assertFalse(SharedSocialContext.inScope(legacy,source,film))
            assertFalse(SharedSocialContext.inScope(legacy,source,custom))
            assertTrue(SharedSocialContext.inScope(row("pia","PIA").put("channelCredit",pia),source,pia))
            assertTrue(SharedSocialContext.inScope(row("film",film).put("channel_credit",film),source,film))
            assertTrue(SharedSocialContext.inScope(row("custom",custom),source,custom))
            assertFalse(SharedSocialContext.inScope(row("conflict",pia).put("channel_credit",film),source,pia))
            assertFalse(SharedSocialContext.inScope(row("conflict",pia).put("channel_credit",film),source,film))
            assertFalse(SharedSocialContext.inScope(row("invalid").put("channel",17),source,pia))
            assertFalse(SharedSocialContext.inScope(legacy,source,""))
        }
        assertTrue(SharedSocialContext.inScope(row("legacyFilm","ร้อยฉาก - ซีรีส์สั้นหลากชีวิต"),SharedSocialContext.Source.STORY,film))
        assertFalse(SharedSocialContext.inScope(row("noChannel"),SharedSocialContext.Source.STORY,pia))
    }

    @Test fun retrievalAndNoveltyDoNotLeakBetweenChannels() {
        val rows=listOf(row("PIA_ONLY"),row("FILM_ONLY",film),row("CUSTOM_ONLY",custom),
            row("CONFLICT",film).put("channelCredit",pia))
        for(source in listOf(SharedSocialContext.Source.POST,SharedSocialContext.Source.SHORT)) {
            val context=SharedSocialContext.retrieve(topic,source,rows,film)
            assertTrue(context.contains("FILM_ONLY"))
            for(other in listOf("PIA_ONLY","CUSTOM_ONLY","CONFLICT")) assertFalse(context.contains(other))
            val snapshot=CrossFormatNovelty.snapshot(source,rows,custom)
            assertEquals(1,snapshot.length())
            assertEquals("CUSTOM_ONLY",snapshot.getJSONObject(0).getString("id"))
        }
    }

    @Test fun newStoryFreezesMatchingClipsAndNeverMutatesExistingSnapshot() {
        val root=Files.createTempDirectory("channel-context").toFile()
        try {
            val job=File(root,"studio/project/gemini_job").apply { mkdirs() }
            fun short(id:String,value:JSONObject):File =
                File(root,"social_short_v1/$id/draft.json").apply { parentFile!!.mkdirs(); writeText(value.toString()) }
            val original=short("film",row("FILM_ONLY",film))
            val originalBytes=original.readBytes()
            short("legacy",row("PIA_ONLY"))
            short("custom",row("CUSTOM_ONLY",custom))
            short("conflict",row("CONFLICT",film).put("channelCredit",pia))
            val spec=JSONObject().put("channel",film).put("story_shared_memory_v1",1).put("story_situation",topic)
            val frozen=requireNotNull(StorySharedMemory.freeze(job,spec))
            assertTrue(frozen.getString("context").contains("FILM_ONLY"))
            assertFalse(frozen.getString("context").contains("PIA_ONLY"))
            assertEquals(1,frozen.getJSONArray("cross").length())
            assertEquals("FILM_ONLY",frozen.getJSONArray("cross").getJSONObject(0).getString("id"))
            val saved=File(job,"story-shared-memory.json").readBytes()
            short("new",row("NEW_FILM",film))
            assertEquals(frozen.toString(),StorySharedMemory.freeze(job,spec).toString())
            assertArrayEquals(saved,File(job,"story-shared-memory.json").readBytes())
            assertArrayEquals(originalBytes,original.readBytes())
        } finally { root.deleteRecursively() }
    }
}
