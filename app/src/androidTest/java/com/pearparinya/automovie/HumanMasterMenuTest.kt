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
                if(!scroll(root,action)) forward=!forward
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
                fun archivedRows() = ins.uiAutomation.rootInActiveWindow
                    .findAccessibilityNodeInfosByText("• ถังขยะ").filter { it.isCheckable && it.isVisibleToUser }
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

    @Test fun equipmentArchiveAndRestoreThroughRealControls() {
        val prefs=InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("studio",0)
        val key="pia_hidden_master_keys_v1"
        val previous=prefs.getStringSet(key,null)?.toSet()
        val id="PROP_01_MASTER"
        val name="ดาบเงาจันทรา"
        try {
            assertTrue(prefs.edit().putStringSet(key,previous.orEmpty()-id).commit())
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible=true }.invoke(activity)
                }
                click("อาวุธและอุปกรณ์")
                click("ลบ MASTER")
                click(name)
                click("ลบรายการที่เลือก")
                node("ยืนยันนำออกจากคลัง")
                click("ยืนยัน")
                node("คลัง MASTER • เลือกหมวด")
                assertTrue(id in prefs.getStringSet(key,emptySet()).orEmpty())
            }
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredMethod("unifiedMasterMenu").apply { isAccessible=true }.invoke(activity)
                }
                click("อาวุธและอุปกรณ์")
                click("ถังขยะ")
                click(name)
                click("กู้คืนรายการที่เลือก")
                node("ยืนยันกู้คืน")
                click("ยืนยัน")
                node("คลัง MASTER • เลือกหมวด")
                assertTrue(id !in prefs.getStringSet(key,emptySet()).orEmpty())
            }
        } finally {
            val edit=prefs.edit()
            if(previous==null) edit.remove(key) else edit.putStringSet(key,previous)
            assertTrue(edit.commit())
        }
    }
}
