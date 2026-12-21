package com.pearparinya.automovie

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SmartFlowBridgeTest {
    @Test fun scenePayloadRetainsExactPromptAndOriginalImageBytes() {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val folder=File(activity.cacheDir,"flow-test-"+java.util.UUID.randomUUID()).apply { mkdirs() }
                val preparedFiles=mutableListOf<File>()
                try {
                    val bridge=SmartFlowBridge(activity)
                    for(i in 1..2) {
                        val frame=File(folder,"SC0$i.img")
                        val bitmap=Bitmap.createBitmap(9,16,Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(if(i==1) android.graphics.Color.RED else android.graphics.Color.BLUE)
                        frame.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                        bitmap.recycle()
                        val prompt="SC0$i • exactly 8 seconds • ภาษาไทย\n9:16"
                        val prepared=bridge.prepare(frame,"SC0$i",prompt)
                        preparedFiles.add(prepared.frame)
                        val intent=bridge.shareIntent(prepared)
                        val uri=intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
                        assertEquals(Intent.ACTION_SEND,intent.action)
                        assertEquals("image/png",intent.type)
                        assertEquals("content",uri.scheme)
                        assertEquals(activity.packageName+".fileprovider",uri.authority)
                        assertEquals(prompt,intent.getStringExtra(Intent.EXTRA_TEXT))
                        assertEquals(prompt,intent.clipData!!.getItemAt(0).text.toString())
                        assertEquals(uri,intent.clipData!!.getItemAt(0).uri)
                        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                        assertEquals(0,intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        assertArrayEquals(frame.readBytes(),activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                    }
                    assertNotEquals(preparedFiles[0],preparedFiles[1])
                    assertFalse(preparedFiles[0].readBytes().contentEquals(preparedFiles[1].readBytes()))
                    assertTrue(runCatching { bridge.prepare(File(folder,"missing.img"),"SC03","prompt") }.isFailure)
                    assertTrue(runCatching { bridge.prepare(preparedFiles[0],"SC01"," ") }.isFailure)
                    assertTrue(runCatching { bridge.prepare(File(folder,"bad.img").apply { writeText("not image") },"SC03","prompt") }.isFailure)
                } finally {
                    preparedFiles.forEach { it.delete() }
                    folder.deleteRecursively()
                }
            }
        }
    }
    @Test fun flowTargetAndPackageVisibilityAreRestricted() {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val bridge=SmartFlowBridge(activity)
                assertEquals("com.google.android.apps.labs.whisk",SmartFlowBridge.FLOW_PACKAGE)
                assertEquals("https://flow.google/",SmartFlowBridge.FLOW_URL)
                bridge.launchIntent()?.let { assertEquals(SmartFlowBridge.FLOW_PACKAGE,it.component?.packageName ?: it.`package`) }
                val info=activity.packageManager.resolveContentProvider(activity.packageName+".fileprovider",0)!!
                assertFalse(info.exported)
                assertTrue(info.grantUriPermissions)
            }
        }
    }

    /** Real home tile -> HYBRID dashboard -> episode selector -> production pager.
     * Seed local verified prompt records; never invoke a provider or open a live website.
     */
    @Test fun homeHybridBridgeNavigationAndUnapprovedFramesAreBlocked() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val prior=prefs.getString("project",null)
        val id=java.util.UUID.randomUUID().toString()
        val folder=File(context.filesDir,"studio/$id").apply { mkdirs() }
        val oldSize= shell(ins,"wm size")
        val oldDensity= shell(ins,"wm density")
        val oldFont= shell(ins,"settings get system font_scale")
        val bridgeCache=File(context.cacheDir,"scene_reference_exports/flow_bridge")
        val beforeFiles=bridgeCache.list()?.toSet().orEmpty()
        val beforeRequests=GeminiStoryService.generationRequests.get()
        val beforeHttp=StoryHttpAttempts.total()
        try {
            val scenes=org.json.JSONArray()
            for(n in 1..2) {
                scenes.put(org.json.JSONObject().put("scene",n).put("ep",1)
                    .put("action","May holds an envelope").put("flow_action",if(n==1) "May holds an envelope" else "May looks at the envelope")
                    .put("duration_seconds",8).put("location","living room")
                    .put("start_state","sealed envelope in hand").put("end_state","envelope stays in hand")
                    .put("characters",org.json.JSONArray().put(org.json.JSONObject()
                        .put("name","เมย์").put("master","MIND_MASTER.png")
                        .put("outfit","cream shirt").put("visual_description","adult female with auburn hair")
                        .put("screen_position","frame-left"))))
            }
            val story=org.json.JSONObject().put("title","Bridge fixture").put("aspect_ratio","9:16")
                .put("episodes",org.json.JSONArray().put(org.json.JSONObject().put("ep",1).put("title","Bridge episode").put("scenes",scenes)))
            File(folder,"story.json").writeText(story.toString())
            val frame=File(folder,"images/EP01_SC002.img").apply { parentFile!!.mkdirs() }
            val bmp=Bitmap.createBitmap(90,160,Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.BLUE)
            frame.outputStream().use { assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it)) }
            bmp.recycle()
            val frameBytes=frame.readBytes()
            val importSource=File(folder,"start-frame.png")
            val importBitmap=Bitmap.createBitmap(90,160,Bitmap.Config.ARGB_8888)
            importBitmap.eraseColor(android.graphics.Color.RED)
            importSource.outputStream().use { assertTrue(importBitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
            importBitmap.recycle()
            val imported=File(folder,"images/EP01_SC001.img")
            assertTrue(prefs.edit().putString("project",id).commit())
            for((width,scale) in listOf(411 to 1f,320 to 1.3f)) {
                shell(ins,"wm size ${width*2}x1400")
                shell(ins,"wm density 320")
                shell(ins,"settings put system font_scale $scale")
                imported.delete()
                prefs.edit().remove("flow_ai_scene_index_${id}_EP1").commit()
                ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    val deadline=android.os.SystemClock.uptimeMillis()+10000
                    var ready=false
                    while(!ready && android.os.SystemClock.uptimeMillis()<deadline) {
                        scenario.onActivity { a ->
                            val cfg=a.resources.configuration
                            ready=cfg.screenWidthDp in width-2..width && kotlin.math.abs(cfg.fontScale-scale)<0.01f
                        }
                        if(!ready) android.os.SystemClock.sleep(100)
                    }
                    assertTrue("Display configuration $width / $scale",ready)
                    scenario.onActivity { a ->
                        val loaded=a.javaClass.getDeclaredField("plan").apply { isAccessible=true }.get(a) as org.json.JSONObject
                        val rows=loaded.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
                        val spec=a.javaClass.getDeclaredMethod("flowSpec",org.json.JSONObject::class.java).apply { isAccessible=true }
                        val file=a.javaClass.getDeclaredMethod("flowApiFile",org.json.JSONObject::class.java).apply { isAccessible=true }
                        val hash=a.javaClass.getDeclaredMethod("promptHash",String::class.java).apply { isAccessible=true }
                        val approved=a.javaClass.getDeclaredMethod("sceneFrameApproved",org.json.JSONObject::class.java).apply { isAccessible=true }
                        for(n in 1..2) {
                            val scene=rows.getJSONObject(n-1)
                            val prompt=ShortFlowPrompt.build(spec.invoke(a,scene) as FlowSceneSpec,"Slow gentle pan.")
                            val record=org.json.JSONObject().put("source_sha256",hash.invoke(a,prompt))
                                .put("enhancement","Keep scene marker BRIDGE_SC0$n in the camera guidance.")
                                .put("api_provider","fixture").put("updated_at_ms",1L)
                                .put("scene_id","EP01_SC00$n")
                            (file.invoke(a,scene) as File).apply { parentFile!!.mkdirs(); writeText(record.toString()) }
                            assertFalse("No approval for scene $n",approved.invoke(a,scene) as Boolean)
                        }
                    }
                    click(scenario,"Studio tab") { v -> v.tag=="director_nav_1" }
                    click(scenario,"Studio / current project") { v -> v.tag=="director_home_project" }
                    click(scenario,"Project / Flow command") { v -> v.contentDescription?.toString()?.substringAfter(": ")=="คำสั่ง Flow" }
                    assertLabel(scenario,"HYBRID • แอปทำงานร่วมกับ AI")
                    click(scenario,"SMART FLOW BRIDGE") { v -> v is android.widget.Button && v.text.toString()=="🎬 เตรียมภาพและส่งไป Flow" }
                    assertLabel(scenario,"📄 คำสั่ง Flow AI • เลือกตอน")
                    click(scenario,"Episode 1") { v -> v.contentDescription?.toString()?.startsWith("ตัวเลือก 1: EP.1 • Bridge episode")==true }
                    fun checkScene(n:Int,status:String) {
                        assertLabel(scenario,"ฉากที่ $n / 2")
                        assertLabel(scenario,status)
                        scenario.onActivity {
                            val command=findVisibleView { v -> v is android.widget.TextView && v.text.contains("BRIDGE_SC0$n") } as android.widget.TextView
                            assertFalse(command.text.contains("BRIDGE_SC0"+(3-n)))
                            val importButton=findVisibleView { v -> v is android.widget.Button && v.text.toString()=="📥 นำเข้าภาพฉากนี้" }
                            val parent=importButton.parent as android.widget.LinearLayout
                            val preview=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<android.widget.ImageView>()
                                .single { it.contentDescription=="ภาพตัวอย่างฉาก" }
                            val statusView=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<android.widget.TextView>()
                                .single { it.text.toString()==status }
                            if(status=="ภาพเริ่มต้นฉาก: ยังไม่มีภาพ") {
                                assertEquals("Missing frame must collapse preview",android.view.View.GONE,preview.visibility)
                                assertNull("Missing frame must clear drawable",preview.drawable)
                                assertEquals("No empty preview gap",statusView.bottom,importButton.top)
                            } else {
                                assertEquals(android.view.View.VISIBLE,preview.visibility)
                                assertNotNull("Preview must contain actual pixels",(preview.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap)
                            }
                            val promptScroll=command.parent as android.widget.ScrollView
                            promptScroll.scrollTo(0,100000)
                            assertTrue("Long Flow command must scroll",promptScroll.scrollY>0)
                            for(label in listOf("📥 นำเข้าภาพฉากนี้","📥 นำเข้าภาพหลายฉาก","ตรวจภาพเทียบ MASTER","🎬 ส่งภาพและคำสั่งไป Flow","🖼 บันทึกภาพลงเครื่อง","🔗 เปิด Google Flow")) {
                                val button=findVisibleView { v -> v is android.widget.Button && v.text.toString()==label } as android.widget.Button
                                reveal(button)
                                val layout=requireNotNull(button.layout)
                                assertTrue("Clipped $label",layout.height<=button.height-button.compoundPaddingTop-button.compoundPaddingBottom)
                                assertTrue("Disabled $label",button.isEnabled)
                            }
                        }
                    }
                    fun blocked(label:String,reason:String) {
                        click(scenario,label) { v -> v is android.widget.Button && v.text.toString()==label }
                        assertLabel(scenario,reason)
                        // showDirector() decorates the positive action with ✅; require the actual native button.
                        click(scenario,"Confirm gate rejection: $reason") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString()=="✅ ตกลง" }
                        assertEquals(beforeFiles,bridgeCache.list()?.toSet().orEmpty())
                    }
                    checkScene(1,"ภาพเริ่มต้นฉาก: ยังไม่มีภาพ")
                    // Go from a populated scene back to an empty one; stale drawable/height must be cleared.
                    click(scenario,"Next populated scene") { v -> v is android.widget.Button && v.text.toString()=="ถัดไป ▶" }
                    checkScene(2,"ภาพเริ่มต้นฉาก: รอตรวจ MASTER")
                    click(scenario,"Previous empty scene") { v -> v is android.widget.Button && v.text.toString()=="◀ ก่อนหน้า" }
                    checkScene(1,"ภาพเริ่มต้นฉาก: ยังไม่มีภาพ")
                    blocked("🎬 ส่งภาพและคำสั่งไป Flow","นำเข้าภาพเริ่มต้นของฉากนี้ก่อน")
                    blocked("🖼 บันทึกภาพลงเครื่อง","นำเข้าภาพเริ่มต้นของฉากนี้ก่อน")
                    fun chooseFrame(result:android.app.Instrumentation.ActivityResult) {
                        val filter=android.content.IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            addDataType("*/*")
                        }
                        val picker=ins.addMonitor(filter,result,true)
                        try {
                            click(scenario,"IMPORT START FRAME") { v -> v is android.widget.Button && v.text.toString()=="📥 นำเข้าภาพฉากนี้" }
                            assertEquals("OpenDocument dispatch",1,picker.hits)
                        } finally { ins.removeMonitor(picker) }
                    }
                    chooseFrame(android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED,null))
                    assertFalse(imported.exists())
                    assertLabel(scenario,"ภาพเริ่มต้นฉาก: ยังไม่มีภาพ")
                    chooseFrame(android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,Intent().setData(Uri.fromFile(importSource))))
                    val importedDeadline=android.os.SystemClock.uptimeMillis()+10000
                    while(!imported.isFile && android.os.SystemClock.uptimeMillis()<importedDeadline) {
                        android.os.SystemClock.sleep(100)
                        ins.waitForIdleSync()
                    }
                    ins.waitForIdleSync()
                    assertTrue("Picked frame was not imported",imported.isFile)
                    assertArrayEquals(importSource.readBytes(),imported.readBytes())
                    assertArrayEquals(frameBytes,frame.readBytes())
                    assertEquals("pending",org.json.JSONObject(File(folder,"story.json").readText()).getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0).optString("user_review"))
                    checkScene(1,"ภาพเริ่มต้นฉาก: รอตรวจ MASTER")
                    scenario.onActivity {
                        val preview=findVisibleView { v -> v is android.widget.ImageView && v.contentDescription=="ภาพตัวอย่างฉาก" } as android.widget.ImageView
                        assertNotNull(preview.drawable)
                    }
                    blocked("🎬 ส่งภาพและคำสั่งไป Flow","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    blocked("🖼 บันทึกภาพลงเครื่อง","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    click(scenario,"Reject replacement through direct import") { v -> v is android.widget.Button && v.text.toString()=="📥 นำเข้าภาพฉากนี้" }
                    assertLabel(scenario,"ฉากนี้มีภาพแล้ว • ใช้เมนูภาพฉากหากต้องการเปลี่ยนภาพ")
                    click(scenario,"Confirm no overwrite") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString()=="✅ ตกลง" }
                    assertArrayEquals(importSource.readBytes(),imported.readBytes())
                    click(scenario,"Next scene") { v -> v is android.widget.Button && v.text.toString()=="ถัดไป ▶" }
                    checkScene(2,"ภาพเริ่มต้นฉาก: รอตรวจ MASTER")
                    blocked("🎬 ส่งภาพและคำสั่งไป Flow","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    blocked("🖼 บันทึกภาพลงเครื่อง","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    assertArrayEquals(frameBytes,frame.readBytes())
                    // Simulate the saved prompt changing while this viewer remains open.
                    lateinit var recordFile:File
                    lateinit var recordText:String
                    scenario.onActivity { a ->
                        val loaded=a.javaClass.getDeclaredField("plan").apply { isAccessible=true }.get(a) as org.json.JSONObject
                        val scene=loaded.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(1)
                        recordFile=a.javaClass.getDeclaredMethod("flowApiFile",org.json.JSONObject::class.java)
                            .apply { isAccessible=true }.invoke(a,scene) as File
                        recordText=recordFile.readText()
                        recordFile.writeText(org.json.JSONObject(recordText).put("scene_id","EP01_SC001").toString())
                    }
                    try {
                        blocked("🎬 ส่งภาพและคำสั่งไป Flow","คำสั่ง Flow เปลี่ยนแล้ว กรุณาเปิดฉากใหม่")
                    } finally { recordFile.writeText(recordText) }
                    // Intercept external navigation at Android Instrumentation; no live Flow request.
                    var launch:Intent?=null
                    scenario.onActivity { launch=SmartFlowBridge(it).launchIntent() }
                    val filter=android.content.IntentFilter(launch?.action ?: Intent.ACTION_VIEW)
                    if(launch==null) filter.addDataScheme("https")
                    launch?.categories?.forEach { filter.addCategory(it) }
                    val monitor=ins.addMonitor(filter,android.app.Instrumentation.ActivityResult(0,null),true)
                    try {
                        click(scenario,"OPEN FLOW") { v -> v is android.widget.Button && v.text.toString()=="🔗 เปิด Google Flow" }
                        assertEquals("OPEN FLOW dispatch",1,monitor.hits)
                    } finally { ins.removeMonitor(monitor) }
                    click(scenario,"Previous scene") { v -> v is android.widget.Button && v.text.toString()=="◀ ก่อนหน้า" }
                    assertLabel(scenario,"ฉากที่ 1 / 2")
                    val batchLabel="📥 นำเข้าภาพหลายฉาก"
                    click(scenario,"Batch import with no empty scenes") { v -> v is android.widget.Button && v.text.toString()==batchLabel }
                    assertLabel(scenario,"ทุกฉากในตอนนี้มีภาพแล้ว")
                    click(scenario,"Dismiss full episode message") { v -> v is android.widget.Button && v.id==android.R.id.button1 }
                    assertArrayEquals(importSource.readBytes(),imported.readBytes())
                    assertArrayEquals(frameBytes,frame.readBytes())

                    // Recreate missing-frame fixture; simulate reverse picker order for named images.
                    val firstSource=File(folder,"EP01_SC001.png").apply { writeBytes(importSource.readBytes()) }
                    val secondSource=File(folder,"EP01_SC002.png").apply { writeBytes(frameBytes) }
                    assertTrue(imported.delete()); assertTrue(frame.delete())
                    val batchData=android.content.ClipData.newRawUri("frames",Uri.fromFile(secondSource))
                    batchData.addItem(android.content.ClipData.Item(Uri.fromFile(firstSource)))
                    val pickerFilter=android.content.IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        addDataType("*/*")
                    }
                    val batchMonitor=ins.addMonitor(pickerFilter,android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,Intent().apply { clipData=batchData }),true)
                    try {
                        click(scenario,"Open multiple frame picker") { v -> v is android.widget.Button && v.text.toString()==batchLabel }
                        assertEquals(1,batchMonitor.hits)
                    } finally { ins.removeMonitor(batchMonitor) }
                    val mappingDeadline=android.os.SystemClock.uptimeMillis()+10000
                    var mapped=false
                    while(!mapped && android.os.SystemClock.uptimeMillis()<mappingDeadline) {
                        scenario.onActivity {
                            mapped=runCatching {
                                findVisibleView { v -> v is android.widget.Spinner && v.contentDescription=="เลือกฉากสำหรับภาพ 2" }
                            }.isSuccess
                        }
                        if(!mapped) android.os.SystemClock.sleep(100)
                    }
                    assertTrue("Batch assignment dialog must open",mapped)
                    scenario.onActivity {
                        val second=findVisibleView { v -> v is android.widget.Spinner && v.contentDescription=="เลือกฉากสำหรับภาพ 1" } as android.widget.Spinner
                        val first=findVisibleView { v -> v is android.widget.Spinner && v.contentDescription=="เลือกฉากสำหรับภาพ 2" } as android.widget.Spinner
                        assertEquals("EP01_SC002",second.selectedItem.toString())
                        assertEquals("EP01_SC001",first.selectedItem.toString())
                        assertFalse(imported.exists())
                        assertFalse(frame.exists())
                        // Duplicate destinations are rejected before any write.
                        first.setSelection(2)
                    }
                    ins.waitForIdleSync()
                    click(scenario,"Reject duplicate scene assignment") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString().contains("นำเข้าภาพ") }
                    assertLabel(scenario,"กรุณาจับคู่ทุกภาพกับฉากที่ไม่ซ้ำกัน")
                    assertFalse(imported.exists()); assertFalse(frame.exists())
                    click(scenario,"Dismiss duplicate error") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString()=="✅ ตกลง" }
                    scenario.onActivity {
                        (findVisibleView { v -> v is android.widget.Spinner && v.contentDescription=="เลือกฉากสำหรับภาพ 2" } as android.widget.Spinner).setSelection(1)
                    }
                    ins.waitForIdleSync()
                    click(scenario,"Confirm distinct scene assignments") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString().contains("นำเข้าภาพ") }
                    val batchDeadline=android.os.SystemClock.uptimeMillis()+10000
                    while((!imported.isFile || !frame.isFile) && android.os.SystemClock.uptimeMillis()<batchDeadline) {
                        android.os.SystemClock.sleep(100); ins.waitForIdleSync()
                    }
                    ins.waitForIdleSync()
                    assertArrayEquals(firstSource.readBytes(),imported.readBytes())
                    assertArrayEquals(secondSource.readBytes(),frame.readBytes())
                    assertLabel(scenario,"นำเข้าภาพเริ่มต้นสำเร็จ 2 ภาพ • รอตรวจ MASTER แยกแต่ละฉาก")
                    click(scenario,"Dismiss batch receipt") { v -> v is android.widget.Button && v.id==android.R.id.button1 && v.text.toString()=="✅ ตกลง" }
                    val savedScenes=org.json.JSONObject(File(folder,"story.json").readText()).getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
                    for(n in 0..1) {
                        assertEquals("pending",savedScenes.getJSONObject(n).optString("user_review"))
                        assertFalse(savedScenes.getJSONObject(n).has("approved_frame_sha256"))
                    }
                    checkScene(1,"ภาพเริ่มต้นฉาก: รอตรวจ MASTER")
                    blocked("🎬 ส่งภาพและคำสั่งไป Flow","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    click(scenario,"Next batch-imported scene") { v -> v is android.widget.Button && v.text.toString()=="ถัดไป ▶" }
                    checkScene(2,"ภาพเริ่มต้นฉาก: รอตรวจ MASTER")
                    blocked("🎬 ส่งภาพและคำสั่งไป Flow","ตรวจสอบและยืนยัน MASTER ของภาพฉากนี้ก่อน")
                    click(scenario,"Previous batch-imported scene") { v -> v is android.widget.Button && v.text.toString()=="◀ ก่อนหน้า" }
                    // The pager uses the same shared decoration for the negative action.
                    click(scenario,"Back to episode selector") { v -> v is android.widget.Button && v.id==android.R.id.button2 && v.text.toString()=="↩️ ◀ ย้อนกลับ" }
                    assertLabel(scenario,"📄 คำสั่ง Flow AI • เลือกตอน")
                    ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    ins.waitForIdleSync()
                    assertLabel(scenario,"HYBRID • แอปทำงานร่วมกับ AI")
                }
            }
            assertEquals(beforeRequests,GeminiStoryService.generationRequests.get())
            assertEquals(beforeHttp,StoryHttpAttempts.total())
        } finally {
            val edit=prefs.edit().remove("flow_ai_scene_index_${id}_EP1").remove("flow_dashboard_mode_$id")
            if(prior==null) edit.remove("project") else edit.putString("project",prior)
            edit.commit()
            folder.deleteRecursively()
            shell(ins,"wm size "+(Regex("Override size: (\\d+x\\d+)").find(oldSize)?.groupValues?.get(1) ?: "reset"))
            shell(ins,"wm density "+(Regex("Override density: (\\d+)").find(oldDensity)?.groupValues?.get(1) ?: "reset"))
            if(oldFont=="null") shell(ins,"settings delete system font_scale") else shell(ins,"settings put system font_scale $oldFont")
        }
    }

    private fun shell(ins:android.app.Instrumentation,cmd:String):String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd))
            .bufferedReader().use { it.readText().trim() }

    private fun findVisibleView(predicate:(android.view.View)->Boolean):android.view.View {
        fun find(v:android.view.View):android.view.View? {
            if(v.visibility!=android.view.View.VISIBLE || !v.isAttachedToWindow) return null
            if(predicate(v)) return v
            if(v is android.view.ViewGroup) for(i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        return android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed()
            .firstNotNullOfOrNull { find(it) } ?: throw AssertionError("Missing rendered view")
    }
    private fun reveal(v:android.view.View) {
        assertTrue("View not measured",v.width>0 && v.height>0)
        v.requestRectangleOnScreen(android.graphics.Rect(0,0,v.width,v.height),true)
        val visible=android.graphics.Rect()
        assertTrue("View cannot be scrolled into visibility",v.getGlobalVisibleRect(visible))
    }
    private fun click(scenario:ActivityScenario<StudioActivity>,step:String,predicate:(android.view.View)->Boolean) {
        scenario.onActivity {
            val v=try { findVisibleView(predicate) } catch(e:AssertionError) {
                throw AssertionError("Missing rendered view at step: $step",e)
            }
            reveal(v)
            assertTrue("View is disabled",v.isEnabled)
            assertTrue("Click not handled",v.performClick())
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
    private fun assertLabel(scenario:ActivityScenario<StudioActivity>,label:String) {
        scenario.onActivity {
            findVisibleView { v -> v is android.widget.TextView && v.text.toString()==label }
        }
    }
}
