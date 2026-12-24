package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryJobStatusTest {

    @Test fun dashboardFitsNarrowScreenAndLargeFont() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val automation=instrumentation.uiAutomation
        fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        val originalSize=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val originalScale=shell("settings get system font_scale")
        val prefs=context.getSharedPreferences("studio",android.content.Context.MODE_PRIVATE)
        val oldProject=prefs.getString("project",null)
        val id="layout-ui-"+java.util.UUID.randomUUID()
        val folder=java.io.File(context.filesDir,"studio/$id").apply { mkdirs() }
        val cast=listOf(JSONObject().put("name","A").put("master","CHARACTER_1.png"),JSONObject().put("name","B").put("master","CHARACTER_2.png"))
        val author=KotlinStoryAuthor(JSONObject().put("premise","ซองบนโต๊ะ"),1,1,cast,false)
        val plan=author.outline().put("character_mode","new").put("aspect_ratio","9:16").put("characters",org.json.JSONArray(cast))
        plan.getJSONArray("episodes").getJSONObject(0).put("scenes",author.batch(1,1,1).getJSONArray("scenes"))
        java.io.File(folder,"story.json").writeText(plan.toString())
        prefs.edit().putString("project",id).commit()
        try {
            val density=context.resources.displayMetrics.density
            val width=(320*density).toInt()
            val height=(720*density).toInt()
            shell("wm size ${width}x${height}")
            shell("settings put system font_scale 1.3")
            Thread.sleep(1500)
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    assertTrue(activity.resources.configuration.screenWidthDp<=360)
                    assertTrue(activity.resources.configuration.fontScale>=1.2f)
                    val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                    fun check(view: android.view.View) {
                        if(view.visibility!=android.view.View.VISIBLE) return
                        if(view is android.widget.TextView && view.width>0 && view.height>0) {
                            val layout=view.layout
                            if(layout!=null && view.maxLines==Int.MAX_VALUE) {
                                assertTrue("Text exceeds available height: "+view.text,
                                    layout.height<=view.height-view.compoundPaddingTop-view.compoundPaddingBottom+2)
                            }
                        }
                        if(view is android.view.ViewGroup) for(i in 0 until view.childCount) check(view.getChildAt(i))
                    }
                    check(root)
                }
            }
                shell("wm size ${(400*density).toInt()}x${height}")
                shell("settings put system font_scale 1.0")
                Thread.sleep(1500)
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                    val nav=requireNotNull(root.findViewWithTag<android.widget.LinearLayout>("director_bottom_navigation"))
                    assertEquals(4,nav.childCount)
                    assertEquals(listOf("หน้าหลัก","สตูดิโอ","ผลงาน","งานค้าง"),(0 until nav.childCount).map { nav.getChildAt(it).contentDescription.toString() })
                    val targets=(0 until nav.childCount).map { nav.getChildAt(it) }
                    assertTrue(targets.all { it.width>0 && it.height>=48*activity.resources.displayMetrics.density })
                    assertTrue(targets.zipWithNext().all { (first,next) -> first.right<=next.left })
                    assertNotNull(root.findViewWithTag<android.view.View>("director_home_project"))
                    assertNotNull(root.findViewWithTag<android.view.View>("director_global_settings"))
                }
                }
                shell("wm size ${width}x${height}")
                shell("settings put system font_scale 1.3")
                Thread.sleep(1500)
                fun scroll(node: android.view.accessibility.AccessibilityNodeInfo, forward: Boolean): Boolean {
                    if(node.isScrollable && node.performAction(if(forward) android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return true
                    for(i in 0 until node.childCount) if(node.getChild(i)?.let { scroll(it,forward) }==true) return true
                    return false
                }
                fun open(label: String) {
                    repeat(20) {
                        instrumentation.waitForIdleSync()
                        val root=automation.rootInActiveWindow ?: return@repeat
                        for(match in root.findAccessibilityNodeInfosByText(label)) {
                            if(match.text?.toString()!=label && match.contentDescription?.toString()!=label) continue
                            var node: android.view.accessibility.AccessibilityNodeInfo?=match
                            while(node!=null) {
                                if(node.isVisibleToUser && node.isClickable && node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return
                                node=node.parent
                            }
                        }
                        scroll(root,true)
                        Thread.sleep(150)
                    }
                    fail("Cannot open dashboard menu: $label")
                }
                val destinations=listOf(
                    listOf("สตูดิโอ","สื่อพร้อมโพสต์","ข้อมูลพร้อมโพสต์ของเรื่อง") to "สื่อเผยแพร่และการค้นหา",
                    listOf("ตั้งค่า","มาตรฐานคุณภาพ","ตรวจบทและคำสั่งของโปรเจกต์") to "ตรวจคำสั่ง • ",
                    listOf("ตั้งค่า","มาตรฐานคุณภาพ","ตรวจสอบ AI และระบบ") to "🩺 ศูนย์ตรวจสอบ AI และระบบ",
                    listOf("ผลงาน","คลัง MASTER") to "คลัง MASTER • เลือกหมวด",
                    listOf("สตูดิโอ","โปรเจกต์ของฉัน • เปิดเรื่องและทำงานต่อ","ตรวจบท") to "ตรวจคำสั่ง • ",
                    listOf("สตูดิโอ","โปรเจกต์ของฉัน • เปิดเรื่องและทำงานต่อ","ส่งภาพไป ChatGPT") to "🎬 สร้างภาพ",
                    listOf("สตูดิโอ","โปรเจกต์ของฉัน • เปิดเรื่องและทำงานต่อ","คำสั่ง Flow") to "🎬 คำสั่ง Flow",
                    listOf("สตูดิโอ","โปรเจกต์ของฉัน • เปิดเรื่องและทำงานต่อ","เรื่องที่บันทึก") to "📚 เลือกชื่อช่อง",
                    listOf("สตูดิโอ","เครื่องมือผลิตภาพและวิดีโอ") to "🧰 เครื่องมือเพิ่มเติม",
                    listOf("ตั้งค่า") to "ตั้งค่า DIRECTOR X",
                    listOf("🎬 สร้างเรื่องอัจฉริยะ") to "ขั้นแรก • เลือกชื่อช่อง",
                    listOf("สตูดิโอ","สื่อพร้อมโพสต์") to "สื่อพร้อมโพสต์"
                )
                fun destinationVisible(node: android.view.accessibility.AccessibilityNodeInfo, expected: String): Boolean {
                    val title=node.text?.toString().orEmpty()
                    if(node.isVisibleToUser && (title==expected || (expected.endsWith(" ") && title.startsWith(expected)))) return true
                    for(i in 0 until node.childCount) if(node.getChild(i)?.let { destinationVisible(it,expected) }==true) return true
                    return false
                }
                for((route,expected) in destinations) {
                    androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    instrumentation.waitForIdleSync()
                    val label=route.joinToString(" → ")
                    route.forEach { open(it); instrumentation.waitForIdleSync() }
                    instrumentation.waitForIdleSync()
                    val window=automation.rootInActiveWindow
                    assertNotNull("No window after opening $label",window)
                    assertEquals(context.packageName,window.packageName.toString())
                    assertTrue("Empty menu $label",window.childCount>0)
                    var destinationFound=destinationVisible(window,expected)
                    repeat(30) {
                        if(!destinationFound) {
                            android.os.SystemClock.sleep(200)
                            instrumentation.waitForIdleSync()
                            destinationFound=automation.rootInActiveWindow?.let { destinationVisible(it,expected) }==true
                        }
                    }
                    assertTrue("Wrong destination for $label; expected $expected",destinationFound)
                    instrumentation.waitForIdleSync()
                    }
                }
        } finally {
            prefs.edit().putString("project",oldProject).commit()
            folder.deleteRecursively()
            shell(if(originalSize==null) "wm size reset" else "wm size $originalSize")
            shell(if(originalScale=="null") "settings delete system font_scale" else "settings put system font_scale $originalScale")
        }
    }

    @Test fun dashboardMeasuredAtAllSixteenDisplayConfigurations() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        fun shell(cmd:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText().trim() }
        val size=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val density=Regex("Override density: (\\d+)").find(shell("wm density"))?.groupValues?.get(1)
        val font=shell("settings get system font_scale")
        fun measure(v:android.view.View) {
            if(v is android.widget.TextView) {
                val layout=requireNotNull(v.layout)
                val available=v.width-v.compoundPaddingLeft-v.compoundPaddingRight
                assertTrue("empty text bounds ${v.text}",available>0)
                assertTrue("clipped height ${v.text}",layout.height<=v.height-v.compoundPaddingTop-v.compoundPaddingBottom+2)
                for(line in 0 until layout.lineCount) {
                    assertEquals(0,layout.getEllipsisCount(line))
                    // getLineWidth includes trailing spaces at soft wraps; getLineMax measures visible text.
                    assertTrue("clipped width ${v.text} line=$line visible=${layout.getLineMax(line)} available=$available",layout.getLineMax(line)<=available+1f)
                }
            }
            if(v is android.view.ViewGroup) for(i in 0 until v.childCount) measure(v.getChildAt(i))
        }
        try {
            shell("wm density 320")
            for(width in listOf(320,360,393,411)) for(scale in listOf(1f,1.15f,1.3f,1.5f)) {
                shell("wm size ${width*2}x1440")
                shell("settings put system font_scale $scale")
                android.os.SystemClock.sleep(1500)
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    ins.waitForIdleSync()
                    scenario.onActivity { activity ->
                        val config=activity.resources.configuration
                        assertTrue("width=$width actual=${config.screenWidthDp}",config.screenWidthDp in width-2..width)
                        assertEquals(scale,config.fontScale,0.01f)
                        val root=activity.findViewById<android.view.View>(android.R.id.content)
                        val identity=requireNotNull(root.findViewWithTag<android.view.View>("director_home_identity"))
                        val channel=requireNotNull(root.findViewWithTag<android.widget.TextView>("director_home_channel"))
                        val project=requireNotNull(root.findViewWithTag<android.view.View>("director_home_project"))
                        val recovery=requireNotNull(root.findViewWithTag<android.view.View>("director_home_recovery"))
                        val gear=requireNotNull(root.findViewWithTag<android.view.View>("director_global_settings"))
                        val nav=requireNotNull(root.findViewWithTag<android.widget.LinearLayout>("director_bottom_navigation"))
                        assertEquals(4,nav.childCount)
                        val tabs=(0 until nav.childCount).map { nav.getChildAt(it) }
                        assertEquals(listOf("หน้าหลัก","สตูดิโอ","ผลงาน","งานค้าง"),tabs.map { it.contentDescription.toString() })
                        assertTrue(tabs.first().isSelected)
                        assertTrue(tabs.zipWithNext().all { (first,next) -> first.right<=next.left })
                        assertSame(identity.parent,channel.parent)
                        assertNotSame(project.parent,recovery.parent)
                        assertTrue(identity.bottom<=channel.top)
                        val summary=requireNotNull(root.findViewWithTag<android.view.View>("director_home_ai_summary"))
                        assertTrue(channel.bottom<=summary.top)
                        assertTrue(channel.text.startsWith("ช่องเรื่องใหม่:"))
                        assertFalse(project.isShown)
                        assertFalse(recovery.isShown)
                        val tiles=tabs+listOf(summary,gear,channel)
                        for(tile in tiles) {
                            assertTrue(tile.width>0 && tile.height>=48*activity.resources.displayMetrics.density)
                            measure(tile)
                        }
                        assertTrue(tabs[1].performClick())
                    }
                    ins.waitForIdleSync()
                    scenario.onActivity { activity ->
                        val root=activity.findViewById<android.view.View>(android.R.id.content)
                        val project=requireNotNull(root.findViewWithTag<android.view.View>("director_home_project"))
                        assertTrue(project.isShown && project.width>0 && project.height>=48*activity.resources.displayMetrics.density)
                        measure(project)
                        assertTrue(requireNotNull(root.findViewWithTag<android.view.View>("director_nav_3")).performClick())
                    }
                    ins.waitForIdleSync()
                    scenario.onActivity { activity ->
                        val root=activity.findViewById<android.view.View>(android.R.id.content)
                        val recovery=requireNotNull(root.findViewWithTag<android.view.View>("director_home_recovery"))
                        assertTrue(recovery.isShown && recovery.width>0 && recovery.height>=48*activity.resources.displayMetrics.density)
                        measure(recovery)
                        assertTrue(requireNotNull(root.findViewWithTag<android.view.View>("director_nav_0")).performClick())
                        android.util.Log.i("UI727","MEASURED_HOME $width/$scale PASS")
                    }
                }
            }
        } finally {
            shell("wm size "+(size ?: "reset"))
            shell("wm density "+(density ?: "reset"))
            if(font=="null") shell("settings delete system font_scale") else shell("settings put system font_scale $font")
        }
    }

    @Test fun socialMenuMeasuredAtAllSixteenDisplayConfigurations() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        fun shell(cmd:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText().trim() }
        val size=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val density=Regex("Override density: (\\d+)").find(shell("wm density"))?.groupValues?.get(1)
        val font=shell("settings get system font_scale")
        try {
            shell("wm density 320")
            for(width in listOf(320,360,393,411)) for(scale in listOf(1f,1.15f,1.3f,1.5f)) {
                shell("wm size ${width*2}x1440")
                shell("settings put system font_scale $scale")
                android.os.SystemClock.sleep(1500)
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        assertTrue(activity.resources.configuration.screenWidthDp in width-2..width)
                        assertEquals(scale,activity.resources.configuration.fontScale,0.01f)
                        StudioActivity::class.java.getDeclaredMethod("socialPostMenu").apply { isAccessible=true }.invoke(activity)
                    }
                    ins.waitForIdleSync()
                    ins.runOnMainSync {
                        val rows=mutableListOf<android.view.View>()
                        fun collect(v:android.view.View) {
                            if(v.contentDescription?.toString()?.startsWith("ตัวเลือก ")==true && v.isClickable) rows.add(v)
                            if(v is android.view.ViewGroup) for(i in 0 until v.childCount) collect(v.getChildAt(i))
                        }
                        android.view.inspector.WindowInspector.getGlobalWindowViews().forEach { collect(it) }
                        assertEquals("social menu rows $width/$scale",6,rows.size)
                        assertEquals(SocialPostContract.postMenuLabels,rows.map { it.contentDescription.toString().substringAfter(": ") })
                        assertTrue(rows.none { it.contentDescription.toString().contains("กำหนดหัวข้อเอง") })
                        fun measure(v:android.view.View) {
                            if(v is android.widget.TextView) {
                                val layout=requireNotNull(v.layout)
                                val available=v.width-v.compoundPaddingLeft-v.compoundPaddingRight
                                assertTrue("empty text bounds ${v.text}",available>0)
                                assertTrue("clipped height ${v.text}",layout.height<=v.height-v.compoundPaddingTop-v.compoundPaddingBottom+2)
                                for(line in 0 until layout.lineCount) {
                                    assertEquals(0,layout.getEllipsisCount(line))
                                    // getLineWidth includes trailing spaces at soft wraps; getLineMax measures visible text.
                                    assertTrue("clipped width ${v.text} line=$line visible=${layout.getLineMax(line)} available=$available",layout.getLineMax(line)<=available+1f)
                                }
                            }
                            if(v is android.view.ViewGroup) for(i in 0 until v.childCount) measure(v.getChildAt(i))
                        }
                        for(row in rows) {
                            assertTrue(row.width>0 && row.height>=48*row.resources.displayMetrics.density)
                            measure(row)
                        }
                        assertTrue(rows.zipWithNext().all { (first,next) -> first.bottom<=next.top })
                        android.util.Log.i("UI727","MEASURED_SOCIAL_MENU $width/$scale PASS")
                    }
                }
                // Exercise the actual feedback form at the same measured configuration.
                // Never persist this UI fixture to the user's draft directory.
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        assertTrue(activity.resources.configuration.screenWidthDp in width-2..width)
                        assertEquals(scale,activity.resources.configuration.fontScale,0.01f)
                        StudioActivity::class.java.getDeclaredMethod("editShortFeedback",JSONObject::class.java)
                            .apply { isAccessible=true }.invoke(activity,JSONObject())
                    }
                    ins.waitForIdleSync()
                    ins.runOnMainSync {
                        val fields=mutableListOf<android.widget.EditText>()
                        fun collectFields(view:android.view.View) {
                            if(view is android.widget.EditText && view.contentDescription?.toString().orEmpty() in ShortFeedback.labels) fields.add(view)
                            if(view is android.view.ViewGroup) for(i in 0 until view.childCount) collectFields(view.getChildAt(i))
                        }
                        android.view.inspector.WindowInspector.getGlobalWindowViews().forEach { collectFields(it) }
                        assertEquals("feedback $width/$scale",ShortFeedback.labels,fields.map { it.contentDescription.toString() })
                        for(field in fields) {
                            val panel=field.parent as android.view.ViewGroup
                            val label=panel.getChildAt(panel.indexOfChild(field)-1) as android.widget.TextView
                            val layout=requireNotNull(label.layout)
                            assertTrue(field.isEnabled && field.width>0 && field.height>0)
                            assertTrue(label.text.toString().startsWith(field.contentDescription.toString()))
                            assertTrue(layout.height<=label.height-label.compoundPaddingTop-label.compoundPaddingBottom+2)
                            for(line in 0 until layout.lineCount) {
                                assertEquals(0,layout.getEllipsisCount(line))
                                assertTrue(layout.getLineMax(line)<=label.width-label.compoundPaddingLeft-label.compoundPaddingRight+1f)
                            }
                        }
                        android.util.Log.i("UI735","MEASURED_SHORT_FEEDBACK $width/$scale PASS")
                    }
                }
            }
        } finally {
            shell("wm size "+(size ?: "reset"))
            shell("wm density "+(density ?: "reset"))
            if(font=="null") shell("settings delete system font_scale") else shell("settings put system font_scale $font")
        }
    }

    @Test fun settingsAndSocialSubmenuMeasuredAtExtremeDisplayConfigurations() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        fun shell(cmd:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText().trim() }
        val size=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val density=Regex("Override density: (\\d+)").find(shell("wm density"))?.groupValues?.get(1)
        val font=shell("settings get system font_scale")
        val menus=listOf("globalSettingsMenu" to 6,"apiSettingsCenter" to 7,"socialBrainMenu" to 11,"socialPostSize" to 2)
        try {
            shell("wm density 320")
            for(width in listOf(320,360,393,411)) for(scale in listOf(1f,1.15f,1.3f,1.5f)) {
                shell("wm size ${width*2}x1440")
                shell("settings put system font_scale $scale")
                android.os.SystemClock.sleep(1500)
                for((menu,count) in menus) {
                    androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                        scenario.onActivity { activity ->
                            assertTrue(activity.resources.configuration.screenWidthDp in width-2..width)
                            assertEquals(scale,activity.resources.configuration.fontScale,0.01f)
                            if(menu=="socialPostSize") StudioActivity::class.java.getDeclaredMethod(menu,String::class.java).apply { isAccessible=true }.invoke(activity,"ข้อคิดชีวิตและการเริ่มต้นใหม่")
                            else StudioActivity::class.java.getDeclaredMethod(menu).apply { isAccessible=true }.invoke(activity)
                        }
                        // Dialog window focus and layout are delivered asynchronously.
                        // Wait for the actual dialog rows to be attached and measured.
                        val deadline=android.os.SystemClock.elapsedRealtime()+5000
                        fun collectRows(): List<android.view.View> {
                            val rows=mutableListOf<android.view.View>()
                            fun collect(v:android.view.View) {
                                if(v.contentDescription?.toString()?.startsWith("ตัวเลือก ")==true && v.isClickable) rows.add(v)
                                if(v is android.view.ViewGroup) for(i in 0 until v.childCount) collect(v.getChildAt(i))
                            }
                            android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it.isShown && it.hasWindowFocus() }.forEach { collect(it) }
                            return rows
                        }
                        var ready=false
                        while(!ready && android.os.SystemClock.elapsedRealtime()<deadline) {
                            ins.waitForIdleSync()
                            ins.runOnMainSync {
                                val rows=collectRows()
                                ready=rows.size==count && rows.all { it.isAttachedToWindow && it.width>0 && it.height>0 }
                            }
                            if(!ready) android.os.SystemClock.sleep(100)
                        }
                        ins.runOnMainSync {
                            val rows=collectRows()
                            assertEquals("$menu $width/$scale",count,rows.size)
                            if(menu=="socialPostSize") assertEquals(listOf("4:5 • 1080 × 1350","9:16 • 1080 × 1920"),rows.map { it.contentDescription.toString().substringAfter(": ") })
                            assertTrue("Dialog rows not measured: $menu $width/$scale",ready)
                            fun measure(v:android.view.View) {
                                if(v is android.widget.TextView) {
                                    val layout=requireNotNull(v.layout)
                                    val available=v.width-v.compoundPaddingLeft-v.compoundPaddingRight
                                    assertTrue("empty text bounds ${v.text}",available>0)
                                    assertTrue("clipped height ${v.text}",layout.height<=v.height-v.compoundPaddingTop-v.compoundPaddingBottom+2)
                                    for(line in 0 until layout.lineCount) {
                                        assertEquals(0,layout.getEllipsisCount(line))
                                        // getLineWidth includes trailing spaces at soft wraps; getLineMax measures visible text.
                                    assertTrue("clipped width ${v.text} line=$line visible=${layout.getLineMax(line)} available=$available",layout.getLineMax(line)<=available+1f)
                                    }
                                }
                                if(v is android.view.ViewGroup) for(i in 0 until v.childCount) measure(v.getChildAt(i))
                            }
                            rows.forEach { row ->
                                assertTrue(row.width>0 && row.height>=48*row.resources.displayMetrics.density)
                                measure(row)
                            }
                            assertTrue(rows.zipWithNext().all { (first,next) -> first.bottom<=next.top })
                            android.util.Log.i("UI727","MEASURED_SUBMENU $menu $width/$scale PASS")
                        }
                    }
                }
            }
        } finally {
            shell("wm size "+(size ?: "reset"))
            shell("wm density "+(density ?: "reset"))
            if(font=="null") shell("settings delete system font_scale") else shell("settings put system font_scale $font")
        }
    }

    @Test fun socialSubmenusNavigateThroughRenderedChoices() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val automation=ins.uiAutomation
        fun open(label:String) {
            var clicked=false
            repeat(60) {
                ins.waitForIdleSync()
                ins.runOnMainSync {
                    fun find(view:android.view.View):android.view.View? {
                        val desc=view.contentDescription?.toString().orEmpty()
                        val text=(view as? android.widget.TextView)?.text?.toString().orEmpty()
                        if(view.isShown && view.isEnabled && view.isClickable &&
                            (desc==label || desc.endsWith(": "+label) || desc.substringAfter(": ").substringBefore("\n")==label || text==label)) return view
                        if(view is android.view.ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                        return null
                    }
                    val row=android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed()
                        .filter { it.isShown && it.hasWindowFocus() }.mapNotNull { find(it) }.firstOrNull()
                    if(row!=null) {
                        var parent=row.parent
                        while(parent is android.view.View) {
                            if(parent is android.widget.ScrollView) {
                                val rect=android.graphics.Rect(0,0,row.width,row.height)
                                parent.offsetDescendantRectToMyCoords(row,rect)
                                parent.scrollTo(0,(rect.top-parent.height/3).coerceAtLeast(0))
                            }
                            parent=parent.parent
                        }
                        row.requestRectangleOnScreen(android.graphics.Rect(0,0,row.width,row.height),true)
                        val visible=android.graphics.Rect()
                        if(row.getGlobalVisibleRect(visible) && visible.width()>0 && visible.height()>=minOf(row.height,(48*row.resources.displayMetrics.density).toInt()))
                            clicked=row.performClick()
                    }
                }
                if(clicked) return
                android.os.SystemClock.sleep(250)
            }
            fail("Cannot navigate to "+label)
        }
        fun visibleTitle(expected:String):Boolean {
            val root=automation.rootInActiveWindow ?: return false
            fun contains(node:android.view.accessibility.AccessibilityNodeInfo):Boolean {
                if(node.isVisibleToUser && node.text?.toString()==expected) return true
                for(i in 0 until node.childCount) if(node.getChild(i)?.let { contains(it) }==true) return true
                return false
            }
            return contains(root)
        }
        for((route,title) in listOf(
            listOf("เลือกหมวดหมู่") to "เลือกหมวดหมู่ภาพโพสต์",
            listOf("ตั้งค่า AI และเครดิต","AI สร้างเนื้อหา • ผู้คิดและผู้ตรวจ","เลือกผู้คิดเนื้อหา") to "เลือก AI",
            listOf("ตั้งค่า AI และเครดิต","AI สร้างเนื้อหา • ผู้คิดและผู้ตรวจ","เลือกผู้ตรวจสอบ") to "เลือก AI",
            listOf("ตั้งค่า AI และเครดิต","AI สร้างเนื้อหา • ผู้คิดและผู้ตรวจ","เลือกโมเดลผู้คิด") to "เลือกโมเดล",
            listOf("ตั้งค่า AI และเครดิต","AI สร้างเนื้อหา • ผู้คิดและผู้ตรวจ","เลือกโมเดลผู้ตรวจ") to "เลือกโมเดล"
        )) {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    StudioActivity::class.java.getDeclaredMethod("socialPostMenu").apply { isAccessible=true }.invoke(activity)
                }
                route.forEach { open(it); ins.waitForIdleSync() }
                var found=visibleTitle(title)
                repeat(30) {
                    if(!found) {
                        android.os.SystemClock.sleep(200)
                        ins.waitForIdleSync()
                        found=visibleTitle(title)
                    }
                }
                assertTrue("Wrong destination: "+route.joinToString(" / "),found)
                if(route.size==1 && route.first()=="เลือกหมวดหมู่") {
                    // Accessibility may expose the destination title before its decor
                    // receives focus (observed on API 35 after the menu transition).
                    // Read only the visible window containing the exact destination
                    // title; wait for layout, then require all eight rendered rows.
                    var rows=emptyList<String>()
                    val expected=SocialPostContract.groupLabels()
                    val deadline=android.os.SystemClock.uptimeMillis()+8000
                    do {
                        ins.waitForIdleSync()
                        ins.runOnMainSync {
                            fun hasTitle(v:android.view.View):Boolean {
                                if(v is android.widget.TextView && v.isShown && v.text.toString()==title) return true
                                if(v is android.view.ViewGroup) for(i in 0 until v.childCount)
                                    if(hasTitle(v.getChildAt(i))) return true
                                return false
                            }
                            val window=android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed()
                                .firstOrNull { it.isShown && hasTitle(it) }
                            val rendered=mutableListOf<String>()
                            fun collect(v:android.view.View) {
                                if(v.isClickable && v.isEnabled && v.isShown && v.width>0 && v.height>0 &&
                                    v.contentDescription?.toString()?.startsWith("ตัวเลือก ")==true)
                                    rendered.add(v.contentDescription.toString().substringAfter(": "))
                                if(v is android.view.ViewGroup) for(i in 0 until v.childCount) collect(v.getChildAt(i))
                            }
                            if(window!=null) collect(window)
                            rows=rendered
                        }
                        if(rows==expected) break
                        android.os.SystemClock.sleep(100)
                    } while(android.os.SystemClock.uptimeMillis()<deadline)
                    assertEquals("Rendered category labels in destination window",expected,rows)
                    assertEquals(8,rows.size)
                }
                // Back is asynchronous. Do not close the scenario while its parent
                // dialog is being restored or let Back land in the next route.
                // The accessibility title can appear before the destination window
                // owns input focus. Dispatch Back only after that window is ready.
                var destinationFocused=false
                val focusDeadline=android.os.SystemClock.uptimeMillis()+8000
                do {
                    ins.waitForIdleSync()
                    ins.runOnMainSync {
                        fun hasDestination(v:android.view.View):Boolean {
                            if(v is android.widget.TextView && v.isShown && v.text.toString()==title) return true
                            if(v is android.view.ViewGroup) for(i in 0 until v.childCount)
                                if(hasDestination(v.getChildAt(i))) return true
                            return false
                        }
                        destinationFocused=android.view.inspector.WindowInspector.getGlobalWindowViews()
                            .any { it.isShown && it.hasWindowFocus() && hasDestination(it) }
                    }
                    if(!destinationFocused) android.os.SystemClock.sleep(100)
                } while(!destinationFocused && android.os.SystemClock.uptimeMillis()<focusDeadline)
                assertTrue("Destination did not acquire input focus: "+title,destinationFocused)
                assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                val parentTitle=if(route.size==1) "8. ภาพโพสต์และแคปชั่น" else "AI สร้างเนื้อหา • "+SocialPostContract.brandCredit
                val deadline=android.os.SystemClock.uptimeMillis()+8000
                while(!visibleTitle(parentTitle) && android.os.SystemClock.uptimeMillis()<deadline) {
                    ins.waitForIdleSync()
                    android.os.SystemClock.sleep(100)
                }
                val actualWindow=automation.rootInActiveWindow?.let { root ->
                    val texts=mutableListOf<String>()
                    fun collect(node:android.view.accessibility.AccessibilityNodeInfo) {
                        if(node.isVisibleToUser) node.text?.toString()?.let { texts.add(it) }
                        for(i in 0 until node.childCount) node.getChild(i)?.let { collect(it) }
                    }
                    collect(root)
                    texts.take(20).joinToString(" | ")
                }.orEmpty()
                assertTrue("Back did not restore "+parentTitle+" after "+route.joinToString(" / ")+"; visible="+actualWindow,visibleTitle(parentTitle))
            }
        }
    }

    @Test fun actualPostCreditPixelsAndSourceArePreservedAcrossImports() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val root=java.io.File(context.cacheDir,"brand-test-"+java.util.UUID.randomUUID())
        val post=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("size",0).put("quote","ชีวิตเรียบง่าย")
        val source=android.graphics.Bitmap.createBitmap(1080,1350,android.graphics.Bitmap.Config.ARGB_8888)
        source.eraseColor(android.graphics.Color.BLUE)
        val raw=java.io.ByteArrayOutputStream().use {
            assertTrue(source.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)); it.toByteArray()
        }
        source.recycle()
        try {
            val out=PostBrandImage.render(root,post,raw.inputStream())
            val original=java.io.File(out.parentFile,"original")
            assertArrayEquals(raw,original.readBytes())
            assertEquals(out,PostBrandImage.verified(root,post))
            assertEquals(out,PostBrandImage.render(root,post,raw.inputStream()))
            val bitmap=android.graphics.BitmapFactory.decodeFile(out.path)
            try {
                assertEquals(1080,bitmap.width); assertEquals(1350,bitmap.height)
                assertEquals(android.graphics.Color.BLUE,bitmap.getPixel(50,50))
                assertEquals(android.graphics.Color.BLUE,bitmap.getPixel(10,1340))
                assertEquals(android.graphics.Color.BLUE,bitmap.getPixel(1070,1280))
                var glyphPixels=0
                for(y in 1230..1340) for(x in 270..810)
                    if(bitmap.getPixel(x,y)==android.graphics.Color.WHITE) glyphPixels++
                assertTrue("credit glyph pixels not rendered",glyphPixels>50)
            } finally { bitmap.recycle() }
            assertTrue(runCatching { out.inputStream().use { PostBrandImage.render(root,post,it) } }.isFailure)
            assertEquals(out,PostBrandImage.verified(root,post))
            out.appendBytes(byteArrayOf(42))
            assertTrue(runCatching { PostBrandImage.verified(root,post) }.isFailure)
            assertArrayEquals(raw,original.readBytes())
        } finally { root.deleteRecursively() }
    }

    @Test fun confirmedCreditDoesNotStampAgain() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val root=java.io.File(context.cacheDir,"brand-confirmed-"+java.util.UUID.randomUUID())
        val post=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("size",0).put("quote","ทดสอบเครดิตเดิม")
        val source=android.graphics.Bitmap.createBitmap(1080,1350,android.graphics.Bitmap.Config.ARGB_8888)
        source.eraseColor(android.graphics.Color.BLUE)
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color=android.graphics.Color.WHITE; textSize=32f
        }
        android.graphics.Canvas(source).drawText(SocialPostContract.brandCredit,300f,1280f,paint)
        val raw=java.io.ByteArrayOutputStream().use {
            assertTrue(source.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)); it.toByteArray()
        }
        try {
            val out=PostBrandImage.render(root,post,raw.inputStream(),true)
            val actual=android.graphics.BitmapFactory.decodeFile(out.path)
            try { assertTrue(source.sameAs(actual)) } finally { actual.recycle() }
            assertArrayEquals(raw,java.io.File(out.parentFile,"original").readBytes())
            assertEquals("user_confirmed",JSONObject(java.io.File(out.parentFile,"evidence.json").readText()).getString("creditSource"))
            assertEquals(out,PostBrandImage.verified(root,post))
        } finally { source.recycle(); root.deleteRecursively() }
    }

    @Test fun contentResearchPersistsOnlyRealReferenceEvidenceWithoutModelBudget() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val root=java.io.File(context.cacheDir,"research-"+java.util.UUID.randomUUID())
        val journal=java.io.File(root,"job.json")
        val topic="เขียนบทความ"
        try {
            val job=SocialPostJob(journal)
            val initial=job.begin(topic,3,"history")
            var fetches=0
            val result=requireNotNull(job.research(topic) {
                SocialContentResearch.retrieve(topic) { url ->
                    fetches++
                    assertEquals("https://dltv.ac.th/teachplan/episode/81533",url)
                    "<html><body><h3>สาระสำคัญ/ความคิดรวมยอด</h3><p>การเขียนแสดงความคิดเห็นอย่างมีเหตุผล ใช้ภาษาอย่างสร้างสรรค์</p><h3>ตัวชี้วัด/จุดประสงค์การเรียนรู้</h3></body></html>"
                }
            })
            assertEquals("retrieved",result.getString("status"))
            assertEquals(0,result.getInt("modelRequests"))
            assertTrue(SocialContentResearch.guidance(result).contains("DLTV"))
            val reopened=SocialPostJob(journal)
            assertEquals(result.toString(),reopened.research(topic) { error("must not repeat lookup") }.toString())
            assertEquals(1,fetches)
            val row=requireNotNull(reopened.read())
            assertEquals(initial.getString("jobId"),row.getString("jobId"))
            assertEquals(initial.optInt("clientCallsLifetime"),row.optInt("clientCallsLifetime"))
            assertEquals(initial.optLong("httpPostsLifetime"),row.optLong("httpPostsLifetime"))
            val unavailable=SocialContentResearch.retrieve(topic) { error("offline") }
            assertEquals("unavailable",unavailable.getString("status"))
            assertFalse(unavailable.has("url"))
            assertEquals("unavailable",SocialContentResearch.retrieve(topic) { "<html>unrelated page</html>" }.getString("status"))
            assertTrue(SocialContentResearch.guidance(unavailable).contains("ไม่มีข้อมูลเว็บ"))
            val ordinary=SocialContentResearch.retrieve("ชีวิตและข้อคิด") { error("ordinary creative work must not fetch") }
            assertEquals("not_required",ordinary.getString("status"))
            assertFalse(ordinary.has("url"))
            assertEquals(0,ordinary.getInt("modelRequests"))
        } finally { root.deleteRecursively() }
    }

    @Test fun dualAspectCreditFilesStayIndependentAndKeepParentIdentity() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val root=java.io.File(context.cacheDir,"dual-brand-"+java.util.UUID.randomUUID())
        val parent=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("jobId",java.util.UUID.randomUUID().toString())
            .put("size",3).put("quote","ชีวิตเรียบง่าย").put("caption","พักให้ใจได้หายใจ")
        val originalParent=parent.toString()
        val first=SocialPostContract.imageVariant(parent,0)
        val second=SocialPostContract.imageVariant(parent,2)
        fun png(height:Int,color:Int):ByteArray {
            val b=android.graphics.Bitmap.createBitmap(1080,height,android.graphics.Bitmap.Config.ARGB_8888)
            return try {
                b.eraseColor(color)
                java.io.ByteArrayOutputStream().use {
                    assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)); it.toByteArray()
                }
            } finally { b.recycle() }
        }
        val rawFirst=png(1350,android.graphics.Color.BLUE)
        val rawSecond=png(1920,android.graphics.Color.GREEN)
        try {
            val a=PostBrandImage.render(root,first,rawFirst.inputStream())
            val savedFirst=a.readBytes()
            assertTrue(runCatching { PostBrandImage.render(root,second,rawFirst.inputStream()) }.isFailure)
            val b=PostBrandImage.render(root,second,rawSecond.inputStream())
            assertNotEquals(a,b)
            assertArrayEquals(savedFirst,a.readBytes())
            assertEquals(a,PostBrandImage.verified(root,first))
            assertEquals(b,PostBrandImage.verified(root,second))
            assertArrayEquals(rawFirst,java.io.File(a.parentFile,"original").readBytes())
            assertArrayEquals(rawSecond,java.io.File(b.parentFile,"original").readBytes())
            for((file,height) in listOf(a to 1350,b to 1920)) {
                val image=android.graphics.BitmapFactory.decodeFile(file.path)
                try {
                    assertEquals(1080,image.width); assertEquals(height,image.height)
                    var glyphs=0
                    for(y in (height*0.91).toInt() until height) for(x in 270..810)
                        if(image.getPixel(x,y)==android.graphics.Color.WHITE) glyphs++
                    assertTrue("missing credit at height "+height,glyphs>50)
                } finally { image.recycle() }
            }
            assertEquals(parent.getString("id"),first.getString("id"))
            assertEquals(parent.getString("jobId"),second.getString("jobId"))
            assertEquals(first.getString("caption"),second.getString("caption"))
            assertEquals(originalParent,parent.toString())
        } finally { root.deleteRecursively() }
    }

    @Test fun smartVisualDraftUsesNoMasterWhenNatureSelected() {
        val post=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("size",0)
            .put("topic",SocialPostContract.shareCategories[12]).put("quote","ใจสงบ")
            .put("caption","พักใจในธรรมชาติ")
        val kind=SocialPostContract.chooseVisualKind(post,emptyList())
        assertEquals("nature",kind)
        post.put("visualKind",kind)
        val prompt=SocialPostContract.visualDraftPrompt(post)
        assertTrue(prompt.contains("ไม่ใช้ MASTER"))
        assertTrue(prompt.contains("ใจสงบ"))
        assertTrue(prompt.contains("ฝังข้อความ "+SocialPostContract.brandCredit+" หนึ่งครั้ง"))
        assertTrue(prompt.contains("ไม่สร้างแถบสี"))
        assertFalse(prompt.contains("9%"))
        assertEquals("MASTER",SocialPostContract.visualKind(JSONObject()))
    }

    @Test fun savedSocialPostReopensThroughLatestAndHistoryAndCopiesExactCaption() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val directory=java.io.File(context.filesDir,"social_posts")
        val id=java.util.UUID.randomUUID().toString()
        val file=java.io.File(directory,id+".json")
        val post=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("id",id).put("topic","ชีวิต").put("size",0)
            put("title","ทดสอบเรียกคืนโพสต์").put("quote","วันนี้เริ่มต้นใหม่ได้เสมอ")
            put("caption","เก็บบทเรียนจากเมื่อวานแล้วตั้งใจทำวันนี้").put("hashtags","#ข้อคิด")
            put("createdAt",Long.MAX_VALUE)
        }
        SocialPostContract.save(directory,post)
        val expected=SocialPostContract.savedCaption(post)
        val bytes=file.readBytes()
        try {
            for(methodName in listOf("openLatestSocialPost","socialPostHistory")) {
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        StudioActivity::class.java.getDeclaredMethod(methodName).apply { isAccessible=true }.invoke(activity)
                    }
                    instrumentation.waitForIdleSync()
                    fun clickText(value:String) {
                        scenario.onActivity { activity ->
                            val windows=android.view.inspector.WindowInspector.getGlobalWindowViews()
                            fun find(view:android.view.View):android.view.View? {
                                if(view is android.widget.TextView && view.text.toString()==value) return view
                                if(view is android.view.ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                                return null
                            }
                            val target=windows.mapNotNull { find(it) }.firstOrNull()
                            assertNotNull("Missing rendered text: "+value,target)
                            var clickable=target!!
                            while(!clickable.isClickable && clickable.parent is android.view.View) clickable=clickable.parent as android.view.View
                            assertTrue(clickable.performClick())
                        }
                        instrumentation.waitForIdleSync()
                    }
                    if(methodName=="socialPostHistory") clickText(SocialPostContract.historyLabel(post))
                    scenario.onActivity {
                        fun contains(view:android.view.View,value:String):Boolean {
                            if(view is android.widget.TextView && view.text.toString()==value) return true
                            return view is android.view.ViewGroup && (0 until view.childCount).any { contains(view.getChildAt(it),value) }
                        }
                        val windows=android.view.inspector.WindowInspector.getGlobalWindowViews()
                        assertFalse(windows.any { contains(it,"นำเข้าภาพต้นฉบับและประทับเครดิต") })
                        assertTrue(windows.any { contains(it,"จัดการไฟล์ภาพ") })
                    }
                    clickText("📋 คัดลอกแคปชั่นพร้อมแฮชแท็ก")
                    scenario.onActivity { activity ->
                        val clipboard=activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        assertEquals(expected,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                    }
                    assertArrayEquals(bytes,file.readBytes())
                }
            }
        } finally { file.delete() }
    }

    @Test fun socialHandoffResumeAndColdActivityLaunchRestoreExactPost() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="social_handoff_post"
        val previous=prefs.getString(key,null)
        val directory=java.io.File(context.filesDir,"social_posts")
        val files=mutableListOf<java.io.File>()
        fun seed(quote:String,caption:String,created:Long):JSONObject {
            val post=JSONObject().apply {
                SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
                put("id",java.util.UUID.randomUUID().toString()).put("topic","ชีวิต").put("size",0)
                put("title",quote).put("quote",quote).put("caption",caption)
                put("hashtags","#ข้อคิด").put("createdAt",created)
            }
            SocialPostContract.save(directory,post)
            files.add(java.io.File(directory,post.getString("id")+".json"))
            return post
        }
        try {
            prefs.edit().remove(key).commit()
            val older=seed("เรียนรู้จากวันวาน","ตั้งใจทำสิ่งตรงหน้าให้ดีที่สุด",System.currentTimeMillis()-10000)
            seed("เริ่มใหม่วันนี้","วันนี้มีโอกาสให้เริ่มต้นอีกครั้ง",System.currentTimeMillis())
            val id=older.getString("id")
            val expected=SocialPostContract.savedCaption(older)
            val original=files.first().readBytes()
            fun verify(scenario:androidx.test.core.app.ActivityScenario<StudioActivity>) {
                ins.waitForIdleSync()
                scenario.onActivity { activity ->
                    fun find(v:android.view.View,value:String):android.view.View? {
                        if(v is android.widget.TextView && v.text.toString()==value) return v
                        if(v is android.view.ViewGroup) for(i in 0 until v.childCount) find(v.getChildAt(i),value)?.let { return it }
                        return null
                    }
                    val windows=android.view.inspector.WindowInspector.getGlobalWindowViews()
                    assertNotNull("Exact saved quote must reopen",windows.mapNotNull { find(it,older.getString("quote")) }.firstOrNull())
                    val button=windows.mapNotNull { find(it,"📋 คัดลอกแคปชั่นพร้อมแฮชแท็ก") }.firstOrNull()
                    assertNotNull("Missing caption action",button)
                    assertTrue(button!!.performClick())
                    val clipboard=activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    assertEquals(expected,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                    assertNull("Consumed handoff must clear",prefs.getString(key,null))
                }
                assertArrayEquals(original,files.first().readBytes())
            }
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                assertTrue(prefs.edit().putString(key,id).commit())
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                verify(scenario)
            }
            assertTrue(prefs.edit().putString(key,id).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario -> verify(scenario) }
        } finally {
            prefs.edit().putString(key,previous).commit()
            files.forEach { it.delete() }
        }
    }

    @Test fun missingHandoffPostNeverOpensAnotherPostOrCreatesHistory() {
        val ins=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="social_handoff_post"
        val previous=prefs.getString(key,null)
        val directory=java.io.File(context.filesDir,"social_posts")
        val missing=java.util.UUID.randomUUID().toString()
        val unrelated=JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("id",java.util.UUID.randomUUID().toString()).put("topic","ชีวิต").put("size",0)
            put("quote","เริ่มใหม่วันนี้").put("caption","วันนี้มีโอกาสให้เริ่มต้นอีกครั้ง").put("hashtags","#ข้อคิด")
        }
        val fixture=java.io.File(directory,unrelated.getString("id")+".json")
        try {
            SocialPostContract.save(directory,unrelated)
            val before=directory.listFiles().orEmpty().filter { it.extension=="json" }.associate { it.name to it.readBytes().toList() }
            assertTrue(prefs.edit().putString(key,missing).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use {
                ins.waitForIdleSync()
                ins.runOnMainSync {
                    assertNull(prefs.getString(key,null))
                    fun hasPost(v:android.view.View):Boolean {
                        if(v is android.widget.TextView && v.text.toString()=="📋 คัดลอกแคปชั่นพร้อมแฮชแท็ก") return true
                        if(v is android.view.ViewGroup) for(i in 0 until v.childCount) if(hasPost(v.getChildAt(i))) return true
                        return false
                    }
                    assertFalse(android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it.isShown }.any { hasPost(it) })
                }
                assertEquals(before,directory.listFiles().orEmpty().filter { it.extension=="json" }.associate { it.name to it.readBytes().toList() })
            }
        } finally {
            prefs.edit().putString(key,previous).commit()
            fixture.delete()
        }
    }

    @Test fun speechPolishAndroidDialogHandlesRealHttp503WithoutChangingStory() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val settings=GeminiSettings(context,StoryProvider.GROQ)
        val oldKey=settings.key()
        val oldModel=settings.model()
        val allowed=StoryProvider.allowedIds(context)
        val prefs=context.getSharedPreferences("studio",android.content.Context.MODE_PRIVATE)
        val oldProject=prefs.getString("project",null)
        val id="polish-ui-"+java.util.UUID.randomUUID()
        val folder=java.io.File(context.filesDir,"studio/$id").apply { mkdirs() }
        val cast=listOf(JSONObject().put("name","A").put("master","CHARACTER_1.png"),
            JSONObject().put("name","B").put("master","CHARACTER_2.png"))
        val author=KotlinStoryAuthor(JSONObject().put("premise","ซองบนโต๊ะ"),1,1,cast,false)
        val scene=author.batch(1,1,1).getJSONArray("scenes").getJSONObject(0)
            .put("ep",1).put("dialogue_turns",org.json.JSONArray()
                .put(JSONObject().put("speaker","A").put("text","มาแล้ว"))
                .put(JSONObject().put("speaker","B").put("text","ดีเลย")))
            .put("user_review","approved").put("flow_image_revision",2)
        val before=scene.getJSONArray("dialogue_turns").toString()
        val story=java.io.File(folder,"story.json")
        val plan=author.outline().put("character_mode","new").put("category","แนว")
            .put("channel","ช่อง").put("characters",org.json.JSONArray(cast))
        plan.getJSONArray("episodes").getJSONObject(0).put("scenes",org.json.JSONArray().put(scene))
        story.writeText(plan.toString())
        val originalBytes=story.readBytes()
        val server=java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
        server.soTimeout=15000
        val posts=java.util.concurrent.atomic.AtomicInteger()
        val error=java.util.concurrent.atomic.AtomicReference<Throwable>()
        val responder=Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout=10000
                    val input=socket.getInputStream()
                    val header=java.io.ByteArrayOutputStream()
                    while(!header.toString("US-ASCII").endsWith("\r\n\r\n")) {
                        val b=input.read(); check(b>=0); header.write(b)
                    }
                    val headers=header.toString("US-ASCII")
                    check(headers.startsWith("POST "))
                    val length=Regex("(?im)^Content-Length: ([0-9]+)").find(headers)!!.groupValues[1].toInt()
                    repeat(length) { check(input.read()>=0) }
                    posts.incrementAndGet()
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray())
                        flush()
                    }
                }
            } catch(t: Throwable) { error.set(t) }
        }
        try {
            settings.save("ci-fixture-not-a-real-api-key",GroqClient.MODELS.first())
            StoryProvider.setAllowed(context,setOf("groq"))
            prefs.edit().putString("project",id).commit()
            StoryClientFactory.debugGroqConnection={
                java.net.URL("http://127.0.0.1:"+server.localPort+"/polish").openConnection() as java.net.HttpURLConnection
            }
            responder.start()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val method=StudioActivity::class.java.getDeclaredMethod("polishSceneSpeech",JSONObject::class.java)
                    method.isAccessible=true
                    val planField=StudioActivity::class.java.getDeclaredField("plan").apply { isAccessible=true }
                    val loaded=planField.get(activity) as JSONObject
                    val actual=loaded.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0)
                    assertEquals(before,actual.getJSONArray("dialogue_turns").toString())
                    method.invoke(activity,actual)
                }
                val deadline=android.os.SystemClock.elapsedRealtime()+25000
                var found=false
                while(android.os.SystemClock.elapsedRealtime()<deadline && !found) {
                    instrumentation.waitForIdleSync()
                    val root=instrumentation.uiAutomation.rootInActiveWindow
                    found=root?.findAccessibilityNodeInfosByText("ไม่สามารถขอข้อเสนอบทได้ กรุณาตรวจ API แล้วลองใหม่")?.isNotEmpty()==true
                    if(!found) Thread.sleep(100)
                }
                assertTrue("Expected production failure dialog",found)
                responder.join(1000)
                assertNull(error.get())
                assertEquals(1,posts.get())
                scenario.onActivity { activity ->
                    val loaded=StudioActivity::class.java.getDeclaredField("plan").apply { isAccessible=true }.get(activity) as JSONObject
                    assertEquals(before,loaded.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes").getJSONObject(0).getJSONArray("dialogue_turns").toString())
                }
                assertArrayEquals(originalBytes,story.readBytes())
                server.soTimeout=1500
                try { server.accept().close(); fail("Unexpected retry after HTTP 503") }
                catch(expected: java.net.SocketTimeoutException) { }
            }
        } finally {
            StoryClientFactory.debugGroqConnection=null
            server.close()
            responder.join(1000)
            if(oldKey.isBlank()) settings.clear() else settings.save(oldKey,oldModel)
            StoryProvider.setAllowed(context,allowed)
            prefs.edit().putString("project",oldProject).commit()
            folder.deleteRecursively()
        }
    }



    @Test fun speechPolishPreservesSpeakerOrderAndRejectsInvalidTurns() {
        val scene=JSONObject("""{"dialogue_turns":[{"speaker":"A","text":"มาแล้ว"},{"speaker":"B","text":"ดีเลย"}],"user_review":"approved","flow_image_revision":2}""")
        val before=scene.toString()
        var saves=0
        assertTrue(runCatching { SceneSpeechPolish.confirm(scene,"dialogue","บรรทัดเดียว") { saves++ } }.isFailure)
        assertEquals(before,scene.toString())
        assertTrue(runCatching { SceneSpeechPolish.confirm(scene,"dialogue","คำพูดยาวมาก".repeat(100)+"\nดี") { saves++ } }.isFailure)
        assertEquals(before,scene.toString())
        assertEquals(0,saves)
        SceneSpeechPolish.confirm(scene,"dialogue","มาแล้วนะ\nดีจัง") { saves++ }
        val turns=ProductionCommandCheck.dialogueTurns(scene)
        assertEquals(listOf("A","B"),turns.map { it.speaker })
        assertEquals(listOf("มาแล้วนะ","ดีจัง"),turns.map { it.text })
        assertEquals(1,saves)
        assertEquals("needs_revision",scene.getString("user_review"))
        assertFalse(scene.has("flow_image_revision"))
    }

    @Test fun speechPolishFailedProviderAndFailedSaveKeepOriginal() {
        val scene=JSONObject("""{"dialogue_turns":[{"speaker":"A","text":"มาแล้ว"},{"speaker":"B","text":"ดีเลย"}],"user_review":"approved","flow_image_revision":2}""")
        val before=scene.toString()
        var calls=0
        val proposal=SceneSpeechPolish.request { calls++; throw java.io.IOException("HTTP 503") }
        assertNull(proposal)
        assertEquals(1,calls)
        assertEquals(before,scene.toString())
        assertTrue(runCatching {
            SceneSpeechPolish.confirm(scene,"dialogue","มาแล้วนะ\nดีจัง") { throw java.io.IOException("disk full") }
        }.isFailure)
        assertEquals(before,scene.toString())
    }





    @Test fun createNewStoryWithoutApiPreservesDraftAndDoesNotGenerate() = verifyMissingStoryApi(CreativeMode.HYBRID)

    @Test fun createNewStoryApiOnlyWithoutApiPreservesDraftAndDoesNotGenerate() = verifyMissingStoryApi(CreativeMode.API)

    private fun verifyMissingStoryApi(mode: String) {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val prefs=context.getSharedPreferences("studio",android.content.Context.MODE_PRIVATE)
        val oldProject=prefs.getString("project",null)
        val oldChannel=prefs.getString("selected_story_channel",null)
        val oldMode=prefs.getString(CreativeMode.KEY,null)
        val draftKey="story_workflow_draft_false"
        val oldDraft=prefs.getString(draftKey,null)
        val allowed=StoryProvider.allowedIds(context)
        val base=java.io.File(context.filesDir,"studio")
        val before=base.listFiles().orEmpty().toSet()
        val requests=GeminiStoryService.generationRequests.get()
        val posts=StoryHttpAttempts.total()
        fun scrollForward(node: android.view.accessibility.AccessibilityNodeInfo): Boolean {
            if(node.isScrollable && node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
            for(i in 0 until node.childCount) {
                if(node.getChild(i)?.let(::scrollForward)==true) return true
            }
            return false
        }
        fun click(text: String, scroll: Boolean = false) {
            val deadline=android.os.SystemClock.elapsedRealtime()+12000
            while(android.os.SystemClock.elapsedRealtime()<deadline) {
                instrumentation.waitForIdleSync()
                val window=instrumentation.uiAutomation.rootInActiveWindow
                for (match in window?.findAccessibilityNodeInfosByText(text).orEmpty()) {
                    if (match.text?.toString()?.contains(text)!=true) continue
                    var node: android.view.accessibility.AccessibilityNodeInfo?=match
                    while(node!=null) {
                        if(node.isClickable && node.isVisibleToUser &&
                            node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return
                        node=node.parent
                    }
                }
                if(scroll && window!=null) scrollForward(window)
                Thread.sleep(if(scroll) 350 else 100)
            }
            fail("Could not click Studio control: $text")
        }
        try {
            assertTrue(prefs.edit().putString(CreativeMode.KEY,mode).remove(draftKey).commit())
            assertEquals(mode,CreativeMode.selected(prefs.getString(CreativeMode.KEY,null)))
            val providers=context.getSharedPreferences("story_provider",android.content.Context.MODE_PRIVATE)
            assertTrue(providers.edit().putStringSet("allowed_providers",emptySet()).commit())
            assertTrue(StoryProvider.eligible(context).isEmpty())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use {
                val category=ChannelCatalog.filmCategories.first { it.id=="cinema_mystery" }
                click("สร้างเรื่องอัจฉริยะ",scroll=true)
                click(ChannelCatalog.channel)
                click(category.menuLabel)
                click(ChannelCatalog.shortTopics(category.id).first())
                click("คลิปยาว")
                click("แนะนำเริ่มต้น")
                click("กดครั้งเดียว",scroll=true)
                // Without an eligible provider, either mode must preserve the draft and never generate a story.
                val deadline=android.os.SystemClock.elapsedRealtime()+20000
                var blocked=false
                while(android.os.SystemClock.elapsedRealtime()<deadline) {
                    instrumentation.waitForIdleSync()
                    val nodes=instrumentation.uiAutomation.rootInActiveWindow
                        ?.findAccessibilityNodeInfosByText("$mode ต้องมี API ที่อนุญาตและตั้งค่าแล้ว").orEmpty()
                    if(nodes.any { it.isVisibleToUser }) { blocked=true; break }
                    Thread.sleep(100)
                }
                assertTrue("Missing API must be reported explicitly",blocked)
                assertEquals(oldProject,prefs.getString("project",null))
                assertFalse(prefs.contains("pending_kotlin_project"))
                assertTrue("Draft must remain saved",prefs.contains(draftKey))
                val draft=JSONObject(prefs.getString(draftKey,"{}") ?: "{}")
                assertEquals(ChannelCatalog.channel,draft.getString("channel"))
                assertEquals(ChannelCatalog.shortTopics(category.id).first(),draft.getString("topic"))
                assertTrue((base.listFiles().orEmpty().toSet()-before).none {
                    java.io.File(it,"story.json").isFile || java.io.File(it,"gemini_job/spec.json").isFile
                })
                assertEquals(requests,GeminiStoryService.generationRequests.get())
                assertEquals(posts,StoryHttpAttempts.total())
            }
        } finally {
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context,GeminiStoryService::class.java)) }
            prefs.edit().putString("project",oldProject).putString("selected_story_channel",oldChannel)
                .putString(CreativeMode.KEY,oldMode).putString(draftKey,oldDraft).commit()
            StoryProvider.setAllowed(context,allowed)
            (base.listFiles().orEmpty().toSet()-before).filter { java.io.File(it,"gemini_job/spec.json").isFile }
                .forEach { it.deleteRecursively() }
        }
    }

    @Test fun atomicStatusPollingCannotDiscardWrites() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val file=java.io.File(context.cacheDir,"atomic-status-"+java.util.UUID.randomUUID()+".json")
        val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
        val done=java.util.concurrent.atomic.AtomicBoolean(false)
        try {
            GeminiStoryFiles.write(file,JSONObject().put("sequence",0))
            val reader=pool.submit {
                var previous=0
                while(!done.get()) {
                    val current=GeminiStoryFiles.read(file).getInt("sequence")
                    check(current>=previous)
                    previous=current
                }
            }
            val writer=pool.submit {
                try {
                    for(i in 1..100) GeminiStoryFiles.write(file,JSONObject().put("sequence",i).put("payload","ก".repeat(4096)))
                } finally { done.set(true) }
            }
            writer.get(30,java.util.concurrent.TimeUnit.SECONDS)
            reader.get(30,java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(100,GeminiStoryFiles.read(file).getInt("sequence"))
        } finally {
            done.set(true)
            pool.shutdownNow()
            file.delete()
        }
    }

    @Test fun kotlinStoryServiceWritesCompleteDraftWithoutProviderRequests() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val id="offline-story-"+java.util.UUID.randomUUID()
        val root=java.io.File(context.filesDir,"studio/$id")
        val folder=java.io.File(root,"gemini_job")
        val requests=GeminiStoryService.generationRequests.get()
        val posts=StoryHttpAttempts.total()
        val spec=ClipPlan.apply(JSONObject().put("category","แนว").put("channel","ช่อง")
            .put("episodes",1).put("premise","ซองบนโต๊ะ").put("kotlin_story",true)
            .put("provider","groq").put("auto_pipeline",true)
            .put("story_clock_version",1).put("performance_version",1)
            .put("audio_version",1).put("command_version",1),"short",30)
        try {
            assertFalse(GeminiStoryService.running)
            GeminiStoryFiles.write(java.io.File(folder,"spec.json"),spec)
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.startService(android.content.Intent(activity,GeminiStoryService::class.java)
                        .setAction(GeminiStoryService.START_EXPLICIT).putExtra("project",id)
                        .putExtra(GeminiStoryService.VISIBLE_START,true))
                }
                val status=java.io.File(folder,"status.json")
                val deadline=android.os.SystemClock.elapsedRealtime()+30000
                var result=JSONObject()
                while(android.os.SystemClock.elapsedRealtime()<deadline) {
                    result=runCatching { GeminiStoryFiles.read(status) }.getOrDefault(JSONObject())
                    if(result.optString("state") in setOf("complete","failed")) break
                    Thread.sleep(50)
                }
                assertEquals(result.toString(),"complete",result.optString("state"))
                assertEquals(0L,result.getLong("logical_requests"))
                assertEquals(0L,result.getLong("http_post_attempts"))
                val story=GeminiStoryFiles.read(java.io.File(root,"story.json"))
                val scenes=story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
                assertEquals(ClipPlan.count(spec),scenes.length())
                assertTrue(scenes.getJSONObject(0).getString("dialogue").isNotBlank())
                assertEquals(requests,GeminiStoryService.generationRequests.get())
                assertEquals(posts,StoryHttpAttempts.total())
            }
        } finally {
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context,GeminiStoryService::class.java)) }
            root.deleteRecursively()
        }
    }

    @Test fun realLoopbackPostDuringServiceAndActivityReopen() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val id="http-reopen-"+java.util.UUID.randomUUID()
        val folder=java.io.File(context.filesDir,"studio/$id/gemini_job")
        val server=java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
        server.soTimeout=15000
        val posts=java.util.concurrent.atomic.AtomicInteger()
        val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
        val served=executor.submit {
            server.accept().use { socket ->
                socket.soTimeout=10000
                val reader=socket.getInputStream().bufferedReader(Charsets.UTF_8)
                check(reader.readLine().startsWith("POST "))
                var length=0
                while(true) {
                    val line=reader.readLine() ?: error("Missing HTTP headers")
                    if(line.isEmpty()) break
                    if(line.startsWith("Content-Length:",true)) length=line.substringAfter(':').trim().toInt()
                }
                check(length>0)
                repeat(length) { check(reader.read()>=0) }
                posts.incrementAndGet()
                val body=JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",JSONObject().put("ok",true).toString())))).toString()
                val bytes=body.toByteArray(Charsets.UTF_8)
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes); flush()
                }
            }
        }
        val completed=java.util.concurrent.CountDownLatch(1)
        val release=java.util.concurrent.CountDownLatch(1)
        val failure=java.util.concurrent.atomic.AtomicReference<Throwable>()
        GeminiStoryService.debugLifecycleFixture={ _,cancelled ->
            try {
                val client=GroqClient("fixture",GroqClient.MODELS.first(),cancelled,
                    automaticRetry=false,openConnection={
                        java.net.URL("http://127.0.0.1:${server.localPort}/story").openConnection() as java.net.HttpURLConnection
                    })
                val schema=JSONObject().put("type","object").put("properties",JSONObject().put("ok",JSONObject().put("type","boolean")))
                check(client.generate("fixture",schema).getBoolean("ok"))
            } catch(t: Throwable) { failure.set(t) }
            finally { completed.countDown() }
            release.await(20,java.util.concurrent.TimeUnit.SECONDS)
        }
        try {
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.startService(android.content.Intent(activity,GeminiStoryService::class.java)
                        .setAction(GeminiStoryService.START_EXPLICIT).putExtra("project",id).putExtra(GeminiStoryService.VISIBLE_START,true))
                }
                assertTrue(completed.await(20,java.util.concurrent.TimeUnit.SECONDS))
                failure.get()?.let { throw AssertionError(it) }
                served.get(10,java.util.concurrent.TimeUnit.SECONDS)
                assertEquals(1,posts.get())
                scenario.recreate()
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                instrumentation.waitForIdleSync()
                server.soTimeout=1500
                try {
                    server.accept().use { posts.incrementAndGet() }
                    fail("Unexpected second HTTP connection after activity reopen")
                } catch(expected: java.net.SocketTimeoutException) { /* no duplicate connection */ }
                assertEquals(1,posts.get())
                assertEquals(1L,GeminiStoryFiles.read(java.io.File(folder,"status.json")).getLong("http_post_attempts"))
            }
        } finally {
            release.countDown()
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context,GeminiStoryService::class.java)) }
            GeminiStoryService.debugLifecycleFixture=null
            server.close()
            executor.shutdownNow()
            val deadline=android.os.SystemClock.elapsedRealtime()+15000
            while(GeminiStoryService.running && android.os.SystemClock.elapsedRealtime()<deadline) Thread.sleep(25)
            assertFalse(GeminiStoryService.running)
            folder.parentFile!!.deleteRecursively()
        }
    }


    @Test fun homeReopenDoesNotDispatchPausedStory() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val prefs=context.getSharedPreferences("studio",android.content.Context.MODE_PRIVATE)
        val old=prefs.getString("project",null)
        val id="reopen-"+java.util.UUID.randomUUID()
        val folder=java.io.File(context.filesDir,"studio/$id/gemini_job").apply { mkdirs() }
        val status=java.io.File(folder,"status.json")
        GeminiStoryFiles.write(status,JSONObject().put("state","paused").put("http_post_attempts",3).put("logical_requests",2))
        GeminiStoryFiles.write(java.io.File(folder,"spec.json"),JSONObject().put("provider","groq").put("premise","fixture"))
        val entered=java.util.concurrent.atomic.AtomicInteger()
        val before=StoryHttpAttempts.total()
        assertFalse(GeminiStoryService.running)
        GeminiStoryService.debugLifecycleFixture={ _,_ -> entered.incrementAndGet(); error("Unexpected automatic dispatch") }
        try {
            prefs.edit().putString("project",id).commit()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                instrumentation.waitForIdleSync()
            }
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use {
                instrumentation.waitForIdleSync()
            }
            instrumentation.runOnMainSync {
                context.startService(android.content.Intent(context,GeminiStoryService::class.java)
                    .putExtra("project",id).putExtra(GeminiStoryService.VISIBLE_START,true))
            }
            instrumentation.waitForIdleSync()
            Thread.sleep(1200)
            assertEquals(0,entered.get())
            assertFalse(GeminiStoryService.running)
            assertEquals(before,StoryHttpAttempts.total())
            assertEquals(3L,GeminiStoryFiles.read(status).getLong("http_post_attempts"))
            assertEquals("paused",GeminiStoryFiles.read(status).getString("state"))
        } finally {
            GeminiStoryService.debugLifecycleFixture=null
            prefs.edit().putString("project",old).commit()
            folder.parentFile!!.deleteRecursively()
        }
    }


    @Test fun realServiceStartCancelResumeAndSwitchProjects() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val a="lifecycle-"+java.util.UUID.randomUUID()
        val b="lifecycle-"+java.util.UUID.randomUUID()
        fun folder(id: String)=java.io.File(context.filesDir,"studio/$id/gemini_job")
        fun snapshot(id: String)=GeminiStoryFiles.read(java.io.File(folder(id),"status.json"))
        fun await(condition: () -> Boolean) {
            val deadline=android.os.SystemClock.elapsedRealtime()+15000
            while(!condition()) {
                check(android.os.SystemClock.elapsedRealtime()<deadline) { "Service lifecycle timeout" }
                Thread.sleep(25)
            }
        }
        val entered=java.util.concurrent.LinkedBlockingQueue<String>()
        val release=java.util.concurrent.Semaphore(0)
        fun send(id: String,cancel: Boolean=false) {
            instrumentation.runOnMainSync {
                val intent=android.content.Intent(context,GeminiStoryService::class.java)
                    .setAction(GeminiStoryService.START_EXPLICIT)
                    .putExtra("project",id).putExtra(GeminiStoryService.VISIBLE_START,true)
                if(cancel) intent.action=GeminiStoryService.CANCEL
                context.startService(intent)
            }
        }
        fun idle() {
            await { !GeminiStoryService.running && GeminiStoryService.projectId==null }
            instrumentation.waitForIdleSync()
        }
        assertFalse(GeminiStoryService.running)
        GeminiStoryService.debugLifecycleFixture={ id,cancelled ->
            StoryHttpAttempts.record("fixture")
            entered.put(id)
            while(!cancelled() && !release.tryAcquire(25,java.util.concurrent.TimeUnit.MILLISECONDS)) {}
        }
        try {
            send(a)
            assertEquals(a,entered.poll(15,java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1L,snapshot(a).getLong("http_post_attempts"))
            send(a,true)
            idle()
            assertEquals("paused",snapshot(a).getString("state"))
            send(b)
            assertEquals(b,entered.poll(15,java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1L,snapshot(b).getLong("http_post_attempts"))
            release.release()
            idle()
            send(a)
            assertEquals(a,entered.poll(15,java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(2L,snapshot(a).getLong("http_post_attempts"))
            assertEquals(1L,snapshot(b).getLong("http_post_attempts"))
            release.release()
            idle()
            assertEquals("complete",snapshot(a).getString("state"))
        } finally {
            release.release()
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context,GeminiStoryService::class.java)) }
            GeminiStoryService.debugLifecycleFixture=null
            idle()
            folder(a).parentFile!!.deleteRecursively()
            folder(b).parentFile!!.deleteRecursively()
        }
    }


    @Test fun groqTransportRetryPersistsAndIsolatesProjectAttempts() {
        val root=java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "groq-transport-"+java.util.UUID.randomUUID()).apply { mkdirs() }
        val posts=mutableListOf<String>()
        val codes=java.util.ArrayDeque(listOf(503,200,200,200))
        var clock=0L
        val schema=JSONObject().put("type","object").put("properties",JSONObject().put("ok",JSONObject().put("type","boolean")))
        val client=GroqClient("fixture-only",GroqClient.MODELS.first(),{false},
            openConnection={
                val code=codes.removeFirst()
                object: java.net.HttpURLConnection(java.net.URL(GroqClient.ENDPOINT)) {
                    val body=java.io.ByteArrayOutputStream()
                    override fun connect() {}
                    override fun disconnect() {}
                    override fun usingProxy()=false
                    override fun getOutputStream(): java.io.OutputStream {
                        assertEquals("POST",requestMethod)
                        return body
                    }
                    override fun getResponseCode(): Int {
                        posts.add(JSONObject(body.toString("UTF-8")).getJSONArray("messages").getJSONObject(0).getString("content"))
                        return code
                    }
                    override fun getErrorStream()=java.io.ByteArrayInputStream("{}".toByteArray())
                    override fun getInputStream(): java.io.InputStream {
                        val response=JSONObject().put("choices",org.json.JSONArray().put(JSONObject()
                            .put("finish_reason","stop").put("message",JSONObject().put("content",JSONObject().put("ok",true).toString()))))
                        return java.io.ByteArrayInputStream(response.toString().toByteArray(Charsets.UTF_8))
                    }
                }
            },pacer=GroqRequestPacer({clock},{clock+=it}),
            retry=StoryRequestRetry(now={clock},pause={clock+=it},maxRetries=1))
        fun runProject(file: java.io.File, prompt: String, expected: Long) {
            val metrics=StoryProjectRequestMetrics(if(file.exists()) GeminiStoryFiles.read(file) else null)
            StoryHttpAttempts.bind(metrics.http) { GeminiStoryFiles.write(file,metrics.snapshot(JSONObject())) }
            try {
                assertTrue(client.generate(prompt,schema).getBoolean("ok"))
                assertEquals(expected,metrics.http.get())
                assertEquals(expected,GeminiStoryFiles.read(file).getLong("http_post_attempts"))
            } finally { StoryHttpAttempts.unbind() }
        }
        try {
            val a=java.io.File(root,"a/status.json").apply { parentFile!!.mkdirs() }
            val b=java.io.File(root,"b/status.json").apply { parentFile!!.mkdirs() }
            runProject(a,"project-a",2)
            runProject(b,"project-b",1)
            runProject(a,"project-a-resume",3)
            assertEquals(listOf("project-a","project-a","project-b","project-a-resume"),posts)
            assertTrue(codes.isEmpty())
            assertEquals(1L,GeminiStoryFiles.read(b).getLong("http_post_attempts"))
        } finally { root.deleteRecursively() }
    }

    @org.junit.Test fun projectHttpCounterExcludesOtherThreads() {
        val project=java.util.concurrent.atomic.AtomicLong()
        StoryHttpAttempts.bind(project)
        try {
            StoryHttpAttempts.record("fixture")
            val other=Thread { StoryHttpAttempts.record("fixture") }
            other.start(); other.join()
            StoryHttpAttempts.record("fixture")
            org.junit.Assert.assertEquals(2L,project.get())
        } finally { StoryHttpAttempts.unbind() }
        StoryHttpAttempts.record("fixture")
        org.junit.Assert.assertEquals(2L,project.get())
    }
    @Test fun projectHttpCounterSwitchAndRecoveryDoNotLeak() {
        val first=java.util.concurrent.atomic.AtomicLong(7L)
        val second=java.util.concurrent.atomic.AtomicLong()
        StoryHttpAttempts.bind(first)
        try {
            StoryHttpAttempts.record("groq")
            StoryHttpAttempts.record("gemini")
        } finally { StoryHttpAttempts.unbind() }
        StoryHttpAttempts.bind(second)
        try { StoryHttpAttempts.record("groq") }
        finally { StoryHttpAttempts.unbind() }
        val recovered=java.util.concurrent.atomic.AtomicLong(first.get())
        StoryHttpAttempts.bind(recovered)
        try { StoryHttpAttempts.record("gemini") }
        finally { StoryHttpAttempts.unbind() }
        assertEquals(9L,first.get())
        assertEquals(1L,second.get())
        assertEquals(10L,recovered.get())
    }

    @Test fun httpAttemptPersistsBeforeHeartbeatAndRestores() {
        val root=java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "http-persist-"+java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            val file=java.io.File(root,"status.json")
            val first=StoryProjectRequestMetrics(null)
            StoryHttpAttempts.bind(first.http) { GeminiStoryFiles.write(file,first.snapshot(JSONObject())) }
            try {
                StoryHttpAttempts.record("fixture")
                assertEquals(1L,GeminiStoryFiles.read(file).getLong("http_post_attempts"))
                StoryHttpAttempts.record("fixture")
            } finally { StoryHttpAttempts.unbind() }
            val resumed=StoryProjectRequestMetrics(GeminiStoryFiles.read(file))
            assertEquals(2L,resumed.http.get())
            StoryHttpAttempts.bind(resumed.http) { GeminiStoryFiles.write(file,resumed.snapshot(JSONObject())) }
            try { StoryHttpAttempts.record("fixture") } finally { StoryHttpAttempts.unbind() }
            assertEquals(3L,GeminiStoryFiles.read(file).getLong("http_post_attempts"))
        } finally { root.deleteRecursively() }
    }

    @Test fun projectMetricsRestoreFromPersistedStatusWithoutCrossProjectLeak() {
        val root=java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "request-metrics-"+java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=java.io.File(root,"a/status.json").apply { parentFile!!.mkdirs() }
            val b=java.io.File(root,"b/status.json").apply { parentFile!!.mkdirs() }
            val first=StoryProjectRequestMetrics(null)
            first.logical.incrementAndGet()
            StoryHttpAttempts.bind(first.http)
            try { StoryHttpAttempts.record("groq"); StoryHttpAttempts.record("gemini") }
            finally { StoryHttpAttempts.unbind() }
            GeminiStoryFiles.write(a,first.snapshot(JSONObject().put("state","paused")))
            val second=StoryProjectRequestMetrics(null)
            second.logical.incrementAndGet()
            StoryHttpAttempts.bind(second.http)
            try { StoryHttpAttempts.record("groq") }
            finally { StoryHttpAttempts.unbind() }
            GeminiStoryFiles.write(b,second.snapshot(JSONObject()))
            val resumed=StoryProjectRequestMetrics(GeminiStoryFiles.read(a))
            resumed.logical.incrementAndGet()
            StoryHttpAttempts.bind(resumed.http)
            try { StoryHttpAttempts.record("gemini") }
            finally { StoryHttpAttempts.unbind() }
            GeminiStoryFiles.write(a,resumed.snapshot(JSONObject()))
            assertEquals(2L,GeminiStoryFiles.read(a).getLong("logical_requests"))
            assertEquals(3L,GeminiStoryFiles.read(a).getLong("http_post_attempts"))
            assertEquals(1L,GeminiStoryFiles.read(b).getLong("logical_requests"))
            assertEquals(1L,GeminiStoryFiles.read(b).getLong("http_post_attempts"))
        } finally { root.deleteRecursively() }
    }

    @org.junit.Test fun kotlinStageAndTransportCountersAreDistinct() {
        val status=StoryJobStatus(null,0)
        status.setTask("Kotlin วางโครงสร้างและตรวจ MASTER แล้ว • AI เขียนเนื้อเรื่องสร้างสรรค์")
        val snapshot=status.update("running",0,"เตรียมงาน","groq","preparing")
            .put("logical_requests",1).put("http_post_attempts",3)
        val text=StoryStatusText.format(snapshot,true)
        org.junit.Assert.assertTrue(text.contains("Kotlin วางโครงสร้างและตรวจ MASTER"))
        org.junit.Assert.assertTrue(text.contains("Engine 1 คำขอ"))
        org.junit.Assert.assertTrue(text.contains("HTTP POST 3 ครั้ง"))
    }

    @Test fun sceneRequestTotalsAndElapsedTimeSurviveResume() {
        var clock = 0L
        val first = StoryJobStatus(null, 0, { clock }, { 1000L })
        val scene = "เขียน EP 1/1 • ซีน 6–6"
        first.setTask(scene)
        first.describeRequest("สร้างเนื้อหา", 300)
        first.beginRequest(StoryProvider.GROQ, 45000)
        clock = 1500
        first.finishAttempt("HTTP 413")
        first.endRequest()
        val paused = first.update("paused", 62, "หยุด", "groq", "paused")
        clock += 50000
        val resumed = StoryJobStatus(paused, 62, { clock }, { 1000L })
        resumed.setTask(scene)
        resumed.describeRequest("จัดรูปแบบ XML", 80)
        resumed.beginRequest(StoryProvider.COHERE, 45000)
        clock += 500
        val status = resumed.heartbeat()
        val row = status.getJSONObject("task_metrics").getJSONObject(scene)
        assertEquals(2000L, row.getLong("elapsed_ms"))
        assertEquals(2, row.getInt("requests"))
        assertEquals(500L, row.getJSONObject("stages").getLong("จัดรูปแบบ XML"))
        assertEquals("HTTP 413", row.getJSONArray("recent").getJSONObject(0).getString("result"))
        resumed.endRequest()
        resumed.setTask("เขียน EP 1/1 • ซีน 7–7")
        assertEquals(2, resumed.heartbeat().getInt("request_number"))
    }

    @Test fun diagnosticHistorySurvivesPauseAndNeverStoresPayload() {
        val live=StoryJobStatus(null,0,{0L},{1000L})
        live.setTask("กำลังวางบทบาท เลือก MASTER และตั้งชื่อนักแสดง")
        live.recordFailure(StoryProvider.GROQ,"HTTP 400 • invalid_schema")
        live.recordFailure(StoryProvider.CEREBRAS,"secret-key and private story")
        val paused=live.update("paused",0,"หยุดแล้ว","openrouter","paused")
        val text=StoryStatusText.format(paused,false,1000L,details=true)
        assertTrue(text.contains("เลือกตัวละคร")); assertTrue(text.contains("Groq: HTTP 400"))
        assertFalse(text.contains("Cerebras")); assertFalse(text.contains("secret-key"))
        assertFalse(StoryStatusText.format(paused,false,1000L).contains("Groq: HTTP 400"))
        val resumed=StoryJobStatus(paused,0,{0L},{2000L}).update("running",0,"ต่อ","groq","requesting")
        assertEquals(2,resumed.getJSONArray("failures").length())
    }
    @Test fun oldProviderStatusIsHiddenWithoutErasingSavedDiagnostics() {
        val old=JSONObject().put("state","paused").put("provider","cerebras")
            .put("message","Cerebras HTTP 401").put("percent",8)
            .put("failures",org.json.JSONArray().put(JSONObject().put("provider","Cerebras").put("reason","HTTP 401")))
        val text=StoryStatusText.format(old,false)
        assertFalse(text.contains("cerebras",ignoreCase=true)); assertTrue(text.contains("8%"))
        assertEquals(1,old.getJSONArray("failures").length())
    }
    @Test fun heartbeatAdvancesTimeWithoutInventingProgressAndResumeExcludesIdleTime() {
        var clock=0L; var wall=1_000_000L
        val old=JSONObject().put("elapsed_ms",10_000L).put("started_at",10L)
        val live=StoryJobStatus(old,25,{clock},{wall})
        val first=live.update("running",25,"รอคำตอบ","groq","requesting")
        clock+=10_000; wall+=10_000
        val pulse=live.heartbeat()
        assertEquals(25,pulse.getInt("percent")); assertEquals(20_000L,pulse.getLong("elapsed_ms"))
        assertEquals(first.getLong("updated"),pulse.getLong("updated"))
        assertEquals(wall,pulse.getLong("heartbeat_at")); assertEquals(10_000L,pulse.getLong("phase_elapsed_ms"))
        val saved=live.update("running",30,"บันทึกแล้ว","groq","saved")
        assertEquals(30,saved.getInt("percent")); assertEquals(30,live.update("running",0,"เริ่มช่วงใหม่","groq","requesting").getInt("percent"))
        val failed=live.update("failed",30,"HTTP 400","groq","failed")
        clock+=60_000; wall+=60_000
        assertEquals(failed.toString(),live.heartbeat().toString())
        val resumed=StoryJobStatus(failed,30,{clock},{wall}).update("running",30,"ทำต่อ","gemini","requesting")
        assertEquals(20_000L,resumed.getLong("elapsed_ms"))
        assertEquals(10L,resumed.getLong("started_at"))
    }
    @Test fun failurePauseAndStaleStatusAreNeverPresentedAsActiveProgress() {
        val live=StoryJobStatus(null,75,{0L},{100_000L})
        val status=live.update("running",75,"รอคำตอบ","groq","requesting")
        assertTrue(StoryStatusText.format(status,true,100_000).contains("ทำต่ออัตโนมัติ"))
        assertTrue(StoryStatusText.format(status,false,100_000).contains("งานถูกปิด"))
        assertTrue(StoryStatusText.format(status,true,120_000).contains("ขาดการอัปเดต"))
        val failed=live.update("failed",75,"HTTP 400","groq","failed")
        val text=StoryStatusText.format(failed,false,120_000)
        assertTrue(text.contains("หยุดเพราะข้อผิดพลาด")); assertFalse(text.contains("ทำต่ออัตโนมัติ"))
        assertTrue(text.contains("75%")); assertTrue(text.contains("HTTP 400"))
        assertTrue(StoryStatusText.format(live.update("paused",75,"หยุดแล้ว","groq","paused"),false).contains("กดทำต่อได้"))
        val complete=live.update("complete",99,"บทพร้อม","gemini","complete")
        assertEquals(100,complete.getInt("percent")); assertTrue(StoryStatusText.format(complete,false).contains("เสร็จสมบูรณ์"))
        assertEquals("01:01:01",StoryStatusText.duration(3_661_000))
    }

    @Test fun productionServicePersistsTransportAttemptBeforeRecovery() {
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val id="production-http-"+java.util.UUID.randomUUID()
        val folder=java.io.File(context.filesDir,"studio/$id/gemini_job").apply { mkdirs() }
        val settings=GeminiSettings(context,StoryProvider.GROQ)
        val prefs=context.getSharedPreferences("studio",android.content.Context.MODE_PRIVATE)
        val oldProject=prefs.getString("project",null)
        val oldKey=settings.key()
        val oldModel=settings.model()
        val allowed=StoryProvider.allowedIds(context)
        val posts=java.util.concurrent.atomic.AtomicInteger()
        val planBeforePost=java.util.concurrent.atomic.AtomicBoolean()
        val server=java.net.ServerSocket(0,8,java.net.InetAddress.getByName("127.0.0.1"))
        server.soTimeout=15000
        val serverError=java.util.concurrent.atomic.AtomicReference<Throwable>()
        val responder=Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout=10000
                    val input=socket.getInputStream()
                    val header=java.io.ByteArrayOutputStream()
                    while(!header.toString("US-ASCII").endsWith("\r\n\r\n")) {
                        val b=input.read(); check(b>=0); header.write(b)
                    }
                    val headers=header.toString("US-ASCII")
                    check(headers.startsWith("POST "))
                    val length=Regex("(?im)^Content-Length: ([0-9]+)").find(headers)!!.groupValues[1].toInt()
                    repeat(length) { check(input.read()>=0) }
                    planBeforePost.set(java.io.File(folder,"kotlin_production_plan.json").isFile)
                    posts.incrementAndGet()
                    val body="{}"
                    socket.getOutputStream().apply {
                        write(("HTTP/1.1 400 Bad Request\r\nContent-Type: application/json\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n"+body).toByteArray())
                        flush()
                    }
                }
            } catch(t: Throwable) { serverError.set(t) }
        }
        try {
            assertFalse(GeminiStoryService.running)
            settings.save("ci-fixture-not-a-real-api-key",GroqClient.MODELS.first())
            StoryProvider.setAllowed(context,setOf("groq"))
            GeminiStoryFiles.write(java.io.File(folder,"spec.json"),JSONObject()
                .put("provider","groq").put("model",GroqClient.MODELS.first())
                .put("category","แนว").put("channel","ช่อง").put("episodes",1).put("premise","ซองบนโต๊ะ"))
            StoryClientFactory.debugGroqConnection={
                java.net.URL("http://127.0.0.1:${server.localPort}/story").openConnection() as java.net.HttpURLConnection
            }
            responder.start()
            instrumentation.runOnMainSync {
                context.startService(android.content.Intent(context,GeminiStoryService::class.java)
                    .setAction(GeminiStoryService.START_EXPLICIT).putExtra("project",id)
                    .putExtra(GeminiStoryService.VISIBLE_START,true))
            }
            val status=java.io.File(folder,"status.json")
            val deadline=android.os.SystemClock.elapsedRealtime()+30000
            while(!status.isFile || GeminiStoryService.running || posts.get()==0) {
                check(android.os.SystemClock.elapsedRealtime()<deadline) { "Production HTTP service timeout" }
                Thread.sleep(50)
            }
            responder.join(1000)
            assertNull(serverError.get())
            assertTrue(planBeforePost.get())
            assertEquals(1,posts.get())
            val saved=GeminiStoryFiles.read(status)
            assertEquals("failed",saved.getString("state"))
            assertEquals(1L,saved.getLong("http_post_attempts"))
            assertEquals(1L,saved.getLong("logical_requests"))
            assertFalse(java.io.File(folder.parentFile,"story.json").exists())

            assertTrue(prefs.edit().putString("project",id).commit())
            val transportBeforeReopen=StoryHttpAttempts.total()
            repeat(2) {
                androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.recreate()
                    scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                    scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                    instrumentation.waitForIdleSync()
                }
            }
            server.soTimeout=1500
            try {
                server.accept().close()
                fail("Opening Studio again contacted the story provider")
            } catch(expected: java.net.SocketTimeoutException) {
                // A failed job must wait for an explicit retry.
            }
            assertFalse(GeminiStoryService.running)
            assertEquals(transportBeforeReopen,StoryHttpAttempts.total())
            val recovered=GeminiStoryFiles.read(status)
            assertEquals("failed",recovered.getString("state"))
            assertEquals(1L,recovered.getLong("http_post_attempts"))
            assertEquals(1L,recovered.getLong("logical_requests"))
        } finally {
            instrumentation.runOnMainSync { context.stopService(android.content.Intent(context,GeminiStoryService::class.java)) }
            StoryClientFactory.debugGroqConnection=null
            server.close()
            responder.join(1000)
            if(oldKey.isBlank()) settings.clear() else settings.save(oldKey,oldModel)
            StoryProvider.setAllowed(context,allowed)
            prefs.edit().putString("project",oldProject).commit()
            folder.parentFile!!.deleteRecursively()
        }
    }
}
