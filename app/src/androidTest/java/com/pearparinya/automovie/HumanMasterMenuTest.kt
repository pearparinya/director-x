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
