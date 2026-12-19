package com.pearparinya.automovie

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

/** Real editor dialog with a synthetic saved clip, no live model or media output claim. */
class ShortPublicMetadataDeviceTest {
    @Test fun editSavedPublicationWithoutApiOrChangingSource() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val id=UUID.randomUUID().toString()
        val folder=File(ctx.filesDir,"social_short_v1/$id").apply { mkdirs() }
        val master=File(folder,"MASTER.png").apply { writeBytes(byteArrayOf(1,2,3)) }
        val draft=JSONObject().put("id",id).put("title","เปียกับไก่ชิงชาม")
            .put("caption","คลิปเดิม #นายเปีย").put("seconds",8).put("engine",CreativeMode.API)
            .put("referenceFile",master.name).put("referenceSha256",MasterLibrary.digest(master.readBytes()))
            .put("scenes",JSONArray().put(JSONObject().put("action","chicken takes bowl")))
        val draftFile=File(folder,"draft.json")
        GeminiStoryFiles.write(draftFile,draft)
        val original=draftFile.readBytes()
        val posts=StoryHttpAttempts.total()
        val activity=ins.startActivitySync(Intent(ctx,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        try {
            ins.runOnMainSync {
                val method=StudioActivity::class.java.getDeclaredMethod("editShortPublicMetadata",JSONObject::class.java)
                method.isAccessible=true
                method.invoke(activity,draft)
            }
            val automation=ins.uiAutomation
            val info=automation.serviceInfo
            info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            automation.serviceInfo=info
            fun action(label:String,perform:(AccessibilityNodeInfo)->Boolean):Boolean {
                val deadline=SystemClock.uptimeMillis()+10000
                while(SystemClock.uptimeMillis()<deadline) {
                    val roots=listOfNotNull(automation.rootInActiveWindow)+automation.windows.mapNotNull { it.root }
                    for(root in roots) for(node in root.findAccessibilityNodeInfosByText(label)) {
                        if(node.isVisibleToUser && perform(node)) return true
                    }
                    SystemClock.sleep(100)
                }
                return false
            }
            fun replace(old:String,new:String)=action(old) { node ->
                node.isEditable && node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,new)
                })
            }
            assertTrue("Title field",replace("เปียกับไก่ชิงชาม","ยังไม่ทันได้กินเลย"))
            assertTrue("Caption field",replace("คลิปเดิม #นายเปีย","มื้อเที่ยงอลเวง #ตลก"))
            // Close only an actually visible keyboard, never cancel the editor itself.
            if(automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                ins.waitForIdleSync()
            }
            fun clickSave():Boolean {
                val deadline=SystemClock.uptimeMillis()+10000
                while(SystemClock.uptimeMillis()<deadline) {
                    val roots=listOfNotNull(automation.rootInActiveWindow)+automation.windows.mapNotNull { it.root }
                    for(root in roots) {
                        val candidates=root.findAccessibilityNodeInfosByViewId("android:id/button1")+
                            root.findAccessibilityNodeInfosByText("บันทึกข้อมูลเผยแพร่")
                        for(node in candidates) {
                            if(!node.isVisibleToUser || !node.isEnabled || !node.isClickable) continue
                            if(node.contentDescription?.toString()!="บันทึกข้อมูลเผยแพร่") continue
                            val bounds=android.graphics.Rect()
                            node.getBoundsInScreen(bounds)
                            if(bounds.width()>0 && bounds.height()>0 &&
                                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                        }
                    }
                    SystemClock.sleep(100)
                }
                return false
            }
            assertTrue("Visible publication Save button",clickSave())
            ins.waitForIdleSync()
            val saved=ShortPublicMetadata.read(folder,draft)
            assertTrue(saved.edited)
            assertEquals("ยังไม่ทันได้กินเลย",saved.title)
            assertEquals("มื้อเที่ยงอลเวง #ตลก",saved.caption)
            assertArrayEquals(original,draftFile.readBytes())
            assertArrayEquals(byteArrayOf(1,2,3),master.readBytes())
            assertEquals(posts,StoryHttpAttempts.total())
            assertTrue("Updated title visible",action("ยังไม่ทันได้กินเลย") { true })
        } finally {
            ins.runOnMainSync { activity.finish() }
            folder.deleteRecursively()
        }
    }
}
