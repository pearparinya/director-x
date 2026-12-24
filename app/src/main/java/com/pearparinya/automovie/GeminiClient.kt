package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CancellationException

internal class GeminiClient(private val apiKey: String, private val model: String, private val cancelled: () -> Boolean,private val onRetry: (String)->Unit={},private val automaticRetry: Boolean=true,
    private val openConnection: () -> HttpURLConnection = { URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection }): StoryTextClient {
    @Volatile private var connection: HttpURLConnection?=null
    override fun cancel() { connection?.disconnect() }
    private var connectTimeoutMillis=20000
    private var readTimeoutMillis=180000
    private var shortTimeoutMillis:Int?=null
    override fun useProposalTimeouts() { shortTimeoutMillis=null; connectTimeoutMillis=10000; readTimeoutMillis=25000 }
    override fun useShortTimeouts(totalMillis:Int) {
        require(totalMillis>=2)
        shortTimeoutMillis=totalMillis
        connectTimeoutMillis=minOf(2000,totalMillis/4).coerceAtLeast(1)
        readTimeoutMillis=totalMillis-connectTimeoutMillis
    }
    override fun availableDelayMillis(): Long = GeminiPacing.delayMillis(apiKey)
    override fun generate(prompt: String,schema: JSONObject): JSONObject = if(automaticRetry) StoryRequestRetry().execute(cancelled,onRetry) { generateOnce(prompt,schema) } else generateOnce(prompt,schema)
    fun generateWithImages(prompt: String, schema: JSONObject, images: List<Pair<String,java.io.File>>): JSONObject {
        require(images.isNotEmpty() && images.size<=8) { "ต้องมีภาพ MASTER ที่ตรวจได้ 1–8 ภาพ" }
        require(images.map { it.first.lowercase() }.distinct().size==images.size) { "รหัส MASTER ซ้ำกัน" }
        return generateOnce(prompt,schema,images)
    }
    private fun generateOnce(prompt: String,schema: JSONObject,images: List<Pair<String,java.io.File>> = emptyList()): JSONObject = AiStatusMonitor.observe("Gemini", AiStatusLedger.Work.GENERAL, AiStatusLedger.Stage.PREPARING, AiStatusLedger.Outcome.RESPONSE) {
        generateOnceObserved(prompt,schema,images)
    }

    private fun generateOnceObserved(prompt: String,schema: JSONObject,images: List<Pair<String,java.io.File>> = emptyList()): JSONObject {
        if(cancelled()) throw CancellationException()
        val shortDeadline=shortTimeoutMillis?.let { android.os.SystemClock.elapsedRealtime()+it } ?: Long.MAX_VALUE
        require(Regex("gemini-[a-zA-Z0-9.-]+").matches(model))
        val parts=JSONArray().put(JSONObject().put("text",prompt))
        val digests=if(images.isEmpty()) emptyMap() else ReferenceSnapshot.capture(images)
        var total=0L
        for((id,file) in images) {
            require(file.isFile && file.length() in 1..5_000_000L) { "ไม่พบ MASTER หรือภาพใหญ่เกิน 5 MB: $id" }
            total+=file.length()
            require(total<=15_000_000L) { "ภาพ MASTER รวมเกิน 15 MB กรุณาลดขนาดไฟล์" }
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeFile(file.path,bounds)
            val mime=bounds.outMimeType
            require(bounds.outWidth>0 && bounds.outHeight>0 && mime in listOf("image/jpeg","image/png","image/webp")) { "เปิดภาพ MASTER ไม่ได้หรือชนิดภาพไม่รองรับ: $id" }
            val bytes=file.readBytes()
            require(MasterLibrary.digest(bytes)==digests[id]) { "ไฟล์ MASTER เปลี่ยนระหว่างเตรียมส่ง: $id" }
            parts.put(JSONObject().put("text","MASTER ID: $id. The following image belongs only to this character."))
            parts.put(JSONObject().put("inlineData",JSONObject().put("mimeType",mime).put("data",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP))))
        }
        val body=JSONObject().put("contents",JSONArray().put(JSONObject().put("role","user").put("parts",parts)))
            .put("generationConfig",JSONObject().put("responseMimeType","application/json").put("responseJsonSchema",schema)
                .put("maxOutputTokens",16384))
        GeminiPacing.acquire(apiKey,cancelled,shortDeadline)
        var conn: HttpURLConnection?=null
        var deadline: StoryConnectionDeadline?=null
        try {
            conn=openConnection()
            connection=conn
            val remaining=if(shortDeadline==Long.MAX_VALUE) (connectTimeoutMillis+readTimeoutMillis).toLong()
                else shortDeadline-android.os.SystemClock.elapsedRealtime()
            if(remaining<2) throw java.net.SocketTimeoutException("Gemini request deadline exceeded")
            val connect=minOf(connectTimeoutMillis,(remaining-1).toInt())
            val read=minOf(readTimeoutMillis,(remaining-connect).toInt())
            deadline=StoryConnectionDeadline(conn,connect+read)
            conn.requestMethod="POST"; conn.connectTimeout=connect; conn.readTimeout=read; conn.instanceFollowRedirects=false
            conn.setRequestProperty("x-goog-api-key",apiKey); conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
            conn.doOutput=true
            StoryHttpAttempts.record("Gemini")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status=conn.responseCode
            if(status==429) GeminiPacing.on429(apiKey,conn.getHeaderField("Retry-After"))
            if(status !in 200..299) throw StoryHttpFailure(status,conn.getHeaderField("Retry-After"),errorFor(status))
            val bytes=conn.inputStream.use { it.readBytesBounded(2_000_000) }
            if(cancelled()) throw CancellationException()
            deadline?.check()
            return parseResponse(JSONObject(String(bytes,Charsets.UTF_8)))
        } catch(e: Exception) { deadline?.check(); throw e } finally { deadline?.close(); conn?.disconnect(); connection=null; GeminiPacing.release() }
    }
    private fun java.io.InputStream.readBytesBounded(limit: Int): ByteArray {
        val output=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
        while(true) { if(cancelled()) throw CancellationException(); val count=read(buffer); if(count<0) break
            require(output.size()+count<=limit) { "คำตอบใหญ่เกินกำหนด กรุณาลองช่วงนี้ใหม่" }; output.write(buffer,0,count) }
        return output.toByteArray()
    }
    companion object {
        fun errorFor(status: Int): String = when(status) {
            400 -> "Gemini ไม่รับรูปแบบคำขอหรือโมเดลนี้ กรุณาตรวจชื่อโมเดล / อัปเดตแอป"
            401,403 -> "API Key ไม่ถูกต้อง หรือบัญชีไม่มีสิทธิ์ใช้โมเดลนี้ ตรวจคีย์และสิทธิ์ใน AI Studio"
            404 -> "ไม่พบโมเดลนี้ กรุณาแก้ชื่อโมเดลในตั้งค่า Gemini"
            429 -> "โควตาหรืออัตราเรียก Gemini เต็มแล้ว งานที่เสร็จบันทึกไว้ กดทำต่อภายหลัง ไม่มีการเปลี่ยนไปใช้โมเดลอื่นอัตโนมัติ"
            in 500..599 -> "บริการ Gemini ขัดข้องชั่วคราว กดทำต่อภายหลัง"
            else -> "เชื่อมต่อ Gemini ไม่สำเร็จ (HTTP $status)"
        }
        fun parseResponse(response: JSONObject): JSONObject {
            require(response.optJSONObject("promptFeedback")?.optString("blockReason").isNullOrBlank()) { "Gemini ไม่รับคำขอนี้ กรุณาตรวจแนวคิดเรื่อง ไม่มีการเปลี่ยนคำเพื่อเลี่ยงข้อจำกัด" }
            val candidate=response.optJSONArray("candidates")?.optJSONObject(0) ?: error("Gemini ไม่ส่งบทกลับ กรุณาลองใหม่")
            if(candidate.optString("finishReason")=="MAX_TOKENS") throw InvalidStoryResponse("Gemini ส่งคำตอบไม่ครบ")
            require(candidate.optString("finishReason")=="STOP") { "Gemini ส่งคำตอบไม่ครบหรือหยุดคำขอ ยังไม่บันทึกช่วงนี้ กดทำต่อเพื่อลองใหม่" }
            val parts=candidate.getJSONObject("content").getJSONArray("parts")
            val text=(0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            return try { JSONObject(text) } catch(_: Exception) { throw InvalidStoryResponse("คำตอบ Gemini ไม่ใช่ JSON สมบูรณ์ ยังไม่บันทึกช่วงนี้") }
        }
    }
}

/** Disconnect a request even when the peer keeps sending small packets. */
internal class StoryConnectionDeadline(private val connection: HttpURLConnection, timeoutMillis: Int): java.io.Closeable {
    private val expires=System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMillis.toLong())
    private val expired=java.util.concurrent.atomic.AtomicBoolean(false)
    private val task=scheduler.schedule({ expired.set(true); connection.disconnect() },timeoutMillis.toLong(),java.util.concurrent.TimeUnit.MILLISECONDS)
    fun check() { if(expired.get() || System.nanoTime()-expires>=0) throw java.net.SocketTimeoutException("API request deadline exceeded") }
    override fun close() { task.cancel(false) }
    companion object {
        private val scheduler=java.util.concurrent.ScheduledThreadPoolExecutor(2) { runnable -> Thread(runnable,"story-api-deadline").apply { isDaemon=true } }.apply { removeOnCancelPolicy=true }
    }
}
