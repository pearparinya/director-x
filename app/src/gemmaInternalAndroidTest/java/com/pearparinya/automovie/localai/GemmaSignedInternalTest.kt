package com.pearparinya.automovie.localai

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pearparinya.automovie.ApiTestCenterActivity
import com.pearparinya.automovie.AiStatusMonitor
import com.pearparinya.automovie.AiStatusLedger
import com.pearparinya.automovie.CreativeMode
import com.pearparinya.automovie.GeminiStoryEngine
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

/** Runs against the actual non-debuggable original-key signed internal APK.
 * The disposable runner provides a verified model via a shell file descriptor;
 * the same streaming import implementation is used by the document picker.
 */
@RunWith(AndroidJUnit4::class)
class GemmaSignedInternalTest {
    @Test fun signedCandidateImportsAndRunsRealOfflineShadowWithoutChangingStory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals("com.pearparinya.automovie", context.packageName)
        val args = InstrumentationRegistry.getArguments()
        assertEquals(requireNotNull(args.getString("expectedBuild")).toLong(), info.longVersionCode)
        assertEquals(requireNotNull(args.getString("expectedVersion")), info.versionName)
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)
        assertTrue(GemmaRuntimeFactory.available)
        val store = GemmaModelStore(context.noBackupFilesDir)
        val spec = JSONObject().put(CreativeMode.KEY, CreativeMode.HYBRID).put("intelligent_hybrid", true)
        assertFalse("Fresh internal upgrade must not enable Gemma", store.enabled())
        assertNull(GemmaStoryShadow.forStory(context.noBackupFilesDir, spec))
        assertFalse("Fresh upgrade must not silently install a model", store.hasModel())
        fun contains(view: View, value: String): Boolean {
            if (view is TextView && view.text.toString() == value) return true
            if (view is ViewGroup) for (i in 0 until view.childCount)
                if (contains(view.getChildAt(i), value)) return true
            return false
        }
        fun assertPanel(expectedState: String) {
            ActivityScenario.launch(ApiTestCenterActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val root = activity.window.decorView
                    assertTrue(contains(root, "Gemma Local AI — Internal Shadow"))
                    val monitorPanel = root.findViewWithTag<TextView>("director_ai_status")
                    assertNotNull("Real-time monitor panel must be attached", monitorPanel)
                    assertTrue(requireNotNull(monitorPanel).text.toString().startsWith("MASTER AI DIRECTOR • สถานะจริง"))
                    assertTrue(contains(root, expectedState))
                    assertTrue(contains(root, "นำเข้าโมเดล .litertlm"))
                    assertTrue(contains(root, "ดาวน์โหลด Gemma 4 E2B"))
                }
            }
        }
        assertPanel("ยังไม่พบโมเดล • ปิดอยู่")
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.ACCESS_NETWORK_STATE)
        try {
            val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            fun assertOffline() {
                assertFalse("Internet-capable network remains",
                    connectivity.allNetworks.any { connectivity.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true })
            }
            assertOffline()
            val source = instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/director-x-gemma.litertlm")
            var lastBytes = 0L
            var sawCopy = false
            var sawVerify = false
            val bytes = ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
                store.importModel(input, progress = { event ->
                    assertTrue(event.bytes >= lastBytes)
                    lastBytes = event.bytes
                    if (event.phase == GemmaModelStore.Phase.COPYING && event.bytes > 0) sawCopy = true
                    if (event.phase == GemmaModelStore.Phase.VERIFYING) sawVerify = true
                })
            }
            assertTrue(bytes > 0)
            assertEquals(GemmaModelStore.MODEL_BYTES, bytes)
            assertEquals(bytes, lastBytes)
            assertTrue(sawCopy && sawVerify)
            assertEquals(GemmaStoryShadow.MODEL_SHA256, GemmaModelStore.digest(store.model))
            assertFalse(store.enabled())
            assertNull(GemmaStoryShadow.forStory(context.noBackupFilesDir, spec))
            assertPanel("มีโมเดล • ปิด Shadow")
            // A real Android document stream with bad bytes exercises the same
            // process-wide manager/UI as the owner-selected file import.
            val wrong = File(context.cacheDir, "wrong-gemma-model.litertlm").apply { writeText("wrong") }
            try {
                assertTrue(GemmaTransferManager.startImport(context, Uri.fromFile(wrong)))
                val deadline = SystemClock.elapsedRealtime() + 15000
                while (GemmaTransferManager.snapshot(context).busy && SystemClock.elapsedRealtime() < deadline)
                    SystemClock.sleep(50)
                val failed = GemmaTransferManager.snapshot(context)
                assertFalse(failed.busy)
                assertEquals(GemmaModelStore.ImportError.SIZE, failed.error)
                assertEquals(bytes, store.model.length())
                ActivityScenario.launch(ApiTestCenterActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        assertTrue(contains(activity.window.decorView, failed.message))
                        assertTrue(contains(activity.window.decorView, "มีโมเดล • ปิด Shadow"))
                    }
                }
                Log.i("DirectorXGemmaInternal", "TRANSFER PASS measuredBytes=$lastBytes sizeMismatch=true priorModelPreserved=true reopenStatus=true")
            } finally { wrong.delete() }
            assertTrue(runCatching { store.importModel(ByteArrayInputStream("corrupt".toByteArray())) }.isFailure)
            assertEquals(bytes, store.model.length())
            assertFalse(store.enabled())
            store.enable()
            assertTrue(store.enabled())
            assertPanel("มีโมเดล • เปิด Shadow")
            assertNull(GemmaStoryShadow.forStory(context.noBackupFilesDir,
                JSONObject(spec.toString()).put(CreativeMode.KEY, CreativeMode.API)))
            assertNull(GemmaStoryShadow.forStory(context.noBackupFilesDir,
                JSONObject(spec.toString()).put("kotlin_story", true)))
            for ((index, fields) in listOf(
                listOf("สวน", "เดินเล่น", "ตลาด", "เลือกผัก"),
                listOf("ริมคลอง", "เดินเล่น", "ร้านกาแฟ", "อ่านหนังสือ")
            ).withIndex()) {
                fun row(n: Int, location: String, action: String) =
                    JSONObject().put("scene", n).put("location", location).put("action", action)
                val fixture = JSONObject().put("scenes", JSONArray()
                    .put(row(1, fields[0], fields[1])).put(row(2, fields[2], fields[3])))
                val directory = File(context.cacheDir, "gemma-signed-${UUID.randomUUID()}")
                check(directory.mkdirs())
                try {
                    var writerCalls = 0
                    var shadowCalls = 0
                    var evidence: GemmaStoryShadow.Evidence? = null
                    val engine = GeminiStoryEngine(directory, { _, _ -> writerCalls++; JSONObject(fixture.toString()) })
                    engine.localAiShadow = requireNotNull(GemmaStoryShadow.forStory(context.noBackupFilesDir, spec))
                    engine.onLocalAiShadow = { shadowCalls++; evidence = it }
                    val validate: (JSONObject) -> Unit = { assertEquals(fixture.toString(), it.toString()) }
                    val apiBefore = AiStatusMonitor.snapshot().total
                    val story = engine.cached("EP01_01.json", "fixture", JSONObject(), validate = validate)
                    val snapshot = File(directory, "EP01_01.json").readBytes()
                    val actual = requireNotNull(evidence)
                    val monitor = AiStatusMonitor.snapshot()
                    assertEquals(apiBefore, monitor.total)
                    assertEquals(AiStatusLedger.Outcome.MATCH, monitor.quality?.outcome)
                    assertEquals("Gemma 4 E2B • Shadow", monitor.quality?.brain)
                    assertTrue(monitor.active.isEmpty())
                    assertEquals(GemmaStoryShadow.Verdict.MATCH, actual.verdict)
                    assertEquals("stop", actual.finishReason)
                    assertEquals(fixture.toString(), story.toString())
                    engine.cached("EP01_01.json", "fixture", JSONObject(), validate = validate)
                    assertEquals(1, writerCalls)
                    assertEquals(1, shadowCalls)
                    assertArrayEquals(snapshot, File(directory, "EP01_01.json").readBytes())
                    assertOffline()
                    Log.i("DirectorXGemmaInternal", "case=${index+1} verdict=${actual.verdict} output=${actual.response} elapsedMs=${actual.elapsedMs} fixtureWriterCalls=1 shadowCalls=1 checkpointUnchanged=true")
                } finally { directory.deleteRecursively() }
            }
            store.disable()
            assertFalse(store.enabled())
            assertEquals(bytes, store.model.length())
            assertNull(GemmaStoryShadow.forStory(context.noBackupFilesDir, spec))
            assertPanel("มีโมเดล • ปิด Shadow")
            assertOffline()
            Log.i("DirectorXGemmaInternal", "PASS nonDebuggable=true sha256=${GemmaStoryShadow.MODEL_SHA256} modelBytes=$bytes offline=true cases=2 externalApiCalls=0 productionApproved=false")
        } finally {
            store.disable()
            // The model is owned by this disposable CI emulator; no project files are removed.
            store.model.delete()
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }
}
