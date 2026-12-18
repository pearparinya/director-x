package com.pearparinya.automovie

import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/** Process-wide start lock, independent of Activity recreation. */
internal object CreativeExecution {
    private val active=AtomicReference<String?>(null)
    fun start(identity:String)=active.compareAndSet(null,identity)
    fun busy()=active.get()!=null
    fun running(identity:String)=active.get()==identity
    fun finish(identity:String) {
        val owner=active.get()
        if(owner==identity) active.compareAndSet(owner,null)
    }
}

/** Private per-identity index; existing journals and pending pointers remain authoritative. */
internal class CreativeJobIndex(private val root:File) {
    private val index=File(root,"status-v2")
    private fun file(identity:String)=File(index,CreativeMode.digest(identity)+".json")
    private fun read(file:File):JSONObject?=runCatching { JSONObject(file.readText()) }.getOrNull()
    fun rows():List<JSONObject> {
        val entries=index.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.mapNotNull(::read).orEmpty()
        val legacy=read(File(root,"latest-status.json"))
        val old=legacy?.takeIf { l -> l.optString("identity").isNotBlank() && entries.none { it.optString("identity")==l.optString("identity") } }
        return (entries+listOfNotNull(old)).sortedByDescending { it.optLong("updatedAt") }
    }
    @Synchronized fun record(identity:String,state:String,jobId:String?=null,posts:Long?=null,incomplete:Boolean?=null) {
        require(identity.isNotBlank() && state in setOf("running","paused","failed","exhausted","ready","complete"))
        check(index.isDirectory || index.mkdirs())
        val target=file(identity)
        val data=read(target) ?: JSONObject()
        if(jobId!=null && data.optString("jobId")!=jobId) {
            data.remove("posts"); data.remove("incomplete")
        }
        data.put("kind",identity.substringBefore('/')).put("identity",identity).put("state",state)
            .put("mode",CreativeMode.API).put("updatedAt",System.currentTimeMillis())
        if(jobId!=null) data.put("jobId",jobId)
        if(posts!=null) data.put("posts",posts)
        if(incomplete!=null) data.put("incomplete",incomplete)
        val tmp=File.createTempFile("status-", ".pending",index)
        try {
            java.io.FileOutputStream(tmp).use { stream ->
                stream.write(data.toString().toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            check(tmp.renameTo(target)) { "บันทึกสถานะงานไม่สำเร็จ" }
        } finally { tmp.delete() }
    }
    companion object {
        fun label(row:JSONObject,active:Boolean):String=when(row.optString("state")) {
            "running" -> if(active) "กำลังทำงาน" else "หยุดก่อนเสร็จ • เลือกงานเดิมเพื่อทำต่อ"
            "paused" -> "พักงาน • มีจุดทำต่อ"
            "exhausted" -> "ยังไม่ผ่าน • ครบงบซ่อมแล้ว"
            "failed" -> "ยังไม่ผ่าน • เลือกงานเดิมเพื่อทำต่อ"
            "ready" -> "ผ่านตรวจแล้ว • ยังไม่ได้นำผลไปใช้"
            "complete" -> "งานเสร็จแล้ว"
            else -> "ไม่ทราบสถานะ"
        }
        fun name(row:JSONObject):String=when(row.optString("kind")) {
            "short" -> "คลิปสั้น"
            "post" -> "ภาพโพสต์"
            "seo" -> "ข้อมูลเผยแพร่"
            "cast" -> "ตัวละคร"
            else -> "งานสร้างสรรค์"
        }
    }
}
