package com.pearparinya.automovie

import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject

/** Private draft recovery. Never modifies API journals, pending IDs or acceptance state. */
internal object CreativePostRecovery {
    data class Preview(val draft:JSONObject,val issue:String?,val fields:List<String>,val changed:Boolean)
    private data class Base(val binding:String,val draft:JSONObject,val novelty:List<JSONObject>?,val noveltyRejected:Boolean)
    private fun base(folder:File):Base? {
        val journal=folder.listFiles()?.filter { it.isFile && it.name.startsWith("post-") && it.name.endsWith(".json") }?.singleOrNull() ?: return null
        val bytes=journal.readText()
        val job=JSONObject(bytes)
        val conflict=runCatching { JSONObject(File(folder,"local-post-novelty-conflict.json").readText()) }.getOrNull()
        if(conflict!=null && conflict.optString("binding")==CreativeMode.digest(bytes))
            conflict.optJSONObject("draft")?.let { return Base(CreativeMode.digest(bytes),it,null,true) }
        val failure=job.optJSONObject("failure2") ?: return null
        val noveltyRejected=SocialPostContract.isNoveltyFailure(failure.optString("reason"))
        if(failure.optString("kind") !in setOf("SCHEMA","NOVELTY")) return null
        val noveltyFile=File(folder,"input-post-novelty.json")
        val novelty=if(noveltyFile.isFile) {
            val rows=org.json.JSONArray(JSONObject(noveltyFile.readText()).getString("value"))
            (0 until rows.length()).map { rows.getJSONObject(it) }
        } else null
        var draft:JSONObject?=null
        for(round in 0..2) {
            val raw=job.optJSONObject("write$round")?.optJSONObject("data") ?: return null
            val prior=if(round>0) job.optJSONObject("failure${round-1}") ?: return null else null
            val list=prior?.optJSONArray("public_fields")
            val fields=if(job.optBoolean("post_metadata_v1") && list!=null)
                (0 until list.length()).map { list.optString(it) }.filter { it in PublicContentPolicy.fields("post") } else emptyList()
            val schemaRows=prior?.optJSONArray("post_fields")
            val schemaFields=if(job.optBoolean("post_schema_v1") && schemaRows!=null)
                (0 until schemaRows.length()).map { schemaRows.optString(it) }.filter { it in CreativeSocial.postFields } else emptyList()
            val previous=draft
            val current=when {
                previous!=null && schemaFields.isNotEmpty() -> CreativeSocial.repairPostFields(previous,raw,schemaFields)
                previous!=null && fields.isNotEmpty() -> PublicContentPolicy.repairFields("post",previous,raw,fields)
                else -> JSONObject(raw.toString())
            }
            if(job.optBoolean("post_metadata_v1")) PublicContentPolicy.repairPostLocally(current)
            else if(job.optBoolean("public_identity_v1")) PublicContentPolicy.normalize("post",current)
            draft=current
        }
        return draft?.let { Base(CreativeMode.digest(bytes),it,novelty,noveltyRejected) }
    }
    private fun issues(draft:JSONObject):List<String> =
        (CreativeSocial.postSchemaIssues(draft).map { it.field }+
            PublicContentPolicy.fields("post").filter { PublicContentPolicy.issue(it,draft.optString(it)) }).distinct()
    private fun allowed(base:Base):List<String> = CreativeSocial.postRepairFields(issues(base.draft))
    private fun validate(base:Base,draft:JSONObject):Preview {
        val fields=issues(draft)
        val issue=runCatching {
            CreativeSocial.validatePost(draft)
            PublicContentPolicy.requireValid("post",draft)
            if(base.noveltyRejected) error(SocialPostContract.NOVELTY_FAILURE)
            if(base.novelty!=null) SocialPostContract.requireNovel(draft,base.novelty)
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        return Preview(draft,issue,fields,base.draft.toString()!=draft.toString())
    }
    private fun current(folder:File,base:Base):Preview {
        val draft=JSONObject(base.draft.toString())
        PublicContentPolicy.repairPostLocally(draft)
        val saved=runCatching { JSONObject(File(folder,"local-post-metadata.json").readText()) }.getOrNull()
        if(saved!=null && saved.optString("binding")==base.binding) {
            val edits=saved.optJSONObject("edits") ?: JSONObject()
            val fields=allowed(base).filter { field ->
                (edits.opt(field) as? String)?.let { value -> value.isNotBlank() &&
                    (field !in PublicContentPolicy.fields("post") || !PublicContentPolicy.issue(field,value)) }==true
            }
            return validate(base,CreativeSocial.repairPostFields(draft,edits,fields))
        }
        return validate(base,draft)
    }
    fun editable(folder:File):Preview? = base(folder)?.let { current(folder,it) }

    @Synchronized fun edit(folder:File,field:String,value:String):Preview {
        val base=base(folder) ?: error("ไม่พบร่างโพสต์เดิม")
        val preview=current(folder,base)
        require(field in preview.fields) { "เลือกเฉพาะฟิลด์ที่ยังไม่ผ่าน" }
        val clean=value.trim()
        require(clean.isNotBlank() && (field !in PublicContentPolicy.fields("post") || !PublicContentPolicy.issue(field,clean))) { "ข้อความว่างหรือยังมีชื่อผู้ใช้" }
        val updated=CreativeSocial.repairPostFields(preview.draft,JSONObject().put(field,clean),listOf(field))
        require(field !in issues(updated)) { CreativeSocial.postSchemaIssues(updated).filter { it.field==field }.joinToString(" • ") { it.label }.ifBlank { "ข้อมูลฟิลด์นี้ยังไม่ผ่าน" } }
        // Allow sequential targeted edits while the overall draft stays blocked until all checks pass.
        val edits=JSONObject()
        for(key in allowed(base)) {
            val value=updated.opt(key) as? String ?: continue
            if(value.isNotBlank() && value!=base.draft.opt(key) && key !in issues(updated)) edits.put(key,value)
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
