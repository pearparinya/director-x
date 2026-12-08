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
