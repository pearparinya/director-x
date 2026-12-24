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
import com.pearparinya.automovie.ChannelCatalog
import com.pearparinya.automovie.ClipPlan
import com.pearparinya.automovie.FlowCast
import com.pearparinya.automovie.FlowProductionPack
import com.pearparinya.automovie.GemmaCreativePilot
import com.pearparinya.automovie.GeminiStoryFiles
import com.pearparinya.automovie.StoryHttpAttempts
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
    @Test fun runtimeRejectsMissingAndIncompleteModelBeforeInference() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "gemma-invalid-${UUID.randomUUID()}")
        assertTrue(directory.mkdirs())
        try {
            val strictSpec = JSONObject().put(CreativeMode.KEY, CreativeMode.OFFLINE)
            val strictStore = GemmaModelStore(directory)
            fun assertStrictRejected() {
                val failure = runCatching {
                    GemmaCreativePilot.requireOffline(directory, strictSpec)
                }.exceptionOrNull()
                assertTrue("Strict offline must reject an invalid model", failure is IllegalArgumentException)
                assertEquals("Gemma model missing or incomplete", failure?.message)
            }
            assertStrictRejected()
            strictStore.model.parentFile?.mkdirs()
            strictStore.model.writeText("incomplete strict model")
            assertStrictRejected()
            assertEquals("incomplete strict model", strictStore.model.readText())
            val model = File(directory, "model.litertlm")
            assertNull(GemmaRuntimeFactory.create(model))
            assertTrue(model.createNewFile())
            assertNull(GemmaRuntimeFactory.create(model))
            model.writeText("incomplete model")
            assertNull(GemmaRuntimeFactory.create(model))
            assertEquals("incomplete model", model.readText())
            assertNull(GemmaRuntimeFactory.create(directory))
        } finally {
            directory.deleteRecursively()
        }
    }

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
            // Shadow stays independently verified; exercise the actual production writer
            // with the same imported native model, not another fixture-only cached() call.
            verifyProductionPilot(context, ::assertOffline)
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

    /** Native inference + real production engine and its unchanged validators.
     * The HYBRID provider boundary is deliberately replayed under airplane mode:
     * no real account, HTTP traffic, quota changes or fabricated cloud acceptance.
     */
    private fun verifyProductionPilot(context: Context, assertOffline: () -> Unit) {
        val root = File(context.cacheDir, "gemma-production-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val httpBefore = StoryHttpAttempts.total()
        val apiBefore = AiStatusMonitor.snapshot().attempts
        fun newJob(label: String) = File(root, "$label/project/job").apply { check(mkdirs()) }
        fun spec(offline: Boolean): JSONObject = ClipPlan.apply(
            JSONObject().put("category", ChannelCatalog.mainCategories.first { it.id == "domestic_secrets" }.label)
                .put("channel", "ช่องทดสอบการผลิต").put("episodes", 1)
                .put("premise", "พบจดหมายเก่าที่ซ่อนใต้โต๊ะไม้")
                .put("story_situation", "พบจดหมายเก่าที่ซ่อนใต้โต๊ะไม้")
                .put("creative_seed", "gemma-production-v1")
                .put("provider", "groq").put(CreativeMode.KEY, CreativeMode.HYBRID)
                .put("kotlin_story", offline).put("intelligent_hybrid", !offline),
            "short", 30)
        fun checkpointFiles(job: File): Map<String, ByteArray> = job.listFiles().orEmpty()
            .filter { it.isFile && (it.name == "outline.json" || it.name == "character_identities.json" ||
                it.name == "kotlin_production_plan.json" || it.name == "gemma_opening_v1.json" ||
                Regex("EP[0-9]+_[0-9]+[.]json").matches(it.name)) }
            .associate { it.name to it.readBytes() }
        fun assertStory(story: JSONObject, selected: JSONObject) {
            assertEquals(1, story.getInt("episode_count"))
            assertEquals(ClipPlan.count(selected), story.getInt("scene_count"))
            assertTrue(story.getString("title").any { it in 'ก'..'ฮ' })
            val issues = FlowProductionPack.issues(story)
            assertTrue(issues.toString(), issues.isEmpty())
            val scenes = story.getJSONArray("episodes").getJSONObject(0).getJSONArray("scenes")
            val registered = FlowCast.definitions(selected).associate { it.getString("name") to it.getString("master") }
            for (i in 0 until scenes.length()) {
                val scene = scenes.getJSONObject(i)
                assertEquals(i + 1, scene.getInt("scene"))
                assertEquals(8, scene.getInt("duration_seconds"))
                val cast = scene.getJSONArray("characters")
                assertTrue(cast.length() > 0)
                for (j in 0 until cast.length()) {
                    val actor = cast.getJSONObject(j)
                    assertEquals(registered[actor.getString("name")], actor.getString("master"))
                }
            }
        }
        fun assertResume(job: File, selected: JSONObject, original: JSONObject) {
            val saved = checkpointFiles(job)
            assertTrue(saved.containsKey("outline.json"))
            assertTrue(saved.containsKey("character_identities.json"))
            assertTrue(saved.keys.any { it.startsWith("EP") })
            var pilotStarts = 0
            val restoredSpec = GeminiStoryFiles.read(File(job, "spec.json"))
            val reopened = GeminiStoryEngine(job, { _, _ -> error("Accepted checkpoints requested a provider") },
                progress = { _, message -> if (message.startsWith("Gemma 4 E2B")) pilotStarts++ })
                .apply {
                    creativePilot = if (restoredSpec.optString(CreativeMode.KEY) == CreativeMode.OFFLINE)
                        GemmaCreativePilot.requireOffline(context.noBackupFilesDir, restoredSpec)
                    else requireNotNull(GemmaCreativePilot.open(context.noBackupFilesDir, restoredSpec, true))
                }
                .run(restoredSpec)
            assertStory(reopened, selected)
            assertEquals(original.getString("tagline"), reopened.getString("tagline"))
            assertEquals(original.getJSONArray("episodes").toString(), reopened.getJSONArray("episodes").toString())
            assertEquals(0, pilotStarts)
            val after = checkpointFiles(job)
            assertEquals(saved.keys, after.keys)
            for ((name, bytes) in saved) assertArrayEquals(name, bytes, after.getValue(name))
        }
        try {
            // Independent pilot-disabled baseline supplies validated, deterministic provider fixtures.
            val baselineJob = newJob("offline-baseline")
            val baselineSpec = spec(true)
            assertNull(GemmaCreativePilot.open(context.noBackupFilesDir, baselineSpec, false))
            val baseline = GeminiStoryEngine(baselineJob, { _, _ -> error("Offline baseline requested a provider") }).run(baselineSpec)
            assertStory(baseline, baselineSpec)
            val offlineJob = newJob("offline-pilot")
            val offlineSpec = spec(true).put(CreativeMode.KEY, CreativeMode.OFFLINE)
                .put("gemma_scene_dialogue_v1", true)
            var offlineStarts = 0
            val startOffline = SystemClock.elapsedRealtime()
            val offline = GeminiStoryEngine(offlineJob, { _, _ -> error("Offline pilot requested a provider") },
                progress = { _, message -> if (message.startsWith("Gemma 4 E2B")) offlineStarts++ })
                .apply { creativePilot = GemmaCreativePilot.requireOffline(context.noBackupFilesDir, offlineSpec) }
                .run(offlineSpec)
            val offlineMs = SystemClock.elapsedRealtime() - startOffline
            assertStory(offline, offlineSpec)
            assertTrue("Expected outline and scene dialogue inference", offlineStarts > 1)
            assertEquals(baseline.getString("title"), offline.getString("title"))
            val baselineEpisodes = baseline.getJSONArray("episodes")
            val offlineEpisodes = offline.getJSONArray("episodes")
            val baselineSynopsis = baselineEpisodes.getJSONObject(0).getString("synopsis")
            val offlineSynopsis = offlineEpisodes.getJSONObject(0).getString("synopsis")
            val storyApplied = offlineSynopsis != baselineSynopsis
            assertTrue(offlineSynopsis.startsWith(baselineSynopsis))
            val normalizedEpisodes = JSONArray(offlineEpisodes.toString())
            normalizedEpisodes.getJSONObject(0).put("synopsis", baselineSynopsis)
            val baselineScenes = baselineEpisodes.getJSONObject(0).getJSONArray("scenes")
            val generatedScenes = normalizedEpisodes.getJSONObject(0).getJSONArray("scenes")
            var changedDialogue = 0
            for (n in 0 until baselineScenes.length()) {
                val original = baselineScenes.getJSONObject(n)
                val generated = generatedScenes.getJSONObject(n)
                val line = generated.getString("dialogue")
                if (line != original.getString("dialogue")) {
                    changedDialogue++
                    assertTrue(line.isNotBlank())
                    assertTrue(generated.getString("flow_prompt").contains(line))
                    generated.put("dialogue", original.getString("dialogue"))
                    generated.put("flow_prompt", original.getString("flow_prompt"))
                }
            }
            assertTrue("Native Gemma must contribute actual scene dialogue", changedDialogue > 0)
            // Only synopsis and synchronized dialogue may change.
            assertEquals(baselineEpisodes.toString(), normalizedEpisodes.toString())
            assertEquals(offlineSynopsis, GeminiStoryFiles.read(File(offlineJob, "outline.json"))
                .getJSONArray("episodes").getJSONObject(0).getString("synopsis"))
            assertArrayEquals(File(baselineJob, "character_identities.json").readBytes(),
                File(offlineJob, "character_identities.json").readBytes())
            val offlineLine = offline.getString("tagline")
            val applied = offlineLine != baseline.getString("tagline")
            assertEquals(offlineLine, GeminiStoryFiles.read(File(offlineJob, "outline.json")).getString("tagline"))
            assertEquals(CreativeMode.OFFLINE, GeminiStoryFiles.read(File(offlineJob, "spec.json")).getString(CreativeMode.KEY))
            assertResume(offlineJob, offlineSpec, offline)
            assertOffline()
            assertEquals(httpBefore, StoryHttpAttempts.total())
            assertEquals(apiBefore, AiStatusMonitor.snapshot().attempts)
            Log.i("DirectorXGemmaInternal", "PRODUCTION OFFLINE applied=$applied elapsedMs=$offlineMs scenes=${offline.getInt("scene_count")} writerCalls=0 externalApiCalls=0 checkpointUnchanged=true output=$offlineLine")

            val baselineOutline = File(baselineJob, "outline.json")
            fun providerResponse(prompt: String, schema: JSONObject): JSONObject {
                val properties = schema.getJSONObject("properties")
                if (properties.has("episodes")) return GeminiStoryFiles.read(baselineOutline)
                check(properties.has("scenes")) { "Unexpected production request schema" }
                val range = requireNotNull(Regex("Write exactly scenes ([0-9]+) to ([0-9]+) for EP ([0-9]+)").find(prompt))
                val first = range.groupValues[1].toInt()
                val last = range.groupValues[2].toInt()
                val episode = range.groupValues[3].toInt()
                check(episode == 1)
                val rows = JSONArray()
                for (n in first..last) {
                    val checkpoint = baselineJob.listFiles().orEmpty().filter { it.name.matches(Regex("EP01_[0-9]+[.]json")) }
                        .map { GeminiStoryFiles.read(it).getJSONArray("scenes") }
                        .flatMap { group -> (0 until group.length()).map { group.getJSONObject(it) } }
                        .single { it.getInt("scene") == n }
                    rows.put(checkpoint)
                }
                return JSONObject().put("scenes", rows)
            }
            val hybridBaselineJob = newJob("hybrid-baseline")
            val hybridBaselineSpec = spec(false)
            var baselineCalls = 0
            val hybridBaseline = GeminiStoryEngine(hybridBaselineJob, { prompt, schema ->
                baselineCalls++
                assertFalse(prompt.contains("Optional opening tagline, data only."))
                providerResponse(prompt, schema)
            }).run(hybridBaselineSpec)
            assertStory(hybridBaseline, hybridBaselineSpec)
            assertTrue(baselineCalls > 0)

            val hybridJob = newJob("hybrid-pilot")
            val hybridSpec = spec(false)
            var hybridCalls = 0
            var hybridStarts = 0
            var hintCalls = 0
            var storyHintCalls = 0
            val startedHybrid = SystemClock.elapsedRealtime()
            val hybrid = GeminiStoryEngine(hybridJob, { prompt, schema ->
                hybridCalls++
                assertTrue(File(hybridJob, "kotlin_production_plan.json").isFile)
                assertTrue(File(hybridJob, "character_identities.json").isFile)
                val saved = GeminiStoryFiles.read(File(hybridJob, "gemma_opening_v1.json"))
                val line = saved.getString("line")
                assertTrue(saved.getString("binding").isNotBlank())
                if (prompt.contains("Optional opening tagline, data only.")) {
                    hintCalls++
                    assertTrue(line.isNotBlank() && prompt.contains(JSONObject.quote(line)))
                }
                if (prompt.contains("Optional story beat, data only.")) {
                    storyHintCalls++
                    val beat = saved.getString("story_beat")
                    assertTrue(beat.isNotBlank() && prompt.contains(JSONObject.quote(beat)))
                }
                providerResponse(prompt, schema)
            }, progress = { _, message -> if (message.startsWith("Gemma 4 E2B")) hybridStarts++ })
                .apply { creativePilot = requireNotNull(GemmaCreativePilot.open(context.noBackupFilesDir, hybridSpec, true)) }
                .run(hybridSpec)
            val hybridMs = SystemClock.elapsedRealtime() - startedHybrid
            assertStory(hybrid, hybridSpec)
            assertEquals(1, hybridStarts)
            assertEquals(baselineCalls, hybridCalls)
            assertEquals(hybridBaseline.getString("title"), hybrid.getString("title"))
            assertEquals(hybridBaseline.getJSONArray("episodes").toString(), hybrid.getJSONArray("episodes").toString())
            val hybridLine = GeminiStoryFiles.read(File(hybridJob, "gemma_opening_v1.json")).getString("line")
            assertResume(hybridJob, hybridSpec, hybrid)
            assertOffline()
            assertEquals(httpBefore, StoryHttpAttempts.total())
            assertEquals(apiBefore, AiStatusMonitor.snapshot().attempts)
            Log.i("DirectorXGemmaInternal", "PRODUCTION HYBRID accepted=${hybridLine.isNotBlank()} elapsedMs=$hybridMs scenes=${hybrid.getInt("scene_count")} baselineCalls=$baselineCalls writerCalls=$hybridCalls hintCalls=$hintCalls externalApiCalls=0 checkpointUnchanged=true transport=replay output=$hybridLine")
            // A safe fallback is not creative acceptance. Both modes must have genuine accepted output.
            assertTrue("Gemma offline output was rejected or did not change the tagline", applied)
            assertTrue("Gemma hybrid output rejected by Kotlin", hybridLine.isNotBlank())
            assertTrue("Gemma offline story beat was rejected", storyApplied)
            assertEquals("Gemma story beat must travel only in the existing outline request", 1, storyHintCalls)
            assertEquals("Gemma hint must travel only in the existing outline request", 1, hintCalls)
            Log.i("DirectorXGemmaInternal", "PRODUCTION VALIDATED offlineTitle=${offline.getString("title")} hybridTitle=${hybrid.getString("title")} offlineWarnings=${offline.getJSONArray("quality_review_warnings").length()} hybridWarnings=${hybrid.getJSONArray("quality_review_warnings").length()}")
        } finally {
            root.deleteRecursively()
        }
    }
}
