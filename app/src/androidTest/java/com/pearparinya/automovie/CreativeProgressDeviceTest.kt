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
    @Test fun apiOnlyProgressDialogShowsCurrentJobAndPause() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val activity=ins.startActivitySync(Intent(context,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        val release=CountDownLatch(1)
        val entered=CountDownLatch(1)
        val identity="short/progress-test/"+UUID.randomUUID()
        val parent=File(context.noBackupFilesDir,"creative/"+CreativeMode.digest(identity))
        try {
            ins.runOnMainSync {
                val task=StudioActivity::class.java.getDeclaredMethod("creativeTask",String::class.java,kotlin.jvm.functions.Function2::class.java,kotlin.jvm.functions.Function1::class.java)
                task.isAccessible=true
                val work:(CreativeDirector,String)->JSONObject={ _,_ ->
                    entered.countDown()
                    check(release.await(30,TimeUnit.SECONDS))
                    JSONObject()
                }
                val success:(JSONObject)->Unit={}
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
                    if(percent!=null && pause!=null) {
                        val bounds=android.graphics.Rect()
                        percent.getBoundsInScreen(bounds)
                        assertTrue(bounds.width()>0 && bounds.height()>0)
                        assertTrue(pause.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                        found=true
                        break
                    }
                }
                if(!found) android.os.SystemClock.sleep(150)
            }
            assertTrue("Current job progress and pause visible",found)
        } finally {
            release.countDown()
            ins.waitForIdleSync()
            ins.runOnMainSync { activity.finish() }
            parent.deleteRecursively()
        }
    }
}
