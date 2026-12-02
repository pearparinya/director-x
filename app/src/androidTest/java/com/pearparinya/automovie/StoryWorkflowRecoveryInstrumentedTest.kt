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

    @Test fun realCreateButtonOpensOnlyCompletedNewKotlinProject() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("studio", 0)
        val key = "story_workflow_draft_true"
        val previous = prefs.getString(key, null)
        val oldProject = prefs.getString("project", null)
        val category = ChannelCatalog.allCategories.indexOfFirst { it.id == "pia_benefits" }
        assertTrue(category >= 0)
        var newProject: String? = null
        try {
            assertTrue(prefs.edit().remove(key).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                fun open(activity: StudioActivity, callback: (androidx.appcompat.app.AlertDialog) -> Unit) {
                    val method = activity.javaClass.getDeclaredMethod("flowPlanning", Boolean::class.javaPrimitiveType, Integer::class.java, kotlin.jvm.functions.Function1::class.java)
                    method.isAccessible = true
                    method.invoke(activity, true, category, callback)
                }
                var original: String? = null
                scenario.onActivity { activity ->
                    original = prefs.getString("project", null)
                    open(activity) { dialog ->
                        fun find(v: android.view.View): android.widget.EditText? {
                            if (v is android.widget.EditText && v.hint?.toString() == "ข้อมูลจริงและแหล่งอ้างอิงที่ตรวจสอบแล้ว") return v
                            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                            return null
                        }
                        requireNotNull(find(dialog.window!!.decorView)).setText("CI verified local story fixture")
                        dialog.dismiss()
                    }
                    val catalog = activity.javaClass.getDeclaredMethod("piaCatalog", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(activity, true) as org.json.JSONArray
                    val source = activity.javaClass.getDeclaredMethod("castingSource", org.json.JSONObject::class.java).apply { isAccessible = true }
                    val row = (0 until catalog.length()).map { catalog.getJSONObject(it) }.first { record ->
                        runCatching {
                            val file = source.invoke(activity, record) as java.io.File
                            file.isFile && MasterLibrary.digest(file.readBytes()) == record.getString("sha256")
                        }.getOrDefault(false)
                    }
                    assertEquals("PIA_PRESENTER.png", row.getString("file"))
                    val id = row.getString("id")
                    val draft = org.json.JSONObject(requireNotNull(prefs.getString(key, null)))
                        .put("actors", org.json.JSONArray().put(id))
                        .put("roles", org.json.JSONObject().put(id, "lead"))
                        .put("props", org.json.JSONObject())
                        .put("confirmed_cast", true).put("equipment_confirmed", true)
                    assertTrue(prefs.edit().putString(key, draft.toString()).commit())
                    open(activity) { dialog ->
                        assertTrue(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
                        val button = dialog.getButton(-1)
                        assertTrue(button.isEnabled)
                        button.performClick()
                        newProject = prefs.getString("pending_kotlin_project", null)
                        assertNotNull("Real create button must start a pending project", newProject)
                        assertNotEquals(original, newProject)
                        assertEquals(original, prefs.getString("project", null))
                        assertTrue(prefs.contains(key))
                        button.performClick()
                        assertEquals(newProject, prefs.getString("pending_kotlin_project", null))
                    }
                }
                val deadline = android.os.SystemClock.elapsedRealtime() + 90000L
                while (prefs.getString("project", null) != newProject && android.os.SystemClock.elapsedRealtime() < deadline) {
                    android.os.SystemClock.sleep(250)
                }
                assertEquals("Completed local story must become active", newProject, prefs.getString("project", null))
                assertFalse(prefs.contains("pending_kotlin_project"))
                assertFalse(prefs.contains(key))
            }
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove(key) else edit.putString(key, previous)
            if (oldProject == null) edit.remove("project") else edit.putString("project", oldProject)
            edit.commit()
        }
    }


    @Test fun standOneTapFromUnconfirmedDraftCreatesEightSceneProject() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="story_workflow_draft_true"
        val previous=prefs.getString(key,null)
        val old=prefs.getString("project",null)
        val category=ChannelCatalog.allCategories.indexOfFirst { it.id=="pia_stand" }
        assertTrue(category>=0)
        val topic="การค้นพบพลังครั้งแรก"
        val masterKey="pia_channel_master_lock_v1"
        val previousMaster=prefs.getString(masterKey,null)
        val catalogFile=java.io.File(context.filesDir,"actor_catalog_v2.json")
        val previousCatalog=if(catalogFile.isFile) catalogFile.readBytes() else null
        val fixture=java.io.File(context.filesDir,"actor_master_v2/ci_h041_fixture.png")
        val fixtureBytes=context.assets.open("pia_outfits/01.png").use { it.readBytes() }
        val fixtureId="CHAR_1941000041"
        var pending: String?=null
        try {
            val standStore=com.pearparinya.automovie.stand.StandMasterStore(context.filesDir,com.pearparinya.automovie.stand.VerifiedStandMasters.records)
            for (record in com.pearparinya.automovie.stand.VerifiedStandMasters.records) {
                if (standStore.verifiedFile(record.standId)==null) {
                    val imported=runCatching { InstrumentationRegistry.getInstrumentation().context.assets.open("stand_masters/${record.standId}.master").use { standStore.importOriginal(record.standId,it) } }.getOrDefault(false)
                    assertTrue("Missing or invalid original MASTER: ${record.standId}",imported)
                }
            }
            assertTrue("All 16 original stand masters must pass SHA-256",standStore.ready())
            fixture.parentFile!!.mkdirs()
            fixture.writeBytes(fixtureBytes)
            val catalog=previousCatalog?.let { org.json.JSONObject(String(it,Charsets.UTF_8)) } ?: org.json.JSONObject().put("records",org.json.JSONArray())
            catalog.getJSONArray("records").put(org.json.JSONObject().put("id",fixtureId).put("display_name","นายเปีย บ้านคลองขุด").put("file",fixture.name).put("sha256",MasterLibrary.digest(fixtureBytes)).put("character_type","human"))
            catalogFile.writeText(catalog.toString())
            assertTrue(prefs.edit().putString(masterKey,fixtureId).commit())
            val draft=org.json.JSONObject().put("channel","นายเปีย บ้านคลองขุด")
                .put("category",category).put("topic",topic).put("format","short").put("seconds",64)
                .put("confirmed_cast",false).put("equipment_confirmed",false)
            assertTrue(prefs.edit().putString(key,draft.toString()).commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.javaClass.getDeclaredField("selectedStoryTopic").apply { isAccessible=true }.set(activity,topic)
                    val method=activity.javaClass.getDeclaredMethod("flowPlanning",Boolean::class.javaPrimitiveType,Integer::class.java,kotlin.jvm.functions.Function1::class.java).apply { isAccessible=true }
                    val click: (androidx.appcompat.app.AlertDialog)->Unit = { dialog ->
                        assertFalse(dialog.window!!.decorView.findViewWithTag<android.view.View>("story_workflow_step_3").isEnabled)
                        assertTrue(dialog.getButton(-1).isEnabled)
                        dialog.getButton(-1).performClick()
                        assertEquals(old,prefs.getString("project",null))
                    }
                    method.invoke(activity,true,category,click)
                }
                val startDeadline=android.os.SystemClock.elapsedRealtime()+30000L
                while(pending==null && android.os.SystemClock.elapsedRealtime()<startDeadline) {
                    pending=prefs.getString("pending_kotlin_project",null) ?: prefs.getString("project",null)?.takeIf { it!=old }
                    if(pending==null) android.os.SystemClock.sleep(100)
                }
                assertNotNull("Unconfirmed stand cast must start a real job",pending)
                assertNotEquals(old,pending)
                val deadline=android.os.SystemClock.elapsedRealtime()+90000L
                while(prefs.getString("project",null)!=pending && android.os.SystemClock.elapsedRealtime()<deadline) android.os.SystemClock.sleep(250)
                val folder=java.io.File(context.filesDir,"studio/"+requireNotNull(pending))
                val statusFile=java.io.File(folder,"gemini_job/status.json")
                val status=if(statusFile.isFile) org.json.JSONObject(statusFile.readText()) else org.json.JSONObject()
                assertEquals("Stand story must become active (state=${status.optString("state")}, phase=${status.optString("phase")}, message=${status.optString("message")})",pending,prefs.getString("project",null))
                val story=org.json.JSONObject(java.io.File(folder,"story.json").readText())
                val episodes=story.getJSONArray("episodes")
                assertEquals(1,episodes.length())
                assertEquals(8,episodes.getJSONObject(0).getJSONArray("scenes").length())
                assertFalse(prefs.contains("pending_kotlin_project"))
                assertEquals(MasterLibrary.digest(fixtureBytes),MasterLibrary.digest(java.io.File(folder,"master_candidates/PIA_PRESENTER.png").readBytes()))
            }
        } finally {
            if(previousCatalog==null) catalogFile.delete() else catalogFile.writeBytes(previousCatalog)
            fixture.delete()
            val edit=prefs.edit()
            if(previousMaster==null) edit.remove(masterKey) else edit.putString(masterKey,previousMaster)
            if(previous==null) edit.remove(key) else edit.putString(key,previous)
            if(old==null) edit.remove("project") else edit.putString("project",old)
            edit.commit()
        }
    }

}
