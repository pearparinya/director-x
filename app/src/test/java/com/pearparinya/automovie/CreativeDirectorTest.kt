package com.pearparinya.automovie

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CancellationException

/** Synthetic provider responses exercising real orchestration, never live model evidence. */
class CreativeDirectorTest {
    private val dir=Files.createTempDirectory("creative").toFile()
    private val schema=CreativeContract.strings("text")
    private val line="วันนี้ขอเป็นคนฟังบ้าง"
    private fun text()=JSONObject().put("text",line)
    private fun review(block:Boolean=false,quote:String=line)=JSONObject().put("blocking",block)
        .put("reason","เทียบเป้าหมายที่เปิดไว้กับการตัดสินใจท้ายเรื่อง")
        .put("memory","ลูกยอมวางงานลงเพื่อนั่งฟังพ่อที่ระเบียง")
        .put("dependencies","ฉากแรกและฉากสุดท้าย").put("suggestion","").put("evidence",quote)
    private class Fake(val answer:(Int,String)->JSONObject):CreativeTransport {
        val sent=mutableListOf<String>()
        val cooldown=mutableMapOf<String,Long>()
        var names=listOf("a","b","c")
        override fun routes()=names.map { CreativeTransport.Route(it,it,0,cooldown[it] ?: 0L) }
        override fun request(route:CreativeTransport.Route,prompt:String,schema:JSONObject):JSONObject {
            sent.add(route.provider)
            return answer(sent.size,prompt)
        }
        override fun pause(provider:String,millis:Long) { cooldown[provider]=millis }
    }
    private fun engine(fake:Fake)=CreativeDirector(dir,fake,{false},{},{ spent ->
        fake.cooldown.replaceAll { _,delay -> maxOf(0L,delay-spent) }
    })
    @Test fun creativeProgressLabelsCoverDraftReviewRepairAndCooldown() {
        val route="Groq / model"
        assertEquals("สร้างร่างงาน\nAPI: $route • ครั้ง 1/3\nเวลาที่ใช้ 7 วินาที",
            CreativeProgress.label("short-job • write0 • $route • 1/3",7))
        assertTrue(CreativeProgress.label("short-job • review0 • $route • 1/3",9).startsWith("ตรวจคุณภาพโดย AI อิสระ"))
        for(round in 1..2) {
            val label=CreativeProgress.label("short-job • write$round • $route • 2/3",15)
            assertTrue(label.contains("ซ่อมร่างงาน รอบ $round/2"))
            assertTrue(label.contains("ครั้ง 2/3"))
            assertFalse(label.contains("short-job"))
        }
        assertEquals("พักตามโควตา 30 วินาที • บันทึกแล้ว\nเวลาที่ใช้ 20 วินาที",
            CreativeProgress.label("พักตามโควตา 30 วินาที • บันทึกแล้ว",20))
    }
    @Test fun liveProgressClockAdvancesWithoutChangingApiStatus() {
        val raw="short-job • review0 • openrouter / free • 1/3"
        val first=CreativeProgress.liveLabel(raw,110,5,"19:13:00","19:14:50")
        val next=CreativeProgress.liveLabel(raw,111,6,"19:13:00","19:14:51")
        assertTrue(first.contains("เวลารวม: 00:01:50"))
        assertTrue(next.contains("เวลารวม: 00:01:51"))
        assertTrue(next.contains("เวลาขั้นตอนนี้: 00:00:06"))
        assertTrue(next.contains("เวลาปัจจุบัน: 19:14:51"))
        assertTrue(next.contains("เริ่มงาน: 19:13:00"))
        assertTrue(next.contains("openrouter / free • ครั้ง 1/3"))
    }
    @Test fun reviewSchemaFailureReportsExactFieldAndKeepsBudgetAcrossResume() {
        for(field in listOf("blocking","reason","evidence","memory","dependencies","suggestion")) {
            val invalid=review().apply { remove(field) }
            val failure=runCatching { CreativeContract.validateReview(invalid,text()) }.exceptionOrNull()
            assertTrue(field,failure?.message.orEmpty().contains(field))
        }
        val api=Fake { n,_-> if(n==1) text() else review().apply { remove("dependencies") } }
        repeat(2) {
            val failure=runCatching { engine(api).create("short","review schema",schema) {} }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("REVIEW_SCHEMA"))
            assertTrue(failure?.message.orEmpty().contains("dependencies"))
        }
        assertEquals(4,api.sent.size)
    }
    @Test fun review1BlankDependenciesExhaustionOpensExactDraftWithoutMoreRequests() {
        val revised="เรื่องใหม่ที่ยังรอตรวจ"
        val responses=Fake { n,prompt -> when(n) {
            1 -> text()
            2 -> review(true)
            3 -> JSONObject().put("text",revised)
            else -> {
                if(n>4) assertTrue(prompt.contains("คำตอบตรวจครั้งก่อนผิดรูปแบบ") && prompt.contains("dependencies"))
                review(false,revised).put("dependencies"," ")
            }
        } }
        val first=runCatching { engine(responses).create("post","phone review1",schema) {} }.exceptionOrNull()
        assertTrue(first is CreativeBudgetExhausted)
        assertEquals("review1",(first as CreativeBudgetExhausted).step)
        assertEquals(6,responses.sent.size)
        val journal=dir.listFiles()!!.single { it.name.startsWith("post-") && it.name.endsWith(".json") }
        val original=journal.readText()
        val recovery=CreativeBudgetRecovery.preview(dir)!!
        assertEquals("review1",recovery.step)
        assertTrue(recovery.validatedDraft)
        assertEquals(revised,recovery.draft!!.getString("text"))
        assertTrue(recovery.description.contains("dependencies"))
        assertTrue(runCatching { engine(responses).create("post","phone review1",schema) {} }.exceptionOrNull() is CreativeBudgetExhausted)
        assertEquals(6,responses.sent.size)
        assertEquals(original,journal.readText())
        // Old installed journal did not save the validated snapshot; allow private raw view only.
        val legacy=JSONObject(original).apply { remove("review1_recovery_draft") }
        journal.writeText(legacy.toString())
        val old=CreativeBudgetRecovery.preview(dir)!!
        assertFalse(old.validatedDraft)
        assertEquals(revised,old.draft!!.getString("text"))
        assertEquals(legacy.toString(),journal.readText())
    }
    @Test fun reviewerSchemaRetryCompletesWithinOriginalBudget() {
        val responses=Fake { n,prompt -> when(n) {
            1 -> text()
            2 -> review().put("dependencies","")
            else -> {
                assertTrue(prompt.contains("คำตอบตรวจครั้งก่อนผิดรูปแบบ") && prompt.contains("dependencies"))
                review()
            }
        } }
        assertEquals(line,engine(responses).create("post","retry existing allowance",schema) {}.getString("text"))
        assertEquals(3,responses.sent.size)
        assertNull(CreativeBudgetRecovery.preview(dir))
    }
    @Test fun legacyFailedIndexOpensSpentStepInsteadOfResume() {
        val root=dir
        val identity="post/topic/0/hash"
        val id=java.util.UUID.randomUUID().toString()
        val parent=java.io.File(root,CreativeMode.digest(identity)).apply { mkdirs() }
        java.io.File(parent,"pending.json").writeText(JSONObject().put("id",id).toString())
        val folder=java.io.File(parent,id).apply { mkdirs() }
        val journal=java.io.File(folder,"post-"+CreativeMode.digest("fixture")+".json")
        journal.writeText(JSONObject().put("review1_calls",3).put("write1",JSONObject().put("data",text()))
            .put("review1_last_error",JSONObject().put("kind","REVIEW_SCHEMA").put("reason","dependencies")).toString())
        val index=CreativeJobIndex(root)
        index.record(identity,"failed",id,6,false)
        val row=index.rows().single()
        assertEquals("budget_exhausted",row.getString("state"))
        assertEquals(id,row.getString("jobId"))
        assertEquals(6,row.getInt("posts"))
        assertTrue(CreativeJobIndex.label(row,false).contains("ไม่ส่ง API เพิ่ม"))
        assertFalse(CreativeBudgetRecovery.forIdentity(root,identity)!!.validatedDraft)
    }
    @Test fun defaultAndSavedModes() {
        assertEquals(CreativeMode.API,CreativeMode.selected(null))
        assertFalse(CreativeMode.api(JSONObject()))
        assertEquals(CreativeMode.HYBRID,CreativeMode.selected(CreativeMode.HYBRID))
        assertEquals(CreativeMode.OFFLINE,CreativeMode.selected(CreativeMode.OFFLINE))
    }
    @Test fun rejectSelfReview() {
        val api=Fake { _,_-> text() }.apply { names=listOf("a") }
        assertTrue(runCatching { engine(api).create("scene","ไทย",schema) {} }.isFailure)
        assertTrue(api.sent.isEmpty())
    }
    @Test fun rejectUngroundedPraise() {
        val api=Fake { n,_-> if(n==1) text() else review(false,"ไม่มีข้อความนี้") }
        repeat(2) { assertTrue(runCatching { engine(api).create("scene","ไทย",schema) {} }.isFailure) }
        assertEquals(4,api.sent.size)
    }
    @Test fun processRestartAfterWriter() {
        var pause=false
        val api=Fake { n,_-> if(n==1) { pause=true; text() } else review() }
        val first=CreativeDirector(dir,api,{pause},{})
        assertTrue(runCatching { first.create("scene","ไทย",schema) {} }.exceptionOrNull() is CancellationException)
        repeat(2) { assertEquals(line,engine(api).create("scene","ไทย",schema) {}.getString("text")) }
        assertEquals(listOf("a","b"),api.sent)
    }
    @Test fun rotateAndObserveRetryAfter() {
        val api=Fake { n,_-> when(n) { 1 -> throw StoryHttpFailure(429,"55","limit")
            2 -> throw StoryHttpFailure(503,"30","busy")
            3 -> text()
            else -> review() } }
        engine(api).create("scene","ไทย",schema) {}
        assertEquals(listOf("a","b","c","b"),api.sent)
        assertEquals(25000L,api.cooldown["a"])
        assertEquals(60000L,CreativeContract.retryMillis("Thu, 01 Jan 1970 00:01:00 GMT",0))
    }
    @Test fun retryAfterRoundsUpFractionAndKeepsLongWait() {
        assertEquals(2000L,CreativeContract.retryMillis("1.2",0))
        assertEquals(900000L,CreativeContract.retryMillis("900",0))
        assertEquals(60000L,CreativeContract.retryMillis("invalid",0))
    }
    @Test fun longPauseDoesNotSpendBudget() {
        val api=Fake { n,_-> if(n==1) text() else review() }
        api.names.forEach { api.pause(it,300000L) }
        assertTrue(runCatching { engine(api).create("scene","ไทย",schema) {} }.exceptionOrNull() is CreativePause)
        assertTrue(api.sent.isEmpty())
        api.cooldown.clear()
        engine(api).create("scene","ไทย",schema) {}
        assertEquals(2,api.sent.size)
    }
    @Test fun timeoutBoundSurvivesRestart() {
        val api=Fake { _,_-> throw java.net.SocketTimeoutException() }
        repeat(2) { assertTrue(runCatching { engine(api).create("scene","ไทย",schema) {} }.isFailure) }
        assertEquals(3,api.sent.size)
    }
    @Test fun linkedRepairAndRejection() {
        val api=Fake { n,prompt ->
            if(n==5) assertTrue(prompt.contains("เปลี่ยนวิธีแก้"))
            if(n%2==1) text() else review(true)
        }
        assertTrue(runCatching { engine(api).create("scene","ไทย",schema) {} }.isFailure)
        assertEquals(6,api.sent.size)
    }
    @Test fun rejectedQualityReportsPersistAcrossResumeWithoutExtraRequests() {
        val api=Fake { n,_-> if(n%2==1) text() else review(true).put("reason","ฉากจบไม่ตอบเป้าหมาย") }
        repeat(2) {
            val failure=runCatching { engine(api).create("short","ชีวิตประจำวัน",schema) {} }.exceptionOrNull()
            assertTrue(failure is CreativeRejected)
            val report=(failure as CreativeRejected).diagnostic
            assertEquals("STORY_QUALITY",report.getString("kind"))
            assertEquals("short",report.getString("stage"))
            assertEquals(2,report.getInt("round"))
            assertEquals("ฉากจบไม่ตอบเป้าหมาย",report.getString("reason"))
            assertEquals(line,report.getString("evidence"))
            assertTrue(failure.message.orEmpty().contains("ฉากจบไม่ตอบเป้าหมาย"))
            val journal=JSONObject(dir.listFiles()!!.single { it.extension=="json" }.readText())
            for(round in 0..2) assertEquals("STORY_QUALITY",journal.getJSONObject("failure$round").getString("kind"))
        }
        assertEquals(6,api.sent.size)
    }
    @Test fun resumedSeoTargetReusesAcceptedReviewerWithoutNewRequests() {
        val story=JSONObject().put(CreativeMode.KEY,CreativeMode.API).put("title","เรื่องเดิม")
            .put("episodes",JSONArray().put(JSONObject().put("id","ep-1")))
        val field=SocialPostText.Field.FACEBOOK
        val key=CreativeRecoveryRoute.seoKey("/project/a",story,0,field)
        val context=CreativeSocial.seoContext(story,0)
        val old="ข้อความเดิม"
        val identity=CreativeRecoveryRoute.seoIdentity(key,context,old)
        val api=Fake { n,_-> if(n==1) text() else review() }
        assertEquals(line,CreativeSocial.seo(engine(api),context,field,old))
        val target=CreativeRecoveryRoute.seo(identity,"/project/a",story) { old }!!
        assertEquals(line,CreativeSocial.seo(engine(api),CreativeSocial.seoContext(story,target.index),target.field,old))
        assertEquals(2,api.sent.size)
    }

    @Test fun exhaustedNonShortStagesDoNotReplayValidationOrCallApi() {
        for(stage in listOf("seo","cast","post","plan","scene")) {
            val api=Fake { _,_-> JSONObject() }
            var validations=0
            repeat(2) {
                val failure=runCatching { engine(api).create(stage,"exhausted $stage",schema) {
                    validations++
                    require(it.has("text")) { "ขาด text" }
                } }.exceptionOrNull()
                assertTrue(failure is CreativeRejected)
                assertEquals(stage,(failure as CreativeRejected).diagnostic.getString("stage"))
            }
            assertEquals(3,validations)
            assertEquals(3,api.sent.size)
        }
    }
    @Test fun rejectedSchemaReportsWithoutIndependentReview() {
        val api=Fake { _,_-> JSONObject() }
        val failure=runCatching { engine(api).create("short","ชีวิตประจำวัน",schema) {
            require(it.has("text")) { "ขาด text" }
        } }.exceptionOrNull()
        assertTrue(failure is CreativeRejected)
        val report=(failure as CreativeRejected).diagnostic
        assertEquals("SCHEMA",report.getString("kind"))
        assertEquals("ขาด text",report.getString("reason"))
        assertEquals(3,api.sent.size)
    }
    @Test fun technicalRepairBeforeReview() {
        val api=Fake { n,_-> when(n) { 1 -> JSONObject(); 2 -> text(); else -> review() } }
        engine(api).create("scene","ไทย",schema) { require(it.has("text")) }
        assertEquals(3,api.sent.size)
    }
    private fun scene()=JSONObject("""{"title":"คุยกันก่อน","cast":"PIA","caption":"เวลาที่ให้กัน","scenes":[
        {"scene":1,"duration_seconds":8,"action":"นายเปียปิดจอ หันไปฟังพ่อ","start_state":"จอสว่างบนโต๊ะ","end_state":"จอดับ นายเปียนั่งข้างพ่อ",
        "prop_state":"จอบนโต๊ะเปลี่ยนจากเปิดเป็นปิด","image_prompt":"FACE-ONLY MASTER PIA at a lit screen","flow_prompt":"exactly 8 seconds PIA turns off the screen",
        "audio_timeline":[{"start":2,"end":6,"speaker":"PIA","type":"dialogue","text":"$line","level":"normal","lipSync":true}]}]}""")
    private fun audio(value:JSONObject)=value.getJSONArray("scenes").getJSONObject(0)
        .getJSONArray("audio_timeline").getJSONObject(0)
    @Test fun publicTitleRepairKeepsCastScenesAndCheckpointBudget() {
        val original=scene().put("title","เปียกับไก่ชิงชาม")
        val offered=scene().put("title","ยังไม่ทันได้กินเลย").put("cast","OTHER")
        offered.getJSONArray("scenes").getJSONObject(0).put("action","เปลี่ยนฉากโดยไม่จำเป็น")
        val api=Fake { n,prompt -> when(n) {
            1 -> original
            2 -> {
                assertTrue(prompt.contains("แก้เฉพาะ title"))
                offered
            }
            else -> review()
        } }
        repeat(2) {
            val accepted=engine(api).create("short","public title",schema) { CreativeSocial.validateShort(it,8) }
            assertEquals("ยังไม่ทันได้กินเลย",accepted.getString("title"))
            assertEquals(original.getString("cast"),accepted.getString("cast"))
            assertEquals(original.getString("caption"),accepted.getString("caption"))
            assertEquals(original.getJSONArray("scenes").toString(),accepted.getJSONArray("scenes").toString())
        }
        assertEquals(3,api.sent.size)
    }
    @Test fun missingBlankAndWrongTypeAudioTextRepairsOnlyTheIdentifiedField() {
        for((index,invalid) in listOf(null,"  ",42).withIndex()) {
            val good=scene()
            val broken=scene()
            if(invalid==null) audio(broken).remove("text") else audio(broken).put("text",invalid)
            val problem=runCatching { CreativeSocial.validateShort(broken,8) }.exceptionOrNull()
            assertTrue(problem is CreativeSocial.AudioTextFailure)
            assertTrue(problem!!.message.orEmpty().contains("scenes[0].audio_timeline[0].text"))
            assertTrue(problem.message.orEmpty().contains("ฉาก 1 เสียงรายการที่ 1"))
            val offered=scene().put("caption","เปลี่ยนข้อความที่ผ่านแล้ว").put("cast","คนอื่น")
            val api=Fake { n,prompt -> when(n) {
                1 -> broken
                2 -> {
                    assertTrue(prompt.contains("ซ่อมเฉพาะข้อความเสียง"))
                    assertTrue(prompt.contains("scenes[0].audio_timeline[0].text"))
                    offered
                }
                else -> {
                    assertFalse(prompt.contains("เปลี่ยนข้อความที่ผ่านแล้ว"))
                    review()
                }
            } }
            repeat(2) {
                val accepted=engine(api).create("short","audio repair $index",schema) { CreativeSocial.validateShort(it,8) }
                assertEquals(good.getString("caption"),accepted.getString("caption"))
                assertEquals(good.getString("cast"),accepted.getString("cast"))
                assertEquals(line,audio(accepted).getString("text"))
                assertEquals(good.getJSONArray("scenes").getJSONObject(0).getString("action"),
                    accepted.getJSONArray("scenes").getJSONObject(0).getString("action"))
            }
            assertEquals(3,api.sent.size)
            assertNotEquals(api.sent[1],api.sent[2])
        }
    }
    @Test fun audioRepairRefusesDifferentEventAndExhaustedDraftDoesNotReplayValidation() {
        val broken=scene().also { audio(it).remove("text") }
        val wrong=scene().also { audio(it).put("speaker","SUPPORT") }
        var validations=0
        val api=Fake { n,_ -> if(n==1) broken else wrong }
        repeat(2) {
            val failure=runCatching { engine(api).create("short","unrepairable audio",schema) {
                validations++
                CreativeSocial.validateShort(it,8)
            } }.exceptionOrNull()
            assertTrue(failure is CreativeRejected)
            assertTrue(failure!!.message.orEmpty().contains("audio_timeline[0].text"))
        }
        assertEquals(3,validations)
        assertEquals(3,api.sent.size)
    }
    @Test fun authenticationFailureNeverRetriesSameProviderWithinCreativeJob() {
        val api=Fake { n,_ -> when(n) {
            1 -> throw StoryHttpFailure(401,null,"unauthorized")
            2 -> text()
            3 -> review()
            else -> error("unexpected API call")
        } }
        assertEquals(line,engine(api).create("short","authentication fallback",schema) {}.getString("text"))
        assertEquals(listOf("a","b","c"),api.sent)
        assertFalse(api.cooldown.containsKey("a"))
    }
    @Test fun shortSpeechScheduleRepairsDurationWithoutChangingDialogueOrCaption() {
        val broken=scene().also { audio(it).put("end",2.1) }
        val original=broken.toString()
        val failure=runCatching { CreativeSocial.validateShort(broken,8) }.exceptionOrNull()
        assertTrue(failure is CreativeSocial.AudioTimelineFailure)
        assertTrue(failure!!.message.orEmpty().contains("scenes[0].audio_timeline[0].end"))
        val api=Fake { n,_-> if(n==1) broken else review() }
        val accepted=engine(api).create("short","local duration",schema) { CreativeSocial.validateShort(it,8) }
        assertEquals(2,api.sent.size)
        assertEquals(original,broken.toString())
        assertEquals(line,audio(accepted).getString("text"))
        assertEquals(broken.getString("caption"),accepted.getString("caption"))
        assertTrue(audio(accepted).getDouble("end")>2.1)
        CreativeSocial.validateShort(accepted,8)
        assertEquals(accepted.toString(),engine(api).create("short","local duration",schema) { CreativeSocial.validateShort(it,8) }.toString())
        assertEquals(2,api.sent.size)
    }

    @Test fun windowedRepairFitsLateSixthAudioEventWithoutMovingAnchors() {
        val events=JSONArray()
        repeat(5) { index ->
            events.put(JSONObject().put("start",index.toDouble()).put("end",index+1.0)
                .put("type","effect").put("speaker","").put("text","เสียงประกอบ").put("level","low").put("lipSync",false))
        }
        val spoken="ก".repeat(27)
        events.put(JSONObject(audio(scene()).toString()).put("start",7.0).put("end",8.0).put("text",spoken))
        val original=events.toString()
        assertEquals(2.45,ShortAudioDirector.speechSeconds(spoken),0.00001)
        assertSame(events,ShortAudioDirector.scheduleSpeech(events))
        val repaired=ShortAudioDirector.scheduleSpeechWindowed(events)
        assertNotSame(events,repaired)
        ShortAudioDirector.validate(repaired)
        assertEquals(5.55,repaired.getJSONObject(5).getDouble("start"),0.00001)
        assertEquals(8.0,repaired.getJSONObject(5).getDouble("end"),0.00001)
        assertEquals(spoken,repaired.getJSONObject(5).getString("text"))
        repeat(5) { assertEquals(events.getJSONObject(it).toString(),repaired.getJSONObject(it).toString()) }
        assertEquals(original,events.toString())
        events.getJSONObject(4).put("end",6.0)
        assertSame(events,ShortAudioDirector.scheduleSpeechWindowed(events))
    }

    @Test fun newShortJournalRepairsLateSpeechBeforeIndependentReview() {
        val broken=scene().also { audio(it).put("start",7.0).put("end",8.0).put("text","ก".repeat(27)) }
        val api=Fake { n,_-> if(n==1) broken else review(false,"เวลาที่ให้กัน") }
        val result=engine(api).create("short","late speech test",schema) { CreativeSocial.validateShort(it,8) }
        assertEquals(5.55,audio(result).getDouble("start"),0.00001)
        assertEquals(8.0,audio(result).getDouble("end"),0.00001)
        assertEquals("ก".repeat(27),audio(result).getString("text"))
        assertEquals(2,api.sent.size)
        assertNotEquals(api.sent[0],api.sent[1])
    }

    @Test fun exhaustedLegacyAudioPreviewDoesNotModifyJournalOrGrantRequestBudget() {
        val candidate=scene().also { audio(it).put("start",7.0).put("end",8.0).put("text","ก".repeat(27)) }
        val job=JSONObject().put("audio_schedule_v1",true)
        repeat(3) { round ->
            job.put("write$round",JSONObject().put("data",candidate))
            job.put("failure$round",JSONObject().put("kind","SCHEMA").put("audio_timing_scene",0))
        }
        val file=java.io.File(dir,"short-legacy.json")
        file.writeText(job.toString())
        val original=file.readText()
        val preview=CreativeShortRecovery.preview(dir,8)!!
        assertTrue(preview.changed)
        assertNull(preview.issue)
        assertEquals(5.55,audio(preview.draft).getDouble("start"),0.00001)
        assertEquals(original,file.readText())
    }

    @Test fun exhaustedPublicMetadataReplayAndManualRepairPreserveOriginalScenes() {
        val first=scene().put("title","เปียกับไก่ชิงชาม")
        val offered=scene().put("title","นายเปียกับไก่").put("cast","OTHER").put("caption","ต้องไม่ใช้")
        offered.getJSONArray("scenes").getJSONObject(0).put("action","do not use")
        val job=JSONObject().put("public_identity_v1",true)
        repeat(3) { round ->
            job.put("write$round",JSONObject().put("data",if(round==0) first else offered))
            job.put("failure$round",JSONObject().put("kind","SCHEMA").put("public_fields",JSONArray(listOf("title"))))
        }
        val file=java.io.File(dir,"short-public.json")
        file.writeText(job.toString())
        val source=file.readText()
        val preview=CreativeShortRecovery.preview(dir,8)!!
        assertNotNull(preview.issue)
        assertEquals(first.getString("cast"),preview.draft.getString("cast"))
        assertEquals(first.getString("caption"),preview.draft.getString("caption"))
        assertEquals(first.getJSONArray("scenes").toString(),preview.draft.getJSONArray("scenes").toString())
        val revised=CreativeShortRecovery.editMetadata(dir,8,"ยังไม่ทันได้กินเลย","มื้อเที่ยงอลเวง")
        assertNull(revised.issue)
        assertEquals("ยังไม่ทันได้กินเลย",CreativeShortRecovery.editable(dir,8)!!.draft.getString("title"))
        assertEquals(first.getJSONArray("scenes").toString(),revised.draft.getJSONArray("scenes").toString())
        assertEquals(source,file.readText())
    }

    @Test fun manualTimingDraftPersistsWithoutChangingOriginalJournalOrSpeech() {
        val candidate=scene().also { audio(it).put("start",7.0).put("end",8.0).put("text","ก".repeat(27)) }
        val job=JSONObject().put("audio_schedule_v1",true)
        repeat(3) { round ->
            job.put("write$round",JSONObject().put("data",candidate))
            job.put("failure$round",JSONObject().put("kind","SCHEMA").put("audio_timing_scene",0))
        }
        val file=java.io.File(dir,"short-legacy.json")
        file.writeText(job.toString())
        val original=file.readText()
        val initial=CreativeShortRecovery.preview(dir,8)!!
        val invalid=CreativeShortRecovery.editTiming(dir,8,0,0,7.0,8.0)
        assertNotNull(invalid.issue)
        val edited=CreativeShortRecovery.editTiming(dir,8,0,0,5.3,8.0)
        assertNull(edited.issue)
        val reopened=CreativeShortRecovery.editable(dir,8)!!
        assertEquals(5.3,audio(reopened.draft).getDouble("start"),0.00001)
        assertEquals("ก".repeat(27),audio(reopened.draft).getString("text"))
        val restored=JSONObject(reopened.draft.toString())
        audio(restored).put("start",audio(initial.draft).getDouble("start"))
        assertEquals(initial.draft.toString(),restored.toString())
        assertEquals(original,file.readText())
        assertTrue(runCatching { CreativeShortRecovery.editTiming(dir,8,0,0,0.0,9.0) }.isFailure)
        assertEquals(5.3,audio(CreativeShortRecovery.editable(dir,8)!!.draft).getDouble("start"),0.00001)
    }

    @Test fun persistedInputAndStrictStagePreventRepeatedRequestsAfterContextChange() {
        val api=Fake { n,_-> if(n==1) text() else review() }
        val first=engine(api).apply { strictStages=true }
        assertEquals("old history",first.stableInput("history") { "old history" })
        first.create("plan","old context",schema) {}
        val reopened=engine(api).apply { strictStages=true }
        assertEquals("old history",reopened.stableInput("history") { "new history" })
        reopened.create("plan","old context",schema) {}
        assertTrue(runCatching { reopened.create("plan","changed context",schema) {} }.isFailure)
        assertEquals(2,api.sent.size)
    }

    @Test fun timelineRepairKeepsCaptionAndRejectsImpossibleLocalTiming() {
        val broken=scene().also { audio(it).put("end",9) }
        val events=broken.getJSONArray("scenes").getJSONObject(0).getJSONArray("audio_timeline")
        assertSame(events,ShortAudioDirector.scheduleSpeech(events))
        val offered=scene().put("caption","ห้ามใช้แคปชั่นที่เปลี่ยน")
        val api=Fake { n,prompt -> when(n) {
            1 -> broken
            2 -> { assertTrue(prompt.contains("ซ่อมเฉพาะเวลาเสียงฉาก 1")); offered }
            else -> review()
        } }
        val accepted=engine(api).create("short","target timing",schema) { CreativeSocial.validateShort(it,8) }
        assertEquals(broken.getString("caption"),accepted.getString("caption"))
        assertEquals(6.0,audio(accepted).getDouble("end"),0.00001)
        assertEquals(3,api.sent.size)
    }

    @Test fun invalidSpeakerAndLipSyncRepairDoesNotRewriteCaption() {
        for((field,bad) in listOf("speaker" to "UNKNOWN","lipSync" to false)) {
            val good=scene()
            val broken=scene().also { audio(it).put(field,bad) }
            val error=runCatching { CreativeSocial.validateShort(broken,8) }.exceptionOrNull()
            assertTrue(error is CreativeSocial.AudioTimelineFailure)
            assertTrue(error!!.message.orEmpty().contains("scenes[0].audio_timeline[0].$field"))
            val offered=scene().put("caption","ไม่อนุญาตให้เปลี่ยนแคปชั่น")
            val api=Fake { n,prompt -> when(n) {
                1 -> broken
                2 -> { assertTrue(prompt.contains("ช่อง $field")); offered }
                else -> review()
            } }
            val accepted=engine(api).create("short","field repair $field",schema) { CreativeSocial.validateShort(it,8) }
            assertEquals(good.toString(),accepted.toString())
            assertEquals(3,api.sent.size)
        }
    }

    @Test fun progressTracksActualCheckpointsAndInvalidationBeforeSave() {
        val track=CreativeProgress.Track(listOf("plan","short"))
        assertEquals(0,track.percent)
        assertFalse(track.observe("plan-job • write0 • groq / model • 1/3"))
        assertEquals(0,track.percent)
        track.observe("plan • checkpoint_validated")
        assertEquals(20,track.percent)
        track.observe("plan • checkpoint_accepted")
        assertEquals(40,track.percent)
        track.observe("short • checkpoint_validated")
        assertEquals(60,track.percent)
        track.observe("short • checkpoint_repair")
        assertEquals(40,track.percent)
        track.observe("short • checkpoint_accepted")
        assertEquals(80,track.percent)
        track.saved()
        assertEquals(100,track.percent)
    }

    @Test fun shortCategoriesAndTiming() {
        ShortStoryIdeas.categories.forEach { topic ->
            val api=Fake { n,prompt ->
                if(n%2==1) assertTrue(prompt.contains(topic))
                when(n) {
                    1 -> JSONObject("""{"idea":"ฟังพ่อ","characters":"นายเปีย","goal":"มีเวลาให้กัน","obstacle":"งาน","events":"ปิดจอ","ending":"นั่งฟังพ่อ"}""")
                    2 -> review(false,"นั่งฟังพ่อ")
                    3 -> scene()
                    else -> review()
                }
            }
            val result=CreativeSocial.short(engine(api),topic,8,"","id")
            assertTrue(result.getJSONArray("scenes").getJSONObject(0).getString("flow_prompt").contains(line))
        }
        val invalid=scene()
        invalid.getJSONArray("scenes").getJSONObject(0).getJSONArray("audio_timeline").getJSONObject(0).put("end",9)
        assertTrue(runCatching { CreativeSocial.validateShort(invalid,8) }.isFailure)
    }
    @Test fun phoneSubjectsAsSyntheticInputsOnly() {
        listOf("กล้วย","มะม่วง","ตะเกียง","ไหใบงาม","ถังน้ำ","ชามข้าว").forEach { topic ->
            val api=Fake { n,_-> if(n==1) text() else review() }
            engine(api).create("phone",CreativeContract.brief(topic),schema) {}
            assertEquals(2,api.sent.size)
        }
    }
    @Test fun rejectMissingOrContradictoryStateAndKeepLastGoodRevision() {
        val good=scene()
        val rows=good.getJSONArray("scenes")
        val next=JSONObject(rows.getJSONObject(0).toString()).put("scene",2)
            .put("start_state",rows.getJSONObject(0).getString("end_state"))
            .put("action","พ่อพับจดหมายส่งให้นายเปีย").put("end_state","จดหมายอยู่ในมือนายเปีย")
            .put("image_prompt","FACE-ONLY MASTER PIA sitting next to his father")
            .put("flow_prompt","exactly 8 seconds his father hands him a letter")
            .put("prop_state","จดหมายย้ายจากมือพ่อไปอยู่ในมือลูก")
        rows.put(next)
        CreativeSocial.validateShort(good,16)
        for(field in listOf("start_state","prop_state","flow_prompt","image_prompt","audio_timeline")) {
            val broken=JSONObject(good.toString())
            broken.getJSONArray("scenes").getJSONObject(1).remove(field)
            assertTrue(runCatching { CreativeSocial.validateShort(broken,16) }.isFailure)
        }
        val broken=JSONObject(good.toString())
        broken.getJSONArray("scenes").getJSONObject(1).put("start_state","นายเปียอยู่ในรถ")
        val api=Fake { n,_ -> when(n) { 1 -> broken; 2 -> good; else -> review() } }
        val accepted=engine(api).create("pair","เรื่องครอบครัว",schema) { CreativeSocial.validateShort(it,16) }
        assertEquals(good.toString(),accepted.toString())
        assertEquals(3,api.sent.size)
        assertEquals(accepted.toString(),engine(api).create("pair","เรื่องครอบครัว",schema) { CreativeSocial.validateShort(it,16) }.toString())
        assertEquals(3,api.sent.size)
    }
    @Test fun missingFlowDurationNormalizedBeforeIndependentReview() {
        val original=scene()
        original.getJSONArray("scenes").getJSONObject(0).put("flow_prompt","PIA turns off the screen")
        val before=original.getJSONArray("scenes").getJSONObject(0).getString("action")
        val api=Fake { n,prompt -> when(n) {
            1 -> original
            else -> {
                assertTrue(prompt.contains("exactly 8 seconds"))
                review()
            }
        } }
        repeat(2) {
            val accepted=engine(api).create("short","normalization",schema) {
                CreativeSocial.normalizeShort(it,8)
                CreativeSocial.validateShort(it,8)
            }
            val row=accepted.getJSONArray("scenes").getJSONObject(0)
            assertEquals(before,row.getString("action"))
            assertEquals("Video duration: exactly 8 seconds.\nPIA turns off the screen",row.getString("flow_prompt"))
        }
        assertEquals(2,api.sent.size)
    }
    @Test fun flowNormalizationSeparatesLocalBeatsFromTotalDuration() {
        val draft=scene()
        val row=draft.getJSONArray("scenes").getJSONObject(0)
        val flow="0-2 seconds: PIA turns off the screen. 2-8 seconds: PIA sits. PIA pauses for 2 seconds."
        row.put("flow_prompt",flow)
        CreativeSocial.normalizeShort(draft,8)
        CreativeSocial.validateShort(draft,8)
        assertEquals("Video duration: exactly 8 seconds.\n"+flow,row.getString("flow_prompt"))
        for(invalid in listOf("0-10 seconds: PIA sits","Video duration: 12 seconds. PIA pauses for 2 seconds.","PIA pauses for 9 seconds")) {
            row.put("flow_prompt",invalid)
            assertTrue(invalid,runCatching { CreativeSocial.normalizeShort(draft,8) }.isFailure)
        }
    }
    private fun ownerFlowFixture():JSONObject=JSONObject("""{
      "title":"เปียต่อสู้ไก่ชิงชาม","caption":"เปียมาขู่ไก่ให้ยอมให้ชามข้าว แต่ไก่กลับทำให้เรื่องพลิกเป็นฮา #ตลกหักมุม #ไทยหมู่บ้าน","cast":"PIA, SUPPORT",
      "scenes":[
        {"scene":1,"action":"PIA เดินเข้ามาใกล้ชามข้าว ทำหน้าดุขู่ไก่ให้หนี","start_state":"PIA: neutral; SUPPORT (ไก่): perched on bowl; ambient: village sounds","end_state":"PIA: surprised; SUPPORT (ไก่): still perched, eyes fixed","image_prompt":"FACE-ONLY MASTER PIA 9:16 portrait, neutral expression, no text","flow_prompt":"0-2s ambient village chatter, 2-4s dialogue PIA \"ไก่! อย่าเข้ามา!\", 4-5s effect chicken cluck, 5-6s ambient rustle of rice, 6-8s laughter crowd giggle","prop_state":"bowl of rice on low table, wooden chair nearby","duration_seconds":8,
        "audio_timeline":[{"type":"ambient","speaker":"","text":"เสียงคนพูดคุยในหมู่บ้านเบาๆ","level":"medium","start":0,"end":2,"lipSync":false},{"type":"dialogue","speaker":"PIA","text":"ไก่! อย่าเข้ามา!","level":"high","start":2,"end":4,"lipSync":true},{"type":"effect","speaker":"","text":"เสียงไก่ร้องแหลม","level":"high","start":4,"end":5,"lipSync":false},{"type":"ambient","speaker":"","text":"เสียงขยี้ข้าวเบา","level":"low","start":5,"end":6,"lipSync":false},{"type":"laughter","speaker":"","text":"หัวเราะของผู้ชม","level":"low","start":6,"end":8,"lipSync":false}]},
        {"scene":2,"action":"PIA พุ่งลงหยิบชาม แต่ไก่พุ่งกลับและครองชามเต็มที่","start_state":"PIA: surprised; SUPPORT (ไก่): still perched, eyes fixed","end_state":"PIA: sitting, eyes wide, resigned; SUPPORT (ไก่): eating rice happily","image_prompt":"FACE-ONLY MASTER PIA 9:16 portrait, shocked expression, no text","flow_prompt":"0-1s effect rustle of rice, 1-3s dialogue PIA \"หยุด!\", 3-5s effect chicken flapping, 5-7s ambient clatter of bowl, 7-8s laughter audience burst","prop_state":"bowl now mostly empty, rice scattered, wooden chair unchanged","duration_seconds":8,
        "audio_timeline":[{"type":"effect","speaker":"","text":"เสียงขยี้ข้าว","level":"medium","start":0,"end":1,"lipSync":false},{"type":"dialogue","speaker":"PIA","text":"หยุด!","level":"high","start":1,"end":3,"lipSync":true},{"type":"effect","speaker":"","text":"เสียงไก่ตีตีน","level":"high","start":3,"end":5,"lipSync":false},{"type":"ambient","speaker":"","text":"เสียงกระแทกชาม","level":"low","start":5,"end":7,"lipSync":false},{"type":"laughter","speaker":"","text":"หัวเราะกึกกักของผู้ชม","level":"low","start":7,"end":8,"lipSync":false}]}
      ]}""")
    @Test fun ownerFlowFixtureNormalizesOnlyMatchedAudioLabels() {
        val original=ownerFlowFixture()
        val draft=JSONObject(original.toString())
        assertTrue(runCatching { CreativeSocial.normalizeShort(JSONObject(original.toString()),16,false) }.isFailure)
        CreativeSocial.normalizeShort(draft,16)
        CreativeSocial.validateShort(draft,16)
        for(i in 0..1) {
            val row=draft.getJSONArray("scenes").getJSONObject(i)
            val prior=original.getJSONArray("scenes").getJSONObject(i)
            val expected=prior.getString("flow_prompt").replace(Regex("""(\d+-\d+s) """),"$1: ")
            assertEquals("Video duration: exactly 8 seconds.\n"+expected,row.getString("flow_prompt"))
            row.put("flow_prompt",prior.getString("flow_prompt"))
        }
        assertEquals(original.toString(),draft.toString())
        val policy=runCatching { PublicContentPolicy.requireValid("short",draft) }.exceptionOrNull() as PublicContentPolicy.MetadataFailure
        assertEquals(listOf("title","caption"),policy.fields)
        PublicContentPolicy.requireValid("short",draft,false)
        PublicContentPolicy.requireValid("short",JSONObject().put("title","ข้าวเปียกฝน").put("caption","ผมเปียสวย"))
    }
    @Test fun matchedFlowLabelsNeedNoWriterRepairOrRepeatedReview() {
        val candidate=ownerFlowFixture().put("title","ศึกชิงชามข้าว").put("caption","ไก่ไม่ยอมถอย")
        val api=Fake { n,_ -> if(n==1) candidate else review(quote="ไก่! อย่าเข้ามา!") }
        repeat(2) {
            val director=engine(api)
            val accepted=director.create("short","owner flow fixture",schema) {
                CreativeSocial.normalizeShort(it,16,director.normalizeFlowLabels)
                CreativeSocial.validateShort(it,16)
            }
            assertTrue(accepted.getJSONArray("scenes").getJSONObject(1).getString("flow_prompt").contains("0-1s:"))
        }
        assertEquals(2,api.sent.size)
    }
    @Test fun unboundOrConflictingAudioBeatLabelsStayRejected() {
        for(change in listOf("time","type","extra","total","missing","quote")) {
            val draft=ownerFlowFixture()
            val row=draft.getJSONArray("scenes").getJSONObject(0)
            val flow=row.getString("flow_prompt")
            when(change) {
                "time" -> row.put("flow_prompt",flow.replace("2-4s","2-3s"))
                "type" -> row.put("flow_prompt",flow.replace("4-5s effect","4-5s music"))
                "extra" -> row.put("flow_prompt",flow+", 7-9s effect")
                "total" -> row.put("flow_prompt","Video duration: 12 seconds. "+flow)
                "missing" -> row.remove("audio_timeline")
                else -> row.put("flow_prompt","\""+flow+"\"")
            }
            assertTrue(change,runCatching { CreativeSocial.normalizeShort(draft,16) }.isFailure)
        }
    }
    @Test fun exhaustedFlowRecoveryKeepsLegacySidecarJournalAndBudget() {
        val candidate=ownerFlowFixture()
        val job=JSONObject().put("public_identity_v1",true).put("write2_calls",3)
        repeat(3) { round ->
            job.put("write$round",JSONObject().put("data",candidate))
            job.put("failure$round",JSONObject().put("kind","SCHEMA").put("reason","flow_prompt"))
        }
        val journal=java.io.File(dir,"short-real-flow.json")
        journal.writeText(job.toString())
        val source=journal.readText()
        // Legacy sidecar was bound before normalization and must remain usable after upgrade.
        val oldEdit=JSONObject(candidate.toString()).put("title","ศึกชิงชามข้าว").put("caption","ไก่ไม่ยอมถอย")
        val sidecar=java.io.File(dir,"local-timing.json")
        sidecar.writeText(JSONObject().put("binding",CreativeMode.digest(candidate.toString())).put("draft",oldEdit).toString())
        val priorSidecar=sidecar.readText()
        val preview=CreativeShortRecovery.editable(dir,16)!!
        assertNull(preview.issue)
        assertEquals("ศึกชิงชามข้าว",preview.draft.getString("title"))
        assertTrue(preview.draft.getJSONArray("scenes").getJSONObject(0).getString("flow_prompt").contains("0-2s:"))
        assertEquals(source,journal.readText())
        assertEquals(priorSidecar,sidecar.readText())
        val second=preview.draft.getJSONArray("scenes").getJSONObject(1).toString()
        val revised=CreativeShortRecovery.editFlow(dir,16,0,"exactly 8 seconds. PIA approaches the bowl.")
        assertNull(revised.issue)
        assertEquals(second,revised.draft.getJSONArray("scenes").getJSONObject(1).toString())
        assertEquals(revised.draft.toString(),CreativeShortRecovery.editable(dir,16)!!.draft.toString())
        assertEquals(source,journal.readText())
    }
    @Test fun rejectExplicitImageIdentityConflictEvenWithMasterToken() {
        for(image in listOf("FACE-ONLY MASTER PIA; replace the face","FACE-ONLY MASTER PIA; use another MASTER","FACE-ONLY MASTER PIA; change skin tone")) {
            val draft=scene()
            draft.getJSONArray("scenes").getJSONObject(0).put("image_prompt",image)
            assertTrue(image,runCatching { CreativeSocial.normalizeShort(draft,8) }.isFailure)
        }
    }
    @Test fun flowNormalizationRejectsConflictingDurationAndMissingMaster() {
        for(flow in listOf("Video duration: 10 seconds","exactly 8 seconds or 12 seconds","7-8 seconds","one minute")) {
            val draft=scene()
            draft.getJSONArray("scenes").getJSONObject(0).put("flow_prompt",flow)
            assertTrue(flow,runCatching { CreativeSocial.normalizeShort(draft,8) }.isFailure)
        }
        val draft=scene()
        draft.getJSONArray("scenes").getJSONObject(0).put("image_prompt","use a different face")
        assertTrue(runCatching { CreativeSocial.normalizeShort(draft,8) }.isFailure)
    }
    @Test fun shortRepairReceivesExactSceneContractFailure() {
        val good=scene()
        val broken=JSONObject(good.toString())
        broken.getJSONArray("scenes").getJSONObject(0).put("flow_prompt","PIA turns off the screen")
        val api=Fake { n,prompt -> when(n) {
            1 -> broken
            2 -> {
                assertTrue(prompt.contains("ฉาก 1: flow_prompt ขาด exactly 8 seconds"))
                good
            }
            else -> review()
        } }
        assertEquals(good.toString(),engine(api).create("short","ชีวิตประจำวัน",schema) {
            CreativeSocial.validateShort(it,8)
        }.toString())
        assertEquals(3,api.sent.size)
    }
    @Test fun apiNetworkFailureJournalPreservesBudgetOnResume() {
        val api=Fake { _,_-> throw java.net.SocketTimeoutException() }
        repeat(2) {
            val failure=runCatching { engine(api).create("short","network",schema) {} }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("API_NETWORK"))
            val journal=JSONObject(dir.listFiles()!!.single { it.extension=="json" }.readText())
            assertEquals("API_NETWORK",journal.getJSONObject("write0_last_error").getString("kind"))
            assertEquals(3,journal.getInt("write0_calls"))
        }
        assertEquals(3,api.sent.size)
    }
    private fun metadataPost()=JSONObject((SocialPostContract.fields+"image_prompt").associateWith { line })
    @Test fun postLocalAttributionRepairAllPlatformsBeforeReview() {
        val platforms=listOf("facebook","tiktok","youtube","instagram")
        val original=metadataPost().apply { for(key in platforms) put(key,line+"\nชื่อช่อง: นายเปีย บ้านคลองขุด") }
        val api=Fake { n,_-> if(n==1) original else review() }
        val result=CreativeSocial.post(engine(api),"metadata attribution",0,"","id")
        for(key in platforms) assertEquals(line,result.getString(key))
        assertEquals(original.getString("image_prompt"),result.getString("image_prompt"))
        assertEquals(2,api.sent.size)
    }
    @Test fun postYoutubeRepairPreservesUnrelatedFieldsAndRequiresReview() {
        val original=metadataPost().put("youtube","นายเปียเล่าเรื่องในหมู่บ้าน")
        val api=Fake { n,prompt-> when(n) {
            1 -> original
            2 -> {
                assertTrue(prompt.contains("แก้เฉพาะ youtube"))
                metadataPost().put("caption","ข้อความอื่นที่ไม่ควรถูกเปลี่ยน").put("image_prompt","not the original")
            }
            else -> review()
        } }
        val result=CreativeSocial.post(engine(api),"metadata targeted",0,"","id")
        assertEquals(line,result.getString("youtube"))
        assertEquals(line,result.getString("caption"))
        assertEquals(line,result.getString("image_prompt"))
        assertEquals(3,api.sent.size)
    }
    @Test fun postExhaustionLocalRecoveryDoesNotResetJournalOrBudget() {
        val original=metadataPost().put("youtube","นายเปียเล่าเรื่องในหมู่บ้าน").put("facebook","PIA visits the village")
        val api=Fake { _,_-> original }
        val failed=runCatching { CreativeSocial.post(engine(api),"metadata recovery",0,"","id") }.exceptionOrNull()
        assertTrue(failed is CreativeRejected)
        assertEquals(3,api.sent.size)
        val journal=dir.listFiles()!!.single { it.name.startsWith("post-") && it.name.endsWith(".json") }
        val before=journal.readText()
        assertEquals(listOf("facebook","youtube"),CreativePostRecovery.editable(dir)!!.fields)
        assertTrue(runCatching { CreativePostRecovery.edit(dir,"caption","ข้อความใหม่") }.isFailure)
        assertTrue(runCatching { CreativePostRecovery.edit(dir,"youtube","นายเปีย") }.isFailure)
        CreativePostRecovery.edit(dir,"youtube",line)
        val result=CreativePostRecovery.edit(dir,"facebook",line)
        assertNull(result.issue)
        assertTrue(result.fields.isEmpty())
        assertEquals(line,CreativePostRecovery.editable(dir)!!.draft.getString("youtube"))
        assertEquals(line,result.draft.getString("image_prompt"))
        assertEquals(before,journal.readText())
        assertTrue(runCatching { CreativeSocial.post(engine(api),"metadata recovery",0,"","id") }.exceptionOrNull() is CreativeRejected)
        assertEquals(3,api.sent.size)
        // An older exhausted journal has no new policy flag or targeted fields.
        val legacy=JSONObject(before).apply {
            remove("post_metadata_v1")
            for(i in 0..2) getJSONObject("failure$i").remove("public_fields")
        }
        journal.writeText(legacy.toString())
        assertTrue(CreativePostRecovery.editable(dir)!!.fields.contains("youtube"))
        assertNull(CreativePostRecovery.edit(dir,"youtube",line).draft.optString("youtube").takeIf { it!=line })
        assertEquals(legacy.toString(),journal.readText())
    }
    private fun wifiPost()=metadataPost().put("quote","ไม่มี Wi-Fi? อย่าห่วง... เรามีสัญญาณหัวเราะฟรีทุกวัน")
        .put("caption","ชีวิตคนบ้านคลองขุดเหมือนสัญญาณ Wi-Fi ที่หายไป... แต่เรายังมีสัญญาณหัวเราะฟรี")
        .apply { put("image_prompt",getString("quote")) }
    @Test fun postNoveltyRejectsObservedWifiMotifBeforeIndependentReview() {
        val old=wifiPost().put("quote","ไม่มีไวไฟ แต่เสียงหัวเราะฟรีทุกวัน")
        val api=Fake { n,prompt -> when(n) {
            1 -> wifiPost()
            2 -> {
                assertTrue(prompt.contains("เปลี่ยนแนวคิดและเหตุการณ์หลักใหม่จริง"))
                metadataPost()
            }
            else -> review()
        } }
        val result=CreativeSocial.post(engine(api),"novelty",0,"old quote","id",listOf(old))
        assertEquals(line,result.getString("quote"))
        assertEquals(3,api.sent.size)
        val journal=dir.listFiles()!!.single { it.name.startsWith("post-") && it.name.endsWith(".json") }
        assertFalse(JSONObject(journal.readText()).has("review0"))
    }
    @Test fun repeatedMalformedRainPostChangesConceptBeforeLanguageRepair() {
        val prior=JSONObject().put("quote","เมื่อฝนพรำหัวเราะก็ยังคงไหล")
            .put("caption","ฝนพรำไม่อั้นหัวเราะ เรายังเดินต่อไปด้วยความสุข")
        val bad=metadataPost().put("quote","หัวเราะเป็นแสงสว่างถึงแม้ฝนจะล้างละเอียด")
            .put("caption","ฝนตกทำให้ร่างกายเย็น แต่หัวเราะสามารถทำให้ใจร้อนได้")
            .apply { put("image_prompt",getString("quote")) }
        val api=Fake { n,prompt -> when(n) {
            1 -> {
                assertTrue(prompt.contains("เสียงหัวเราะหรือรอยยิ้มเป็นกำลังใจท่ามกลางฝน"))
                bad
            }
            2 -> {
                assertTrue(prompt.contains("เปลี่ยนแนวคิดและเหตุการณ์หลักใหม่จริง"))
                assertFalse(prompt.contains("แก้เฉพาะฟิลด์"))
                metadataPost()
            }
            else -> review()
        } }
        val result=CreativeSocial.post(engine(api),"ชีวิตประจำวัน",0,"","id",listOf(prior))
        assertEquals(line,result.getString("quote"))
        assertEquals(3,api.sent.size)
        val journal=dir.listFiles()!!.single { it.name.startsWith("post-") && it.name.endsWith(".json") }
        val state=JSONObject(journal.readText())
        assertEquals("NOVELTY",state.getJSONObject("failure0").getString("kind"))
        assertFalse(state.getJSONObject("failure0").has("post_fields"))
        assertFalse(state.has("review0"))
        CreativeSocial.post(engine(api),"ชีวิตประจำวัน",0,"","id",emptyList())
        assertEquals(3,api.sent.size)
    }
    @Test fun postNoveltyExhaustedKeepsDraftAndFrozenHistoryWithoutExtraRequests() {
        val old=wifiPost()
        val api=Fake { _,_->wifiPost() }
        repeat(2) { n ->
            val previous=if(n==0) listOf(old) else emptyList()
            val error=runCatching { CreativeSocial.post(engine(api),"novelty exhausted",0,"same frozen context","id",previous) }.exceptionOrNull()
            assertTrue(error is CreativeRejected)
            assertTrue(error!!.message.orEmpty().contains(SocialPostContract.NOVELTY_FAILURE))
            assertEquals("NOVELTY",(error as CreativeRejected).diagnostic.getString("kind"))
        }
        assertEquals(3,api.sent.size)
        val preview=CreativePostRecovery.editable(dir)!!
        assertEquals(old.getString("quote"),preview.draft.getString("quote"))
        assertEquals(SocialPostContract.NOVELTY_FAILURE,preview.issue)
    }
    @Test fun postNoveltyLegacyBindingAndLiveConflictRemainPrivate() {
        val api=Fake { n,_->if(n==1) metadataPost() else review() }
        val director=engine(api)
        val draft=CreativeSocial.post(director,"legacy novelty",0,"history","id")
        assertEquals(2,api.sent.size)
        val replay=CreativeSocial.post(engine(api),"legacy novelty",0,"history","id",listOf(draft))
        assertEquals(draft.getString("quote"),replay.getString("quote"))
        assertEquals(2,api.sent.size)
        assertTrue(runCatching { SocialPostContract.requireNovel(replay,listOf(draft)) }.isFailure)
        director.retainPostNoveltyConflict(replay)
        assertEquals(SocialPostContract.NOVELTY_FAILURE,CreativePostRecovery.editable(dir)!!.issue)
        assertEquals(2,api.sent.size)
    }
    @Test fun postSchemaReportsSpecificFieldsWithoutWeakeningOriginalRules() {
        val broken=metadataPost().put("quote","English only").put("caption","x".repeat(321)).put("image_prompt","different text")
        val error=runCatching { CreativeSocial.validatePost(broken) }.exceptionOrNull() as CreativeSocial.PostSchemaFailure
        assertEquals(setOf("quote","caption","image_prompt"),error.issues.map { it.field }.toSet())
        assertTrue(error.message.orEmpty().contains("321"))
        assertTrue(error.message.orEmpty().contains("ตรงทุกตัวอักษร"))
        assertTrue(runCatching { CreativeSocial.validatePost(metadataPost().put("caption","ก")) }.isFailure)
        CreativeSocial.validatePost(metadataPost())
    }
    @Test fun postSchemaRepairsOnlyInvalidImagePromptBeforeIndependentReview() {
        val original=metadataPost().put("image_prompt","portrait without required quote")
        val api=Fake { n,prompt -> when(n) {
            1 -> original
            2 -> {
                assertTrue(prompt.contains("แก้เฉพาะฟิลด์ image_prompt"))
                metadataPost().put("caption","ข้อความอื่นที่ไม่ควรถูกเปลี่ยน").put("outfit","ชุดอื่น")
            }
            else -> review()
        } }
        val result=CreativeSocial.post(engine(api),"schema target",0,"","id")
        assertEquals(line,result.getString("image_prompt"))
        assertEquals(line,result.getString("caption"))
        assertEquals(line,result.getString("outfit"))
        assertEquals(3,api.sent.size)
    }
    @Test fun postSchemaExhaustionSupportsSequentialPrivateEditsAndLegacyFailure() {
        val raw=metadataPost().put("caption","English only").put("image_prompt","portrait without text")
        val api=Fake { _,_->raw }
        val failure=runCatching { CreativeSocial.post(engine(api),"schema exhausted",0,"","id") }.exceptionOrNull()
        assertTrue(failure is CreativeRejected)
        assertEquals(3,api.sent.size)
        val journal=dir.listFiles()!!.single { it.name.startsWith("post-") && it.name.endsWith(".json") }
        val before=journal.readText()
        assertEquals(setOf("caption","image_prompt"),CreativePostRecovery.editable(dir)!!.fields.toSet())
        assertTrue(runCatching { CreativePostRecovery.edit(dir,"caption","English again") }.isFailure)
        val partial=CreativePostRecovery.edit(dir,"caption",line)
        assertEquals(listOf("image_prompt"),partial.fields)
        assertNotNull(partial.issue)
        val complete=CreativePostRecovery.edit(dir,"image_prompt","portrait, exact overlay: "+line)
        assertNull(complete.issue)
        assertEquals(line,complete.draft.getString("outfit"))
        assertEquals(before,journal.readText())
        val legacy=JSONObject(before).apply {
            remove("post_schema_v1")
            for(i in 0..2) getJSONObject("failure$i").remove("post_fields")
            getJSONObject("failure2").put("reason","Failed requirement.")
        }
        journal.writeText(legacy.toString())
        val recovered=CreativePostRecovery.editable(dir)!!
        assertTrue(recovered.issue!!.contains("caption"))
        assertTrue(recovered.issue!!.contains("image_prompt"))
        assertEquals(legacy.toString(),journal.readText())
        val again=runCatching { CreativeSocial.post(engine(api),"schema exhausted",0,"","id") }.exceptionOrNull()
        assertTrue(again is CreativeRejected && again.message.orEmpty().contains("caption"))
        assertEquals(3,api.sent.size)
    }
    @Test fun postAndSeo() {
        SocialPostContract.shareCategories.forEach { topic ->
            val api=Fake { n,_-> if(n==1) JSONObject((SocialPostContract.fields+"image_prompt").associateWith { line }) else review() }
            assertEquals(line,CreativeSocial.post(engine(api),topic,0,"","id").getString("quote"))
        }
        val story=JSONObject().put("episodes",JSONArray().put(JSONObject().put("title","เช้าวันหนึ่ง"))
            .put(JSONObject().put("title","ก่อนกลับบ้าน")))
        val context=CreativeSocial.seoContext(story,-1)
        assertTrue(context.contains("เช้าวันหนึ่ง") && context.contains("ก่อนกลับบ้าน"))
        assertFalse(CreativeSocial.seoContext(story,0).contains("ก่อนกลับบ้าน"))
        for(field in SocialPostText.Field.values()) {
            val api=Fake { n,_-> if(n==1) text() else review() }
            assertEquals(line,CreativeSocial.seo(engine(api),context,field,""))
        }
    }
    @Test fun longContextAndCheckpoints() {
        val api=Fake { n,_-> if(n%2==1) text() else review() }
        ChannelCatalog.allCategories.forEach { category ->
            val context=CreativeContract.brief(category.name)
            val count=ClipPlan.count(ClipPlan.apply(JSONObject(),"long",120))
            for(ep in 1..2) for(i in 1..count step 2) {
                engine(api).create("ep${ep}_$i",context,schema) {}
            }
        }
        assertEquals(ChannelCatalog.allCategories.size*32,api.sent.size)
    }
    @Test fun syntheticPhoneConsequencesRequireEvidenceAndIndependentRecheck() {
        val cases=listOf(
            Triple("กล้วย","นายเปียเก็บกล้วยที่หล่นไว้ขาย","กล้วยช้ำจนขายไม่ได้ นายเปียจึงบดทำขนม"),
            Triple("มะม่วง","หมาคาบมะม่วงจากตะกร้าไป","หมาปล่อยมะม่วงตกพื้น นายเปียเก็บคืนใส่ตะกร้า"),
            Triple("ตะเกียง","ไฟดับ นายเปียหาทางอ่านจดหมาย","นายเปียจุดตะเกียง แสงส่องให้เห็นลายมือพ่อ"),
            Triple("ไหใบงาม","นายเปียรองน้ำฝนด้วยไห","น้ำไหลผ่านรอยร้าวจนไหว่างเปล่า"),
            Triple("ถังน้ำ","นายเปียจะตักน้ำให้แม่","นายเปียดึงถังขึ้นจากบ่อ น้ำเต็มถัง"),
            Triple("ชามข้าว","นายเปียตักข้าวใส่ชามให้แมว","แมวปัดชามคว่ำ ข้าวกระจายเต็มชานบ้าน")
        )
        for((topic,start,end) in cases) {
            val vague="นายเปียหันไปยิ้ม"
            val api=Fake { n,prompt -> when(n) {
                1 -> JSONObject().put("text",vague)
                2 -> review(true,vague).put("reason","ยังไม่ปรากฏผลจาก $start")
                3 -> {
                    assertTrue(prompt.contains(start) && prompt.contains(vague))
                    JSONObject().put("text",end)
                }
                else -> review(false,end).put("reason","ผลของเหตุการณ์ $start คือ $end")
            } }
            val approved=engine(api).create("phone_repair",CreativeContract.brief(topic)+start,schema) {}
            assertEquals(end,approved.getString("text"))
            assertEquals(4,api.sent.size)
            assertNotEquals(api.sent[2],api.sent[3])
        }
    }
}

