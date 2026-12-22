package com.pearparinya.automovie

import android.content.Intent
import android.content.ClipboardManager
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class SocialSeoUiTest {
    private val ins=InstrumentationRegistry.getInstrumentation()
    private val ctx=ins.targetContext
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun main(block:()->Unit) { ins.runOnMainSync { block() }; ins.waitForIdleSync() }
    @Test fun persistentDraftAcrossProcessAndReinstall() {
        val args=InstrumentationRegistry.getArguments()
        val phase=args.getString("social_phase") ?: return
        val id=checkNotNull(args.getString("fixture"))
        val prefs=ctx.getSharedPreferences("studio",0)
        val store=ctx.getSharedPreferences("social_post_drafts",0)
        val folder=java.io.File(ctx.filesDir,"studio/"+id)
        val story=JSONObject().put("title","SEO persistence").put("episodes",JSONArray()
            .put(JSONObject().put("ep",1).put("title","ตอนหนึ่ง").put("scenes",JSONArray())))
        val file=java.io.File(folder,"story.json")
        if(phase=="seed") {
            folder.mkdirs()
            file.writeText(story.toString())
            assertTrue(prefs.edit().putString("social_original_"+id,prefs.getString("project","draft")).putString("project",id).commit())
        }
        assertEquals(story.toString(),file.readText())
        val activity=ins.startActivitySync(Intent(ctx,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
        var dialog:AlertDialog?=null
        try {
            main {
                val method=StudioActivity::class.java.getDeclaredMethod("postDetails",JSONObject::class.java)
                method.isAccessible=true
                dialog=method.invoke(activity,story) as AlertDialog
                val edit=views(dialog!!.window!!.decorView).filterIsInstance<EditText>().single()
                if(phase=="seed") edit.setText("ข้อความคงอยู่ "+id)
                else assertEquals("ข้อความคงอยู่ "+id,edit.text.toString())
            }
            assertEquals(story.toString(),file.readText())
        } finally {
            main { dialog?.dismiss(); activity.finish() }
            if(phase=="verify") {
                val cleanup=store.edit()
                store.all.keys.filter { it.contains(id) }.forEach { cleanup.remove(it) }
                assertTrue(cleanup.commit())
                assertTrue(prefs.edit().putString("project",prefs.getString("social_original_"+id,"draft")).remove("social_original_"+id).commit())
                folder.deleteRecursively()
            }
        }
    }
    @Test fun editorCopyNavigationAndDraftIsolation() {
        val prefs=ctx.getSharedPreferences("studio",0)
        val original=prefs.getString("project","draft")
        val id=UUID.randomUUID().toString()
        val other=UUID.randomUUID().toString()
        val drafts=ctx.getSharedPreferences("social_post_drafts",0)
        val story=JSONObject().put("title","ทดสอบ SEO").put("episodes",JSONArray()
            .put(JSONObject().put("ep",1).put("title","ตอนหนึ่ง").put("scenes",JSONArray()))
            .put(JSONObject().put("ep",2).put("title","ตอนสอง").put("scenes",JSONArray())))
        val snapshot=story.toString()
        val storyFile=java.io.File(ctx.filesDir,"studio/"+id+"/story.json")
        storyFile.parentFile!!.mkdirs()
        storyFile.writeText(snapshot)
        val originalBytes=storyFile.readBytes()
        var activity:StudioActivity?=null
        var dialog:AlertDialog?=null
        fun launch(project:String) {
            prefs.edit().putString("project",project).commit()
            activity=ins.startActivitySync(Intent(ctx,StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudioActivity
            ins.waitForIdleSync()
        }
        fun open(s:JSONObject=story) {
            main {
                val method=StudioActivity::class.java.getDeclaredMethod("postDetails",JSONObject::class.java)
                method.isAccessible=true
                dialog=method.invoke(activity,s) as AlertDialog
            }
        }
        fun button(label:String):Button {
            val active=checkNotNull(dialog)
            val buttons=views(active.window!!.decorView).filterIsInstance<Button>()
            val found=if(label=="ย้อนกลับ") active.getButton(AlertDialog.BUTTON_NEGATIVE)
                else buttons.firstOrNull { it.text.toString()==label }
            return found ?: throw AssertionError("Missing button '$label'; available: "+buttons.joinToString { it.text.toString() })
        }
        fun edit()=views(dialog!!.window!!.decorView).filterIsInstance<EditText>().single()
        fun click(label:String) { main { assertTrue(button(label).isEnabled); button(label).performClick() } }
        fun set(value:String) { main { edit().setText(value) } }
        fun expect(value:String) { main { assertEquals(value,edit().text.toString()) } }
        fun close() { main { dialog?.dismiss(); dialog=null } }
        fun finish() { main { activity?.finish(); activity=null } }
        try {
            launch(id); open()
            main {
                assertFalse(button("ก่อนหน้า").isEnabled)
                val tabs=listOf("Facebook","TikTok","YouTube","Instagram").map { button(it) }
                assertTrue(tabs.all { it.background is android.graphics.drawable.GradientDrawable })
                assertTrue(tabs.first().isSelected)
                assertTrue(edit().background is android.graphics.drawable.GradientDrawable)
                val labels=views(dialog!!.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
                assertTrue(labels.contains("EP.1/2"))
                assertTrue(labels.contains("ชื่อตอน : ตอนหนึ่ง"))
            }
            val fields=listOf("Facebook" to "FACEBOOK POST","TikTok" to "TIKTOK CAPTION","YouTube" to "SEO TITLE","Description" to "DESCRIPTION","Tags" to "SEO TAGS","Instagram" to "INSTAGRAM CAPTION")
            for((tab,field) in fields) {
                click(tab); val value="ข้อความทดสอบ "+field; set(value)
                // Android restricts clipboard access to the focused window.
                val deadline=android.os.SystemClock.uptimeMillis()+10000L
                var focused=false
                while (!focused && android.os.SystemClock.uptimeMillis()<deadline) {
                    main { focused=dialog!!.window!!.decorView.hasWindowFocus() }
                    if (!focused) android.os.SystemClock.sleep(100)
                }
                assertTrue("SEO dialog must have window focus before COPY",focused)
                click("COPY "+field)
                main {
                    val clipboard=activity!!.getSystemService(ClipboardManager::class.java)
                    assertEquals(value,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                }
            }
            click("ถัดไป")
            main { assertFalse(button("ถัดไป").isEnabled); assertTrue(edit().text.toString().contains("EP.2")) }
            set("ตอนสองแยกข้อมูล")
            click("ก่อนหน้า"); expect("ข้อความทดสอบ INSTAGRAM CAPTION")
            click("Facebook"); expect("ข้อความทดสอบ FACEBOOK POST")
            for ((sample, expected) in listOf("ทดสอบ" to 5, "ภาษาไทย" to 7, "" to 0, "ก".repeat(279) to 279, "ก".repeat(280) to 280, "ก".repeat(1200) to 1200, "ก".repeat(1201) to 1201)) {
                set(sample)
                main {
                    val labels=views(dialog!!.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
                    assertTrue("Expected counter $expected / 1200; visible labels: $labels", labels.contains("$expected / 1200 ตัวอักษร"))
                    val progress=views(dialog!!.window!!.decorView).filterIsInstance<android.widget.ProgressBar>().single()
                    assertEquals(1200,progress.max)
                    assertEquals(expected.coerceAtMost(1200),progress.progress)
                    val color=if(expected>1200) android.graphics.Color.rgb(255,90,90) else if(expected>=280) android.graphics.Color.rgb(80,210,140) else android.graphics.Color.rgb(80,180,255)
                    assertEquals(color,progress.progressTintList!!.defaultColor)
                }
            }
            set("ข้อความทดสอบ FACEBOOK POST")
            click("ถัดไป"); main { assertTrue(button("Facebook").isSelected) }
            click("ก่อนหน้า"); expect("ข้อความทดสอบ FACEBOOK POST")
            // Exercise the actual secondary dialogs through the instrumentation UI.
            fun tapDialogText(value:String) {
                val automation=ins.uiAutomation
                val info=automation.serviceInfo
                info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                automation.serviceInfo=info
                val deadline=android.os.SystemClock.uptimeMillis()+10000L
                while(android.os.SystemClock.uptimeMillis()<deadline) {
                    val roots=(listOfNotNull(automation.rootInActiveWindow)+automation.windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root })
                    for(root in roots) {
                        val nodes=root.findAccessibilityNodeInfosByText(value)
                        for(node in nodes.filter { it.text?.toString()==value && it.isVisibleToUser }) {
                            var target:android.view.accessibility.AccessibilityNodeInfo?=node
                            while(target!=null && !target.isClickable) target=target.parent
                            if(target?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true) {
                                ins.waitForIdleSync()
                                return
                            }
                        }
                    }
                    android.os.SystemClock.sleep(200)
                }
                throw AssertionError("Timed out waiting for clickable dialog choice: "+value)
            }
            click("🔄 สร้างข้อความใหม่")
            tapDialogText("ยกเลิก")
            expect("ข้อความทดสอบ FACEBOOK POST")
            click("🔄 สร้างข้อความใหม่")
            tapDialogText("แทนที่")
            main { assertNotEquals("ข้อความทดสอบ FACEBOOK POST",edit().text.toString()) }
            set("ข้อความทดสอบ FACEBOOK POST")
            click("เลือก EP / รวมทั้งเรื่อง")
            tapDialogText("EP.2 • ตอนสอง")
            main { assertTrue(edit().text.toString().contains("EP.2")); assertTrue(button("Facebook").isSelected) }
            click("เลือก EP / รวมทั้งเรื่อง")
            tapDialogText("ประชาสัมพันธ์รวมทั้งเรื่อง")
            main { assertFalse(edit().text.toString().contains("EP.")); assertFalse(button("ก่อนหน้า").isEnabled); assertFalse(button("ถัดไป").isEnabled) }
            click("เลือก EP / รวมทั้งเรื่อง")
            tapDialogText("EP.1 • ตอนหนึ่ง")
            expect("ข้อความทดสอบ FACEBOOK POST")
            main {
                val back=button("ย้อนกลับ")
                assertTrue("Negative action must be back",back.text.toString().contains("ย้อนกลับ"))
                assertTrue(back.isEnabled)
                assertTrue(back.performClick())
            }
            main { assertFalse("Back must dismiss SEO dialog",dialog!!.isShowing) }; dialog=null
            open(); expect("ข้อความทดสอบ FACEBOOK POST")
            close(); finish()
            launch(id); open(); expect("ข้อความทดสอบ FACEBOOK POST")
            close(); finish()
            launch(other)
            val fresh=JSONObject().put("title","ปริศนาหอจดหมายเหตุ").put("episodes",JSONArray()
                .put(JSONObject().put("ep",1).put("title","หลักฐานใหม่").put("scenes",JSONArray()
                    .put(JSONObject().put("end_state","กวินพบหลักฐานใหม่ในหอจดหมายเหตุ"))
                    .put(JSONObject().put("end_state","กวินตรวจสอบบันทึก"))
                    .put(JSONObject().put("end_state","กวินเปิดเผยความจริง")))))
            open(fresh)
            main {
                assertNotEquals("ข้อความทดสอบ FACEBOOK POST",edit().text.toString())
                assertTrue(edit().text.toString().contains("ปริศนาหอจดหมายเหตุ"))
                assertTrue(edit().text.toString().contains("กวินพบหลักฐานใหม่ในหอจดหมายเหตุ"))
            }
            close()
            open(JSONObject().put("title","เรื่องเก่า"))
            main { assertFalse(button("ก่อนหน้า").isEnabled); assertFalse(button("ถัดไป").isEnabled) }
            close()
            assertEquals(snapshot,story.toString())
            assertArrayEquals(originalBytes,storyFile.readBytes())
        } finally {
            if(dialog!=null) close()
            if(activity!=null) finish()
            prefs.edit().putString("project",original).commit()
            val cleanup=drafts.edit()
            drafts.all.keys.filter { it.contains(id)||it.contains(other) }.forEach { cleanup.remove(it) }
            cleanup.commit()
            java.io.File(ctx.filesDir,"studio/"+id).deleteRecursively()
            java.io.File(ctx.filesDir,"studio/"+other).deleteRecursively()
        }
    }
}
