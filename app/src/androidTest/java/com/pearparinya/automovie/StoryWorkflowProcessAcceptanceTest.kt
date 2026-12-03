package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryWorkflowProcessAcceptanceTest {
    private val marker = "CI production process recovery"
    private fun inspect(check: (androidx.appcompat.app.AlertDialog, android.widget.EditText) -> Unit) {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                method.isAccessible = true
                val category = ChannelCatalog.allCategories.indexOfFirst { it.id == "pia_benefits" }
                assertTrue(category >= 0)
                val callback: (androidx.appcompat.app.AlertDialog) -> Unit = { dialog ->
                    fun find(v: android.view.View): android.widget.EditText? {
                        if (v is android.widget.EditText && v.hint?.toString() == "ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว") return v
                        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                        return null
                    }
                    try { check(dialog, requireNotNull(find(dialog.window!!.decorView))) }
                    finally { dialog.dismiss() }
                }
                method.invoke(activity, true, category, callback)
            }
        }
    }
    @Test fun writeProductionDraft() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("studio", 0)
        prefs.edit().remove("story_workflow_draft_true").commit()
        inspect { dialog, facts ->
            facts.setText("")
            assertEquals(0.45f, dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_2").alpha, 0.01f)
            assertEquals(0.45f, dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").alpha, 0.01f)
            assertFalse(dialog.getButton(-1).isEnabled)
            facts.setText(marker)
            val step2 = dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_2")
            val step3 = dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3")
            assertTrue(step2.isEnabled)
            assertFalse(step3.isEnabled)
            assertTrue(dialog.getButton(-1).isEnabled)
            facts.setText("")
            assertFalse(step2.isEnabled)
            assertFalse(step3.isEnabled)
            assertFalse(dialog.getButton(-1).isEnabled)
            facts.setText(marker)
            assertTrue(step2.isEnabled)
        }
        assertEquals(marker, org.json.JSONObject(prefs.getString("story_workflow_draft_true", "{}")!!).getString("facts"))
    }
    @Test fun stepThreeVerifiedMasterRecovery() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("studio", 0)
        val key = "story_workflow_draft_true"
        val previous = prefs.getString(key, null)
        try {
            prefs.edit().remove(key).commit()
            inspect { _, facts -> facts.setText(marker) }
            val draft = org.json.JSONObject(requireNotNull(prefs.getString(key, null)))
            var masterId = ""
            ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val catalogMethod = activity.javaClass.getDeclaredMethod("castingCatalog").apply { isAccessible = true }
                    val sourceMethod = activity.javaClass.getDeclaredMethod("castingSource", org.json.JSONObject::class.java).apply { isAccessible = true }
                    val catalog = catalogMethod.invoke(activity) as org.json.JSONArray
                    val row = (0 until catalog.length()).map { catalog.getJSONObject(it) }.first { record ->
                        runCatching {
                            val file = sourceMethod.invoke(activity, record) as java.io.File
                            file.isFile && MasterLibrary.digest(file.readBytes()) == record.getString("sha256")
                        }.getOrDefault(false)
                    }
                    masterId = row.getString("id")
                }
            }
            fun seed(id: String) {
                draft.put("actors", org.json.JSONArray().put(id))
                    .put("roles", org.json.JSONObject().put(id, "lead"))
                    .put("props", org.json.JSONObject())
                    .put("confirmed_cast", true).put("equipment_confirmed", true)
                assertTrue(prefs.edit().putString(key, draft.toString()).commit())
            }
            seed(masterId)
            inspect { dialog, facts ->
                val step3 = dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3")
                assertTrue("Verified MASTER must unlock step three", step3.isEnabled)
                facts.setText("$marker edited")
                assertFalse("Changed facts require a fresh cast review", step3.isEnabled)
            }
            inspect { dialog, facts ->
                assertEquals("$marker edited", facts.text.toString())
                assertFalse(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
                val restored = org.json.JSONObject(requireNotNull(prefs.getString(key, null)))
                assertFalse(restored.getBoolean("confirmed_cast"))
                assertEquals(masterId, restored.getJSONArray("actors").getString(0))
            }
            seed("MISSING_MASTER_ACCEPTANCE")
            inspect { dialog, _ ->
                assertFalse(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putString(key, previous)
            edit.commit()
        }
    }
    @Test fun readProductionDraft() {
        inspect { _, facts -> assertEquals(marker, facts.text.toString()) }
    }
}
