package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CancellationException

/** Fixed Groq endpoint; credentials never enter prompts, files, URLs or error messages. */
internal class GroqClient(private val apiKey: String,private val model: String,private val cancelled: () -> Boolean,private val onWait: (Int)->Unit={},private val onRetry: (String)->Unit={},private val automaticRetry: Boolean=true,
    private val openConnection: () -> HttpURLConnection = { URL(ENDPOINT).openConnection() as HttpURLConnection },
    private val pacer: GroqRequestPacer = GroqRequestPacer(),
    private val retry: StoryRequestRetry = StoryRequestRetry()): StoryTextClient {
    @Volatile private var connection: HttpURLConnection?=null
    override fun cancel() { connection?.disconnect() }
    private var connectTimeoutMillis=20000
    private var readTimeoutMillis=120000
    override fun useProposalTimeouts() { connectTimeoutMillis=10000; readTimeoutMillis=25000 }
    override fun useShortTimeouts(totalMillis:Int) {
        require(totalMillis>=2)
        connectTimeoutMillis=minOf(2000,totalMillis/4).coerceAtLeast(1)
        readTimeoutMillis=totalMillis-connectTimeoutMillis
    }
    override fun availableDelayMillis(): Long = pacer.remainingMillis()
    override fun generate(prompt: String,schema: JSONObject): JSONObject = if(automaticRetry) retry.execute(cancelled,onRetry) { generateOnce(prompt,schema) } else generateOnce(prompt,schema)
    private fun generateOnce(prompt: String,schema: JSONObject): JSONObject = AiStatusMonitor.observe("Groq", AiStatusLedger.Work.GENERAL, AiStatusLedger.Stage.PREPARING, AiStatusLedger.Outcome.RESPONSE) {
        generateOnceObserved(prompt,schema)
    }

    private fun generateOnceObserved(prompt: String,schema: JSONObject): JSONObject {
        if(cancelled()) throw CancellationException()
        pacer.await(cancelled,onWait)
        onWait(0)
        val body=request(model,prompt,schema)
        val conn=openConnection()
        connection=conn
        val deadline=StoryConnectionDeadline(conn,connectTimeoutMillis+readTimeoutMillis)
        try {
            conn.requestMethod="POST"; conn.connectTimeout=connectTimeoutMillis; conn.readTimeout=readTimeoutMillis; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Authorization","Bearer $apiKey")
            conn.setRequestProperty("Content-Type","application/json; charset=utf-8"); conn.doOutput=true
            if(cancelled()) throw CancellationException()
            StoryHttpAttempts.record("Groq")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status=conn.responseCode
            if(status !in 200..299) {
                val payload=runCatching { conn.errorStream?.use { input ->
                    val out=java.io.ByteArrayOutputStream(); val bytes=ByteArray(4096)
                    while(out.size()<16384) {
                        if(cancelled()) throw CancellationException()
                        val n=input.read(bytes,0,minOf(bytes.size,16384-out.size())); if(n<0) break
                        out.write(bytes,0,n)
                    }
                    out.toString("UTF-8")
                } }.getOrNull().orEmpty()
                throw failure(status,conn.getHeaderField("Retry-After"),payload)
            }
            val output=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
            conn.inputStream.use { input -> while(true) {
                if(cancelled()) throw CancellationException()
                val n=input.read(buffer); if(n<0) break
                require(output.size()+n<=2_000_000) { "คำตอบ Groq ใหญ่เกินกำหนด" }; output.write(buffer,0,n)
            } }
            if(cancelled()) throw CancellationException()
            deadline.check()
            if(cancelled()) throw CancellationException()
            return parseResponse(JSONObject(output.toString("UTF-8")))
        } catch(e: Exception) { deadline.check(); throw e } finally { deadline.close(); conn.disconnect(); connection=null }
    }
    companion object {
        const val ENDPOINT="https://api.groq.com/openai/v1/chat/completions"
        val MODELS=listOf("openai/gpt-oss-120b","openai/gpt-oss-20b")
        fun strictSchema(schema: JSONObject): JSONObject = JSONObject(schema.toString()).apply {
            if(optString("type")=="object") {
                put("additionalProperties",false)
                val properties=getJSONObject("properties")
                val names=properties.keys().asSequence().toList()
                names.forEach { key -> properties.put(key,strictSchema(properties.getJSONObject(key))) }
                // Groq strict mode requires every declared property to be listed in required.
                put("required",JSONArray(names))
            }
            if(optString("type")=="array") put("items",strictSchema(getJSONObject("items")))
        }
        fun request(model: String,prompt: String,schema: JSONObject): JSONObject {
            require(model in MODELS) { "เลือกโมเดล Groq ที่รองรับ JSON Schema" }
            val match=Regex("Write exactly scenes ([0-9]+) to ([0-9]+)").find(prompt)
            val oneScene=match!=null && match.groupValues[1]==match.groupValues[2]
            return JSONObject().put("model",model).put("stream",false).put("max_completion_tokens",if(schema.getJSONObject("properties").has("outline")) 6144 else if(schema.getJSONObject("properties").has("scenes")) { if(oneScene) 2048 else 3072 } else 4096)
                .put("reasoning_effort","low")
                .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",prompt)))
                .put("response_format",JSONObject().put("type","json_schema").put("json_schema",JSONObject()
                    .put("name","director_story").put("strict",true).put("schema",strictSchema(schema))))
        }
        fun parseResponse(response: JSONObject): JSONObject {
            val choice=response.optJSONArray("choices")?.optJSONObject(0) ?: error("Groq ไม่ส่งบทกลับ")
            val message=choice.getJSONObject("message")
            require(message.optString("refusal").let { it.isBlank() || it=="null" }) { "Groq ปฏิเสธคำขอนี้ กรุณาตรวจแนวคิดเรื่อง" }
            if(choice.optString("finish_reason")=="length") throw InvalidStoryResponse("Groq ส่งคำตอบไม่ครบ")
            require(choice.optString("finish_reason")=="stop") { "Groq ส่งคำตอบไม่ครบ ยังไม่บันทึกช่วงนี้ กดทำต่อได้" }
            return try { JSONObject(message.getString("content")) } catch(_: Exception) { throw InvalidStoryResponse("Groq ไม่ส่ง JSON สมบูรณ์ ยังไม่บันทึกช่วงนี้") }
        }
        /** Classify only known codes; never persist/echo raw provider messages, prompts or failed generations. */
        fun failure(status: Int,retryAfter: String?,payload: String): StoryHttpFailure {
            val error=runCatching { JSONObject(payload).optJSONObject("error") }.getOrNull()
            val code=error?.optString("code").orEmpty()
            val text=error?.optString("message").orEmpty().lowercase(java.util.Locale.ROOT)
            val schemaError=code=="invalid_json_schema" || (code=="invalid_request_error" &&
                text.contains("schema") && text.contains("required") && !text.contains("policy"))
            val detail=if(status==400) when {
                code in setOf("json_validate_failed","context_length_exceeded") -> code
                schemaError -> "invalid_schema"
                else -> ""
            } else ""
            val message=when(detail) {
                "json_validate_failed" -> "Groq สร้าง JSON ไม่ผ่านรูปแบบ (HTTP 400 • json_validate_failed) • ช่วงที่เสร็จบันทึกไว้"
                "context_length_exceeded" -> "คำสั่งเกินขนาดที่โมเดล Groq รับได้ (HTTP 400 • context_length_exceeded) • ช่วงที่เสร็จบันทึกไว้"
                "invalid_schema" -> "Groq ไม่รับรูปแบบข้อมูลคำขอ (HTTP 400 • invalid_schema) • กำลังลองค่ายสำรอง"
                else -> errorFor(status)
            }
            return StoryHttpFailure(status,retryAfter,message,detail)
        }
        fun errorFor(status: Int): String=when(status) {
            400,422 -> "Groq ไม่รับรูปแบบคำขอหรือขนาดคำสั่ง (HTTP $status) ตรวจโมเดล / อัปเดตแอป"
            401,403 -> "Groq API Key ไม่ถูกต้อง หรือบัญชีไม่มีสิทธิ์ใช้โมเดลนี้"
            404 -> "ไม่พบโมเดล Groq นี้ ตรวจตั้งค่า API"
            413 -> "คำสั่งใหญ่เกินโควตา Groq ของบัญชีนี้ งานเดิมบันทึกไว้"
            429 -> "โควตาหรืออัตราเรียก Groq เต็มแล้ว รอให้โควตาคืนแล้วกดทำต่อ ไม่มีการเปลี่ยนโมเดลหรือเปิดแผนเสียเงินอัตโนมัติ"
            in 500..599 -> "บริการ Groq ขัดข้องชั่วคราว (HTTP $status) กดทำต่อภายหลัง"
            else -> "เชื่อมต่อ Groq ไม่สำเร็จ (HTTP $status)"
        }
    }
}

/** Conservative pacing for the free plan; retries are handled separately. */
internal class GroqRequestPacer(private val now: () -> Long={ android.os.SystemClock.elapsedRealtime() },
    private val pause: (Long) -> Unit={ Thread.sleep(it) }) {
    private var next=0L
    fun remainingMillis(): Long = (next-now()).coerceAtLeast(0L)
    fun await(cancelled: () -> Boolean,onWait: (Int)->Unit) {
        var reported=-1
        while(true) {
            if(cancelled()) throw CancellationException()
            val remaining=next-now(); if(remaining<=0) break
            val seconds=((remaining+999)/1000).toInt()
            if(seconds!=reported) { onWait(seconds); reported=seconds }
            pause(minOf(250L,remaining))
        }
        next=now()+65_000L
    }
}
