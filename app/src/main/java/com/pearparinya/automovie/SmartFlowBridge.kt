package com.pearparinya.automovie

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/** User-controlled handoff only. No Google credentials, generation or video retrieval. */
internal class SmartFlowBridge(private val activity:Activity) {
    data class Prepared(val frame:File,val mime:String,val prompt:String)
    fun prepare(source:File,sceneId:String,prompt:String):Prepared {
        require(prompt.isNotBlank()) { "ยังไม่มี FLOW Prompt ของฉากนี้" }
        require(source.isFile && source.length()>0) { "นำเข้าภาพ START FRAME ของฉากนี้ก่อน" }
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(source.path,bounds)
        require(bounds.outWidth>0 && bounds.outHeight>0) { "อ่านภาพฉากไม่ได้" }
        val mime=bounds.outMimeType
        val ext=when(mime) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> error("รองรับภาพ JPG / PNG / WebP")
        }
        val folder=File(activity.cacheDir,"scene_reference_exports/flow_bridge").apply { mkdirs() }
        val safe=sceneId.replace(Regex("[^A-Za-z0-9_-]"),"_").take(32)
        val frame=File.createTempFile("FLOW_"+safe+"_",".$ext",folder)
        source.copyTo(frame,overwrite=true)
        return Prepared(frame,mime,prompt)
    }
    fun open() {
        activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://flow.google/")))
    }
    fun save(prepared:Prepared) {
        require(Build.VERSION.SDK_INT>=29) { "การบันทึกลงคลังต้องใช้ Android 10 ขึ้นไป" }
        val resolver=activity.contentResolver
        val values=ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,prepared.frame.name)
            put(MediaStore.Images.Media.MIME_TYPE,prepared.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/DIRECTOR X")
            put(MediaStore.Images.Media.IS_PENDING,1)
        }
        val uri=checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)) { "สร้างไฟล์ในคลังไม่ได้" }
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { output -> prepared.frame.inputStream().use { it.copyTo(output) } }
            check(resolver.update(uri,ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING,0) },null,null)==1)
        } catch(e:Exception) { resolver.delete(uri,null,null); throw e }
    }
    fun send(prepared:Prepared) {
        val uri=FileProvider.getUriForFile(activity,activity.packageName+".fileprovider",prepared.frame)
        val intent=Intent(Intent.ACTION_SEND).apply {
            type=prepared.mime
            putExtra(Intent.EXTRA_STREAM,uri)
            putExtra(Intent.EXTRA_TEXT,prepared.prompt)
            clipData=ClipData("FLOW frame",arrayOf(prepared.mime,"text/plain"),ClipData.Item(prepared.prompt,null,null,uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle("SMART FLOW BRIDGE")
            .setMessage("คัดลอก FLOW Prompt แล้ว • Veo 3.1 Lite / 8s / 9:16 / ×1\nเลือก Google Flow ในเมนูแชร์หากมี แล้วตรวจภาพและคำสั่งก่อน Generate\nหากไม่มี Flow ให้บันทึกภาพลงคลังและเปิด Flow")
            .setPositiveButton("แชร์ภาพ + Prompt") { _,_ ->
                runCatching { activity.startActivity(Intent.createChooser(intent,"ส่งไป Google Flow หากรองรับ")) }
                    .onFailure { android.widget.Toast.makeText(activity,"เปิดเมนูแชร์ไม่ได้ • ใช้ SAVE FRAME",android.widget.Toast.LENGTH_LONG).show() }
            }
            .setNeutralButton("บันทึกภาพ + เปิด Flow") { _,_ ->
                runCatching { save(prepared); open() }.onFailure { android.widget.Toast.makeText(activity,it.message ?: "เตรียมภาพหรือเปิด Flow ไม่สำเร็จ",android.widget.Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton("ยกเลิก",null).show()
    }
}
