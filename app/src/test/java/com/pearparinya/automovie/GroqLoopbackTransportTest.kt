package com.pearparinya.automovie

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class GroqLoopbackTransportTest {
    @Test fun actualPostsRetryAndRestoreProjectCounters() {
        val root=Files.createTempDirectory("story-http").toFile()
        val posts=CopyOnWriteArrayList<String>()
        val count=AtomicInteger()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/story") { exchange ->
            try {
                val body=JSONObject(exchange.requestBody.use { String(it.readBytes(),Charsets.UTF_8) })
                posts.add(exchange.requestMethod+":"+body.getJSONArray("messages").getJSONObject(0).getString("content"))
                val code=if(count.incrementAndGet()==1) 503 else 200
                val payload=if(code==503) "{}" else JSONObject().put("choices",JSONArray().put(JSONObject()
                    .put("finish_reason","stop").put("message",JSONObject().put("content","{\"ok\":true}")))).toString()
                val bytes=payload.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(code,bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            } finally { exchange.close() }
        }
        server.start()
        try {
            var clock=0L
            val client=GroqClient("fixture-only",GroqClient.MODELS.first(),{false},
                openConnection={ URL("http://127.0.0.1:${server.address.port}/story").openConnection() as HttpURLConnection },
                pacer=GroqRequestPacer({clock},{clock+=it}),
                retry=StoryRequestRetry(now={clock},pause={clock+=it},maxRetries=1))
            val schema=JSONObject().put("type","object").put("properties",JSONObject().put("ok",JSONObject().put("type","boolean")))
            fun runProject(name: String,prompt: String,expected: Long) {
                val file=java.io.File(root,"$name/status.json").apply { parentFile!!.mkdirs() }
                val metrics=StoryProjectRequestMetrics(if(file.exists()) JSONObject(file.readText()) else null)
                StoryHttpAttempts.bind(metrics.http) { file.writeText(metrics.snapshot(JSONObject()).toString()) }
                try {
                    assertTrue(client.generate(prompt,schema).getBoolean("ok"))
                    assertEquals(expected,metrics.http.get())
                    assertEquals(expected,JSONObject(file.readText()).getLong("http_post_attempts"))
                } finally { StoryHttpAttempts.unbind() }
            }
            runProject("a","first",2)
            runProject("b","second",1)
            runProject("a","resume",3)
            assertEquals(listOf("POST:first","POST:first","POST:second","POST:resume"),posts.toList())
            assertEquals(4,count.get())
            assertEquals(1L,JSONObject(java.io.File(root,"b/status.json").readText()).getLong("http_post_attempts"))
        } finally { server.stop(0); root.deleteRecursively() }
    }
}
