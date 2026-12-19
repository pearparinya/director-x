package com.pearparinya.automovie

import java.io.File
import java.util.UUID
import org.json.JSONObject

internal class CreativeBudgetExhausted(val step:String,message:String):IllegalStateException(message)

/** Read-only recovery of spent steps, including old journals lacking a terminal index state. */
internal object CreativeBudgetRecovery {
    data class Preview(val step:String,val description:String,val draft:JSONObject?,val validatedDraft:Boolean)
    fun description(step:String,failure:JSONObject?):String =
        "ครบงบ $step • "+(failure?.optString("kind") ?: "API_BUDGET")+" • "+failure?.optString("provider").orEmpty()+
            " • "+failure?.optString("reason").orEmpty().ifBlank {
                if((failure?.optInt("http_status") ?: 0)>0) "HTTP "+failure?.optInt("http_status") else "ตรวจข้อมูล API"
            }+" • เก็บผลเดิมไว้แล้ว"
    fun forIdentity(root:File,identity:String):Preview? = runCatching {
        val parent=File(root,CreativeMode.digest(identity))
        val pointer=JSONObject(File(parent,"pending.json").readText())
        val id=UUID.fromString(pointer.getString("id")).toString()
        preview(File(parent,id))
    }.getOrNull()
    fun preview(folder:File):Preview? {
        val journals=folder.listFiles()?.filter { it.isFile && it.name.matches(Regex("[A-Za-z0-9_.-]+-[a-f0-9]{64}\\.json")) }.orEmpty()
        val results=journals.mapNotNull { file ->
            val job=runCatching { JSONObject(file.readText()) }.getOrNull() ?: return@mapNotNull null
            val step=(0..2).flatMap { listOf("write$it","review$it") }.firstOrNull {
                job.optInt(it+"_calls")>=3 && !job.has(it)
            } ?: return@mapNotNull null
            val round=step.last().digitToInt()
            val exact=job.optJSONObject(step+"_recovery_draft")
            // Legacy rejected review had no effective draft snapshot. Show raw response only,
            // never call it validated/accepted; it can differ from targeted repairs.
            val raw=(round downTo 0).firstNotNullOfOrNull { job.optJSONObject("write$it")?.optJSONObject("data") }
            Preview(step,description(step,job.optJSONObject(step+"_last_error")),exact ?: raw,exact!=null)
        }
        return results.singleOrNull()
    }
}
