package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AutomaticStoryRouterTest {
    @Test fun localXmlResumePreservesExactDialogueAndCompletedBatch() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"local-xml-${UUID.randomUUID()}")
        try {
            var writes=0
            val source=JSONObject().put("scenes",JSONArray((3..4).map { id ->
                JSONObject().put("scene",id).put("dialogue","บท & <เดิม> $id").put("characters",JSONArray())
                    .put("master","SUPPORT_000000b8_MASTER.png").put("action","เปิดประตู")
            }))
            val writer=client { _,_ -> writes++; JSONObject(source.toString()) }
            val invalid=client { _,_ -> JSONObject().put("actions",JSONArray()) }
            fun start(formatter: StoryTextClient)=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to formatter),{false},{_,_->}).apply {
                retainFormattedScenes=true; beginScene(1,3)
            }
            val prompt="Write exactly scenes 3 to 4"
            assertTrue(runCatching { start(invalid).generate(prompt,schema()) }.exceptionOrNull() is SceneWorkPaused)
            val actions=JSONArray((3..4).map { id -> JSONObject().put("scene",id).put("action","Opens the door & looks outside.") })
            val formatter=client { _,_ -> JSONObject().put("actions",actions) }
            val resumed=start(formatter).generate(prompt,schema())
            assertEquals(1,writes)
            for(i in 0..1) {
                val row=resumed.getJSONArray("scenes").getJSONObject(i)
                assertEquals(source.getJSONArray("scenes").getJSONObject(i).getString("dialogue"),row.getString("dialogue"))
                assertEquals("SUPPORT_000000b8_MASTER.png",row.getString("master"))
            }
            assertEquals(resumed.toString(),start(invalid).generate(prompt,schema()).toString())
            assertEquals(1,writes)
            val ids=(0 until resumed.getJSONArray("scenes").length()).map {
                resumed.getJSONArray("scenes").getJSONObject(it).getInt("scene")
            }
            assertEquals(listOf(3,4),ids)
            assertEquals(ids.size,ids.distinct().size)
            assertTrue(runCatching { SceneXml.fromActions(source,JSONArray().put(actions.getJSONObject(0)).put(actions.getJSONObject(0))) }.isFailure)
        } finally { folder.deleteRecursively() }
    }

    @Test fun singleSceneSizeRetryKeepsStoryAndAvoidsRepeatedOversizedRequest() {
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"size-${UUID.randomUUID()}")
        try {
            val calls = mutableListOf<String>()
            val writer = client { prompt,_ ->
                calls.add(prompt)
                if ("verbose" in prompt) throw StoryHttpFailure(413,null,"large")
                draft()
            }
            val router = AutomaticStoryRouter(folder,mapOf(StoryProvider.COHERE to writer),{false},{_,_->})
            router.beginScene(1,6)
            router.compactScene = { it.replace("verbose","v") }
            val original = "verbose MASTER นายเปีย Write exactly scenes 6 to 6 for EP 1"
            repeat(2) { router.generate(original,schema()) }
            assertEquals(listOf(original,original.replace("verbose","v"),original.replace("verbose","v")),calls)
        } finally { folder.deleteRecursively() }
    }

    @Test fun largeSingleSceneUsesCompactPromptBeforeFirstRequest() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"compact-first-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val writer=client { prompt,_ -> calls.add(prompt); draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.COHERE to writer),{false},{_,_->})
            router.beginScene(1,1)
            val essential="MASTER นายเปีย Write exactly scenes 1 to 1 for EP 1"
            router.compactScene={ essential }
            router.generate(essential+" verbose".repeat(4000),schema())
            assertEquals(listOf(essential),calls)
        } finally { folder.deleteRecursively() }
    }

    @Test fun completeWriterActionsSkipFormatterAndPreserveDialogue() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-direct-${UUID.randomUUID()}")
        try {
            var formats=0
            val source=draft()
            source.getJSONArray("scenes").getJSONObject(0)
                .put("flow_action","นายเปีย opens the door.")
                .put("characters",JSONArray().put(JSONObject().put("name","นายเปีย")))
                .put("dialogue","สวัสดี & <ทุกคน>")
            val writer=client { _,_ -> JSONObject(source.toString()) }
            val formatter=client { _,_ -> formats++; throw AssertionError("formatter should not be called") }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to formatter),{false},{_,_->})
            val row=router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0)
            assertEquals("นายเปีย opens the door.",row.getString("flow_action"))
            assertEquals("สวัสดี & <ทุกคน>",row.getString("dialogue"))
            assertEquals(0,formats)
        } finally { folder.deleteRecursively() }
    }
    @Test fun missingOrThaiActionStillRequiresFormatter() {
        val value=draft()
        val row=value.getJSONArray("scenes").getJSONObject(0)
        row.put("characters",JSONArray().put(JSONObject().put("name","นายเปีย")))
        assertFalse(SceneXml.hasUsableActions(value))
        row.put("flow_action","นายเปีย เปิดประตู")
        assertFalse(SceneXml.hasUsableActions(value))
        row.put("flow_action","นายเปีย opens the door")
        assertTrue(SceneXml.hasUsableActions(value))
    }
    @Test fun allowedProvidersRemainSelectedAfterFreeOnlyRemoval() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val before=StoryProvider.allowedIds(context); val free=StoryProvider.freeOnly(context)
        try {
            StoryProvider.setFreeOnly(context,false)
            StoryProvider.setAllowed(context,setOf("groq","gemini","cohere"))
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.COHERE),StoryProvider.eligible(context))
            assertTrue(StoryProvider.viable(listOf(StoryProvider.GROQ,StoryProvider.GEMINI)))
            assertFalse(StoryProvider.viable(listOf(StoryProvider.GROQ)))
            assertFalse(StoryProvider.viable(emptyList()))
            assertTrue(runCatching { StoryProvider.setAllowed(context,emptySet()) }.isFailure)
            StoryProvider.setFreeOnly(context,true)
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.COHERE),StoryProvider.eligible(context))
            assertTrue(runCatching { StoryProvider.setAllowed(context,setOf("cerebras")) }.isFailure)
            StoryProvider.setAllowed(context,setOf("openrouter","groq"))
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.OPENROUTER),StoryProvider.eligible(context))
        } finally { StoryProvider.setAllowed(context,before); StoryProvider.setFreeOnly(context,free) }
    }
    @Test fun cohereCanWriteAloneAndTakeOverAfterQuotaFailure() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cohere-route-${UUID.randomUUID()}")
        try {
            assertTrue(StoryProvider.viable(listOf(StoryProvider.COHERE)))
            var calls=0
            val cb=client { _,_ -> calls++; draft() }
            val alone=AutomaticStoryRouter(folder,mapOf(StoryProvider.COHERE to cb),{false},{_,_->})
            assertEquals("สวัสดี",alone.generate("one",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            val open=client { _,_ -> throw StoryHttpFailure(429,"1","quota") }
            val fallback=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open,StoryProvider.COHERE to cb),{false},{_,_->})
            assertEquals("สวัสดี",fallback.generate("two",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(2,calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun verifiedFallbackSkipsThrottledProviderUntilCooldown() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"verified-fallback-${UUID.randomUUID()}")
        try {
            var firstCalls=0; var secondProbes=0; var secondWrites=0
            val first=client { _,_ -> firstCalls++; throw StoryHttpFailure(429,"1","quota") }
            val second=client { prompt,_ ->
                if(prompt.startsWith("Connection test")) { secondProbes++; JSONObject().put("ok",true) }
                else { secondWrites++; draft() }
            }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to first,StoryProvider.COHERE to second),{false},{_,_->}).apply { verifyBeforeUse=true }
            router.generate("first",schema()); router.generate("second",schema())
            assertEquals(1,firstCalls); assertEquals(1,secondProbes); assertEquals(2,secondWrites)
        } finally { folder.deleteRecursively() }
    }
    @Test fun removedFreeOnlyFlagDoesNotOverrideAllowedProviders() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val before=StoryProvider.allowedIds(context)
        try {
            StoryProvider.setAllowed(context,setOf("groq","openrouter"))
            StoryProvider.setFreeOnly(context,true)
            assertFalse(StoryProvider.freeOnly(context))
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.OPENROUTER),StoryProvider.eligible(context))
        } finally { StoryProvider.setAllowed(context,before); StoryProvider.setFreeOnly(context,false) }
    }
    @Test fun invalidAnswerSwitchesProviderWithoutRepeatingSlowRequest() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-invalid-switch-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val open=client { _,_ -> calls.add("open"); throw InvalidStoryResponse("invalid") }
            val cohere=client { _,_ -> calls.add("cohere"); draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open,StoryProvider.COHERE to cohere),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf("open","cohere"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun categoryMenuOmitsRepeatedDescription() {
        assertTrue(ChannelCatalog.filmCategories.all { it.menuLabel=="${it.icon} ${it.name}" })
        assertTrue(ChannelCatalog.mainCategories.first().menuLabel.contains("\n("))
    }
    @Test fun sambaNovaTakesOverWhenPreviousProviderFails() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"sambanova-handoff-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val open=client { _,_ -> calls.add("open"); throw StoryHttpFailure(503,null,"unavailable") }
            val samba=client { _,_ -> calls.add("sambanova"); draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open,StoryProvider.SAMBANOVA to samba),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf("open","sambanova"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun mistralTakesOverWhenOpenRouterFails() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"mistral-handoff-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val open=client { _,_ -> calls.add("open"); throw StoryHttpFailure(503,null,"unavailable") }
            val mistral=client { _,_ -> calls.add("mistral"); draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open,StoryProvider.MISTRAL to mistral),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf("open","mistral"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun readyCohereStartsBeforeGroqStillInPacingWindow() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"paced-route-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val groq=object: StoryTextClient {
                override fun availableDelayMillis()=60_000L
                override fun generate(prompt: String,schema: JSONObject): JSONObject { calls.add("groq"); return draft() }
                override fun cancel() {}
            }
            val cohere=client { _,_ -> calls.add("cohere"); draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.COHERE to cohere),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf("cohere"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun blockedProviderHandsOffWithoutStartingDuplicate() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"bounded-route-${UUID.randomUUID()}")
        val release=java.util.concurrent.CountDownLatch(1)
        val entered=java.util.concurrent.CountDownLatch(1)
        try {
            val calls=java.util.concurrent.atomic.AtomicInteger()
            val slow=client { _,_ ->
                calls.incrementAndGet(); entered.countDown()
                while(release.count>0) { try { release.await() } catch(_: InterruptedException) {} }
                draft()
            }
            val next=client { _,_ -> draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to slow,StoryProvider.COHERE to next),{false},{_,_->})
            router.requestTimeoutMillis=100
            assertEquals("สวัสดี",router.generate("first",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertTrue(entered.await(1,java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("สวัสดี",router.generate("second",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(1,calls.get())
        } finally { release.countDown(); folder.deleteRecursively() }
    }
    @Test fun fencedXmlIsUnwrappedWithoutChangingDialogueValidation() {
        val raw=xml().getString("xml")
        val fenced="```xml\n"+raw+"\n```"
        assertEquals(raw,SceneXml.unwrap(fenced))
        assertEquals("สวัสดี",SceneXml.apply(draft(),SceneXml.unwrap(fenced)).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
        assertTrue(runCatching { SceneXml.apply(draft(),SceneXml.unwrap(xml("changed").getString("xml"))) }.isFailure)
    }
    @Test fun repeatedXmlFailureSplitsMultiSceneRequest() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"xml-split-${UUID.randomUUID()}")
        try {
            val writer=client { _,_ -> draft() }
            val formatter=client { _,_ -> xml("changed") }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to formatter),{false},{_,_->})
            assertTrue(runCatching { router.generate("Write exactly scenes 1 to 2",schema()) }.exceptionOrNull() is StoryBatchTooLarge)
        } finally { folder.deleteRecursively() }
    }
    private fun draft()=JSONObject().put("scenes",JSONArray().put(JSONObject().put("scene",1).put("dialogue","สวัสดี").put("action","เปิดประตู")))
    private fun schema()=JSONObject().put("properties",JSONObject().put("scenes",JSONObject()))
    private fun client(f: (String,JSONObject)->JSONObject)=object: StoryTextClient {
        override fun generate(prompt: String,schema: JSONObject)=f(prompt,schema)
        override fun cancel() {}
    }
    private fun xml(line: String="สวัสดี")=JSONObject().put("xml","<flow><scene id=\"1\"><prompt>May opens the door</prompt><dialogue>$line</dialogue></scene></flow>")
    @Test fun finalRepairPrefersCohereWhenAvailable() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cohere-final-repair-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val cohere=client { _,_ -> calls.add("cohere"); draft() }
            val groq=client { _,_ -> calls.add("groq"); draft() }
            val gemini=client { _,_ -> calls.add("gemini"); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini,StoryProvider.COHERE to cohere),{false},{_,_->})
            router.generate("DIRECTOR_INTERNAL_REPAIR_ATTEMPT=3",schema())
            assertEquals(listOf("cohere"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun cohereFormatsGroqDraftWhenGeminiIsNotConfigured() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cohere-missing-gemini-${UUID.randomUUID()}")
        try {
            var writes=0; var formats=0
            val groq=client { _,_ -> writes++; draft() }
            val cohere=client { prompt,_ -> formats++; assertTrue(prompt.contains("สวัสดี")); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.COHERE to cohere),{false},{_,_->})
            val result=router.generate("brief",schema())
            assertEquals(1,writes); assertEquals(1,formats)
            assertEquals("สวัสดี",result.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun cohereReceivesCompletedDraftWhenGeminiFails() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cohere-handoff-${UUID.randomUUID()}")
        try {
            var writes=0; var formats=0
            val groq=client { _,_ -> writes++; draft() }
            val gemini=client { _,_ -> throw StoryHttpFailure(503,null,"unavailable") }
            val cohere=client { prompt,_ -> formats++; assertTrue(prompt.contains("สวัสดี")); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini,StoryProvider.COHERE to cohere),{false},{_,_->})
            val result=router.generate("brief",schema())
            assertEquals(1,writes); assertEquals(1,formats)
            assertEquals("สวัสดี",result.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun pairsRunInOrderAndKeepOriginalDialogue() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-test-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val a=client { _,_ -> calls.add("groq"); draft() }
            val b=client { prompt,_ -> calls.add("gemini"); assertTrue(prompt.contains("สวัสดี")); xml() }
            val out=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to a,StoryProvider.GEMINI to b),{false},{_,_->}).generate("brief",schema())
            assertEquals(listOf("groq","gemini"),calls)
            assertEquals("สวัสดี",out.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals("May opens the door",out.getJSONArray("scenes").getJSONObject(0).getString("flow_action"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun restartResumesFormatterWithOriginalMasterAndDialogue() {
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"resume-stage-${UUID.randomUUID()}")
        try {
            var writes = 0
            var formats = 0
            val source = draft()
            source.getJSONArray("scenes").getJSONObject(0).put("master","MAY_MASTER.png")
            val writer = client { _,_ -> writes++; source }
            val offline = client { _,_ -> throw StoryHttpFailure(503,null,"busy") }
            fun start(clients: Map<StoryProvider,StoryTextClient>) =
                AutomaticStoryRouter(folder,clients,{false},{_,_->}).apply { retainFormattedScenes = true; beginScene(1,1) }
            val first = start(mapOf(StoryProvider.GROQ to writer, StoryProvider.GEMINI to offline))
            assertTrue(runCatching { first.generate("brief",schema()) }.exceptionOrNull() is SceneWorkPaused)
            val formatter = client { _, request ->
                assertTrue(request.getJSONObject("properties").has("actions"))
                formats++
                xml()
            }
            val resumed = start(mapOf(StoryProvider.GEMINI to formatter)).generate("brief",schema())
            val restored = start(emptyMap()).generate("brief",schema())
            assertEquals(resumed.toString(),restored.toString())
            val row = restored.getJSONArray("scenes").getJSONObject(0)
            assertEquals("สวัสดี",row.getString("dialogue"))
            assertEquals("MAY_MASTER.png",row.getString("master"))
            assertEquals(1,writes)
            assertEquals(1,formats)
        } finally { folder.deleteRecursively() }
    }

    @Test fun corruptFormattedCacheRecoversAndReusesReplacement() {
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"corrupt-stage-${UUID.randomUUID()}")
        try {
            var writes = 0
            val writer = client { _,_ -> writes++; draft() }
            val formatter = client { _,_ -> xml() }
            fun start() = AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer, StoryProvider.GEMINI to formatter),{false},{_,_->}).apply {
                retainFormattedScenes = true
                beginScene(1,1)
            }
            val original = start().generate("brief",schema())
            val cache = File(folder,"auto_formatted_scenes").listFiles()!!.single()
            cache.writeText("{broken")
            val recovered = start().generate("brief",schema())
            assertEquals(original.toString(),recovered.toString())
            assertEquals(2,writes)
            assertEquals(recovered.toString(),start().generate("brief",schema()).toString())
            assertEquals(2,writes)
        } finally { folder.deleteRecursively() }
    }

    @Test fun quotaRetainsDraftForResume() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-resume-${UUID.randomUUID()}")
        try {
            var writes=0; var ready=false
            val groq=client { _,_ -> writes++; draft() }
            val gemini=client { _,_ -> if(!ready) throw StoryHttpFailure(429,"1","quota") else xml() }
            val calls=mutableListOf<StoryProvider>()
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini),{false},{p,_->calls.add(p)})
            assertTrue(runCatching { router.generate("brief",schema()) }.isFailure)
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI),calls)
            ready=true; calls.clear(); router.generate("brief",schema())
            assertEquals(1,writes); assertEquals(listOf(StoryProvider.GEMINI),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun geminiAndDeepSeekWorkWithoutGroqOrCerebras() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-gemini-deepseek-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val gemini=client { _,_ -> calls.add("gemini"); draft() }
            val deepseek=client { prompt,_ -> calls.add("deepseek"); assertTrue(prompt.contains("สวัสดี")); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deepseek),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf("gemini","deepseek"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun rejectsChangedSpeechAndExternalEntities() {
        assertTrue(runCatching { SceneXml.apply(draft(),xml("เปลี่ยนบท").getString("xml")) }.isFailure)
        assertTrue(runCatching { SceneXml.apply(draft(),"<!DOCTYPE flow [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><flow/>") }.isFailure)
    }
    @Test fun openRouterIsSinglePassAndStopsOnInvalidOutput() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-free-${UUID.randomUUID()}")
        try {
            var calls=0
            val open=client { _,_ -> calls++; draft() }
            val result=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open),{false},{_,_->}).generate("brief",schema())
            assertEquals(1,calls)
            assertEquals("สวัสดี",result.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertTrue(runCatching { AutomaticStoryRouter(folder,emptyMap(),{false},{_,_->}).generate("other",schema()) }.isFailure)
        } finally { folder.deleteRecursively() }
    }
    @Test fun invalidJsonRetriesOnceAndOversizedScenesSignalSplit() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-json-${UUID.randomUUID()}")
        try {
            var calls=0
            val open=client { _,_ -> calls++; if(calls==1) throw InvalidStoryResponse("invalid") else draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.OPENROUTER to open),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(2,calls)
            val large=client { _,_ -> throw StoryHttpFailure(413,null,"large") }
            val bad=client { _,_ -> throw InvalidStoryResponse("invalid") }
            val writer=client { _,_ -> draft() }
            val failing=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to large,StoryProvider.GEMINI to writer,StoryProvider.OPENROUTER to bad),{false},{_,_->})
            assertTrue(runCatching { failing.generate("other",schema()) }.exceptionOrNull() is StoryBatchTooLarge)
        } finally { folder.deleteRecursively() }
    }
    @Test fun oversizedWriterSplitsMultiSceneImmediatelyButSingleSceneUsesFallback() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-split-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<StoryProvider>()
            val large=client { _,_ -> calls.add(StoryProvider.GROQ); throw StoryHttpFailure(413,null,"large") }
            val gemini=client { _,_ -> calls.add(StoryProvider.GEMINI); draft() }
            val deepseek=client { _,_ -> calls.add(StoryProvider.DEEPSEEK); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to large,StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deepseek),{false},{_,_->})
            assertTrue(runCatching { router.generate("Write exactly scenes 5 to 6",schema()) }.exceptionOrNull() is StoryBatchTooLarge)
            assertEquals(listOf(StoryProvider.GROQ),calls)
            calls.clear()
            assertEquals("สวัสดี",router.generate("Write exactly scenes 5 to 5",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.DEEPSEEK),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun oneSceneRetriesTemporaryBackupAfterOversizedPrimary() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"retry-after-413-${UUID.randomUUID()}")
        try {
            val large=client { _,_ -> throw StoryHttpFailure(413,null,"large") }
            val unavailable=client { _,_ -> throw StoryHttpFailure(503,null,"temporary") }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to large,StoryProvider.GEMINI to unavailable,StoryProvider.DEEPSEEK to unavailable),{false},{_,_->})
            val error=runCatching { router.generate("Write exactly scenes 5 to 5",schema()) }.exceptionOrNull()
            assertTrue(error is StoryHttpFailure && error.status==503)
        } finally { folder.deleteRecursively() }
    }
    @Test fun skipsPaymentRequiredAndUsesOpenRouter() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-402-${UUID.randomUUID()}")
        try {
            var deepCalls=0; var openCalls=0
            val groq=client { _,_ -> throw StoryHttpFailure(413,null,"large") }
            val gemini=client { _,_ -> draft() }
            val deep=client { _,_ -> deepCalls++; throw StoryHttpFailure(402,null,"balance") }
            val open=client { _,schema -> openCalls++; if(schema.getJSONObject("properties").has("actions")) xml() else draft() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deep,StoryProvider.OPENROUTER to open),{false},{_,_->})
            router.generate("Write exactly scenes 5 to 5",schema())
            router.generate("Write exactly scenes 6 to 6",schema())
            assertEquals(1,deepCalls); assertEquals(2,openCalls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun secondRepairStartsWithConfiguredBackupWriter() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"repair-route-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<String>()
            val groq=client { _,_ -> calls.add("groq"); draft() }
            val gemini=client { _,_ -> calls.add("gemini"); draft() }
            val deep=client { _,_ -> calls.add("deepseek"); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deep),{false},{_,_->})
            router.generate("Write exactly scenes 1 to 1\nDIRECTOR_INTERNAL_REPAIR_ATTEMPT=2",schema())
            assertEquals(listOf("gemini","deepseek"),calls)
        } finally { folder.deleteRecursively() }
    }
    @Test fun passesCompletedDraftToOpenRouterFormatterWithoutRewriting() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"handoff-${UUID.randomUUID()}")
        try {
            var writes=0; var formatted=0
            val groq=client { _,_ -> writes++; draft() }
            val gemini=client { _,_ -> throw StoryHttpFailure(503,null,"temporary") }
            val deep=client { _,_ -> throw StoryHttpFailure(402,null,"balance") }
            val open=client { prompt,schema -> formatted++; assertTrue(schema.getJSONObject("properties").has("actions")); assertTrue(prompt.contains("เปิดประตู")); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to groq,StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deep,StoryProvider.OPENROUTER to open),{false},{_,_->})
            assertEquals("สวัสดี",router.generate("brief",schema()).getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
            assertEquals(1,writes); assertEquals(1,formatted)
        } finally { folder.deleteRecursively() }
    }
    @Test fun temporaryFormatterErrorIsRetriedAfterPaymentRequired() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-402-retry-${UUID.randomUUID()}")
        try {
            val writer=client { _,_ -> draft() }
            val gemini=client { _,_ -> throw StoryHttpFailure(503,null,"temporary") }
            val deep=client { _,_ -> throw StoryHttpFailure(402,null,"balance") }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to gemini,StoryProvider.DEEPSEEK to deep),{false},{_,_->})
            val error=runCatching { router.generate("Write exactly scenes 1 to 1",schema()) }.exceptionOrNull()
            assertTrue(error is StoryHttpFailure && error.status==503)
        } finally { folder.deleteRecursively() }
    }
    @Test fun alteredDialogueTriggersBackupInsteadOfSavingIt() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-invalid-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<StoryProvider>()
            val writer=client { _,_ -> draft() }
            val bad=client { _,schema -> if(schema.getJSONObject("properties").has("actions")) xml("เปลี่ยนบท") else draft() }
            val good=client { _,_ -> xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to bad,StoryProvider.DEEPSEEK to good),{false},{p,_->calls.add(p)})
            val result=router.generate("brief",schema())
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.DEEPSEEK),calls)
            assertEquals("สวัสดี",result.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun quotaUsesBackupAndCleansUnneededDraft() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-quota-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<StoryProvider>()
            val writer=client { _,_ -> draft() }
            val quota=client { _,schema -> if(schema.getJSONObject("properties").has("actions")) throw StoryHttpFailure(429,"1","quota") else draft() }
            val formatter=client { prompt,_ -> assertTrue(prompt.contains("เปิดประตู")); xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to quota,StoryProvider.DEEPSEEK to formatter),{false},{p,_->calls.add(p)})
            router.generate("brief",schema())
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.DEEPSEEK),calls)
            assertTrue(File(folder,"auto_drafts").listFiles().orEmpty().isEmpty())
        } finally { folder.deleteRecursively() }
    }
    @Test fun recordsSanitizedProviderFailureBeforeUsingBackup() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-status-${UUID.randomUUID()}")
        try {
            val failures=mutableListOf<Pair<StoryProvider,String>>()
            val fail=client { _,_ -> throw StoryHttpFailure(429,null,"secret should not appear") }
            val writer=client { _,_ -> draft() }
            val format=client { _,_ -> xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to fail,StoryProvider.GEMINI to writer,StoryProvider.DEEPSEEK to format),{false},{_,_->})
            router.onFailure={ p,c -> failures.add(p to c) }
            router.generate("brief",schema())
            assertEquals(listOf(StoryProvider.GROQ to "HTTP 429"),failures)
        } finally { folder.deleteRecursively() }
    }
    @Test fun formatterFailureNamesFormatterNotWriter() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-formatter-${UUID.randomUUID()}")
        try {
            val failures=mutableListOf<Pair<StoryProvider,String>>()
            val writer=client { _,_ -> draft() }
            val formatter=client { _,_ -> throw StoryHttpFailure(429,null,"private info") }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to formatter),{false},{_,_->})
            router.onFailure={ p,c -> failures.add(p to c) }
            assertTrue(runCatching { router.generate("brief",schema()) }.isFailure)
            assertEquals(listOf(StoryProvider.GEMINI to "HTTP 429"),failures)
        } finally { folder.deleteRecursively() }
    }
    @Test fun recognizedInvalidSchemaUsesBackupWithoutExposingRequest() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-schema-${UUID.randomUUID()}")
        try {
            val calls=mutableListOf<StoryProvider>()
            val failed=client { _,_ -> throw StoryHttpFailure(400,null,"invalid schema","invalid_schema") }
            val writer=client { _,_ -> draft() }
            val formatter=client { _,_ -> xml() }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to failed,StoryProvider.GEMINI to writer,StoryProvider.DEEPSEEK to formatter),{false},{p,_->calls.add(p)})
            val result=router.generate("brief",schema())
            assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI,StoryProvider.DEEPSEEK),calls)
            assertEquals("สวัสดี",result.getJSONArray("scenes").getJSONObject(0).getString("dialogue"))
        } finally { folder.deleteRecursively() }
    }

    @Test fun formattedCacheRequiresExactRequestedSceneRange() {
        fun batch(vararg ids: Int): JSONObject = JSONObject().put("scenes",
            org.json.JSONArray().apply {
                ids.forEach { id -> put(JSONObject().put("scene", id).put("flow_action", "Walk forward")) }
            })
        assertTrue(SceneXml.hasFormattedActions(batch(5, 6), 5, 6))
        assertTrue(!SceneXml.hasFormattedActions(batch(5), 5, 6))
        assertTrue(!SceneXml.hasFormattedActions(batch(5, 6, 7), 5, 6))
        assertTrue(!SceneXml.hasFormattedActions(batch(6, 7), 5, 6))
        assertTrue(!SceneXml.hasFormattedActions(batch(6, 5), 5, 6))
        assertTrue(!SceneXml.hasFormattedActions(batch(5, 5), 5, 6))
        val missingAction = batch(5)
        missingAction.getJSONArray("scenes").getJSONObject(0).put("flow_action", JSONObject.NULL)
        assertTrue(!SceneXml.hasFormattedActions(missingAction, 5, 5))
    }

    @Test fun orderedLocalWorkUsesTwoWorkersAndPreservesIdentity() {
        val barrier=java.util.concurrent.CyclicBarrier(2)
        val input=listOf("PIA_MASTER.png","PIAROS_MASTER.png")
        val result=OrderedSceneWork.map(input,{false}) { master ->
            barrier.await(5,java.util.concurrent.TimeUnit.SECONDS)
            JSONObject().put("master",master).put("dialogue","บทเดิม")
        }
        assertEquals(input,result.map { it.getString("master") })
        assertTrue(result.all { it.getString("dialogue")=="บทเดิม" })
    }

    @Test fun orderedLocalWorkCancellationDoesNotPublishPartialBatch() {
        val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
        val result=runCatching {
            OrderedSceneWork.map(listOf(1,2),{cancelled.get()}) { id ->
                cancelled.set(true)
                id
            }
        }
        assertTrue(result.exceptionOrNull() is java.util.concurrent.CancellationException)
    }

    @Test fun orderedLocalWorkMatchesSequentialOutputAndReportsTiming() {
        val input=(1..8).map { JSONObject().put("scene",it).put("master","MASTER.png").put("dialogue","บทเดิม").toString() }
        val transform: (String)->String = { raw -> JSONObject(raw).put("flow_action","Walk forward").toString() }
        val start=System.nanoTime()
        val sequential=input.map(transform)
        val sequentialNs=System.nanoTime()-start
        val parallelStart=System.nanoTime()
        val parallel=OrderedSceneWork.map(input,{false},transform)
        val parallelNs=System.nanoTime()-parallelStart
        assertEquals(sequential,parallel)
        android.util.Log.i("StoryPerformance","local scenes=${input.size} sequential_ns=$sequentialNs parallel_ns=$parallelNs")
    }
}
