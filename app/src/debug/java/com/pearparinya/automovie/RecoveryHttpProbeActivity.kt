package com.pearparinya.automovie

import android.app.Activity
import android.os.Bundle
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

/** Debug source set only; fixed loopback destination and disposable CI project. */
class RecoveryHttpProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val port=intent.getIntExtra("port",0)
        require(port in 1024..65535)
        Thread {
            val folder=File(filesDir,"studio/ci-process-reopen/gemini_job").apply { mkdirs() }
            val status=File(folder,"status.json")
            val count=AtomicLong(0)
            fun persist(state: String) {
                GeminiStoryFiles.write(status,JSONObject().put("state",state).put("http_post_attempts",count.get()).put("logical_requests",1))
            }
            StoryHttpAttempts.bind(count) { persist("running") }
            try {
                StoryClientFactory.debugGroqConnection = {
                    URL("http://127.0.0.1:$port/story").openConnection() as HttpURLConnection
                }
                val client=StoryClientFactory.create(
                    StoryProvider.GROQ,"ci-fixture",GroqClient.MODELS.first(),{false},
                    automaticRetry=false,context=this
                )
                val schema=JSONObject().put("type","object").put("properties",JSONObject().put("ok",JSONObject().put("type","boolean")))
                check(client.generate("recovery-probe",schema).getBoolean("ok"))
                persist("paused")
            } catch(e: Exception) {
                persist("failed")
                android.util.Log.e("RecoveryHttpProbe","Loopback probe failed",e)
            } finally {
                StoryClientFactory.debugGroqConnection = null
                StoryHttpAttempts.unbind()
                runOnUiThread { finish() }
            }
        }.start()
    }
}
