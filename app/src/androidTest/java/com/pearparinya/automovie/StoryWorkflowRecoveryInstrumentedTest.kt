package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryWorkflowRecoveryInstrumentedTest {
    @Test fun persistedReadinessRejectsChangedInputsAndDuplicateSubmission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putBoolean("confirmed", true).putString("facts", "verified").putString("actor", "MASTER").putString("role", "lead").putBoolean("equipment", true).commit())
            val restored = context.getSharedPreferences("workflow_acceptance_test", 0)
            val state = StoryWorkflowState()
            fun skip(facts: String, actor: String, role: String, equipment: Boolean) =
                state.canSkipRestored(restored.getBoolean("confirmed", false),
                    restored.getString("facts", "") == facts,
                    restored.getString("actor", "") == actor,
                    restored.getString("role", "") == role && role.isNotBlank(),
                    restored.getBoolean("equipment", false) && equipment)
            assertTrue(skip("verified", "MASTER", "lead", true))
            assertFalse(skip("changed", "MASTER", "lead", true))
            assertFalse(skip("verified", "missing", "lead", true))
            assertFalse(skip("verified", "MASTER", "", true))
            assertFalse(skip("verified", "MASTER", "lead", false))
            assertTrue(state.begin(true, true, false))
            assertFalse(skip("verified", "MASTER", "lead", true))
            assertFalse(state.begin(true, true, false))
        } finally {
            prefs.edit().clear().commit()
        }
    }
    @Test fun activityRecreationPreservesDraftStorage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putString("draft", "verified").commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertEquals("verified", activity.getSharedPreferences("workflow_acceptance_test", 0).getString("draft", null))
                    assertTrue(activity.resources.configuration.screenWidthDp > 0)
                }
            }
        } finally {
            prefs.edit().clear().commit()
        }
    }
    @Test fun compactStudioWindowUsesRealDisplayAndFontScale() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun shell(command: String): String =
            instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText().trim() }
            }
        val originalSize = shell("wm size")
        val originalDensity = shell("wm density")
        val originalFont = shell("settings get system font_scale")
        try {
            shell("wm size 640x1120")
            shell("wm density 320")
            shell("settings put system font_scale 1.3")
            instrumentation.waitForIdleSync()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val config = activity.resources.configuration
                    assertTrue("Expected compact width, got ${config.screenWidthDp}", config.screenWidthDp in 300..320)
                    assertEquals(1.3f, config.fontScale, 0.01f)
                    val root = activity.window.decorView
                    assertTrue(root.width > 0)
                    assertTrue(root.height > 0)
                    val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                    method.isAccessible = true
                    var inspected = false
                    val inspect: (androidx.appcompat.app.AlertDialog) -> Unit = { dialog ->
                        try {
                            val decor = dialog.window!!.decorView
                            for (step in 1..3) assertNotNull(decor.findViewWithTag<android.view.View>("story_workflow_step_"+step))
                            val button = dialog.getButton(-1)
                            assertEquals(android.view.View.VISIBLE, button.visibility)
                            assertTrue(button.text.isNotBlank())
                            inspected = true
                        } finally { dialog.dismiss() }
                    }
                    method.invoke(activity, true, 0, inspect)
                    assertTrue("Production workflow dialog must open", inspected)

                }
            }
        } finally {
            val size = Regex("Override size: (\\d+x\\d+)").find(originalSize)?.groupValues?.get(1)
            val density = Regex("Override density: (\\d+)").find(originalDensity)?.groupValues?.get(1)
            shell("wm size " + (size ?: "reset"))
            shell("wm density " + (density ?: "reset"))
            if (originalFont == "null") shell("settings delete system font_scale")
            else shell("settings put system font_scale " + originalFont)
        }
    }
    @Test fun productionDraftSurvivesActivityRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("studio", 0)
        val key = "story_workflow_draft_true"
        val previous = prefs.getString(key, null)
        val marker = "verified acceptance draft"
        try {
            prefs.edit().remove(key).commit()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun open(activity: StudioActivity, check: (androidx.appcompat.app.AlertDialog) -> Unit) {
                    val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                    method.isAccessible = true
                    val category = ChannelCatalog.allCategories.indexOfFirst { it.id == "pia_benefits" }
                    assertTrue(category >= 0)
                    method.invoke(activity, true, category, check)
                }
                fun facts(dialog: androidx.appcompat.app.AlertDialog): android.widget.EditText {
                    fun find(v: android.view.View): android.widget.EditText? {
                        if (v is android.widget.EditText && v.hint?.toString() == "ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว") return v
                        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                        return null
                    }
                    return requireNotNull(find(dialog.window!!.decorView))
                }
                scenario.onActivity { activity ->
                    open(activity) { dialog ->
                        try {
                            facts(dialog).setText("")
                            assertFalse(dialog.getButton(-1).isEnabled && dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_2").alpha == 1f)
                            facts(dialog).setText(marker)
                            assertEquals(marker, org.json.JSONObject(prefs.getString(key, "{}")!!).getString("facts"))
                        } finally { dialog.dismiss() }
                    }
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    open(activity) { dialog ->
                        try { assertEquals(marker, facts(dialog).text.toString()) }
                        finally { dialog.dismiss() }
                    }
                }
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putString(key, previous)
            edit.commit()
        }
    }
}
