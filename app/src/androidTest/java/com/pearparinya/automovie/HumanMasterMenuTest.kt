package com.pearparinya.automovie

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanMasterMenuTest {
    private fun node(label: String): AccessibilityNodeInfo {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val started = SystemClock.elapsedRealtime()
        val deadline = started + 20000
        var nextScroll = started + 2500
        var forward = true
        fun reveal(view: android.view.View): Boolean {
            if (view is android.widget.TextView && view.isShown && view.text.toString().contains(label)) {
                val rect = android.graphics.Rect(0, 0, view.width, view.height)
                return view.requestRectangleOnScreen(rect, true)
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) if (reveal(view.getChildAt(i))) return true
            }
            return false
        }
        fun scroll(n: AccessibilityNodeInfo?, action: Int): Boolean {
            if(n==null) return false
            if(n.isScrollable && n.performAction(action)) return true
            for(i in 0 until n.childCount) if(scroll(n.getChild(i),action)) return true
            return false
        }
        do {
            val root=automation.rootInActiveWindow
            root?.findAccessibilityNodeInfosByText(label)
                ?.firstOrNull { it.isVisibleToUser && it.text?.toString()?.contains(label) == true }
                ?.let { return it }
            val now=SystemClock.elapsedRealtime()
            if(now>=nextScroll && root!=null) {
                val action=if(forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                var revealed = false
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync {
                        val window = android.view.inspector.WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }
                        if (window != null) revealed = reveal(window)
                    }
                }
                if (!revealed && !scroll(root,action)) forward=!forward
                nextScroll=now+700
            }
            SystemClock.sleep(150)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Missing visible control: $label")
    }

    private fun click(label: String) {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline=SystemClock.elapsedRealtime()+20000
        do {
            node(label)
            val candidates=automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(label).orEmpty()
                .filter { it.isVisibleToUser && it.text?.toString()?.contains(label)==true }
                .sortedWith(compareByDescending<AccessibilityNodeInfo> { it.text?.toString()==label }
                    .thenByDescending { it.isClickable })
            for(candidate in candidates) {
                var target: AccessibilityNodeInfo?=candidate
                while(target!=null) {
                    if(target.isVisibleToUser && target.isEnabled && target.isClickable &&
                        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                    target=target.parent
                }
            }
            SystemClock.sleep(150)
        } while(SystemClock.elapsedRealtime()<deadline)
        error("No enabled clickable accessibility target: $label")
    }

    @Test fun archivedPresenterIsVisibleOnlyInTrash() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val prefs = ins.targetContext.getSharedPreferences("studio", 0)
        val key = "pia_hidden_master_keys_v1"
        val previous = prefs.getStringSet(key, null)?.toSet()
        try {
            assertTrue(prefs.edit().putStringSet(key, previous.orEmpty() + "original").commit())
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("managePiaMasters", Boolean::class.javaPrimitiveType)
                        .apply { isAccessible = true }.invoke(activity, false)
                }
                node("ลบรายการที่เลือก")
                fun archivedRows(): List<AccessibilityNodeInfo> {
                    val deadline = SystemClock.elapsedRealtime() + 5000
                    do {
                        val root = ins.uiAutomation.rootInActiveWindow
                        if (root != null && root.findAccessibilityNodeInfosByText("เลือก 0 รายการ").isNotEmpty()) {
                            return root.findAccessibilityNodeInfosByText("• ถังขยะ").filter { it.isCheckable && it.isVisibleToUser }
                        }
                        SystemClock.sleep(100)
                    } while (SystemClock.elapsedRealtime() < deadline)
                    error("Presenter management window unavailable")
                }
                assertTrue(archivedRows().isEmpty())
                click("เปิดถังขยะ MASTER นายเปีย")
                node("กู้คืนรายการที่เลือก")
                assertTrue(archivedRows().isNotEmpty())
                click("กลับรายการที่ใช้งาน")
                node("ลบรายการที่เลือก")
                assertTrue(archivedRows().isEmpty())
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putStringSet(key, previous)
            assertTrue(edit.commit())
        }
    }

    @Test fun humanMasterActionsFitCompactAndNormalWindows() {
        val ins = InstrumentationRegistry.getInstrumentation()
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            ins.uiAutomation.executeShellCommand(command)
        ).bufferedReader().use { it.readText().trim() }
        fun override(command: String) = shell(command).lineSequence()
            .firstOrNull { it.startsWith("Override") }?.substringAfter(": ") ?: "reset"
        val size = override("wm size")
        val density = override("wm density")
        val font = shell("settings get system font_scale")
        try {
            for ((width, scale) in listOf(320 to 1.3f, 411 to 1f)) {
                shell("wm size ${width * 2}x1400")
                shell("wm density 320")
                shell("settings put system font_scale $scale")
                ins.waitForIdleSync()
                ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        val config = activity.resources.configuration
                        assertTrue("width=${config.screenWidthDp}", config.screenWidthDp in (width - 2)..width)
                        org.junit.Assert.assertEquals(scale, config.fontScale, 0.01f)
                        activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible = true }.invoke(activity)
                    }
                    click("มนุษย์")
                    val rectangles = listOf("เพิ่ม MASTER", "ลบ MASTER", "ถังขยะ").map { label ->
                        val control = node(label)
                        val bounds = android.graphics.Rect().also { control.getBoundsInScreen(it) }
                        val window = android.graphics.Rect().also { ins.uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
                        assertTrue("$width/$scale $label $bounds outside $window", !bounds.isEmpty && window.contains(bounds))
                        android.util.Log.i("HumanMasterMenuTest", "$width/$scale $label bounds=$bounds")
                        bounds
                    }
                    rectangles.forEachIndexed { index, rect ->
                        assertTrue("overlapping controls: $rectangles", rectangles.drop(index + 1).none { android.graphics.Rect.intersects(rect, it) })
                    }
                    click("เพิ่ม MASTER")
                    node("นำเข้า MASTER • มนุษย์")
                }
            }
        } finally {
            shell("wm size $size")
            shell("wm density $density")
            shell(if (font == "null") "settings delete system font_scale" else "settings put system font_scale $font")
        }
    }

    @Test fun humanCategoryOpensImportAndRemoval() {
        for ((action, title) in listOf("เพิ่ม MASTER" to "นำเข้า MASTER • มนุษย์", "ลบ MASTER" to "จัดการคลัง MASTER")) {
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible = true }.invoke(activity)
                }
                click("มนุษย์")
                click(action)
                node(title)
            }
        }
    }

    @Test fun everyCategoryExposesArchiveAndTrash() {
        val categories=listOf("มนุษย์","สัตว์","อสูรและสัตว์ประหลาด","เทพและผู้พิทักษ์","ผี วิญญาณ และภูต","อาวุธและอุปกรณ์","สแตนด์และพลังพิเศษ","ยังไม่ระบุประเภท")
        for(category in categories) {
            for((action,title) in listOf("ลบ MASTER" to "จัดการคลัง MASTER","ถังขยะ" to "กู้คืนรายการที่เลือก")) {
                ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible=true }.invoke(activity)
                    }
                    click(category)
                    node("เพิ่ม MASTER")
                    click(action)
                    node(title)
                }
            }
        }
    }

    @Test fun equipmentImportOpensDedicatedRegistryForm() {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible=true }.invoke(activity)
            }
            click("อาวุธและอุปกรณ์")
            click("เพิ่ม MASTER")
            node("นำเข้า MASTER • อาวุธและอุปกรณ์")
            node("เลือกภาพ")
        }
    }

    @Test fun customEquipmentPersistsAndRejectsTamperedImage() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val registry="custom_prop_registry_v1"
        val previous=prefs.getString(registry,null)
        var id=""
        try {
            val bytes=context.assets.open("prop_masters/PROP_01_MASTER.png").use { it.readBytes() }
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val save=activity.javaClass.getDeclaredMethod("saveCustomPropMaster",String::class.java,ByteArray::class.java).apply { isAccessible=true }
                    id=save.invoke(activity,"Acceptance equipment "+SystemClock.elapsedRealtime(),bytes) as String
                    val open=activity.javaClass.getDeclaredMethod("openPropMaster",String::class.java).apply { isAccessible=true }
                    org.junit.Assert.assertArrayEquals(bytes,(open.invoke(activity,id) as java.io.InputStream).use { it.readBytes() })
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    val open=activity.javaClass.getDeclaredMethod("openPropMaster",String::class.java).apply { isAccessible=true }
                    org.junit.Assert.assertArrayEquals(bytes,(open.invoke(activity,id) as java.io.InputStream).use { it.readBytes() })
                    java.io.File(context.filesDir,"custom_prop_masters/$id.master").writeBytes(byteArrayOf(1,2,3))
                    val failure=runCatching { open.invoke(activity,id) }.exceptionOrNull()
                    assertTrue(failure is java.lang.reflect.InvocationTargetException && failure.cause is IllegalArgumentException)
                }
            }
        } finally {
            if(id.isNotBlank()) java.io.File(context.filesDir,"custom_prop_masters/$id.master").delete()
            val edit=prefs.edit()
            if(previous==null) edit.remove(registry) else edit.putString(registry,previous)
            assertTrue(edit.commit())
        }
    }

    @Test fun everyCategoryArchivesAndRestoresThroughRealControls() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val context = ins.targetContext
        val prefs = context.getSharedPreferences("studio", 0)
        val key = "pia_hidden_master_keys_v1"
        val previous = prefs.getStringSet(key, null)?.toSet()
        val catalog = java.io.File(context.filesDir, "actor_catalog_v2.json")
        val saved = catalog.takeIf { it.isFile }?.readBytes()
        val unknown = "CHAR_1988776600"
        val entries = org.json.JSONObject(saved?.toString(Charsets.UTF_8) ?: """{"records":[]}""")
        val rows = entries.getJSONArray("records")
        check((0 until rows.length()).none { rows.getJSONObject(it).optString("id") == unknown })
        rows.put(org.json.JSONObject().put("id", unknown).put("display_name", "Upgrade unclassified")
            .put("file", "unclassified-test.master").put("character_type", "other"))
        val cases = listOf(
            Triple("มนุษย์", "CHAR_103", "กวิน"),
            Triple("สัตว์", "CHAR_1900000029", "อัคนี มังกรเพลิง"),
            Triple("อสูรและสัตว์ประหลาด", "CHAR_1900000004", "ศิลา อสูรผู้พิทักษ์"),
            Triple("เทพและผู้พิทักษ์", "CHAR_1900000001", "อาเรีย ผู้พิทักษ์แสง"),
            Triple("ผี วิญญาณ และภูต", "CHAR_1900000041", "วิญญาณหญิงชุดน้ำเงิน"),
            Triple("อาวุธและอุปกรณ์", "PROP_01_MASTER", "ดาบเงาจันทรา"),
            Triple("สแตนด์และพลังพิเศษ", "CHAR_170", "VIOLET EMPEROR"),
            Triple("ยังไม่ระบุประเภท", unknown, "Upgrade unclassified"),
            Triple("ทั้งหมด", "PROP_01_MASTER", "ดาบเงาจันทรา")
        )
        try {
            catalog.writeText(entries.toString())
            for ((category, id, name) in cases) {
                val baseline = previous.orEmpty() - id
                assertTrue(prefs.edit().putStringSet(key, baseline).commit())
                for (restore in listOf(false, true)) {
                    ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                        scenario.onActivity { activity ->
                            activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible = true }.invoke(activity)
                        }
                        click(category)
                        val action = if (restore) "กู้คืนรายการที่เลือก" else "ลบรายการที่เลือก"
                        click(if (restore) "ถังขยะ" else "ลบ MASTER")
                        click(name)
                        click(action)
                        node(if (restore) "ยืนยันกู้คืน" else "ยืนยันนำออกจากคลัง")
                        click("ยืนยัน")
                        node("คลัง MASTER • เลือกหมวด")
                        org.junit.Assert.assertEquals(category, if (restore) baseline else baseline + id,
                            prefs.getStringSet(key, emptySet()))
                    }
                }
            }
        } finally {
            if (saved == null) catalog.delete() else catalog.writeBytes(saved)
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putStringSet(key, previous)
            assertTrue(edit.commit())
        }
    }
}
