package com.pearparinya.automovie

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import android.graphics.Bitmap
import androidx.media3.transformer.*
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.UUID

/** Foreground export: survives switching apps; a killed process is reported as interrupted. */
class EpisodeRenderService : Service() {
    companion object {
        @Volatile var running=false
        private const val CHANNEL="episode_render"
        private const val ID=159
        const val CANCEL="cancel"
    }
    private val handler=Handler(Looper.getMainLooper())
    private var transformer: Transformer?=null
    private var wakeLock: PowerManager.WakeLock?=null
    @Volatile private var cancelled=false
    private lateinit var job: File
    private lateinit var spec: JSONObject
    private lateinit var output: File
    private var creditOverlay:Bitmap?=null
    private var finishMonitor: ((AiStatusLedger.Outcome) -> Unit)? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if(intent?.action==CANCEL) { if(::job.isInitialized) { if(intent.getStringExtra("job")==job.path) cancel() } else stopSelf(); return START_NOT_STICKY }
        if(running || intent==null) { if(!running) stopSelf(); return START_NOT_STICKY }
        val path=intent.getStringExtra("job") ?: return START_NOT_STICKY
        job=File(path)
        require(job.canonicalPath.startsWith(filesDir.canonicalPath+File.separator))
        spec=JSONObject(File(job,"spec.json").readText()); output=File(job,"output.mp4")
        running=true; cancelled=false
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"รวมหนัง EP",NotificationManager.IMPORTANCE_LOW))
        val type=if(Build.VERSION.SDK_INT>=35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else if(Build.VERSION.SDK_INT>=29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        if(Build.VERSION.SDK_INT>=29) startForeground(ID,notification("กำลังเตรียมคลิป",0),type) else startForeground(ID,notification("กำลังเตรียมคลิป",0))
        wakeLock=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DIRECTORX:EpisodeRender").apply { acquire(30*60*1000L) }
        finishMonitor = AiStatusMonitor.beginDetached("Kotlin • Android Media3", AiStatusLedger.Work.MEDIA, AiStatusLedger.Stage.PROCESSING)
        writeStatus("preparing",0,"กำลังเตรียมคลิป")
        Thread {
            try {
                val clips=spec.getJSONArray("clips")
                val copy=JSONArray()
                for(i in 0 until clips.length()) {
                    check(!cancelled); val src=File(clips.getString(i)); val dst=File(job,"inputs/$i.mp4").apply { parentFile!!.mkdirs() }; src.copyTo(dst)
                    copy.put(dst.path)
                }
                val cover=if(spec.has("music")) File(job,"inputs/music") else File(job,"cover.png")
                if(spec.optBoolean("short_social")) {
                    val hashes=spec.getJSONArray("short_hashes")
                    require(hashes.length()==copy.length())
                    require(copy.length() in listOf(1,2,4) && spec.getLong("duration_ms")==copy.length()*8000L)
                    for(i in 0 until copy.length()) {
                        val clip=File(copy.getString(i))
                        require(EpisodeMedia.digest(clip)==hashes.getString(i)) { "คลิปเปลี่ยนระหว่างเตรียมงาน" }
                        require(EpisodeMedia.inspect(clip).durationMs>=8000) { "คลิปสั้นกว่า 8 วินาที" }
                    }
                } else if(spec.optBoolean("stand_video")) {
                    val hashes=spec.getJSONArray("stand_hashes")
                    require(copy.length()>0 && hashes.length()==copy.length())
                    for(i in 0 until copy.length()) require(EpisodeMedia.digest(File(copy.getString(i)))==hashes.getString(i)) { "คลิปสแตนด์เปลี่ยนระหว่างเตรียมงาน" }
                } else File(if(spec.has("music")) spec.getString("music") else spec.getString("cover")).copyTo(cover)
                if(spec.has("music")) for(i in 0 until copy.length()) {
                    require(EpisodeMedia.inspect(File(copy.getString(i))).durationMs >= spec.getJSONArray("trims").getLong(i)) { "คลิป SC${i+1} สั้นกว่าช่วงที่ต้องใช้" }
                }
                spec.optJSONArray("input_hashes")?.let { hashes ->
                    require(hashes.length()==copy.length()+1) { "รายการตรวจไฟล์ไม่ครบ" }
                    require(EpisodeMedia.digest(cover)==hashes.getString(0)) { "ปกเปลี่ยนระหว่างเตรียมงาน กรุณารวมใหม่" }
                    for(i in 0 until copy.length()) require(EpisodeMedia.digest(File(copy.getString(i)))==hashes.getString(i+1)) { "คลิปเปลี่ยนระหว่างเตรียมงาน กรุณารวมใหม่" }
                }
                val channel=spec.optString("channel_credit")
                if(channel.isNotBlank()) {
                    handler.post { if(!cancelled) writeStatus("preparing",0,"กำลังตรวจเครดิตบนไฟล์จริงแบบออฟไลน์") }
                    SmartAutoCredit.Reader(this).use { reader ->
                        val repairs=JSONArray()
                        if(!spec.optBoolean("short_social") && !spec.optBoolean("stand_video") && !spec.has("music"))
                            spec.put("credit_cover_repair",SmartAutoCredit.requiresRender(reader.image(cover,channel)))
                        for(i in 0 until copy.length()) {
                            check(!cancelled)
                            val duration=when {
                                spec.optBoolean("short_social") -> 8000L
                                spec.has("music") -> spec.getJSONArray("trims").getLong(i)
                                else -> null
                            }
                            repairs.put(SmartAutoCredit.requiresRender(reader.video(File(copy.getString(i)),channel,duration) { cancelled }))
                        }
                        require(!spec.optBoolean("lossless") || (0 until repairs.length()).none { repairs.getBoolean(it) }) {
                            "คลิปขาดเครดิต • เลือกรวมคุณภาพสูงเพื่อซ่อมโดยไม่แก้ไฟล์ต้นฉบับ"
                        }
                        spec.put("credit_repairs",repairs)
                    }
                }
                spec.put("copies",copy)
                if(spec.optBoolean("stand_video") && (0 until copy.length()).none { spec.getJSONArray("credit_repairs").getBoolean(it) }) {
                    // Already credited: preserve the original strict packet-copy path.
                    EpisodeMedia.remux((0 until copy.length()).map { File(copy.getString(it)) },output,{ cancelled }) { value ->
                        handler.post { if(!cancelled) writeStatus("rendering",value,"ต่อคลิปที่มีเครดิตถูกต้องโดยไม่เข้ารหัสใหม่") }
                    }
                    completeOutput(copy)
                } else handler.post { if(!cancelled) runExport(cover,copy) }
            } catch(e: Exception) { handler.post { fail(e) } }
        }.start()
        return START_NOT_STICKY
    }
    private fun notification(text: String, progress: Int): Notification {
        val cancel=PendingIntent.getService(this,1,Intent(this,EpisodeRenderService::class.java).setAction(CANCEL).putExtra("job",job.path),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open=PendingIntent.getActivity(this,0,Intent(this,StudioActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("DIRECTOR X • EP ${spec.optInt("ep")}").setContentText(text).setContentIntent(open).setOngoing(true).setProgress(100,progress,progress==0).addAction(Notification.Action.Builder(null,"ยกเลิก",cancel).build()).build()
    }
    private fun writeStatus(state: String, progress: Int, message: String) {
        val status=JSONObject().put("state",state).put("progress",progress).put("message",message).put("time",System.currentTimeMillis()).put("output",output.path)
        val temp=File(job,"status.pending"); temp.writeText(status.toString()); temp.renameTo(File(job,"status.json"))
        getSystemService(NotificationManager::class.java).notify(ID,notification(message,progress))
        val outcome = when(state) {
            "complete" -> AiStatusLedger.Outcome.COMPLETED
            "cancelled" -> AiStatusLedger.Outcome.CANCELLED
            "failed" -> AiStatusLedger.Outcome.FAILED
            else -> null
        }
        if(outcome != null) { finishMonitor?.invoke(outcome); finishMonitor = null }
    }
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun runExport(cover: File, clips: JSONArray) {
        try {
            val fps=spec.getInt("fps"); val bitrate=spec.getInt("bitrate")
            val effect=Presentation.createForWidthAndHeight(EpisodeRules.WIDTH,EpisodeRules.HEIGHT,if(spec.optBoolean("crop")) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT)
            val channel=spec.optString("channel_credit")
            val repairs=spec.optJSONArray("credit_repairs")
            val needsOverlay=spec.optBoolean("credit_cover_repair") || (repairs!=null && (0 until repairs.length()).any { repairs.getBoolean(it) })
            val overlay=if(channel.isNotBlank() && needsOverlay) {
                val bmp=SmartAutoCredit.overlay(EpisodeRules.WIDTH,EpisodeRules.HEIGHT,channel)
                creditOverlay=bmp
                OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(bmp)))
            } else null
            fun effectsFor(repair:Boolean):Effects =
                Effects(emptyList(),if(repair) listOf(effect,requireNotNull(overlay)) else listOf(effect))
            val intro=if(spec.optBoolean("short_social") || spec.optBoolean("stand_video") || spec.has("music")) null else EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(cover)).setImageDurationMs(3000).build()).setFrameRate(fps).setEffects(effectsFor(spec.optBoolean("credit_cover_repair"))).build()
            val lossless=spec.optBoolean("lossless")
            val items=if(spec.optBoolean("short_social")) (0 until clips.length()).map { i ->
                val trim=MediaItem.ClippingConfiguration.Builder().setEndPositionMs(8000).build()
                val item=MediaItem.Builder().setUri(Uri.fromFile(File(clips.getString(i)))).setClippingConfiguration(trim).build()
                EditedMediaItem.Builder(item).setEffects(effectsFor(repairs?.optBoolean(i)==true)).build()
            } else if(spec.optBoolean("stand_video") || spec.has("music")) (0 until clips.length()).map { i ->
                EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(clips.getString(i))))).setEffects(effectsFor(repairs?.optBoolean(i)==true)).build()
            } else if(lossless) listOf(requireNotNull(intro)) else listOf(requireNotNull(intro))+(0 until clips.length()).map { i -> EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(clips.getString(i))))).setEffects(effectsFor(repairs?.optBoolean(i)==true)).build() }
            val composition=if(spec.has("music")) {
                val videoItems=(0 until clips.length()).map { i ->
                    val trim=MediaItem.ClippingConfiguration.Builder().setEndPositionMs(spec.getJSONArray("trims").getLong(i)).build()
                    val item=MediaItem.Builder().setUri(Uri.fromFile(File(clips.getString(i)))).setClippingConfiguration(trim).build()
                    EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(effectsFor(repairs?.optBoolean(i)==true)).build()
                }
                val song=EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(cover))).setRemoveVideo(true).build()
                Composition.Builder(listOf(EditedMediaItemSequence.Builder(videoItems).build(),EditedMediaItemSequence.Builder(song).build())).build()
            } else Composition.Builder(EditedMediaItemSequence.Builder(items).build()).experimentalSetForceAudioTrack(true).build()
            val encoder=DefaultEncoderFactory.Builder(this).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).setEnableFallback(false).build()
            val target=if(lossless) File(job,"intro.mp4") else output
            writeStatus("rendering",0,if(lossless) "กำลังสร้างปกเปิด ก่อนตรวจรูปแบบต่อคลิป" else "กำลังเข้ารหัสคุณภาพสูง 1080 × 1920")
            transformer=Transformer.Builder(this).setPortraitEncodingEnabled(false).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).setEncoderFactory(encoder).addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) {
                    transformer=null
                    if(cancelled) return
                    Thread {
                        try {
                            if(lossless) EpisodeMedia.remux(listOf(target)+(0 until clips.length()).map { File(clips.getString(it)) },output,{cancelled}) { value -> handler.post { if(!cancelled) writeStatus("rendering",value,"ต่อคลิปโดยไม่เข้ารหัสใหม่") } }
                            completeOutput(clips)
                        } catch(e: Exception) { handler.post { fail(e) } }
                    }.start()
                }
                override fun onError(composition: Composition, result: ExportResult, exception: ExportException) { transformer=null; fail(exception) }
            }).build()
            transformer!!.start(composition,target.path)
            handler.post(object : Runnable { override fun run() {
                val t=transformer ?: return; val progress=ProgressHolder()
                val value=if(t.getProgress(progress)==Transformer.PROGRESS_STATE_AVAILABLE) progress.progress else 0
                if(!cancelled) { writeStatus("rendering",value,if(lossless) "กำลังสร้างปกเปิด" else "กำลังรวมหนังคุณภาพสูง"); handler.postDelayed(this,1000) }
            } })
        } catch(e: Exception) { fail(e) }
    }
    private fun completeOutput(clips:JSONArray) {
        val channel=spec.optString("channel_credit")
        check(!cancelled)
        val info=EpisodeMedia.inspect(output)
        require(info.displayWidth==EpisodeRules.WIDTH && info.displayHeight==EpisodeRules.HEIGHT && info.rotation in listOf(0,90,180,270)) { "ผลลัพธ์ไม่ใช่ 1080 × 1920" }
        require(kotlin.math.abs(info.durationMs-spec.getLong("duration_ms"))<1500) { "ความยาวไฟล์ไม่ตรงกับ EP" }
        if(spec.optBoolean("has_audio")) require(info.audioMime!=null) { "ไม่พบเสียงในผลลัพธ์" }
        val creditEvidence=if(channel.isNotBlank()) {
            SmartAutoCredit.Reader(this@EpisodeRenderService).use { reader ->
                var start=0L
                val segments=mutableListOf<Long>()
                if(!spec.optBoolean("short_social") && !spec.optBoolean("stand_video") && !spec.has("music")) segments.add(3000L)
                for(i in 0 until clips.length()) segments.add(when {
                    spec.optBoolean("short_social") -> 8000L
                    spec.has("music") -> spec.getJSONArray("trims").getLong(i)
                    else -> EpisodeMedia.inspect(File(clips.getString(i))).durationMs
                })
                for((index,length) in segments.withIndex()) {
                    check(!cancelled)
                    val available=minOf(length,info.durationMs-start)
                    require(available>0 && reader.video(output,channel,available,start) { cancelled }==CreditTextAudit.Status.PRESENT) { "ตรวจเครดิตในเฟรมผลลัพธ์ช่วง ${index+1} ไม่ผ่าน" }
                    start+=length
                }
            }
            JSONObject().put("channel",channel).put("method","offline_ocr_sampled_frames").put("outputSha256",EpisodeMedia.digest(output))
        } else null
        val fingerprint=spec.getString("fingerprint")
        File(job,"result.json").writeText(JSONObject().put("filename",spec.getString("filename")).put("fingerprint",fingerprint).put("duration_ms",info.durationMs).put("width",EpisodeRules.WIDTH).put("height",EpisodeRules.HEIGHT).put("created",System.currentTimeMillis()).apply { if(creditEvidence!=null) put("creditEvidence",creditEvidence) }.toString())
        handler.post { if(!cancelled) { writeStatus("complete",100,"รวมสำเร็จ • ยังไม่ได้ดาวน์โหลดลงตำแหน่งที่เลือก"); finish() } }
    }
    private fun cancel() { cancelled=true; transformer?.cancel(); transformer=null; if(::job.isInitialized) { writeStatus("cancelled",0,"ยกเลิกแล้ว • ไฟล์ต้นฉบับยังอยู่"); output.delete() }; finish() }
    private fun fail(e: Exception) { if(cancelled) return; transformer?.cancel(); transformer=null; output.delete(); writeStatus("failed",0,e.message ?: "รวมไม่สำเร็จ"); finish() }
    private fun finish() { creditOverlay=null; if(wakeLock?.isHeld==true) wakeLock?.release(); wakeLock=null; running=false; if(::job.isInitialized) { File(job,"inputs").deleteRecursively(); File(job,"intro.mp4").delete() }; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { finishMonitor?.invoke(AiStatusLedger.Outcome.INTERRUPTED); finishMonitor=null; if(wakeLock?.isHeld==true) wakeLock?.release(); wakeLock=null; transformer?.cancel(); transformer=null; running=false; handler.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onTimeout(startId: Int, fgsType: Int) { fail(IllegalStateException("Android หยุดงานเพราะใช้เวลานานเกินไป กรุณารวมใหม่")) }
}
