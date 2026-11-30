package com.pearparinya.automovie

import java.net.ServerSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit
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
        val server=ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        server.soTimeout=10000
        val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
        val serving=executor.submit {
            repeat(4) {
                server.accept().use { socket ->
                    socket.soTimeout=10000
                    val input=java.io.BufferedInputStream(socket.getInputStream())
                    fun line(): String {
                        val bytes=java.io.ByteArrayOutputStream()
                        while(true) {
                            val byte=input.read()
                            check(byte>=0) { "Unexpected end of HTTP headers" }
                            if(byte==10) break
                            if(byte!=13) bytes.write(byte)
                            check(bytes.size()<16384)
                        }
                        return bytes.toString("UTF-8")
                    }
                    val method=line().substringBefore(' ')
                    val headers=mutableMapOf<String,String>()
                    while(true) {
                        val header=line()
                        if(header.isEmpty()) break
                        headers[header.substringBefore(':').lowercase(java.util.Locale.ROOT)]=header.substringAfter(':').trim()
                    }
                    val length=headers.getValue("content-length").toInt()
                    require(length in 1..1000000)
                    val bytes=ByteArray(length)
                    java.io.DataInputStream(input).readFully(bytes)
                    val body=JSONObject(String(bytes,Charsets.UTF_8))
                    posts.add(method+":"+body.getJSONArray("messages").getJSONObject(0).getString("content"))
                    val code=if(count.incrementAndGet()==1) 503 else 200
                    val payload=if(code==503) "{}" else JSONObject().put("choices",JSONArray().put(JSONObject()
                        .put("finish_reason","stop").put("message",JSONObject().put("content","{\"ok\":true}")))).toString()
                    val response=payload.toByteArray(Charsets.UTF_8)
                    val reason=if(code==503) "Service Unavailable" else "OK"
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                        write(response)
                        flush()
                    }
                }
            }
        }
        try {
            var clock=0L
            val client=GroqClient("fixture-only",GroqClient.MODELS.first(),{false},
                openConnection={ URL("http://127.0.0.1:${server.localPort}/story").openConnection() as HttpURLConnection },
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
            serving.get(10,TimeUnit.SECONDS)
            assertEquals(4,count.get())
            assertEquals(1L,JSONObject(java.io.File(root,"b/status.json").readText()).getLong("http_post_attempts"))
        } finally { server.close(); executor.shutdownNow(); root.deleteRecursively() }
    }
}
