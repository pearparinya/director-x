package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SocialIntelligenceTest {
    private fun candidates()=JSONObject().put("candidates",JSONArray((0..2).map { JSONObject().put("quote","ทางเลือก $it") }))
    private fun reviews()=JSONObject().put("reviews",JSONArray((0..2).map { i ->
        JSONObject().put("index",i).put("fatal",false).put("reason","เหตุผลเฉพาะทางเลือก $i")
            .put("scores",JSONObject().apply { SocialReviewContract.weights.forEach { (k,v) -> put(k,v) } })
    }))
    @Test fun productionAttemptUsesScriptedRepairAndReview() {
        val candidate=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
            put("caption","ข้อความยาว".repeat(60))
            put("hashtags","#ครอบครัว")
        }
        val response=JSONObject().put("candidates",JSONArray().put(candidate).put(JSONObject()).put(JSONObject()))
        val trace=mutableListOf<String>()
        val approved=SocialHybridAttempt.process(response,emptyList(),{false},
            onWriter={trace.add("writer")},repair={ rows ->
                trace.add("repair")
                assertEquals(1,rows.length())
                JSONObject().put("repairs",JSONArray().put(JSONObject().put("index",0)
                    .put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้")))
            },onRepaired={trace.add("repaired")},review={ eligible ->
                trace.add("review")
                assertEquals(1,eligible.length())
                assertTrue(SocialPostContract.validCaption(eligible.getJSONObject(0)))
                JSONObject().put("reviews",JSONArray().put(reviews().getJSONArray("reviews").getJSONObject(0)))
            })
        assertEquals(listOf("writer","repair","repaired","review"),trace)
        assertEquals("semantic-ai",approved.getJSONArray("candidates").getJSONObject(0).getString("captionRepair"))
    }
    @Test fun productionAttemptRejectsMalformedEnvelopeAndCancellationBeforeReview() {
        for(response in listOf(JSONObject(),JSONObject().put("candidates",JSONArray()),JSONObject().put("candidates",JSONArray().put(JSONObject())))) {
            assertTrue(runCatching { SocialHybridAttempt.process(response,emptyList(),{false},
                {error("unexpected writer checkpoint")},null,{error("unexpected repair")},{error("unexpected reviewer")}) }.isFailure)
        }
        assertTrue(runCatching { SocialHybridAttempt.process(candidates(),emptyList(),{true},
            {error("unexpected writer checkpoint")},null,{error("unexpected repair")},{error("unexpected reviewer")}) }.exceptionOrNull() is java.util.concurrent.CancellationException)
    }
    @Test fun stateTransitionRejectsSkippedWriterAndTerminalMutation() {
        assertFalse(SocialJobTransitions.allowed(SocialJobState.PLANNED,SocialJobState.REVIEWER_RUNNING))
        assertFalse(SocialJobTransitions.allowed(SocialJobState.WRITER_RUNNING,SocialJobState.KOTLIN_VALIDATED))
        assertFalse(SocialJobTransitions.allowed(SocialJobState.COMPLETED,SocialJobState.WRITER_RUNNING))
        assertTrue(SocialJobTransitions.allowed(SocialJobState.PLANNED,SocialJobState.WRITER_COMPLETED))
        assertTrue(SocialJobTransitions.allowed(SocialJobState.KOTLIN_VALIDATED,SocialJobState.REVIEWER_COMPLETED))
    }
    @Test fun journalStagesSurviveReopenAndRecordActualCountSeparately() {
        val dir=java.nio.file.Files.createTempDirectory("social-stage").toFile()
        try {
            val file=java.io.File(dir,"job.json")
            val planned=SocialPostJob(file).begin("ครอบครัว",0,"history")
            val states=listOf(SocialJobState.WRITER_RUNNING,SocialJobState.WRITER_COMPLETED,
                SocialJobState.REPAIR_REQUIRED,SocialJobState.REPAIR_COMPLETED,SocialJobState.KOTLIN_VALIDATED,
                SocialJobState.REVIEWER_RUNNING,SocialJobState.REVIEWER_COMPLETED,SocialJobState.RECOVERY_REQUIRED,
                SocialJobState.CANCELLED)
            states.forEachIndexed { i,state ->
                SocialPostJob(file).transition(state,(i/3).toLong(),minOf(i,7),if(state==SocialJobState.RECOVERY_REQUIRED) 503 else null)
                val row=SocialPostJob(file).read()!!
                assertEquals(state.name,row.getString("state"))
                assertEquals(planned.getString("postId"),row.getString("postId"))
                assertEquals((i/3).toLong(),row.getLong("httpPostsThisRun"))
                assertEquals(i+1,row.getJSONArray("trace").length())
            }
            assertEquals(planned.getString("jobId"),SocialPostJob(file).begin("ครอบครัว",0,"history").getString("jobId"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun stateTransitionMatrixAll169Pairs() {
        val allowed=mapOf(
            "PLANNED" to setOf("WRITER_RUNNING","WRITER_COMPLETED"),
            "WRITER_RUNNING" to setOf("WRITER_COMPLETED"),
            "WRITER_COMPLETED" to setOf("REPAIR_REQUIRED","KOTLIN_VALIDATED","WRITER_RUNNING"),
            "REPAIR_REQUIRED" to setOf("REPAIR_COMPLETED"),
            "REPAIR_COMPLETED" to setOf("KOTLIN_VALIDATED","WRITER_RUNNING"),
            "KOTLIN_VALIDATED" to setOf("REVIEWER_RUNNING","REVIEWER_COMPLETED","WRITER_RUNNING"),
            "REVIEWER_RUNNING" to setOf("REVIEWER_COMPLETED","WRITER_RUNNING"),
            "REVIEWER_COMPLETED" to setOf("WRITER_RUNNING"),
            "RECOVERY_REQUIRED" to emptySet<String>(),
            "CANCELLED" to emptySet<String>()
        )
        var tested=0
        SocialJobState.values().forEach { from ->
            SocialJobState.values().forEach { to ->
                val expected=allowed[from.name]?.let { to.name in it || to.name in setOf("RECOVERY_REQUIRED","CANCELLED") } ?: false
                assertEquals(from.name+" -> "+to.name,expected,SocialJobTransitions.allowed(from,to))
                tested++
            }
        }
        assertEquals(169,tested)
    }
    @Test fun durablePostSaveIsIdempotentAndRejectsContentCollision() {
        val dir=java.nio.file.Files.createTempDirectory("social-durable-save").toFile()
        try {
            val history=java.io.File(dir,"history")
            val file=java.io.File(dir,"job.json")
            val job=SocialPostJob(file)
            val planned=job.begin("ครอบครัว",0,SocialPostJob.historyKey(emptyList()))
            val answer=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
                put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
                put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วฟังคนในครอบครัว")
                put("hashtags","#ครอบครัว")
                put("qualityContract","V5").put("reviewFatal",false).put("reviewThai",18)
                put("reviewSense",18).put("reviewAlignment",9).put("reviewScore",80)
            }
            val post=job.finalResult(answer)
            SocialPostContract.save(history,post)
            val target=java.io.File(history,planned.getString("postId")+".json")
            val original=target.readBytes()
            val reopened=SocialPostJob(file)
            val rows=SocialPostContract.read(history)
            val recovered=reopened.recoverFinal("ครอบครัว",0,SocialPostJob.historyKey(rows),rows)!!
            assertEquals(planned.getString("postId"),recovered.getString("id"))
            SocialPostContract.save(history,recovered)
            assertArrayEquals(original,target.readBytes())
            assertEquals(1,SocialPostContract.read(history).size)
            val conflict=JSONObject(post.toString()).put("quote","เนื้อหาคนละโพสต์")
            assertTrue(runCatching { SocialPostContract.save(history,conflict) }.isFailure)
            assertArrayEquals(original,target.readBytes())
            val metadata=JSONObject(post.toString()).put("fixtureMetadata","updated")
            SocialPostContract.save(history,metadata)
            assertEquals("updated",SocialPostContract.read(history).single().getString("fixtureMetadata"))
            assertEquals(1,history.listFiles()!!.size)
            reopened.markSaved()
            reopened.markCompleted()
            assertEquals("COMPLETED",reopened.read()!!.getString("state"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun finalJobReopensWithStablePostIdAndRejectsDifferentInputs() {
        val dir=java.nio.file.Files.createTempDirectory("social-job").toFile()
        try {
            val file=java.io.File(dir,"job.json")
            val job=SocialPostJob(file)
            val planned=job.begin("ครอบครัว",0,"history")
            val answer=JSONObject().put("caption","ฟังเรื่องราวของคนในบ้าน")
                .put("qualityContract","V5").put("reviewFatal",false).put("reviewThai",18)
                .put("reviewSense",18).put("reviewAlignment",9).put("reviewScore",80)
            val post=job.finalResult(answer)
            val reopened=SocialPostJob(file)
            assertEquals(planned.getString("postId"),post.getString("id"))
            assertEquals(post.toString(),reopened.recoverFinal("ครอบครัว",0,"history",emptyList())!!.toString())
            assertNull(reopened.recoverFinal("อื่น",0,"history",emptyList()))
            assertNull(reopened.recoverFinal("ครอบครัว",0,"changed",emptyList()))
            assertEquals(post.toString(),reopened.recoverFinal("ครอบครัว",0,"changed",listOf(post))!!.toString())
            reopened.markSaved()
            assertEquals("POST_SAVED",reopened.read()!!.getString("state"))
            reopened.clear()
            assertNull(reopened.read())
        } finally { dir.deleteRecursively() }
    }
    @Test fun v5AuditUsesRecordedHardFloorsNotOldTotal() {
        val post=JSONObject().put("qualityContract","V5").put("reviewFatal",false)
            .put("reviewThai",18).put("reviewSense",18).put("reviewAlignment",9).put("reviewScore",75)
        assertTrue(SocialPostContract.v5ReviewAccepted(post))
        assertFalse(SocialPostContract.v5ReviewAccepted(JSONObject(post.toString()).put("reviewFatal",true)))
        assertFalse(SocialPostContract.v5ReviewAccepted(JSONObject(post.toString()).put("reviewThai",17)))
        assertFalse(SocialPostContract.v5ReviewAccepted(JSONObject(post.toString()).put("qualityContract","V4")))
    }
    @Test fun reviewerCheckpointSurvivesReopenAndRejectsChangedRouteOrPayload() {
        val dir=java.nio.file.Files.createTempDirectory("social-review-v5").toFile()
        try {
            val file=java.io.File(dir,"writer.json")
            val store=SocialWriterCheckpoint(file)
            store.save("job","writer",candidates())
            store.saveReview("job","writer","reviewer","eligible snapshot",reviews())
            val reopened=SocialWriterCheckpoint(file)
            assertEquals(reviews().toString(),reopened.loadReview("job","writer","reviewer","eligible snapshot")!!.toString())
            assertNull(reopened.loadReview("job","writer","other","eligible snapshot"))
            assertNull(reopened.loadReview("job","writer","reviewer","changed snapshot"))
            val corrupt=JSONObject(file.readText())
            corrupt.getJSONObject("review").put("unexpected","change")
            file.writeText(corrupt.toString())
            assertNull(reopened.loadReview("job","writer","reviewer","eligible snapshot"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun softScoreDoesNotOverrideHardGate() {
        val review=reviews()
        val scores=review.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores")
        scores.put("emotion",0).put("original",0)
        val accepted=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertTrue((0 until accepted.length()).any { accepted.getJSONObject(it).optString("quote")=="ทางเลือก 0" })
    }
    @Test fun productionPipelineDistinctCaptionAndReviewerScenarios() {
        val subjects=listOf("ครอบครัว","เพื่อน","การทำงาน","การเงิน","การเรียน","สุขภาพ","ชุมชน","ความรัก","การพักผ่อน","ความอดทน")
        val quotes=listOf("ความอบอุ่นเริ่มจากการฟังกัน","เพื่อนที่ดีไม่ทิ้งกันในวันที่ลำบาก","งานที่ดีเริ่มจากความรับผิดชอบ","เก็บเงินทีละน้อยก็สร้างความมั่นคงได้","การเรียนรู้ไม่มีวันสิ้นสุด","ดูแลตัวเองให้ได้พักอย่างเพียงพอ","ช่วยกันคนละนิดชุมชนก็เข้มแข็ง","ความรักต้องอาศัยความเข้าใจ","พักบ้างเพื่อให้มีแรงเดินต่อ","ความอดทนช่วยให้ผ่านวันที่ยาก")
        val captions=listOf("เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้","โทรหาเพื่อนที่ไม่ได้พบกันนานและถามสารทุกข์สุขดิบ","ทำงานที่ได้รับมอบหมายให้เสร็จก่อนรับงานใหม่","จดรายจ่ายทุกวันแล้วแบ่งเงินส่วนหนึ่งไว้สำหรับอนาคต","อ่านหนังสือวันละนิดและลองนำความรู้ไปใช้จริง","นอนให้พอและหาเวลาเดินออกกำลังกาย","แบ่งปันของใช้ที่ยังดีให้เพื่อนบ้านที่ต้องการ","รับฟังอีกฝ่ายก่อนตัดสินใจเรื่องสำคัญร่วมกัน","หาเวลาพักจากหน้าจอแล้วออกไปเดินเล่น","เมื่อเจอเรื่องยากให้ค่อยแก้ทีละปัญหา")
        val scenarioIds=mutableSetOf<String>()
        for(i in subjects.indices) for(mode in 0..9) {
            val name=subjects[i]+"/"+mode
            assertTrue(scenarioIds.add(name))
            val row=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
                put("quote",quotes[i]).put("caption",captions[i]).put("hashtags","#ข้อคิด")
            }
            val candidate=JSONObject(row.toString())
            when(mode) {
                1 -> candidate.put("caption","")
                2 -> candidate.put("caption","English only")
                3 -> candidate.put("caption","ข้อความยาว".repeat(60))
                4 -> candidate.remove("location")
            }
            val previous=if(mode==5) listOf(JSONObject(row.toString())) else emptyList()
            val envelope=JSONObject().put("candidates",JSONArray().put(candidate).put(JSONObject()).put(JSONObject()))
            var reviewCalls=0
            var repairCalls=0
            val result=runCatching {
                val approved=SocialHybridAttempt.process(envelope,previous,{false},
                    onWriter={},repair={ requested ->
                        repairCalls++
                        assertTrue(mode in 1..3)
                        assertEquals(1,requested.length())
                        JSONObject().put("repairs",JSONArray().put(JSONObject().put("index",0).put("caption",captions[i])))
                    },onRepaired={},review={ eligible ->
                        reviewCalls++
                        assertEquals(1,eligible.length())
                        val scores=JSONObject().apply { SocialReviewContract.weights.forEach { (k,v)->put(k,v) } }
                        when(mode) {
                            7 -> scores.put("thai",17)
                            8 -> scores.put("sense",17)
                            9 -> scores.put("alignment",8)
                        }
                        JSONObject().put("reviews",JSONArray().put(JSONObject().put("index",0)
                            .put("fatal",mode==6).put("reason","fixture "+name).put("scores",scores)))
                    })
                SocialPostContract.selectEditorialCandidate(approved,previous)
            }
            val accepted=mode in 0..3
            assertEquals(name,accepted,result.isSuccess)
            assertEquals(name,if(mode in listOf(4,5)) 0 else 1,reviewCalls)
            assertEquals(name,if(mode in 1..3) 1 else 0,repairCalls)
            if(accepted) {
                val selected=result.getOrThrow()
                assertEquals(name,captions[i],selected.getString("caption"))
                assertEquals(name,quotes[i],selected.getString("quote"))
                assertTrue(name,SocialPostContract.validCaption(selected))
            }
            println("SOCIAL_PIPELINE_CASE "+name+" PASS")
        }
        assertEquals(100,scenarioIds.size)
    }
    @Test fun duplicateAlternativesRetainBestReviewedRepresentative() {
        val candidate=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
            put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้")
            put("hashtags","#ครอบครัว")
        }
        val rows=JSONArray().put(JSONObject(candidate.toString()).put("reviewScore",80))
            .put(JSONObject(candidate.toString()).put("reviewScore",99))
            .put(JSONObject(candidate.toString()).put("reviewScore",85))
        val selected=SocialPostContract.selectEditorialCandidate(JSONObject().put("candidates",rows),emptyList())
        assertEquals(1,selected.getInt("editorialAccepted"))
        assertEquals(99,selected.getInt("reviewScore"))
    }
    @Test fun invalidCandidatesNeverCallReviewer() {
        val invalid=JSONArray().put(JSONObject().put("caption","ข้อความยาว".repeat(60)))
        val out=SocialHybridV5.reviewEligible(invalid,emptyList()) { error("invalid candidate reached reviewer") }
        assertEquals(0,out.getJSONArray("candidates").getJSONObject(0).length())
    }
    @Test fun captionBoundariesAreConsistent() {
        for(n in listOf(180,320,321,500)) {
            val row=JSONObject().put("caption","ก".repeat(n))
            assertEquals(n<=320,SocialPostContract.validCaption(row))
        }
    }
    @Test fun rejectsFatalEvenAtFullScore() {
        val review=reviews()
        review.getJSONArray("reviews").getJSONObject(0).put("fatal",true)
        val result=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertEquals("ทางเลือก 1",result.getJSONObject(0).getString("quote"))
        assertEquals(100,result.getJSONObject(0).getInt("reviewScore"))
        assertEquals(0,result.getJSONObject(2).length())
    }
    @Test fun rejectsMalformedReviews() {
        for(value in listOf<Any>(0.5,"0",3,-1)) {
            val review=reviews()
            review.getJSONArray("reviews").getJSONObject(0).put("index",value)
            assertTrue(runCatching { SocialReviewContract.approved(candidates(),review) }.isFailure)
        }
        val duplicate=reviews()
        duplicate.getJSONArray("reviews").getJSONObject(1).put("index",0)
        assertTrue(runCatching { SocialReviewContract.approved(candidates(),duplicate) }.isFailure)
        val bad=reviews()
        bad.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores").put("thai",21)
        assertTrue(runCatching { SocialReviewContract.approved(candidates(),bad) }.isFailure)
    }
    @Test fun lowThaiOrSenseCannotPass() {
        val review=reviews()
        review.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores").put("thai",17)
        val result=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertEquals("ทางเลือก 1",result.getJSONObject(0).getString("quote"))
    }
    @Test fun editorialV4RejectsWeakAlignmentEvenWithHighTotal() {
        val review=reviews()
        review.getJSONArray("reviews").getJSONObject(0).getJSONObject("scores").put("alignment",8)
        val result=SocialReviewContract.approved(candidates(),review).getJSONArray("candidates")
        assertEquals("ทางเลือก 1",result.getJSONObject(0).getString("quote"))
        assertEquals(100,SocialReviewContract.weights.values.sum())
    }
    @Test fun ownerMoneySweatComparisonRejected() {
        val post=JSONObject().put("quote","เงินที่ได้มาง่าย มักจะหายไปเร็วกว่าเหงื่อที่หยด")
            .put("caption","เห็นคุณค่าของเงินที่หามา")
        assertTrue(SocialPostContract.editorialIssues(post).contains("การเปรียบเทียบไม่สมเหตุสมผล"))
    }
    @Test fun postFingerprintBindsImageAndCaptionButNotEngagement() {
        val post=JSONObject().put("id","fixture").put("quote","ข้อความ").put("caption","แคปชั่น").put("size",0)
        val original=SocialPostContract.contentFingerprint(post)
        assertEquals(original,SocialPostContract.contentFingerprint(JSONObject(post.toString()).put("engagement",JSONObject())))
        assertNotEquals(original,SocialPostContract.contentFingerprint(JSONObject(post.toString()).put("caption","เปลี่ยน")))
        assertNotEquals(original,SocialPostContract.contentFingerprint(JSONObject(post.toString()).put("quote","เปลี่ยน")))
        assertNotEquals(original,SocialPostContract.contentFingerprint(JSONObject(post.toString()).put("id","other")))
    }
    @Test fun roofMosquitoNetRejected() {
        val p=JSONObject().put("quote","นั่งกินข้าวที่มุ้งหลังคา").put("caption","อาหารเย็นที่บ้าน")
        assertTrue(SocialPostContract.editorialIssues(p).contains("สำนวนไทยผิดธรรมชาติ"))
    }
    @Test fun measuredRevenueDistinguishesMissingAndZero() {
        val p=SocialPostContract.recordEngagement(JSONObject(),100,20,5,1)
        assertNull(SocialEngagementLearning.summary(listOf(p)).revenue)
        SocialEngagementLearning.extend(p,200,2,0.0,"2026-12-07 20:00")
        val result=SocialEngagementLearning.summary(listOf(p))
        assertEquals(0.0,result.revenue!!,0.0)
        assertEquals(0.05,result.shareRate!!,0.00001)
        assertEquals(200.0,result.views!!,0.0)
        assertTrue(runCatching { SocialEngagementLearning.extend(p,1,1,-1.0,null) }.isFailure)
    }
    @Test fun noUnmeasuredLearningClaims() {
        assertTrue(SocialEngagementLearning.guidance(emptyList(),"ตลกจากชีวิตจริง").contains("ไม่พอ"))
        assertNull(SocialEngagementLearning.summary(emptyList()).shareRate)
    }
    @Test fun semanticRepairOnlyChangesRequestedCaptionAndRejectsInvalidRows() {
        fun candidate(quote:String,caption:String)=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote",quote)
            put("caption",caption)
        }
        val incomplete=JSONObject().put("quote","ข้อมูลไม่ครบ").put("caption","ข้อความยาว".repeat(60))
        val rows=JSONArray().put(candidate("คำคมเดิม","ข้อความยาว".repeat(60)))
            .put(candidate("อีกคำคม","ข้อความเดิม")).put(incomplete)
        val requested=SocialCaptionSemanticRepair.pending(rows)
        assertEquals(1,requested.length())
        SocialCaptionSemanticRepair.apply(rows,JSONObject().put("repairs",JSONArray()
            .put(JSONObject().put("index",1).put("caption","ห้ามเปลี่ยน"))
            .put(JSONObject().put("index",2).put("caption","ห้ามซ่อมข้อมูลไม่ครบ"))
            .put(JSONObject().put("index",0).put("caption","ข้อความภาษาไทยที่กระชับ").put("quote","ห้ามเปลี่ยนคำคม"))),requested)
        assertEquals("คำคมเดิม",rows.getJSONObject(0).getString("quote"))
        assertEquals("ข้อความภาษาไทยที่กระชับ",rows.getJSONObject(0).getString("caption"))
        assertEquals("ข้อความเดิม",rows.getJSONObject(1).getString("caption"))
        assertEquals("semantic-ai",rows.getJSONObject(0).getString("captionRepair"))
        assertEquals("ข้อความยาว".repeat(60),rows.getJSONObject(2).getString("caption"))
    }
    @Test fun writerCheckpointSurvivesReopenAndRejectsChangedInputs() {
        val dir=java.nio.file.Files.createTempDirectory("social-writer").toFile()
        try {
            val file=java.io.File(dir,"writer.json")
            val response=candidates()
            SocialWriterCheckpoint(file).save("topic-size-history","writer-route",response)
            val reopened=SocialWriterCheckpoint(file)
            assertEquals(response.toString(),reopened.load("topic-size-history","writer-route")!!.toString())
            assertNull(reopened.load("different-topic","writer-route"))
            assertNull(reopened.load("topic-size-history","different-route"))
            reopened.clear()
            assertNull(SocialWriterCheckpoint(file).read())
        } finally { dir.deleteRecursively() }
    }
    @Test fun lifetimeApiBudgetSurvivesReopenAndRejectsReset() {
        val dir=java.nio.file.Files.createTempDirectory("social-lifetime-budget").toFile()
        try {
            val file=java.io.File(dir,"job.json")
            val first=SocialPostJob(file)
            val planned=first.begin("ครอบครัว",0,"history")
            first.transition(SocialJobState.WRITER_RUNNING,0,0)
            first.recordBudget(1,0,0,false,false)
            first.recordBudget(1,1,0,false,false)
            first.transition(SocialJobState.WRITER_COMPLETED,1,1)
            val second=SocialPostJob(file)
            second.resumeAttempt()
            assertEquals(1,second.read()!!.getInt("clientCallsLifetime"))
            assertEquals(1L,second.read()!!.getLong("httpPostsLifetime"))
            second.recordBudget(2,2,1,true,true)
            val third=SocialPostJob(file)
            val saved=third.read()!!
            assertEquals(planned.getString("jobId"),saved.getString("jobId"))
            assertEquals(planned.getString("postId"),saved.getString("postId"))
            assertFalse(SocialRecoveryBudget(saved.getInt("retryUsed")).takeRetry(503,false))
            assertTrue(runCatching { third.recordBudget(1,1,1,true,true) }.isFailure)
            assertTrue(runCatching { third.recordBudget(2,1,1,true,true) }.isFailure)
            assertTrue(runCatching { third.recordBudget(2,2,0,true,true) }.isFailure)
            assertTrue(runCatching { third.recordBudget(2,2,1,false,true) }.isFailure)
            assertTrue(runCatching { third.recordBudget(2,2,1,true,false) }.isFailure)
            assertTrue(runCatching { third.recordBudget(2,3,1,true,true) }.isFailure)
            third.recordBudget(7,6,1,true,true)
            assertTrue(runCatching { SocialPostJob(file).recordBudget(8,7,1,true,true) }.isFailure)
            assertEquals(7,SocialPostJob(file).read()!!.getInt("clientCallsLifetime"))
            assertEquals(6L,SocialPostJob(file).read()!!.getLong("httpPostsLifetime"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun temporaryRetryBudgetIsGlobalAndNeverRetriesQuota() {
        val budget=SocialRecoveryBudget()
        for(status in listOf(400,401,403,404,429)) assertFalse(budget.takeRetry(status,false))
        assertFalse(budget.takeRetry(503,true))
        assertTrue(budget.takeRetry(503,false))
        assertFalse(budget.takeRetry(500,false))
        assertEquals(1,budget.used)
        assertEquals(1500L,SocialRecoveryBudget.delayMillis(null))
        assertEquals(3000L,SocialRecoveryBudget.delayMillis("3"))
        assertNull(SocialRecoveryBudget.delayMillis("60"))
        assertNull(SocialRecoveryBudget.delayMillis("invalid"))
    }
    @Test fun captionRepairPreservesWholeSentencesAndRejectsUnsafeCut() {
        val first="พ่อทำงานหนักเพื่อให้ลูกได้เรียนหนังสือ."
        val long=first+" "+ "ข้อความยาว".repeat(60)
        assertEquals(first,SocialPostContract.shortenCaption(long))
        assertNull(SocialPostContract.shortenCaption("ข้อความยาว".repeat(60)))
        assertEquals(first,SocialPostContract.shortenCaption(first))
        val candidate=JSONObject().put("caption",long+" #ครอบครัว").put("quote","พระคุณพ่อ")
        SocialPostContract.repairCaptionBeforeReview(candidate)
        assertEquals(first,candidate.getString("caption"))
        assertTrue(candidate.getString("hashtags").contains("#ครอบครัว"))
        assertEquals("whole-sentence",candidate.getString("captionRepair"))
    }
    @Test fun routeGuardRejectsRemovedRouteOrProviderCooldown() {
        SocialRouteGuard.requireReady(true,false)
        assertTrue(runCatching { SocialRouteGuard.requireReady(false,false) }.isFailure)
        assertTrue(runCatching { SocialRouteGuard.requireReady(true,true) }.isFailure)
        assertTrue(runCatching { SocialRouteGuard.requireReady(false,true) }.isFailure)
    }
    @Test fun fallbackOnlyForAuthorizedAutomaticNonQuotaFailure() {
        for(status in listOf(401,403,404,500,502,503,504)) assertTrue(SocialFallbackPolicy.allowed(status,false,false,"auto",""))
        for(status in listOf(400,429)) assertFalse(SocialFallbackPolicy.allowed(status,false,false,"auto",""))
        for(status in listOf(500,502,503,504)) {
            assertFalse(SocialFallbackPolicy.allowed(status,true,false,"auto",""))
            assertFalse(SocialFallbackPolicy.allowed(status,false,true,"auto",""))
            assertFalse(SocialFallbackPolicy.allowed(status,false,false,"gemini",""))
            assertFalse(SocialFallbackPolicy.allowed(status,false,false,"auto","pinned-model"))
        }
        assertFalse(SocialFallbackPolicy.allowed(401,true,false,"auto",""))
        assertFalse(SocialFallbackPolicy.allowed(401,false,true,"auto",""))
        assertFalse(SocialFallbackPolicy.allowed(401,false,false,"gemini",""))
        assertFalse(SocialFallbackPolicy.allowed(401,false,false,"auto","configured-model"))
    }
    @Test fun benchmarkRejectsMissingDuplicateOrNonThaiSamples() {
        fun result(vararg samples:String)=JSONObject().put("samples",JSONArray(samples.toList()))
        assertEquals(3,SocialThaiBenchmark.validate(result("เงินเดือนหายไปแล้ว","เพื่อนฝากงานทุกวัน","แม่ยังคอยลูกอยู่")).length())
        assertTrue(runCatching { SocialThaiBenchmark.validate(result("เงินเดือนหายไปแล้ว")) }.isFailure)
        assertTrue(runCatching { SocialThaiBenchmark.validate(result("เงินเดือนหายไปแล้ว","เงินเดือนหายไปแล้ว","แม่ยังคอยลูกอยู่")) }.isFailure)
        assertTrue(runCatching { SocialThaiBenchmark.validate(result("English","เพื่อนฝากงานทุกวัน","แม่ยังคอยลูกอยู่")) }.isFailure)
    }

    @Test fun invalidLegacyWriterCheckpointIsNotReusedAfterRepairBudgetSpent() {
        val row=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
            put("caption","ข้อความยาว".repeat(60))
            put("hashtags","#ครอบครัว")
        }
        val response=JSONObject().put("candidates",JSONArray().put(row).put(JSONObject()).put(JSONObject()))
        assertTrue(SocialHybridAttempt.canResume(response,emptyList(),true))
        assertFalse(SocialHybridAttempt.canResume(response,emptyList(),false))
        row.put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้")
        assertTrue(SocialHybridAttempt.canResume(response,emptyList(),false))
        assertFalse(SocialHybridAttempt.canResume(response,listOf(JSONObject(row.toString())),false))
    }
    @Test fun eligibleAlternativeAvoidsSemanticRepairCall() {
        val good=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
            put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้")
            put("hashtags","#ครอบครัว")
        }
        val bad=JSONObject(good.toString()).put("caption","English only")
        val response=JSONObject().put("candidates",JSONArray().put(bad).put(good).put(JSONObject()))
        val result=SocialHybridAttempt.process(response,emptyList(),{false},{},
            { error("valid alternative must avoid repair") },{error("unexpected repair")},
            { eligible ->
                assertEquals(1,eligible.length())
                JSONObject().put("reviews",JSONArray().put(reviews().getJSONArray("reviews").getJSONObject(0)))
            })
        assertEquals(good.getString("caption"),result.getJSONArray("candidates").getJSONObject(0).getString("caption"))
    }

    @Test fun savedCaptionAndCreationTimeSurviveMetadataUpdateAndReopen() {
        val dir=java.nio.file.Files.createTempDirectory("social-caption-reopen").toFile()
        try {
            val row=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียด") }
                put("quote","เวลาที่ผ่านไปแล้วไม่ย้อนกลับ")
                put("caption","อยู่กับวันนี้ให้ดีที่สุด")
                put("hashtags","#ข้อคิด")
                put("topic","ชีวิต")
                put("size",0)
                put("id",java.util.UUID.randomUUID().toString())
            }
            SocialPostContract.save(dir,row)
            val initial=SocialPostContract.read(dir).single()
            val caption=SocialPostContract.savedCaption(initial)
            val created=initial.getLong("createdAt")
            assertFalse(caption.contains(SocialPostContract.channelTag))
            assertTrue(caption.contains("#ข้อคิด"))
            assertTrue(caption.contains("อยู่กับวันนี้ให้ดีที่สุด"))
            initial.put("savedCaption","changed").put("createdAt",1L).put("metadata",true)
            SocialPostContract.save(dir,initial)
            val reopened=SocialPostContract.read(dir).single()
            assertEquals(caption,SocialPostContract.savedCaption(reopened))
            assertEquals(created,reopened.getLong("createdAt"))
            assertEquals(1,dir.listFiles()!!.size)
        } finally { dir.deleteRecursively() }
    }
    @Test fun previouslySavedOwnerHashtagIsRetainedWithoutRegeneratingCaption() {
        val dir=java.nio.file.Files.createTempDirectory("social-old-caption").toFile()
        try {
            val row=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียด") }
                put("quote","เวลาที่ผ่านไปแล้วไม่ย้อนกลับ")
                put("caption","อยู่กับวันนี้ให้ดีที่สุด")
                put("hashtags","#ข้อคิด")
                put("topic","ชีวิต").put("size",0)
                put("id",java.util.UUID.randomUUID().toString())
                put("savedCaption","อยู่กับวันนี้ให้ดีที่สุด\n\n#นายเปียบ้านคลองขุด #ข้อคิด")
                put("createdAt",1234L)
            }
            SocialPostContract.save(dir,row)
            val saved=SocialPostContract.read(dir).single()
            val original=saved.getString("savedCaption")
            saved.put("savedCaption","changed").put("createdAt",1L).put("metadata",true)
            SocialPostContract.save(dir,saved)
            val reopened=SocialPostContract.read(dir).single()
            assertEquals(original,SocialPostContract.savedCaption(reopened))
            assertEquals(1234L,reopened.getLong("createdAt"))
            assertTrue(original.contains(SocialPostContract.channelTag))
        } finally { dir.deleteRecursively() }
    }
    @Test fun preSnapshotLegacyFileRendersExactlyAndSurvivesMetadataSave() {
        val dir=java.nio.file.Files.createTempDirectory("legacy-pre-snapshot").toFile()
        try {
            val row=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียด") }
                put("quote","เวลาที่ผ่านไปเป็นบทเรียน")
                put("caption","วันนี้ยังมีโอกาสเริ่มต้นใหม่")
                put("hashtags","#ข้อคิด #หนึ่ง #สอง #สาม #สี่")
                put("topic","ข้อคิดชีวิต").put("size",0)
                put("id",java.util.UUID.randomUUID().toString())
            }
            val file=java.io.File(dir,row.getString("id")+".json")
            file.writeText(row.toString())
            val original=file.readBytes()
            val loaded=SocialPostContract.read(dir).single()
            val legacy="วันนี้ยังมีโอกาสเริ่มต้นใหม่\n\n#ข้อคิด #หนึ่ง #สอง #สาม #นายเปียบ้านคลองขุด"
            assertEquals(legacy,SocialPostContract.savedCaption(loaded))
            assertFalse(loaded.has("savedCaption"))
            assertArrayEquals(original,file.readBytes())
            loaded.put("savedCaption","changed").put("createdAt",1L).put("metadata",true)
            SocialPostContract.save(dir,loaded)
            val reopened=SocialPostContract.read(dir).single()
            assertEquals(legacy,SocialPostContract.savedCaption(reopened))
            assertEquals(legacy,reopened.getString("savedCaption"))
            assertFalse(reopened.has("createdAt"))
            SocialPostContract.fields.forEach { assertEquals(row.getString(it),reopened.getString(it)) }
            val fresh=JSONObject(row.toString()).put("id",java.util.UUID.randomUUID().toString())
            SocialPostContract.save(dir,fresh)
            assertFalse(SocialPostContract.savedCaption(fresh).contains(SocialPostContract.channelTag))
            assertTrue(SocialPostContract.savedCaption(fresh).contains("#สี่"))
        } finally { dir.deleteRecursively() }
    }
    @Test fun legacyCaptionRemainsReadableWithoutMetadata() {
        val row=JSONObject().put("caption","วันนี้เป็นวันใหม่").put("hashtags","#ข้อคิด")
        assertEquals("วันนี้เป็นวันใหม่\n\n#ข้อคิด #นายเปียบ้านคลองขุด",SocialPostContract.savedCaption(row))
        assertEquals("วันนี้เป็นวันใหม่\n\n#ข้อคิด",SocialPostContract.readyCaption(row))
        assertEquals("ไม่ทราบเวลาสร้าง",SocialPostContract.historyDate(row))
    }
    @Test fun homeCardPolicySupportsRequestedWidthAndFontMatrix() {
        for(width in listOf(320,360,393,411)) for(scale in listOf(1f,1.15f,1.3f,1.5f)) {
            assertEquals(width<393 || scale>=1.15f,DirectorUiMetrics.stackHomeCards(width,scale))
        }
    }
}
