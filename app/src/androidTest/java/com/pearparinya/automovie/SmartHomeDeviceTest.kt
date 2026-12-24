package com.pearparinya.automovie

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

/** Real layout and real navigation; no external request is launched. */
class SmartHomeDeviceTest {
    @Test fun simplifiedHomeNavigatesToExistingDetailsAtDefaultAndCompactLargeFont() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val automation=ins.uiAutomation
        fun shell(command:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        val oldSize=Regex("Override size: (\\d+x\\d+)").find(shell("wm size"))?.groupValues?.get(1)
        val oldScale=shell("settings get system font_scale")
        val density=ins.targetContext.resources.displayMetrics.density
        try {
            verifyHome()
            shell("wm size ${(320*density).toInt()}x${(720*density).toInt()}")
            shell("settings put system font_scale 1.3")
            android.os.SystemClock.sleep(1500)
            verifyHome()
        } finally {
            shell(if(oldSize==null) "wm size reset" else "wm size $oldSize")
            shell(if(oldScale=="null") "settings delete system font_scale" else "settings put system font_scale $oldScale")
            android.os.SystemClock.sleep(1500)
        }
    }

    private fun verifyHome() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val before=StoryHttpAttempts.total()
        fun texts(v:View):List<TextView> =
            (if(v is TextView) listOf(v) else emptyList()) +
                (if(v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList())
        fun waitVisible(label:String):Boolean {
            val deadline=android.os.SystemClock.uptimeMillis()+10000
            while(android.os.SystemClock.uptimeMillis()<deadline) {
                val root=ins.uiAutomation.rootInActiveWindow
                if(root?.findAccessibilityNodeInfosByText(label)?.any { it.isVisibleToUser }==true) return true
                android.os.SystemClock.sleep(100)
            }
            return false
        }
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val decor=activity.window.decorView
                val home=requireNotNull(decor.findViewWithTag<LinearLayout>("director_home_content"))
                val summary=requireNotNull(home.findViewWithTag<TextView>("director_home_ai_summary"))
                val banner=requireNotNull(home.findViewWithTag<View>("director_home_banner"))
                val grid=requireNotNull(home.findViewWithTag<LinearLayout>("director_home_actions"))
                assertTrue(summary.isShown && summary.isClickable)
                assertEquals(1,texts(home).count { it.text.toString().startsWith("MASTER AI DIRECTOR") })
                val homeText=texts(home).filter { it.isShown }.joinToString("\n"){it.text.toString()}
                for(old in listOf("Version ","Build ","พัฒนาโดย","ไม่พบรุ่นใหม่","คำขอ API ที่ตรวจนับได้","ศูนย์บัญชาการ AI","สั่งงาน AI","รายละเอียดโปรเจกต์")) {
                    assertFalse("Home must not show $old",homeText.contains(old))
                }
                assertTrue(homeText.contains("เริ่มสร้างสรรค์"))
                assertTrue(banner.height<=110*activity.resources.displayMetrics.density)
                assertEquals(2,grid.childCount)
                assertEquals(2,(grid.getChildAt(0) as LinearLayout).childCount)
                assertEquals(2,(grid.getChildAt(1) as LinearLayout).childCount)
                assertTrue(grid.right<=home.width-home.paddingRight)
                assertTrue(summary.performClick())
            }
            assertTrue("Existing diagnostics center opened",waitVisible("ศูนย์ตรวจสอบ AI และระบบ"))
            assertTrue("Detailed request counts remain visible",waitVisible("คำขอ API ที่ตรวจนับได้ในโปรเซสนี้"))
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ins.waitForIdleSync()
            scenario.onActivity { activity ->
                val decor=activity.window.decorView
                val project=requireNotNull(decor.findViewWithTag<View>("director_home_project"))
                val details=requireNotNull(decor.findViewWithTag<View>("director_project_details_toggle"))
                val recovery=requireNotNull(decor.findViewWithTag<View>("director_home_recovery"))
                assertFalse(project.isShown)
                assertFalse(recovery.isShown)
                assertTrue(requireNotNull(decor.findViewWithTag<View>("director_nav_1")).performClick())
                assertTrue(project.isShown && details.isShown)
                assertTrue(details.performClick())
                assertTrue(requireNotNull(decor.findViewWithTag<View>("director_project_details")).isShown)
                assertTrue(requireNotNull(decor.findViewWithTag<View>("director_nav_3")).performClick())
                assertTrue(recovery.isShown && recovery.isClickable)
                assertFalse(project.isShown)
            }
            assertEquals("Browsing and moving tabs must not call story APIs",before,StoryHttpAttempts.total())
        }
    }

    @Test fun compactSummaryShowsOnlyMeasuredActiveBrain() {
        val ledger=AiStatusLedger()
        val idle=AiStatusPanel.summaryText(ledger.snapshot(),"AI API ONLY")
        assertTrue(idle.contains("รอรับคำสั่ง"))
        assertFalse(idle.contains("Gemma"))
        val done=ledger.beginDetached("Gemma 4 E2B • Shadow",AiStatusLedger.Work.STORY,AiStatusLedger.Stage.INFERENCE)
        val active=AiStatusPanel.summaryText(ledger.snapshot(),"AI API ONLY")
        assertTrue(active.contains("Gemma 4 E2B • Shadow"))
        assertTrue(active.contains("วิเคราะห์ในเครื่อง"))
        assertFalse(active.contains("คำขอ API"))
        done(AiStatusLedger.Outcome.MATCH)
        assertTrue(AiStatusPanel.summaryText(ledger.snapshot(),"AI API ONLY").contains("รอรับคำสั่ง"))
        assertEquals(0L,ledger.snapshot().total)
    }
}
