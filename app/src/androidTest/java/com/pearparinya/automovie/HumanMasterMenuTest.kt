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
        val deadline = SystemClock.elapsedRealtime() + 10000
        do {
            automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(label)
                ?.firstOrNull { it.isVisibleToUser && it.text?.toString()?.contains(label) == true }
                ?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Missing visible control: $label")
    }

    private fun click(label: String) {
        var target = node(label)
        while (!target.isClickable) target = requireNotNull(target.parent)
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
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
}
