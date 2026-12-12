package com.pearparinya.automovie

import org.json.JSONObject
import org.json.JSONArray

/** Heartbeat measures app liveness/time only. Percent advances only at validated checkpoints. */
internal class StoryJobStatus(previous: JSONObject?, checkpoint: Int,
    private val elapsed: ()->Long={android.os.SystemClock.elapsedRealtime()},
    private val wall: ()->Long={System.currentTimeMillis()}) {
    private val start=elapsed()
    private val prior=(previous?.optLong("elapsed_ms") ?: 0L).coerceAtLeast(0)
    private var requestStart: Long? = null
    private var phaseStart=start
    private val value=JSONObject().put("state","running").put("percent",checkpoint.coerceIn(0,99))
        .put("phase","preparing").put("started_at",previous?.optLong("started_at",wall()) ?: wall())
        .put("request_number",previous?.optLong("request_number") ?: 0L)
        .put("failures",previous?.optJSONArray("failures") ?: JSONArray())
    private val scopes = previous?.optJSONObject("task_metrics")?.let { JSONObject(it.toString()) } ?: JSONObject()
    private var scope = "เตรียมงาน"
    private var stage = "เตรียมงาน"
    private var measuredAt = start

    private fun row(): JSONObject = scopes.optJSONObject(scope) ?: JSONObject().also { scopes.put(scope, it) }

    private fun measure() {
        val now = elapsed()
        val delta = (now - measuredAt).coerceAtLeast(0)
        val row = row()
        row.put("elapsed_ms", row.optLong("elapsed_ms") + delta)
        val times = row.optJSONObject("stages") ?: JSONObject().also { row.put("stages", it) }
        times.put(stage, times.optLong(stage) + delta)
        measuredAt = now
    }

    @Synchronized fun describeRequest(operation: String, bytes: Int) {
        measure()
        stage = operation
        value.put("prompt_bytes", bytes)
    }

    @Synchronized fun beginRequest(provider: StoryProvider, limitMillis: Long) {
        measure()
        val row = row()
        row.put("requests", row.optLong("requests") + 1)
        requestStart = elapsed()
        value.put("request_number", value.optLong("request_number") + 1)
            .put("request_provider", provider.label)
            .put("request_limit_ms", limitMillis)
    }

    @Synchronized fun finishAttempt(result: String) {
        val began = requestStart ?: return
        val row = row()
        val history = row.optJSONArray("recent") ?: JSONArray().also { row.put("recent", it) }
        if (history.length() >= 8) history.remove(0)
        history.put(JSONObject().put("provider", value.optString("request_provider"))
            .put("stage", stage).put("bytes", value.optInt("prompt_bytes"))
            .put("elapsed_ms", (elapsed() - began).coerceAtLeast(0)).put("result", result))
    }

    @Synchronized fun endRequest() {
        measure()
        stage = "ประมวลผล"
        requestStart = null
        value.remove("request_elapsed_ms")
    }

    @Synchronized fun recordFailure(provider: StoryProvider,category: String): JSONObject {
        // Never store provider payload, prompt, story text, or credentials in diagnostics.
        val safe=if(category.matches(Regex("HTTP [1-5][0-9][0-9]( • (invalid_schema|context_length_exceeded|json_validate_failed))?")) ||
            category in setOf("XML ไม่ตรงบท","หมดเวลารอ","TLS ขัดข้อง","เครือข่ายขัดข้อง","ตรวจคำตอบไม่ผ่าน")) category else "ตรวจคำตอบไม่ผ่าน"
        val old=value.getJSONArray("failures"); val next=JSONArray()
        for(i in maxOf(0,old.length()-5) until old.length()) next.put(old.getJSONObject(i))
        next.put(JSONObject().put("provider",provider.label).put("reason",safe))
        value.put("failures",next)
        return snapshot(true)
    }
    @Synchronized fun setTask(message: String) {
        val task=when {
            message.startsWith("Kotlin") -> "Kotlin วางโครงสร้างและตรวจ MASTER"
            message.contains("เลือก MASTER") -> "เลือกตัวละคร"
            message.contains("โครงเรื่อง") -> "วางโครงเรื่อง"
            message.startsWith("เขียน EP") -> message.take(80)
            message.startsWith("บันทึกแล้ว") -> message.take(80)
            else -> null
        }
        measure()
        Regex("บันทึกแล้ว ([0-9]+)/([0-9]+) ซีน").find(message)?.let { match ->
            val done = match.groupValues[1].toIntOrNull() ?: 0
            val total = match.groupValues[2].toIntOrNull() ?: 0
            if (total > 0 && done in 0..total) value.put("validated_scenes", done).put("total_scenes", total)
        }
        if (task != null) {
            value.put("task", task)
            if (!message.startsWith("บันทึกแล้ว")) scope = task
        }
        stage = when {
            message.startsWith("ได้รับคำตอบแล้ว") -> "ตรวจบท"
            message.startsWith("บันทึกแล้ว") -> "บันทึกแล้ว"
            else -> "เตรียมงาน"
        }
    }
    @Synchronized fun update(state: String,percent: Int,message: String,provider: String,phase: String): JSONObject {
        if(value.optString("phase")!=phase || value.optString("provider")!=provider) phaseStart=elapsed()
        value.put("state",state).put("percent",if(state=="complete") 100 else maxOf(value.optInt("percent"),percent.coerceIn(0,99)))
            .put("message",message).put("provider",provider).put("phase",phase).put("updated",wall())
        return snapshot(true)
    }
    @Synchronized fun heartbeat(): JSONObject = snapshot(value.optString("state")=="running")
    private fun snapshot(tick: Boolean): JSONObject {
        if (tick) measure()
        value.put("task_metrics", scopes).put("metric_scope", scope).put("metric_stage", stage)
        if(tick) value.put("elapsed_ms",prior+(elapsed()-start).coerceAtLeast(0))
            .put("phase_elapsed_ms",(elapsed()-phaseStart).coerceAtLeast(0)).put("heartbeat_at",wall())
        requestStart?.let { value.put("request_elapsed_ms", (elapsed() - it).coerceAtLeast(0)) }
        return JSONObject(value.toString())
    }
}

internal object StoryStatusText {
    fun duration(ms: Long): String {
        val seconds=ms.coerceAtLeast(0)/1000
        return "%02d:%02d:%02d".format(java.util.Locale.ROOT,seconds/3600,seconds/60%60,seconds%60)
    }
    fun format(status: JSONObject,alive: Boolean,now: Long=System.currentTimeMillis(),details: Boolean=false): String {
        val state=status.optString("state")
        val running=state=="running" && alive
        val heartbeat=status.optLong("heartbeat_at",status.optLong("updated"))
        val stale=running && heartbeat>0 && now-heartbeat>15_000
        val label=when {
            state=="running" && !alive -> "งานถูกปิด • กดทำต่อจากช่วงที่บันทึกไว้"
            stale -> "สถานะขาดการอัปเดต • ตรวจงานก่อนทำต่อ"
            state=="running" -> when(status.optString("phase")) {
                "requesting" -> "กำลังรอคำตอบ API • ทำต่ออัตโนมัติ"
                "waiting","retry_wait" -> "กำลังพักรอ • ครบเวลาแล้วทำต่อเอง"
                "saved" -> "บันทึกช่วงบทแล้ว • กำลังทำต่อ"
                else -> "กำลังเตรียม / ตรวจบท"
            }
            state=="complete" -> "เสร็จสมบูรณ์"
            state=="awaiting_outline" -> "โครงเรื่องบันทึกแล้ว • กดทำต่อเพื่อเขียนบทอัตโนมัติ"
            state=="paused" -> "หยุดแล้ว • กดทำต่อได้"
            else -> "หยุดเพราะข้อผิดพลาด • ตรวจรายละเอียด"
        }
        val rawProvider=status.optString("provider")
        val visibleProvider=when {
            rawProvider.equals("kotlin",true) -> "งานเดิม (ไม่ใช้ API)"
            rawProvider.equals("cerebras",true) -> "API อัตโนมัติ"
            else -> rawProvider.replaceFirstChar { it.uppercaseChar() }
        }
        val provider=if(status.optBoolean("hybrid") && !rawProvider.equals("kotlin",true)) "HYBRID • $visibleProvider" else visibleProvider
        val time=duration(status.optLong("elapsed_ms"))
        val done=status.optInt("validated_scenes")
        val total=status.optInt("total_scenes")
        val sceneCount=if(total>0) " • $done/$total ซีน" else ""
        val eta=if(running && done>0 && total>done) " • เหลือประมาณ "+duration((status.optLong("elapsed_ms").toDouble()/done*(total-done)).toLong()) else ""
        val phase=if(running && !stale && status.has("request_elapsed_ms")) {
            val api=status.optString("request_provider").let { if(it.equals("cerebras",true)) "API อัตโนมัติ" else it }
            "\n$api • คำขอที่ ${status.optLong("request_number")} ของทั้งเรื่อง • รอครั้งนี้ ${status.optLong("request_elapsed_ms")/1000}/${status.optLong("request_limit_ms")/1000} วินาที"
        } else if(running && !stale) " • ช่วงนี้ ${duration(status.optLong("phase_elapsed_ms"))}" else ""
        val update=if(heartbeat>0) DisplayText.thaiDateTime(heartbeat) else "—"
        val failures=status.optJSONArray("failures")
        val rows=if(failures==null) emptyList() else (0 until failures.length()).mapNotNull { i ->
            failures.optJSONObject(i)?.takeUnless { it.optString("provider").equals("cerebras",ignoreCase=true) }
                ?.let { "${it.optString("provider")}: ${it.optString("reason")}" }
        }
        val history=if(!details || rows.isEmpty()) "" else "\nการลองล่าสุด:\n"+rows.joinToString("\n")
        val counters=if(status.has("http_post_attempts")) "\nEngine ${status.optLong("logical_requests")} คำขอ • HTTP POST ${status.optLong("http_post_attempts")} ครั้ง (รวมลองใหม่)" else ""
        val task=status.optString("task").takeIf { it.isNotBlank() }?.let { "\nขั้นตอน: $it" }.orEmpty()
        val message=if(status.optString("message").contains("cerebras",ignoreCase=true)) "กดทำต่อเพื่อใช้ API ที่ตั้งค่าปัจจุบัน" else status.optString("message")
        val scope = status.optString("metric_scope")
        val metric = status.optJSONObject("task_metrics")?.optJSONObject(scope)
        val measured = if (metric == null || !status.has("request_limit_ms") && status.optLong("request_number") == 0L) "" else buildString {
            append("\n$scope • ${metric.optLong("requests")} คำขอ • ${duration(metric.optLong("elapsed_ms"))}")
            append("\nรวมทั้งเรื่อง ${status.optLong("request_number")} คำขอ")
            if (running) append(" • ${status.optString("metric_stage")}")
            if (details) {
                val times = metric.optJSONObject("stages")
                times?.keys()?.forEach { key -> append("\n$key • ${duration(times.optLong(key))}") }
                val history = metric.optJSONArray("recent")
                if (history != null) for (i in 0 until history.length()) {
                    val attempt = history.getJSONObject(i)
                    val name = attempt.optString("provider")
                    if (!name.equals("cerebras", true)) append("\n$name • ${attempt.optString("stage")} • ${duration(attempt.optLong("elapsed_ms"))} • ${attempt.optInt("bytes")} ไบต์ • ${attempt.optString("result")}")
                }
                if (status.has("prompt_bytes")) append("\nขนาดคำสั่งล่าสุด ${status.optInt("prompt_bytes")} ไบต์")
            }
        }
        return "$provider • ซีนที่ผ่านตรวจ ${status.optInt("percent").coerceIn(0,100)}%\nสถานะ: $label\nใช้เวลา $time$sceneCount$eta$phase$task$counters$measured\n${if(state=="awaiting_outline") "เปิดงานเขียนบท แล้วกดทำต่อ • ใช้โครงเรื่องเดิม ไม่ต้องยืนยันอีก" else message}$history\nอัปเดตล่าสุด: $update"
    }
}
