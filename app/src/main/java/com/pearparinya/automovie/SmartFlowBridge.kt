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
    fun prepare(source:File,sceneId:String,prompt:String):Prepared = AiStatusMonitor.observe("Kotlin", AiStatusLedger.Work.FLOW, AiStatusLedger.Stage.PROCESSING, AiStatusLedger.Outcome.COMPLETED) {
        prepareObserved(source,sceneId,prompt)
    }

    private fun prepareObserved(source:File,sceneId:String,prompt:String):Prepared {
        require(prompt.isNotBlank()) { "ยังไม่มีคำสั่งวิดีโอของฉากนี้" }
        require(source.isFile && source.length()>0) { "นำเข้าภาพเริ่มต้นของฉากนี้ก่อน" }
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
    companion object {
        const val FLOW_PACKAGE="com.google.android.apps.labs.whisk"
        const val FLOW_URL="https://flow.google/"
    }
    fun launchIntent():Intent? = activity.packageManager.getLaunchIntentForPackage(FLOW_PACKAGE)
    fun canShare(intent:Intent):Boolean = activity.packageManager.queryIntentActivities(
        Intent(intent).setPackage(FLOW_PACKAGE),android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
    ).isNotEmpty()
    fun open() {
        val launch=launchIntent()
        if(launch!=null && runCatching { activity.startActivity(launch) }.isSuccess) return
        activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(FLOW_URL)))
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
    fun shareIntent(prepared:Prepared):Intent {
        val uri=FileProvider.getUriForFile(activity,activity.packageName+".fileprovider",prepared.frame)
        return Intent(Intent.ACTION_SEND).apply {
            type=prepared.mime
            putExtra(Intent.EXTRA_STREAM,uri)
            putExtra(Intent.EXTRA_TEXT,prepared.prompt)
            clipData=ClipData("FLOW frame",arrayOf(prepared.mime,"text/plain"),ClipData.Item(prepared.prompt,null,null,uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    fun send(prepared:Prepared) {
        check(!activity.isFinishing && !activity.isDestroyed) { "หน้าจอปิดแล้ว กรุณาเปิดฉากใหม่" }
        val intent=shareIntent(prepared)
        val direct=canShare(intent)
        val installed=launchIntent()!=null
        val status=if(direct) "พบแอป Flow ที่รับภาพได้ แต่ยังไม่ยืนยันว่าจะรับคำสั่งด้วย"
            else if(installed) "พบแอป Flow แต่ต้องนำเข้าภาพด้วยตนเอง"
            else "ไม่พบแอป Flow • ต้องนำเข้าภาพผ่านเว็บไซต์"
        val dialog=androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle("เตรียมภาพและส่งไป Flow")
            .setMessage("$status\nคัดลอกคำสั่งแล้ว • หากคำสั่งไม่ปรากฏ ให้วางจากคลิปบอร์ด\nตั้งค่า Veo 3.1 Lite / 8 วินาที / 9:16 / 1 คลิปใน Flow เอง แล้วตรวจภาพและคำสั่งก่อนสร้างวิดีโอ")
            .setPositiveButton(if(direct) "ส่งไป Flow" else "บันทึกภาพ + เปิด Flow") { _,_ ->
                runCatching {
                    if(direct) activity.startActivity(Intent(intent).setPackage(FLOW_PACKAGE))
                    else { save(prepared); open() }
                }.onFailure { android.widget.Toast.makeText(activity,it.message ?: "ส่งไม่ได้ • ใช้เมนูบันทึกภาพลงเครื่อง",android.widget.Toast.LENGTH_LONG).show() }
            }
            .setNeutralButton(if(direct) "บันทึกภาพ + เปิด Flow" else "เปิด Flow เท่านั้น") { _,_ ->
                runCatching { if(direct) save(prepared); open() }.onFailure { android.widget.Toast.makeText(activity,it.message ?: "เตรียมภาพหรือเปิด Flow ไม่สำเร็จ",android.widget.Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton("ยกเลิก",null).show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
            setColor(android.graphics.Color.rgb(12,29,54)); cornerRadius=16f
            setStroke(2,android.graphics.Color.rgb(245,212,154))
        })
        dialog.findViewById<android.widget.TextView>(android.R.id.message)?.setTextColor(android.graphics.Color.WHITE)
        for(which in listOf(-1,-2,-3)) dialog.getButton(which)?.setTextColor(android.graphics.Color.rgb(245,212,154))
    }
}
