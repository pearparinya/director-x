package com.pearparinya.automovie.localai

import android.Manifest
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class LiteRtOfflineProbeTest {
    @Test
    fun generatesRealTextFromLocalModelWithoutNetwork() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val expected = requireNotNull(InstrumentationRegistry.getArguments().getString("modelSha256")) {
            "No model SHA-256 specified; cannot accept runtime evidence"
        }.lowercase()
        assertTrue("Invalid expected SHA-256", expected.matches(Regex("[a-f0-9]{64}")))
        val file = File(context.noBackupFilesDir, "litert-probe/model.litertlm")
        assertTrue("Local model is missing", file.isFile && file.length() > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals("Model bytes differ", expected, actual)
        val inputFormat = if (actual == "0f01cc004b8eb62b92ba6be85ed05a248ba0d2f78af94c4949b313eccfb4c157") {
            assertEquals(
                "<|im_start|>system\nYou are a helpful assistant.<|im_end|>\n" +
                    "<|im_start|>user\nสวัสดี<|im_end|>\n<|im_start|>assistant\n",
                LiteRtOfflineProbe.qwen2Prompt("สวัสดี")
            )
            LiteRtOfflineProbe.InputFormat.QWEN2_CHATML
        } else if (actual == "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415") {
            LiteRtOfflineProbe.InputFormat.GEMMA4_E2B_CONVERSATION
        } else {
            error("No verified model runtime profile for SHA-256 $actual")
        }
        // Regression for the actual DYNAMIC_UPDATE_SLICE failure at 512 context tokens.
        assertEquals(1536, LiteRtOfflineProbe.InputFormat.GEMMA4_E2B_CONVERSATION.contextTokens)
        assertEquals(512, LiteRtOfflineProbe.InputFormat.QWEN2_CHATML.contextTokens)
        Log.i("DirectorXLiteRtProbe", "modelSha256=$actual format=$inputFormat contextTokens=${inputFormat.contextTokens}; starting offline qualification")
        require(Build.VERSION.SDK_INT >= 29) { "Offline probe requires Android 10+ for shell network observation" }
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.ACCESS_NETWORK_STATE)
        try {
            val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            fun assertOffline() {
                assertFalse("Network still available; offline inference not verified",
                    connectivity.allNetworks.any {
                        connectivity.getNetworkCapabilities(it)
                            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                    })
            }
            assertOffline()
            // Reproduce the actual wrong-answer artifact; Thai script and nonempty text are not correctness.
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("arithmetic", "สองบวกสามเท่ากับ 6"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("arithmetic", "สองบวกสามเท่ากับ ๕"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("arithmetic", "5 หรือ 6"))
            assertEquals(ThaiProbeBenchmark.Verdict.REVIEW_REQUIRED, ThaiProbeBenchmark.evaluate("creative", "เพื่อนบ้านแบ่งปันอาหารให้กัน"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("grounded_fact", "สงขลา"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("structured", "{\"province\":\"สตูล\",\"weather\":\"ฝนตก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("structured", "{\"province\":\"สตูล\",\"weather\":\"ฝนตก\",\"invented\":true}"))
            // Keep the actual prior failure a failure under the unchanged baseline rubric.
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("arithmetic", "สองบวกสามเท่ากับ **ห้า** ครับ\n\n(\$2 + 3 = 5\$)"))
            val fenced = "```json\n{\"province\":\"สตูล\",\"weather\":\"ฝนตก\"}\n```"
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("structured", fenced))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_json", fenced))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_json", "{\"province\":\"สตูล\",\"province\":\"สตูล\",\"weather\":\"ฝนตก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_json", "{province:'สตูล',weather:'ฝนตก'}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("contract_json", "{ \"weather\":\"ฝนตก\", \"province\":\"สตูล\" }"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_transfer_json", "{\"province\":\"สตูล\",\"weather\":\"ฝนตก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("contract_transfer_json", "{\"province\":\"สงขลา\",\"weather\":\"แดดจัด\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("contract_arithmetic", "ห้า"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_arithmetic", "ห้า หรือ หก"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_creative", "**ประโยค**"))
            assertEquals(ThaiProbeBenchmark.Verdict.REVIEW_REQUIRED, ThaiProbeBenchmark.evaluate("contract_creative", "เพื่อนบ้านยื่นมือช่วยกันในวันที่ลำบาก"))
            // Actual 756b6184 shape: correct semantic extraction, wrong canonical value.
            val prefixedWeather = "{\"province\":\"สงขลา\",\"weather\":\"อากาศแดดจัด\"}"
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("contract_transfer_json", prefixedWeather))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_sunny", prefixedWeather))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("canonical_sunny", "{\"weather\":\"แดดจัด\",\"province\":\"สงขลา\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("canonical_weather_unseen", "{\"province\":\"ตรัง\",\"weather\":\"ฝนตกหนัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_weather_unseen", "{\"province\":\"กระบี่\",\"weather\":\"มีหมอก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_weather_unseen", "{\"province\":\"ตรัง\",\"weather\":\"ฝนตก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("canonical_scene_unseen", "{\"location\":\"ตลาด\",\"action\":\"เลือกผัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_scene_unseen", "{\"location\":\"สวน\",\"action\":\"เลือกผัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_scene_unseen", "{\"location\":\"ตลาด\",\"action\":\"กำลังเลือกผัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_scene_unseen", "{\"location\":\"ตลาด\",\"action\":\"เลือกผัก\",\"action\":\"เลือกผัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.FAIL, ThaiProbeBenchmark.evaluate("canonical_scene_unseen", "คำตอบ: {\"location\":\"ตลาด\",\"action\":\"เลือกผัก\"}"))
            assertEquals(ThaiProbeBenchmark.Verdict.PASS, ThaiProbeBenchmark.evaluate("canonical_scene_transfer", "{\"location\":\"ร้านกาแฟ\",\"action\":\"อ่านหนังสือ\"}"))
            // Ensure the prompt depends only on source, focus and field rules,
            // never on expected answers (including changed test-oracle values).
            ThaiCanonicalJsonFixtures.fixtures.forEach { fixture ->
                assertEquals(fixture.prompt, fixture.copy(expectedFirst = "ข้อมูลทดสอบอื่น", expectedSecond = "ข้อมูลทดสอบอื่น").prompt)
            }
            val result = LiteRtOfflineProbe.run(file, ThaiProbeBenchmark.allCases.map { it.prompt }, inputFormat)
            assertOffline()
            assertEquals(ThaiProbeBenchmark.allCases.size, result.samples.size)
            Log.i("DirectorXLiteRtProbe", "modelSha256=$actual format=$inputFormat abi=${Build.SUPPORTED_ABIS.joinToString()} initializeMs=${result.initializationMs}")
            result.samples.forEachIndexed { index, sample ->
                val thaiLetters = sample.response.count { it in '\u0E01'..'\u0E4E' }
                Log.i("DirectorXLiteRtProbe",
                    "case=${index + 1} latencyMs=${sample.elapsedMs} thaiChars=$thaiLetters finish=${sample.finishReason} prompt=${sample.prompt} response=${sample.response}")
                assertTrue("Empty native inference result", sample.response.isNotBlank())
            }
            val report = ThaiProbeBenchmark.evidence(actual, inputFormat.name, inputFormat.contextTokens, result.initializationMs, result.samples)
            // Invoke the same checkpoint method used by the production story engine.
            // The writer is an in-memory fixture, not a live provider; only Gemma runs native.
            val productionShadow = org.json.JSONArray()
            val hybridSpec = org.json.JSONObject()
                .put(com.pearparinya.automovie.CreativeMode.KEY, com.pearparinya.automovie.CreativeMode.HYBRID)
                .put("intelligent_hybrid", true)
            val marker = File(file.parentFile, "enable-story-shadow")
            assertFalse("Disposable probe must start without shadow opt-in", marker.exists())
            assertEquals(null, GemmaStoryShadow.forStory(context.noBackupFilesDir, hybridSpec))
            if (inputFormat == LiteRtOfflineProbe.InputFormat.GEMMA4_E2B_CONVERSATION) {
                check(marker.createNewFile())
                try {
                    assertEquals(null, GemmaStoryShadow.forStory(context.noBackupFilesDir,
                        org.json.JSONObject(hybridSpec.toString()).put("creative_mode", "AI API ONLY")))
                    assertEquals(null, GemmaStoryShadow.forStory(context.noBackupFilesDir,
                        org.json.JSONObject(hybridSpec.toString()).put("kotlin_story", true)))
                    for ((index, values) in listOf(
                        listOf("สวน", "เดินเล่น", "ตลาด", "เลือกผัก"),
                        listOf("ริมคลอง", "เดินเล่น", "ร้านกาแฟ", "อ่านหนังสือ")
                    ).withIndex()) {
                        val work = File(context.cacheDir, "gemma-shadow-${java.util.UUID.randomUUID()}")
                        check(work.mkdirs())
                        try {
                            fun scene(n: Int, location: String, action: String) = org.json.JSONObject()
                                .put("scene", n).put("location", location).put("action", action)
                            val fixture = org.json.JSONObject().put("scenes", org.json.JSONArray()
                                .put(scene(1, values[0], values[1])).put(scene(2, values[2], values[3])))
                            var writerCalls = 0
                            var shadowCalls = 0
                            var observed: GemmaStoryShadow.Evidence? = null
                            val engine = com.pearparinya.automovie.GeminiStoryEngine(work, { _, _ ->
                                writerCalls++
                                org.json.JSONObject(fixture.toString())
                            }).apply {
                                localAiShadow = requireNotNull(GemmaStoryShadow.forStory(context.noBackupFilesDir, hybridSpec))
                                onLocalAiShadow = { shadowCalls++; observed = it }
                            }
                            val validate: (org.json.JSONObject) -> Unit = {
                                assertEquals(fixture.toString(), it.toString())
                            }
                            val value = engine.cached("EP01_01.json", "fixture", org.json.JSONObject(), validate = validate)
                            val original = File(work, "EP01_01.json").readBytes()
                            val evidence = requireNotNull(observed)
                            assertTrue("No native shadow result: ${evidence.verdict}",
                                evidence.verdict in setOf(GemmaStoryShadow.Verdict.MATCH, GemmaStoryShadow.Verdict.REJECTED))
                            assertTrue(!evidence.response.isNullOrBlank())
                            assertEquals(fixture.toString(), value.toString())
                            engine.cached("EP01_01.json", "fixture", org.json.JSONObject(), validate = validate)
                            assertEquals(1, writerCalls)
                            assertEquals(1, shadowCalls)
                            assertTrue(original.contentEquals(File(work, "EP01_01.json").readBytes()))
                            assertOffline()
                            productionShadow.put(org.json.JSONObject()
                                .put("id", "production_scene_${index+1}")
                                .put("expectedLocation", values[2]).put("expectedAction", values[3])
                                .put("response", evidence.response).put("finishReason", evidence.finishReason)
                                .put("verdict", evidence.verdict.name).put("elapsedMs", evidence.elapsedMs)
                                .put("fixtureWriterCalls", writerCalls).put("shadowCalls", shadowCalls)
                                .put("checkpointUnchanged", true).put("productionApproved", false))
                        } finally { work.deleteRecursively() }
                    }
                } finally { check(marker.delete()) }
            }
            report.put("productionShadow", org.json.JSONObject()
                .put("suite", "gemma-story-shadow-v1")
                .put("mode", "DEBUG_HYBRID_SHADOW")
                .put("externalApiCalls", 0)
                .put("productionApproved", false)
                .put("cases", productionShadow))
            File(file.parentFile, "quality.json").writeText(report.toString(2), Charsets.UTF_8)
            Log.i("DirectorXLiteRtProbe", "qualification=${report.getString("qualification")}; outputContract=${report.getJSONObject("outputContract").getString("qualification")}; canonicalJson=${report.getJSONObject("canonicalJson").getString("qualification")}; productionApproved=false")
            // An evaluated rejection is evidence, not a runtime failure or production acceptance.
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }
}
