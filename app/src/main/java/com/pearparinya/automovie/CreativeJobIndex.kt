package com.pearparinya.automovie

import org.json.JSONObject
import java.io.File
import java.util.UUID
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
        val known=entries+listOfNotNull(old)
        val indexed=known.map { CreativeMode.digest(it.optString("identity")) }.toSet()
        // Old 7.59 journals predate the status index; never guess their original identity or duration.
        val unindexed=root.listFiles()?.filter { it.isDirectory && it.name.matches(Regex("[a-f0-9]{64}")) && it.name !in indexed }
            ?.mapNotNull { parent ->
                val id=read(File(parent,"pending.json"))?.optString("id") ?: return@mapNotNull null
                val folder=legacyFolder(root,"legacy-short/"+parent.name+"/"+id) ?: return@mapNotNull null
                JSONObject().put("kind","legacy-short").put("identity","legacy-short/"+parent.name+"/"+id)
                    .put("jobId",id).put("state","legacy").put("updatedAt",File(parent,"pending.json").lastModified())
            }.orEmpty()
        return (known+unindexed).map { row ->
            if(row.optString("state") in setOf("running","paused","failed","budget_exhausted") &&
                !CreativeExecution.running(row.optString("identity")) &&
                CreativeBudgetRecovery.forIdentity(root,row.optString("identity"))!=null)
                JSONObject(row.toString()).put("state","budget_exhausted") else row
        }.sortedByDescending { it.optLong("updatedAt") }
    }
    @Synchronized fun record(identity:String,state:String,jobId:String?=null,posts:Long?=null,incomplete:Boolean?=null) {
        require(identity.isNotBlank() && state in setOf("running","paused","failed","exhausted","budget_exhausted","ready","complete"))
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
        fun legacyFolder(root:File,identity:String):File?=runCatching {
            val parts=identity.split("/")
            require(parts.size==3 && parts[0]=="legacy-short" && parts[1].matches(Regex("[a-f0-9]{64}")))
            val id=UUID.fromString(parts[2]).toString()
            require(id==parts[2])
            val parent=File(root,parts[1]).canonicalFile
            require(parent.parentFile==root.canonicalFile)
            val pointer=JSONObject(File(parent,"pending.json").readText())
            require(pointer.getString("id")==id)
            val folder=File(parent,id).canonicalFile
            require(folder.parentFile==parent && folder.isDirectory)
            require(folder.listFiles()?.any { it.isFile && it.name.startsWith("short-") && it.name.endsWith(".json") }==true)
            folder
        }.getOrNull()
        fun label(row:JSONObject,active:Boolean):String=when(row.optString("state")) {
            "running" -> if(active) "กำลังทำงาน" else "หยุดก่อนเสร็จ • เลือกงานเดิมเพื่อทำต่อ"
            "legacy" -> "ร่างเดิมก่อนมีทะเบียน • ตรวจในเครื่อง"
            "paused" -> "พักงาน • มีจุดทำต่อ"
            "exhausted" -> "ยังไม่ผ่าน • ครบงบซ่อมแล้ว"
            "budget_exhausted" -> "ครบงบ API ขั้นตอนนี้ • เปิดร่างเดิมได้ ไม่ส่ง API เพิ่ม"
            "failed" -> "ยังไม่ผ่าน • เลือกงานเดิมเพื่อทำต่อ"
            "ready" -> "ผ่านตรวจแล้ว • ยังไม่ได้นำผลไปใช้"
            "complete" -> "งานเสร็จแล้ว"
            else -> "ไม่ทราบสถานะ"
        }
        fun name(row:JSONObject):String=when(row.optString("kind")) {
            "legacy-short" -> "คลิปสั้นเดิม"
            "short" -> "คลิปสั้น"
            "post" -> "ภาพโพสต์"
            "seo" -> "ข้อมูลเผยแพร่"
            "cast" -> "ตัวละคร"
            else -> "งานสร้างสรรค์"
        }
    }
}
