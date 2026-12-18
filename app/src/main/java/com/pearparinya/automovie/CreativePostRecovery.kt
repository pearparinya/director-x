package com.pearparinya.automovie

import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject

/** Private draft recovery. Never modifies API journals, pending IDs or acceptance state. */
internal object CreativePostRecovery {
    data class Preview(val draft:JSONObject,val issue:String?,val fields:List<String>,val changed:Boolean)
    private data class Base(val binding:String,val draft:JSONObject)
    private fun base(folder:File):Base? {
        val journal=folder.listFiles()?.filter { it.isFile && it.name.startsWith("post-") && it.name.endsWith(".json") }?.singleOrNull() ?: return null
        val bytes=journal.readText()
        val job=JSONObject(bytes)
        val failure=job.optJSONObject("failure2") ?: return null
        if(failure.optString("kind")!="SCHEMA" || !failure.optString("reason").startsWith("ชื่อผู้ใช้ในข้อมูลสาธารณะ:")) return null
        var draft:JSONObject?=null
        for(round in 0..2) {
            val raw=job.optJSONObject("write$round")?.optJSONObject("data") ?: return null
            val prior=if(round>0) job.optJSONObject("failure${round-1}") ?: return null else null
            val list=prior?.optJSONArray("public_fields")
            val fields=if(job.optBoolean("post_metadata_v1") && list!=null)
                (0 until list.length()).map { list.optString(it) }.filter { it in PublicContentPolicy.fields("post") } else emptyList()
            val previous=draft
            val current=if(previous!=null && fields.isNotEmpty()) PublicContentPolicy.repairFields("post",previous,raw,fields)
                else JSONObject(raw.toString())
            if(job.optBoolean("post_metadata_v1")) PublicContentPolicy.repairPostLocally(current)
            else if(job.optBoolean("public_identity_v1")) PublicContentPolicy.normalize("post",current)
            draft=current
        }
        return draft?.let { Base(CreativeMode.digest(bytes),it) }
    }
    private fun validate(base:Base,draft:JSONObject):Preview {
        val fields=PublicContentPolicy.fields("post").filter { PublicContentPolicy.issue(it,draft.optString(it)) }
        val issue=runCatching {
            CreativeSocial.validatePost(draft)
            PublicContentPolicy.requireValid("post",draft)
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        return Preview(draft,issue,fields,base.draft.toString()!=draft.toString())
    }
    private fun current(folder:File,base:Base):Preview {
        val draft=JSONObject(base.draft.toString())
        PublicContentPolicy.repairPostLocally(draft)
        val saved=runCatching { JSONObject(File(folder,"local-post-metadata.json").readText()) }.getOrNull()
        if(saved!=null && saved.optString("binding")==base.binding) {
            val edits=saved.optJSONObject("edits") ?: JSONObject()
            val fields=PublicContentPolicy.fields("post").filter { PublicContentPolicy.issue(it,draft.optString(it)) &&
                (edits.opt(it) as? String)?.let { value -> value.isNotBlank() && !PublicContentPolicy.issue(it,value) }==true }
            return validate(base,PublicContentPolicy.repairFields("post",draft,edits,fields))
        }
        return validate(base,draft)
    }
    fun editable(folder:File):Preview? = base(folder)?.let { current(folder,it) }

    @Synchronized fun edit(folder:File,field:String,value:String):Preview {
        val base=base(folder) ?: error("ไม่พบร่างโพสต์เดิม")
        val preview=current(folder,base)
        require(field in preview.fields) { "เลือกเฉพาะฟิลด์ที่ยังไม่ผ่าน" }
        val clean=value.trim()
        require(clean.isNotBlank() && !PublicContentPolicy.issue(field,clean)) { "ข้อความว่างหรือยังมีชื่อผู้ใช้" }
        val updated=PublicContentPolicy.repairFields("post",preview.draft,JSONObject().put(field,clean),listOf(field))
        CreativeSocial.validatePost(updated)
        // Store only validated owner-free field edits, never an arbitrary replacement draft.
        val edits=JSONObject()
        for(key in PublicContentPolicy.fields("post")) {
            if(PublicContentPolicy.issue(key,base.draft.optString(key)) && !PublicContentPolicy.issue(key,updated.optString(key)) &&
                updated.optString(key).isNotBlank()) edits.put(key,updated.optString(key))
        }
        val target=File(folder,"local-post-metadata.json")
        val tmp=File.createTempFile("metadata-", ".pending",folder)
        try {
            FileOutputStream(tmp).use {
                it.write(JSONObject().put("binding",base.binding).put("edits",edits).toString().toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            check(this.base(folder)?.binding==base.binding) { "จุดทำต่อเปลี่ยน • ไม่บันทึกทับ" }
            check(tmp.renameTo(target)) { "บันทึกร่างส่วนตัวไม่สำเร็จ" }
        } finally { tmp.delete() }
        return current(folder,base)
    }
}
