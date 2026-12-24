package com.pearparinya.automovie

import android.content.Intent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opens the production progress dialog without a live provider or credential. */
class CreativeProgressDeviceTest {
    @Test fun apiOnlyProgressDialogShowsCurrentJobAndPause() = verifyProgress(false)

    @Test fun legacyProgressShowsUnknownHistoryAtCompactLargeFont() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val automation=ins.uiAutomation
        fun shell(command:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        val oldSize=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val oldScale=shell("settings get system font_scale")
        val density=ins.targetContext.resources.displayMetrics.density
        try {
            shell("wm size ${(320*density).toInt()}x${(720*density).toInt()}")
            shell("settings put system font_scale 1.3")
            android.os.SystemClock.sleep(1500)
            verifyProgress(true)
        } finally {
            shell(if(oldSize==null) "wm size reset" else "wm size $oldSize")
            shell(if(oldScale=="null") "settings delete system font_scale" else "settings put system font_scale $oldScale")
            android.os.SystemClock.sleep(1500)
        }
    }

    @Test fun homeContinueOpensSavedHybridDraftWithoutNetwork() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val id=UUID.randomUUID().toString()
        val store=ShortDraftStore(File(ctx.filesDir,"short_recovery_v1"))
        val title="Recovery hub "+id.take(8)
        val input=JSONObject().put("title",title).put("location","pier").put("outfit","shirt").put("caption","ร่าง")
        for(i in 1..4) input.put("start$i","state $i").put("beat$i","walks")
        val post=SocialShortVideo.assess(SocialShortVideo.fromHybrid(8,"ตลก",input),emptyList())
        store.save(JSONObject().put("candidate",post).put("jobId",id).put("status","QUALITY_FAILED").put("timestamp",Long.MAX_VALUE))
        val before=StoryHttpAttempts.total()
        val activity=ins.startActivitySync(Intent(ctx,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        try {
            ins.runOnMainSync {
                val card=requireNotNull(activity.window.decorView.findViewWithTag<android.view.View>("director_home_recovery"))
                assertFalse("Recovery detail no longer occupies Home",card.isShown)
                val pending=requireNotNull(activity.window.decorView.findViewWithTag<android.view.View>("director_nav_3"))
                assertTrue("Open existing pending-work tab",pending.performClick())
                assertTrue("Recovery card is visible and actionable in its dedicated tab",card.isShown && card.isEnabled && card.isClickable)
                assertTrue("Continue saved work",card.performClick())
            }
            ins.waitForIdleSync()
            val automation=ins.uiAutomation
            val info=automation.serviceInfo
            info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo=info
            fun waitNode(label:String,click:Boolean=false):Boolean {
                val deadline=android.os.SystemClock.uptimeMillis()+10000
                while(android.os.SystemClock.uptimeMillis()<deadline) {
                    val roots=listOfNotNull(automation.rootInActiveWindow)+automation.windows.mapNotNull { it.root }
                    for(root in roots) for(node in root.findAccessibilityNodeInfosByText(label)) {
                        if(!node.isVisibleToUser) continue
                        if(!click) return true
                        var target:android.view.accessibility.AccessibilityNodeInfo?=node
                        while(target!=null && !target.isClickable) target=target.parent
                        if(target?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true) return true
                    }
                    android.os.SystemClock.sleep(100)
                }
                return false
            }
            assertTrue("Recovery center opened",waitNode("ศูนย์ทำงานต่อ"))
            assertTrue("Original Hybrid draft is selectable",waitNode(title,true))
            assertTrue("Original review screen opened",waitNode("HYBRID • ร่างรอตรวจ"))
            assertEquals("Opening recovery must not call API",before,StoryHttpAttempts.total())
            assertEquals(id,store.pending().single { it.optString("jobId")==id }.getString("jobId"))
        } finally {
            ins.runOnMainSync { activity.finish() }
            store.folder(id).deleteRecursively()
        }
    }

    @Test fun homeContinueFindsInterruptedHybridBeforeFirstDraft() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val id=UUID.randomUUID().toString()
        val store=ShortDraftStore(File(ctx.filesDir,"short_recovery_v1"))
        val title="HYBRID interrupted "+id.take(8)
        store.saveState(JSONObject().put("jobId",id).put("topic",title).put("seconds",8)
            .put("budgetVersion",1).put("calls",2).put("recoveries",1).put("attempt",1)
            .put("apiRemainingMs",15_000L).put("httpPosts",1L).put("status","QUALITY_PAUSED").put("timestamp",Long.MAX_VALUE))
        val before=StoryHttpAttempts.total()
        val activity=ins.startActivitySync(Intent(ctx,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        try {
            ins.runOnMainSync {
                val card=requireNotNull(activity.window.decorView.findViewWithTag<android.view.View>("director_home_recovery"))
                assertFalse("Recovery detail no longer occupies Home",card.isShown)
                val pending=requireNotNull(activity.window.decorView.findViewWithTag<android.view.View>("director_nav_3"))
                assertTrue("Open existing pending-work tab",pending.performClick())
                assertTrue("Recovery card is visible and actionable in its dedicated tab",card.isShown && card.isEnabled && card.isClickable)
                assertTrue("Continue saved work",card.performClick())
            }
            ins.waitForIdleSync()
            val automation=ins.uiAutomation
            val info=automation.serviceInfo
            info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo=info
            fun waitNode(label:String,click:Boolean=false):Boolean {
                val deadline=android.os.SystemClock.uptimeMillis()+10000
                while(android.os.SystemClock.uptimeMillis()<deadline) {
                    val roots=listOfNotNull(automation.rootInActiveWindow)+automation.windows.mapNotNull { it.root }
                    for(root in roots) for(node in root.findAccessibilityNodeInfosByText(label)) {
                        if(!node.isVisibleToUser) continue
                        if(!click) return true
                        var target:android.view.accessibility.AccessibilityNodeInfo?=node
                        while(target!=null && !target.isClickable) target=target.parent
                        if(target?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true) return true
                    }
                    android.os.SystemClock.sleep(100)
                }
                return false
            }
            assertTrue("Recovery center opened",waitNode("ศูนย์ทำงานต่อ"))
            assertTrue("Interrupted job is selectable",waitNode(title,true))
            assertTrue("Resume confirmation opened",waitNode("ทำงานต่อ • HYBRID"))
            assertTrue("Original request budget is visible",waitNode("API 2/5"))
            assertEquals("Opening recovery must not call API",before,StoryHttpAttempts.total())
            val state=store.pending().single { it.optString("jobId")==id }
            assertFalse(state.has("candidate"))
            assertEquals(2,state.getInt("calls"))
            assertEquals(1L,state.getLong("httpPosts"))
        } finally {
            ins.runOnMainSync { activity.finish() }
            store.folder(id).deleteRecursively()
        }
    }

    private fun verifyProgress(legacy:Boolean) {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val activity=ins.startActivitySync(Intent(context,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        val release=CountDownLatch(1)
        val entered=CountDownLatch(1)
        val identity="short/progress-test/"+UUID.randomUUID()
        val parent=File(context.noBackupFilesDir,"creative/"+CreativeMode.digest(identity))
        // The production lock is process-wide, not tied to one Activity instance.
        fun busy()=CreativeExecution.running(identity)
        val completed=java.util.concurrent.atomic.AtomicBoolean(false)
        var legacyId:String?=null
        fun waitForWorker() {
            val deadline=android.os.SystemClock.uptimeMillis()+10000L
            while(busy() && android.os.SystemClock.uptimeMillis()<deadline) {
                ins.waitForIdleSync()
                android.os.SystemClock.sleep(50)
            }
        }
        try {
            if(legacy) {
                val id=UUID.randomUUID().toString()
                legacyId=id
                val folder=File(parent,id).apply { mkdirs() }
                GeminiStoryFiles.write(File(parent,"pending.json"),JSONObject().put("id",id))
                // A pre-counter checkpoint is present; no historical HTTP count can be reconstructed.
                GeminiStoryFiles.write(File(folder,"short-"+CreativeMode.digest("legacy-fixture")+".json"),JSONObject().put("write_calls",1))
            }
            ins.runOnMainSync {
                if(legacy) {
                    assertTrue(activity.resources.configuration.screenWidthDp<=360)
                    assertTrue(activity.resources.configuration.fontScale>=1.2f)
                }
                val task=StudioActivity::class.java.getDeclaredMethod("creativeTask",String::class.java,kotlin.jvm.functions.Function2::class.java,kotlin.jvm.functions.Function1::class.java)
                task.isAccessible=true
                val work:(CreativeDirector,String)->JSONObject={ _,id ->
                    if(legacy) check(id==legacyId) { "Legacy job must resume with its original ID" }
                    entered.countDown()
                    check(release.await(30,TimeUnit.SECONDS))
                    JSONObject()
                }
                val success:(JSONObject)->Boolean={ completed.set(true); true }
                task.invoke(activity,identity,work,success)
            }
            assertTrue("Worker entered",entered.await(10,TimeUnit.SECONDS))
            val automation=ins.uiAutomation
            val info=automation.serviceInfo
            info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo=info
            val deadline=android.os.SystemClock.uptimeMillis()+10000L
            var found=false
            while(android.os.SystemClock.uptimeMillis()<deadline && !found) {
                val roots=(listOfNotNull(automation.rootInActiveWindow)+automation.windows.filter { it.type==AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root })
                for(root in roots) {
                    val percent=root.findAccessibilityNodeInfosByText("ความคืบหน้า 0%").firstOrNull { it.isVisibleToUser }
                    val pause=root.findAccessibilityNodeInfosByText("พักงาน").firstOrNull { it.isVisibleToUser && it.isClickable }
                    val metrics=root.findAccessibilityNodeInfosByText("HTTP POST").firstOrNull { it.isVisibleToUser &&
                        (if(legacy) it.text?.toString()?.contains("HTTP POST 0 (ไม่รวมประวัติก่อนเริ่มนับ)")==true
                        else it.text?.toString()?.contains("HTTP POST 0")==true) }
                    if(percent!=null && pause!=null && metrics!=null) {
                        val bounds=android.graphics.Rect()
                        percent.getBoundsInScreen(bounds)
                        assertTrue(bounds.width()>0 && bounds.height()>0)
                        val metricsBounds=android.graphics.Rect()
                        metrics.getBoundsInScreen(metricsBounds)
                        assertTrue(metricsBounds.width()>0 && metricsBounds.height()>0)
                        assertTrue(pause.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                        found=true
                        break
                    }
                }
                if(!found) android.os.SystemClock.sleep(150)
            }
            assertTrue("Current job progress and pause visible",found)
            ins.waitForIdleSync()
            release.countDown()
            waitForWorker()
            assertFalse("Paused worker stopped",busy())
            assertFalse("Pause must not deliver a completed result",completed.get())
            val job=CreativeJobIndex(File(context.noBackupFilesDir,"creative")).rows().single { it.optString("identity")==identity }
            assertEquals("paused",job.getString("state"))
            assertEquals(0L,job.getLong("posts"))
            assertEquals(legacy,job.getBoolean("incomplete"))
            val pending=GeminiStoryFiles.read(File(parent,"pending.json"))
            assertEquals(pending.getString("id"),job.getString("jobId"))
            if(legacy) assertEquals(legacyId,pending.getString("id"))
            else assertNotNull(UUID.fromString(pending.getString("id")))
        } finally {
            release.countDown()
            waitForWorker()
            ins.runOnMainSync { activity.finish() }
            parent.deleteRecursively()
            File(context.noBackupFilesDir,"creative/status-v2/"+CreativeMode.digest(identity)+".json").delete()
        }
    }
}
