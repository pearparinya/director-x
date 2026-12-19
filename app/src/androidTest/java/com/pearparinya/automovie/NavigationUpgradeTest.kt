package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class NavigationUpgradeTest {
    @Test fun completedProjectReopensWithoutChangingStoryOrCastingMode() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val context = ins.targetContext
        val prefs = context.getSharedPreferences("studio", 0)
        val original = prefs.getString("project", null)
        val id = UUID.randomUUID().toString()
        val project = File(context.filesDir, "studio/$id")
        val story = File(project, "story.json")
        val job = File(project, "gemini_job")
        val staleSpec = File(job, "spec.json")
        val staleBytes = "{\"casting_mode\":\"kotlin\"}".toByteArray()
        val modeKey = "casting_api_assist_$id"
        val snapshot = """{"title":"Kotlin resume fixture","episodes":[{"ep":1,"title":"Fixture","scenes":[]}]}"""
        try {
            project.mkdirs()
            story.writeText(snapshot)
            job.mkdirs()
            staleSpec.writeBytes(staleBytes)
            // Verify stable JVM names used by debug instrumentation against signed APK.
            assertEquals(GeminiStoryService.generationRequests, GeminiStoryService.Companion.javaClass.getMethod("getGenerationRequests").invoke(GeminiStoryService.Companion))
            assertEquals(StoryHttpAttempts.total(), StoryHttpAttempts.javaClass.getMethod("total").invoke(StoryHttpAttempts))
            val requestsBefore = GeminiStoryService.generationRequests.get()
            val httpBefore = StoryHttpAttempts.total()
            for (mode in listOf(false, true)) {
                assertTrue(prefs.edit().putString("project", id).putBoolean(modeKey, mode).commit())
                repeat(2) {
                    val activity = ins.startActivitySync(android.content.Intent(context, StudioActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    try {
                        ins.waitForIdleSync()
                        assertEquals(id, prefs.getString("project", null))
                        assertEquals(mode, prefs.getBoolean(modeKey, !mode))
                        assertEquals(snapshot, story.readText())
                        assertArrayEquals(staleBytes, staleSpec.readBytes())
                        // Exercise a stale service intent directly before any provider can be configured.
                        ins.runOnMainSync {
                            // Attach through the actual Android service lifecycle via the foreground activity.
                            activity.startService(android.content.Intent(activity, GeminiStoryService::class.java).putExtra("project", id))
                        }
                        ins.waitForIdleSync()
                        assertTrue(!GeminiStoryService.running)
                        assertEquals("Saved project must not dispatch story requests", requestsBefore, GeminiStoryService.generationRequests.get())
                        assertEquals("Saved project must not attempt provider HTTP POST", httpBefore, StoryHttpAttempts.total())
                        assertTrue(!File(project, "gemini_job/status.json").exists())
                        assertArrayEquals(snapshot.toByteArray(), story.readBytes())
                        assertArrayEquals(staleBytes, staleSpec.readBytes())
                    } finally {
                        ins.runOnMainSync { activity.finish() }
                        ins.waitForIdleSync()
                    }
                }
            }
        } finally {
            val edit = prefs.edit().remove(modeKey)
            if (original == null) edit.remove("project") else edit.putString("project", original)
            edit.commit()
            project.deleteRecursively()
        }
    }

    /** Host runs seed on the published APK and verify on the signed upgrade. */
    @Test fun retainsSocialPostHistoryAcrossSignedUpgrade() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val args=InstrumentationRegistry.getArguments()
        val phase=args.getString("social_history_phase") ?: return
        val id=UUID.fromString(requireNotNull(args.getString("fixture"))).toString()
        val expectedBuild=requireNotNull(args.getString("build")).toLong()
        assertEquals(expectedBuild,context.packageManager.getPackageInfo(context.packageName,0).longVersionCode)
        val history=File(context.filesDir,"social_posts")
        val file=File(history,"$id.json")
        // A legacy-format record, with no fields introduced in 7.27.
        val row=org.json.JSONObject().apply {
            listOf("title","quote","outfit","pose","location","camera","lighting","typography",
                "caption","hashtags","facebook","tiktok","youtube","instagram").forEach { put(it,"รายละเอียดทดสอบ") }
            put("id",id).put("topic","ข้อคิดชีวิต").put("size",0)
            put("quote","เวลาที่ผ่านไปเป็นบทเรียน")
            put("caption","วันนี้ยังมีโอกาสเริ่มต้นใหม่")
            put("hashtags","#ข้อคิด")
        }
        val expected=row.toString().toByteArray(Charsets.UTF_8)
        if(phase=="seed") {
            assertTrue(history.isDirectory || history.mkdirs())
            assertTrue(file.createNewFile())
            file.writeBytes(expected)
            assertArrayEquals(expected,file.readBytes())
        } else {
            assertEquals("verify",phase)
            assertArrayEquals(expected,file.readBytes())
        }
        // Verify the same rendered caption on the old signed seed APK and the new APK.
        // Reflection keeps the fixture linked to each runtime, not the instrumentation APK.
        val contract=Class.forName("com.pearparinya.automovie.SocialPostContract")
        val instance=contract.getField("INSTANCE").get(null)
        val posts=contract.getMethod("read",File::class.java).invoke(instance,history) as List<*>
        val saved=posts.filterIsInstance<org.json.JSONObject>().single { it.optString("id")==id }
        val caption=contract.getMethod("savedCaption",org.json.JSONObject::class.java).invoke(instance,saved) as String
        assertEquals("วันนี้ยังมีโอกาสเริ่มต้นใหม่\n\n#ข้อคิด #นายเปียบ้านคลองขุด",caption)
        assertArrayEquals(expected,file.readBytes())
        if(phase=="verify") assertTrue(file.delete())
        android.util.Log.i("SocialHistoryUpgrade","PASS phase=$phase id=$id build=$expectedBuild")
    }

    /** Host compares this digest on the same emulator before and after adb install -r. */
    @Test fun fingerprintPersistentData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val roots = listOf("files", "shared_prefs", "databases", "no_backup")
        val data = context.dataDir
        val files = roots.flatMap { File(data, it).walkTopDown().filter(File::isFile).toList() }
            .sortedBy { it.relativeTo(data).invariantSeparatorsPath }
        val manifest = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32768)
        for (file in files) {
            val name = file.relativeTo(data).invariantSeparatorsPath
            manifest.update(name.toByteArray(Charsets.UTF_8))
            manifest.update(0.toByte())
            file.inputStream().use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            manifest.update(digest.digest())
        }
        val hash = manifest.digest().joinToString("") { "%02x".format(it) }
        val result = android.os.Bundle().apply {
            putString("upgrade_snapshot", "${files.size}:$hash")
        }
        InstrumentationRegistry.getInstrumentation().sendStatus(2, result)
    }

    @Test fun retainsProjectAndMasterBytes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val upgradeBuild = args.getString("build")
        val id = UUID.fromString(args.getString("fixture") ?: UUID.randomUUID().toString()).toString()
        val approvedOutfit = CastOutfit(id, "เสื้อลายไทย")
        val project = File(context.filesDir, "studio/$id")
        val files = mapOf(
            approvedOutfit.file(project) to android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",0),
            File(context.filesDir, "studio/$id/story.json") to """{"title":"$id","episodes":[{"ep":1,"title":"$id","scenes":[{"dialogue":"$id"}]}]}""".toByteArray(),
            File(context.filesDir, "character_masters/$id.master") to id.toByteArray(),
            File(context.filesDir, "studio/$id/images/fixture.png") to android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",0)
        )
        if (upgradeBuild != null) {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            assertEquals(upgradeBuild.toLong(), info.longVersionCode)
        }
        if (args.getString("phase") == "seed" || (args.getString("phase") == null && upgradeBuild != "1246")) {
            assertTrue(context.getSharedPreferences("studio",0).edit().putString("upgrade_fixture_$id",id).commit())
            files.forEach { (file, bytes) ->
                file.parentFile!!.mkdirs()
                assertTrue(file.createNewFile())
                file.writeBytes(bytes)
            }
        }
        assertEquals(id,context.getSharedPreferences("studio",0).getString("upgrade_fixture_$id",null))
        files.forEach { (file, expected) -> assertArrayEquals(expected, file.readBytes()) }
        assertEquals(approvedOutfit.file(project).canonicalPath, CastOutfit(id, "เสื้อลายไทย").attachment(project)?.second?.canonicalPath)
        if (args.getString("phase") == "verify" || (args.getString("phase") == null && upgradeBuild != "1245")) {
            files.keys.forEach { it.delete() }
            File(context.filesDir, "studio/$id").deleteRecursively()
            context.getSharedPreferences("studio",0).edit().remove("upgrade_fixture_$id").commit()
        }
    }
}
