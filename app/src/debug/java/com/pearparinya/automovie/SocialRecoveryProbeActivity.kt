package com.pearparinya.automovie

import android.app.Activity
import android.os.Bundle
import org.json.JSONObject
import java.io.File

/** Debug-only fixture: exercise production journal and history storage across separate processes. */
class SocialRecoveryProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action=intent.getStringExtra("phase").orEmpty()
        Thread {
            val root=File(filesDir,"ci-social-reopen").apply { mkdirs() }
            val history=File(root,"history")
            val job=SocialPostJob(File(root,"job.json"))
            val marker=File(root,"result.json")
            val result=JSONObject().put("phase",action)
            try {
                val rows=SocialPostContract.read(history)
                val key=SocialPostJob.historyKey(rows)
                val topic="ครอบครัว"
                val post=when(action) {
                    "prepare" -> {
                        check(rows.isEmpty() && job.read()==null)
                        job.begin(topic,0,key)
                        val answer=JSONObject().apply {
                            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
                            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
                            put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วฟังคนในครอบครัว")
                            put("hashtags","#ครอบครัว")
                            put("qualityContract","V5").put("reviewFatal",false).put("reviewThai",18)
                            put("reviewSense",18).put("reviewAlignment",9).put("reviewScore",80)
                        }
                        job.finalResult(answer)
                    }
                    "save" -> {
                        val restored=job.recoverFinal(topic,0,key,rows) ?: error("missing final")
                        SocialPostContract.save(history,restored)
                        // Intentionally stop before POST_SAVED: next launch must deduplicate.
                        restored
                    }
                    "complete" -> {
                        val restored=job.recoverFinal(topic,0,key,rows) ?: error("missing saved final")
                        check(rows.size==1)
                        SocialPostContract.save(history,restored)
                        job.markSaved()
                        job.markCompleted()
                        restored
                    }
                    else -> error("invalid fixture phase")
                }
                result.put("jobId",post.getString("jobId")).put("postId",post.getString("id"))
                    .put("fingerprint",SocialPostContract.contentFingerprint(post))
                    .put("state",job.read()!!.getString("state"))
                    .put("posts",SocialPostContract.read(history).size).put("ok",true)
            } catch(e:Exception) {
                result.put("ok",false).put("error",e.javaClass.simpleName)
                android.util.Log.e("SocialRecoveryProbe","fixture failed",e)
            }
            java.io.FileOutputStream(marker).use { out ->
                out.write(result.toString().toByteArray(Charsets.UTF_8)); out.fd.sync()
            }
        }.start()
    }
}
