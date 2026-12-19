package com.pearparinya.automovie

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicReference

class ShortRepairClientTest {
    @Test fun realWriterWithIsolatedClient() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="short-test-"+UUID.randomUUID()
        val context=object:ContextWrapper(base) {
            override fun getNoBackupFilesDir()=File(base.cacheDir,prefix).apply { mkdirs() }
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(prefix+name,mode)
        }
        StoryProvider.setAllowed(context,setOf("gemini","groq"))
        GeminiSettings(context,StoryProvider.GEMINI,0).save(prefix,"gemini-test-model")
        GeminiSettings(context,StoryProvider.GROQ).save(prefix+"groq",GroqClient.MODELS.first())
        val active=AtomicReference<StoryTextClient?>(null)
        val budget=SocialIntelligence.ShortApiBudget()
        val prompts=mutableListOf<String>()
        var stop=false
        val brain=SocialIntelligence(context) { _,_,_->
            object:StoryTextClient {
                override fun cancel() {}
                override fun generate(prompt:String,schema:JSONObject):JSONObject {
                    prompts.add(prompt)
                    when(prompts.size) {
                        3->return JSONObject()
                        4->throw StoryHttpFailure(401,null,"fixture")
                        5->stop=true
                    }
                    val reply=JSONObject().put("title",if(prompts.size==1) "บ้าน" else "เปลี่ยนชื่อ")
                        .put(ShortStructuredEvidence.key,"").put("location","market").put("outfit","gray polo").put("caption","ถึงแล้ว").put("support","")
                        .apply { ShortTransitions.ledger.forEach { put(it,"") } }
                        .apply { for(i in 1..4) put("start$i","state $i").put("end$i","state "+(i+1)).put("beat$i","walking $i").put("speech$i","") }
                    if(prompts.size==1) {
                        val fields=schema.getJSONObject("properties")
                        assertTrue(fields.has(ShortStructuredEvidence.key))
                        assertFalse(fields.has("start2"))
                        return JSONObject().apply { fields.keys().forEach { key -> put(key,reply.getString(key)) } }
                    }
                    if(prompts.size==2) {
                        val fields=schema.getJSONObject("properties")
                        assertFalse(fields.has("title"))
                        assertFalse(fields.has("start2"))
                        assertTrue(fields.has("end1"))
                        return JSONObject().apply { fields.keys().forEach { key -> put(key,reply.getString(key)) } }
                    }
                    return reply
                }
            }
        }
        fun write(original:JSONObject?)=brain.generateShortSketch("ตลก",16,emptyList(),{ stop },active,budget=budget,base=original)
        val story=SocialShortVideo.assess(write(null),emptyList())
        assertFalse(ShortRecovery.passes(story.getJSONObject("quality")))
        assertEquals("gemini",story.getString("writerProvider"))
        val revised=write(story)
        assertEquals("groq",revised.getString("writerProvider"))
        assertEquals(2,budget.calls)
        assertEquals("บ้าน",revised.getString("title"))
        assertNotEquals(story.getString("id"),revised.getString("id"))
        assertTrue(prompts.last().contains("walking 1") && prompts.last().contains("SC2"))
        assertFalse(prompts.last().contains("Create an original"))
        assertFalse(revised.toString().contains(prefix))
        // Missing required fields must consume one bounded recovery and switch routes.
        val failed=runCatching { write(story) }.exceptionOrNull()
        assertTrue("Alternate route must stop on HTTP 401: "+failed,failed?.message.orEmpty().contains("HTTP 401"))
        assertEquals(4,budget.calls)
        assertEquals(1,budget.retries)
        assertNotEquals(budget.used[2],budget.used[3])
        assertTrue(budget.failures.any { it.contains("JSON ไม่ครบ") })
        assertEquals(prompts[2],prompts[3])
        assertNull(active.get())
        assertTrue(runCatching { write(story) }.exceptionOrNull() is CancellationException)
        assertNull(active.get())
        assertEquals(5,budget.calls)
        assertEquals(1,budget.retries)
    }

    @Test fun creativeRejectedRoutePersistsUntilExplicitSuccessfulProbeOrConfigurationChange() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="creative-route-"+UUID.randomUUID()
        val context=object:ContextWrapper(base) {
            override fun getNoBackupFilesDir()=File(base.cacheDir,prefix).apply { mkdirs() }
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(prefix+name,mode)
        }
        StoryProvider.setAllowed(context,setOf("gemini","groq"))
        val key=prefix+"-gemini"
        GeminiSettings(context,StoryProvider.GEMINI,0).save(key,"gemini-test-model")
        GeminiSettings(context,StoryProvider.GROQ).save(prefix+"-groq",GroqClient.MODELS.first())
        fun transport()=SocialIntelligence(context).creativeTransport({false},{})
        val gemini=transport().routes().first { it.provider=="gemini" }
        transport().rejectRoute(gemini,401)
        assertEquals(listOf("groq"),transport().routes().map { it.provider })
        val brain=SocialIntelligence(context)
        assertEquals(StoryProvider.GROQ,brain.route("writer").provider)
        val configured=brain.routes().first { it.provider==StoryProvider.GEMINI }
        assertTrue(brain.health(configured).contains("HTTP 401"))
        brain.recordProbe(configured,key,false)
        assertEquals(listOf("groq"),transport().routes().map { it.provider })
        brain.choose("writer","gemini")
        assertTrue(runCatching { brain.route("writer") }.isFailure)
        brain.recordProbe(configured,key,true)
        assertTrue(transport().routes().any { it.provider=="gemini" })
        assertEquals(StoryProvider.GEMINI,brain.route("writer").provider)
        transport().rejectRoute(gemini,404)
        GeminiSettings(context,StoryProvider.GEMINI,0).save(key,"gemini-test-model2")
        assertTrue(transport().routes().any { it.provider=="gemini" && it.model=="gemini-test-model2" })
    }

    @Test fun shortQuotaRetryAfterIsSharedAndCannotBeShortenedAcrossModes() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="shared-quota-"+UUID.randomUUID()
        val context=object:ContextWrapper(base) {
            override fun getNoBackupFilesDir()=File(base.cacheDir,prefix).apply { mkdirs() }
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(prefix+name,mode)
        }
        StoryProvider.setAllowed(context,setOf("groq"))
        GeminiSettings(context,StoryProvider.GROQ).save(prefix+"-groq",GroqClient.MODELS.first())
        var calls=0
        val brain=SocialIntelligence(context) { _,_,_->
            object:StoryTextClient {
                override fun cancel() {}
                override fun generate(prompt:String,schema:JSONObject):JSONObject {
                    calls++
                    throw StoryHttpFailure(429,"900","fixture")
                }
            }
        }
        brain.choose("writer","groq")
        val budget=SocialIntelligence.ShortApiBudget()
        val active=AtomicReference<StoryTextClient?>(null)
        assertTrue(runCatching { brain.generateShortSketch("ตลก",16,emptyList(),{false},active,budget=budget) }.isFailure)
        assertEquals(1,calls)
        assertEquals(1,budget.calls)
        val restored=SocialIntelligence(context)
        val route=restored.routes().single()
        val transport=restored.creativeTransport({false},{})
        assertTrue(transport.routes().single().delay>=890_000L)
        transport.pause("groq",1_000L)
        assertTrue(transport.routes().single().delay>=890_000L)
        assertTrue(restored.health(route).contains("วินาที"))
        assertTrue(runCatching { restored.route("writer") }.isFailure)
        assertTrue(runCatching { brain.generateShortSketch("ตลก",16,emptyList(),{false},active,budget=budget) }.isFailure)
        assertEquals(1,calls)
        assertEquals(1,budget.calls)
        assertNull(active.get())
    }
}
