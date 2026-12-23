package com.pearparinya.automovie

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

/** Foreground text generation; validated chunks survive a network error or process interruption. */
class GeminiStoryService : Service() {
    companion object {
        @Volatile var running=false
        @Volatile var projectId: String?=null
        // Process-local diagnostic counter: logical story generation requests, not HTTP retries.
        val generationRequests = java.util.concurrent.atomic.AtomicLong(0)
        const val VISIBLE_START="visible_story_start"
        const val START_EXPLICIT="start_story_explicit"
        const val CANCEL="cancel_gemini"
        // In-process instrumentation seam; never selected by an Intent or external caller.
        @Volatile internal var debugLifecycleFixture: ((String, () -> Boolean) -> Unit)? = null
        @Volatile internal var debugStoryClient: ((File, StoryProvider) -> StoryTextClient)? = null
        private const val CHANNEL="gemini_story"
        private const val ID=160
    }
    @Volatile private var cancelled=false
    @Volatile private var clients: List<StoryTextClient> = emptyList()
    private var worker: Thread?=null
    private val statusLock=Any()
    private lateinit var liveStatus: StoryJobStatus
    private var pulse: java.util.concurrent.ScheduledExecutorService?=null
    private var visibleStart=false
    private var hybrid=false
    private lateinit var folder: File
    private var lastPercent=0
    private var projectMetrics=StoryProjectRequestMetrics(null)
    private fun metrics(snapshot: JSONObject): JSONObject = projectMetrics.snapshot(snapshot)
    private var provider=StoryProvider.GEMINI
    override fun onBind(intent: Intent?): IBinder?=null
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if(intent?.action==CANCEL) {
            if(StoryJobControl.canCancel(intent.getStringExtra("project"),projectId,running)) {
                cancelled=true; clients.forEach { it.cancel() }
            } else if(!running && worker?.isAlive!=true) stopSelf(startId)
            return START_NOT_STICKY
        }
        if(running || worker?.isAlive==true) return START_NOT_STICKY
        if(intent?.action!=START_EXPLICIT) { stopSelf(startId); return START_NOT_STICKY }
        val id=intent?.getStringExtra("project") ?: run { stopSelf(); return START_NOT_STICKY }
        if(!Regex("[a-zA-Z0-9-]+").matches(id)) { stopSelf(); return START_NOT_STICKY }
        folder=File(filesDir,"studio/$id/gemini_job")
        // A saved story is authoritative, including user edits. A stale start intent
        // must never initialize providers or overwrite its completed checkpoints.
        if(File(folder.parentFile,"story.json").isFile) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        lastPercent=GeminiStoryEngine.checkpointPercent(folder)
        val previous=runCatching { GeminiStoryFiles.read(File(folder,"status.json")) }.getOrNull()
        projectMetrics=StoryProjectRequestMetrics(previous)
        liveStatus=StoryJobStatus(previous,lastPercent)
        running=true; projectId=id; cancelled=false
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"เขียนบทด้วย AI",NotificationManager.IMPORTANCE_LOW))
        visibleStart=intent.getBooleanExtra(VISIBLE_START,false)
        if(!visibleStart) {
            val notification=notification("กำลังเริ่มเขียนบท")
            try {
                if(Build.VERSION.SDK_INT>=29) startForeground(ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID,notification)
            } catch(error: RuntimeException) {
                visibleStart=true
                try {
                    status("failed",lastPercent,"Android ไม่อนุญาตให้เริ่มบริการเขียนบท (${error.javaClass.simpleName}) • กดทำต่อ")
                } finally {
                    running=false; projectId=null; stopSelf()
                }
                return START_NOT_STICKY
            }
        }
        status("running",lastPercent,"กำลังเริ่ม / ต่อจากช่วงที่บันทึกไว้","preparing")
        pulse=java.util.concurrent.Executors.newSingleThreadScheduledExecutor().apply {
            scheduleAtFixedRate({ runCatching { synchronized(statusLock) {
                if(running) {
                    val snapshot=liveStatus.heartbeat().put("hybrid",hybrid)
                    GeminiStoryFiles.write(File(folder,"status.json"),metrics(snapshot))
                    if(!visibleStart) getSystemService(NotificationManager::class.java).notify(ID,notification(snapshot.optString("message")))
                }
            } } },1,1,java.util.concurrent.TimeUnit.SECONDS)
        }
        worker=Thread {
            StoryHttpAttempts.bind(projectMetrics.http) {
                synchronized(statusLock) {
                    GeminiStoryFiles.write(File(folder,"status.json"),metrics(liveStatus.heartbeat().put("hybrid",hybrid)))
                }
            }
            try {
                java.io.FileOutputStream(File(folder,"run.lock").apply { parentFile!!.mkdirs() },true).channel.use { channel ->
                    val lock=channel.tryLock() ?: error("งานนี้กำลังทำงานอยู่")
                    try {
                        val fixture=if(android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE and applicationInfo.flags != 0) debugLifecycleFixture else null
                        if(fixture!=null) {
                            fixture(id,{cancelled})
                            if(cancelled) throw CancellationException()
                            status("complete",100,"Fixture complete")
                            return@Thread
                        }
                        val spec=GeminiStoryFiles.read(File(folder,"spec.json"))
                        // Explicit offline jobs must qualify the local runtime before any provider setup.
                        val strictOffline = spec.optString(CreativeMode.KEY) == CreativeMode.OFFLINE
                        if (strictOffline) {
                            require(spec.optBoolean("kotlin_story") && !spec.optBoolean("intelligent_hybrid")) {
                                "ระบบผู้เขียนแบบออฟไลน์ยังไม่พร้อม • เก็บงานเดิมไว้ • ไม่เรียก API"
                            }
                        }
                        require(!spec.optBoolean("intelligent_hybrid") || !spec.optBoolean("kotlin_story")) { "Intelligent Hybrid ไม่อนุญาตให้สร้างบท Kotlin เดี่ยว" }
                        if(CreativeMode.api(spec)) {
                            require(!spec.optBoolean("kotlin_story"))
                            val transport=SocialIntelligence(this).creativeTransport({cancelled}) { client ->
                                clients=listOfNotNull(client)
                                if(client!=null) { generationRequests.incrementAndGet(); projectMetrics.logical.incrementAndGet() }
                            }
                            val director=CreativeDirector(File(folder,"creative"),transport,{cancelled},{ message ->
                                status("running",lastPercent,message,"requesting")
                            })
                            val story=GeminiStoryEngine(folder,{ _,_ -> error("ต้องผ่านผู้ตรวจอิสระ") },{cancelled}) { percent,message ->
                                status("running",percent,message,"preparing")
                            }.apply { creative=director }.run(spec)
                            if(cancelled) throw CancellationException()
                            val target=File(folder.parentFile,"story.json")
                            if(target.exists()) require(GeminiStoryFiles.read(target).toString()==story.toString())
                            else GeminiStoryFiles.write(target,story)
                            status("complete",100,"AI API ONLY • ตรวจบทครบแล้ว")
                            return@Thread
                        }
                        val pilot = if (strictOffline) {
                            GemmaCreativePilot.requireOffline(noBackupFilesDir, spec)
                        } else GemmaCreativePilot.open(noBackupFilesDir, spec,
                            getSharedPreferences(GemmaCreativePilot.PREFS, MODE_PRIVATE).getBoolean(GemmaCreativePilot.KEY, false))
                        if(spec.optBoolean("kotlin_story")) {
                            val story=GeminiStoryEngine(folder,{ _,_ -> error("งาน Kotlin ต้องไม่เรียก API") },{cancelled}) { percent,message ->
                                synchronized(statusLock) { liveStatus.setTask(if (strictOffline) "Gemma Local AI • Offline" else "Kotlin เขียนบท") }
                                status("running",percent,message,"preparing")
                            }.apply { creativePilot = pilot }.run(spec)
                            if(cancelled) throw CancellationException()
                            val target=File(folder.parentFile,"story.json")
                            if(!target.exists()) GeminiStoryFiles.write(target,story)
                            status("complete",100,"${if (strictOffline) "Gemma Local AI • Offline" else "Kotlin"} เขียนบทครบแล้ว • ${story.getInt("scene_count")} ซีน")
                            return@Thread
                        }
                        provider=StoryProvider.from(spec.optString("provider","gemini"))
                        hybrid=spec.optBoolean("hybrid")
                        val automatic=spec.optBoolean("auto_pipeline")
                        require(!spec.optBoolean("intelligent_hybrid") || automatic) { "Intelligent Hybrid ต้องใช้ API pipeline" }
                        val retryStatus: (String)->Unit={ message -> status("running",lastPercent,"${if(hybrid) "Groq + Gemini" else provider.label} • $message",if(message.startsWith("กำลังทำต่อ")) "requesting" else "retry_wait") }
                        val active=if(automatic) StoryProvider.eligible(this).filter { it.hasKey(this) && (spec.has("${it.id}_model") || StoryProvider.freeOnly(this)) } else if(hybrid) StoryProvider.hybridProviders else listOf(provider)
                        require(automatic || (!hybrid && provider in StoryProvider.eligible(this)) || (hybrid && StoryProvider.hybridProviders.all { it in StoryProvider.eligible(this) })) { "งานเดิมใช้ API ที่ไม่ได้เลือก • ตั้งค่า API และกดทำต่อใหม่" }
                        require(!StoryProvider.freeOnly(this) || automatic) { "โหมดฟรีรองรับงานอัตโนมัติที่ตั้งค่าด้วย OpenRouter ฟรีเท่านั้น กรุณาเริ่มหรือตั้งค่างานใหม่" }
                        if(automatic && active.isEmpty()) throw IllegalStateException("ไม่มี API ที่พร้อมในโหมดปัจจุบัน • ตรวจคีย์ OpenRouter และตั้งค่าการเขียนบทใหม่")
                        val connections=active.associateWith { target ->
                            val key=target.key(this); require(key.isNotBlank()) { "ตั้งค่า ${target.label} API Key ก่อนเริ่ม" }
                            val model=if(automatic || hybrid) spec.optString("${target.id}_model").ifBlank { target.model(this) } else spec.getString("model")
                            val mock=if(applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) debugStoryClient else null
                            mock?.invoke(folder,target) ?: StoryClientFactory.create(target,key,model,{ cancelled },{ seconds -> status("running",lastPercent,if(seconds>0) "Groq • พัก $seconds วินาที • ครบเวลาแล้วทำต่ออัตโนมัติ • กดหยุดได้" else "Groq • กำลังส่งคำขอ / รอคำตอบบท",if(seconds>0) "waiting" else "requesting") },retryStatus,!hybrid && !automatic,context=this)
                        }
                        // Consent is opt-in and scoped to currently eligible, configured providers.
                        // Legacy single-provider jobs keep their original behavior unless opted in.
                        val approvedIds=getSharedPreferences("studio",MODE_PRIVATE)
                            .getStringSet("story_fallback_approved_ids",emptySet())?.toSet().orEmpty()
                        val allowedBackups=StoryProvider.eligible(this).filter {
                            it.id in approvedIds && it.hasKey(this) &&
                                (!StoryProvider.freeOnly(this) || it==StoryProvider.OPENROUTER)
                        }
                        val fallbackConnections=mutableMapOf<StoryProvider,StoryTextClient>()
                        clients=connections.values.toList()
                        fun singleProviderRequest(prompt: String,schema: JSONObject): JSONObject {
                            val primary=provider
                            val attempted=mutableSetOf(primary)
                            try {
                                return connections.getValue(primary).generate(prompt,schema)
                            } catch (error: Exception) {
                                if(cancelled || error is CancellationException) throw CancellationException()
                                val code=(error as? StoryHttpFailure)?.status
                                val backup=StoryFallbackPolicy.nextCandidate(
                                    primary=primary,
                                    allowed=StoryProvider.eligible(this).toSet(),
                                    configured=allowedBackups.toSet(),
                                    attempted=attempted,
                                    approvedForAutomaticUse=allowedBackups.toSet(),
                                    httpStatus=code,
                                    cancelled=cancelled
                                ) ?: throw error
                                if(cancelled) throw CancellationException()
                                val client=fallbackConnections.getOrPut(backup) {
                                    StoryClientFactory.create(
                                        backup,backup.key(this),backup.model(this),
                                        { cancelled },automaticRetry=false,context=this
                                    ).also { created ->
                                        // Register the in-flight client before its request starts so
                                        // the service CANCEL action can disconnect it immediately.
                                        clients=connections.values.toList()+fallbackConnections.values.toList()+created
                                    }
                                }
                                AiStatusMonitor.switched(primary.label,backup.label)
                                attempted.add(backup)
                                status("running",lastPercent,
                                    "${primary.label} ไม่พร้อม (HTTP $code) • ลอง API สำรอง ${backup.label} ครั้งเดียว",
                                    "requesting")
                                if(cancelled) { client.cancel(); throw CancellationException() }
                                val answer=client.generate(prompt,schema)
                                if(cancelled) throw CancellationException()
                                status("running",lastPercent,
                                    "API สำรอง ${backup.label} ตอบสำเร็จ • กลับไปใช้ API หลักในคำขอถัดไป",
                                    "requesting")
                                return answer
                            }
                        }
                        val autoRouter=AutomaticStoryRouter(folder,connections,{cancelled}) { target,message ->
                            provider=target; status("running",lastPercent,"อัตโนมัติ • ${target.label} • $message","requesting")
                        }.apply { verifyBeforeUse=true }
                        autoRouter.retainFormattedScenes = automatic
                        autoRouter.onAttemptResult=liveStatus::finishAttempt
                        autoRouter.onRequestDetails=liveStatus::describeRequest
                        autoRouter.onRequestStart=liveStatus::beginRequest
                        autoRouter.onRequestEnd=liveStatus::endRequest
                        autoRouter.onFailure={ target,category -> synchronized(statusLock) {
                            val snapshot=liveStatus.recordFailure(target,category).put("hybrid",hybrid)
                            GeminiStoryFiles.write(File(folder,"status.json"),metrics(snapshot))
                        } }
                        val router=StoryProviderRouter({cancelled},{ target,fallback ->
                            provider=target
                            status("running",lastPercent,"${target.label} • "+if(fallback) "รับช่วงแทนบริการที่พักอยู่ • ใช้ข้อมูลเรื่องเดิม" else "กำลังเขียนตามหน้าที่","requesting")
                        })
                        status("running",0,if(automatic) "กำลังเขียนและจัดบทอัตโนมัติ" else if(hybrid) "Groq + Gemini • Gemini วางเรื่อง / Groq เขียนซีน • สลับเมื่อโควตาเต็ม" else "กำลังเขียนบท • ไม่ได้สร้างวิดีโอ")
                        val story=GeminiStoryEngine(folder,{ prompt,schema ->
                            generationRequests.incrementAndGet()
                            projectMetrics.logical.incrementAndGet()
                            liveStatus.setTask("AI เขียนเนื้อเรื่องสร้างสรรค์")
                            liveStatus.describeRequest("ส่งคำสั่ง AI",prompt.toByteArray(Charsets.UTF_8).size)
                            status("running",lastPercent,"กำลังส่งคำขอ / รอคำตอบบท","requesting")
                            if(automatic) StoryRequestRetry(maxRetries=2,baseDelaySeconds=8L).execute({cancelled},retryStatus) { autoRouter.generate(prompt,schema) }
                            else if(hybrid) StoryRequestRetry().execute({cancelled},retryStatus) {
                                router.generate(StoryProviderRouter.preferred(schema.getJSONObject("properties").has("scenes"))) { target -> connections.getValue(target).generate(prompt,schema) }
                            } else singleProviderRequest(prompt,schema)
                        },{cancelled}) { percent,message ->
                            synchronized(statusLock) { liveStatus.setTask(message) }
                            status("running",percent,message,if(message.startsWith("บันทึกแล้ว")) "saved" else "preparing")
                        }.apply {
                            creativePilot = pilot
                            // Explicitly opted-in shadow; never replaces the existing provider or validators.
                            localAiShadow = com.pearparinya.automovie.localai.GemmaStoryShadow.forStory(noBackupFilesDir, spec)
                            onLocalAiShadow = { evidence ->
                                if (evidence.verdict != com.pearparinya.automovie.localai.GemmaStoryShadow.Verdict.SKIPPED)
                                    android.util.Log.i("DirectorXLocalAI", "Gemma scene shadow: "+evidence.verdict+" / "+evidence.elapsedMs+"ms")
                            }
                            onSceneStart = autoRouter::beginScene
                            onCompactRules = { full, concise ->
                                autoRouter.compactScene = { prompt -> prompt.replaceFirst(full, concise) }
                            }
                        }.run(spec)
                        if(cancelled) throw CancellationException()
                        val target=File(folder.parentFile,"story.json")
                        if(target.exists()) require(ChannelCatalog.updateLegacyChannel(GeminiStoryFiles.read(target)).toString()==story.toString()) { "พบ story.json ที่แก้ไขแล้ว ไม่เขียนทับ" }
                        else GeminiStoryFiles.write(target,story)
                        if (automatic) autoRouter.clearFormattedScenes()
                        status("complete",100,"บทพร้อมแล้ว ${story.getInt("episode_count")} EP • ${story.getInt("scene_count")} ซีน • ส่งออก Flow ได้ทันที")
                    } finally { lock.release() }
                }
            } catch(e: Exception) {
                if (e is IllegalArgumentException) {
                    android.util.Log.e("StoryWorkflow", "Story validation failed at " + e.stackTrace.take(8).joinToString(" <- "))
                }
                if(::folder.isInitialized) status(if(e is AutoDirectorContent.AwaitingOutline) "awaiting_outline" else if(cancelled || e is CancellationException || e is SceneWorkPaused || e is CreativePause) "paused" else "failed",lastPercent,
                    if(e is AutoDirectorContent.AwaitingOutline) e.message.orEmpty() else if(cancelled || e is CancellationException) "หยุดแล้ว • บันทึกช่วงที่เสร็จไว้ กดทำต่อได้" else safeError(e))
            } finally {
                StoryHttpAttempts.unbind()
                synchronized(statusLock) { pulse?.shutdownNow(); pulse=null }
                // Serialize terminal cleanup with onStartCommand on the main looper.
                // Publish idle only after the old worker can no longer reject a new start.
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    worker=null
                    clients=emptyList()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    projectId=null
                    running=false
                }
            }
        }.apply { name="director-gemini-writer"; start() }
        return START_NOT_STICKY
    }
    private fun safeError(e: Exception): String = when(e) {
        is java.net.SocketTimeoutException -> "เชื่อมต่อ ${provider.label} หมดเวลา งานที่เสร็จบันทึกไว้ กดทำต่อได้"
        is java.io.IOException -> "เชื่อมต่อ ${provider.label} ไม่สำเร็จ ตรวจอินเทอร์เน็ตแล้วกดทำต่อ"
        else -> (e.message ?: "เขียนบทไม่สำเร็จ").take(350)
    }
    private fun status(state: String,percent: Int,message: String,phase: String=state) {
        synchronized(statusLock) {
            lastPercent=if(state=="complete") 100 else maxOf(lastPercent,percent.coerceIn(0,99))
            val snapshot=liveStatus.update(state,lastPercent,message,provider.id,phase).put("hybrid",hybrid)
            GeminiStoryFiles.write(File(folder,"status.json"),metrics(snapshot))
            if(!visibleStart) getSystemService(NotificationManager::class.java).notify(ID,notification(message))
        }
    }
    private fun notification(message: String): Notification {
        val open=PendingIntent.getActivity(this,0,Intent(this,StudioActivity::class.java).putExtra("gemini_project",projectId),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,1,Intent(this,GeminiStoryService::class.java).setAction(CANCEL).setData(android.net.Uri.parse("directorx://story/cancel/$projectId")).putExtra("project",projectId),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.studio_movie).setContentTitle("DIRECTOR X • เขียนบท")
            .setContentText(message).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setProgress(100,lastPercent,false).addAction(Notification.Action.Builder(null,"หยุด",stop).build()).build()
    }
    override fun onTimeout(startId: Int,fgsType: Int) { cancelled=true; clients.forEach { it.cancel() }; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { pulse?.shutdownNow(); pulse=null; cancelled=true; clients.forEach { it.cancel() }; super.onDestroy() }
}

/** Per-execution counters restored from the project's persisted status snapshot. */
internal class StoryProjectRequestMetrics(previous: JSONObject?) {
    val http=java.util.concurrent.atomic.AtomicLong((previous?.optLong("http_post_attempts") ?: 0L).coerceAtLeast(0L))
    val logical=java.util.concurrent.atomic.AtomicLong((previous?.optLong("logical_requests") ?: 0L).coerceAtLeast(0L))
    fun snapshot(target: JSONObject): JSONObject = target
        .put("http_post_attempts",http.get())
        .put("logical_requests",logical.get())
}
