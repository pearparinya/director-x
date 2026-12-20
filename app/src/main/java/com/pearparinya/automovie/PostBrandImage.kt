package com.pearparinya.automovie

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.abs

/** Imported drafts are private, immutable source bytes. Only verified derivatives can be exported. */
internal object PostBrandImage {
    private const val maxBytes=32*1024*1024
    private const val rendererVersion=2
    private fun digest(file:File)=MasterLibrary.digest(file.readBytes())
    private fun folder(root:File,post:JSONObject):File {
        val id=UUID.fromString(post.getString("id")).toString()
        return File(root,id+"/"+SocialPostContract.contentFingerprint(post))
    }
    private fun dimensions(post:JSONObject):Pair<Int,Int> = SocialPostContract.renderPixels(post.getInt("size"))
    private fun atomicWrite(file:File,text:String) {
        val atomic=AtomicFile(file)
        val out=atomic.startWrite()
        try { out.write(text.toByteArray(Charsets.UTF_8)); atomic.finishWrite(out) }
        catch(e:Exception) { atomic.failWrite(out); throw e }
    }
    private fun validateVersion(dir:File,post:JSONObject):File {
        val meta=JSONObject(File(dir,"evidence.json").readText())
        val original=File(dir,"original")
        val output=File(dir,"credited.png")
        require(meta.getString("fingerprint")==SocialPostContract.contentFingerprint(post) &&
            meta.getString("credit")==SocialPostContract.brandCredit && meta.getInt("renderer") in 1..rendererVersion)
        require(original.isFile && output.isFile && digest(original)==meta.getString("sourceSha256") &&
            digest(output)==meta.getString("outputSha256")) { "ไฟล์ภาพหรือหลักฐานเครดิตเปลี่ยนแปลง" }
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(output.path,bounds)
        val (w,h)=dimensions(post)
        require(bounds.outWidth==w && bounds.outHeight==h && bounds.outMimeType=="image/png")
        return output
    }
    @Synchronized fun verified(root:File,post:JSONObject):File? {
        val dir=folder(root,post)
        val current=File(dir,"current")
        if(!current.isFile) return null
        val hash=AtomicFile(current).readFully().toString(Charsets.UTF_8)
        require(hash.matches(Regex("[0-9a-f]{64}")))
        return validateVersion(File(dir,hash),post)
    }
    @Synchronized fun render(root:File,post:JSONObject,input:InputStream,sourceAlreadyCredited:Boolean=false):File {
        val dir=folder(root,post)
        check(dir.isDirectory || dir.mkdirs())
        val tmp=File(dir,"pending-"+UUID.randomUUID())
        check(tmp.mkdirs())
        try {
            val original=File(tmp,"original")
            original.outputStream().use { out ->
                val buffer=ByteArray(64*1024)
                var total=0L
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    total+=n
                    require(total<=maxBytes) { "ภาพต้นฉบับใหญ่เกิน 32 MB" }
                    out.write(buffer,0,n)
                }
                require(total>0) { "ไม่มีข้อมูลภาพ" }
            }
            val hash=digest(original)
            val dest=File(dir,hash)
            if(dest.isDirectory) {
                val output=validateVersion(dest,post)
                atomicWrite(File(dir,"current"),hash)
                return output
            }
            // Never stamp our own previously exported derivative a second time.
            require(root.walkTopDown().filter { it.isFile && it.name=="evidence.json" }.none {
                runCatching { JSONObject(it.readText()).optString("outputSha256")==hash }.getOrDefault(false)
            }) { "ภาพนี้ผ่านการประทับเครดิตแล้ว กรุณาใช้ภาพต้นฉบับ" }
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(original.path,bounds)
            val (w,h)=dimensions(post)
            require(bounds.outWidth>0 && bounds.outHeight>0 &&
                bounds.outWidth.toLong()*bounds.outHeight<=50_000_000L &&
                bounds.outMimeType in listOf("image/png","image/jpeg","image/webp")) { "รูปภาพไม่รองรับหรือมีขนาดใหญ่เกินไป" }
            require(abs(bounds.outWidth.toDouble()/bounds.outHeight-w.toDouble()/h)<0.015) { "สัดส่วนภาพไม่ตรงกับโพสต์ กรุณาเลือกภาพขนาดที่กำหนด" }
            var sample=1
            while(bounds.outWidth/sample>=w*2 && bounds.outHeight/sample>=h*2) sample*=2
            val src=BitmapFactory.decodeFile(original.path,BitmapFactory.Options().apply { inSampleSize=sample })
                ?: error("อ่านภาพไม่ได้")
            val output=File(tmp,"credited.png")
            val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(bitmap)
                canvas.drawColor(Color.BLACK)
                val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val scale=minOf(w.toFloat()/src.width,h.toFloat()/src.height)
                val sw=src.width*scale
                val sh=src.height*scale
                canvas.drawBitmap(src,null,RectF((w-sw)/2,(h-sh)/2,(w+sw)/2,(h+sh)/2),p)
                if(!sourceAlreadyCredited) {
                    // Integrated small signature: never cover the full width or reserve a new footer.
                    p.color=Color.WHITE
                    p.typeface=Typeface.create("sans-serif",Typeface.NORMAL)
                    p.textAlign=Paint.Align.CENTER
                    p.textSize=minOf(w*0.032f,h*0.026f)
                    val label=SocialPostContract.brandCredit
                    while(p.measureText(label)>w*0.6f) p.textSize*=0.9f
                    p.setShadowLayer(p.textSize*0.09f,0f,p.textSize*0.04f,Color.BLACK)
                    val fm=p.fontMetrics
                    canvas.drawText(label,w/2f,h*0.945f-(fm.ascent+fm.descent)/2f,p)
                }
                output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
            } finally { src.recycle(); bitmap.recycle() }
            File(tmp,"evidence.json").writeText(JSONObject().put("fingerprint",SocialPostContract.contentFingerprint(post))
                .put("sourceSha256",hash).put("outputSha256",digest(output))
                .put("credit",SocialPostContract.brandCredit).put("renderer",rendererVersion)
                .put("creditSource",if(sourceAlreadyCredited) "user_confirmed" else "local_render")
                .put("width",w).put("height",h).toString())
            check(tmp.renameTo(dest)) { "บันทึกภาพพร้อมเครดิตไม่สำเร็จ" }
            val result=validateVersion(dest,post)
            atomicWrite(File(dir,"current"),hash)
            return result
        } finally { if(tmp.exists()) tmp.deleteRecursively() }
    }
}
