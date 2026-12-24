package com.pearparinya.automovie

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Publication-only edits never rewrite the approved draft, MASTER or the durable job history. */
internal object ShortPublicMetadata {
    data class View(val title:String,val caption:String,val edited:Boolean=false,val issue:String?=null)

    private fun file(folder:File,draft:JSONObject):File {
        val id=UUID.fromString(draft.getString("id")).toString()
        require(folder.name==id && folder.isDirectory) { "ไม่พบโฟลเดอร์คลิปต้นฉบับ" }
        return File(folder,"public-metadata-v1.json")
    }
    private fun binding(draft:JSONObject):String = CreativeMode.digest(JSONObject()
        .put("id",draft.getString("id")).put("title",draft.getString("title"))
        .put("caption",draft.getString("caption")).put("scenes",draft.getJSONArray("scenes"))
        .put("master",draft.optString("referenceSha256")).toString())
    private fun validate(title:String,caption:String) {
        require(title.length in 1..120 && title.any { it in '\u0E01'..'\u0E5B' }) { "ชื่อเรื่องต้องเป็นภาษาไทย 1–120 ตัวอักษร" }
        require(caption.length in 1..1000 && caption.any { it in '\u0E01'..'\u0E5B' }) { "แคปชั่นต้องเป็นภาษาไทย 1–1,000 ตัวอักษร" }
        PublicContentPolicy.requireValid("short",JSONObject().put("title",title).put("caption",caption))
    }

    @Synchronized fun read(folder:File,draft:JSONObject):View {
        val original=View(draft.optString("title"),draft.optString("caption"))
        return runCatching {
            val target=file(folder,draft)
            if(!target.exists()) return original
            require(target.length() in 1..32_768) { "ขนาดข้อมูลแก้ไขผิดปกติ" }
            val row=JSONObject(target.readText(Charsets.UTF_8))
            require(row.getInt("version")==1 && row.getString("binding")==binding(draft)) { "ข้อมูลแก้ไขไม่ตรงกับคลิปต้นฉบับ" }
            val title=row.getString("title")
            val caption=row.getString("caption")
            validate(title,caption)
            View(title,caption,true)
        }.getOrElse { original.copy(issue=it.message ?: "อ่านข้อมูลแก้ไขไม่ได้") }
    }

    @Synchronized fun save(folder:File,draft:JSONObject,expected:View,title:String,caption:String,now:Long):View {
        val cleanTitle=title.trim()
        val cleanCaption=caption.trim()
        validate(cleanTitle,cleanCaption)
        require(now>0)
        val current=read(folder,draft)
        require(current.issue==null) { "ข้อมูลแก้ไขเดิมอ่านไม่ได้ • เก็บไฟล์เดิมไว้" }
        require(current==expected) { "ข้อมูลเปลี่ยนแล้ว กรุณาเปิดคลิปใหม่" }
        if(current.title==cleanTitle && current.caption==cleanCaption) return current
        val target=file(folder,draft)
        val value=JSONObject().put("version",1).put("binding",binding(draft))
            .put("title",cleanTitle).put("caption",cleanCaption).put("editedAt",now)
        val temporary=File.createTempFile("public-metadata-",".tmp",folder)
        try {
            FileOutputStream(temporary).use { out ->
                out.write(value.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { temporary.delete() }
        return View(cleanTitle,cleanCaption,true)
    }
}
