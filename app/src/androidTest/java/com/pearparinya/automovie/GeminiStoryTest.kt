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
class GeminiStoryTest {
    @Test fun broadDramaPremiseSelectsRegisteredCastOffline() {
        val catalog=JSONArray()
        for (id in listOf("CHAR_101","CHAR_102")) {
            catalog.put(JSONObject().put("id",id).put("display_name",id).put("character_type","human"))
        }
        val proposal=AutoCast.kotlinProposal(catalog,"ความขัดแย้งในชุมชน",setOf("CHAR_101"),"",true)
        val cast=proposal.getJSONArray("cast")
        assertEquals(2,cast.length())
        assertEquals(setOf("CHAR_101","CHAR_102"),(0 until cast.length()).map { cast.getJSONObject(it).getString("library_id") }.toSet())
        AutoCast.validateStoryRoles(proposal,catalog,setOf("CHAR_101"))
    }

    @Test fun cancelledGenerationDoesNotPersistLateOutline() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cancel-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var stopped=false
            var calls=0
            val failure=runCatching {
                GeminiStoryEngine(folder,{ _,_ ->
                    calls++
                    stopped=true
                    JSONObject().put("late",true)
                },{stopped}).run(spec())
            }.exceptionOrNull()
            assertTrue(failure is java.util.concurrent.CancellationException)
            assertEquals(1,calls)
            assertFalse(File(folder,"outline.json").exists())
            assertFalse(File(folder,"outline.json.pending.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun cancellationDuringCachedValidationPreservesCheckpoint() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cancel-cache-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val file=File(folder,"outline.json")
            GeminiStoryFiles.write(file,JSONObject().put("saved",true))
            val snapshot=file.readBytes()
            var stopped=false
            var calls=0
            val engine=GeminiStoryEngine(folder,{ _,_ -> calls++; JSONObject() },{stopped})
            val failure=runCatching {
                engine.cached("outline.json","unused",JSONObject()) { value ->
                    assertTrue(value.getBoolean("saved"))
                    stopped=true
                }
            }.exceptionOrNull()
            assertTrue(failure is java.util.concurrent.CancellationException)
            assertEquals(0,calls)
            assertArrayEquals(snapshot,file.readBytes())
            assertFalse(File(folder,"outline.json.pending.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun cancellationDuringPendingValidationPreservesUncommittedResponse() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cancel-pending-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val pending=File(folder,"outline.json.pending.json")
            GeminiStoryFiles.write(pending,JSONObject().put("saved",true))
            val snapshot=pending.readBytes()
            var stopped=false
            var calls=0
            val engine=GeminiStoryEngine(folder,{ _,_ -> calls++; JSONObject() },{stopped})
            val failure=runCatching {
                engine.cached("outline.json","unused",JSONObject()) { value ->
                    assertTrue(value.getBoolean("saved"))
                    stopped=true
                }
            }.exceptionOrNull()
            assertTrue(failure is java.util.concurrent.CancellationException)
            assertEquals(0,calls)
            assertArrayEquals(snapshot,pending.readBytes())
            assertFalse(File(folder,"outline.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun interruptedBatchSplitResumesWithoutReplacingExistingFragment() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"split-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val original=batch("Write exactly scenes 9 to 10 for EP 2")
            val pending=File(folder,"EP02_09.json.pending.json")
            val backup=File(folder,pending.name+".batch-backup")
            val fragment=File(folder,"EP02_10.json.pending.json")
            GeminiStoryFiles.write(pending,original)
            GeminiStoryFiles.write(backup,original)
            val expected=JSONObject(original.toString()).put("scenes",JSONArray().put(original.getJSONArray("scenes").getJSONObject(1)))
            GeminiStoryFiles.write(fragment,expected)
            val snapshot=fragment.readBytes()
            GeminiStoryEngine.splitPendingBatch(pending,2,9,2)
            assertArrayEquals(snapshot,fragment.readBytes())
            assertEquals(9,GeminiStoryFiles.read(pending).getJSONArray("scenes").getJSONObject(0).getInt("scene"))
            assertEquals(original.toString(),GeminiStoryFiles.read(backup).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun mismatchedBatchBackupStopsRecoveryWithoutOverwriting() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"split-conflict-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val original=batch("Write exactly scenes 9 to 10 for EP 2")
            val pending=File(folder,"EP02_09.json.pending.json")
            GeminiStoryFiles.write(pending,original)
            GeminiStoryFiles.write(File(folder,pending.name+".batch-backup"),JSONObject().put("other",true))
            val snapshot=pending.readBytes()
            assertTrue(runCatching { GeminiStoryEngine.splitPendingBatch(pending,2,9,2) }.isFailure)
            assertArrayEquals(snapshot,pending.readBytes())
            assertFalse(File(folder,"EP02_10.json.pending.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun regeneratingPendingSceneKeepsOtherScenesAndBacksUpOriginal() {
        for (target in listOf(9,10)) {
            val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"regenerate-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val original=batch("Write exactly scenes 9 to 10 for EP 2")
                val pending=File(folder,"EP02_09.json.pending.json")
                GeminiStoryFiles.write(pending,original)
                val completed=File(folder,"EP02_01.json")
                GeminiStoryFiles.write(completed,JSONObject().put("saved",true))
                GeminiStoryEngine.prepareSceneRegeneration(folder,pending,2,target)
                assertFalse(File(folder,"EP02_%02d.json.pending.json".format(target)).exists())
                val other=if(target==9) 10 else 9
                val saved=GeminiStoryFiles.read(File(folder,"EP02_%02d.json.pending.json".format(other)))
                assertEquals(other,saved.getJSONArray("scenes").getJSONObject(0).getInt("scene"))
                assertTrue(GeminiStoryFiles.read(completed).getBoolean("saved"))
                assertTrue(GeminiStoryFiles.read(File(folder,"batch_recovery.json")).getBoolean("single_scene"))
                assertTrue(File(folder,"regenerate_EP02_%02d.json".format(target)).isFile)
                assertTrue(folder.listFiles().orEmpty().any { it.name.startsWith("EP02_09.json.pending.json.recovery-") && GeminiStoryFiles.read(it).toString()==original.toString() })
            } finally { folder.deleteRecursively() }
        }
    }
    private fun outline(): JSONObject = JSONObject().put("title","ซองบนโต๊ะ").put("tagline","ใครเป็นคนส่ง")
        .put("episodes",JSONArray().apply { repeat(3) { n -> put(JSONObject().put("ep",n+1).put("title","ตอน ${n+1}")
            .put("tagline","คำโปรย ${n+1}").put("synopsis","พบซอง").put("cover_incident","ซองบนโต๊ะ").put("ending","คลี่ปม")) } })
    private fun batch(prompt: String): JSONObject {
        val match=Regex("Write exactly scenes ([0-9]+) to ([0-9]+) for EP ([0-9]+)").find(prompt)!!
        val start=match.groupValues[1].toInt(); val ep=match.groupValues[3].toInt()
        return JSONObject().put("scenes",JSONArray().apply { repeat(match.groupValues[2].toInt()-start+1) { n ->
            put(JSONObject().put("scene",start+n).put("duration_seconds",8)
                .put("characters",JSONArray().put(JSONObject().put("name","เมย์").put("master","MIND_MASTER.png").put("outfit","เสื้อครีม กางเกงเบจ")
                    .put("visual_description","short auburn bob").put("screen_position","center")))
                .put("story_day","DAY01").put("story_time","บ่าย").put("activity","home").put("wardrobe_event","DAY01_HOME").put("continuity_group","DAY01_HOME")
                .put("location","ห้องนั่งเล่น").put("start_state","ถือซอง").put("end_state","วางซอง").put("action","EP $ep ซีน ${start+n} วางซอง")
                .put("flow_action","May places the envelope on the table").put("speaker","").put("dialogue","").put("narration","")
                .put("image_prompt","May with short auburn bob wears cream shirt, holds envelope in living room. MIND_MASTER.png. Neutral white light.")
                .put("flow_prompt","8 seconds 9:16 locked camera. May puts envelope on table, no speech. MIND_MASTER.png."))
        } })
    }
    private fun spec()=JSONObject().put("category","แนว").put("channel","ช่อง").put("episodes",3).put("premise","ซองบนโต๊ะ")
    @Test fun missingCharactersInPendingSceneIsRepairedAndResumed() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"missing-cast-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) })
            val first=batch("Write exactly scenes 1 to 1 for EP 1")
            first.getJSONArray("scenes").getJSONObject(0).remove("characters")
            GeminiStoryFiles.write(File(folder,"EP01_01.json.pending.json"),first)
            GeminiStoryFiles.write(File(folder,"batch_recovery.json"),JSONObject().put("single_scene",true))
            var repairs=0
            val result=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("DIRECTOR_INTERNAL_REPAIR_ATTEMPT")) { repairs++; assertTrue(prompt.contains("characters")) }
                batch(prompt)
            }).run(selected)
            assertEquals(1,repairs)
            assertEquals(4,result.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").length())
            assertTrue(File(folder,"EP01_01.json").isFile)
            assertFalse(File(folder,"EP01_01.json.pending.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun controlledLocalShadowObservesValidatedHybridBatchWithoutChangingRequestsOrStory() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"shadow-story-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq")
                .put(CreativeMode.KEY,CreativeMode.HYBRID).put("intelligent_hybrid",true),"short",30)
            var writerCalls=0
            var shadowCalls=0
            var matches=0
            val engine=GeminiStoryEngine(folder,{ prompt,_ ->
                writerCalls++
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else batch(prompt).apply {
                    val rows=getJSONArray("scenes")
                    if(rows.length()>=2 && rows.getJSONObject(0).getInt("scene")==1) {
                        rows.getJSONObject(0).put("location","สวน").put("action","เดินเล่น")
                        rows.getJSONObject(1).put("location","ตลาด").put("action","เลือกผัก")
                    }
                }
            }).apply {
                localAiShadow=com.pearparinya.automovie.localai.GemmaStoryShadow {
                    shadowCalls++
                    com.pearparinya.automovie.localai.GemmaStoryShadow.NativeAnswer(
                        """{"location":"ตลาด","action":"เลือกผัก"}""","stop")
                }
                onLocalAiShadow={ if(it.verdict==com.pearparinya.automovie.localai.GemmaStoryShadow.Verdict.MATCH) matches++ }
            }
            val story=engine.run(selected)
            val rows=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
            assertEquals("สวน",rows.getJSONObject(0).getString("location"))
            assertEquals("เลือกผัก",rows.getJSONObject(1).getString("action"))
            assertEquals(1,shadowCalls)
            assertEquals(1,matches)
            val calls=writerCalls
            val resumed=engine.run(selected)
            assertEquals(calls,writerCalls)
            assertEquals(1,shadowCalls)
            assertEquals(story.toString(),resumed.toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun oversizeBatchSplitsWithoutLosingOrDuplicatingScenes() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"split-413-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            var rejected=0; val requests=mutableListOf<String>()
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else {
                    requests.add(prompt)
                    if(prompt.contains("Write exactly scenes 1 to 2") && rejected++==0) throw StoryBatchTooLarge()
                    batch(prompt)
                }
            }).run(selected)
            val rows=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
            assertEquals(listOf(1,2,3,4),(0 until rows.length()).map { rows.getJSONObject(it).getInt("scene") })
            assertTrue(requests.any { it.contains("Write exactly scenes 1 to 1") })
            assertTrue(requests.any { it.contains("Write exactly scenes 2 to 2") })
            assertTrue(GeminiStoryFiles.read(File(folder,"batch_recovery.json")).getBoolean("single_scene"))
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must use saved chunks") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun oversizedRepairSplitsPendingBatchAndKeepsOtherScenes() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"pending-split-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) })
            val original=batch("Write exactly scenes 1 to 2 for EP 1")
            original.getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration","เธอถาม")
            val second=original.getJSONArray("scenes").getJSONObject(1).toString()
            val pending=File(folder,"EP01_01.json.pending.json")
            GeminiStoryFiles.write(pending,original)
            var attempts=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Repair ONLY scene 1") && attempts++==0) throw StoryBatchTooLarge()
                batch(prompt).apply { if(prompt.contains("Repair ONLY scene 1")) getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ใครส่งมา") }
            }).run(selected)
            assertEquals(4,story.getInt("scene_count"))
            assertEquals(second,GeminiStoryFiles.read(File(folder,"EP01_02.json")).getJSONArray("scenes").getJSONObject(0).toString())
            assertTrue(File(folder,"EP01_01.json.pending.json.batch-backup").isFile)
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must reuse checkpoints") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun automaticPipelineCreatesThirtyEightScenesWithoutUnneededXmlHandoff() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"auto-38-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("auto_pipeline",true).put("channel",ChannelCatalog.channel)
                .put("category",ChannelCatalog.category(ChannelCatalog.topics.first())),"long",300)
            GeminiStoryFiles.write(File(folder,"spec.json"),selected)
            var writerCalls=0; var formatterCalls=0
            val writer=object: StoryTextClient {
                override fun generate(prompt: String,schema: JSONObject): JSONObject {
                    writerCalls++
                    return if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) } else batch(prompt)
                }
                override fun cancel() {}
            }
            val formatter=object: StoryTextClient {
                override fun generate(prompt: String,schema: JSONObject): JSONObject {
                    formatterCalls++
                    val rows=JSONArray(prompt.substringAfter("Input scenes: "))
                    val xml=(0 until rows.length()).joinToString("", "<flow>", "</flow>") { i ->
                        val row=rows.getJSONObject(i)
                        "<scene id=\"${row.getInt("scene")}\"><prompt>May places the envelope on the table</prompt><dialogue></dialogue></scene>"
                    }
                    return JSONObject().put("xml",xml)
                }
                override fun cancel() {}
            }
            val router=AutomaticStoryRouter(folder,mapOf(StoryProvider.GROQ to writer,StoryProvider.GEMINI to formatter),{false},{_,_->})
            val story=GeminiStoryEngine(folder,{ prompt,schema -> router.generate(prompt,schema) }).run(selected)
            assertEquals(38,story.getInt("scene_count")); assertEquals(0,formatterCalls); assertEquals(20,writerCalls)
            assertTrue(FlowProductionPack.issues(story).toString(),FlowProductionPack.issues(story).isEmpty())
            assertTrue(AutoDirectorContent.flowXml(story,1).contains("<scene"))
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("checkpoint was not reused") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun additionalProvidersCompleteAndResumeThirtyEightScenes() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for(provider in listOf("cerebras","deepseek","openrouter")) {
            val folder=File(context.cacheDir,"provider-38-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val selected=ClipPlan.apply(spec().put("episodes",1).put("provider",provider).put("channel",ChannelCatalog.channel)
                    .put("category",ChannelCatalog.category(ChannelCatalog.topics.first())),"long",300)
                GeminiStoryFiles.write(File(folder,"spec.json"),selected)
                var interrupted=false
                val generate: (String,JSONObject)->JSONObject = { prompt,_ ->
                    if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                    else if(prompt.contains("Write exactly scenes 3 to 4") && !interrupted) { interrupted=true; error("simulated interruption") }
                    else batch(prompt)
                }
                assertTrue(runCatching { GeminiStoryEngine(folder,generate).run(selected) }.isFailure)
                assertTrue(File(folder,"EP01_01.json").isFile)
                val story=GeminiStoryEngine(folder,generate).run(selected)
                assertEquals(38,story.getInt("scene_count"))
                assertTrue(FlowProductionPack.issues(story).toString(),FlowProductionPack.issues(story).isEmpty())
                assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("already saved") }).run(selected).toString())
            } finally { folder.deleteRecursively() }
        }
    }
    @Test fun creativeApiLongMultiEpisodeReusesIndependentReviews() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"creative-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",3).put("channel",ChannelCatalog.channel)
                .put("category",ChannelCatalog.category(ChannelCatalog.topics.first()))
                .put("auto_pipeline",true).put(CreativeMode.KEY,CreativeMode.API),"long",120)
            var writers=0
            var reviews=0
            val transport=object:CreativeTransport {
                override fun routes()=listOf("writer","critic").map { CreativeTransport.Route(it,it) }
                override fun pause(provider:String,millis:Long)=Unit
                override fun request(route:CreativeTransport.Route,prompt:String,schema:JSONObject):JSONObject {
                    val fields=schema.getJSONObject("properties")
                    if(fields.has("blocking")) {
                        assertEquals("critic",route.provider)
                        reviews++
                        val data=JSONObject(prompt.substringAfterLast("\nชิ้นงาน\n"))
                        val quote=when {
                            data.has("title") -> data.getString("title")
                            data.has("storyBible") -> data.getString("storyBible")
                            else -> data.getJSONArray("scenes").getJSONObject(0).getString("action")
                        }
                        return JSONObject().put("blocking",false).put("reason","เมย์ยังถือซองเดิม")
                            .put("evidence",quote).put("dependencies","จดหมายกับเมย์").put("suggestion","")
                            .put("memory","เมย์อ่านจดหมายในห้องนั่งเล่น")
                    }
                    writers++
                    assertEquals("writer",route.provider)
                    if(fields.has("episodes")) return outline()
                    if(fields.has("storyBible")) return JSONObject().put("storyBible","เมย์ต้องตามหาผู้ส่งซอง")
                    assertTrue(prompt.contains("เมย์ต้องตามหาผู้ส่งซอง"))
                    assertTrue(prompt.contains("เมย์อ่านจดหมายในห้องนั่งเล่น"))
                    val shot=fields.getJSONObject("scenes").getJSONObject("items").getJSONObject("properties")
                    assertTrue(shot.has("flow_action") && shot.has("framing"))
                    return batch(prompt).apply {
                        val rows=getJSONArray("scenes")
                        for(i in 0 until rows.length()) rows.getJSONObject(i).put("framing","Medium shot of May holding the envelope at the table")
                    }
                }
            }
            fun runStory()=GeminiStoryEngine(folder,{ _,_ -> error("legacy author reached") }).apply {
                creative=CreativeDirector(File(folder,"creative"),transport,{false},{})
            }.run(selected)
            val result=runStory()
            assertEquals(45,result.getInt("scene_count"))
            assertEquals(26,writers)
            assertEquals(writers,reviews)
            assertEquals(result.toString(),runStory().toString())
            assertEquals(26,writers)
            assertEquals(writers,reviews)
        } finally { folder.deleteRecursively() }
    }
    @Test fun selectedClipDurationsCompleteResumeAndExportWithoutLegacyMinimum() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(15,ClipPlan.count(ClipPlan.apply(JSONObject(),"long",120)))
        assertEquals("15 ซีน × 8 วินาที = 2:00 เนื้อหา • ไม่รวมปกเปิด",ClipPlan.label(120))
        assertEquals(10,ChannelCatalog.groups.size)
        assertEquals((1..35).toList(),ChannelCatalog.topics.map { it.id })
        for(format in listOf("short","long")) for(seconds in if(format=="short") ClipPlan.shortSeconds else ClipPlan.longSeconds) {
            val folder=File(context.cacheDir,"selected-clip-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val selected=ClipPlan.apply(spec().put("episodes",1).put("channel",ChannelCatalog.channel)
                    .put("category",ChannelCatalog.category(ChannelCatalog.topics.first())),format,seconds)
                GeminiStoryFiles.write(File(folder,"spec.json"),selected)
                var fail=true
                val generate: (String,JSONObject)->JSONObject = { prompt,_ ->
                    assertTrue(prompt.contains("Exactly ${ClipPlan.scenes(seconds)} scenes per episode"))
                    if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                    else { if(fail) { fail=false; error("simulated interruption") }; batch(prompt) }
                }
                assertTrue(runCatching { GeminiStoryEngine(folder,generate).run(selected) }.isFailure)
                val story=GeminiStoryEngine(folder,generate).run(selected)
                assertEquals(ClipPlan.scenes(seconds),story.getInt("scene_count"))
                assertEquals(seconds,story.getInt("target_seconds"))
                assertEquals(1,story.getInt("subcategory_id"))
                assertEquals(99,GeminiStoryEngine.checkpointPercent(folder))
                assertTrue(FlowProductionPack.issues(story).toString(),FlowProductionPack.issues(story).isEmpty())
                assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_-> error("must reuse completed checkpoints") }).run(selected).toString())
                val rows=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
                rows.remove(rows.length()-1)
                assertTrue(FlowProductionPack.issues(story).any { it.contains("จำนวนซีนหรือเวลา") })
            } finally { folder.deleteRecursively() }
        }
        assertTrue(runCatching { ClipPlan.count(ClipPlan.apply(JSONObject(),"short",600)) }.isFailure)
        assertEquals(24,ClipPlan.count(JSONObject()))
    }
    @Test fun modernCommandChecksRepairAudibleLaughBeforeCheckpointAndKeepAutomaticWriting() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"command-check-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("command_version",1),"short",30)
            var attempts=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story") && !prompt.contains("Write exactly scenes")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else {
                    attempts++
                    batch(prompt).apply {
                        val rows=getJSONArray("scenes")
                        for(i in 0 until rows.length()) {
                            rows.getJSONObject(i).getJSONArray("characters").getJSONObject(0).put("outfit","Top: cream shirt; Bottom: beige trousers; Shoes: brown shoes; Accessories: none")
                            rows.getJSONObject(i).put("flow_action",if(attempts==1 && i==0) "May laughs heartily" else "May places the envelope on the table")
                        }
                    }
                }
            }).run(selected)
            assertEquals(2,attempts)
            assertEquals(1,story.getInt("command_version"))
            assertTrue(ProductionCommandCheck.issues(story).toString(),ProductionCommandCheck.issues(story).isEmpty())
            assertTrue(File(folder,"EP01_01.json").readText().contains("places the envelope"))
            assertFalse(File(folder,"EP01_01.json").readText().contains("laughs heartily"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun comedyCatalogGuidesNewStoriesWithoutChangingExistingCategoryIds() {
        val expected=listOf("Clumsy Secretary","The Scaredy Boss","Pantry Rivalry","The Oblivious Neighbor","Delivery Disaster","Pet Lover's Panic","Gym Fail","Camping Chaos","Drunk Confession","The Clueless Tutor","Cooking Disaster")
        assertEquals(24,ChannelCatalog.topics.count { it.tone=="drama" })
        assertEquals(expected,ChannelCatalog.topics.filter { it.tone=="comedy" }.map { it.title.substringAfter(" ") })
        assertEquals("🧹 Maid's Secret",ChannelCatalog.topics.first().title)
        assertEquals("🎬 Backstage Drama",ChannelCatalog.topics[23].title)
        ChannelCatalog.topics.forEach { topic ->
            val category=ChannelCatalog.category(topic)
            val data=ChannelCatalog.stamp(JSONObject().put("category",category))
            assertEquals(topic.id,data.getInt("subcategory_id"))
            assertEquals(topic.tone,data.getString("story_tone"))
            assertTrue(data.getString("main_category").isNotBlank())
            assertEquals(topic.tone=="comedy",ChannelCatalog.direction(category).contains(ChannelCatalog.comedy))
        }
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"comedy-story-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("category",ChannelCatalog.category(ChannelCatalog.topics[24])),"short",30)
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                assertTrue(prompt.contains(ChannelCatalog.comedy))
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) } else batch(prompt)
            }).run(selected)
            assertEquals(25,story.getInt("subcategory_id"))
            assertEquals("comedy",story.getString("story_tone"))
            val scene=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0)
            assertEquals("comedy",scene.getString("story_tone"))
            assertTrue(FlowReferencePrompt.scene(scene,1,"video").contains("<scene"))
            assertTrue(FlowProductionPack.masterCommand(selected.getString("category"),ChannelCatalog.channel).contains(ChannelCatalog.comedy))
            assertTrue(ChannelCatalog.performance(JSONObject().put("category",ChannelCatalog.category(ChannelCatalog.topics.first()))).isBlank())
        } finally { folder.deleteRecursively() }
    }
    @Test fun soundPlansAreRequestedValidatedAndPreservedAcrossResume() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"sound-story-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("audio_version",1),"short",30)
            val story=GeminiStoryEngine(folder,{ prompt,schema ->
                assertEquals(!prompt.contains("Plan a complete story"),prompt.contains(SoundDesign.planning))
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else batch(prompt).apply { val rows=getJSONArray("scenes"); for(i in 0 until rows.length()) rows.getJSONObject(i).put("sound_design",JSONObject().put("ambience","soft room tone").put("sfx","paper rustle").put("music","none")) }
            }).run(selected)
            assertEquals(1,story.getInt("audio_version"))
            assertEquals("9:16",story.getString("aspect_ratio"))
            val scene=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0)
            assertEquals("paper rustle",scene.getJSONObject("sound_design").getString("sfx"))
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must resume cached audio") }).run(selected).toString())
            scene.remove("sound_design")
            assertTrue(FlowProductionPack.issues(story).any { it.contains("แผนเสียง") })
        } finally { folder.deleteRecursively() }
    }
    @Test fun mainCategoryContractsUseTenReadableStylesWithoutSelectingPresetSubplots() {
        val categories=ChannelCatalog.mainCategories
        assertEquals(15,categories.size)
        assertEquals(15,categories.map { it.id }.distinct().size)
        assertEquals("รักวุ่นชวนเข้าใจผิด",categories[8].name)
        assertEquals("คู่ป่วนต่างอาชีพ",categories[9].name)
        for(c in categories) {
            assertTrue(c.label.contains("(${c.style})"))
            assertTrue(c.menuLabel.contains("\n("))
            assertTrue(ChannelCatalog.acceptedCategories.contains(c.label))
            val data=ChannelCatalog.stamp(JSONObject().put("category",c.label).put("subcategory_id",25).put("subcategory","old"))
            assertEquals(c.id,data.getString("category_id"))
            assertEquals(c.name,data.getString("main_category"))
            assertEquals(c.style,data.getString("category_style"))
            assertEquals(c.tone,data.getString("story_tone"))
            assertFalse(data.has("subcategory")); assertFalse(data.has("subcategory_id"))
            assertTrue(ChannelCatalog.direction(c.label).contains("MAIN CATEGORY ONLY"))
            assertFalse(ChannelCatalog.direction(c.label).contains("Selected premise:"))
            assertEquals(c.tone=="comedy",ChannelCatalog.performance(data).isNotBlank())
            assertTrue(ChannelCatalog.genre(data).contains(c.id))
        }
        assertEquals(35,ChannelCatalog.topics.size)
        ChannelCatalog.topics.forEach { assertTrue(ChannelCatalog.acceptedCategories.contains(ChannelCatalog.category(it))) }
    }
    @Test fun storyShelvesCoverEveryExistingCategoryWithUsableSituations() {
        val shelves=ChannelCatalog.storyShelves
        assertEquals(6,shelves.size)
        assertEquals(listOf("😂 ยิ้มได้ทุกวัน","❤️ ร้อยเรื่องรัก","💔 รอยร้าวในใจ","🔎 ปมลับชวนติดตาม","🌤️ เรื่องเล่าอบอุ่นใจ","💡 ชีวิตสอนใจ"),shelves.map { it.title })
        val ids=shelves.flatMap { it.categoryIds }
        assertEquals(ChannelCatalog.mainCategories.map { it.id }.toSet(),ids.toSet())
        assertEquals(ids.size,ids.toSet().size)
        ids.forEach { id ->
            assertTrue(ChannelCatalog.shortTopics(id).size>=5)
            assertEquals(ChannelCatalog.shortTopics(id).size,ChannelCatalog.shortTopics(id).distinct().size)
        }
    }
    @Test fun shortStoryGuideFitsSelectedGenreAndNeverTrimsScenes() {
        val comedy=ChannelCatalog.mainCategories.first { it.id=="office_sitcom" }
        val warm=ChannelCatalog.mainCategories.first { it.id=="heartwarming" }
        val mystery=ChannelCatalog.mainCategories.first { it.id=="mystery_twist" }
        val short=ChannelCatalog.shortDirection(comedy.label,4)
        assertTrue(short.contains("scene 4 resolve"))
        assertTrue(short.contains("COMEDY:")); assertTrue(short.contains("payoff"))
        assertTrue(short.contains("exactly eight seconds")); assertTrue(short.contains("without cuts, trimming"))
        assertTrue(short.contains("title and cover")); assertTrue(short.contains("not a serial"))
        assertTrue(ChannelCatalog.shortDirection(warm.label,4).contains("HEARTWARMING:"))
        assertTrue(ChannelCatalog.shortDirection(mystery.label,4).contains("MYSTERY:"))
        assertFalse(ChannelCatalog.shortDirection(comedy.label,8).contains("FOUR-SCENE STRUCTURE"))
        assertEquals(4,ClipPlan.scenes(30)); assertEquals(32,ClipPlan.scenes(30)*8)
        assertTrue(ChannelCatalog.shortTopics("heartwarming").isNotEmpty())
        assertTrue(ChannelCatalog.shortTopics("everyday_lesson").isNotEmpty())
    }
    @Test fun mainCategoryAutomaticallyContinuesPastLegacyApprovalFlagAndKeepsGenre() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for(category in listOf(ChannelCatalog.mainCategories[3],ChannelCatalog.mainCategories[6],ChannelCatalog.mainCategories[8],ChannelCatalog.mainCategories[9])) {
            val folder=File(context.cacheDir,"main-genre-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val selected=ClipPlan.apply(spec().put("channel",ChannelCatalog.channel).put("category",category.label).put("episodes",1).put("outline_review_required",true).put("creative_seed","test-variation"),"short",30)
                var outlines=0; var sceneCalls=0
                val generate: (String,JSONObject)->JSONObject = { prompt,_ ->
                    assertTrue(prompt.contains("MAIN CATEGORY ONLY")); assertTrue(prompt.contains(category.direction))
                    if(prompt.contains("Plan a complete story")) { outlines++; outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) } }
                    else { sceneCalls++; batch(prompt) }
                }
                val story=GeminiStoryEngine(folder,generate).run(selected)
                assertEquals(1,outlines); assertEquals(1,sceneCalls)
                assertEquals(category.id,story.getString("category_id"))
                assertEquals(category.style,story.getString("category_style"))
                assertFalse(story.has("subcategory_id"))
                val scene=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0)
                assertEquals(category.id,scene.getString("category_id"))
                assertTrue(FlowReferencePrompt.scene(scene,1,"video").contains("<scene"))
                assertTrue(SceneCommandCards.videos(story,1).first().command.contains("<scene"))
                assertTrue(SceneCommandCards.images(story,1).first().command.contains(category.direction))
                assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_-> error("must use approved checkpoints") }).run(selected).toString())
            } finally { folder.deleteRecursively() }
        }
    }
    @Test fun hybridSharesSamePromptAndCompletesWithFallbackWithoutRewritingCheckpoints() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"hybrid-story-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val providers=mutableListOf<StoryProvider>(); var pending: String?=null
            val router=StoryProviderRouter({false},{_,_->},{0L})
            val hybridSpec=spec().put("hybrid",true)
            val story=GeminiStoryEngine(folder,{ prompt,schema ->
                router.generate(StoryProviderRouter.preferred(schema.getJSONObject("properties").has("scenes"))) { provider ->
                    providers.add(provider)
                    if(provider==StoryProvider.GROQ) { pending=prompt; throw StoryHttpFailure(429,"90","quota") }
                    if(prompt.contains("Plan a complete story")) outline() else {
                        if(pending!=null) { assertEquals(pending,prompt); pending=null }
                        val rows=batch(prompt); assertEquals(2,rows.getJSONArray("scenes").length()); rows
                    }
                }
            }).run(hybridSpec)
            assertEquals(StoryProvider.GEMINI,providers.first()); assertEquals(1,providers.count { it==StoryProvider.GROQ })
            assertEquals(72,story.getInt("scene_count")); assertTrue(FlowProductionPack.issues(story).isEmpty())
            assertTrue(File(folder,"EP01_03.json").isFile)
            val cached=GeminiStoryEngine(folder,{_,_->error("must not regenerate accepted chunks")}).run(hybridSpec)
            assertEquals(story.toString(),cached.toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun compareLegacyAndCombinedPromptAndLogicalRequests() {
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"combined-compare-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            fun measure(combined: Boolean): Pair<Int,Long> {
                val folder=File(root,if(combined) "combined" else "legacy").apply { mkdirs() }
                var calls=0
                var bytes=0L
                val httpBefore=StoryHttpAttempts.total()
                val story=GeminiStoryEngine(folder,{ prompt,_ ->
                    calls++
                    bytes+=prompt.toByteArray(Charsets.UTF_8).size
                    assertTrue(File(folder,"kotlin_production_plan.json").isFile)
                    assertTrue(File(folder,"character_identities.json").isFile)
                    when {
                        prompt.contains("Return both outline and scenes") -> batch(prompt).put("outline",outline())
                        prompt.contains("Plan a complete story") -> outline()
                        else -> batch(prompt)
                    }
                }).run(spec().put("combined_outline_version",if(combined) 1 else 0))
                assertEquals(72,story.getInt("scene_count"))
                assertEquals(httpBefore,StoryHttpAttempts.total())
                return calls to bytes
            }
            val baseline=measure(false)
            val candidate=measure(true)
            assertEquals(13,baseline.first)
            assertEquals(12,candidate.first)
            assertTrue(baseline.second>0 && candidate.second>0)
            android.util.Log.i("DirectorPromptMetrics","mock baseline calls=${baseline.first} bytes=${baseline.second}; combined calls=${candidate.first} bytes=${candidate.second}; HTTP attempts=0")
        } finally { root.deleteRecursively() }
    }
    @Test fun combinedCreativeFirstBatchSavesOneRequestAndResumes() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"combined-first-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=spec().put("combined_outline_version",1)
            var calls=0
            var combinedCalls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                calls++
                assertTrue(File(folder,"kotlin_production_plan.json").isFile)
                assertTrue(File(folder,"character_identities.json").isFile)
                assertFalse(prompt.contains("Plan a complete story"))
                if(prompt.contains("Return both outline and scenes")) {
                    combinedCalls++
                    batch(prompt).put("outline",outline())
                } else batch(prompt)
            }).run(selected)
            assertEquals(1,combinedCalls)
            assertEquals(12,calls)
            assertTrue(GeminiStoryFiles.read(File(folder,"creative_first_metrics.json")).getInt("prompt_utf8_bytes")>0)
            assertEquals(72,story.getInt("scene_count"))
            val first=File(folder,"EP01_01.json").readBytes()
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("resume must not call provider") }).run(selected).toString())
            assertArrayEquals(first,File(folder,"EP01_01.json").readBytes())
        } finally { folder.deleteRecursively() }
    }
    @Test fun unparseableCombinedResponseFallsBackWithoutRepeating() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"combined-unparseable-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=spec().put("combined_outline_version",1)
            var calls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                calls++
                when {
                    prompt.contains("Return both outline and scenes") -> throw InvalidStoryResponse("invalid JSON")
                    prompt.contains("Plan a complete story") -> outline()
                    else -> batch(prompt)
                }
            }).run(selected)
            assertEquals(14,calls)
            assertEquals(72,story.getInt("scene_count"))
            assertTrue(File(folder,"creative_first_fallback.json").isFile)
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("resume must not call API") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun malformedCombinedEnvelopeFallsBackWithoutRepeatingOnResume() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"combined-invalid-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=spec().put("combined_outline_version",1)
            var combined=0
            var legacy=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                when {
                    prompt.contains("Return both outline and scenes") -> { combined++; JSONObject().put("outline",outline()) }
                    prompt.contains("Plan a complete story") -> { legacy++; outline() }
                    else -> batch(prompt)
                }
            }).run(selected)
            assertEquals(1,combined)
            assertEquals(1,legacy)
            assertEquals(72,story.getInt("scene_count"))
            assertTrue(File(folder,"creative_first_fallback.json").isFile)
            assertTrue(File(folder,"creative_first_batch.json").isFile)
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("completed fallback must not call API") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun combinedEnvelopeRestoresMissingSplitCheckpointsAcrossProviderChange() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"combined-recover-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=spec().put("combined_outline_version",1)
            val stop=IllegalStateException("offline after first batch")
            assertSame(stop,runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Return both outline and scenes")) batch(prompt).put("outline",outline()) else throw stop
            }).run(selected) }.exceptionOrNull())
            val envelope=File(folder,"creative_first_batch.json").readBytes()
            val accepted=File(folder,"EP01_01.json").readBytes()
            assertTrue(File(folder,"outline.json").delete())
            var calls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                assertFalse(prompt.contains("Return both outline and scenes"))
                assertFalse(prompt.contains("Plan a complete story"))
                calls++; batch(prompt)
            }).run(selected.put("provider","groq"))
            assertEquals(72,story.getInt("scene_count"))
            assertTrue(calls>0)
            assertArrayEquals(envelope,File(folder,"creative_first_batch.json").readBytes())
            assertArrayEquals(accepted,File(folder,"EP01_01.json").readBytes())
        } finally { folder.deleteRecursively() }
    }
    @Test fun crossEpisodeRecoveryKeepsAcceptedEpisodeAndLocalPlan() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"cross-ep-resume-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=spec()
            val stop=IllegalStateException("offline at EP2")
            assertSame(stop,runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                assertTrue("Local production plan must precede provider calls",File(folder,"kotlin_production_plan.json").isFile)
                if(prompt.contains("Plan a complete story")) outline()
                else if(Regex("for EP 2\\b").containsMatchIn(prompt)) throw stop
                else batch(prompt)
            }).run(selected) }.exceptionOrNull())
            val accepted=folder.listFiles()!!.filter { it.name.matches(Regex("EP01_[0-9]+\\.json")) }
                .associate { it.name to it.readBytes() }
            assertEquals(4,accepted.size)
            val plan=File(folder,"kotlin_production_plan.json").readBytes()
            val restored=GeminiStoryFiles.read(File(folder,"spec.json"))
            var calls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                assertFalse("Accepted EP1 must not be requested again",Regex("for EP 1\\b").containsMatchIn(prompt))
                assertFalse(prompt.contains("Plan a complete story"))
                calls++
                batch(prompt)
            }).run(restored)
            assertEquals(8,calls)
            assertEquals(3,story.getInt("episode_count"))
            assertEquals(72,story.getInt("scene_count"))
            accepted.forEach { (name,bytes) -> assertArrayEquals(bytes,File(folder,name).readBytes()) }
            assertArrayEquals(plan,File(folder,"kotlin_production_plan.json").readBytes())
            val episodes=story.getJSONArray("episodes")
            for(i in 0 until episodes.length()) {
                val scenes=episodes.getJSONObject(i).getJSONArray("scenes")
                assertEquals(24,scenes.length())
                for(j in 0 until scenes.length()) {
                    val actor=scenes.getJSONObject(j).getJSONArray("characters").getJSONObject(0)
                    assertEquals("เมย์",actor.getString("name"))
                    assertEquals("MIND_MASTER.png",actor.getString("master"))
                }
            }
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("completed EPs must be reused") }).run(restored).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun quotaFailureKeepsValidatedChunksAndResumeBuildsCompleteStoryWithoutRepeatingCalls() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"gemini-test-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var calls=0
            val first=GeminiStoryEngine(folder,{ prompt,_ ->
                calls++
                if(calls==4) error(GeminiClient.errorFor(429))
                if(prompt.contains("Plan a complete story")) outline() else batch(prompt)
            })
            assertTrue(runCatching { first.run(spec()) }.isFailure)
            assertTrue(File(folder,"outline.json").exists()); assertTrue(File(folder,"EP01_01.json").exists())
            assertTrue(File(folder,"EP01_07.json").exists()); assertFalse(File(folder,"EP01_13.json").exists())
            var resumed=0
            val story=GeminiStoryEngine(folder,{ prompt,_ -> resumed++; batch(prompt) }).run(spec())
            assertEquals(10,resumed); assertEquals(3,story.getInt("episode_count")); assertEquals(72,story.getInt("scene_count"))
            assertTrue(FlowProductionPack.issues(story).isEmpty())
            assertEquals(24,story.getJSONArray("episodes").getJSONObject(2).getJSONArray("scenes").length())
            assertEquals(192,story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").let { rows -> (0 until rows.length()).sumOf { rows.getJSONObject(it).getInt("duration_seconds") } })
            val cached=GeminiStoryEngine(folder,{ _,_ -> error("must not call API for completed chunks") }).run(spec())
            assertEquals(story.toString(),cached.toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun unknownCharacterCannotBeSilentlyReassignedDuringActionRepair() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"unknown-name-repair-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("command_version",1),"short",30)
            var repairs=0
            val result=runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else if(prompt.contains("Fix ONLY flow_action")) { repairs++; JSONObject().put("flow_action","เมย์ places the envelope on the table") }
                else batch(prompt).apply {
                    val rows=getJSONArray("scenes")
                    for(i in 0 until rows.length()) {
                        rows.getJSONObject(i).getJSONArray("characters").getJSONObject(0).put("outfit","Top: cream shirt; Bottom: beige trousers; Shoes: brown shoes; Accessories: none")
                        rows.getJSONObject(i).put("flow_action",if(i==0) "Phuvadol places the envelope on the table" else "เมย์ places the envelope on the table")
                    }
                }
            }).run(selected) }
            assertTrue(result.isFailure)
            assertEquals(0,repairs)
            val saved=JSONObject(File(folder,"EP01_01.json.pending.json").readText()).getJSONArray("scenes").getJSONObject(0)
            assertTrue(saved.getString("flow_action").contains("Phuvadol"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun failedSceneRepairKeepsOtherScenesAndResumesPendingResponse() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"target-repair-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1),"short",30)
            val progress=mutableListOf<String>(); var repairs=0
            assertTrue(runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else if(prompt.contains("Repair ONLY")) { repairs++; error("offline during repair") }
                else batch(prompt).apply { getJSONArray("scenes").getJSONObject(2).put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration","เธอถาม") }
            },progress={ _,m -> progress.add(m) }).run(selected) }.isFailure)
            val pending=File(folder,"EP01_01.json.pending.json")
            assertTrue(pending.isFile); assertEquals(1,repairs)
            val before=JSONObject(pending.readText()).getJSONArray("scenes").getJSONObject(0).toString()
            var calls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ -> calls++; assertTrue(prompt.contains("Repair ONLY scene 3")); batch(prompt).apply { getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration","") } }).run(selected)
            assertEquals(1,calls)
            assertEquals(before,JSONObject(File(folder,"EP01_01.json").readText()).getJSONArray("scenes").getJSONObject(0).toString())
            assertFalse(pending.exists()); assertEquals(4,story.getInt("scene_count"))
            assertTrue(progress.any { it.contains("ซีน 3 ไปแก้ไข") })
        } finally { folder.deleteRecursively() }
    }
    @Test fun pendingBatchRetainsItsRangeAfterProviderSwitchAndRepairsOnlyWrongDuration() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"pending-provider-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply {
                put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0)))
            })
            // Gemini returned four scenes before the user resumed through Groq (two per new request).
            val original=batch("Write exactly scenes 1 to 4 for EP 1")
            original.getJSONArray("scenes").getJSONObject(2).put("duration_seconds",10)
            val pending=File(folder,"EP01_01.json.pending.json")
            GeminiStoryFiles.write(pending,original)
            var calls=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                calls++
                assertTrue(prompt.contains("Repair ONLY scene 3"))
                assertTrue(prompt.contains("Write exactly scenes 3 to 3 for EP 1"))
                batch(prompt)
            }).run(selected)
            assertEquals(0,calls)
            val saved=JSONObject(File(folder,"EP01_01.json").readText()).getJSONArray("scenes")
            for(i in listOf(0,1,3)) assertEquals(original.getJSONArray("scenes").getJSONObject(i).toString(),saved.getJSONObject(i).toString())
            assertEquals(8,saved.getJSONObject(2).getInt("duration_seconds"))
            assertEquals(4,story.getInt("scene_count"))
            assertFalse(pending.exists())
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must reuse repaired checkpoint") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun pendingStoryWithMissingOptionalMusicResumesWithoutAnApiCall() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"pending-music-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("audio_version",1),"short",30)
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) })
            val pending=batch("Write exactly scenes 1 to 4 for EP 1")
            val rows=pending.getJSONArray("scenes")
            for(i in 0 until rows.length()) rows.getJSONObject(i).put("sound_design",JSONObject().put("ambience","quiet room").put("sfx","soft paper"))
            GeminiStoryFiles.write(File(folder,"EP01_01.json.pending.json"),pending)
            val story=GeminiStoryEngine(folder,{ _,_ -> error("music default must not trigger an API call") }).run(selected)
            val saved=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
            assertEquals(4,saved.length())
            assertEquals("none",saved.getJSONObject(0).getJSONObject("sound_design").getString("music"))
        } finally { folder.deleteRecursively() }
    }
    @Test fun pendingStoryResumesWhenListenerVoiceWasNotSilentWithoutRegenerating() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"pending-listener-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("performance_version",1),"short",30)
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) })
            val saved=batch("Write exactly scenes 1 to 4 for EP 1")
            val rows=saved.getJSONArray("scenes")
            for(i in 0 until rows.length()) {
                val acting=JSONObject().apply { PerformanceDirection.fields.forEach { put(it,"controlled choice") }; put("thai_direction","นิ่งฟังและมองอีกฝ่าย"); put("voice","soft whisper") }
                rows.getJSONObject(i).getJSONArray("characters").getJSONObject(0).put("performance",acting)
            }
            val originalAction=rows.getJSONObject(0).getString("action")
            val pending=File(folder,"EP01_01.json.pending.json")
            GeminiStoryFiles.write(pending,saved)
            val story=GeminiStoryEngine(folder,{ _,_ -> error("must resume the pending batch without another AI call") }).run(selected)
            val scenes=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
            assertEquals(4,scenes.length())
            assertEquals(originalAction,scenes.getJSONObject(0).getString("action"))
            assertEquals("silent",scenes.getJSONObject(0).getJSONArray("characters").getJSONObject(0).getJSONObject("performance").getString("voice"))
            assertFalse(pending.exists())
            assertTrue(File(folder,"EP01_01.json").isFile)
        } finally { folder.deleteRecursively() }
    }
    @Test fun truncatedBlockedAndInvalidJsonResponsesAreNeverAcceptedAsStory() {
        fun response(text: String,reason: String="STOP")=JSONObject().put("candidates",JSONArray().put(JSONObject().put("finishReason",reason)
            .put("content",JSONObject().put("parts",JSONArray().put(JSONObject().put("text",text))))))
        assertEquals(1,GeminiClient.parseResponse(response("{\"ok\":1}")).getInt("ok"))
        assertTrue(runCatching { GeminiClient.parseResponse(response("{}","MAX_TOKENS")) }.isFailure)
        assertTrue(runCatching { GeminiClient.parseResponse(response("not json")) }.isFailure)
        assertTrue(runCatching { GeminiClient.parseResponse(JSONObject().put("promptFeedback",JSONObject().put("blockReason","SAFETY"))) }.isFailure)
        assertTrue(GeminiClient.errorFor(429).contains("โควตา")); assertTrue(GeminiClient.errorFor(403).contains("API Key"))
        assertTrue(runCatching { GeminiStoryEngine.validateOutline(outline(),4) }.isFailure)
        assertTrue(runCatching { GeminiStoryEngine.validateBatch(batch("Write exactly scenes 1 to 6 for EP 1").apply { getJSONArray("scenes").getJSONObject(0).put("duration_seconds",10) },1,1) }.isFailure)
    }
    @Test fun mixedAudioIsRepairedOnceAndResumeUsesValidatedChunks() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"gemini-audio-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var bad=false; var repairs=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline() else {
                    assertTrue(prompt.contains("AUDIO FIELDS"))
                    batch(prompt).apply {
                        if(prompt.contains("Your previous JSON failed validation")) { repairs++; assertTrue(prompt.contains("บทพูดกับบรรยายต้องแยกซีน")); getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ซองนี้ของใครคะ").put("narration","") }
                        else if(!bad) { bad=true; getJSONArray("scenes").getJSONObject(0)
                            .put("speaker","เมย์").put("dialogue","ซองนี้ของใครคะ").put("narration","เธอถามด้วยความสงสัย") }
                    }
                }
            }).run(spec())
            assertEquals(1,repairs); assertTrue(FlowProductionPack.issues(story).isEmpty())
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must use cache") }).run(spec()).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun repeatedInvalidAudioStopsWithoutSavingOrUnboundedRetry() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"gemini-invalid-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var batches=0
            val failure=runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline() else {
                    batches++; batch(prompt).apply { getJSONArray("scenes").getJSONObject(0)
                        .put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration","เธอถาม") }
                }
            }).run(spec()) }
            assertTrue(failure.isFailure); assertEquals(4,batches)
            assertTrue(failure.exceptionOrNull()!!.message!!.contains("เรียก AI 3 ครั้ง"))
            assertTrue(File(folder,"outline.json").exists()); assertFalse(File(folder,"EP01_01.json").exists())
        } finally { folder.deleteRecursively() }
    }
    @Test fun triesAnotherRepairAndKeepsAlreadySavedScenes() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"repeat-repair-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            var calls=0; val markers=mutableListOf<String>()
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else {
                    calls++
                    Regex("DIRECTOR_INTERNAL_REPAIR_ATTEMPT=[0-9]+").find(prompt)?.value?.let { markers.add(it) }
                    batch(prompt).apply { if(calls<=3) getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration",if(calls<=2) "เธอถาม" else "") }
                }
            }).run(selected)
            assertEquals(listOf("DIRECTOR_INTERNAL_REPAIR_ATTEMPT=1","DIRECTOR_INTERNAL_REPAIR_ATTEMPT=2"),markers)
            assertEquals(4,story.getInt("scene_count")); assertTrue(File(folder,"EP01_01.json").isFile)
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_->error("saved scenes must be reused") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun malformedRepairKeepsPendingSceneAndTriesNextProvider() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"malformed-repair-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",30)
            var calls=0; val markers=mutableListOf<String>()
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                if(prompt.contains("Plan a complete story")) outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) }
                else {
                    calls++
                    Regex("DIRECTOR_INTERNAL_REPAIR_ATTEMPT=[0-9]+").find(prompt)?.value?.let { markers.add(it) }
                    if(calls==2) JSONObject().put("scenes",JSONArray())
                    else batch(prompt).apply { if(calls==1 || calls==3) getJSONArray("scenes").getJSONObject(0).put("speaker","เมย์").put("dialogue","ใครส่งมา").put("narration",if(calls==1) "เธอถาม" else "") }
                }
            }).run(selected)
            assertEquals(listOf("DIRECTOR_INTERNAL_REPAIR_ATTEMPT=1","DIRECTOR_INTERNAL_REPAIR_ATTEMPT=2"),markers)
            assertEquals(4,story.getInt("scene_count")); assertTrue(File(folder,"EP01_01.json").isFile)
        } finally { folder.deleteRecursively() }
    }
    @Test fun shortRepliesCanRepeatButLongRepeatedLinesIdentifyBothScenes() {
        val rows=batch("Write exactly scenes 1 to 6 for EP 1").getJSONArray("scenes")
        for(i in 0 until rows.length()) rows.getJSONObject(i).put("speaker","เมย์").put("dialogue",if(i%2==0) "ค่ะ" else "ทำไม")
        val seen=linkedMapOf<String,String>()
        GeminiStoryEngine.checkDialogue(rows,1,seen)
        GeminiStoryEngine.checkDialogue(rows,2,seen)
        assertTrue(seen.isEmpty())
        val line="ฉันเก็บเอกสารฉบับนี้ไว้เพราะมันเป็นหลักฐานสำคัญของครอบครัวเรา"
        rows.getJSONObject(0).put("dialogue",line)
        GeminiStoryEngine.checkDialogue(rows,1,seen)
        val next=batch("Write exactly scenes 7 to 12 for EP 2").getJSONArray("scenes")
        next.getJSONObject(0).put("dialogue",line+" !")
        val error=runCatching { GeminiStoryEngine.checkDialogue(next,2,seen) }.exceptionOrNull()!!
        assertTrue(error.message!!.contains("EP 2 ซีน 7")); assertTrue(error.message!!.contains("EP 1 ซีน 1"))
    }
    @Test fun repeatedShortRepliesFinishWholeStoryAndRecoverOldZeroProgress() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"gemini-replies-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var calls=0
            val make: (String,JSONObject)->JSONObject = { prompt,_ ->
                calls++
                if(calls==6) error(GeminiClient.errorFor(503))
                if(prompt.contains("Plan a complete story")) outline() else batch(prompt).apply {
                    val rows=getJSONArray("scenes")
                    for(i in 0 until rows.length()) rows.getJSONObject(i).put("speaker","เมย์").put("dialogue","ค่ะ")
                }
            }
            assertTrue(runCatching { GeminiStoryEngine(folder,make).run(spec()) }.isFailure)
            assertEquals(33,GeminiStoryEngine.checkpointPercent(folder))
            GeminiStoryFiles.write(File(folder,"status.json"),JSONObject().put("percent",0))
            assertEquals(33,GeminiStoryEngine.checkpointPercent(folder))
            val story=GeminiStoryEngine(folder,make).run(spec())
            assertEquals(72,story.getInt("scene_count")); assertTrue(FlowProductionPack.issues(story).isEmpty())
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("cache only") }).run(spec()).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun groqResumesLegacySixSceneCheckpointsUsingTwoSceneRequests() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"groq-resume-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var calls=0
            assertTrue(runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                calls++; if(calls==4) error("offline")
                if(prompt.contains("Plan a complete story")) outline() else batch(prompt)
            }).run(spec()) }.isFailure)
            val saved=File(folder,"EP01_01.json").readBytes()
            var resumed=0
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                resumed++; val range=Regex("Write exactly scenes ([0-9]+) to ([0-9]+)").find(prompt)!!
                assertEquals(1,range.groupValues[2].toInt()-range.groupValues[1].toInt())
                batch(prompt)
            }).run(spec().put("provider","groq"))
            assertEquals(30,resumed); assertEquals(72,story.getInt("scene_count"))
            assertArrayEquals(saved,File(folder,"EP01_01.json").readBytes())
            assertTrue(FlowProductionPack.issues(story).isEmpty())
            assertEquals(99,GeminiStoryEngine.checkpointPercent(folder))
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must use cache") }).run(spec().put("provider","groq")).toString())
        } finally { folder.deleteRecursively() }
    }
    @Test fun keyIsEncryptedOutsideBackupsAndCanBeDeleted() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        // Preserve any settings on a developer device; CI starts with none.
        val file=File(context.noBackupFilesDir,"gemini/settings.json"); val old=file.takeIf { it.exists() }?.readBytes()
        val settings=GeminiSettings(context); val fake="test-only-not-a-real-key-1234567890"
        try {
            settings.save(fake,GeminiSettings.DEFAULT_MODEL)
            assertTrue(settings.hasKey()); assertEquals(fake,settings.key()); assertEquals(GeminiSettings.DEFAULT_MODEL,settings.model())
            assertFalse(file.readText().contains(fake)); assertFalse(file.canonicalPath.startsWith(context.filesDir.canonicalPath+"/"))
            settings.clear(); assertFalse(settings.hasKey())
        } finally { if(old!=null) { file.parentFile!!.mkdirs(); file.writeBytes(old) } else settings.clear() }
    }
    @Test fun legacyRecoverySceneSevenRejectsConflictingBackupsAndPreservesCheckpoint() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"legacy-sc7-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val checkpoint=File(folder,"EP01_06.json")
            val accepted=batch("Write exactly scenes 6 to 6 for EP 1")
            GeminiStoryFiles.write(checkpoint,accepted)
            val before=checkpoint.readBytes().toList()
            val original=batch("Write exactly scenes 7 to 7 for EP 1")
            val row=original.getJSONArray("scenes").getJSONObject(0)
            GeminiStoryFiles.write(File(folder,"EP01_07.json.pending.json.recovery-first"),original)
            val restored=GeminiStoryEngine.legacyRecoveryScene(folder,1,7)
            assertEquals(row.toString(),restored.toString())
            val changed=JSONObject(row.toString()).put("dialogue","เปลี่ยนบทเดิม")
            assertFalse(SceneRepairGuard.preservesStory(row,changed))
            GeminiStoryFiles.write(File(folder,"EP01_07.json.pending.json.recovery-second"),JSONObject().put("scenes",JSONArray().put(changed)))
            assertTrue(GeminiStoryEngine.legacyRecoveryScene(folder,1,7)==null)
            assertEquals(before,checkpoint.readBytes().toList())
        } finally { folder.deleteRecursively() }
    }
    @Test fun recoveryGuardRejectsChangedIdentityEventsAndDialogueEvenWithSameSceneNumber() {
        val original=JSONObject().put("scene",7).put("action","เปิดประตู").put("dialogue","กลับมาแล้ว")
            .put("speaker","นายเปีย").put("narration","").put("characters",JSONArray().put(JSONObject()
                .put("name","นายเปีย").put("master","PIA_MASTER.png").put("library_id","CHAR_170")
                .put("character_id","persisted-id").put("outfit","blue")))
        assertTrue(SceneRepairGuard.preservesStory(original,JSONObject(original.toString())))
        for ((key,value) in listOf("action" to "เดินออกไป","dialogue" to "ลาก่อน","speaker" to "คนอื่น")) {
            assertFalse(SceneRepairGuard.preservesStory(original,JSONObject(original.toString()).put(key,value)))
        }
        for (key in listOf("library_id","character_id","master","name","outfit")) {
            val changed=JSONObject(original.toString())
            changed.getJSONArray("characters").getJSONObject(0).put(key,"different")
            assertFalse(SceneRepairGuard.preservesStory(original,changed))
        }
    }

    @Test fun sceneSevenRecoveryResumesEngineWithoutRewritingSixAcceptedScenes() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"resume-sc7-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val selected=ClipPlan.apply(spec().put("episodes",1).put("provider","groq"),"short",60)
            assertEquals(8,ClipPlan.count(selected))
            GeminiStoryFiles.write(File(folder,"outline.json"),outline().apply { put("episodes",JSONArray().put(getJSONArray("episodes").getJSONObject(0))) })
            GeminiStoryFiles.write(File(folder,"batch_recovery.json"),JSONObject().put("single_scene",true))
            val accepted=(1..6).associateWith { n ->
                File(folder,"EP01_%02d.json".format(n)).apply {
                    GeminiStoryFiles.write(this,batch("Write exactly scenes $n to $n for EP 1"))
                }.readBytes()
            }
            val pending=File(folder,"EP01_07.json.pending.json")
            val original=batch("Write exactly scenes 7 to 7 for EP 1")
            GeminiStoryFiles.write(pending,original)
            GeminiStoryEngine.prepareSceneRegeneration(folder,pending,1,7)
            val requests=mutableListOf<String>()
            val story=GeminiStoryEngine(folder,{ prompt,_ ->
                requests.add(prompt)
                batch(prompt)
            }).run(selected)
            assertEquals(8,story.getInt("scene_count"))
            assertEquals(2,requests.size)
            assertTrue(requests.first().contains("Write exactly scenes 7 to 7"))
            for ((n,bytes) in accepted) assertArrayEquals(bytes,File(folder,"EP01_%02d.json".format(n)).readBytes())
            assertTrue(SceneRepairGuard.preservesStory(original.getJSONArray("scenes").getJSONObject(0),
                GeminiStoryFiles.read(File(folder,"EP01_07.json")).getJSONArray("scenes").getJSONObject(0)))
            assertEquals(story.toString(),GeminiStoryEngine(folder,{ _,_ -> error("must reuse checkpoints") }).run(selected).toString())
        } finally { folder.deleteRecursively() }
    }

    @Test fun enginePresenterCastingPersistsOwnerInAllCastingModes() {
        for (mode in listOf("kotlin","ai","ai_kotlin")) for ((category,alias) in listOf("ละครสั้นสะท้อนสังคม" to "Pia",ChannelCatalog.piaStand.label to "Piaros")) {
            val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"presenter-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val folder=File(root,"gemini_job").apply { mkdirs() }
                val source=File(root,"master_candidates/presenter.master").apply { parentFile!!.mkdirs(); writeText("fixture owner") }
                val id="CHAR_101"
                val catalog=JSONArray().put(JSONObject().put("id",id).put("file",source.name)
                    .put("sha256",MasterLibrary.digest(source.readBytes())).put("display_name","นายเปีย บ้านคลองขุด"))
                val proposal=JSONObject().put("story_concept","ซองบนโต๊ะ").put("cast",JSONArray().put(JSONObject()
                    .put("library_id",id).put("name","นายเปีย บ้านคลองขุด").put("role","presenter")))
                val selected=ClipPlan.apply(spec().put("episodes",1).put("channel","นายเปีย บ้านคลองขุด")
                    .put("category",category).put("auto_cast",true).put("master_catalog",catalog)
                    .put("presenter_library_id",id).put("required_cast_ids",JSONArray().put(id))
                    .put("casting_mode",mode).put("confirmed_kotlin_cast",proposal),"short",30)
                val stop=IllegalStateException("stop at outline boundary")
                var castingCalls=0
                val failure=runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                    if(prompt.startsWith("Plan the concept and cast")) { castingCalls++; JSONObject(proposal.toString()) }
                    else {
                        val plan=GeminiStoryFiles.read(File(folder,"kotlin_production_plan.json"))
                        assertEquals(1,plan.getInt("episode_count"))
                        assertEquals(plan.getInt("scene_count"),plan.getJSONArray("episodes").getJSONObject(0).getJSONArray("beats").length())
                        assertTrue(File(folder,"character_identities.json").isFile)
                        assertTrue(prompt.contains("Kotlin owns episode and scene structure"))
                        assertTrue("Creative outline exceeds observed 37148-byte prompt",prompt.toByteArray(Charsets.UTF_8).size < 37148)
                        assertFalse(prompt.contains("THREE-VIEW MASTER"))
                        assertFalse(prompt.contains("AUDIO FIELDS:"))
                        throw stop
                    }
                }).run(selected) }.exceptionOrNull()
                assertSame(stop,failure)
                assertEquals("Validated local cast must not invoke casting API in "+mode,0,castingCalls)
                assertEquals(id,GeminiStoryFiles.read(File(folder,"casting.json")).getJSONArray("cast").getJSONObject(0).getString("library_id"))
                val saved=GeminiStoryFiles.read(File(folder,"spec.json")).getJSONArray("supporting_characters").getJSONObject(0)
                assertEquals(alias,saved.getString("english_name"))
                assertEquals(id,saved.getString("library_id"))
                val registry=GeminiStoryFiles.read(File(folder,"character_identities.json")).getJSONArray("entries")
                assertEquals(id,registry.getJSONObject(0).getString("library_id"))
                assertArrayEquals(source.readBytes(),File(root,"original_masters/support_00000065.master").readBytes())
                val before=registry.toString()
                assertSame(stop,runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                    if(prompt.startsWith("Plan the concept and cast")) { castingCalls++; error("must not recast confirmed MASTER on resume") }
                    throw stop
                }).run(selected) }.exceptionOrNull())
                assertEquals(0,castingCalls)
                // Simulate process restart: reload the persisted spec, not the in-memory object.
                val restored = GeminiStoryFiles.read(File(folder,"spec.json"))
                val castBytes = File(folder,"casting.json").readBytes()
                val checkpointFiles = listOf("kotlin_production_plan.json","character_identities.json","casting.json")
                    .associateWith { File(folder,it).readBytes() }
                val restoredMaster = File(root,"original_masters/support_00000065.master")
                val masterDigest = MasterLibrary.digest(restoredMaster.readBytes())
                var providerCalls = 0
                var creativeCalls = 0
                assertSame(stop,runCatching { GeminiStoryEngine(folder,{ prompt,_ ->
                    providerCalls++
                    if(prompt.startsWith("Plan the concept and cast")) {
                        castingCalls++
                        error("must not recast persisted MASTER after process restart")
                    }
                    creativeCalls++
                    throw stop
                }).run(restored) }.exceptionOrNull())
                assertEquals("Casting API calls after persisted resume in $mode",0,castingCalls)
                assertEquals("Only the first creative request is allowed",1,providerCalls)
                assertEquals(1,creativeCalls)
                assertEquals(mode,restored.getString("casting_mode"))
                val persistedAfterResume = GeminiStoryFiles.read(File(folder,"spec.json"))
                assertEquals(mode,persistedAfterResume.getString("casting_mode"))
                assertEquals(id,persistedAfterResume.getJSONArray("required_cast_ids").getString(0))
                assertEquals(id,persistedAfterResume.getJSONArray("supporting_characters").getJSONObject(0).getString("library_id"))
                checkpointFiles.forEach { (name, bytes) ->
                    assertArrayEquals("Checkpoint changed during resume: $name",bytes,File(folder,name).readBytes())
                }
                assertEquals(masterDigest,MasterLibrary.digest(restoredMaster.readBytes()))
                assertArrayEquals(castBytes,File(folder,"casting.json").readBytes())
                assertArrayEquals(source.readBytes(),File(root,"original_masters/support_00000065.master").readBytes())
                assertEquals(mode,selected.getString("casting_mode"))
                assertEquals(before,GeminiStoryFiles.read(File(folder,"character_identities.json")).getJSONArray("entries").toString())
            } finally { root.deleteRecursively() }
        }
    }
}
