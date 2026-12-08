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
