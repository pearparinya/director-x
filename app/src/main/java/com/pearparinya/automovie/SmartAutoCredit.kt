package com.pearparinya.automovie

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.security.MessageDigest

/** Local Thai/English OCR, immutable source files and a reusable unobtrusive pixel-renderer. */
internal object SmartAutoCredit {
    private val assets=mapOf("tha" to "ea28de3985668cac00d261c5b91f023ea66e19cd","eng" to "bbef4675053b5b468cdb477053e28b1c698ba08e")
    private fun blobSha(file:File):String {
        val md=MessageDigest.getInstance("SHA-1")
        md.update(("blob "+file.length()+"\u0000").toByteArray(Charsets.UTF_8))
        file.inputStream().use { input ->
            val bytes=ByteArray(65536)
            while(true) { val n=input.read(bytes); if(n<0) break; md.update(bytes,0,n) }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    @Synchronized private fun data(context:Context):File {
        val root=File(context.filesDir,"credit_ocr_v1")
        val dir=File(root,"tessdata").apply { mkdirs() }
        assets.forEach { (lang,sha) ->
            val target=File(dir,"$lang.traineddata")
            if(!target.isFile || blobSha(target)!=sha) {
                val tmp=File.createTempFile("ocr-",".tmp",dir)
                try {
                    context.assets.open("credit_ocr/$lang.traineddata").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    require(blobSha(tmp)==sha) { "ข้อมูล OCR ไม่ตรงต้นฉบับ" }
                    java.nio.file.Files.move(tmp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                } finally { tmp.delete() }
            }
        }
        return root
    }
    class Reader(context:Context):java.io.Closeable {
        private val tess=runCatching { TessBaseAPI() }.getOrElse { throw IllegalStateException("เปิดระบบ OCR ไม่ได้",it) }
        init {
            try { check(tess.init(data(context).path,"tha+eng")) { "เปิด OCR ภาษาไทยไม่ได้" }; tess.setPageSegMode(11) }
            catch(t:Throwable) { tess.recycle(); throw IllegalStateException("เปิดระบบตรวจเครดิตออฟไลน์ไม่ได้",t) }
        }
        fun audit(bitmap:Bitmap,channel:String):CreditTextAudit.Status {
            fun read(image:Bitmap):CreditTextAudit.Status {
                tess.setImage(image)
                return CreditTextAudit.assess(tess.getUTF8Text().orEmpty(),channel)
            }
            val whole=read(bitmap)
            // A second pass on the signature zone helps small Thai type; never add it twice.
            if(whole!=CreditTextAudit.Status.NOT_FOUND) return whole
            val y=(bitmap.height*0.75f).toInt().coerceAtMost(bitmap.height-1)
            val region=Bitmap.createBitmap(bitmap,0,y,bitmap.width,bitmap.height-y)
            return try { read(region) } finally { if(region!==bitmap) region.recycle() }
        }
        fun image(file:File,channel:String):CreditTextAudit.Status {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(file.path,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth.toLong()*bounds.outHeight<=50_000_000L)
            var sample=1
            while(maxOf(bounds.outWidth,bounds.outHeight)/sample>3000) sample*=2
            val bitmap=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply { inSampleSize=sample }) ?: error("อ่านภาพตรวจเครดิตไม่ได้")
            return try { audit(bitmap,channel) } finally { bitmap.recycle() }
        }
        fun video(file:File,channel:String,durationMs:Long?=null,startMs:Long=0,cancelled:()->Boolean={false}):CreditTextAudit.Status {
            val retriever=MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                val duration=durationMs ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: error("ไม่ทราบความยาววิดีโอ")
                require(duration>0)
                val points=listOf(minOf(200L,duration/4),duration/2,(duration-200).coerceAtLeast(0)).distinct()
                return CreditTextAudit.combine(points.map { time ->
                    check(!cancelled())
                    val frame=retriever.getFrameAtTime((startMs+time)*1000,MediaMetadataRetriever.OPTION_CLOSEST) ?: error("อ่านเฟรมตรวจเครดิตไม่ได้")
                    try { audit(frame,channel) } finally { frame.recycle() }
                })
            } finally { retriever.release() }
        }
        override fun close() { tess.recycle() }
    }
    /** Creates an immutable public PNG without touching a reviewed scene or MASTER. */
    @Synchronized fun publishedImage(context:Context,source:File,channel:String):File {
        require(source.isFile && source.length()>0)
        val name=GlobalChannelCredit.channel(channel)
        require(name.isNotBlank())
        val sourceHash=EpisodeMedia.digest(source)
        val channelHash=MessageDigest.getInstance("SHA-256").digest(name.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val root=File(context.filesDir,"published_credit_images/$channelHash").apply { mkdirs() }
        val dest=File(root,sourceHash)
        val output=File(dest,"published.png")
        if(dest.isDirectory) {
            val proof=org.json.JSONObject(File(dest,"evidence.json").readText())
            require(proof.getString("channel")==name && proof.getString("sourceSha256")==sourceHash &&
                proof.getString("outputSha256")==EpisodeMedia.digest(output)) { "ไฟล์เผยแพร่เปลี่ยนหลังตรวจเครดิต" }
            return output
        }
        val tmp=File(root,"pending-"+java.util.UUID.randomUUID()).apply { check(mkdirs()) }
        try {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(source.path,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth.toLong()*bounds.outHeight<=16_000_000L) { "ขนาดภาพไม่รองรับการตรวจเครดิต" }
            val bitmap=BitmapFactory.decodeFile(source.path,BitmapFactory.Options().apply { inMutable=true })
                ?: error("อ่านภาพไม่ได้")
            val rendered=File(tmp,"published.png")
            try {
                Reader(context).use { reader ->
                    if(requiresRender(reader.audit(bitmap,name))) draw(Canvas(bitmap),bitmap.width,bitmap.height,name)
                    require(reader.audit(bitmap,name)==CreditTextAudit.Status.PRESENT) { "เครดิตบนภาพเผยแพร่ยังตรวจไม่ผ่าน" }
                }
                rendered.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                check(EpisodeMedia.digest(source)==sourceHash) { "ภาพต้นฉบับเปลี่ยนระหว่างตรวจ" }
                File(tmp,"evidence.json").writeText(org.json.JSONObject().put("channel",name).put("sourceSha256",sourceHash)
                    .put("outputSha256",EpisodeMedia.digest(rendered)).put("width",bitmap.width).put("height",bitmap.height).toString())
            } finally { bitmap.recycle() }
            check(tmp.renameTo(dest)) { "บันทึกไฟล์เผยแพร่ไม่สำเร็จ" }
            return output
        } finally { tmp.deleteRecursively() }
    }
    fun verifyVideoEvidence(job:File,output:File) {
        val specFile=File(job,"spec.json")
        // Existing Stand remux jobs predate render specs; their download remains available without a credit-verification claim.
        if(!specFile.isFile && job.parentFile?.name=="stand_exports") return
        val spec=org.json.JSONObject(specFile.readText())
        val channel=spec.optString("channel_credit")
        if(channel.isBlank()) return // Never reinterpret historical exports as OCR-verified.
        val evidence=org.json.JSONObject(File(job,"result.json").readText()).getJSONObject("creditEvidence")
        require(evidence.getString("channel")==channel && evidence.getString("method")=="offline_ocr_sampled_frames" &&
            evidence.getString("outputSha256")==EpisodeMedia.digest(output)) { "ไฟล์วิดีโอเปลี่ยนหลังตรวจเครดิต" }
    }
    fun requiresRender(status:CreditTextAudit.Status):Boolean=when(status) {
        CreditTextAudit.Status.PRESENT -> false
        CreditTextAudit.Status.NOT_FOUND -> true
        else -> error("เครดิตซ้ำ ผิดช่อง หรืออ่านไม่ชัด • เก็บต้นฉบับไว้ ไม่ประทับซ้ำ")
    }
    fun draw(canvas:Canvas,w:Int,h:Int,channel:String) {
        val label=GlobalChannelCredit.channel(channel)
        require(label.isNotBlank() && label.length<=120)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.WHITE; typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            textAlign=Paint.Align.CENTER; textSize=minOf(w*0.032f,h*0.026f)
        }
        while(paint.measureText(label)>w*0.6f) paint.textSize*=0.9f
        paint.setShadowLayer(paint.textSize*0.09f,0f,paint.textSize*0.04f,Color.BLACK)
        val fm=paint.fontMetrics
        canvas.drawText(label,w/2f,h*0.945f-(fm.ascent+fm.descent)/2f,paint)
    }
    fun overlay(w:Int,h:Int,channel:String):Bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { draw(Canvas(it),w,h,channel) }
}
