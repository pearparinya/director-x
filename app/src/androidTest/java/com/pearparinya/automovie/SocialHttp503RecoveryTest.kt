package com.pearparinya.automovie

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SocialHttp503RecoveryTest {
    @Test fun writer503RetriesThenChangesProjectAndSavesOnce() = exercise("writer")
    @Test fun reviewer503RetriesThenChangesProjectWithoutRepeatingWriter() = exercise("reviewer")
    @Test fun persistent503StopsWithWriterCheckpointAndResumesWithoutRepeatingWriter() = exercise("resume")

    private fun exercise(mode:String) {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val unique="social503-"+UUID.randomUUID()
        val root=File(base.cacheDir,unique).apply { mkdirs() }
        val names=mutableSetOf<String>()
        val context=object:ContextWrapper(base) {
            override fun getNoBackupFilesDir():File=root
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences {
                names.add(unique+name)
                return base.getSharedPreferences(unique+name,mode)
            }
        }
        try {
            StoryProvider.setAllowed(context,setOf("gemini"))
            for(i in 0..2) GeminiSettings(context,StoryProvider.GEMINI,i).save("fixture-social-key-"+i+"-0123456789","gemini-test-model")
            val quote="อย่ามัวแต่หาเงินจนลืมแบ่งเวลาให้คนที่รัก"
            val candidate=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"ตัวอย่าง "+it) }
                put("quote",quote)
                put("caption","กลับบ้านไปกินข้าวด้วยกันบ้าง ความสุขบางอย่างไม่ต้องใช้เงิน")
                put("hashtags","#ครอบครัว")
            }
            val writerResponse=JSONObject().put("candidates",JSONArray().put(candidate).put(JSONObject()).put(JSONObject()))
            val reviewResponse=JSONObject().put("reviews",JSONArray().put(JSONObject().put("index",0).put("fatal",false)
                .put("reason","คำคมและแคปชั่นสอดคล้องกัน").put("scores",JSONObject().apply {
                    SocialReviewContract.weights.forEach { (k,v) -> put(k,v) }
                })))
            val trace=mutableListOf<Pair<String,Int>>()
            var failedSlot=0
            var resume=false
            val brain=SocialIntelligence(context) { route,_,_ ->
                object:StoryTextClient {
                    override fun cancel() {}
                    override fun generate(prompt:String,schema:JSONObject):JSONObject {
                        val role=if(schema.getJSONObject("properties").has("reviews")) "reviewer" else "writer"
                        trace.add(role to route.slot)
                        val target=if(mode=="writer") "writer" else "reviewer"
                        if(!resume && role==target) {
                            if(failedSlot==0) failedSlot=route.slot
                            if(route.slot==failedSlot || mode=="resume") throw GroqClient.failure(503,null,"{}")
                        }
                        return JSONObject((if(role=="writer") writerResponse else reviewResponse).toString())
                    }
                }
            }
            val topic="ครอบครัว"
            val history=File(root,"history")
            val job=SocialPostJob(File(root,"job.json"))
            val checkpoint=SocialWriterCheckpoint(File(root,"writer.json"))
            val planned=job.begin(topic,0,SocialPostJob.historyKey(emptyList()))
            val active=AtomicReference<StoryTextClient?>(null)
            fun run()=brain.generate(topic,0,emptyList(),{false},active,checkpoint,job) {}
            val result=if(mode=="resume") {
                val failure=runCatching { run() }.exceptionOrNull()
                assertTrue(failure is StoryHttpFailure)
                assertEquals(503,(failure as StoryHttpFailure).status)
                assertEquals("RECOVERY_REQUIRED",job.read()!!.getString("state"))
                assertEquals(1,trace.count { it.first=="writer" })
                assertEquals(3,trace.count { it.first=="reviewer" })
                val writerHash=checkpoint.read()!!.getString("responseHash")
                resume=true
                run().also {
                    assertTrue(it.getBoolean("writerResumed"))
                    assertEquals(writerHash,checkpoint.read()!!.getString("responseHash"))
                }
            } else run()
            assertEquals(quote,result.getString("quote"))
            assertTrue(result.getBoolean("fallbackUsed"))
            assertEquals(1,result.getInt("recoveryRetries"))
            assertNotEquals(result.getInt("writerSlot"),result.getInt("reviewerSlot"))
            val target=if(mode=="writer") "writer" else "reviewer"
            val attempts=trace.filter { it.first==target }.map { it.second }
            assertEquals(failedSlot,attempts[0])
            assertEquals(failedSlot,attempts[1])
            assertNotEquals(failedSlot,attempts[2])
            assertEquals(if(mode=="resume") 5 else 4,trace.size)
            assertEquals(if(mode=="writer") 3 else 1,trace.count { it.first=="writer" })
            assertEquals(trace.size,job.read()!!.getInt("clientCallsLifetime"))
            assertNull(active.get())
            val post=job.finalResult(result)
            assertEquals(planned.getString("postId"),post.getString("id"))
            SocialPostContract.save(history,post)
            val saved=SocialPostContract.read(history)
            val recovered=job.recoverFinal(topic,0,SocialPostJob.historyKey(saved),saved)!!
            SocialPostContract.save(history,recovered)
            assertEquals(1,SocialPostContract.read(history).size)
            assertEquals(SocialPostContract.savedCaption(post),SocialPostContract.savedCaption(recovered))
            job.markSaved(); job.markCompleted()
            assertEquals("COMPLETED",job.read()!!.getString("state"))
        } finally {
            names.forEach { base.deleteSharedPreferences(it) }
            root.deleteRecursively()
        }
    }
}
