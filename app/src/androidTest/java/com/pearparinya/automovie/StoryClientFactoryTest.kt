package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryClientFactoryTest {
    @Test fun socialProductionGroqLoopbackStatusMatrix() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        // The override is debug-only. Signed release still runs the existing factory contract.
        org.junit.Assume.assumeTrue((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)
        val schema=JSONObject().put("type","object").put("properties",JSONObject().put("candidates",JSONObject()
            .put("type","array").put("items",JSONObject().put("type","string"))))
        for(status in listOf(200,400,401,403,404,408,429,500,502,503,504)) {
            val server=java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
            server.soTimeout=10000
            val posts=java.util.concurrent.atomic.AtomicInteger()
            val error=java.util.concurrent.atomic.AtomicReference<Throwable>()
            val thread=Thread {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout=10000
                        val input=socket.getInputStream()
                        val header=java.io.ByteArrayOutputStream()
                        while(!header.toString("US-ASCII").endsWith("\r\n\r\n")) {
                            val b=input.read(); check(b>=0); header.write(b)
                            check(header.size()<65536)
                        }
                        val headers=header.toString("US-ASCII")
                        check(headers.startsWith("POST "))
                        val length=Regex("(?im)^Content-Length: ([0-9]+)").find(headers)!!.groupValues[1].toInt()
                        val body=ByteArray(length)
                        java.io.DataInputStream(input).readFully(body)
                        check(JSONObject(String(body,Charsets.UTF_8)).getJSONArray("messages").getJSONObject(0).getString("content")=="social-status-$status")
                        posts.incrementAndGet()
                        val payload=if(status==200) JSONObject().put("choices",org.json.JSONArray().put(JSONObject()
                            .put("finish_reason","stop").put("message",JSONObject().put("content","{\"candidates\":[]}")))).toString() else "{}"
                        val bytes=payload.toByteArray(Charsets.UTF_8)
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 $status Fixture\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            write(bytes); flush()
                        }
                    }
                } catch(e:Throwable) { error.set(e) }
            }
            val attempts=java.util.concurrent.atomic.AtomicLong()
            try {
                StoryClientFactory.debugGroqConnection={ java.net.URL("http://127.0.0.1:${server.localPort}/social").openConnection() as java.net.HttpURLConnection }
                thread.start()
                StoryHttpAttempts.bind(attempts)
                val client=StoryClientFactory.create(StoryProvider.GROQ,"ci-fixture",GroqClient.MODELS.first(),{false},automaticRetry=false,context=context)
                val result=runCatching { client.generate("social-status-$status",schema) }
                if(status==200) assertEquals(0,result.getOrThrow().getJSONArray("candidates").length())
                else assertEquals(status,(result.exceptionOrNull() as StoryHttpFailure).status)
                thread.join(10000)
                assertFalse("server still running: $status",thread.isAlive)
                assertNull(error.get())
                assertEquals("server POST: $status",1,posts.get())
                assertEquals("client POST: $status",1L,attempts.get())
            } finally {
                StoryHttpAttempts.unbind()
                StoryClientFactory.debugGroqConnection=null
                server.close()
                thread.join(1000)
            }
        }
    }
    @Test fun activeProviderLoopbackMatrixAndTransportFaults() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)
        val schema=JSONObject().put("type","object").put("properties",JSONObject().put("answer",JSONObject().put("type","string")))
        val modes=listOf(200,400,401,403,404,408,429,500,502,503,504).map { it.toString() }+
            listOf("invalid-json","incomplete","timeout","connection-failure")
        for(provider in StoryProvider.activeProviders) for(mode in modes) {
            val server=java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
            server.soTimeout=5000
            val count=java.util.concurrent.atomic.AtomicInteger()
            val failure=java.util.concurrent.atomic.AtomicReference<Throwable>()
            val prompt="transport-"+provider.id+"-"+mode
            val thread=Thread {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout=5000
                        val input=socket.getInputStream()
                        val header=java.io.ByteArrayOutputStream()
                        while(!header.toString("US-ASCII").endsWith("\r\n\r\n")) {
                            val b=input.read(); check(b>=0); header.write(b); check(header.size()<65536)
                        }
                        val headers=header.toString("US-ASCII")
                        check(headers.startsWith("POST "))
                        val length=Regex("(?im)^Content-Length: ([0-9]+)").find(headers)!!.groupValues[1].toInt()
                        val body=ByteArray(length)
                        java.io.DataInputStream(input).readFully(body)
                        val request=JSONObject(String(body,Charsets.UTF_8))
                        val actual=if(provider==StoryProvider.GEMINI) request.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
                            else request.getJSONArray("messages").getJSONObject(0).getString("content")
                        check(actual.startsWith(prompt))
                        count.incrementAndGet()
                        if(mode=="timeout") { Thread.sleep(1500); return@use }
                        val status=mode.toIntOrNull() ?: 200
                        val content=if(mode=="invalid-json") "not-json" else JSONObject().put("answer","พร้อม").toString()
                        val payload=if(status!=200) "{}" else if(provider==StoryProvider.GEMINI) {
                            JSONObject().put("candidates",org.json.JSONArray().put(JSONObject()
                                .put("finishReason",if(mode=="incomplete") "MAX_TOKENS" else "STOP")
                                .put("content",JSONObject().put("parts",org.json.JSONArray().put(JSONObject().put("text",content)))))).toString()
                        } else JSONObject().put("choices",org.json.JSONArray().put(JSONObject()
                            .put("finish_reason",if(mode=="incomplete") "length" else "stop")
                            .put("message",JSONObject().put("content",content)))).toString()
                        val bytes=payload.toByteArray(Charsets.UTF_8)
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 "+status+" Fixture\r\nContent-Type: application/json\r\nContent-Length: "+bytes.size+"\r\nConnection: close\r\n\r\n").toByteArray())
                            write(bytes); flush()
                        }
                    }
                } catch(e:Throwable) { failure.set(e) }
            }
            val attempts=java.util.concurrent.atomic.AtomicLong()
            try {
                val url=java.net.URL("http://127.0.0.1:"+server.localPort+"/social")
                val connection:()->java.net.HttpURLConnection = {
                    if(mode=="connection-failure") throw java.net.ConnectException("fixture connection failure")
                    val delegate=url.openConnection() as java.net.HttpURLConnection
                    if(mode=="timeout") object:java.net.HttpURLConnection(url) {
                        override fun connect()=delegate.connect()
                        override fun disconnect()=delegate.disconnect()
                        override fun usingProxy()=delegate.usingProxy()
                        override fun setRequestMethod(method:String) { delegate.requestMethod=method }
                        override fun setConnectTimeout(timeout:Int) { delegate.connectTimeout=timeout }
                        override fun setReadTimeout(timeout:Int) { delegate.readTimeout=250 }
                        override fun setInstanceFollowRedirects(follow:Boolean) { delegate.instanceFollowRedirects=follow }
                        override fun setDoOutput(output:Boolean) { delegate.doOutput=output }
                        override fun setRequestProperty(key:String,value:String) { delegate.setRequestProperty(key,value) }
                        override fun getOutputStream()=delegate.outputStream
                        override fun getResponseCode()=delegate.responseCode
                        override fun getInputStream()=delegate.inputStream
                        override fun getErrorStream()=delegate.errorStream
                        override fun getHeaderField(name:String?)=delegate.getHeaderField(name)
                    } else delegate
                }
                if(mode!="connection-failure") thread.start()
                StoryHttpAttempts.bind(attempts)
                val key="ci-fixture-"+provider.id+"-"+mode
                val client=when(provider) {
                    StoryProvider.GROQ -> GroqClient(key,provider.defaultModel,{false},automaticRetry=false,openConnection=connection)
                    StoryProvider.GEMINI -> GeminiClient(key,provider.defaultModel,{false},automaticRetry=false,openConnection=connection)
                    else -> CompatibleStoryClient(provider.extra()!!.service,key,provider.defaultModel,{false},automaticRetry=false,openConnection=connection)
                }
                val result=runCatching { client.generate(prompt,schema) }
                when(mode) {
                    "200" -> assertEquals("พร้อม",result.getOrThrow().getString("answer"))
                    "invalid-json","incomplete" -> assertTrue("$provider $mode",result.exceptionOrNull() is InvalidStoryResponse)
                    "timeout" -> assertTrue("$provider $mode",result.exceptionOrNull() is java.net.SocketTimeoutException)
                    "connection-failure" -> assertTrue(result.exceptionOrNull() is java.net.ConnectException)
                    else -> assertEquals(mode.toInt(),(result.exceptionOrNull() as StoryHttpFailure).status)
                }
                if(mode!="connection-failure") { thread.join(6000); assertFalse(thread.isAlive); assertNull(failure.get()) }
                val expected=if(mode=="connection-failure") 0 else 1
                assertEquals("$provider $mode server",expected,count.get())
                assertEquals("$provider $mode client",expected.toLong(),attempts.get())
                android.util.Log.i("SocialTransportMatrix",provider.id+" "+mode+" server="+count.get()+" client="+attempts.get()+" PASS")
            } finally {
                StoryHttpAttempts.unbind()
                server.close()
                if(thread.isAlive) thread.join(1000)
            }
        }
    }

    @Test fun socialHybridProductionHttpRecoveryAndDurableSave() = socialProductionScenario("retry")
    @Test fun socialHybridProductionFallback() = socialProductionScenario("fallback")
    @Test fun socialHybridRejectedWriterCannotBecomeReviewer() = socialProductionScenario("fallback-no-reviewer")
    @Test fun socialHybridProductionCancellation() = socialProductionScenario("cancel")
    @Test fun socialHybridProductionQuotaAndOfflineRecovery() = socialProductionScenario("quota")
    private fun socialProductionScenario(mode:String) {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)
        val prefs=context.getSharedPreferences("social_intelligence_1336",android.content.Context.MODE_PRIVATE)
        val providerPrefs=context.getSharedPreferences("story_provider",android.content.Context.MODE_PRIVATE)
        val settings=listOf(GeminiSettings(context,StoryProvider.GROQ),GeminiSettings(context,StoryProvider.GEMINI))
        // Never replace existing user credentials. This test runs on a clean debug CI emulator.
        check(settings.none { it.hasSaved() }) { "Requires clean fixture credentials" }
        val third=if(mode=="fallback") ExtraApiSettings(context,ExtraApiProvider.OPENROUTER) else null
        if(third!=null) check(!java.io.File(context.noBackupFilesDir,"openrouter/settings.json").exists()) { "Requires clean fixture credentials" }
        val originalPrefs=prefs.all
        val originalProviderPrefs=providerPrefs.all
        fun restore(p:android.content.SharedPreferences,values:Map<String,*>) {
            val e=p.edit().clear()
            values.forEach { (k,v) -> when(v) {
                is String -> e.putString(k,v)
                is Boolean -> e.putBoolean(k,v)
                is Int -> e.putInt(k,v)
                is Long -> e.putLong(k,v)
                is Float -> e.putFloat(k,v)
                is Set<*> -> e.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            check(e.commit())
        }
        val root=java.io.File(context.cacheDir,"social-e2e-"+java.util.UUID.randomUUID())
        check(root.mkdirs())
        val server=java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
        server.soTimeout=15000
        val calls=java.util.Collections.synchronizedList(mutableListOf<String>())
        val failure=java.util.concurrent.atomic.AtomicReference<Throwable>()
        val candidate=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("quote","ความอบอุ่นเริ่มจากการฟังกัน")
            put("caption","เมื่อกลับถึงบ้าน ลองวางโทรศัพท์แล้วนั่งฟังคนในครอบครัวเล่าเรื่องของวันนี้")
            put("hashtags","#ครอบครัว")
        }
        val writer=JSONObject().put("candidates",org.json.JSONArray().put(candidate).put(JSONObject()).put(JSONObject()))
        val review=JSONObject().put("reviews",org.json.JSONArray().put(JSONObject().put("index",0)
            .put("fatal",false).put("reason","ทดสอบความสอดคล้องของครอบครัว")
            .put("scores",JSONObject().apply { SocialReviewContract.weights.forEach { (k,v)->put(k,v) } })))
        val expectedCalls=when(mode) { "retry" -> 4; "fallback" -> 3; else -> 1 }
        val stopped=java.util.concurrent.atomic.AtomicBoolean(false)
        val thread=Thread {
            try {
                for(i in 0 until expectedCalls) server.accept().use { socket ->
                    socket.soTimeout=10000
                    val input=socket.getInputStream()
                    val header=java.io.ByteArrayOutputStream()
                    while(!header.toString("US-ASCII").endsWith("\r\n\r\n")) {
                        val b=input.read(); check(b>=0); header.write(b); check(header.size()<65536)
                    }
                    val headers=header.toString("US-ASCII")
                    check(headers.startsWith("POST "))
                    val length=Regex("(?im)^Content-Length: ([0-9]+)").find(headers)!!.groupValues[1].toInt()
                    val body=ByteArray(length)
                    java.io.DataInputStream(input).readFully(body)
                    val request=JSONObject(String(body,Charsets.UTF_8))
                    val gemini=i==0
                    if(mode=="fallback" && i==2) {
                        check(request.optString("model")==StoryProvider.OPENROUTER.defaultModel)
                        check(headers.contains("ci-fixture-openrouter-key-"))
                    }
                    val isWriter=i==0 || (mode=="fallback" && i==1)
                    val prompt=if(gemini) request.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
                        else request.getJSONArray("messages").getJSONObject(0).getString("content")
                    check(prompt.contains(if(isWriter) "Kotlin วางแผนก่อนเรียก AI" else "บรรณาธิการไทยอิสระ"))
                    calls.add(if(isWriter) "writer" else "reviewer")
                    val status=when {
                        mode.startsWith("fallback") && i==0 -> 401
                        mode=="quota" -> 429
                        mode=="retry" && i in 1..2 -> 503
                        else -> 200
                    }
                    val response=if(isWriter) writer else review
                    val payload=when {
                        status!=200 -> "{}"
                        gemini -> JSONObject().put("candidates",org.json.JSONArray().put(JSONObject().put("finishReason","STOP")
                            .put("content",JSONObject().put("parts",org.json.JSONArray().put(JSONObject().put("text",response.toString())))))).toString()
                        else -> JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("finish_reason","stop")
                            .put("message",JSONObject().put("content",response.toString())))).toString()
                    }
                    val bytes=payload.toByteArray(Charsets.UTF_8)
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 $status Fixture\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                }
            } catch(e:Throwable) { failure.set(e) }
        }
        try {
            settings[0].save("ci-fixture-groq-key-"+java.util.UUID.randomUUID(),StoryProvider.GROQ.defaultModel)
            settings[1].save("ci-fixture-gemini-key-"+java.util.UUID.randomUUID(),StoryProvider.GEMINI.defaultModel)
            check(prefs.edit().clear().commit())
            third?.save("ci-fixture-openrouter-key-"+java.util.UUID.randomUUID(),StoryProvider.OPENROUTER.defaultModel)
            StoryProvider.setAllowed(context,if(third!=null) setOf("gemini","groq","openrouter") else setOf("gemini","groq"))
            val factory:(SocialIntelligence.Route,String,()->Boolean)->StoryTextClient={ route,key,stopped ->
                val connection={java.net.URL("http://127.0.0.1:${server.localPort}/social").openConnection() as java.net.HttpURLConnection}
                when(route.provider) {
                    StoryProvider.GEMINI -> GeminiClient(key,route.model,stopped,automaticRetry=false,openConnection=connection)
                    StoryProvider.GROQ -> GroqClient(key,route.model,stopped,automaticRetry=false,openConnection=connection)
                    StoryProvider.OPENROUTER -> CompatibleStoryClient(CompatibleService.OPENROUTER,key,route.model,stopped,automaticRetry=false,openConnection=connection)
                    else -> error("Unexpected route")
                }
            }
            val active=java.util.concurrent.atomic.AtomicReference<StoryTextClient?>()
            val file=java.io.File(root,"job.json")
            val checkpointFile=java.io.File(root,"writer.json")
            val topic="ครอบครัว"
            val history=java.io.File(root,"history")
            val first=SocialPostJob(file)
            val identity=first.begin(topic,0,SocialPostJob.historyKey(emptyList()))
            thread.start()
            val failed=runCatching { SocialIntelligence(context,factory).generate(topic,0,emptyList(),{stopped.get()},active,
                SocialWriterCheckpoint(checkpointFile),first) { stage ->
                if(mode=="cancel" && stage==SocialJobState.WRITER_COMPLETED.label) stopped.set(true)
            } }
            if(mode!="retry") {
                thread.join(10000)
                assertFalse("Fixture server still running: $mode; pipeline=${failed.exceptionOrNull()}; calls=$calls",thread.isAlive)
                assertNull("Fixture server failure: $mode; pipeline=${failed.exceptionOrNull()}",failure.get())
                assertNull(active.get())
                val row=first.read()!!
                assertEquals(expectedCalls.toLong(),row.getLong("httpPostsLifetime"))
                assertEquals(expectedCalls,row.getInt("clientCallsLifetime"))
                assertEquals(0,row.getInt("retryUsed"))
                when(mode) {
                    "fallback" -> {
                        val result=failed.getOrThrow()
                        assertTrue(result.getBoolean("fallbackUsed"))
                        assertEquals("groq",result.getString("writerProvider"))
                        assertEquals("openrouter",result.getString("reviewerProvider"))
                        assertEquals(listOf("writer","writer","reviewer"),calls.toList())
                        val post=first.finalResult(result)
                        SocialPostContract.save(history,post)
                        first.markSaved(); first.markCompleted()
                        assertEquals(1,SocialPostContract.read(history).size)
                    }
                    "fallback-no-reviewer" -> {
                        val error=failed.exceptionOrNull()
                        assertTrue(error is StoryHttpFailure)
                        assertEquals(401,(error as StoryHttpFailure).status)
                        assertTrue(error.message.orEmpty().contains("ผู้ตรวจอิสระ"))
                        assertEquals("RECOVERY_REQUIRED",row.getString("state"))
                        assertEquals(401,row.getInt("httpStatus"))
                        assertFalse(row.getBoolean("fallbackUsed"))
                        assertEquals(listOf("writer"),calls.toList())
                        assertTrue(SocialPostContract.read(history).isEmpty())
                        val brain=SocialIntelligence(context,factory)
                        assertFalse(brain.creativeTransport({false},{}).routes().any { it.provider=="gemini" })
                    }
                    "cancel" -> {
                        assertTrue(failed.exceptionOrNull() is java.util.concurrent.CancellationException)
                        assertEquals("CANCELLED",row.getString("state"))
                        assertNotNull(SocialWriterCheckpoint(checkpointFile).read())
                        assertTrue(SocialPostContract.read(history).isEmpty())
                    }
                    "quota" -> {
                        assertEquals(429,(failed.exceptionOrNull() as StoryHttpFailure).status)
                        assertEquals("RECOVERY_REQUIRED",row.getString("state"))
                        assertFalse(row.getBoolean("fallbackUsed"))
                        val before=StoryHttpAttempts.total()
                        val offline=SocialPostContract.saveOfflineRecovery(history,SocialPostContract.shareCategories[5],0)
                        assertEquals("Kotlin",offline.getString("engine"))
                        assertEquals(0L,offline.getLong("httpAttempts"))
                        assertEquals(before,StoryHttpAttempts.total())
                        assertEquals(1,SocialPostContract.read(history).size)
                        assertEquals(row.toString(),first.read()!!.toString())
                    }
                }
                android.util.Log.i("SocialProductionE2E","scenario="+mode+" PASS")
                return
            }
            val retryFailure=failed.exceptionOrNull()
            assertTrue("Expected HTTP 503, got $retryFailure",retryFailure is StoryHttpFailure)
            assertEquals(503,(retryFailure as StoryHttpFailure).status)
            val reopened=SocialPostJob(file)
            val budget=reopened.read()!!
            assertEquals("RECOVERY_REQUIRED",budget.getString("state"))
            assertEquals(3,budget.getInt("clientCallsLifetime"))
            assertEquals(3L,budget.getLong("httpPostsLifetime"))
            assertEquals(1,budget.getInt("retryUsed"))
            assertEquals(503,budget.getInt("httpStatus"))
            assertNull(active.get())
            val result=SocialIntelligence(context,factory).generate(topic,0,emptyList(),{false},active,
                SocialWriterCheckpoint(checkpointFile),reopened) {}
            thread.join(10000)
            assertFalse(thread.isAlive)
            assertNull(failure.get())
            assertEquals(listOf("writer","reviewer","reviewer","reviewer"),calls.toList())
            assertTrue(result.getBoolean("writerResumed"))
            assertEquals(4L,result.getLong("httpAttempts"))
            assertEquals(1L,result.getLong("httpAttemptsThisRun"))
            assertEquals(1,result.getInt("recoveryRetries"))
            assertEquals(4,reopened.read()!!.getInt("clientCallsLifetime"))
            val post=reopened.finalResult(result)
            assertEquals(identity.getString("postId"),post.getString("id"))
            assertEquals(identity.getString("jobId"),post.getString("jobId"))
            SocialPostContract.save(history,post)
            val recovered=SocialPostJob(file).recoverFinal(topic,0,SocialPostJob.historyKey(SocialPostContract.read(history)),SocialPostContract.read(history))!!
            SocialPostContract.save(history,recovered)
            assertEquals(1,SocialPostContract.read(history).size)
            reopened.markSaved()
            reopened.markCompleted()
            assertEquals("COMPLETED",reopened.read()!!.getString("state"))
            assertNull(active.get())
            android.util.Log.i("SocialProductionE2E","scenario=retry PASS")
        } finally {
            server.close()
            if(thread.isAlive) thread.join(1000)
            settings.forEach { it.clear() }
            third?.clear()
            restore(prefs,originalPrefs)
            restore(providerPrefs,originalProviderPrefs)
            root.deleteRecursively()
        }
    }

    @Test fun activeProvidersAndLegacyIdsAreHandledSafely() {
        assertTrue(StoryClientFactory.create(StoryProvider.GROQ,"fake-key",StoryProvider.GROQ.defaultModel,{false}) is GroqClient)
        assertTrue(StoryClientFactory.create(StoryProvider.GEMINI,"fake-key",StoryProvider.GEMINI.defaultModel,{false}) is GeminiClient)
        for (provider in listOf(StoryProvider.OPENROUTER,StoryProvider.COHERE)) {
            assertTrue(StoryClientFactory.create(provider,"fake-key",provider.defaultModel,{false}) is CompatibleStoryClient)
        }
        for (provider in listOf(StoryProvider.DEEPSEEK,StoryProvider.MISTRAL,StoryProvider.SAMBANOVA,StoryProvider.CEREBRAS)) {
            assertTrue(runCatching { StoryProvider.from(provider.id) }.isFailure)
            assertFalse(provider in StoryProvider.activeProviders)
            assertTrue(runCatching { StoryClientFactory.create(provider,"fake-key",provider.defaultModel,{false}) }.isFailure)
            val direct=CompatibleStoryClient(provider.extra()!!.service,"fake-key",provider.defaultModel,{false},automaticRetry=false)
            assertTrue(runCatching { direct.generate("test",JSONObject()) }.isFailure)
        }
        assertEquals(listOf(StoryProvider.GROQ,StoryProvider.GEMINI),StoryProvider.hybridProviders)
    }
}

